package com.codex.mediadownloader;

import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;

/** Transient visible Home-post clue used only while checking a Share action. */
final class InstagramFeedPostIdentity {
    private InstagramFeedPostIdentity() { }

    /** A media-child clue can detect a recycled feed node during Share reveal. */
    static String visibleMediaKey(AccessibilityNodeInfo media) {
        if (media == null) return "";
        Rect mediaBounds = new Rect();
        media.getBoundsInScreen(mediaBounds);
        if (mediaBounds.isEmpty()) return "";
        final String[] key = { "" };
        final boolean[] ambiguous = { false };
        boolean complete = VisibleNodeWalker.walk(media, node -> {
            if (node == media || node.getContentDescription() == null) return;
            Rect bounds = new Rect();
            node.getBoundsInScreen(bounds);
            if (bounds.width() < mediaBounds.width() * 3 / 4 ||
                bounds.height() < mediaBounds.height() * 3 / 4) return;
            String value = node.getContentDescription().toString().trim();
            if (value.isEmpty()) return;
            if (!key[0].isEmpty() && !key[0].equals(value)) ambiguous[0] = true;
            key[0] = value;
        });
        return complete && !ambiguous[0] ? key[0] : "";
    }

    static String visiblePostKey(AccessibilityNodeInfo root,
                                 AccessibilityNodeInfo share) {
        if (root == null || share == null) return "";
        Rect shareBounds = new Rect();
        share.getBoundsInScreen(shareBounds);
        if (shareBounds.isEmpty()) return "";
        Rect window = new Rect();
        root.getBoundsInScreen(window);
        boolean postAction = InstagramFeedSharePolicy.postAction(string(share.getViewIdResourceName()),
            ShareButton.description(share), string(share.getText()));
        final Rect[] mediaColumn = { null };
        boolean mediaComplete = VisibleNodeWalker.walk(root, node -> {
            String id = string(node.getViewIdResourceName());
            if (!InstagramFeedSharePolicy.isHomeMediaGroupId(id)) return;
            Rect bounds = new Rect();
            node.getBoundsInScreen(bounds);
            if (!node.isVisibleToUser() || bounds.isEmpty() ||
                !InstagramFeedSharePolicy.matchesMediaColumn(
                    postAction,
                    shareBounds.centerX(), shareBounds.top,
                    window.top, window.bottom, bounds.left, bounds.top,
                    bounds.right, bounds.bottom)) return;
            if (mediaColumn[0] == null || bounds.width() < mediaColumn[0].width())
                mediaColumn[0] = bounds;
        });
        if (!mediaComplete) return "";
        final int[] closestBottom = { Integer.MIN_VALUE };
        final String[] key = { "" };
        boolean complete = VisibleNodeWalker.walk(root, node -> {
            String id = node.getViewIdResourceName();
            if (id == null || !id.endsWith(":id/row_feed_profile_header") ||
                node.getContentDescription() == null) return;
            Rect bounds = new Rect();
            node.getBoundsInScreen(bounds);
            if (bounds.isEmpty() || bounds.bottom > shareBounds.top ||
                bounds.bottom <= closestBottom[0]) return;
            if (mediaColumn[0] != null &&
                !InstagramFeedSharePolicy.headerInMediaColumn(
                    bounds.left, bounds.right,
                    mediaColumn[0].left, mediaColumn[0].right)) return;
            if (mediaColumn[0] == null &&
                !InstagramFeedSharePolicy.headerContainsShare(
                    bounds.left, bounds.right, shareBounds.centerX())) return;
            closestBottom[0] = bounds.bottom;
            key[0] = node.getContentDescription().toString().trim();
        });
        if (!complete) return "";
        return InstagramFeedSharePolicy.transientPostKey(key[0],
            visibleCaptionFooter(share, shareBounds));
    }

    /** The footer is the Share row's own container, so a neighboring post is excluded. */
    private static String visibleCaptionFooter(AccessibilityNodeInfo share,
                                               Rect shareBounds) {
        AccessibilityNodeInfo footer = share.getParent();
        for (int depth = 0; footer != null && depth < 4;
             depth++, footer = footer.getParent()) {
            Rect bounds = new Rect();
            footer.getBoundsInScreen(bounds);
            if (bounds.isEmpty() || bounds.top > shareBounds.top ||
                bounds.bottom <= shareBounds.bottom + 12 ||
                bounds.height() > shareBounds.height() * 4) continue;
            final String[] caption = { "" };
            final String[] account = { "" };
            final boolean[] ambiguous = { false };
            boolean complete = VisibleNodeWalker.walk(footer, node -> {
                if (!"com.instagram.ui.widget.textview.IgTextLayoutView".equals(
                    string(node.getClassName()))) return;
                Rect captionBounds = new Rect();
                node.getBoundsInScreen(captionBounds);
                if (captionBounds.isEmpty() ||
                    captionBounds.top < shareBounds.bottom ||
                    captionBounds.bottom > bounds.bottom) return;
                String value = string(node.getText()).trim();
                if (value.isEmpty()) return;
                String visibleAccount = captionAccount(node);
                if (visibleAccount.isEmpty()) return;
                if (!caption[0].isEmpty()) ambiguous[0] = true;
                caption[0] = value;
                account[0] = visibleAccount;
            });
            return complete && !ambiguous[0] && !account[0].isEmpty() ?
                "caption:" + account[0] + "\u001f" + caption[0] : "";
        }
        return "";
    }

    private static String captionAccount(AccessibilityNodeInfo caption) {
        for (int i = 0; i < caption.getChildCount(); i++) {
            AccessibilityNodeInfo child = caption.getChild(i);
            if (child != null && child.isVisibleToUser() &&
                "android.widget.Button".equals(string(child.getClassName()))) {
                String account = string(child.getContentDescription()).trim();
                if (!account.isEmpty()) return account;
            }
        }
        return "";
    }

    private static String string(CharSequence value) {
        return value == null ? "" : value.toString();
    }
}
