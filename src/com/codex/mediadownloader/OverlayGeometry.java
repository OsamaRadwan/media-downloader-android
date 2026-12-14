package com.codex.mediadownloader;

/** Pixel coordinates for a button beside a letterboxed landscape video. */
final class OverlayGeometry {
    private OverlayGeometry() { }

    static int portraitY(int screenHeight, int visibleBottom, int firstRightControlTop,
                         int buttonHeight, int percent, int gap, boolean right) {
        int bottom = visibleBottom > 0 ? Math.min(screenHeight, visibleBottom - gap) : screenHeight;
        int y = clamp(bottom * percent / 100 - buttonHeight / 2, 0, bottom - buttonHeight);
        if (right && firstRightControlTop > 0 && y + buttonHeight + gap > firstRightControlTop)
            y = Math.max(0, firstRightControlTop - buttonHeight - gap);
        return y;
    }

    static int horizontal(int screenWidth, int videoLeft, int videoRight,
                          int buttonWidth, int gap, boolean right) {
        int start;
        if (right) {
            int outerSpace = screenWidth - videoRight;
            start = outerSpace >= buttonWidth + gap
                ? videoRight + gap : videoRight - buttonWidth - gap;
        } else {
            start = videoLeft >= buttonWidth + gap
                ? videoLeft - buttonWidth - gap : videoLeft + gap;
        }
        return clamp(start, 0, screenWidth - buttonWidth);
    }

    static int vertical(int screenHeight, int videoTop, int videoBottom,
                        int buttonHeight, int percent) {
        int center = videoTop + (videoBottom - videoTop) * percent / 100;
        int start = center - buttonHeight / 2;
        int videoMaximum = Math.max(videoTop, videoBottom - buttonHeight);
        return clamp(clamp(start, videoTop, videoMaximum), 0, screenHeight - buttonHeight);
    }

    /** Absolute offset in the usable display for a left- or right-aligned
     * application overlay constrained to the visible pane. */
    static int paneX(int start, int end, int size, int padding, boolean right) {
        int gap = clamp(padding, 0, end - start - size);
        return right ? end - size - gap : start + gap;
    }

    static int paneY(int top, int bottom, int size, int percent) {
        int center = top + (bottom - top) * percent / 100;
        return clamp(center - size / 2, top, bottom - size);
    }

    private static int clamp(int value, int minimum, int maximum) {
        return Math.max(minimum, Math.min(Math.max(minimum, maximum), value));
    }
}
