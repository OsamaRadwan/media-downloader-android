package com.codex.mediadownloader;

import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;

/** Transient creator/caption clue for the currently opened Reel. */
final class InstagramReelPostIdentity {
    private InstagramReelPostIdentity() { }

    static String visibleCreatorCaption(AccessibilityNodeInfo root) {
        if (root == null) return "";
        final String[] creator = { "" };
        final AccessibilityNodeInfo[] captionNode = { null };
        final boolean[] ambiguous = { false };
        boolean complete = VisibleNodeWalker.walk(root, node -> {
            String id = node.getViewIdResourceName();
            if (id == null) return;
            Rect bounds = new Rect();
            node.getBoundsInScreen(bounds);
            if (bounds.isEmpty()) return;
            if (id.endsWith(":id/clips_author_username")) {
                String value = node.getText() == null ? "" :
                    node.getText().toString().trim();
                if (value.isEmpty()) return;
                if (!creator[0].isEmpty() && !creator[0].equals(value))
                    ambiguous[0] = true;
                else creator[0] = value;
            } else if (id.endsWith(":id/clips_caption_component")) {
                if (captionNode[0] != null) ambiguous[0] = true;
                else captionNode[0] = node;
            }
        });
        if (!complete || ambiguous[0] || creator[0].isEmpty() ||
            captionNode[0] == null) return "";
        final String[] caption = { "" };
        boolean captionComplete = VisibleNodeWalker.walk(captionNode[0], node -> {
            String value = node.getContentDescription() == null ? "" :
                node.getContentDescription().toString().trim();
            if (value.isEmpty() && node.getText() != null)
                value = node.getText().toString().trim();
            if (value.isEmpty()) return;
            if (!caption[0].isEmpty() && !caption[0].equals(value))
                ambiguous[0] = true;
            else caption[0] = value;
        });
        return !captionComplete || ambiguous[0] || caption[0].isEmpty() ? "" :
            creator[0] + "\u001f" + caption[0];
    }
}
