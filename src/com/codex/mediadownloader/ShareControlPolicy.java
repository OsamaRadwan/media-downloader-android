package com.codex.mediadownloader;

/** Small, source-specific rules for a visible Share or Copy link control. */
final class ShareControlPolicy {
    enum Screen {
        TIKTOK_POST, TIKTOK_STORY, INSTAGRAM_FEED, INSTAGRAM_REEL,
        INSTAGRAM_STORY, REDNOTE_POST, COPY_LINK,
        FACEBOOK_FEED, FACEBOOK_REEL, FACEBOOK_PHOTO, FACEBOOK_VIDEO, FACEBOOK_PLAYER, FACEBOOK_STORY,
        YOUTUBE_SHORTS, YOUTUBE_POST,
        KWAI_VIDEO,
        LIKEE_VIDEO,
        PINTEREST_PIN, PINTEREST_FEED,
        THREADS_VIEWER, THREADS_FEED,
        X_VIEWER, X_FEED,
        DOUYIN_VIEWER,
        WEIBO_VIEWER, WEIBO_FEED,
        BLUESKY_VIEWER, BLUESKY_FEED,
        REDDIT_VIEWER, REDDIT_FEED, SNAPCHAT_SPOTLIGHT, NINEGAG_VIEWER, NINEGAG_FEED
    }

    /** Unknown future screens use the live scan until their layout is classified. */
    static boolean hasFixedSharePosition(Screen screen) {
        ControlProfile profile = SourceControlCatalog.profile(screen);
        if (profile != null) return profile.layout(screen.name()).flow.fixed();
        return screen == Screen.TIKTOK_STORY || screen == Screen.INSTAGRAM_REEL ||
            screen == Screen.INSTAGRAM_STORY || screen == Screen.REDNOTE_POST;
    }

    static final class Candidate {
        final String description;
        final String text;
        final String viewId;
        final String className;
        final int left, top, right, bottom;
        final boolean visible;
        final boolean clickable;

        Candidate(String description, String text, String viewId, String className,
                  int left, int top, int right, int bottom, boolean visible,
                  boolean clickable) {
            this.description = description == null ? "" : description;
            this.text = text == null ? "" : text;
            this.viewId = viewId == null ? "" : viewId;
            this.className = className == null ? "" : className;
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
            this.visible = visible;
            this.clickable = clickable;
        }

        int centerX() { return left + (right - left) / 2; }
        int centerY() { return top + (bottom - top) / 2; }
    }

    private ShareControlPolicy() { }

    /** A retained feed action can still be clickable behind a full-screen
     * viewer. Never let it become the viewer's fallback or a learned hint. */
    static boolean viewerShare(Screen screen, String id, String description, String text) {
        if (screen != Screen.INSTAGRAM_REEL && screen != Screen.INSTAGRAM_STORY) return true;
        if (!viewerOwner(screen, id)) return false;
        String label = description.trim().isEmpty() ? text.trim() : description.trim();
        int role = GenericSharePolicy.buttonScore(description, text, id);
        if (role == GenericSharePolicy.EXACT) return true;
        if (screen == Screen.INSTAGRAM_REEL && id.contains(":id/clips_"))
            return role == GenericSharePolicy.DESCRIBED || label.isEmpty() && role == GenericSharePolicy.RESOURCE;
        return screen == Screen.INSTAGRAM_STORY && id.endsWith(":id/toolbar_reshare_button") &&
            role == GenericSharePolicy.DESCRIBED;
    }

    static boolean viewerOwner(Screen screen, String id) {
        if (id.contains(":id/row_feed_") || id.endsWith(":id/sticky_header_list") ||
            id.endsWith(":id/cta_container") || id.endsWith(":id/reels_tray_container")) return false;
        if (screen == Screen.INSTAGRAM_REEL)
            return !id.endsWith(":id/toolbar_reshare_button") && !id.endsWith(":id/reel_viewer_root");
        return !id.contains(":id/clips_");
    }

    static int score(Screen screen, Candidate candidate, int screenLeft, int screenTop,
                     int screenRight, int screenBottom, String preferredId) {
        if (!candidate.visible || candidate.right <= candidate.left ||
            candidate.bottom <= candidate.top || screenRight <= screenLeft ||
            screenBottom <= screenTop) return 0;
        int width = screenRight - screenLeft;
        int height = screenBottom - screenTop;
        int x = candidate.centerX();
        int y = candidate.centerY();
        if (x < screenLeft || x >= screenRight || y < screenTop || y >= screenBottom)
            return 0;
        String description = candidate.description;
        String text = candidate.text;
        if (!viewerShare(screen, candidate.viewId, description, text)) return 0;
        int role = screen == Screen.COPY_LINK ? 0 :
            GenericSharePolicy.buttonScore(description, text, candidate.viewId);
        boolean share = role > 0 && role != GenericSharePolicy.SEND;
        ControlProfile labels = SourceControlCatalog.profile(screen);
        int base = labels != null && labels.share(description, text) ? 40 : 0;
        switch (screen) {
            case TIKTOK_POST:
                if (x < screenLeft + width * 70 / 100 ||
                    y < screenTop + height / 4) return 0;
                if (share) base = role == GenericSharePolicy.EXACT ? 25 : 40;
                break;
            case TIKTOK_STORY:
            case INSTAGRAM_STORY:
                if (share && x >= screenLeft + width * 4 / 5 &&
                    y >= screenTop + height * 4 / 5) base = 40;
                break;
            case INSTAGRAM_REEL:
                if (share && x >= screenLeft + width * 4 / 5 &&
                    y >= screenTop + height * 3 / 5) base = 40;
                break;
            case INSTAGRAM_FEED:
                if (x <= screenLeft + width * 3 / 4 &&
                    startsAny(description, "Send post.", "Send reel.")) base = 40;
                break;
            case REDNOTE_POST:
                if (share && role != GenericSharePolicy.RESOURCE) base = 40;
                else if (candidate.clickable &&
                    (role == GenericSharePolicy.RESOURCE ||
                        candidate.viewId.endsWith(":id/moreOperateIV")) &&
                    x >= screenLeft + width * 7 / 10 &&
                    y < screenTop + height / 5) base = 30;
                break;
            case COPY_LINK:
                if (ControlNames.matches(ControlRequest.Step.COPY, "", description, text, false)) base = 40;
                break;
            default:
                break;
        }
        if (base == 0) return 0;
        if (candidate.clickable) base += 5;
        if (preferredId != null && !preferredId.isEmpty() &&
            preferredId.equals(candidate.viewId)) base += 10;
        return base;
    }

    private static boolean startsAny(String value, String... labels) {
        for (String label : labels) if (value.startsWith(label)) return true;
        return false;
    }
}
