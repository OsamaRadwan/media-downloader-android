package com.codex.mediadownloader;

/** A live-player-relative fallback for full-screen controls absent from Accessibility. */
final class LandscapeShareTarget {
    private LandscapeShareTarget() { }

    static int[] tiktok(int screenLeft, int screenTop, int screenRight, int screenBottom,
                        int videoLeft, int videoTop, int videoRight, int videoBottom) {
        if (!valid(screenLeft, screenTop, screenRight, screenBottom,
                videoLeft, videoTop, videoRight, videoBottom)) return null;
        int width = screenRight - screenLeft;
        int height = screenBottom - screenTop;
        int gutter = screenRight - videoRight;
        int x = gutter >= width / 20 ? videoRight + gutter / 3 :
            screenRight - width * 7 / 100;
        return new int[] { x, screenTop + height * 9 / 100 };
    }

    static int[] redNote(int screenLeft, int screenTop, int screenRight, int screenBottom,
                         int videoLeft, int videoTop, int videoRight, int videoBottom) {
        if (!valid(screenLeft, screenTop, screenRight, screenBottom,
                videoLeft, videoTop, videoRight, videoBottom)) return null;
        int width = screenRight - screenLeft;
        int height = screenBottom - screenTop;
        return new int[] { Math.max(videoLeft + 1, videoRight - width * 5 / 200),
            screenTop + height * 11 / 100 };
    }

    private static boolean valid(int screenLeft, int screenTop, int screenRight, int screenBottom,
                                 int videoLeft, int videoTop, int videoRight, int videoBottom) {
        return screenRight > screenLeft && screenBottom > screenTop &&
            videoLeft >= screenLeft && videoTop >= screenTop &&
            videoRight <= screenRight && videoBottom <= screenBottom &&
            videoRight > videoLeft && videoBottom > videoTop;
    }
}
