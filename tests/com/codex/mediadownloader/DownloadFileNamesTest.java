package com.codex.mediadownloader;

import java.util.TimeZone;

public final class DownloadFileNamesTest {
    public static void main(String[] args) {
        TimeZone previous = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        try {
            long published = 1764300000L;
            String video = DownloadFileNames.video("creator", "123456", "778899", false,
                published);
            check(video.equals("creator_profile_123456_VideoID_778899_2025-11-28_03-20.mp4"),
                "Standalone video retains the source publication date");
            check(DownloadFileNames.video("creator", "123456", "778899", true, published)
                .equals("creator_profile_123456_StoryID_778899_2025-11-28_03-20.mp4"),
                "Story retains its publication date and own identifier");
            String first = DownloadFileNames.albumPhoto("creator", "123456", "778899", false,
                published, 1, 2, "heic");
            String second = DownloadFileNames.albumPhoto("creator", "123456", "778899", false,
                published, 2, 2, "heic");
            check(first.equals("creator_profile_123456_PostID_778899_2025-11-28_03-20_photo_001-of-002.heic") &&
                !first.equals(second), "Album names retain the date, order and distinct identity");
            check(DownloadFileNames.albumPhoto("creator", "123456", "778899", true,
                published, 1, 1, "jpg")
                .equals("creator_profile_123456_StoryID_778899_2025-11-28_03-20_photo_001-of-001.jpg"),
                "A photo Story retains its Story identity and source date");
            check(DownloadFileNames.albumVideo("creator", "123456", "778899", false,
                published, 1, 2)
                .equals("creator_profile_123456_PostID_778899_2025-11-28_03-20_video_001-of-002.mp4"),
                "Mixed album video retains the date and index");
            check(DownloadFileNames.video("creator", "123456", "778899", false, 0)
                .equals("creator_profile_123456_VideoID_778899.mp4"),
                "Unknown publication time does not invent a date");
            check(DownloadFileNames.video("", "", "778899", false, 0)
                .equals("VideoID_778899.mp4"),
                "Unknown creator and date stay absent from a video name");
            check(DownloadFileNames.albumPhoto("creator", "", "778899", false, 0, 1, 2, "jpg")
                .equals("creator_PostID_778899_photo_001-of-002.jpg"),
                "A known profile is retained without inventing an account ID");
            check(DownloadFileNames.albumVideo("", "123456", "778899", false, 0, 2, 2)
                .equals("profile_123456_PostID_778899_video_002-of-002.mp4"),
                "A known account ID is retained without inventing a profile");
        } finally {
            TimeZone.setDefault(previous);
        }
        check(PublicationMetadata.utc(0).isEmpty() &&
            PublicationMetadata.utc(1764300000L).equals("2025-11-28T03:20:00Z"),
            "Publication metadata uses the source instant or remains absent");
        System.out.println("DownloadFileNamesTest passed");
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
