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

    /** A structural fallback is opt-in. It never treats a whole clickable post as Share. */
    static AccessibilityNodeInfo action(ControlProfile profile, AccessibilityNodeInfo post, Rect frame) {
        if (profile == null || post == null || !post.isVisibleToUser() || !post.isEnabled() ||
            !profile.matches(ControlProfile.Mark.ROW_CONTAINER, post.getViewIdResourceName()) ||
            !profile.app.contentEquals(ControlWindow.string(post.getPackageName())) ||
            post.getChildCount() > 32) return null;
        AccessibilityNodeInfo footer = null;
        for (int i = 0; i < post.getChildCount(); i++) {
            AccessibilityNodeInfo child = post.getChild(i);
            if (child == null || !profile.matches(ControlProfile.Mark.ROW_FOOTER,
                child.getViewIdResourceName())) continue;
            if (footer != null) return null;
            footer = child;
        }
        if (footer == null || !footer.isEnabled() || !profile.matches(ControlProfile.Mark.ROW_SUMMARY, postKey(footer)) ||
            liveShareSlot(footer, frame) == null) return null;
        AccessibilityNodeInfo glyph = footer.getChild(footer.getChildCount() - 1);
        if (glyph == null || !glyph.isEnabled() || glyph.isEditable() || glyph.isPassword() ||
            glyph.getChildCount() != 0 || !profile.app.equals(ControlWindow.string(glyph.getPackageName()))) return null;
        AccessibilityNodeInfo owner = LiveControl.owner(glyph);
        return owner == null || glyph.equals(owner) ? glyph : null;
    }

    static boolean photoUnderButton(ControlProfile profile, AccessibilityNodeInfo post, Rect frame, Rect button) {
        AccessibilityNodeInfo share = action(profile, post, frame);
        if (share == null) return false;
        AccessibilityNodeInfo footer = share.getParent();
        if (footer == null) return false;
        Rect card = new Rect(), bar = new Rect(), image = null;
        post.getBoundsInScreen(card);
        footer.getBoundsInScreen(bar);
        if (!frame.contains(card) || !card.contains(bar)) return false;
        for (int i = 0; i < post.getChildCount(); i++) {
            AccessibilityNodeInfo child = post.getChild(i);
            if (child == null) continue;
            String role = child.getViewIdResourceName();
            if ("post_image_gallery".equals(role)) {
                // Use only the actual carousel, excluding the side margins and post controls.
                if (!ControlWindow.visible(child, post) || child.getChildCount() > 6) return false;
                AccessibilityNodeInfo carousel = null;
                for (int j = 0; j < child.getChildCount(); j++) {
                    AccessibilityNodeInfo slot = child.getChild(j);
                    if (!"post_image_gallery_carousel".equals(ControlWindow.resource(slot))) continue;
                    if (carousel != null) return false;
                    carousel = slot;
                }
                if (!ControlWindow.visible(carousel, post)) return false;
                child = carousel;
            } else if (!"post_self_image".equals(role)) continue;
            if (image != null || !child.isVisibleToUser() || !child.isEnabled() ||
                    !profile.app.equals(ControlWindow.string(child.getPackageName()))) return false;
            image = new Rect();
            child.getBoundsInScreen(image);
        }
        return image != null && card.contains(image) && image.bottom <= bar.top &&
            image.width() >= card.width() * 3 / 4 && image.contains(button.centerX(), button.centerY());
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
