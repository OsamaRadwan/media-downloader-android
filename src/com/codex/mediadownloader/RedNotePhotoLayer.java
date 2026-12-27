package com.codex.mediadownloader;

import android.util.Log;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.Collections;
import java.util.List;

import static com.codex.mediadownloader.ControlTargeting.Box;
import static com.codex.mediadownloader.ControlWindow.*;
import static com.codex.mediadownloader.SourceControlCatalog.REDNOTE;

/** The zoom layer can leave the entire underlying detail accessible, including
 * More. A visible detail alone does not mean that its controls are reachable. */
final class RedNotePhotoLayer {
    private static final String LAYOUT = REDNOTE + ":id/photoImageViewLayout";
    private static final String PHOTO = REDNOTE + ":id/photoImageView";

    private RedNotePhotoLayer() { }

    private static List<AccessibilityNodeInfo> nodes(AccessibilityNodeInfo root, String id) {
        List<AccessibilityNodeInfo> hits = root.findAccessibilityNodeInfosByViewId(id);
        return hits == null ? Collections.emptyList() : hits;
    }

    private static boolean large(AccessibilityNodeInfo node, AccessibilityNodeInfo root) {
        Box view = box(node), window = box(root);
        return view.w >= window.w * .9 && view.h >= window.h * .85;
    }

    static boolean covering(AccessibilityNodeInfo root) {
        for (AccessibilityNodeInfo node : nodes(root, LAYOUT)) {
            if (node != null && node.isVisibleToUser() && large(node, root) &&
                (node.isClickable() || under(node, "recyclerView"))) return true;
        }
        return false;
    }

    private static boolean under(AccessibilityNodeInfo child, String id) {
        String expected = REDNOTE + ":id/" + id;
        for (int i = 0; child != null && i < 16; i++, child = child.getParent())
            if (resource(child).equals(expected)) return true;
        return false;
    }

    private static AccessibilityNodeInfo one(AccessibilityNodeInfo root, String id) {
        AccessibilityNodeInfo found = null;
        for (AccessibilityNodeInfo node : nodes(root, id)) {
            if (!visible(node, root)) continue;
            if (found != null) return null;
            found = node;
        }
        return found;
    }

    static boolean zoomButton(AccessibilityNodeInfo node) {
        return resource(node).equals(LAYOUT) && node.isClickable();
    }

    static boolean image(AccessibilityNodeInfo node) { return resource(node).equals(PHOTO); }

    static AccessibilityNodeInfo zoom(AccessibilityNodeInfo root) {
        AccessibilityNodeInfo found = null;
        for (AccessibilityNodeInfo node : nodes(root, LAYOUT)) {
            if (!visible(node, root) || !large(node, root) || !zoomButton(node)) continue;
            if (found != null || !under(node, "recyclerView") || under(node, "noteDetailRoot")) return null;
            AccessibilityNodeInfo image = one(node, PHOTO);
            if (image == null || !box(node).contains(box(image))) return null;
            found = node;
        }
        return found != null && inFront(root, found) ? found : null;
    }

    static boolean sameDetail(AccessibilityNodeInfo root, String clue) {
        return !clue.isEmpty() && clue.equals(detailClue(root));
    }

    static String detailClue(AccessibilityNodeInfo root) {
        return one(root, REDNOTE + ":id/noteDetailRoot") == null ? "" :
            RedNotePostIdentity.visibleTitleAndAccount(root);
    }

    static AccessibilityNodeInfo embedded(AccessibilityNodeInfo root) {
        if (covering(root)) return null;
        for (AccessibilityNodeInfo sheet : nodes(root, REDNOTE + ":id/shareRootContainer"))
            if (sheet != null && sheet.isVisibleToUser()) return null;
        AccessibilityNodeInfo image = one(root, PHOTO);
        if (image == null || !under(image, "imageListView") || !under(image, "noteDetailRoot")) {
            Log.d("MediaDownloader", "Photo return has no unique embedded image");
            return null;
        }
        return inFront(root, image) ? image : null;
    }

    /** Some notes keep an empty badge slot over the list and an empty sticker
     * slot over the image. A populated or interactive slot is still a cover. */
    private static boolean emptyPhotoSlot(AccessibilityNodeInfo parent, AccessibilityNodeInfo branch,
                                          AccessibilityNodeInfo other) {
        boolean badge = resource(branch).equals(REDNOTE + ":id/imageListView") &&
            resource(other).equals(REDNOTE + ":id/floatContainer");
        boolean sticker = resource(parent).equals(LAYOUT) &&
            resource(branch).equals(REDNOTE + ":id/mediaContainer") &&
            resource(other).equals(REDNOTE + ":id/floatingStickerViewV2");
        return (badge || sticker) &&
            "android.widget.FrameLayout".contentEquals(string(other.getClassName())) &&
            box(branch).same(box(other)) && other.getChildCount() == 0 &&
            !other.isClickable() && !other.isLongClickable() && !other.isFocusable() &&
            !other.isScrollable() && string(other.getContentDescription()).isEmpty() &&
            string(other.getText()).isEmpty() && !other.getActionList().contains(
                AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK);
    }

    /** Window checks alone cannot detect an overlapping sibling in this same
     * window. A missing order or incomplete branch cannot justify a tap. */
    private static boolean inFront(AccessibilityNodeInfo root, AccessibilityNodeInfo node) {
        Box area = box(node);
        Box point = new Box(area.centerX(), area.centerY(), 1, 1);
        for (int depth = 0; depth < 24; depth++) {
            if (node.equals(root)) return true;
            AccessibilityNodeInfo parent = node.getParent();
            if (parent == null || !box(parent).contains(point) || parent.getChildCount() > 24) {
                Log.d("MediaDownloader", "Photo branch incomplete depth=" + depth);
                return false;
            }
            for (int i = 0; i < parent.getChildCount(); i++) {
                AccessibilityNodeInfo other = parent.getChild(i);
                if (other == null) {
                    Log.d("MediaDownloader", "Photo branch missing sibling depth=" + depth);
                    return false;
                }
                if (other.equals(node) || !other.isVisibleToUser() || !box(other).contains(point)) continue;
                if (emptyPhotoSlot(parent, node, other)) continue;
                if (other.getDrawingOrder() <= 0 || other.getDrawingOrder() >= node.getDrawingOrder()) {
                    Log.d("MediaDownloader", "Photo overlap depth=" + depth + " branch=" +
                        node.getDrawingOrder() + " peer=" + other.getDrawingOrder() +
                        " children=" + other.getChildCount() + " floatLayer=" +
                        resource(other).equals(REDNOTE + ":id/floatContainer"));
                    return false;
                }
            }
            node = parent;
        }
        return false;
    }
}
