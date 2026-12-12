package com.codex.mediadownloader;

import java.util.List;

/** Selects one large feed item containing the current floating button. */
final class VisiblePostSelection {
    private VisiblePostSelection() { }

    static int choose(int left, int top, int right, int bottom, int buttonX, int buttonY,
                      List<int[]> posts) {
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
            if (visibleRight - visibleLeft < width * 3 / 4 ||
                visibleBottom - visibleTop < height / 3 ||
                buttonX < visibleLeft || buttonX >= visibleRight ||
                buttonY < visibleTop || buttonY >= visibleBottom) continue;
            if (selected >= 0) return -1;
            selected = i;
        }
        return selected;
    }
}
