package com.codex.mediadownloader;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Supported source packages and the UI workflows whose controls we can resolve. */
final class SourceControlCatalog {
    static final String TIKTOK = "com.zhiliaoapp.musically";
    static final String INSTAGRAM = "com.instagram.android";
    static final String REDNOTE = "com.xingin.xhs";

    static final class Source {
        final String packageName;
        final List<ShareControlPolicy.Screen> screens;

        Source(String packageName, ShareControlPolicy.Screen... screens) {
            this.packageName = packageName;
            this.screens = Collections.unmodifiableList(Arrays.asList(screens));
        }
    }

    private static final List<Source> SOURCES = Collections.unmodifiableList(Arrays.asList(
        new Source(TIKTOK, ShareControlPolicy.Screen.TIKTOK_POST,
            ShareControlPolicy.Screen.TIKTOK_STORY),
        new Source(INSTAGRAM, ShareControlPolicy.Screen.INSTAGRAM_FEED,
            ShareControlPolicy.Screen.INSTAGRAM_REEL,
            ShareControlPolicy.Screen.INSTAGRAM_STORY),
        new Source(REDNOTE, ShareControlPolicy.Screen.REDNOTE_POST)
    ));

    private SourceControlCatalog() { }

    /** One registration feeds overlay eligibility and the Detection settings catalog. */
    static List<Source> sources() { return SOURCES; }

    static boolean supports(String packageName) {
        return source(packageName) != null;
    }

    static boolean supports(String packageName, ShareControlPolicy.Screen screen) {
        Source source = source(packageName);
        return source != null && source.screens.contains(screen);
    }

    static List<ShareControlPolicy.Screen> screens(String packageName) {
        Source source = source(packageName);
        return source == null ? Collections.emptyList() : source.screens;
    }

    static String label(String pkg) {
        if (TIKTOK.equals(pkg)) return "TikTok";
        if (INSTAGRAM.equals(pkg)) return "Instagram";
        if (REDNOTE.equals(pkg)) return "RedNote";
        return pkg;
    }

    static List<String> workflows(String pkg) {
        if (TIKTOK.equals(pkg)) return Arrays.asList("TIKTOK_POST", "TIKTOK_PLAYER", "TIKTOK_STORY");
        if (INSTAGRAM.equals(pkg)) return Arrays.asList("INSTAGRAM_FEED", "INSTAGRAM_REEL", "INSTAGRAM_STORY");
        if (REDNOTE.equals(pkg)) return Arrays.asList("REDNOTE_POST", "REDNOTE_PHOTO",
            "REDNOTE_VIDEO", "REDNOTE_PLAYER");
        return Collections.emptyList();
    }

    private static Source source(String packageName) {
        for (Source source : SOURCES)
            if (source.packageName.equals(packageName)) return source;
        return null;
    }
}
