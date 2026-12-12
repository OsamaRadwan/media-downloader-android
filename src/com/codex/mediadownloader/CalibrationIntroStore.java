package com.codex.mediadownloader;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;

/** Separate from Detection data so resetting scan hints does not replay setup. */
final class CalibrationIntroStore {
    private static final String STORE = "calibration_intro_v1";
    private static final String COMPLETED = "completed";
    private final SharedPreferences preferences;
    private final Context context;

    CalibrationIntroStore(Context context) {
        this.context = context.getApplicationContext();
        preferences = this.context.getSharedPreferences(STORE, Context.MODE_PRIVATE);
    }

    boolean shouldShow(ControlScanStore scans) {
        boolean completed = preferences.getBoolean(COMPLETED, false);
        boolean hasResults = scans.hasAnyResult();
        boolean active = scans.active();
        boolean upgradedInstall = isUpgrade();
        if (!completed && (hasResults || active || upgradedInstall)) {
            // Existing installations should not get first-install setup after an update.
            markCompleted();
            completed = true;
        }
        return CalibrationIntroPolicy.shouldShow(completed, hasResults, active, upgradedInstall);
    }

    private boolean isUpgrade() {
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            return info.lastUpdateTime > info.firstInstallTime;
        } catch (PackageManager.NameNotFoundException ignored) {
            return false;
        }
    }

    void markCompleted() {
        preferences.edit().putBoolean(COMPLETED, true).commit();
    }
}
