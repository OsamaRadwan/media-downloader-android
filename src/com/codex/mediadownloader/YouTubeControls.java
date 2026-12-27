package com.codex.mediadownloader;

import static com.codex.mediadownloader.ApplicationProfile.Kind;
import static com.codex.mediadownloader.ApplicationProfile.Screen;
import static com.codex.mediadownloader.ControlProfile.Mark.*;

/** Source vocabulary and link contracts only. All targeting, learning and actions are shared. */
final class YouTubeControls {
    private YouTubeControls() { }

    static final ControlProfile PROFILE = new ControlProfile.Builder(
            SourceControlCatalog.YOUTUBE, "YouTube", 1, YouTubeControls::clean)
        .labels(SHARE, "share(?: (?:this )?(?:video|short|post))?|مشاركة(?: هذا الفيديو| هذا المنشور| الفيديو)?|分享(?:视频|帖子)?",
            "Share", "مشاركة", "分享")
        .labels(SECONDARY, "share|مشاركة|分享")
        .labels(ROW_SHARE, "share(?: (?:this )?post)?|مشاركة(?: هذا المنشور)?|分享(?:帖子)?")
        .labels(ACTIVE_TAB, "posts|community|المنشورات|المشاركات|المنتدى|帖子|社区",
            "Posts", "Community", "المنشورات", "المشاركات", "المنتدى", "帖子", "社区")
        .labels(CLIP, "remix|see more videos using this sound|video progress|تقدّم الفيديو|ريمكس|混剪",
            "Remix", "Video Progress", "See more videos using this sound", "تقدّم الفيديو", "ريمكس", "混剪")
        .labels(FULL_MEDIA, "(?:image|photo)(?: attachment| post| \\p{Nd}+ of \\p{Nd}+)?|" +
            "صورة(?: مرفقة| \\p{Nd}+ من \\p{Nd}+)?|图片(?:附件)?",
            "Image", "Photo", "صورة", "图片")
        .labels(OWNER, "go to channel @.+|@\\S+|الانتقال إلى قناة .+|.{1,500}#shorts.*")
        .labels(EXCLUDE, ".*(?:comments|likes?|views|subscribe|shares?|seconds|ago).*")
        .labels(COUNT, "^(?:image|photo)\\s+\\p{Nd}+\\s+of\\s+(\\p{Nd}{1,3})(?![\\p{L}\\p{N}_])|" +
            "^صورة\\s+\\p{Nd}+\\s+من\\s+(\\p{Nd}{1,3})(?![\\p{L}\\p{N}_])")
        .labels(PERMALINK, "(?:permalink|current (?:post|video|short) link)\\s*[:：]\\s*(https://\\S+)")
        .labels(PERMALINK_ID, "(?:post_|video_)?permalink")
        .layout(new ControlProfile.LayoutRule("YOUTUBE_SHORTS", OverlayPlacement.YOUTUBE_SHORTS,
            Screen.VIEWER, Kind.AUTO, MediaLinks.Resolver.YOUTUBE, ControlRoute.SHARE_COPY)
            // The viewer exports its progress control to the accessibility index.
            // Share can be a virtual child visible only to the live action lookup.
            // Shorts can display a full-frame image post without a video player.
            .when(CLIP).unless(ACTIVE_TAB)
            .when(FULL_MEDIA).unless(ACTIVE_TAB))
        .layout(new ControlProfile.LayoutRule("YOUTUBE_POST", OverlayPlacement.YOUTUBE_POST,
            Screen.FEED, Kind.AUTO, MediaLinks.Resolver.YOUTUBE, ControlRoute.SHARE_COPY)
            .when(ACTIVE_TAB))
        .build();

    static String clean(String workflow, String value) {
        YouTubeLinks link = YouTubeLinks.parse(value);
        if (link == null) return "";
        if ("YOUTUBE_SHORTS".equals(workflow)) return link.url;
        return link.post && "YOUTUBE_POST".equals(workflow) ? link.url : "";
    }
}
