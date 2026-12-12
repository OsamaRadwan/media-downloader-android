package com.codex.mediadownloader;

import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;

/** Threads' source Share sheet can put Copy behind Android's More chooser. */
final class ThreadsShareVia {
    private static final String THREADS = "com.instagram.barcelona";
    private static final String CHOOSER = "com.android.intentresolver";

    private ThreadsShareVia() { }

    static AccessibilityNodeInfo findMore(AccessibilityNodeInfo root) {
        if (!packageIs(root, THREADS)) return null;
        Rect window = bounds(root);
        AccessibilityNodeInfo[] match = new AccessibilityNodeInfo[1];
        boolean[] ambiguous = { false };
        boolean complete = VisibleNodeWalker.walk(root, node -> {
            if (!"post_share_sheet_share_via_button".equals(
                    string(node.getViewIdResourceName())) ||
                !node.isClickable() || !Rect.intersects(window, bounds(node))) return;
            // The resource ID identifies the Share via action across locales.
            // Require a single visible action, then confirm the chooser's Copy ID.
            if (match[0] == null) match[0] = node;
            else ambiguous[0] = true;
        });
        return complete && !ambiguous[0] ? match[0] : null;
    }

    static boolean chooserHasCopy(AccessibilityNodeInfo root) {
        if (!packageIs(root, CHOOSER)) return false;
        Rect window = bounds(root);
        boolean[] found = { false };
        boolean complete = VisibleNodeWalker.walk(root, node -> {
            if ("com.android.intentresolver:id/copy".equals(
                    string(node.getViewIdResourceName())) &&
                node.isClickable() && Rect.intersects(window, bounds(node)))
                found[0] = true;
        });
        return complete && found[0];
    }

    private static boolean packageIs(AccessibilityNodeInfo root, String expected) {
        return root != null && root.getPackageName() != null &&
            expected.contentEquals(root.getPackageName());
    }

    private static Rect bounds(AccessibilityNodeInfo node) {
        Rect result = new Rect();
        node.getBoundsInScreen(result);
        return result;
    }

    private static String string(CharSequence value) {
        return value == null ? "" : value.toString();
    }
}
