package com.codex.mediadownloader;

import java.util.Locale;

/** Conservative navigation from a social-app feed to a labeled video post. */
final class RepresentativeVideoCardPolicy {
    private RepresentativeVideoCardPolicy() { }

    static boolean eligible(String description, boolean visible, boolean clickable,
                            int left, int top, int right, int bottom,
                            int windowLeft, int windowTop,
                            int windowRight, int windowBottom) {
        if (!visible || !clickable || description == null ||
            description.length() < 20 || description.length() > 500 ||
            right <= left || bottom <= top ||
            windowRight <= windowLeft || windowBottom <= windowTop) return false;
        String label = description.toLowerCase(Locale.ROOT);
        if (!(label.startsWith("video,") || label.startsWith("视频,"))) return false;
        int firstComma = label.indexOf(',');
        int secondComma = label.indexOf(',', firstComma + 1);
        int lastComma = label.lastIndexOf(',');
        if (secondComma < firstComma + 4 ||
            label.substring(lastComma + 1).trim().length() < 2) return false;
        int width = windowRight - windowLeft;
        int height = windowBottom - windowTop;
        return left >= windowLeft && right <= windowRight &&
            top >= windowTop + height / 20 &&
            bottom <= windowBottom - height / 20 &&
            right - left >= width * 3 / 4 &&
            bottom - top >= height / 4 &&
            bottom - top <= height * 3 / 5;
    }
}
