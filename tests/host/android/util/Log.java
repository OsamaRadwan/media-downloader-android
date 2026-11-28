package android.util;

/** Host-only stand-in for parser tests; the APK uses Android's Log. */
public final class Log {
    private Log() { }
    public static int d(String tag, String message) { return 0; }
    public static int i(String tag, String message) { return 0; }
    public static int w(String tag, String message) { return 0; }
}
