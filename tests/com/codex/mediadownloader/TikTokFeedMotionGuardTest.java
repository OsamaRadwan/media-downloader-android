package com.codex.mediadownloader;

public final class TikTokFeedMotionGuardTest {
    public static void main(String[] args) {
        TikTokFeedMotionGuard guard = new TikTokFeedMotionGuard();
        long capture = guard.checkpoint();
        guard.observe(SourceControlCatalog.TIKTOK,
            "com.zhiliaoapp.musically:id/a5m", 0, 400);
        guard.observe(SourceControlCatalog.INSTAGRAM,
            "com.instagram.android:id/viewpager", 0, 650);
        guard.observe(SourceControlCatalog.TIKTOK,
            "com.zhiliaoapp.musically:id/viewpager", 0, 0);
        check(!guard.movedSince(capture), "Share sheet and zero-motion events must not stop capture");
        guard.observe(SourceControlCatalog.TIKTOK,
            "com.zhiliaoapp.musically:id/viewpager", 0, 606);
        check(guard.movedSince(capture), "a TikTok feed swipe must stop the old capture");
        long landscape = guard.checkpoint();
        guard.observe(SourceControlCatalog.TIKTOK,
            "com.zhiliaoapp.musically:id/landscapeViewPager", 520, 0);
        check(guard.movedSince(landscape),
            "a sideways player swipe must stop the old capture");
        check(!guard.movedSince(guard.checkpoint()),
            "a new capture starts from the current feed epoch");
        check(!TikTokFeedMotionGuard.changedVisiblePost("creator\u001fcaption", "creator\u001fcaption"),
            "unchanged post must still capture");
        check(TikTokFeedMotionGuard.changedVisiblePost("creator\u001fcaption", "other\u001fcaption"),
            "changed post must be rejected");
        check(TikTokFeedMotionGuard.changedVisiblePost("creator\u001fcaption", ""),
            "missing post after Share must be rejected");
        check(!TikTokFeedMotionGuard.changedVisiblePost("", "other\u001fcaption"),
            "missing initial clue must retain the normal capture path");
        System.out.println("TikTokFeedMotionGuardTest passed");
    }

    private static void check(boolean passed, String reason) {
        if (!passed) throw new AssertionError(reason);
    }
}
