package com.codex.mediadownloader;

import java.util.Locale;

/** Progress, completion and file comparisons use the same decimal units. */
final class DownloadSize {
    private DownloadSize() { }

    static String format(long bytes) {
        if (bytes < 1_000) return bytes + " B";
        if (bytes < 1_000_000) return String.format(Locale.US, "%.2f KB", bytes / 1_000d);
        if (bytes < 1_000_000_000) return String.format(Locale.US, "%.2f MB", bytes / 1_000_000d);
        return String.format(Locale.US, "%.2f GB", bytes / 1_000_000_000d);
    }
}
