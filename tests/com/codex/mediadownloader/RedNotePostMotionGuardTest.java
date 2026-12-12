package com.codex.mediadownloader;

public final class RedNotePostMotionGuardTest {
    public static void main(String[] args) {
        RedNotePostMotionGuard guard = new RedNotePostMotionGuard();
        long post = guard.checkpoint();
        guard.observe(SourceControlCatalog.REDNOTE,
            "com.xingin.xhs:id/imageListView", 600);
        guard.observe(SourceControlCatalog.REDNOTE,
            "com.xingin.xhs:id/noteDetailRV", 600);
        guard.observe(SourceControlCatalog.REDNOTE,
            "com.xingin.xhs:id/matrix_video_feed_note_detail_list", 0);
        check(!guard.movedSince(post), "album, comments, and stationary feed are not post changes");
        guard.observe(SourceControlCatalog.REDNOTE,
            "com.xingin.xhs:id/matrix_video_feed_note_detail_list", 784);
        check(guard.movedSince(post), "a video-feed swipe must stop old capture");
        check(!guard.movedSince(guard.checkpoint()), "a fresh tap uses current post");
        check(RedNotePostMotionGuard.changedVisiblePost("account\u001fpost A", "account\u001fpost B"),
            "a different visible post after Copy must reject capture");
        check(!RedNotePostMotionGuard.changedVisiblePost("account\u001fpost A", "account\u001fpost A"),
            "same visible post should continue");
        check(!RedNotePostMotionGuard.changedVisiblePost("account\u001fpost A", ""),
            "a hidden post under Share cannot prove replacement");
        System.out.println("RedNotePostMotionGuardTest passed");
    }

    private static void check(boolean passed, String reason) {
        if (!passed) throw new AssertionError(reason);
    }
}
