package com.codex.mediadownloader;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class ArchitectureBoundaryTest {
    public static void main(String[] args) {
        DownloadItem queued = item(1, "queued");
        DownloadItem complete = item(2, "complete");
        DownloadItem failed = item(3, "failed");
        List<DownloadItem> records = new ArrayList<>(Arrays.asList(queued, complete, failed));
        DownloadRepository fake = new DownloadRepository() {
            @Override public List<DownloadItem> list() { return records; }
            @Override public void importExistingAsync() { }
        };
        DownloadsState state = new DownloadsController(fake).load();
        check(state.activeCount == 1 && state.completeCount == 1 && state.failedCount == 1,
            "Each status must have the correct count");
        check(state.missingCount == 0, "Available completed files are not missing");
        records.clear();
        check(state.items.size() == 3, "UI snapshot must not change with repository list");
        try {
            state.items.clear();
            throw new AssertionError("UI snapshot must be immutable");
        } catch (UnsupportedOperationException expected) { }
        check(OverlayOption.SIZE.validate(5) == 40, "Size lower bound");
        check(OverlayOption.SIZE.validate(200) == 96, "Size upper bound");
        check(OverlayOption.ICON_STYLE.validate(-1) == 0, "Unknown icon falls back to solid");
        check(OverlayOption.ICON_STYLE.validate(4) == 4, "Custom icon style is available");
        check(OverlayOption.ICON_STYLE.validate(99) == 4, "Icon style is bounded");
        check(OverlayOption.ARROW_COLOR.validate(0x00112233) == 0xff112233, "Opaque stored color");
        check(OverlayGeometry.paneY(0, 558, 96, 50) == 231, "Top pane");
        check(OverlayGeometry.paneY(578, 1136, 96, 50) == 809, "Bottom pane");
        check(OverlayGeometry.paneY(578, 1136, 96, 99) == 1040, "Stay above navigation");
        check(OverlayGeometry.paneX(0, 530, 96, 15, true) == 419, "Right of left pane");
        check(OverlayGeometry.paneX(550, 1080, 96, 15, false) == 565, "Left of right pane");
        check(OverlayGeometry.paneX(300, 450, 96, 90, true) == 300, "Clamp oversized padding");
        check(OverlayGeometry.horizontal(2400, 240, 2160, 133, 18, true) == 2178,
            "Right button uses the pillarbox beside a 16:9 video");
        check(OverlayGeometry.horizontal(2400, 0, 2400, 133, 18, true) == 2249,
            "A full-width video keeps the button just inside its border");
        check(OverlayGeometry.horizontal(2400, 240, 2160, 133, 18, false) == 89,
            "Left button uses the opposite pillarbox");
        check(OverlayGeometry.vertical(1080, 0, 1080, 133, 50) == 474,
            "Vertical placement scales with landscape height");
        check(OverlayGeometry.portraitY(2400, 0, 0, 133, 50, 45, true) == 1134,
            "Single-video portrait position retains the configured height");
        check(OverlayGeometry.portraitY(2400, 588, 0, 133, 50, 45, true) == 205,
            "Playlist sheet places the button inside the visible video");
        check(OverlayGeometry.portraitY(2400, 588 - 96, 0, 133, 47, 45, true) == 144,
            "Playlist sheet position accounts for the status bar inset");
        check(OverlayGeometry.portraitY(2400, 0, 1218, 133, 50, 45, true) == 1040,
            "Right-side button stays above the profile rail");
        check(OverlayGeometry.portraitY(2400, 0, 1218 - 96, 133, 50, 45, true) == 944,
            "Physical control bounds are converted below the status bar");
        check(OverlayGeometry.portraitY(2400, 0, 1218, 133, 50, 45, false) == 1134,
            "Left-side setting does not move for right-side controls");
        check(item(4, "complete", "7708810139658128647", "").tiktokUrl().equals(
            "https://www.tiktok.com/@creator/video/7708810139658128647"), "Creator and video ID open the matching post");
        check(item(5, "failed", "", "https://vt.tiktok.com/example").tiktokUrl().equals(
            "https://vt.tiktok.com/example"), "Shared TikTok link remains available for failed jobs");
        check(item(6, "failed", "", "https://tiktok.com.evil.example/video/123").tiktokUrl().isEmpty(),
            "Untrusted links must not be opened from download history");
        DownloadItem rednote = item(8, "failed", "", "https://xhslink.cn/o/6lqrKemnx7F");
        check(rednote.fromRedNote() && rednote.postUrl().equals("https://xhslink.cn/o/6lqrKemnx7F"),
            "Failed RedNote jobs retain their validated source link");
        String rednoteCom = "https://xhslink.com/o/6lqrKemnx7F";
        check(RedNoteResolver.accepts(rednoteCom) && item(14, "failed", "", rednoteCom).fromRedNote(),
            "RedNote's current short-link host is accepted throughout capture and history");
        check(DownloadIdentity.fromUrl(rednoteCom).equals(
            DownloadIdentity.fromUrl("https://xhslink.cn/o/6lqrKemnx7F")),
            "Both RedNote short hosts identify the same shared post");
        check(!RedNoteResolver.accepts("https://xhslink.com.evil.example/o/6lqrKemnx7F"),
            "RedNote lookalike short-link host is rejected");
        check(item(11, "failed", "", "https://vt.tiktok.com/ZShort123/?share_token=private")
            .postUrl().equals("https://vt.tiktok.com/ZShort123/"),
            "Failed TikTok cards open a link without its share token");
        check(item(12, "failed", "", "https://www.instagram.com/reel/ABC123xyz/?igsh=private#fragment")
            .postUrl().equals("https://www.instagram.com/reel/ABC123xyz/"),
            "Failed Instagram cards open a link without account parameters");
        check(item(13, "failed", "", "https://xhslink.cn/o/6lqrKemnx7F?share_token=private")
            .postUrl().equals("https://xhslink.cn/o/6lqrKemnx7F"),
            "Failed RedNote cards open a short link without query parameters");
        check(!item(9, "failed", "", "https://xhslink.cn.evil.example/o/6lqrKemnx7F").fromRedNote(),
            "A lookalike RedNote host is rejected");
        DownloadItem album = new DownloadItem(7, 1, 1, 0, 0, 0, -1, 0, 0, 0, 0, 0,
            "partial", "partial", "creator", "", "7706415465383365909", "", "", "", "", "", "", "",
            "album", "", "", "", "", java.util.Collections.emptyList());
        check(!album.isActive(), "A partial album is terminal until retried");
        check(!album.missingFile(), "A partial album is already counted as failed");
        DownloadItem missingVideo = new DownloadItem(10, 1, 1, 0, 0, 0, -1, 0, 0, 0, 0, 0,
            "complete", "Complete", "creator", "", "7706415465383365909", "", "", "", "",
            "", "", "");
        check(missingVideo.missingFile(), "A completed record without a file is missing");
        check(album.tiktokUrl().equals("https://www.tiktok.com/@creator/photo/7706415465383365909"),
            "Album link opens the matching photo post");
        check(PhotoQuality.better(2160, 3840, 100000, 1080, 1920, 200000),
            "A higher resolution wins even when its file is smaller");
        check(PhotoQuality.better(1080, 1920, 200000, 1080, 1920, 100000),
            "For equal dimensions the larger source file wins");
        check(!PhotoQuality.better(720, 1280, 900000, 1080, 1920, 100000),
            "A larger byte count cannot outweigh lower resolution");
        check(PhotoQuality.matchesListed(1080, 2140, 1080, 2140),
            "The decoded image must match TikTok's listed dimensions");
        System.out.println("ArchitectureBoundaryTest passed");
    }

    private static DownloadItem item(int id, String state) {
        return item(id, state, "", "");
    }

    private static DownloadItem item(int id, String state, String videoId, String shareUrl) {
        return new DownloadItem(id, 1, 1, 0, 0, 0, -1, 0, 0, 0, 0, 0,
            state, state, "creator", "", videoId, shareUrl, "", "",
            "complete".equals(state) ? "content://media/external/downloads/42" : "", "", "", "");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
