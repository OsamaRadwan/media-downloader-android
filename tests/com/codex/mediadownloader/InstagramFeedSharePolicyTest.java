package com.codex.mediadownloader;

public final class InstagramFeedSharePolicyTest {
    private static final String ID = "com.instagram.android:id/row_feed_button_share";
    private static final boolean POST = InstagramFeedSharePolicy.postAction(ID, "Send post.", "");
    private static final boolean OTHER = InstagramFeedSharePolicy.postAction("", "Share", "");

    public static void main(String[] args) {
        java.util.List<String> owners = new java.util.ArrayList<>();
        java.util.function.Function<String, String> groupId = key ->
            key.startsWith("post") && !key.contains("/") ? "com.instagram.android:id/carousel_media_group" :
                "com.instagram.android:id/carousel_video_media_group";
        java.util.function.BiPredicate<String, String> contains =
            (outer, inner) -> inner.startsWith(outer + "/");
        InstagramFeedSharePolicy.addMediaGroup(owners, "post1", groupId, contains);
        InstagramFeedSharePolicy.addMediaGroup(owners, "post1/slide1", groupId, contains);
        InstagramFeedSharePolicy.addMediaGroup(owners, "post1/slide2", groupId, contains);
        check(owners.size() == 1 && "post1".equals(owners.get(0)),
            "outer carousel and nested visible slides share one post");
        InstagramFeedSharePolicy.addMediaGroup(owners, "post2", groupId, contains);
        InstagramFeedSharePolicy.addMediaGroup(owners, "video", groupId, contains);
        check(owners.size() == 3, "sibling posts and standalone media groups stay separate");
        String renamed = "com.instagram.android:id/reordered_action";
        check(POST && !OTHER && InstagramFeedSharePolicy.postAction(renamed, "Send reel. Current", ""),
            "a renamed post action remains eligible for ownership checks");
        check(!InstagramFeedSharePolicy.postAction(renamed, "Share", "") &&
            !InstagramFeedSharePolicy.postAction(ID, "Publish", "Share") &&
            !InstagramFeedSharePolicy.postAction("com.instagram.android:id/clips_share", "Send post.", "") &&
            !InstagramFeedSharePolicy.postAction("other:id/other", "Send post.", ""),
            "recommendations, replaced actions and other viewers stay excluded");
        check(InstagramFeedSharePolicy.isHomeListId("com.instagram.android:id/sticky_header_list"),
            "the Home list remains when both Share rows are offscreen");
        check(!InstagramFeedSharePolicy.isHomeListId("com.other.app:id/sticky_header_list"),
            "an unrelated list cannot establish Home context");
        check(InstagramFeedSharePolicy.isHomeMediaGroupId(
                "com.instagram.android:id/media_group"),
            "single media is visible to feed calibration");
        check(InstagramFeedSharePolicy.isHomeMediaGroupId(
                "com.instagram.android:id/carousel_media_group"),
            "photo carousel is visible to feed calibration");
        check(InstagramFeedSharePolicy.isHomeMediaGroupId(
                "com.instagram.android:id/carousel_video_media_group"),
            "video carousel is visible to feed calibration");
        check(InstagramFeedSharePolicy.isHomeMediaGroupId(
                "com.instagram.android:id/carousel_image_media_group"),
            "observed image carousel is visible to feed calibration");
        check(InstagramFeedSharePolicy.isHomeMediaGroupId(
                "com.instagram.android:id/carousel_panorama_media_group"),
            "future bounded carousel variant uses the same media rule");
        check(!InstagramFeedSharePolicy.isHomeMediaGroupId(
                "com.other.app:id/carousel_image_media_group"),
            "another app cannot supply Instagram media context");
        check(!InstagramFeedSharePolicy.isHomeMediaGroupId(
                "com.instagram.android:id/carousel_image_profile_header"),
            "a carousel header is not media");
        check(!InstagramFeedSharePolicy.isHomeMediaGroupId(
                "com.instagram.android:id/row_feed_profile_header"),
            "an unrelated feed row is not media");
        check(InstagramFeedSharePolicy.isHomeActionRowId(
                "com.instagram.android:id/cta_container"),
            "an Instagram action row can separate carousel media from Share");
        check(!InstagramFeedSharePolicy.isHomeActionRowId(
                "com.other.app:id/cta_container"),
            "another app cannot supply an Instagram action row");
        check(InstagramFeedSharePolicy.matches(POST, 1400, 96, 2340, 300, 1400),
            "visible Home post footer");
        check(InstagramFeedSharePolicy.matches(POST, 850, 96, 2340, 500, 850),
            "visible landscape post footer");
        check(!InstagramFeedSharePolicy.matches(POST, 264, 96, 2340, 96, 264),
            "clipped previous post");
        check(!InstagramFeedSharePolicy.matches(OTHER, 1746, 96, 2340, 784, 1716),
            "Threads suggestion Share label");
        check(!InstagramFeedSharePolicy.matches(POST, 1400, 96, 2340, 300, 1000),
            "footer not adjacent to the media");
        check(!InstagramFeedSharePolicy.matches(POST, 1400, 96, 2340, 1450, 1900),
            "media belonging to a later post");
        check(InstagramFeedSharePolicy.matchesMediaColumn(POST, 250, 1400,
                96, 2340, 0, 300, 500, 1400),
            "calibration accepts Share in its own left media column");
        check(InstagramFeedSharePolicy.matchesMediaColumn(POST, 850, 1400,
                96, 2340, 580, 300, 1080, 1400),
            "calibration accepts Share in its own right media column");
        check(!InstagramFeedSharePolicy.matchesMediaColumn(POST, 850, 1400,
                96, 2340, 0, 300, 500, 1400),
            "calibration rejects vertically aligned media in the other column");
        check(!InstagramFeedSharePolicy.matchesMediaColumn(POST, 250, 1400,
                96, 2340, 580, 300, 1080, 1400),
            "calibration rejects a neighboring right media column");
        check(InstagramFeedSharePolicy.matchesCurrentPost(POST, 850,
                96, 2340, 500, 850, 700, 24),
            "first visible post selected by current button height");
        check(!InstagramFeedSharePolicy.matchesCurrentPost(POST, 850,
                96, 2340, 500, 850, 1500, 24),
            "previous post rejected when button is on the next post");
        check(!InstagramFeedSharePolicy.matchesCurrentPost(POST, 970,
                96, 2340, 500, 850, 700, 24),
            "distant Share row does not belong to the current media");
        check(InstagramFeedSharePolicy.matchesCurrentPost(POST, 1950,
                96, 2340, 1250, 1950, 1500, 24),
            "later post selected after scrolling without a saved coordinate");
        check(!InstagramFeedSharePolicy.matchesCurrentPost(OTHER, 1950,
                96, 2340, 1250, 1950, 1500, 24),
            "unrelated Share label cannot match active media");
        check(!InstagramFeedSharePolicy.matchesCurrentPost(POST, 1950,
                96, 2340, 1250, 1950, 1500, -1),
            "invalid tolerance cannot broaden the target");
        check(InstagramFeedSharePolicy.matchesCurrentPostFooter(POST, 899,
                0, 2400, 96, 899, 1167, 24, 899, 1262),
            "HMD Home caption remains within the displayed video's footer");
        check(!InstagramFeedSharePolicy.matchesCurrentPostFooter(POST, 899,
                0, 2400, 96, 899, 1300, 24, 899, 1262),
            "Threads suggestion below the footer is not the video");
        check(!InstagramFeedSharePolicy.matchesCurrentPostFooter(POST, 899,
                0, 2400, 96, 899, 1262, 24, 899, 1262),
            "the next item owns the exact footer boundary");
        check(!InstagramFeedSharePolicy.matchesCurrentPostFooter(POST, 899,
                0, 2400, 96, 899, 1167, 24, 899, 2220),
            "a feed-wide ancestor cannot assign the button to the first post");
        check(!InstagramFeedSharePolicy.matchesCurrentPostFooter(POST, 899,
                0, 2400, 96, 899, 1167, 24, 1000, 1262),
            "a footer that starts after the Share row is unrelated");
        check(InstagramFeedSharePolicy.matchesCurrentPostActionRow(POST, 1572,
                0, 2400, 332, 1412, 1167, 24, 1412, 1522, 1956),
            "observed carousel ad Share follows its own action row");
        check(!InstagramFeedSharePolicy.matchesCurrentPostActionRow(POST, 1572,
                0, 2400, 332, 1412, 1167, 24, 1412, 1522, 1500),
            "a next post's media before Share makes the row ambiguous");
        check(!InstagramFeedSharePolicy.matchesCurrentPostActionRow(POST, 1572,
                0, 2400, 332, 1412, 1167, 24, 1460, 1522, 1956),
            "an unrelated row cannot bridge a gap after the media");
        check(!InstagramFeedSharePolicy.matchesCurrentPostActionRow(POST, 1572,
                0, 2400, 332, 1412, 1700, 24, 1412, 1522, 1956),
            "the button must still be on this post's media");
        check(!InstagramFeedSharePolicy.matchesCurrentPostActionRow(OTHER, 1572,
                0, 2400, 332, 1412, 1167, 24, 1412, 1522, 1956),
            "an unlabeled action cannot become Share through an action row");
        check(InstagramFeedSharePolicy.matchesCurrentColumn(
                100, 250, 0, 500, 1080, 100),
            "the arrow and Share row select the left post");
        check(InstagramFeedSharePolicy.matchesCurrentColumn(
                800, 900, 580, 1080, 1080, 100),
            "the arrow and Share row select the right post");
        check(!InstagramFeedSharePolicy.matchesCurrentColumn(
                100, 800, 580, 1080, 1080, 100),
            "a Share row in another column cannot use the left arrow");
        check(!InstagramFeedSharePolicy.matchesCurrentColumn(
                800, 250, 0, 500, 1080, 100),
            "a left Share row cannot use the right arrow");
        check(InstagramFeedSharePolicy.matchesCurrentColumn(
                1080, 250, 0, 1000, 1080, 100),
            "one-column feeds keep custom border placement");
        check(!InstagramFeedSharePolicy.matchesCurrentColumn(
                80, 1000, 330, 1940, 2400, 120),
            "a single centered feed column cannot claim a distant border button");
        check(!InstagramFeedSharePolicy.matchesCurrentColumn(
                540, 250, 0, 500, 1080, 100),
            "a button between narrow columns has no current post");
        check(!InstagramFeedSharePolicy.matchesCurrentColumn(
                100, 900, 0, 500, 1080, 100),
            "Share outside the only visible media group is unrelated");
        check(InstagramFeedSharePolicy.headerInMediaColumn(0, 500, 0, 500),
            "profile header in the selected left media column identifies the post");
        check(!InstagramFeedSharePolicy.headerInMediaColumn(580, 1080, 0, 500),
            "a neighboring right-column header cannot identify the left post");
        check(InstagramFeedSharePolicy.headerContainsShare(580, 1080, 850),
            "a hidden-media fallback uses the Share row's own column");
        check(!InstagramFeedSharePolicy.headerContainsShare(0, 500, 850),
            "a hidden-media fallback cannot borrow the neighboring header");
        check(!InstagramFeedSharePolicy.headerContainsShare(580, 1080, 1080),
            "a Share action at the column boundary is not inside it");
        check(InstagramFeedSharePolicy.headerInMediaColumn(580, 1080, 580, 1080),
            "right-column media keeps its own profile header");
        check(InstagramFeedSharePolicy.headerInMediaColumn(0, 1080, 0, 1080),
            "one-column feeds retain their profile header");
        check(!InstagramFeedSharePolicy.transientPostKey("creator", "caption:first")
                .equals(InstagramFeedSharePolicy.transientPostKey("creator", "caption:second")),
            "two posts from one account keep different visible captions");
        check("header:creator".equals(
                InstagramFeedSharePolicy.transientPostKey(" creator ", "")),
            "a post without a visible caption keeps its header clue");
        check("caption:first".equals(
                InstagramFeedSharePolicy.transientPostKey("", "caption:first")),
            "a scrolled-off header keeps the own-footer caption clue");
        check(InstagramFeedSharePolicy.matchesRevealedMedia(POST, 250, 700,
                0, 2400, 0, -200, 500, 700, 24),
            "the original media's Share remains valid after scrolling above the arrow");
        check(!InstagramFeedSharePolicy.matchesRevealedMedia(POST, 900, 700,
                0, 2400, 0, -200, 500, 700, 24),
            "a neighboring column's Share cannot replace the original post");
        check(!InstagramFeedSharePolicy.matchesRevealedMedia(POST, 250, 900,
                0, 2400, 0, -200, 500, 700, 24),
            "a distant Share row cannot be assigned to the original media");
        check(!InstagramFeedSharePolicy.matchesRevealedMedia(POST, 250, 0,
                0, 2400, 0, -1000, 500, -20, 24),
            "fully offscreen media cannot validate a revealed Share row");
        check(!InstagramFeedSharePolicy.matchesRevealedMedia(OTHER, 250, 700,
                0, 2400, 0, -200, 500, 700, 24),
            "an unrelated Share resource ID cannot validate the target");
        check(InstagramFeedSharePolicy.matchesRevealedMediaActionRow(POST, 250, 1572,
                0, 2400, 0, 332, 1080, 1412,
                0, 1412, 1080, 1522, 1956, 24),
            "revealed ad Share follows its own current call-to-action row");
        check(!InstagramFeedSharePolicy.matchesRevealedMediaActionRow(POST, 250, 1572,
                0, 2400, 0, 332, 1080, 1412,
                0, 1412, 1080, 1522, 1500, 24),
            "a later media group before Share invalidates the association");
        check(!InstagramFeedSharePolicy.matchesRevealedMediaActionRow(POST, 250, 1572,
                0, 2400, 0, 332, 1080, 1412,
                0, 1460, 1080, 1522, 1956, 24),
            "a detached action row cannot bridge the media and Share");
        check(!InstagramFeedSharePolicy.matchesRevealedMediaActionRow(POST, 250, 1572,
                0, 2400, 0, 332, 1080, 1412,
                200, 1412, 1080, 1522, 1956, 24),
            "a narrow row outside the original media column is unrelated");
        check(!InstagramFeedSharePolicy.matchesRevealedMediaActionRow(POST, 1200, 1572,
                0, 2400, 0, 332, 1080, 1412,
                0, 1412, 1080, 1522, 1956, 24),
            "a Share action outside the original media column is unrelated");
        check(InstagramFeedSharePolicy.revealContainsButton(
                1080, 2400, 80, 1140, 0, 564, 1080, 2220),
            "a tall Home video under the arrow can reveal its Share row");
        check(InstagramFeedSharePolicy.revealContainsButton(
                1080, 2400, 96, 1167, 0, 1137, 1080, 2220),
            "a clipped lower ad under the arrow can reveal its Share row");
        check(!InstagramFeedSharePolicy.revealContainsButton(
                1080, 2400, 96, 1167, 0, 1137, 1080, 1830),
            "a short feed suggestion is not revealable media");
        check(InstagramFeedSharePolicy.revealContainsButton(
                2400, 1600, 320, 800, 100, 100, 1050, 1400),
            "a substantial left-column post can reveal Share on a wide layout");
        check(!InstagramFeedSharePolicy.revealContainsButton(
                2400, 1600, 320, 800, 1150, 100, 2100, 1400),
            "the neighboring feed column cannot be revealed");
        check(!InstagramFeedSharePolicy.revealContainsButton(
                2400, 1600, 320, 800, 200, 100, 420, 1400),
            "a narrow tile under the arrow is not a full feed post");
        check(!InstagramFeedSharePolicy.revealContainsButton(
                1080, 2400, 80, 1140, 100, 564, 1180, 2220),
            "a video at the same height in another column cannot be revealed");
        check(!InstagramFeedSharePolicy.revealContainsButton(
                1080, 2400, 80, 2220, 0, 564, 1080, 2220),
            "the media bottom belongs to the next feed item");
        check(InstagramFeedSharePolicy.revealGestureX(0, 2400, 100, 1050) == 575,
            "the reveal swipe stays inside a left feed column");
        check(InstagramFeedSharePolicy.revealGestureX(0, 2400, 1350, 2300) == 1825,
            "the reveal swipe stays inside a right feed column");
        check(InstagramFeedSharePolicy.revealGestureX(0, 1080, 0, 1080) == 540,
            "the original full-width reveal swipe stays centered");
        check(InstagramFeedSharePolicy.revealGestureX(0, 1080, -200, 500) == 250,
            "a partly clipped post is swiped inside its visible width");
        check(InstagramFeedSharePolicy.revealGestureX(0, 1080, 1200, 1600) == -1,
            "an offscreen column has no reveal point");
        check(InstagramFeedSharePolicy.sameMediaAfterReveal(true,
                "Photo by creator A", "Photo by creator A"),
            "the same media clue survives an automatic Share reveal");
        check(!InstagramFeedSharePolicy.sameMediaAfterReveal(true,
                "Photo by creator A", "Photo by creator B"),
            "a recycled media node with a different post is rejected");
        check(!InstagramFeedSharePolicy.sameMediaAfterReveal(true,
                "Photo by creator A", ""),
            "a vanished media clue cannot validate the original post");
        check(InstagramFeedSharePolicy.sameMediaAfterReveal(true, "", ""),
            "an inaccessible media clue retains the existing node check");
        check(!InstagramFeedSharePolicy.sameMediaAfterReveal(false, "", ""),
            "a different media node still stops the reveal");
        check(!InstagramFeedSharePolicy.allowsAction(false, true, false),
            "Home cannot use a retained Reel Share rail");
        check(!InstagramFeedSharePolicy.allowsAction(true, false, true),
            "an opened Reel cannot use a retained Home Share row");
        check(InstagramFeedSharePolicy.allowsAction(false, true, true),
            "Home uses its associated row even when a Reel rail is retained");
        check(InstagramFeedSharePolicy.allowsAction(true, true, true),
            "Reel uses its own rail even when a Home row is retained");
        System.out.println("InstagramFeedSharePolicyTest passed");
    }

    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }
}
