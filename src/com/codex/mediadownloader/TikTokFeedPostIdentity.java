package com.codex.mediadownloader;

import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;

/** Transient visible-post clue shared by TikTok calibration and download taps. */
final class TikTokFeedPostIdentity {
    private TikTokFeedPostIdentity() { }

    /** A player sometimes exposes the media through one full-area text or
     * accessibility label. Ignore controls, subtitles and playback counters. */
    static String playerClue(AccessibilityNodeInfo player) {
        if (player == null) return "";
        Rect frame = new Rect();
        player.getBoundsInScreen(frame);
        if (frame.isEmpty()) return "";
        String[] clue = {""};
        boolean[] competing = {false};
        boolean complete = VisibleNodeWalker.walk(player, n -> {
            if (n.isClickable() || n.isEditable() || n.getChildCount() != 0) return;
            Rect box = new Rect();
            n.getBoundsInScreen(box);
            if (box.width() < frame.width() / 2 || box.height() < frame.height() / 2) return;
            CharSequence label = n.getContentDescription() == null ? n.getText() : n.getContentDescription();
            if (label == null || label.length() > 512) return;
            String text = label.toString().trim();
            if (text.isEmpty() || text.matches("[\\p{N} :/.\\-]+")) return;
            if (!clue[0].isEmpty() && !clue[0].equals(text)) competing[0] = true;
            else clue[0] = text;
        });
        return !complete || competing[0] ? "" : clue[0];
    }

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
