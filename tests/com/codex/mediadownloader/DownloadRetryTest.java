package com.codex.mediadownloader;

public final class DownloadRetryTest {
    public static void main(String[] args) {
        String url = "https://www.tiktok.com/@account/video/1234567890123456789";
        String id = "1234567890123456789";
        check(DownloadRetry.canReplace("complete", "video", 0, true, url, "", id),
            "explicit download again can replace a present video");
        check(DownloadRetry.canReplace("complete", "video", 0, true, "", "", id),
            "legacy saved video with original ID");
        check(DownloadRetry.canReplace("complete", "video", 0, true, "",
            "https://www.instagram.com/reel/ABCdef12345/", "12345678"), "other video sources");
        check(!DownloadRetry.canReplace("complete", "video", 0, true, url, "", ""),
            "no confirmed post identity");
        check(!DownloadRetry.canReplace("complete", "video", 0, false, url, "", id),
            "a missing file uses ordinary redownload");
        check(!DownloadRetry.canReplace("complete", "album", 1, true, url, "", id),
            "no overwrite of an album");
        String downgrade = DownloadRetry.replacementIssue(1920, 1080, true, 1024, 576, true, false);
        check(downgrade.contains("1920 × 1080") && downgrade.contains("1024 × 576"),
            "show both resolutions when keeping the better file");
        check(DownloadRetry.replacementIssue(720, 1280, true, 1080, 1920, false, false).contains("audio"),
            "a larger silent picture cannot overwrite sound");
        check(DownloadRetry.replacementIssue(720, 1280, true, 1080, 1920, true, true).contains("watermark"),
            "a larger export cannot replace playback");
        check(DownloadRetry.replacementIssue(720, 1280, true, 1080, 1920, true, false).isEmpty() &&
            DownloadRetry.replacementIssue(720, 1280, true, 720, 1280, true, false).isEmpty() &&
            DownloadRetry.replacementIssue(720, 1280, false, 720, 1280, false, false).isEmpty(),
            "equal or better playback remains eligible, including source-silent videos");
        for (String state : new String[]{"queued", "saving", "failed", "interrupted", "partial"})
            check(!DownloadRetry.canReplace(state, "video", 0, true, url, "", id), state);
        check(DownloadRetry.allowed("failed", "video", 0, 0, false, url, "", ""), "failed video");
        check(DownloadRetry.allowed("failed", "video", 0, 0, false, "", url, ""), "source URL fallback");
        check(DownloadRetry.allowed("failed", "album", 0, 0, false, url, "", ""),
            "album failed before photo list");
        check(DownloadRetry.allowed("partial", "album", 2, 3, false, url, "", ""),
            "missing album photo");
        check(!DownloadRetry.allowed("partial", "album", 3, 3, false, url, "", ""),
            "complete photo list");
        check(!DownloadRetry.allowed("failed", "video", 0, 0, false, "", "", ""),
            "missing retry link");
        check(!DownloadRetry.allowed("queued", "video", 0, 0, false, url, "", ""), "active job");
        check(!DownloadRetry.allowed("complete", "video", 0, 0, true, url, "", ""),
            "completed video");
        check(DownloadRetry.allowed("complete", "video", 0, 0, false, url, "", ""),
            "missing completed video");
        check(!DownloadRetry.allowed("complete", "video", 0, 0, true, url, "", ""),
            "video still on phone");
        check(DownloadRetry.allowed("complete", "album", 2, 3, false, url, "", ""),
            "missing completed album photo");
        check(DownloadRetry.allowed("complete", "album", 0, 0, false, url, "", ""),
            "empty completed album record");
        check(!DownloadRetry.allowed("complete", "album", 3, 3, false, url, "", ""),
            "album still on phone");
        check(!DownloadRetry.allowed("failed", "video", 0, 0, true, url, "", ""),
            "failed record with valid file");
        check(DownloadRetry.url("", "", "7712678052865510676")
            .contains("7712678052865510676"), "old TikTok file link fallback");
        String redNoteShort = "https://xhslink.cn/o/AbC123456";
        String redNotePost = "https://www.rednote.com/discovery/item/6b08eded00000000260129da";
        check(DownloadRetry.url(redNoteShort, redNotePost).equals(redNoteShort),
            "RedNote retries use the working short link");
        check(DownloadRetry.url("https://xhslink.com/o/AbC123456", redNotePost)
            .equals("https://xhslink.com/o/AbC123456"),
            "RedNote retries retain the current short-link host");
        check(DownloadRetry.url("https://xhslink.cn.evil.example/o/AbC123456", redNotePost)
            .equals(redNotePost), "untrusted short-link host rejected");
        check(DownloadRetry.url("https://www.instagram.com/p/Abc123/extra", redNotePost)
            .equals(redNotePost), "other source links retain the canonical preference");
        check(DownloadRetry.retryUrl(redNotePost, redNotePost,
            "6b08eded00000000260129da", redNoteShort).equals(redNoteShort),
            "fresh RedNote short link repairs an older retry record");
        check(DownloadRetry.retryUrl("", "https://www.instagram.com/p/Abc123/",
            "4022430930199578186", redNoteShort).equals("https://www.instagram.com/p/Abc123/"),
            "fresh RedNote link cannot replace another platform's record");
        check(DownloadRetry.blockedByOther(true, true, true), "active matching transfer still blocks retry");
        check(DownloadRetry.blockedByOther(false, true, false),
            "complete matching post blocks a fresh duplicate");
        check(!DownloadRetry.blockedByOther(false, true, true),
            "explicit retry may restore its own recorded missing file");
        check(DownloadRetry.firstResolution(false, "", "", 0), "fresh link");
        String ig = "instagram:post:ABCDEF12345";
        check(DownloadRetry.matchesAlbum(ig, 3, 0, 0, "failed", "", "", ""),
            "a matching unresolved failed post learns the album total on the next tap");
        check(DownloadRetry.matchesAlbum(ig, 3, 3, 0, "interrupted", "", "", ""),
            "the same known album resumes even before items are resolved");
        check(!DownloadRetry.matchesAlbum(ig, 3, 2, 0, "failed", "", "", "") &&
            !DownloadRetry.matchesAlbum(ig, 3, 0, 2, "partial", "", "", "") &&
            !DownloadRetry.matchesAlbum(ig, 3, 0, 0, "failed", "123", "", "") &&
            !DownloadRetry.matchesAlbum(ig, 3, 0, 0, "failed", "", "saved.mp4", "") &&
            !DownloadRetry.matchesAlbum(ig, 3, 0, 0, "failed", "", "", "content://saved") &&
            !DownloadRetry.matchesAlbum("other:post:ABC", 3, 0, 0, "failed", "", "", ""),
            "never conflate different totals, existing files, partial albums or unrelated sources");
        check(DownloadRetry.matchesAlbum(ig, 3, 3, 3, "complete", "123", "file", "content://saved"),
            "a complete album remains subject to file duplicate validation");
        check(DownloadRetry.firstResolution(true, "", "", 0),
            "retry after a failed short-link lookup must check the resolved post");
        check(!DownloadRetry.firstResolution(true, "1fixture", "", 0), "known post already checked");
        check(!DownloadRetry.firstResolution(true, "", "", 3), "keep partial album history");
        check(!DownloadRetry.firstResolution(true, "", "old.mp4", 0), "keep missing file history");
        System.out.println("Download retry policy passed");
    }

    private static void check(boolean value, String caseName) {
        if (!value) throw new AssertionError(caseName);
    }
}
