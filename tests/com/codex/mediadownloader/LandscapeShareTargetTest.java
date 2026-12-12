package com.codex.mediadownloader;

public final class LandscapeShareTargetTest {
    public static void main(String[] args) {
        int[] tikTok = LandscapeShareTarget.tiktok(0, 0, 2400, 1080,
            240, 0, 2160, 1080);
        check(tikTok != null && tikTok[0] == 2240 && tikTok[1] == 97,
            "TikTok target follows the live side gutter");
        int[] rotated = LandscapeShareTarget.tiktok(0, 0, 1600, 720,
            160, 0, 1440, 720);
        check(rotated != null && rotated[0] == 1493 && rotated[1] == 64,
            "TikTok target scales with a different landscape screen");
        int[] fill = LandscapeShareTarget.tiktok(0, 0, 2400, 1080,
            0, 0, 2400, 1080);
        check(fill != null && fill[0] == 2232,
            "a full-bleed video keeps its target inside the window");
        int[] redNote = LandscapeShareTarget.redNote(0, 0, 2400, 1080,
            240, 0, 2160, 1080);
        check(redNote != null && redNote[0] == 2100 && redNote[1] == 118,
            "RedNote target follows the live video border");
        check(LandscapeShareTarget.tiktok(0, 0, 2400, 1080,
            240, 0, 2500, 1080) == null,
            "an offscreen or stale player cannot yield a tap");
        System.out.println("LandscapeShareTargetTest passed");
    }

    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }
}
