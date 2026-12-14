package com.codex.mediadownloader;

import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;

/** Read only the creator and caption of the currently opened Reel. */
final class InstagramReelPostIdentity {
    private InstagramReelPostIdentity() { }

    static InstagramReelView.Evidence read(AccessibilityNodeInfo root) {
        InstagramReelView.Evidence result = new InstagramReelView.Evidence();
        AccessibilityNodeInfo[] caption = { null };
        Rect bounds = new Rect();
        boolean complete = VisibleNodeWalker.walk(root, node -> {
            String id = node.getViewIdResourceName();
            if (id == null) return;
            boolean author = id.endsWith(":id/clips_author_username");
            if (!author && !id.endsWith(":id/clips_caption_component")) return;
            node.getBoundsInScreen(bounds);
            if (bounds.isEmpty()) return;
            if (author) result.creator(node.getText());
            else if (caption[0] != null) result.reject();
            else caption[0] = node;
        });
        if (!complete) result.reject();
        if (caption[0] != null && !MediaLinks.AMBIGUOUS.equals(result.key()) &&
                !VisibleNodeWalker.walk(caption[0], node ->
                    result.caption(node.getText(), node.getContentDescription()))) result.reject();
        return result;
    }
}
