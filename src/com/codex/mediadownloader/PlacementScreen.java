package com.codex.mediadownloader;

/** Menu, controls and preview share a layout. Section IDs survive activity recreation. */
enum PlacementScreen {
    TIKTOK("placement:0", "TikTok", "TikTok placement",
        "ic_settings_placement", OverlayPlacement.TIKTOK),
    TIKTOK_LANDSCAPE("placement:1", "TikTok full-screen landscape", "TikTok landscape",
        "ic_settings_rotate", OverlayPlacement.TIKTOK_LANDSCAPE),
    INSTAGRAM_FEED("placement:2", "Instagram feed posts", "Instagram feed",
        "ic_settings_feed", OverlayPlacement.INSTAGRAM_FEED),
    INSTAGRAM_REEL("placement:3", "Instagram Reels", "Instagram Reels",
        "ic_settings_video", OverlayPlacement.INSTAGRAM_REEL),
    REDNOTE_PHOTO("placement:4", "RedNote photo posts", "RedNote photos",
        "ic_settings_photo", OverlayPlacement.REDNOTE_PHOTO),
    REDNOTE_VIDEO("placement:5", "RedNote videos", "RedNote videos",
        "ic_settings_video", OverlayPlacement.REDNOTE_VIDEO),
    REDNOTE_LANDSCAPE("placement:6", "RedNote full-screen landscape", "RedNote landscape",
        "ic_settings_rotate", OverlayPlacement.REDNOTE_LANDSCAPE),
    FACEBOOK_FEED("placement:7", "Facebook feed posts", "Facebook feed",
        "ic_settings_feed", OverlayPlacement.FACEBOOK_FEED),
    FACEBOOK_REEL("placement:8", "Facebook Reels", "Facebook Reels",
        "ic_settings_video", OverlayPlacement.FACEBOOK_REEL),
    FACEBOOK_PHOTO("placement:9", "Facebook photos", "Facebook photos",
        "ic_settings_photo", OverlayPlacement.FACEBOOK_PHOTO),
    FACEBOOK_VIDEO("placement:10", "Facebook videos", "Facebook videos",
        "ic_settings_video", OverlayPlacement.FACEBOOK_VIDEO),
    FACEBOOK_PLAYER("placement:11", "Facebook full-screen landscape", "Facebook landscape",
        "ic_settings_rotate", OverlayPlacement.FACEBOOK_PLAYER),
    FACEBOOK_STORY("placement:12", "Facebook Stories", "Facebook Stories",
        "ic_settings_video", OverlayPlacement.FACEBOOK_STORY),
    YOUTUBE_SHORTS("placement:13", "YouTube Shorts", "YouTube Shorts",
        "ic_settings_video", OverlayPlacement.YOUTUBE_SHORTS),
    YOUTUBE_POST("placement:14", "YouTube photo posts", "YouTube posts",
        "ic_settings_photo", OverlayPlacement.YOUTUBE_POST),
    KWAI_VIDEO("placement:15", "Kwai short videos", "Kwai short videos",
        "ic_settings_video", OverlayPlacement.KWAI_VIDEO),
    LIKEE_VIDEO("placement:16", "Likee short videos", "Likee short videos",
        "ic_settings_video", OverlayPlacement.LIKEE_VIDEO),
    PINTEREST_PIN("placement:17", "Pinterest Pin viewer", "Pinterest Pin viewer",
        "ic_settings_photo", OverlayPlacement.PINTEREST_PIN),
    PINTEREST_FEED("placement:18", "Pinterest scrolling Pins", "Pinterest scrolling Pins",
        "ic_settings_photo", OverlayPlacement.PINTEREST_FEED),
    THREADS_VIEWER("placement:19", "Threads media viewer", "Threads media viewer",
        "ic_settings_video", OverlayPlacement.THREADS_VIEWER),
    THREADS_FEED("placement:20", "Threads feed", "Threads feed",
        "ic_settings_photo", OverlayPlacement.THREADS_FEED),
    X_VIEWER("placement:21", "X media viewer", "X media viewer",
        "ic_settings_video", OverlayPlacement.X_VIEWER),
    X_FEED("placement:22", "X timeline", "X timeline",
        "ic_settings_photo", OverlayPlacement.X_FEED),
    DOUYIN_VIEWER("placement:23", "Douyin post viewer", "Douyin post viewer",
        "ic_settings_video", OverlayPlacement.DOUYIN_VIEWER),
    WEIBO_VIEWER("placement:24", "Weibo media viewer", "Weibo media viewer",
        "ic_settings_video", OverlayPlacement.WEIBO_VIEWER),
    WEIBO_FEED("placement:25", "Weibo feed", "Weibo feed",
        "ic_settings_photo", OverlayPlacement.WEIBO_FEED),
    BLUESKY_VIEWER("placement:26", "Bluesky media viewer", "Bluesky media viewer",
        "ic_settings_video", OverlayPlacement.BLUESKY_VIEWER),
    BLUESKY_FEED("placement:27", "Bluesky feed", "Bluesky feed",
        "ic_settings_photo", OverlayPlacement.BLUESKY_FEED),
    REDDIT_VIEWER("placement:28", "Reddit media viewer", "Reddit media viewer",
        "ic_settings_video", OverlayPlacement.REDDIT_VIEWER),
    REDDIT_FEED("placement:29", "Reddit feed", "Reddit feed",
        "ic_settings_photo", OverlayPlacement.REDDIT_FEED),
    SNAPCHAT_SPOTLIGHT("placement:30", "Snapchat Spotlight", "Snapchat Spotlight",
        "ic_settings_video", OverlayPlacement.SNAPCHAT_SPOTLIGHT),
    NINEGAG_VIEWER("placement:31", "9GAG media viewer", "9GAG media viewer",
        "ic_settings_video", OverlayPlacement.NINEGAG_VIEWER),
    NINEGAG_FEED("placement:32", "9GAG feed", "9GAG feed",
        "ic_settings_photo", OverlayPlacement.NINEGAG_FEED);

    final String section;
    final String label;
    final String title;
    final String icon;
    final OverlayPlacement placement;

    PlacementScreen(String section, String label, String title, String icon, OverlayPlacement placement) {
        this.section = section;
        this.label = label;
        this.title = title;
        this.icon = icon;
        this.placement = placement;
    }

    static PlacementScreen forSection(String section) {
        for (PlacementScreen screen : values()) {
            if (screen.section.equals(section)) return screen;
        }
        return null;
    }
}
