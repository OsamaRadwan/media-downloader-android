package com.codex.mediadownloader;

import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;

/** Reddit exposes its feed Share glyph as an unlabeled child of a moving post footer. */
final class RedditFooterSharePolicy {
    private RedditFooterSharePolicy() { }

    static String postKey(AccessibilityNodeInfo footer) {
        AccessibilityNodeInfo post = footer.getParent();
        if (post == null || !("post_unit".equals(post.getViewIdResourceName()) ||
            "promoted_post_unit".equals(post.getViewIdResourceName()))) return "";
        // Reddit's accessible post summary is stable while its footer moves.
        for (int i = 0; i < Math.min(post.getChildCount(), 3); i++) {
            AccessibilityNodeInfo child = post.getChild(i);
            if (child != null && child.getContentDescription() != null) {
                String summary = child.getContentDescription().toString();
                if (!summary.isEmpty()) return summary;
            }
        }
        return "";
    }

    static Rect liveShareSlot(AccessibilityNodeInfo footer, Rect window) {
        if (!footer.isVisibleToUser() || footer.getChildCount() < 3 ||
            footer.getChildCount() > 5) return null;
        Rect bounds = new Rect();
        footer.getBoundsInScreen(bounds);
        AccessibilityNodeInfo last = footer.getChild(footer.getChildCount() - 1);
        if (last == null || !last.isVisibleToUser() ||
            last.getText() != null || last.getContentDescription() != null ||
            last.getViewIdResourceName() != null &&
                !last.getViewIdResourceName().isEmpty()) return null;
        Rect slot = new Rect();
        last.getBoundsInScreen(slot);
        return matches(bounds.left, bounds.top, bounds.right, bounds.bottom,
            slot.left, slot.top, slot.right, slot.bottom,
            window.left, window.top, window.right, window.bottom) ? slot : null;
    }

    static boolean matches(int fl, int ft, int fr, int fb,
                           int sl, int st, int sr, int sb,
                           int wl, int wt, int wr, int wb) {
        int width = wr - wl;
        if (width <= 0 || wb <= wt || fr - fl < width * 3 / 4 ||
            fb - ft <= 0 || sr <= sl || sb <= st ||
            sl < fl || sr > fr || st < ft || sb > fb ||
            sl < fl + (fr - fl) * 3 / 4 ||
            sr - sl > width / 5 || sb - st > fb - ft) return false;
        // A clipped footer cannot be safely tapped or compared after Share closes.
        return fl >= wl && fr <= wr && ft >= wt && fb <= wb;
    }
}
