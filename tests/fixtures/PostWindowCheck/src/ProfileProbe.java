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
                registry.draft(APP, "VIEWER", Kind.AUTO, ControlRoute.AUTO);
                check(registry.recognizes(APP) && registry.choices(APP).get(0).test, "Discovery on draft");
                registry.startTest(APP, "VIEWER");
                check(registry.recognizes(APP) && registry.choices(APP).size() == 1, "Test eligibility");
                check(indexed(registry), "Detection registration");
                registry.enable(APP, false);
                check(!registry.recognizes(APP) && !indexed(registry), "Disabled");
                registry.enable(APP, true);
                check(registry.recognizes(APP) && registry.testScreen(APP) == null, "Resume discovery without setup");
                // Seed a verified revision in this isolated process to test file persistence only.
                ProfileStorage store = new ProfileStorage(context);
                ProfileHistory history = store.edit(APP);
                ProfileHistory.Slot slot = history.screens.get("VIEWER");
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
                check(registry.details(APP).screens.get("VIEWER").candidate == null, "Partial write read");
                registry.importProfile(profile(2).encode().toString());
                terminate("profile_commit");
                return;
            }
            check(registry.details(APP).screens.get("VIEWER").candidate.revision == 2, "Pending update");
            registry.startTest(APP, "VIEWER");
            check(registry.choices(APP).get(0).profile.revision == 2, "Trial");
            registry.cancelTest();
            check(ApplicationProfile.parse(registry.exportProfile(APP)).revision == 1, "Unverified export");
            check(registry.reads() == 1, "Read unrelated files");
            checkLateDeliveries(registry);
            check(!new ApplicationRegistry(context).registered(APP), "Removal");
            report.putString("result", "passed active=1 staged=2 lazyReads=1 removed=true late=4");
            finish(Activity.RESULT_OK, report);
        } catch (Throwable failure) {
            android.util.Log.e("ProfileProbe", "Profile test failed", failure);
            report.putString("error", failure.toString());
            finish(Activity.RESULT_CANCELED, report);
        }
    }

    private static void checkLateDeliveries(ApplicationRegistry registry) throws Exception {
        for (int i = 0; i < 4; i++) {
            ApplicationRegistry.Choice selected = registry.choices(APP).get(0);
            String url = "content://" + APP + ".images/images/" + (i + 1);
            String workflow = selected.workflow();
            long t = CaptureFlow.now();
            ControlRequest request = new ControlRequest(new ControlRequest.Definition(APP, workflow,
                MediaLinks.Resolver.SHARED_IMAGE, false), MediaLinks.key(url), 1, t);
            check(request.arm(ControlRequest.Step.SHARE, t, 4000, 0) &&
                request.dispatchOnce(request.generation(), t) &&
                request.arm(ControlRequest.Step.COPY, t, 4000, 1) &&
                request.dispatchOnce(request.generation(), t) && request.submit(url, 2, t), "Prepare handoff");
            CaptureFlow.Calibration sample = new CaptureFlow.Calibration(selected, request,
                workflow + "|" + selected.revision() + "|PROFILE", "clue", Collections.emptyList());
            check(registry.bind(sample) && !registry.bind(sample), "One pending request");
            check(registry.allowsIntake(request.id, APP, workflow, selected.revision(), url) &&
                !registry.allowsIntake(request.id, APP, workflow, selected.revision(), url + "9") &&
                !registry.allowsIntake(request.id, APP, workflow, selected.revision() + 1, url),
                "Request binds payload and revision");
            if (i == 0) check(registry.reset(APP, workflow, "COPY"), "Reset");
            if (i == 1) { registry.enable(APP, false); registry.enable(APP, true); }
            if (i == 2) registry.importProfile(profile(3).encode().toString());
            if (i == 3) {
                registry.remove(APP);
                registry.register(APP);
                registry.importProfile(profile(1).encode().toString());
            }
            check(!registry.current(selected) &&
                !registry.allowsIntake(request.id, APP, workflow, selected.revision(), url), "Stale delivery " + i);
            if (i == 3) registry.remove(APP);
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
