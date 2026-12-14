package com.codex.mediadownloader;

/** Each source view owns independent border placement while sharing the arrow style. */
enum OverlayPlacement {
    REGISTERED(OverlayOption.SIDE, OverlayOption.HEIGHT, OverlayOption.SIDE_GAP),
    TIKTOK(OverlayOption.SIDE, OverlayOption.HEIGHT, OverlayOption.SIDE_GAP),
    TIKTOK_LANDSCAPE(OverlayOption.TIKTOK_LANDSCAPE_SIDE,
        OverlayOption.TIKTOK_LANDSCAPE_HEIGHT, OverlayOption.TIKTOK_LANDSCAPE_GAP),
    INSTAGRAM_FEED(OverlayOption.INSTAGRAM_FEED_SIDE, OverlayOption.INSTAGRAM_FEED_HEIGHT,
        OverlayOption.INSTAGRAM_FEED_GAP),
    INSTAGRAM_REEL(OverlayOption.INSTAGRAM_REEL_SIDE, OverlayOption.INSTAGRAM_REEL_HEIGHT,
        OverlayOption.INSTAGRAM_REEL_GAP),
    REDNOTE_PHOTO(OverlayOption.REDNOTE_PHOTO_SIDE, OverlayOption.REDNOTE_PHOTO_HEIGHT,
        OverlayOption.REDNOTE_PHOTO_GAP),
    REDNOTE_VIDEO(OverlayOption.REDNOTE_VIDEO_SIDE, OverlayOption.REDNOTE_VIDEO_HEIGHT,
        OverlayOption.REDNOTE_VIDEO_GAP),
    REDNOTE_LANDSCAPE(OverlayOption.REDNOTE_LANDSCAPE_SIDE,
        OverlayOption.REDNOTE_LANDSCAPE_HEIGHT, OverlayOption.REDNOTE_LANDSCAPE_GAP);

    final OverlayOption side, height, gap;
    OverlayPlacement(OverlayOption side, OverlayOption height, OverlayOption gap) {
        this.side = side; this.height = height; this.gap = gap;
    }
}
