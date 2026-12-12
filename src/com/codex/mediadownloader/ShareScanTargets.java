package com.codex.mediadownloader;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/** Stable identities for a small set of visible Share actions. */
final class ShareScanTargets {
    private ShareScanTargets() { }

    static final class Box {
        final int left, top, right, bottom;

        Box(int left, int top, int right, int bottom) {
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }

        boolean near(Box other) {
            if (other == null || right <= left || bottom <= top ||
                other.right <= other.left || other.bottom <= other.top) return false;
            int tolerance = Math.max(16, (bottom - top) / 5);
            return Math.abs(left - other.left) <= tolerance &&
                Math.abs(top - other.top) <= tolerance &&
                Math.abs(right - other.right) <= tolerance &&
                Math.abs(bottom - other.bottom) <= tolerance;
        }
    }

    static String key(String id, String label) {
        if (id != null && !id.isEmpty()) return "id:" + id;
        return label == null || label.isEmpty() ? "" : "label:" + label;
    }

    static boolean completePostKeys(List<String> keys, int count) {
        if (keys == null || count <= 0 || keys.size() != count) return false;
        for (String key : keys)
            if (key == null || key.isEmpty()) return false;
        return true;
    }

    /** A lone, labeled full-screen toolbar Share is tied to the current viewer. */
    static boolean singleRedNoteVideoToolbar(int count, String id, String label) {
        return count == 1 && id != null && id.endsWith(":id/navBarShareBtn") &&
            label != null && !label.isEmpty();
    }

    static boolean same(List<String> oldBounds, List<String> oldKeys,
                        List<String> newBounds, List<String> newKeys) {
        if (oldBounds == null || oldKeys == null || newBounds == null || newKeys == null ||
            oldBounds.size() != oldKeys.size() ||
            oldBounds.size() != newBounds.size() ||
            newBounds.size() != newKeys.size()) return false;
        Map<String, String> current = new HashMap<>();
        for (int i = 0; i < newBounds.size(); i++) {
            if (newKeys.get(i).isEmpty() ||
                current.put(newBounds.get(i), newKeys.get(i)) != null) return false;
        }
        for (int i = 0; i < oldBounds.size(); i++)
            if (!oldKeys.get(i).equals(current.remove(oldBounds.get(i)))) return false;
        return current.isEmpty();
    }

    private static String actionKey(String post, String selector) {
        return post + "\u0000" + selector;
    }

    /** Two indistinguishable actions cannot settle even on a motionless screen. */
    static boolean hasDuplicatePostAction(List<String> posts, List<String> selectors) {
        if (posts.size() < 2 || posts.size() != selectors.size()) return false;
        HashSet<String> seen = new HashSet<>();
        for (int i = 0; i < posts.size(); i++) {
            if (posts.get(i).isEmpty() || selectors.get(i).isEmpty()) continue;
            if (!seen.add(actionKey(posts.get(i), selectors.get(i)))) return true;
        }
        return false;
    }

    /** Accept a small feed reflow only when every action still belongs to its post. */
    static boolean samePostActions(List<Box> oldBounds, List<String> oldKeys,
                                   List<String> oldPosts, List<Box> newBounds,
                                   List<String> newKeys, List<String> newPosts) {
        if (oldBounds == null || oldKeys == null || oldPosts == null ||
            newBounds == null || newKeys == null || newPosts == null ||
            oldBounds.isEmpty() || oldBounds.size() != oldKeys.size() ||
            oldBounds.size() != oldPosts.size() ||
            oldBounds.size() != newBounds.size() ||
            newBounds.size() != newKeys.size() ||
            newBounds.size() != newPosts.size()) return false;
        Map<String, Box> current = new HashMap<>();
        for (int i = 0; i < newBounds.size(); i++) {
            if (newKeys.get(i).isEmpty() || newPosts.get(i).isEmpty() ||
                current.put(actionKey(newPosts.get(i), newKeys.get(i)),
                    newBounds.get(i)) != null) return false;
        }
        for (int i = 0; i < oldBounds.size(); i++) {
            if (oldKeys.get(i).isEmpty() || oldPosts.get(i).isEmpty() ||
                !oldBounds.get(i).near(current.remove(
                    actionKey(oldPosts.get(i), oldKeys.get(i))))) return false;
        }
        return current.isEmpty();
    }
}
