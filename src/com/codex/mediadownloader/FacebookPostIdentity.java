package com.codex.mediadownloader;

import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;

/** Temporary visible text clue for discovery-only Facebook feed calibration. */
final class FacebookPostIdentity {
    private FacebookPostIdentity() { }

    static String visiblePostKey(AccessibilityNodeInfo share) {
        if (share == null || share.getPackageName() == null ||
            !"com.facebook.katana".contentEquals(share.getPackageName())) return "";
        AccessibilityNodeInfo row = share.getParent();
        AccessibilityNodeInfo post = row == null ? null : row.getParent();
        if (post == null) return "";
        Rect rowBounds = new Rect();
        Rect postBounds = new Rect();
        row.getBoundsInScreen(rowBounds);
        post.getBoundsInScreen(postBounds);
        if (rowBounds.isEmpty() || postBounds.isEmpty() ||
            postBounds.width() < rowBounds.width() * 3 / 4 ||
            postBounds.top >= rowBounds.top) return "";
        String[] first = { "" };
        String[] second = { "" };
        int[] firstBottom = { -1 };
        boolean complete = VisibleNodeWalker.walk(post, node -> {
            if (node == post || node.getText() == null ||
                node.getPackageName() == null ||
                !"com.facebook.katana".contentEquals(node.getPackageName())) return;
            Rect bounds = new Rect();
            node.getBoundsInScreen(bounds);
            if (bounds.isEmpty() || bounds.bottom >= rowBounds.top) return;
            String value = node.getText().toString().trim();
            if (first[0].isEmpty()) {
                if (value.length() >= 2 && value.length() <= 120 &&
                    bounds.top - postBounds.top <= 220 &&
                    bounds.width() <= postBounds.width() * 2 / 3) {
                    first[0] = value;
                    firstBottom[0] = bounds.bottom;
                }
            } else if (second[0].isEmpty() && value.length() >= 12 &&
                value.length() <= 500 && !value.equals(first[0]) &&
                bounds.top - firstBottom[0] <= 400 &&
                bounds.width() >= postBounds.width() / 3) {
                second[0] = value;
            }
        });
        return complete && !second[0].isEmpty() ?
            first[0] + "\u001f" + second[0] : "";
    }
}
