package com.codex.mediadownloader;

/** A single comparison with the file that was on disk when Download again started.
 * No URLs, copies of earlier revisions or changes to the card's creation time. */
final class VideoRefresh {
    final long startedAt, previousBytes;
    final int previousWidth, previousHeight;
    final String previousMime;

    VideoRefresh(long startedAt, int width, int height, long bytes, String mime) {
        this.startedAt = startedAt;
        previousWidth = width;
        previousHeight = height;
        previousBytes = bytes;
        previousMime = mime == null ? "" : mime;
    }

    static boolean kept(String stage) {
        return "Saved video kept".equals(stage) || "Original video kept".equals(stage);
    }

    static boolean updated(DownloadItem item) {
        return "video".equals(item.mediaType) &&
            (item.refresh != null || "Video replaced".equals(item.stage) || kept(item.stage));
    }

    // After rollback the saved history belongs to an earlier success. Its start time
    // and comparison must not be presented as the outcome of the refused attempt.
    static VideoRefresh comparison(DownloadItem item) {
        return kept(item.stage) ? null : item.refresh;
    }

    static String previewKey(String path, DownloadItem item) {
        if (path.isEmpty() || !updated(item)) return path;
        if (item.finishedAt > 0) return path + "#" + item.finishedAt;
        return item.refresh == null ? path : path + "#before-" + item.refresh.startedAt;
    }

    // Multiple history writes may share a millisecond and the same public URI.
    static boolean sameDisplay(DownloadItem before, DownloadItem after) {
        return before != null && before.id == after.id && before.refresh == after.refresh &&
            before.finishedAt == after.finishedAt && before.downloadedBytes == after.downloadedBytes &&
            before.width == after.width && before.height == after.height && before.durationMs == after.durationMs &&
            before.state.equals(after.state) && before.stage.equals(after.stage) &&
            before.videoMime.equals(after.videoMime) && before.audioMime.equals(after.audioMime) &&
            before.error.equals(after.error);
    }

    static String file(int width, int height, String codec, long bytes) {
        String picture = width > 0 && height > 0 ? width + " × " + height + "  •  " : "";
        return picture + (codec.isEmpty() ? "" : codec + "  •  ") + DownloadSize.format(bytes);
    }

    boolean sameDetails(DownloadItem item) {
        return previousWidth == item.width && previousHeight == item.height &&
            previousBytes == item.downloadedBytes && previousMime.equals(item.videoMime);
    }
}
