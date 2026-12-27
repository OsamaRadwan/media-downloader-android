package com.codex.mediadownloader;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.os.Bundle;
import java.util.Arrays;
import java.util.Collections;
import static com.codex.mediadownloader.ApplicationProfile.*;

/**
 * Emulator-only instrumentation. Populate the actual persistent store with
 * additional verified-shaped, inactive profiles. The active app must have been
 * verified by an earlier real download and is never seeded or changed here.
 */
public final class ScaleProbe extends Instrumentation {
    private static final String PREFIX = "com.codex.scalesample.source";
    private String active;
    private int count;

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        active = args.getString("active");
        count = Integer.parseInt(args.getString("count", "-1"));
        start();
    }

    @Override public void onStart() {
        Bundle data = new Bundle();
        try {
            Context context = getTargetContext();
            if (!android.os.Build.FINGERPRINT.contains("generic") &&
                !android.os.Build.MODEL.contains("sdk") && !android.os.Build.MODEL.contains("SDK"))
                throw new AssertionError("Use only on a dedicated test emulator");
            if (count != 0 && count != 10 && count != 100) throw new AssertionError("Invalid count");
            if (active == null || active.startsWith(PREFIX) || SourceControlCatalog.supports(active))
                throw new AssertionError("Use a verified custom workflow");
            ProfileStorage store = new ProfileStorage(context);
            if (!store.contains(active) || store.get(active).portable().flows.isEmpty())
                throw new AssertionError("Verify the selected app first");
            for (int i = 0; i < 100; ++i) {
                String name = PREFIX + i;
                if (store.contains(name)) store.delete(name);
                if (i >= count) continue;
                ProfileHistory h = new ProfileHistory(name);
                for (Screen screen : new Screen[]{Screen.VIEWER, Screen.FEED}) {
                    ApplicationProfile base = draft(name, "Test " + i, 1, screen, Kind.PHOTO, ControlRoute.SHARE_COPY);
                    ApplicationProfile copy = base.only(base.flow().observed(ControlRoute.SHARE_COPY,
                        MediaLinks.Resolver.SHARED_IMAGE, Kind.PHOTO, name + ":id/media",
                        screen == Screen.FEED ? name + ":id/post" : "", Collections.singletonMap(
                            ControlRequest.Step.SHARE, new Selector(name + ":id/share", name + ":id/container"))));
                    h.stage(copy, 1, true);
                    ProfileHistory.Slot slot = h.screens.get(screen.name());
                    slot.bind(copy, "test");
                    if (!slot.finish("test", Kind.PHOTO, true, 1, System.currentTimeMillis(),
                            ControlCalibration.deviceScope(context), "")) throw new AssertionError("Bad sample");
                }
                store.save(h);
            }
            int n = 31;
            long[] startup = new long[n], cold = new long[n], hot = new long[n], activeLookup = new long[n];
            int unneededReads = 0;
            for (int iteration = 0; iteration <= n; iteration++) {
                long start = System.nanoTime();
                ApplicationRegistry registry = new ApplicationRegistry(context);
                long initialized = System.nanoTime();
                unneededReads += registry.reads();
                if (!registry.recognizes(active)) throw new AssertionError("Lost active source");
                long recognized = System.nanoTime();
                if (registry.choices(active).isEmpty()) throw new AssertionError("Missing workflow");
                long selected = System.nanoTime();
                for (int i = 0; i < 100; i++)
                    if (!registry.recognizes(active)) throw new AssertionError("Lost active source");
                long done = System.nanoTime();
                unneededReads += registry.reads() - 1;
                if (iteration == 0) continue;
                startup[iteration-1] = (initialized - start) / 1000L;
                cold[iteration-1] = (recognized - initialized) / 1000L;
                activeLookup[iteration-1] = (selected - recognized) / 1000L;
                hot[iteration-1] = (done - selected) / 100;
            }
            if (unneededReads != 0) throw new AssertionError("Unrelated profile reads");
            String result = "profiles=" + count + " indexEntries=" + store.packages().size() +
                " n=" + n + " unrelatedReads=" + unneededReads +
                " startupUs=" + summary(startup) + " coldUs=" + summary(cold) +
                " lookupUs=" + summary(activeLookup) + " warmNs=" + summary(hot);
            data.putString("result", result);
            finish(Activity.RESULT_OK, data);
        } catch (Throwable failure) {
            data.putString("error", failure.toString());
            android.util.Log.e("ScaleProbe", "Failed", failure);
            finish(Activity.RESULT_CANCELED, data);
        }
    }
    static String summary(long[] values) {
        Arrays.sort(values);
        return values[values.length / 2] + "/" + values[(int)Math.ceil(.95 * values.length) - 1];
    }
}
