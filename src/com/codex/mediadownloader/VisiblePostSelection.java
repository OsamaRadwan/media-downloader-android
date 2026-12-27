package com.codex.mediadownloader;

import java.util.List;

/** Selects one unambiguous feed item containing the current floating button. */
final class VisiblePostSelection {
    private VisiblePostSelection() { }

    // A settled, full-page item is eligible for independent position evidence.
    // A row in a list or an item midway through a swipe is not.
    static boolean fillsPager(ControlTargeting.Box window, ControlTargeting.Box pager,
                              ControlTargeting.Box item) {
        return window != null && window.contains(pager) && item != null && item.same(pager) &&
            pager.w == window.w && pager.h >= window.h * 3 / 4;
    }

    // Apply the same size test while walking from a control to its owning
    // post and when selecting that post. A short toolbar cannot own the media.
    static boolean largeEnough(int width, int height, int visibleWidth, int visibleHeight) {
        return width > 0 && height > 0 && visibleWidth >= width * 3 / 4 && visibleHeight >= height / 3;
    }

    // A clipped card can be too short to own a post. Its next ancestor may
    // span several whole cards. Such a container cannot become a single item.
    static boolean ownsOneAction(int left, int top, int right, int bottom, List<int[]> centers) {
        int count = 0;
        for (int[] point : centers) {
            if (point[0] >= left && point[0] < right && point[1] >= top && point[1] < bottom &&
                ++count > 1) return false;
        }
        return count == 1;
    }

    static int choose(int left, int top, int right, int bottom, int buttonX, int buttonY,
                      List<int[]> posts) {
        return choose(left, top, right, bottom, buttonX, buttonY, posts, null);
    }

    // A short card needs stronger ownership evidence than just a bounding box.
    // Ask only for a complete, wide card directly under the button. Other posts
    // still participate in the ambiguity check even after this succeeds.
    static int choose(int left, int top, int right, int bottom, int buttonX, int buttonY,
                      List<int[]> posts, java.util.function.IntPredicate verifiedPhoto) {
        if (right <= left || bottom <= top || posts == null) return -1;
        int selected = -1;
        int width = right - left;
        int height = bottom - top;
        for (int i = 0; i < posts.size(); i++) {
            int[] post = posts.get(i);
            if (post == null || post.length != 4) continue;
            int visibleLeft = Math.max(left, post[0]);
            int visibleTop = Math.max(top, post[1]);
            int visibleRight = Math.min(right, post[2]);
            int visibleBottom = Math.min(bottom, post[3]);
            if (buttonX < visibleLeft || buttonX >= visibleRight ||
                buttonY < visibleTop || buttonY >= visibleBottom) continue;
            if (!largeEnough(width, height, visibleRight - visibleLeft, visibleBottom - visibleTop) &&
                    (verifiedPhoto == null || visibleRight - visibleLeft < width * 3 / 4 ||
                     visibleLeft != post[0] || visibleTop != post[1] ||
                     visibleRight != post[2] || visibleBottom != post[3] ||
                     !verifiedPhoto.test(i))) continue;
            if (selected >= 0) return -1;
            selected = i;
        }
        return selected;
    }
}
