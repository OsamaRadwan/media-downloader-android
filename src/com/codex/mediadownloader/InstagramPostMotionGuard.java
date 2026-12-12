package com.codex.mediadownloader;

/** Tracks visible Instagram post movement while a Share link is being captured. */
final class InstagramPostMotionGuard {
    private long homeEpoch;
    private long reelEpoch;

    long homeCheckpoint() { return homeEpoch; }
    long reelCheckpoint() { return reelEpoch; }
    boolean homeMovedSince(long checkpoint) { return homeEpoch != checkpoint; }
    boolean reelMovedSince(long checkpoint) { return reelEpoch != checkpoint; }

    static boolean changedVisiblePost(String before, String after) {
        return before != null && !before.isEmpty() && !before.equals(after);
    }

    void observe(String packageName, String sourceId, int deltaY) {
        if (!SourceControlCatalog.INSTAGRAM.equals(packageName) ||
            sourceId == null || deltaY == 0) return;
        if (sourceId.equals("android:id/list")) homeEpoch++;
        else if (InstagramReelView.isPagerId(sourceId)) reelEpoch++;
    }
}
