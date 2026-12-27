package com.codex.mediadownloader;

import static com.codex.mediadownloader.ControlProfile.Mark.*;
import static com.codex.mediadownloader.ApplicationProfile.Kind;
import static com.codex.mediadownloader.ApplicationProfile.Screen;
import static com.codex.mediadownloader.ControlProfile.LayoutRule;

/** Labels, screen definitions and link contracts. All UI inspection is shared. */
final class FacebookControls {
    private FacebookControls() { }

    private static LayoutRule view(String workflow, Screen type, Kind kind) {
        return new LayoutRule(workflow, OverlayPlacement.valueOf(workflow), type, kind,
            MediaLinks.Resolver.FACEBOOK, ControlRoute.SHARE_COPY);
    }

    static final ControlProfile PROFILE = new ControlProfile.Builder(
            SourceControlCatalog.FACEBOOK, "Facebook", 1,
            (workflow, link) -> accepts(workflow, link) ? FacebookLinks.clean(link) : "")
        .feed("android:id/list", 4)
        .labels(SHARE, "share(?: (?:post|photo|video|reel|story|this reel|this video))?|" +
            "مشاركة(?: الفيديو| القصة)?|分享(?:视频)?", "Share", "مشاركة", "分享")
        .labels(ROW_SHARE, "(?:share button(?:\\. double tap to share (?:the|this) post)?|" +
            "زر (?:ال)?مشاركة(?:\\. اضغط مرتين لمشاركة (?:هذا )?المنشور)?)\\.?|مشاركة المنشور|分享帖子")
        .labels(COUNTED_SHARE, "share[,，]\\s*\\p{N}[\\p{N}.,\\s]*[kmb]?\\s+shares?\\.?|" +
            "مشاركة[،,]\\s*\\p{N}[\\p{N}.,\\s]*\\s+مشارك(?:ة|ات)")
        .labels(SECONDARY, "share|مشاركة|分享|[\\p{N}.,\\s\\u200e\\u200f]+[kmb]?")
        .labels(BLOCKED, "share now|مشاركة الآن|立即分享")
        .labels(ROW_MENU, "more options for .{0,160}post\\.?|المزيد من الخيارات (?:ل)?منشور.{0,160}",
            "More options for", "المزيد من الخيارات")
        .labels(MENU, "more|more options|المزيد|خيارات إضافية")
        .labels(NESTED_MENU, "more options for this item|المزيد من الخيارات لهذا العنصر")
        .labels(SHARE_IN_MENU, "share this story|مشاركة هذه القصة")
        .labels(POSITION, "story \\p{Nd}+ of \\p{Nd}+|(?:ال)?قصة \\p{Nd}+ من \\p{Nd}+")
        .labels(STORY, "story viewer|(?:pause|resume|next|previous) story|reply to story.*|" +
            "send a reply to .+|عرض القصة التالية|إيقاف القصة مؤقتًا|رد على القصة", "Story", "قصة")
        .labels(FULL_MEDIA, "photo|صورة", "Photo", "صورة")
        .labels(CLIP, "reel details|تفاصيل الريلز|navigate to your reels profile",
            "Reel details", "تفاصيل الريلز", "Navigate to your Reels profile")
        .labels(PLAYER, "video player|tap to show video controls", "Video player", "Tap to show video controls")
        .labels(TABS, "more like this|محتوى مشابه", "More like this", "محتوى مشابه")
        .labels(OWNER, "view .+profile|.+profile picture|more options for .+|صورة الملف الشخصي.*|story by .+")
        .labels(EXCLUDE, ".*(?:comment|reaction|like|share|view|ago).*")
        .labels(COUNT, "^(?:(?:photo|video|image)\\s+\\p{Nd}+\\s+of\\s+(\\p{Nd}{1,3})|" +
            "(?:صورة|فيديو)\\s+\\p{Nd}+\\s+من\\s+(\\p{Nd}{1,3}))(?=$|[\\s,.:،])")
        .labels(PERMALINK, "(?:permalink|current (?:post|video|reel|photo|story) link|" +
            "رابط (?:المنشور|القصة) الحالي)\\s*[:：]\\s*(https://\\S+)")
        .labels(PERMALINK_ID, "(?:(?:post|video|reel|photo|story)_)?permalink")
        .layout(view("FACEBOOK_STORY", Screen.STORY, Kind.AUTO).when(STORY).withMenu())
        .layout(view("FACEBOOK_PHOTO", Screen.VIEWER, Kind.PHOTO).when(FULL_MEDIA))
        .layout(view("FACEBOOK_FEED", Screen.FEED, Kind.AUTO).when(ROW_SHARE).unless(COUNTED_SHARE, CLIP)
            .when(ROW_MENU).unless(SHARE).withMenu())
        .layout(view("FACEBOOK_PLAYER", Screen.PLAYER, Kind.VIDEO)
            .when(WIDE, COUNTED_SHARE).when(WIDE, SHARE, CLIP).when(WIDE, BOTTOM_SHARE)
            .when(WIDE, SHARE, PLAYER).noTextClues().withRotatingMenu())
        .layout(view("FACEBOOK_REEL", Screen.VIEWER, Kind.VIDEO)
            .when(COUNTED_SHARE).when(SHARE, CLIP))
        .layout(view("FACEBOOK_VIDEO", Screen.VIEWER, Kind.VIDEO)
            .when(BOTTOM_SHARE, TABS).when(BOTTOM_SHARE, PLAYER).noTextClues())
        .build();

    /** A post permalink can represent any media type. Verify the resolved type
     * before submitting an opened viewer to the shared file transfer path. */
    static boolean acceptsResult(String workflow, StreamResolver.Result result) {
        if (!accepts(workflow, result.pageUrl)) return false;
        if ("FACEBOOK_FEED".equals(workflow)) return true;
        if ("FACEBOOK_STORY".equals(workflow))
            return result.isAlbum() ? result.albumItems.size() == 1 : !result.candidates.isEmpty();
        if ("FACEBOOK_PHOTO".equals(workflow)) return !result.photos.isEmpty();
        return ("FACEBOOK_VIDEO".equals(workflow) || "FACEBOOK_REEL".equals(workflow) ||
            "FACEBOOK_PLAYER".equals(workflow)) && (!result.candidates.isEmpty() || result.hasAlbumVideos());
    }

    static boolean accepts(String workflow, String url) {
        FacebookLinks.Link link = FacebookLinks.parse(url);
        if (link == null) return false;
        boolean story = "FACEBOOK_STORY".equals(workflow);
        if (link.kind == FacebookLinks.Kind.SHORT) {
            if (link.url.startsWith(FacebookLinks.ROOT + "/share/s/")) return story;
            if (link.url.startsWith(FacebookLinks.ROOT + "/share/p/")) return !story;
            if (link.url.startsWith(FacebookLinks.ROOT + "/share/r/") ||
                link.url.startsWith(FacebookLinks.ROOT + "/share/v/") ||
                link.url.startsWith("https://fb.watch/"))
                return !story && !"FACEBOOK_PHOTO".equals(workflow);
            return true;
        }
        if (link.kind == FacebookLinks.Kind.STORY || story) return story && link.kind == FacebookLinks.Kind.STORY;
        if ("FACEBOOK_FEED".equals(workflow) || link.kind == FacebookLinks.Kind.POST) return true;
        if ("FACEBOOK_PHOTO".equals(workflow)) return link.kind != FacebookLinks.Kind.VIDEO;
        return link.kind == FacebookLinks.Kind.VIDEO;
    }
}
