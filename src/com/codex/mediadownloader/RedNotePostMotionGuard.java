package com.codex.mediadownloader;

/** Tracks video-feed post changes without treating album or comment motion as a new post. */
final class RedNotePostMotionGuard {
    private long videoFeedEpoch;

    long checkpoint() { return videoFeedEpoch; }
    boolean movedSince(long checkpoint) { return videoFeedEpoch != checkpoint; }

    static boolean changedVisiblePost(String atTap, String afterCopy) {
        return atTap != null && !atTap.isEmpty() && afterCopy != null &&
            !afterCopy.isEmpty() && !atTap.equals(afterCopy);
    }

    void observe(String packageName, String sourceId, int deltaY) {
        if (!SourceControlCatalog.REDNOTE.equals(packageName) || sourceId == null ||
            deltaY == 0 || !sourceId.endsWith(":id/matrix_video_feed_note_detail_list"))
            return;
        videoFeedEpoch++;
    }
}
