package com.codex.mediadownloader;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Stable names for newly saved media; history retains actual earlier names. */
final class DownloadFileNames {
    private DownloadFileNames() { }

    static String video(String profile, String account, String postId, boolean story,
                        long publishTimeSeconds) {
        return identityPrefix(profile, account) +
            (story ? "StoryID" : "VideoID") + "_" + postId +
            dateSuffix(publishTimeSeconds) + ".mp4";
    }

    static String albumLabel(int count, boolean includesVideo, String postId) {
        String unit = includesVideo ? (count == 1 ? "item" : "items") : (count == 1 ? "photo" : "photos");
        return count + " " + unit + " • post " + postId;
    }

    static String albumPhoto(String profile, String account, String postId, boolean story,
                             long publishTimeSeconds, int index, int total, String extension) {
        return String.format(Locale.US, "%s%s_%s%s_photo_%03d-of-%03d.%s",
            identityPrefix(profile, account), story ? "StoryID" : "PostID", postId,
            dateSuffix(publishTimeSeconds), index, total, extension);
    }

    static String albumVideo(String profile, String account, String postId, boolean story,
                             long publishTimeSeconds, int index, int total) {
        return String.format(Locale.US, "%s%s_%s%s_video_%03d-of-%03d.mp4",
            identityPrefix(profile, account), story ? "StoryID" : "PostID", postId,
            dateSuffix(publishTimeSeconds), index, total);
    }

    private static String identityPrefix(String profile, String account) {
        StringBuilder name = new StringBuilder();
        if (profile != null && !profile.isEmpty()) name.append(profile).append('_');
        if (account != null && !account.isEmpty()) name.append("profile_").append(account).append('_');
        return name.toString();
    }

    private static String dateSuffix(long publishTimeSeconds) {
        if (publishTimeSeconds <= 0) return "";
        String date = new SimpleDateFormat("yyyy-MM-dd_hh-mm", Locale.US)
            .format(new Date(publishTimeSeconds * 1000L));
        return "_" + date;
    }
}
