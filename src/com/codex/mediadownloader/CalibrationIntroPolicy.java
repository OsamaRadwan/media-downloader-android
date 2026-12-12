package com.codex.mediadownloader;

/** Controls the one-time calibration walkthrough without changing scan records. */
final class CalibrationIntroPolicy {
    private CalibrationIntroPolicy() { }

    static boolean shouldShow(boolean completed, boolean hasScanResults,
                              boolean scanActive, boolean upgradedInstall) {
        return !completed && !hasScanResults && !scanActive && !upgradedInstall;
    }
}
