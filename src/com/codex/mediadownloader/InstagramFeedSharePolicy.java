package com.codex.mediadownloader;

/** Source context for Share discovery on Instagram's Home feed. */
final class InstagramFeedSharePolicy {
    private static final String SHARE_ID =
        "com.instagram.android:id/row_feed_button_share";

    private InstagramFeedSharePolicy() { }

    /** A changed resource is recoverable only with a post-specific action.
     * A generic Share on an embedded recommendation must not select a post. */
    static boolean postAction(String id, String description, String text) {
        if (id == null || !id.startsWith("com.instagram.android:id/") ||
            id.contains(":id/clips_") || id.contains(":id/toolbar_") ||
            id.endsWith(":id/reel_viewer_root")) return false;
        int role = GenericSharePolicy.buttonScore(description, text, id);
        return role == GenericSharePolicy.SEND || role > 0 && SHARE_ID.equals(id);
    }

    /** Still visible between posts when the Home title and footer are both offscreen. */
    static boolean isHomeListId(String id) {
        return "com.instagram.android:id/sticky_header_list".equals(id);
    }

    static boolean isHomeMediaGroupId(String id) {
        String prefix = "com.instagram.android:id/";
        if (id == null || !id.startsWith(prefix)) return false;
        String name = id.substring(prefix.length());
        if ("media_group".equals(name) || "carousel_media_group".equals(name))
            return true;
        String start = "carousel_";
        String end = "_media_group";
        if (!name.startsWith(start) || !name.endsWith(end) ||
            name.length() > 64 || name.length() <= start.length() + end.length())
            return false;
        for (int i = start.length(); i < name.length() - end.length(); i++) {
            char c = name.charAt(i);
            if (!(c >= 'a' && c <= 'z') && !(c >= '0' && c <= '9') && c != '_')
                return false;
        }
        return true;
    }

    static boolean isHomeActionRowId(String id) {
        return "com.instagram.android:id/cta_container".equals(id);
    }

    /** The visible tree is visited parent first. A slide belongs to the outer
     * carousel even when both report identical bounds. Siblings remain distinct. */
    static <T> void addMediaGroup(java.util.List<T> groups, T node,
            java.util.function.Function<T, String> resource,
            java.util.function.BiPredicate<T, T> contains) {
        if (!groups.isEmpty()) {
            T previous = groups.get(groups.size() - 1);
            if ("com.instagram.android:id/carousel_media_group".equals(resource.apply(previous)) &&
                    contains.test(previous, node)) return;
        }
        groups.add(node);
    }

    static boolean matches(boolean postAction, int shareTop, int windowTop, int windowBottom,
                           int mediaTop, int mediaBottom) {
        int height = windowBottom - windowTop;
        int visibleMedia = Math.min(mediaBottom, windowBottom) -
            Math.max(mediaTop, windowTop);
        return postAction && height > 0 &&
            visibleMedia >= height / 7 &&
            mediaBottom <= shareTop + height / 20 &&
            shareTop - mediaBottom <= height / 12;
    }

    /** Calibration must not borrow media from a neighboring feed column. */
    static boolean matchesMediaColumn(boolean postAction, int shareX, int shareTop,
                                      int windowTop, int windowBottom,
                                      int mediaLeft, int mediaTop,
                                      int mediaRight, int mediaBottom) {
        return mediaRight > mediaLeft && shareX >= mediaLeft &&
            shareX < mediaRight &&
            matches(postAction, shareTop, windowTop, windowBottom,
                mediaTop, mediaBottom);
    }

    /** Match the live Share row to the media at the download button's height. */
    static boolean matchesCurrentPost(boolean postAction, int shareTop,
                                      int windowTop, int windowBottom,
                                      int mediaTop, int mediaBottom,
                                      int buttonY, int tolerance) {
        return tolerance >= 0 &&
            buttonY >= mediaTop - tolerance &&
            buttonY <= mediaBottom + tolerance &&
            Math.abs(shareTop - mediaBottom) <= tolerance &&
            matches(postAction, shareTop, windowTop, windowBottom, mediaTop, mediaBottom);
    }

    /** A caption can sit below the media while remaining inside that post's footer. */
    static boolean matchesCurrentPostFooter(boolean postAction, int shareTop,
                                            int windowTop, int windowBottom,
                                            int mediaTop, int mediaBottom,
                                            int buttonY, int tolerance,
                                            int footerTop, int footerBottom) {
        int height = windowBottom - windowTop;
        return tolerance >= 0 && height > 0 &&
            matches(postAction, shareTop, windowTop, windowBottom, mediaTop, mediaBottom) &&
            footerTop >= mediaBottom - tolerance &&
            footerTop <= shareTop + tolerance &&
            footerBottom > shareTop && footerBottom <= shareTop + height / 3 &&
            buttonY >= footerTop && buttonY < footerBottom;
    }

    /** A post's call-to-action row may sit between its media and Share row. */
    static boolean matchesCurrentPostActionRow(boolean postAction, int shareTop,
                                               int windowTop, int windowBottom,
                                               int mediaTop, int mediaBottom,
                                               int buttonY, int tolerance,
                                               int rowTop, int rowBottom,
                                               int nextMediaTop) {
        int height = windowBottom - windowTop;
        int visibleMedia = Math.min(mediaBottom, windowBottom) -
            Math.max(mediaTop, windowTop);
        return postAction && tolerance >= 0 && height > 0 &&
            visibleMedia >= height / 7 &&
            buttonY >= mediaTop - tolerance && buttonY <= mediaBottom + tolerance &&
            rowTop >= mediaBottom - tolerance && rowTop <= mediaBottom + tolerance &&
            rowBottom > rowTop && rowBottom <= shareTop &&
            shareTop - rowBottom <= height / 20 &&
            shareTop >= windowTop && shareTop < windowBottom &&
            shareTop < nextMediaTop;
    }

    /** A border-placed button may reach a full-width post, not a distant feed column. */
    static boolean matchesCurrentColumn(int buttonX, int shareX,
                                        int mediaLeft, int mediaRight,
                                        int windowWidth, int borderSlack) {
        if (mediaRight <= mediaLeft || windowWidth <= 0 || borderSlack < 0 ||
            shareX < mediaLeft || shareX >= mediaRight) return false;
        if (buttonX >= mediaLeft && buttonX < mediaRight) return true;
        return mediaRight - mediaLeft >= windowWidth * 3 / 4 &&
            buttonX >= mediaLeft - borderSlack &&
            buttonX < mediaRight + borderSlack;
    }

    /** A profile header for a neighboring column cannot identify this Share row. */
    static boolean headerInMediaColumn(int headerLeft, int headerRight,
                                       int mediaLeft, int mediaRight) {
        int center = headerLeft + (headerRight - headerLeft) / 2;
        return headerRight > headerLeft && mediaRight > mediaLeft &&
            center >= mediaLeft && center < mediaRight;
    }

    /** When media is hidden by Share, a header cannot come from another column. */
    static boolean headerContainsShare(int headerLeft, int headerRight, int shareX) {
        return headerRight > headerLeft && shareX >= headerLeft && shareX < headerRight;
    }

    /** Add the Share row's caption when the visible account header alone is weak. */
    static String transientPostKey(String header, String caption) {
        String account = header == null ? "" : header.trim();
        String footer = caption == null ? "" : caption.trim();
        if (account.isEmpty()) return footer;
        return "header:" + account + (footer.isEmpty() ? "" : "\u001f" + footer);
    }

    /** After a reveal scroll, the original media may no longer be under the arrow. */
    static boolean matchesRevealedMedia(boolean postAction, int shareX, int shareTop,
                                        int windowTop, int windowBottom,
                                        int mediaLeft, int mediaTop,
                                        int mediaRight, int mediaBottom, int tolerance) {
        return postAction && tolerance >= 0 && windowBottom > windowTop &&
            mediaRight > mediaLeft && mediaBottom > mediaTop &&
            mediaBottom > windowTop && mediaTop < windowBottom &&
            shareX >= mediaLeft && shareX < mediaRight &&
            shareTop >= windowTop && shareTop < windowBottom &&
            Math.abs(shareTop - mediaBottom) <= tolerance;
    }

    /** The same revealed media may have a visible call-to-action row before Share. */
    static boolean matchesRevealedMediaActionRow(boolean postAction, int shareX, int shareTop,
                                                  int windowTop, int windowBottom,
                                                  int mediaLeft, int mediaTop,
                                                  int mediaRight, int mediaBottom,
                                                  int rowLeft, int rowTop,
                                                  int rowRight, int rowBottom,
                                                  int nextMediaTop, int tolerance) {
        int height = windowBottom - windowTop;
        return postAction && tolerance >= 0 && height > 0 &&
            mediaRight > mediaLeft && mediaBottom > mediaTop &&
            mediaBottom > windowTop && mediaTop < windowBottom &&
            shareX >= mediaLeft && shareX < mediaRight &&
            rowLeft <= mediaLeft + tolerance &&
            rowRight >= mediaRight - tolerance &&
            Math.abs(rowTop - mediaBottom) <= tolerance &&
            rowBottom > rowTop && rowBottom <= shareTop &&
            shareTop - rowBottom <= height / 20 &&
            shareTop >= windowTop && shareTop < windowBottom &&
            shareTop < nextMediaTop;
    }

    /** Reveal a substantial media group under the arrow, including feed columns. */
    static boolean revealContainsButton(int windowWidth, int windowHeight,
                                        int buttonX, int buttonY,
                                        int mediaLeft, int mediaTop,
                                        int mediaRight, int mediaBottom) {
        return windowWidth > 0 && windowHeight > 0 &&
            mediaRight - mediaLeft >= windowWidth / 4 &&
            mediaBottom - mediaTop >= windowHeight * 2 / 5 &&
            buttonX >= mediaLeft && buttonX < mediaRight &&
            buttonY >= mediaTop && buttonY < mediaBottom;
    }

    /** Swipe inside the selected post's visible column, not between columns. */
    static int revealGestureX(int windowLeft, int windowRight,
                              int mediaLeft, int mediaRight) {
        int left = Math.max(windowLeft, mediaLeft);
        int right = Math.min(windowRight, mediaRight);
        return right > left ? left + (right - left) / 2 : -1;
    }

    static boolean sameMediaAfterReveal(boolean sameNode,
                                        String beforeKey, String afterKey) {
        return sameNode && (beforeKey == null || beforeKey.isEmpty() ||
            beforeKey.equals(afterKey));
    }

    /** A retained action from the other Instagram view cannot select a post. */
    static boolean allowsAction(boolean openedReel, boolean reelRail, boolean feedRow) {
        return openedReel ? reelRail : feedRow;
    }

}
