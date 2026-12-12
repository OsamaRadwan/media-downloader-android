package com.codex.mediadownloader;

public final class CalibrationIntroPolicyTest {
    public static void main(String[] args) {
        check(CalibrationIntroPolicy.shouldShow(false, false, false, false),
            "new setup shows the guide");
        check(!CalibrationIntroPolicy.shouldShow(true, false, false, false),
            "completed setup stays quiet even after scan data reset");
        check(!CalibrationIntroPolicy.shouldShow(false, true, false, false),
            "existing scan results migrate without an intro");
        check(!CalibrationIntroPolicy.shouldShow(false, false, true, false),
            "an active scan is not interrupted by an intro");
        check(!CalibrationIntroPolicy.shouldShow(false, false, false, true),
            "an upgraded installation skips first-install setup");
        System.out.println("CalibrationIntroPolicyTest passed");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
