package com.codex.mediadownloader;

public final class InstagramReelViewTest {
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
        verifyReelIdentity();
        verifyMovement();
        System.out.println("InstagramReelViewTest passed");
    }

    private static void verifyReelIdentity() {
        String a = "https://www.instagram.com/reel/VisibleA1/";
        String b = "https://www.instagram.com/reel/OtherB2/";
        InstagramReelView.Evidence item = new InstagramReelView.Evidence();
        item.caption("View " + a, "Video description");
        String before = item.clue();
        check(item.key().equals("instagram:post:VisibleA1") && !before.isEmpty(),
            "retain the visible item without an author");
        item.creator("account");
        item.caption(a + "?shared=1", a);
        check(item.clue().equals(before) && item.matches(before), "optional or repeated metadata does not replace the ID");
        InstagramReelView.Evidence changed = new InstagramReelView.Evidence();
        changed.caption(null, b);
        check(!changed.matches(before) && changed.key().equals("instagram:post:OtherB2"),
            "description-only ID");
        InstagramReelView.Evidence conflict = new InstagramReelView.Evidence();
        conflict.caption(a, b);
        conflict.caption(a, "");
        check(MediaLinks.AMBIGUOUS.equals(conflict.key()) && !conflict.matches(before) &&
            !conflict.matches(""), "conflicting labels stay ambiguous");
        InstagramReelView.Evidence ordinary = new InstagramReelView.Evidence();
        ordinary.caption("Caption", "");
        check(ordinary.key().isEmpty() && ordinary.clue().isEmpty(), "missing metadata alone is allowed");
        ordinary.creator("creator");
        check(ordinary.key().isEmpty() && ordinary.clue().equals("creator\u001fCaption"),
            "read creator and caption once when choosing the Reel");
        ordinary.creator("other");
        check(MediaLinks.AMBIGUOUS.equals(ordinary.key()), "competing creators");
    }

    private static void verifyMovement() {
        String ig = SourceControlCatalog.INSTAGRAM;
        InstagramPostMotionGuard motion = new InstagramPostMotionGuard();
        long home = motion.homeCheckpoint(), reel = motion.reelCheckpoint();
        motion.observe("com.instagram.barcelona", "android:id/list", 300);
        motion.observe(ig, "android:id/list", 0);
        motion.observe(ig, ig + ":id/share_sheet", 20);
        check(!motion.homeMovedSince(home) && !motion.reelMovedSince(reel),
            "ignore another package, a stationary list and the Share sheet");
        motion.observe(ig, "android:id/list", 25);
        check(motion.homeMovedSince(home) && !motion.reelMovedSince(reel), "Home moved independently");
        home = motion.homeCheckpoint();
        motion.observe(ig, ig + ":id/clips_viewer_view_pager", -15);
        check(!motion.homeMovedSince(home) && motion.reelMovedSince(reel), "Reel moved independently");
        check(InstagramPostMotionGuard.changedVisiblePost("A", "B") &&
            !InstagramPostMotionGuard.changedVisiblePost("A", "A") &&
            !InstagramPostMotionGuard.changedVisiblePost("", "B"), "independent post evidence");
    }

    private static void check(boolean passed, String reason) {
        if (!passed) throw new AssertionError(reason);
    }
}
