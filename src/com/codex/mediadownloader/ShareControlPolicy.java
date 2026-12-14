package com.codex.mediadownloader;

/** Small, source-specific rules for a visible Share or Copy link control. */
final class ShareControlPolicy {
    enum Screen {
        TIKTOK_POST, TIKTOK_STORY, INSTAGRAM_FEED, INSTAGRAM_REEL,
        INSTAGRAM_STORY, REDNOTE_POST, COPY_LINK
    }

    /** Unknown future screens use the live scan until their layout is classified. */
    static boolean hasFixedSharePosition(Screen screen) {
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
        if ("Share".equalsIgnoreCase(label) || equalsAny(label, "مشاركة", "分享")) return true;
        if (screen == Screen.INSTAGRAM_REEL && id.contains(":id/clips_"))
            return label.isEmpty() ? GenericSharePolicy.idScore(id) > 0 :
                equalsAny(label, "Share reel", "Share video", "مشاركة الفيديو", "分享视频");
        return screen == Screen.INSTAGRAM_STORY && id.endsWith(":id/toolbar_reshare_button") &&
            "Share story".equalsIgnoreCase(label);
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
        boolean plainShare = equalsAny(description, "Share", "مشاركة", "分享") ||
            equalsAny(text, "Share", "مشاركة", "分享");
        int base = 0;
        switch (screen) {
            case TIKTOK_POST:
                if (x < screenLeft + width * 70 / 100 ||
                    y < screenTop + height / 4) return 0;
                if (startsAny(description, "Share video", "Share photo", "Share post",
                        "Share story", "Share Story")) base = 40;
                else if (plainShare && y >= screenTop + height * 4 / 5) base = 25;
                break;
            case TIKTOK_STORY:
            case INSTAGRAM_STORY:
                if (plainShare && x >= screenLeft + width * 4 / 5 &&
                    y >= screenTop + height * 4 / 5) base = 40;
                break;
            case INSTAGRAM_REEL:
                if (plainShare && x >= screenLeft + width * 4 / 5 &&
                    y >= screenTop + height * 3 / 5) base = 40;
                break;
            case INSTAGRAM_FEED:
                if (x <= screenLeft + width * 3 / 4 &&
                    startsAny(description, "Send post.", "Send reel.")) base = 40;
                break;
            case REDNOTE_POST:
                if (equalsAny(description, "分享", "Share", "مشاركة") ||
                    equalsAny(text, "分享", "Share", "مشاركة")) base = 40;
                else if (candidate.clickable &&
                    (GenericSharePolicy.idScore(candidate.viewId) > 0 ||
                        candidate.viewId.endsWith(":id/moreOperateIV")) &&
                    x >= screenLeft + width * 7 / 10 &&
                    y < screenTop + height / 5) base = 30;
                break;
            case COPY_LINK:
                if (startsAny(description, "Copy link", "نسخ الرابط", "复制链接") ||
                    startsAny(text, "Copy link", "نسخ الرابط", "复制链接")) base = 40;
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

    private static boolean equalsAny(String value, String... labels) {
        for (String label : labels) if (label.equals(value)) return true;
        return false;
    }

    private static boolean startsAny(String value, String... labels) {
        for (String label : labels) if (value.startsWith(label)) return true;
        return false;
    }
}
