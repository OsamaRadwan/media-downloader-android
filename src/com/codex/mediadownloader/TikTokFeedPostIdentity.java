package com.codex.mediadownloader;

import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;

/** Transient visible-post clue shared by TikTok calibration and download taps. */
final class TikTokFeedPostIdentity {
    private TikTokFeedPostIdentity() { }

    static String visibleCreatorCaption(AccessibilityNodeInfo node) {
        AccessibilityNodeInfo post = node;
        for (int depth = 0; post != null && depth < 24; depth++, post = post.getParent()) {
            String id = post.getViewIdResourceName();
            if (id == null || !id.endsWith(":id/view_rootview")) continue;
            Rect bounds = new Rect();
            post.getBoundsInScreen(bounds);
            if (bounds.isEmpty()) return "";
            String[] parts = new String[2];
            boolean[] ambiguous = new boolean[1];
            boolean complete = VisibleNodeWalker.walk(post, child -> {
                String childId = child.getViewIdResourceName();
                int index = childId == null ? -1 :
                    childId.endsWith(":id/title") ? 0 :
                    childId.endsWith(":id/desc") ? 1 : -1;
                if (index < 0 || child.getText() == null) return;
                String text = child.getText().toString().trim();
                if (text.isEmpty()) return;
                if (parts[index] != null && !parts[index].equals(text))
                    ambiguous[0] = true;
                else parts[index] = text;
            });
            return !complete || ambiguous[0] || parts[1] == null ? "" :
                (parts[0] == null ? "" : parts[0]) + "\u001f" + parts[1];
        }
        return "";
    }
}
