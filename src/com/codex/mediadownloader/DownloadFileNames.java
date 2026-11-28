package com.codex.mediadownloader;

import java.util.Locale;

/** Stable, date-free names for newly saved media; history retains actual older names. */
final class DownloadFileNames {
    private DownloadFileNames() { }

    static String video(String profile, String account, String postId, boolean story) {
        return profile + "_profile_" + account + "_" +
            (story ? "StoryID" : "VideoID") + "_" + postId + ".mp4";
    }

    static String albumPhoto(String profile, String account, String postId, boolean story,
                             int index, int total, String extension) {
        return String.format(Locale.US, "%s_profile_%s_%s_%s_photo_%03d-of-%03d.%s",
            profile, account, story ? "StoryID" : "PostID", postId, index, total, extension);
    }

    static String albumVideo(String profile, String account, String postId, boolean story,
                             int index, int total) {
        return String.format(Locale.US, "%s_profile_%s_%s_%s_video_%03d-of-%03d.mp4",
            profile, account, story ? "StoryID" : "PostID", postId, index, total);
    }
}
