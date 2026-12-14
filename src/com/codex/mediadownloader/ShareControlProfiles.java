package com.codex.mediadownloader;

import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;

/** Reusable semantic hints. A hint never bypasses a live screen and label check. */
final class ShareControlProfiles {
    private static final String STORE = "share_control_profiles";
    private final SharedPreferences preferences;
    private final Context context;
    private final String deviceId;

    ShareControlProfiles(Context context) {
        this.context = context.getApplicationContext();
        preferences = this.context.getSharedPreferences(STORE, Context.MODE_PRIVATE);
        String id = Settings.Secure.getString(context.getContentResolver(),
            Settings.Secure.ANDROID_ID);
        deviceId = id == null ? "" : id;
    }

    String preferredId(String sourcePackage, ShareControlPolicy.Screen screen) {
        String value = preferences.getString(key(sourcePackage, screen), "");
        return ShareControlProfileValue.eligibleId(value, appVersion(sourcePackage), deviceId);
    }

    void remember(String sourcePackage, ShareControlPolicy.Screen screen, String viewId) {
        String value = ShareControlProfileValue.encode(appVersion(sourcePackage),
            deviceId, viewId);
        if (value.isEmpty()) return;
        preferences.edit().putString(key(sourcePackage, screen), value).apply();
    }

    void forget(String sourcePackage, ShareControlPolicy.Screen screen) {
        preferences.edit().remove(key(sourcePackage, screen)).apply();
    }

    void forget(String sourcePackage) {
        SharedPreferences.Editor edit = preferences.edit();
        for (String key : preferences.getAll().keySet())
            if (key.startsWith(sourcePackage + "|")) edit.remove(key);
        edit.apply();
    }

    void forgetAll() {
        preferences.edit().clear().apply();
    }

    private String key(String sourcePackage, ShareControlPolicy.Screen screen) {
        return sourcePackage + "|" + screen.name();
    }

    private long appVersion(String sourcePackage) {
        try {
            return context.getPackageManager().getPackageInfo(sourcePackage, 0)
                .getLongVersionCode();
        } catch (Exception ignored) { return -1; }
    }
}
