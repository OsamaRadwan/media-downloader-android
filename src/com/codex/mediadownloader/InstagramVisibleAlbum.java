package com.codex.mediadownloader;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads a carousel's current total from the visible source control, never a saved position. */
final class InstagramVisibleAlbum {
    private static final Pattern FRACTION = Pattern.compile("^\\s*(100|[1-9][0-9]?)\\s*/\\s*(100|[1-9][0-9]?)\\s*$");
    private static final Pattern DESCRIPTION = Pattern.compile(
        "(?i)^\\s*(?:photo|video)\\s+(100|[1-9][0-9]?)\\s+of\\s+(100|[1-9][0-9]?)\\b");

    private InstagramVisibleAlbum() { }

    static int count(String value) {
        if (value == null) return 0;
        Matcher match = FRACTION.matcher(value);
        if (value.length() > 160 || !match.matches()) {
            // Instagram can append a caption, likes or comments on additional lines.
            match = DESCRIPTION.matcher(value).region(0, Math.min(160, value.length()))
                .useTransparentBounds(true);
            if (!match.lookingAt()) return 0;
        }
        int current = Integer.parseInt(match.group(1));
        int total = Integer.parseInt(match.group(2));
        return current <= total && total > 1 && total <= 100 ? total : 0;
    }

    static boolean matchesResolved(int visibleCount, int resolvedCount) {
        return visibleCount <= 1 || visibleCount == resolvedCount;
    }
}
