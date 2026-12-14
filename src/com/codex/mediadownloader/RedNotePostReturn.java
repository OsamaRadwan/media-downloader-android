package com.codex.mediadownloader;

import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.util.List;

/** One observation of the opened post after Copy. Never inspect or close a covered sheet. */
enum RedNotePostReturn {
    WAIT, CLOSED, MATCH, RETURNED_WITHOUT_CLUE, CHANGED;

    static final class Target {
        final boolean videoFeed;
        final String clue;

        Target(boolean videoFeed, String clue) {
            this.videoFeed = videoFeed;
            this.clue = clue;
        }
    }

    static RedNotePostReturn check(List<AccessibilityWindowInfo> windows, AccessibilityNodeInfo active,
                                   Target expected, boolean alreadyClosed) throws Exception {
        String source = SourceControlCatalog.REDNOTE;
        AccessibilityWindowInfo highest = null;
        for (AccessibilityWindowInfo window : windows) {
            if (window.getType() == AccessibilityWindowInfo.TYPE_APPLICATION &&
                (highest == null || window.getLayer() > highest.getLayer())) highest = window;
        }
        if (highest == null || expected == null) return WAIT;
        // During dismissal the window list may still label the old sheet
        // focused even though Android has no active root. Inspect only the
        // live, returned application window and never issue another Close.
        if (alreadyClosed && (active == null || active.getWindowId() != highest.getId() ||
            !highest.isFocused() || !highest.isActive() || !active.refresh() ||
            !active.isVisibleToUser())) return WAIT;
        AccessibilityNodeInfo top = alreadyClosed ? active : highest.getRoot();
        if (top == null || top.getPackageName() == null ||
            !source.contentEquals(top.getPackageName())) return WAIT;
        AccessibilityNodeInfo close = RepresentativePostNavigator.redNoteShareClose(top, source);
        if (close != null) {
            if (alreadyClosed) return WAIT;
            if (!close.performAction(AccessibilityNodeInfo.ACTION_CLICK))
                throw new Exception("Could not close RedNote Share sheet safely");
            return CLOSED;
        }
        if (visible(top, "shareTitle") || visible(top, "shareRootContainer")) return WAIT;
        boolean detail = visible(top, "noteDetailRoot");
        boolean video = visible(top, "matrix_video_feed_note_detail_list");
        if (detail == video) return WAIT;
        if (video != expected.videoFeed) return CHANGED;
        // Returning to the same viewer is weaker evidence than a matching post.
        // The service also checks feed movement and a fresh link from this source.
        if (expected.clue.isEmpty()) return RETURNED_WITHOUT_CLUE;
        String key = video ? RedNotePostIdentity.visibleVideoCreatorCaption(top)
            : RedNotePostIdentity.visibleTitleAndAccount(top);
        if (key.isEmpty()) return WAIT;
        return RedNotePostMotionGuard.changedVisiblePost(expected.clue, key) ? CHANGED : MATCH;
    }

    private static boolean visible(AccessibilityNodeInfo root, String id) {
        List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByViewId(
            SourceControlCatalog.REDNOTE + ":id/" + id);
        if (nodes != null) for (AccessibilityNodeInfo node : nodes)
            if (node != null && node.isVisibleToUser()) return true;
        return false;
    }
}
