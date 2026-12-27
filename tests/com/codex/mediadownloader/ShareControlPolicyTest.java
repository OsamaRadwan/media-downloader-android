package com.codex.mediadownloader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;

public final class ShareControlPolicyTest {
    private static final int RIGHT = 1080;
    private static final int BOTTOM = 2400;

    public static void main(String[] args) throws Exception {
        check(args.length == 2, "Pass the Android manifest and feature catalog paths");
        String manifest = new String(Files.readAllBytes(Paths.get(args[0])),
            StandardCharsets.UTF_8);
        String features = new String(Files.readAllBytes(Paths.get(args[1])),
            StandardCharsets.UTF_8);
        check(features.contains("| Each future source and new view |"),
            "Feature catalog must retain the rule for future source views");
        for (ShareControlPolicy.Screen viewer : new ShareControlPolicy.Screen[]{
                ShareControlPolicy.Screen.INSTAGRAM_REEL, ShareControlPolicy.Screen.INSTAGRAM_STORY}) {
            check(!ShareControlPolicy.viewerShare(viewer, "client:id/row_feed_button_share", "Share", ""),
                "A retained Home action cannot win with a generic label");
            check(!ShareControlPolicy.viewerShare(viewer, "", "Send reel. Previous row", "Share"),
                "A recycled description cannot win via button text");
            check(!ShareControlPolicy.viewerOwner(viewer, "client:id/row_feed_metadata"),
                "A nested feed row is outside the viewer");
            check(ShareControlPolicy.viewerShare(viewer, "client:id/new_rail", "مشاركة", ""),
                "Viewer action may move or change resource name");
        }
        check(!ShareControlPolicy.viewerShare(ShareControlPolicy.Screen.INSTAGRAM_REEL,
            "client:id/clips_viewer_share_button", "Save", ""), "Reused Reel ID");
        check(!ShareControlPolicy.viewerShare(ShareControlPolicy.Screen.INSTAGRAM_STORY,
            "client:id/clips_viewer_share_button", "Share", ""), "Wrong viewer");
        Set<String> packages = new HashSet<>();
        EnumSet<ShareControlPolicy.Screen> coveredScreens = EnumSet.of(
            ShareControlPolicy.Screen.TIKTOK_POST, ShareControlPolicy.Screen.TIKTOK_STORY,
            ShareControlPolicy.Screen.INSTAGRAM_FEED, ShareControlPolicy.Screen.INSTAGRAM_REEL,
            ShareControlPolicy.Screen.INSTAGRAM_STORY, ShareControlPolicy.Screen.REDNOTE_POST,
            ShareControlPolicy.Screen.FACEBOOK_FEED, ShareControlPolicy.Screen.FACEBOOK_REEL,
            ShareControlPolicy.Screen.FACEBOOK_PHOTO, ShareControlPolicy.Screen.FACEBOOK_VIDEO,
            ShareControlPolicy.Screen.FACEBOOK_PLAYER, ShareControlPolicy.Screen.FACEBOOK_STORY,
            ShareControlPolicy.Screen.YOUTUBE_SHORTS, ShareControlPolicy.Screen.YOUTUBE_POST,
            ShareControlPolicy.Screen.KWAI_VIDEO,
            ShareControlPolicy.Screen.LIKEE_VIDEO,
            ShareControlPolicy.Screen.PINTEREST_PIN, ShareControlPolicy.Screen.PINTEREST_FEED,
            ShareControlPolicy.Screen.THREADS_VIEWER, ShareControlPolicy.Screen.THREADS_FEED,
            ShareControlPolicy.Screen.X_VIEWER, ShareControlPolicy.Screen.X_FEED,
            ShareControlPolicy.Screen.DOUYIN_VIEWER,
            ShareControlPolicy.Screen.WEIBO_VIEWER, ShareControlPolicy.Screen.WEIBO_FEED,
            ShareControlPolicy.Screen.BLUESKY_VIEWER, ShareControlPolicy.Screen.BLUESKY_FEED,
            ShareControlPolicy.Screen.REDDIT_VIEWER, ShareControlPolicy.Screen.REDDIT_FEED,
            ShareControlPolicy.Screen.SNAPCHAT_SPOTLIGHT,
            ShareControlPolicy.Screen.NINEGAG_VIEWER, ShareControlPolicy.Screen.NINEGAG_FEED);
        for (SourceControlCatalog.Source source : SourceControlCatalog.sources()) {
            check(packages.add(source.packageName), "Duplicate source registration");
            String featureName = featureName(source.packageName);
            check(!featureName.isEmpty(), "Register the feature catalog name for " +
                source.packageName);
            check(hasFeatureTableRow(features, featureName),
                "Document Share lookup for " + featureName + " in FEATURES.md");
            check(features.contains("## " + featureName + " integration"),
                "Document the " + featureName + " integration in FEATURES.md");
            check(!source.screens.isEmpty(), "Supported source needs detection screens");
            check(SourceControlCatalog.screens(source.packageName).equals(source.screens),
                "Registered detection screens must be available at runtime");
            check(SocialControlCatalog.eligible(source.packageName, -1, ""),
                "Supported source must appear in Detection regardless of category");
            check(manifest.contains("android:name=\"" + source.packageName + "\""),
                "Supported source needs Android package visibility");
            for (ShareControlPolicy.Screen screen : source.screens) {
                check(coveredScreens.contains(screen),
                    "Add a Share-control detection policy test for " + screen);
                String featureRow = featureRow(screen);
                check(!featureRow.isEmpty() && features.contains(featureRow),
                    "Document " + screen + " Share lookup in FEATURES.md");
            }
        }
        check(!SocialControlCatalog.eligible("com.whatsapp", 0, "Social Messenger"),
            "Unrelated private messenger remains excluded");
        check(SocialControlCatalog.eligible("link.socialai.app", -1, "SocialAI"),
            "a launchable social app without Android's category remains discoverable");
        check(SocialControlCatalog.eligible("link.socialai.app", -1, ""),
            "a social package name can identify an app without a readable label");
        check(SocialControlCatalog.eligible("com.example.publicfeed", -1, "Public Social Feed"),
            "a social app label can identify an app without a matching package name");
        check(!SocialControlCatalog.eligible("com.example.timer", -1, "Interval Timer"),
            "an unrelated app remains outside automatic social discovery");
        check(SourceControlCatalog.screens("com.example.other").isEmpty(),
            "Unknown app has no detection screens");
        check(SourceControlCatalog.supports(SourceControlCatalog.TIKTOK), "TikTok registered");
        check(SourceControlCatalog.supports(SourceControlCatalog.INSTAGRAM,
            ShareControlPolicy.Screen.INSTAGRAM_STORY), "Instagram Story registered");
        check(SourceControlCatalog.workflows(SourceControlCatalog.YOUTUBE).size() == 2 &&
            ShareControlPolicy.hasFixedSharePosition(ShareControlPolicy.Screen.YOUTUBE_SHORTS) &&
            !ShareControlPolicy.hasFixedSharePosition(ShareControlPolicy.Screen.YOUTUBE_POST),
            "YouTube uses the shared viewer and scrolling post policies");
        check(SourceControlCatalog.workflows(SourceControlCatalog.FACEBOOK).size() == 6,
            "Facebook setup screens");
        for (ShareControlPolicy.Screen s : SourceControlCatalog.screens(SourceControlCatalog.FACEBOOK)) {
            check(ShareControlPolicy.hasFixedSharePosition(s) == (s != ShareControlPolicy.Screen.FACEBOOK_FEED),
                "Facebook position class " + s);
            check(score(s, candidate("Share, 488 shares", "", "", 960, 1700, 1070, 1840)) > 0, "Reel share");
            check(score(s, candidate("Share button. Double tap to share the post.", "", "",
                360, 1270, 540, 1380)) > 0, "Facebook post");
            check(score(s, candidate("Share now", "Share", "action_share", 802, 1360, 1002, 1460)) == 0,
                "Posting action cannot substitute for Share");
        }
        check(!SourceControlCatalog.supports("com.example.other"), "unknown app excluded");
        check(!ShareControlPolicy.hasFixedSharePosition(ShareControlPolicy.Screen.TIKTOK_POST) &&
            !ShareControlPolicy.hasFixedSharePosition(ShareControlPolicy.Screen.INSTAGRAM_FEED),
            "scrolling feeds must use live Share discovery");
        check(ShareControlPolicy.hasFixedSharePosition(ShareControlPolicy.Screen.TIKTOK_STORY) &&
            ShareControlPolicy.hasFixedSharePosition(ShareControlPolicy.Screen.INSTAGRAM_STORY) &&
            ShareControlPolicy.hasFixedSharePosition(ShareControlPolicy.Screen.INSTAGRAM_REEL) &&
            ShareControlPolicy.hasFixedSharePosition(ShareControlPolicy.Screen.REDNOTE_POST),
            "fixed post views may use a screen-specific hint");

        for (String label : new String[]{"Share this recording", "مشاركة المقطع، ٧ مشاركات",
                "分享视频，21次分享", "Share album. 1.2K shares"}) {
            check(score(ShareControlPolicy.Screen.TIKTOK_POST,
                candidate(label, "", "pkg:id/g65", 970, 1350, 1040, 1440)) > 0, label);
        }
        for (String label : new String[]{"Share video to feed", "Like video", "Share with", "Send post."}) {
            check(score(ShareControlPolicy.Screen.TIKTOK_POST,
                candidate(label, "", "pkg:id/share_video", 970, 1350, 1040, 1440)) == 0, label);
        }
        check(score(ShareControlPolicy.Screen.TIKTOK_POST,
            candidate("Share video", "", "", 970, 1350, 1040, 1440)) > 0,
            "TikTok post Share accepted");
        check(score(ShareControlPolicy.Screen.TIKTOK_POST,
            candidate("Share", "", "", 30, 90, 110, 170)) == 0,
            "unrelated top-left Share rejected");
        check(score(ShareControlPolicy.Screen.TIKTOK_STORY,
            candidate("Share", "", "", 965, 2150, 1040, 2240)) > 0,
            "current Story Share accepted");
        check(score(ShareControlPolicy.Screen.TIKTOK_STORY,
            candidate("Share", "", "", 965, 1250, 1040, 1340)) == 0,
            "post rail cannot masquerade as Story Share");
        check(score(ShareControlPolicy.Screen.INSTAGRAM_STORY,
            candidate("Share", "", "", 965, 2150, 1040, 2240)) > 0,
            "Instagram Story Share accepted");
        check(score(ShareControlPolicy.Screen.INSTAGRAM_REEL,
            candidate("Share", "", "", 970, 1650, 1040, 1730)) > 0,
            "Reel rail Share accepted");
        check(score(ShareControlPolicy.Screen.INSTAGRAM_FEED,
            candidate("Send post.", "", "", 70, 1880, 150, 1960)) > 0,
            "feed Send post accepted");
        check(score(ShareControlPolicy.Screen.INSTAGRAM_FEED,
            candidate("Share", "", "", 970, 1650, 1040, 1730)) == 0,
            "Reel rail excluded from feed route");
        check(score(ShareControlPolicy.Screen.REDNOTE_POST,
            candidate("分享", "", "", 925, 100, 1010, 185)) > 0,
            "RedNote semantic Share accepted");
        check(score(ShareControlPolicy.Screen.REDNOTE_POST,
            candidate("", "", "", 925, 100, 1010, 185)) == 0,
            "unlabeled RedNote top-right icon is not assumed to be Share");
        check(ShareControlPolicy.score(ShareControlPolicy.Screen.REDNOTE_POST,
            new ShareControlPolicy.Candidate("", "", "com.xingin.xhs:id/navBarShareBtn",
                "android.widget.ImageView", 925, 100, 1010, 185, true, true),
            0, 0, RIGHT, BOTTOM, "") > 0,
            "RedNote clickable Share resource ID is accepted");
        check(ShareControlPolicy.score(ShareControlPolicy.Screen.REDNOTE_POST,
            new ShareControlPolicy.Candidate("", "", "com.xingin.xhs:id/moreOperateIV",
                "android.widget.ImageView", 975, 107, 1040, 172, true, true),
            0, 0, RIGHT, BOTTOM, "") > 0,
            "RedNote photo-post Share control is accepted");
        check(score(ShareControlPolicy.Screen.COPY_LINK,
            candidate("", "نسخ الرابط", "", 50, 1800, 250, 1900)) > 0,
            "Arabic Copy link accepted");
        check(score(ShareControlPolicy.Screen.COPY_LINK,
            candidate("", "复制链接", "", 50, 1800, 250, 1900)) > 0,
            "Chinese Copy link accepted");
        check(ShareControlPolicy.score(ShareControlPolicy.Screen.COPY_LINK,
            new ShareControlPolicy.Candidate("Copy link", "", "button", "android.widget.ImageView",
                47, 2076, 177, 2206, true, true), 0, 0, RIGHT, BOTTOM, "") >
            score(ShareControlPolicy.Screen.COPY_LINK,
                candidate("Copy link", "Copy link", "label", 51, 2226, 173, 2300)),
            "clickable Copy link icon wins over its separate label");
        check(ShareControlPolicy.score(ShareControlPolicy.Screen.INSTAGRAM_STORY,
            candidate("Share", "", "com.instagram.android:id/share", 965, 2150, 1040, 2240),
            0, 0, RIGHT, BOTTOM, "com.instagram.android:id/share") >
            score(ShareControlPolicy.Screen.INSTAGRAM_STORY,
                candidate("Share", "", "com.instagram.android:id/share", 965, 2150, 1040, 2240)),
            "verified semantic hint has priority");
        check(ShareControlPolicy.score(ShareControlPolicy.Screen.INSTAGRAM_STORY,
            candidate("", "", "com.instagram.android:id/share", 965, 2150, 1040, 2240),
            0, 0, RIGHT, BOTTOM, "com.instagram.android:id/share") == 0,
            "a saved Share ID cannot turn an unlabeled control into a Story Share");
        check(ShareControlPolicy.score(ShareControlPolicy.Screen.INSTAGRAM_STORY,
            candidate("Share", "", "com.instagram.android:id/share", 965, 1300, 1040, 1390),
            0, 0, RIGHT, BOTTOM, "com.instagram.android:id/share") == 0,
            "a saved Share ID cannot bypass current-screen position rules");
        System.out.println("ShareControlPolicyTest passed");
    }

    private static ShareControlPolicy.Candidate candidate(String description, String text,
            String id, int left, int top, int right, int bottom) {
        return new ShareControlPolicy.Candidate(description, text, id, "android.widget.ImageView",
            left, top, right, bottom, true, false);
    }

    private static int score(ShareControlPolicy.Screen screen,
            ShareControlPolicy.Candidate candidate) {
        return ShareControlPolicy.score(screen, candidate, 0, 0, RIGHT, BOTTOM, "");
    }

    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }

    private static String featureName(String packageName) {
        if (SourceControlCatalog.TIKTOK.equals(packageName)) return "TikTok";
        if (SourceControlCatalog.INSTAGRAM.equals(packageName)) return "Instagram";
        if (SourceControlCatalog.REDNOTE.equals(packageName)) return "RedNote";
        if (SourceControlCatalog.FACEBOOK.equals(packageName)) return "Facebook";
        if (SourceControlCatalog.YOUTUBE.equals(packageName)) return "YouTube";
        PublicSource source = PublicSource.fromPackage(packageName);
        if (source != null) return source.name;
        return "";
    }

    private static boolean hasFeatureTableRow(String features, String name) {
        for (String line : features.split("\\R"))
            if (line.startsWith("| " + name + " ")) return true;
        return false;
    }

    private static String featureRow(ShareControlPolicy.Screen screen) {
        switch (screen) {
            case TIKTOK_POST: return "| TikTok For You and playlist feed |";
            case TIKTOK_STORY: return "| TikTok current Story tab |";
            case INSTAGRAM_FEED: return "| Instagram scrolling Home feed |";
            case INSTAGRAM_REEL:
            case INSTAGRAM_STORY:
                return "| Instagram opened Reel and current Story tab |";
            case REDNOTE_POST: return "| RedNote opened photo or video post |";
            case FACEBOOK_FEED: return "| Facebook scrolling feed and posts |";
            case FACEBOOK_REEL: case FACEBOOK_VIDEO: case FACEBOOK_PLAYER:
                return "| Facebook Reels, videos and rotated player |";
            case FACEBOOK_PHOTO: return "| Facebook photo viewer |";
            case FACEBOOK_STORY: return "| Facebook current Story tab |";
            case KWAI_VIDEO: return "| Kwai short videos |";
            case LIKEE_VIDEO: return "| Likee short videos |";
            case PINTEREST_PIN: return "| Pinterest Pin viewer |";
            case PINTEREST_FEED: return "| Pinterest scrolling Pins |";
            case THREADS_VIEWER: return "| Threads media viewer |";
            case THREADS_FEED: return "| Threads feed |";
            case X_VIEWER: return "| X media viewer |";
            case X_FEED: return "| X timeline |";
            case DOUYIN_VIEWER: return "| Douyin post viewer |";
            case WEIBO_VIEWER: return "| Weibo media viewer |";
            case WEIBO_FEED: return "| Weibo feed |";
            case BLUESKY_VIEWER: return "| Bluesky media viewer |";
            case BLUESKY_FEED: return "| Bluesky feed |";
            case REDDIT_VIEWER: return "| Reddit media viewer |";
            case REDDIT_FEED: return "| Reddit feed |";
            case SNAPCHAT_SPOTLIGHT: return "| Snapchat Spotlight |";
            case NINEGAG_VIEWER: return "| 9GAG media viewer |";
            case NINEGAG_FEED: return "| 9GAG feed |";
            case YOUTUBE_SHORTS: return "| YouTube Shorts viewer |";
            case YOUTUBE_POST: return "| YouTube photo posts |";
            default: return "";
        }
    }
}
