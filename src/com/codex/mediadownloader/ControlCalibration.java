package com.codex.mediadownloader;

import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;
import android.util.LruCache;
import org.json.JSONException;

/** Device-local, separate from the portable definitions. Mutated only on the main thread. */
final class ControlCalibration {
    private static final String FILE = "local_control_layouts_v1";
    private static final LruCache<String, ControlTargeting> CACHE = new LruCache<>(48);
    private static String device;
    private final SharedPreferences data;
    final ControlTargeting policy;
    private final String key;
    final boolean cold;

    ControlCalibration(Context context, String app, String workflow, String role) {
        key = app + "|" + workflow + "|" + role;
        data = context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
        ControlTargeting saved = CACHE.get(key);
        cold = saved == null;
        if (cold) {
            saved = new ControlTargeting(ControlTargeting.DEFAULT_CONFIRMATIONS,
                data.getString(key, ""), data.getString(key + "|stats", ""));
            CACHE.put(key, saved);
        }
        policy = saved;
    }

    static String deviceScope(Context context) {
        if (device == null) {
            try {
                String local = Settings.Secure.getString(context.getContentResolver(), Settings.Secure.ANDROID_ID);
                device = ControlTargeting.scope(android.os.Build.FINGERPRINT, local);
            } catch (SecurityException unavailable) {
                device = "";
            }
        }
        return device;
    }

    void record(ControlTargeting.Decision choice, ControlRequest request, String item,
                boolean success, long micros) {
        if (CACHE.get(key) != policy) return; // reset or evicted while the sheet was open
        policy.outcome(choice, request.id, item, success, micros, System.currentTimeMillis());
        if (policy.size() == 0) return;
        try {
            data.edit().putString(key, policy.geometry()).putString(key + "|stats", policy.metrics()).apply();
        } catch (JSONException ignored) { /* a failed cache write must not affect a job */ }
    }

    static void reset(Context context, String app, String screen, String role) {
        SharedPreferences data = context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
        String prefix = app.isEmpty() ? "" : app + "|";
        if (!screen.isEmpty()) prefix += screen + "|";
        SharedPreferences.Editor changes = data.edit();
        java.util.Set<String> keys = new java.util.HashSet<>(data.getAll().keySet());
        keys.addAll(CACHE.snapshot().keySet());
        for (String key : keys) {
            if (!key.startsWith(prefix)) continue;
            if (!role.isEmpty() && !key.endsWith("|" + role) && !key.endsWith("|" + role + "|stats")) continue;
            CACHE.remove(key);
            changes.remove(key);
        }
        changes.apply();
    }
}
