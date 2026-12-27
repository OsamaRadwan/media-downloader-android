package com.codex.mediadownloader;

import android.content.Context;
import android.content.SharedPreferences;

/** The enhanced transfer is opt-in. An existing installation has no preference to migrate. */
enum TikTokDownloadMode {
    ORIGINAL, FULL_RESOLUTION;

    private static final String KEY = "tiktok_full_resolution";

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("video_downloads", Context.MODE_PRIVATE);
    }

    static TikTokDownloadMode read(Context context) {
        return preferences(context).getBoolean(KEY, false) ? FULL_RESOLUTION : ORIGINAL;
    }

    void save(Context context) {
        preferences(context).edit().putBoolean(KEY, this == FULL_RESOLUTION).apply();
    }
}
