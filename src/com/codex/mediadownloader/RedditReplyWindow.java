package com.codex.mediadownloader;

import android.os.SystemClock;
import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.List;
import static com.codex.mediadownloader.ControlWindow.resource;
import static com.codex.mediadownloader.ControlWindow.visible;

/** Main-thread handoff. Read only the selected comment header and the system link preview. */
final class RedditReplyWindow {
    private static final RedditReplyShare selected = new RedditReplyShare();
    private RedditReplyWindow() { }

    static void reset() { selected.clear(); }
    static boolean pending() { return selected.pending(SystemClock.elapsedRealtime()); }
    static boolean awaitingPreview() { return selected.awaitingPreview(SystemClock.elapsedRealtime()); }
    static String consume(String link) { return selected.consume(link, SystemClock.elapsedRealtime()); }

    /** The comment header can identify the original even when the open GIF
     * viewer shares only a resized external preview. Never retain UI nodes. */
    static final class Attachment {
        final int window;
        final String url;
        final Rect header;
        final int actionsTop;
        Attachment(int window, String url, Rect bounds, int actionsTop) {
            this.window = window;
            this.url = url;
            this.header = bounds;
            this.actionsTop = actionsTop;
        }
        boolean matches(Attachment other) {
            return other != null && window == other.window && actionsTop == other.actionsTop &&
                url.equals(other.url) && header.equals(other.header);
        }
        boolean covers(int top, int bottom) {
            int center = top + (bottom - top) / 2;
            return top < bottom && center >= header.top && center < header.bottom && bottom <= actionsTop;
        }
    }

    static Attachment observe(AccessibilityNodeInfo sheet, int window) {
        long now = SystemClock.elapsedRealtime();
        if (sheet == null) { selected.uncovered(window, now); return null; }
        if (!"bottom_sheet_layout".equals(resource(sheet)) || sheet.getWindowId() != window ||
            !PublicSource.REDDIT.packageName.contentEquals(sheet.getPackageName())) {
            reset();
            return null;
        }
        Header header = new Header();
        if (!header.inspect(sheet, sheet, 0)) { reset(); return null; }
        if (header.actions && !header.share && header.summary != null) {
            selected.menu(header.summary, window, now);
            String original = RedditReplyShare.attachment(header.summary);
            if (original != null && !header.bounds.isEmpty() && header.bounds.bottom <= header.actionsTop)
                return new Attachment(window, original, header.bounds, header.actionsTop);
        } else if (header.share && !header.actions && header.summary == null)
            selected.sheet(window, now);
        else reset();
        return null;
    }

    static Attachment inspect(AccessibilityNodeInfo root, ControlProfile profile) {
        Attachment[] result = {null};
        GenericControlResolver.screen(root, profile, sheet -> result[0] = observe(sheet, root.getWindowId()));
        return result[0];
    }

    private static final class Header {
        int remaining = 24;
        String summary;
        boolean actions, share;
        final Rect bounds = new Rect();
        int actionsTop;

        boolean inspect(AccessibilityNodeInfo parent, AccessibilityNodeInfo sheet, int depth) {
            if (depth > 4 || parent.getChildCount() > 8) return false;
            for (int i = 0; i < parent.getChildCount(); i++) {
                if (--remaining < 0) return false;
                AccessibilityNodeInfo child = parent.getChild(i);
                if (!visible(child, sheet) || child.isEditable() || child.isPassword()) continue;
                String id = resource(child);
                // Stop at the container. No need to read the action or destination list.
                if ("share_bottom_sheet".equals(id)) {
                    if (share) return false;
                    share = true;
                } else if ("action_item_list".equals(id)) {
                    if (actions) return false;
                    actions = true;
                    Rect list = new Rect();
                    child.getBoundsInScreen(list);
                    actionsTop = list.top;
                } else if (!child.isClickable()) {
                    if (depth == 1 && child.getContentDescription() != null) {
                        if (summary != null) return false;
                        summary = child.getContentDescription().toString();
                        child.getBoundsInScreen(bounds);
                    }
                    if (child.getChildCount() > 0 && !inspect(child, sheet, depth + 1)) return false;
                }
            }
            return true;
        }
    }

    static void chooser(AccessibilityNodeInfo root) {
        if (!awaitingPreview() || root == null ||
            !ControlWindow.resolverPackage(ControlWindow.string(root.getPackageName()))) return;
        List<AccessibilityNodeInfo> lines = root.findAccessibilityNodeInfosByViewId("android:id/content_preview_text");
        if (lines == null || lines.isEmpty()) return;
        if (lines.size() != 1 || lines.get(0) == null) { reset(); return; }
        AccessibilityNodeInfo line = lines.get(0);
        int window = root.getWindowId();
        if (line.isEditable() || line.isPassword() || line.getWindowId() != window ||
            !ControlWindow.string(root.getPackageName()).equals(ControlWindow.string(line.getPackageName())) ||
            !ControlWindow.chooser(root)) { reset(); return; }
        String text = visible(line, root) ? ControlWindow.string(line.getText()).trim() : "";
        long now = SystemClock.elapsedRealtime();
        if (text.isEmpty()) selected.loadingPreview(window, now);
        else selected.preview(text, window, now);
    }
}
