package com.codex.mediadownloader;

public final class DownloadFileNamesTest {
    public static void main(String[] args) {
        String video = DownloadFileNames.video("creator", "123456", "778899", false);
        check(video.equals("creator_profile_123456_VideoID_778899.mp4"),
            "Standalone video keeps creator and IDs without a date");
        check(DownloadFileNames.video("creator", "123456", "778899", true)
            .equals("creator_profile_123456_StoryID_778899.mp4"),
            "Story keeps its own identifier");
        String first = DownloadFileNames.albumPhoto("creator", "123456", "778899", false,
            1, 2, "heic");
        String second = DownloadFileNames.albumPhoto("creator", "123456", "778899", false,
            2, 2, "heic");
        check(first.equals("creator_profile_123456_PostID_778899_photo_001-of-002.heic") &&
            !first.equals(second), "Album names retain order and remain distinct");
        check(DownloadFileNames.albumVideo("creator", "123456", "778899", false, 1, 2)
            .equals("creator_profile_123456_PostID_778899_video_001-of-002.mp4"),
            "Mixed album video keeps its index");
        check(PublicationMetadata.utc(0).isEmpty() &&
            PublicationMetadata.utc(1764300000L).equals("2025-11-28T03:20:00Z"),
            "Publication metadata uses the source instant or remains absent");
        System.out.println("DownloadFileNamesTest passed");
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
