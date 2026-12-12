package com.codex.mediadownloader;

import java.util.Locale;

/** Conservative, source-independent semantic rules for Share control discovery. */
final class GenericSharePolicy {
    private GenericSharePolicy() { }

    static int score(String description, String text, String viewId,
                     int left, int top, int right, int bottom,
                     int windowLeft, int windowTop, int windowRight, int windowBottom) {
        if (right <= left || bottom <= top || windowRight <= windowLeft ||
            windowBottom <= windowTop || left < windowLeft || top < windowTop ||
            right > windowRight || bottom > windowBottom) return 0;
        if (right - left > (windowRight - windowLeft) * 3 / 4 ||
            bottom - top > (windowBottom - windowTop) / 3) return 0;
        int label = Math.max(labelScore(description), labelScore(text));
        int id = idScore(viewId);
        return Math.max(label, id);
    }

    /** A label is useful only when its own control or a nearby parent can be tapped. */
    static boolean actionContainsCandidate(int left, int top, int right, int bottom,
                                           int actionLeft, int actionTop,
                                           int actionRight, int actionBottom,
                                           int windowWidth, int windowHeight) {
        if (right <= left || bottom <= top || actionRight <= actionLeft ||
            actionBottom <= actionTop || windowWidth <= 0 || windowHeight <= 0)
            return false;
        if (actionLeft > left || actionTop > top || actionRight < right ||
            actionBottom < bottom) return false;
        int maxWidth = Math.max((right - left) * 4, windowWidth / 6);
        int maxHeight = Math.max((bottom - top) * 4, windowHeight / 12);
        return actionRight - actionLeft <= maxWidth &&
            actionBottom - actionTop <= maxHeight;
    }

    static int labelScore(String value) {
        if (value == null) return 0;
        String label = value.trim().toLowerCase(Locale.ROOT);
        if (label.equals("share") || label.equals("مشاركة") || label.equals("分享")) return 50;
        if (label.startsWith("share button.") && label.length() <= 120) return 45;
        if (label.startsWith("share ") && label.length() <= 32 &&
            !label.startsWith("share with") && !label.startsWith("share to") &&
            !label.startsWith("share your")) return 45;
        // Some controls announce a numeric share count after a locale comma,
        // then repeat the Share action. Keep the count and action requirement
        // so unrelated labels beginning with "Share," are not candidates.
        if (countedShareLabel(label)) return 45;
        if (label.startsWith("send post") || label.startsWith("send reel")) return 42;
        return 0;
    }

    private static boolean countedShareLabel(String label) {
        if (label.length() > 64 ||
            !(label.startsWith("share,") || label.startsWith("share，"))) return false;
        int at = "share,".length();
        while (at < label.length() && Character.isWhitespace(label.charAt(at))) at++;
        int start = at;
        while (at < label.length() && Character.isDigit(label.charAt(at)) &&
            at - start < 6) at++;
        return at > start && label.indexOf("share", at) > at;
    }

    static int idScore(String value) {
        if (value == null) return 0;
        String id = value.replaceAll("([a-z])([A-Z])", "$1_$2").toLowerCase(Locale.ROOT);
        int slash = id.lastIndexOf('/');
        if (slash >= 0) id = id.substring(slash + 1);
        if (id.equals("share") || id.equals("action_share") ||
            id.equals("share_button") || id.equals("share_btn") ||
            id.equals("share_action") || id.endsWith("_share_button") ||
            id.endsWith("_share_btn") || id.endsWith("_share_action")) return 35;
        return 0;
    }

    static boolean isCopyLinkId(String value) {
        if (value == null) return false;
        String id = value.replaceAll("([a-z])([A-Z])", "$1_$2").toLowerCase(Locale.ROOT);
        int slash = id.lastIndexOf('/');
        if (slash >= 0) id = id.substring(slash + 1);
        return id.equals("copy_link") || id.equals("copy_link_button") ||
            id.equals("copy_link_action") || id.endsWith("_copy_link_button") ||
            id.endsWith("_copy_link_action");
    }
}
