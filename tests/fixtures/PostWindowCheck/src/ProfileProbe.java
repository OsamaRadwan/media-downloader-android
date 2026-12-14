package com.codex.mediadownloader;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.os.Bundle;
import android.os.Process;
import android.util.AtomicFile;
import java.io.File;
import java.io.FileOutputStream;
import java.util.Collections;
import static com.codex.mediadownloader.ApplicationProfile.*;

/** Runs against the private test APK only. Deliberately dies twice between writes. */
public final class ProfileProbe extends Instrumentation {
    private static final String APP = "com.codex.sharefixture";
    private String phase;

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        phase = args.getString("phase", "verify");
        start();
    }

    @Override public void onStart() {
        Bundle report = new Bundle();
        try {
            Context context = getTargetContext();
            check("com.codex.postcheck".equals(context.getPackageName()), "Test APK only");
            check(!SourceControlCatalog.supports(APP), "Compiled profile");
            ApplicationRegistry registry = new ApplicationRegistry(context);
            if ("before".equals(phase)) {
                registry.remove(APP);
                check(!registry.recognizes(APP), "Unregistered recognition");
                registry.draft(APP, Screen.VIEWER, Kind.AUTO, ControlRoute.AUTO);
                check(!registry.recognizes(APP), "Draft should be dormant");
                registry.startTest(APP, Screen.VIEWER);
                check(registry.recognizes(APP) && registry.choices(APP).size() == 1, "Test eligibility");
                check(indexed(registry), "Detection registration");
                registry.enable(APP, false);
                check(!registry.recognizes(APP) && !indexed(registry), "Disabled");
                registry.enable(APP, true);
                check(!registry.recognizes(APP), "Unexpected resumed test");
                // Seed a verified revision in this isolated process to test file persistence only.
                ProfileStorage store = new ProfileStorage(context);
                ProfileHistory history = store.edit(APP);
                ProfileHistory.Slot slot = history.screens.get(Screen.VIEWER);
                ApplicationProfile one = profile(1);
                slot.bind(one, "seed");
                check(slot.finish("seed", Kind.PHOTO, true, registry.version(APP), 1, "device-a", ""), "Seed");
                store.save(history);
                AtomicFile file = new AtomicFile(new File(context.getNoBackupFilesDir(),
                    "source-profiles-v1/" + APP + ".json"));
                FileOutputStream partial = file.startWrite();
                partial.write(123);
                partial.getFD().sync();
                terminate("partial_profile");
                return;
            }
            check(registry.reads() == 0 && registry.packages().contains(APP), "Lazy index");
            check(registry.recognizes(APP) && registry.reads() == 1, "Recognition");
            check(registry.choices(APP).get(0).profile.revision == 1, "Lost active");
            if ("after".equals(phase)) {
                check(registry.details(APP).screens.get(Screen.VIEWER).candidate == null, "Partial write read");
                registry.importProfile(profile(2).encode().toString());
                terminate("profile_commit");
                return;
            }
            check(registry.details(APP).screens.get(Screen.VIEWER).candidate.revision == 2, "Pending update");
            registry.startTest(APP, Screen.VIEWER);
            check(registry.choices(APP).get(0).profile.revision == 2, "Trial");
            registry.cancelTest();
            check(ApplicationProfile.parse(registry.exportProfile(APP)).revision == 1, "Unverified export");
            check(registry.reads() == 1, "Read unrelated files");
            registry.remove(APP);
            check(!new ApplicationRegistry(context).registered(APP), "Removal");
            report.putString("result", "passed active=1 staged=2 lazyReads=1 removed=true");
            finish(Activity.RESULT_OK, report);
        } catch (Throwable failure) {
            android.util.Log.e("ProfileProbe", "Profile test failed", failure);
            report.putString("error", failure.toString());
            finish(Activity.RESULT_CANCELED, report);
        }
    }

    private static ApplicationProfile profile(int revision) {
        ApplicationProfile p = draft(APP, "Test", revision, Screen.VIEWER, Kind.PHOTO, ControlRoute.SHARE_COPY);
        return p.only(p.flow().observed(ControlRoute.SHARE_COPY, MediaLinks.Resolver.SHARED_IMAGE,
            Kind.PHOTO, APP + ":id/photo", "", Collections.emptyMap()));
    }
    private static boolean indexed(ApplicationRegistry registry) {
        for (SocialControlCatalog.App app : registry.detectionApps())
            if (app.packageName.equals(APP)) return app.supported;
        return false;
    }
    private void terminate(String boundary) {
        Bundle state = new Bundle();
        state.putString("boundary", boundary);
        sendStatus(1, state);
        Process.killProcess(Process.myPid());
    }
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
