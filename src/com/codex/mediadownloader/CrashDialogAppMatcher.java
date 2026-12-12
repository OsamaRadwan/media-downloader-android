package com.codex.mediadownloader;

import java.util.List;
import java.util.Locale;

/** Identifies an app named at the start of Android's crash-dialog title. */
final class CrashDialogAppMatcher {
    static final class AppLabel {
        final String packageName;
        final String label;

        AppLabel(String packageName, String label) {
            this.packageName = packageName;
            this.label = label;
        }
    }

    private CrashDialogAppMatcher() { }

    static String find(String title, List<AppLabel> apps) {
        if (title == null || apps == null) return "";
        String text = title.trim().toLowerCase(Locale.ROOT);
        String selected = "";
        int longest = 0;
        boolean tied = false;
        for (AppLabel app : apps) {
            if (app == null || app.packageName == null || app.label == null) continue;
            String label = app.label.trim().toLowerCase(Locale.ROOT);
            if (label.length() < 3 || !text.startsWith(label)) continue;
            if (text.length() > label.length() &&
                Character.isLetterOrDigit(text.charAt(label.length()))) continue;
            if (label.length() > longest) {
                selected = app.packageName;
                longest = label.length();
                tied = false;
            } else if (label.length() == longest &&
                !selected.equals(app.packageName)) tied = true;
        }
        return tied ? "" : selected;
    }
}
