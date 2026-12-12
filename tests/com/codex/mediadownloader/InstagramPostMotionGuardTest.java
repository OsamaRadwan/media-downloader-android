package com.codex.mediadownloader;

public final class InstagramPostMotionGuardTest {
    public static void main(String[] args) {
        check(InstagramReelView.isAnchorId(
            "com.instagram.android:id/clips_viewer_action_bar_title_container"),
            "Reel title identifies the player");
        check(InstagramReelView.isAnchorId(
            "com.instagram.android:id/clips_viewer_view_pager"),
            "Reel pager identifies the player when the title is absent");
        check(!InstagramReelView.isAnchorId("android:id/list") &&
            !InstagramReelView.isAnchorId(
                "com.instagram.android:id/reel_viewer_root"),
            "Home and Story containers are not Reel players");
        InstagramPostMotionGuard guard = new InstagramPostMotionGuard();
        long beforeReveal = guard.homeCheckpoint();
        guard.observe(SourceControlCatalog.INSTAGRAM, "android:id/list", 130);
        check(guard.homeMovedSince(beforeReveal), "Home reveal moves the feed");
        long afterReveal = guard.homeCheckpoint();
        guard.observe(SourceControlCatalog.INSTAGRAM,
            "com.instagram.android:id/direct_external_reshare_row", 0);
        guard.observe(SourceControlCatalog.INSTAGRAM, "android:id/list", 0);
        check(!guard.homeMovedSince(afterReveal), "stationary Share sheet must pass");
        guard.observe(SourceControlCatalog.INSTAGRAM, "android:id/list", 420);
        check(guard.homeMovedSince(afterReveal), "later Home swipe must stop capture");
        long reel = guard.reelCheckpoint();
        guard.observe(SourceControlCatalog.INSTAGRAM,
            "com.instagram.android:id/clips_viewer_view_pager", 531);
        check(guard.reelMovedSince(reel), "Reel swipe must stop capture");
        check(!guard.reelMovedSince(guard.reelCheckpoint()), "new Reel starts fresh");
        guard.observe(SourceControlCatalog.TIKTOK, "android:id/list", 100);
        check(!guard.homeMovedSince(guard.homeCheckpoint()), "other apps are ignored");
        check(!InstagramPostMotionGuard.changedVisiblePost("account A", "account A"),
            "the same visible post remains valid after Copy link");
        check(InstagramPostMotionGuard.changedVisiblePost("account A", "account B"),
            "a different visible post stops capture even without a scroll event");
        check(InstagramPostMotionGuard.changedVisiblePost("account A", ""),
            "a missing current post cannot validate a previously readable post");
        check(!InstagramPostMotionGuard.changedVisiblePost("", "account B"),
            "an unavailable initial clue does not invent post identity");
        System.out.println("InstagramPostMotionGuardTest passed");
    }

    private static void check(boolean passed, String reason) {
        if (!passed) throw new AssertionError(reason);
    }
}
