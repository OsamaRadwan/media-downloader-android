package com.codex.mediadownloader;

import java.util.Collections;

public final class VideoRefreshTest {
    private static int checks;

    private static void check(boolean ok, String message) {
        checks++;
        if (!ok) throw new AssertionError(message);
    }

    private static DownloadItem file(String stage, long finishedAt, int width, int height, long bytes,
                                     String codec, VideoRefresh refresh) {
        return new DownloadItem(1, 100, 5000, finishedAt, 1, bytes, bytes, 0, 172864,
            width, height, 1, finishedAt > 0 ? "complete" : "queued", stage,
            "creator", "1", "22", "", "record.mp4", "cover.jpg",
            "content://media/external/downloads/2", "", codec, "audio/mp4a-latm", "video", "",
            "", "", "", Collections.emptyList(), true, false, refresh);
    }

    public static void main(String[] args) {
        VideoRefresh update = new VideoRefresh(3500, 720, 1280, 9463800, "video/avc");
        DownloadItem old = file("Complete", 150, 720, 1280, 9463800, "video/avc", null);
        DownloadItem saved = file("Video replaced", 4000, 1080, 1920, 8320875, "video/hevc", update);
        check(!VideoRefresh.updated(old), "ordinary card");
        check(VideoRefresh.updated(saved) && saved.createdAt == old.createdAt && saved.refresh.startedAt == 3500,
            "separate start time with stable history position");
        check(!update.sameDetails(saved), "a smaller H.265 file can be the higher resolution");
        check(VideoRefresh.comparison(saved) == update, "compare the successful replacement");
        check(VideoRefresh.file(saved.width, saved.height, "H.265", saved.downloadedBytes)
            .equals("1080 × 1920  •  H.265  •  8.32 MB"), "visible saved dimensions and decimal file size");
        check(DownloadSize.format(update.previousBytes).equals("9.46 MB"), "earlier file size");
        check(DownloadSize.format(4_294_967_296L).equals("4.29 GB"), "large file");
        check(DownloadSize.format(0).equals("0 B"), "progress starts with no bytes");
        check(DownloadSize.format(999).equals("999 B"), "bytes never rounded below one KB");
        check(DownloadSize.format(1_000).equals("1.00 KB"), "decimal KB");
        check(DownloadSize.format(1_000_000).equals("1.00 MB"), "decimal MB");
        check(DownloadSize.format(2_094_019).equals("2.09 MB"), "progress and comparison agree for test clip");
        check(DownloadSize.format(1_000_000_000).equals("1.00 GB"), "decimal GB");
        check(!VideoRefresh.sameDisplay(old, saved), "same job and update time, changed playback");
        DownloadItem same = file("Video replaced", 4000, 720, 1280, 9463800, "video/avc", update);
        check(update.sameDetails(same), "equivalent details can be labeled explicitly");
        check(!update.sameDetails(file("Video replaced", 4000, 720, 1280, 9463800, "video/hevc", update)),
            "a codec change is visible at the same size");
        check(!update.sameDetails(file("Video replaced", 4000, 720, 1280, 9463801, "video/avc", update)),
            "one byte change is still a change");
        check(!VideoRefresh.sameDisplay(same, saved), "resolution and size are not cached by URI");
        check(VideoRefresh.sameDisplay(saved, saved), "stable rows avoid repeated rendering");
        check(!VideoRefresh.sameDisplay(null, saved), "first bind must render");
        check(VideoRefresh.updated(file("Video replaced", 150, 720, 1280, 9463800, "video/avc", null)),
            "legacy replacement without a recorded start");
        for (String stage : new String[]{"Original video kept", "Saved video kept"}) {
            DownloadItem kept = file(stage, 4000, 1080, 1920, 8320875, "video/hevc", null);
            check(VideoRefresh.updated(kept) && VideoRefresh.kept(stage), "retained file " + stage);
            check(!VideoRefresh.sameDisplay(kept, saved), "a refused attempt is distinguishable");
            DownloadItem rollback = file(stage, 4000, 1080, 1920, 8320875, "video/hevc", update);
            check(VideoRefresh.comparison(rollback) == null && rollback.finishedAt == 4000,
                "a later refusal shows the saved time without recycling the older comparison");
        }
        DownloadItem later = file("Video replaced", 4900, 1080, 1920, 8320875, "video/hevc", update);
        check(!VideoRefresh.previewKey("cover.jpg", later).equals(VideoRefresh.previewKey("cover.jpg", saved)),
            "the same thumbnail slot is invalidated when reused");
        check(VideoRefresh.previewKey("cover.jpg", old).equals("cover.jpg"), "ordinary thumbnail key preserved");
        check(VideoRefresh.previewKey("", saved).isEmpty(), "no preview path stays empty");
        DownloadItem starting = file("Downloading again", 0, 0, 0, 0, "", update);
        check(starting.isActive() && VideoRefresh.comparison(starting) == update,
            "saved details stay visible alongside live progress");
        check(!VideoRefresh.previewKey("cover.jpg", starting).equals(VideoRefresh.previewKey("cover.jpg", old)),
            "a repeated attempt cannot load the first download's unversioned thumbnail");
        check(!VideoRefresh.previewKey("cover.jpg", starting).equals(VideoRefresh.previewKey("cover.jpg", saved)),
            "a late preview load from the running attempt cannot replace the saved image");
        System.out.println("VideoRefreshTest passed " + checks + " assertions");
    }
}
