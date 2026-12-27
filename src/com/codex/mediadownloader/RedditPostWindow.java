package com.codex.mediadownloader;

import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import static com.codex.mediadownloader.ControlWindow.resource;
import static com.codex.mediadownloader.ControlWindow.string;
import static com.codex.mediadownloader.ControlWindow.visible;
import static com.codex.mediadownloader.RedditSelection.Kind;

/** Called on an explicit arrow press, after the shared targeting engine picked one owner. */
final class RedditPostWindow {
    private static final Pattern SUB = Pattern.compile("(?i)^(?:r slash |r/)([a-z0-9_]{2,32})$");
    private static final Pattern AUTHOR = Pattern.compile("(?i)^(?:u/)?([a-z0-9_-]{2,32}), post creator$");
    private String title, creator, community;
    private int remaining = 32;
    private boolean ambiguous;

    private RedditPostWindow() { }

    static RedditSelection selected(AccessibilityNodeInfo owner) {
        if (owner == null || !PublicSource.REDDIT.packageName.contentEquals(string(owner.getPackageName())) ||
            !visible(owner, owner)) return null;
        try {
            if ("post_unit".equals(resource(owner))) return feed(owner);
            if ("video_metadata".equals(resource(owner))) return new RedditPostWindow().viewer(owner);
        } catch (RuntimeException changed) { /* Normal link resolution remains available. */ }
        return null;
    }

    private static RedditSelection feed(AccessibilityNodeInfo owner) {
        if (owner.getChildCount() > 32) return null;
        String summary = null;
        Kind kind = null;
        Rect image = new Rect();
        for (int i = 0; i < owner.getChildCount(); i++) {
            AccessibilityNodeInfo child = owner.getChild(i);
            if (!visible(child, owner)) continue;
            String role = resource(child);
            if ("post_footer".equals(role)) summary = RedditFooterSharePolicy.postKey(child);
            if ("post_self_image".equals(role)) {
                kind = Kind.PHOTO;
                child.getBoundsInScreen(image);
            }
            if ("post_self_video".equals(role)) kind = Kind.VIDEO;
            if ("post_image_gallery".equals(role) || "post_self_gallery".equals(role)) kind = Kind.GALLERY;
        }
        Rect bounds = new Rect();
        owner.getBoundsInScreen(bounds);
        if (image.top <= bounds.top || image.bottom >= bounds.bottom) image.setEmpty();
        return RedditSelection.feed(summary, kind, System.currentTimeMillis() / 1000, image.width(), image.height());
    }

    private RedditSelection viewer(AccessibilityNodeInfo owner) {
        Kind kind = null;
        AccessibilityNodeInfo screen = owner;
        for (int up = 0; up < 8 && visible(screen, owner); up++, screen = screen.getParent()) {
            String id = resource(screen);
            if ("fbp_image_screen".equals(id)) kind = Kind.PHOTO;
            if ("fbp_video".equals(id) || "fbp_video_screen".equals(id)) kind = Kind.VIDEO;
            if ("fbp_gallery_screen".equals(id)) kind = Kind.GALLERY;
            if ("fbp_screen".equals(id)) break;
        }
        if (!"fbp_screen".equals(resource(screen))) return null;
        if (kind == Kind.PHOTO && child(owner, "gallery_indicator") != null) kind = Kind.GALLERY;
        read(child(owner, "video_text_content"), owner, 0, false);
        read(child(screen, "fbp_header"), owner, 0, true);
        return ambiguous ? null : RedditSelection.viewer(community, title, creator, kind);
    }

    private static AccessibilityNodeInfo child(AccessibilityNodeInfo parent, String role) {
        if (parent == null || parent.getChildCount() > 12) return null;
        AccessibilityNodeInfo found = null;
        for (int i = 0; i < parent.getChildCount(); i++) {
            AccessibilityNodeInfo child = parent.getChild(i);
            if (visible(child, parent) && role.equals(resource(child))) {
                if (found != null) return null;
                found = child;
            }
        }
        return found;
    }

    private void read(AccessibilityNodeInfo n, AccessibilityNodeInfo owner, int depth, boolean header) {
        if (ambiguous || !visible(n, owner) || n.isPassword() || n.isEditable()) return;
        if (--remaining < 0 || depth > 5 || n.getChildCount() > 10) { ambiguous = true; return; }
        String label = string(n.getContentDescription()).trim();
        if (header) {
            Matcher sub = SUB.matcher(label);
            if (sub.matches()) { ambiguous = community != null; community = sub.group(1); }
        } else if (label.startsWith("Post title, ")) {
            ambiguous = title != null;
            title = label.substring("Post title, ".length());
        } else {
            Matcher author = AUTHOR.matcher(label);
            if (author.matches()) { ambiguous = creator != null; creator = author.group(1); }
        }
        for (int i = 0; i < n.getChildCount(); i++) read(n.getChild(i), owner, depth + 1, header);
    }
}
