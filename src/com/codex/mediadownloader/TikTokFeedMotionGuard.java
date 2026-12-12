package com.codex.mediadownloader;

/** Tracks source feed motion during one Share and Copy link capture. */
final class TikTokFeedMotionGuard {
    private long feedEpoch;

    long checkpoint() { return feedEpoch; }

    void observe(String packageName, String sourceId, int deltaX, int deltaY) {
        if (!SourceControlCatalog.TIKTOK.equals(packageName) ||
            sourceId == null ||
            !(sourceId.endsWith(":id/viewpager") ||
                sourceId.endsWith(":id/landscapeViewPager")) ||
            (deltaX == 0 && deltaY == 0)) return;
        feedEpoch++;
    }

    boolean movedSince(long checkpoint) { return feedEpoch != checkpoint; }

    static boolean changedVisiblePost(String before, String after) {
        return before != null && !before.isEmpty() && !before.equals(after);
    }
}
