package com.codex.mediadownloader;

import static com.codex.mediadownloader.ApplicationProfile.Kind;
import static com.codex.mediadownloader.ApplicationProfile.Screen;
import static com.codex.mediadownloader.ControlProfile.Mark.*;

/** Common, declarative viewer and feed policies. All actions use the existing control engine. */
final class PublicControls {
    private PublicControls() { }

    private static final String SHARE_LABEL =
        "share(?: (?:this )?(?:post|pin|video|photo|image|tweet|thread|clip))?(?: via[.…]*)?|" +
        "مشاركة(?: (?:المنشور|الفيديو|الصورة|التغريدة))?|分享(?:视频|帖子|微博|作品)?|转发给朋友|" +
        "compartilhar(?: publicação| vídeo)?|compartir(?: publicación| video)?|partager|teilen|поделиться";

    static ControlProfile profile(PublicSource source) {
        ControlProfile.Builder builder = new ControlProfile.Builder(source.packageName, source.name, 1,
            (workflow, url) -> {
                PublicLink link = PublicLink.parse(url);
                boolean known = source.viewer != null && source.viewer.name().equals(workflow) ||
                    source.feed != null && source.feed.name().equals(workflow);
                return known && link != null && link.source == source ? link.readUrl() : "";
            })
            .labels(SHARE, SHARE_LABEL, "Share", "مشاركة", "分享", "Compart", "Partager", "Teilen", "Поделиться")
            .labels(SECONDARY, "(?:" + SHARE_LABEL + ")|[\\p{Nd}.,]+[kmb万亿]?")
            .shareRoleInRows()
            .labels(COUNTED_SHARE, "(?:share|مشاركة|分享)[ ,،:]+[\\p{Nd}.,]+[kmb万亿]?(?: shares?)?")
            .labels(CLIP, "video progress|play video|pause video|تقدم الفيديو|播放进度|暂停播放|视频进度",
                "Video progress", "Play video", "Pause video", "تقدم الفيديو", "进度", "暂停播放")
            .labels(FULL_MEDIA, "(?:image|photo|video|pin)(?: attachment| player| viewer| \\p{Nd}+ of \\p{Nd}+)?|" +
                "图片|视频|صورة|فيديو", "Image", "Photo", "Video", "Pin", "图片", "视频", "صورة", "فيديو")
            .labels(PLAYER, "close (?:image|photo|video|media) viewer|exit full ?screen|退出全屏|الخروج من وضع ملء الشاشة",
                "viewer", "Exit full", "退出全屏", "الخروج من وضع")
            .labels(OWNER, "@[^\\s]{2,80}|(?:view (?:profile|post) of|posted by) .{2,100}")
            .labels(EXCLUDE, ".*(?:likes?|comments?|views?|followers?|shares?|replies|ago).*")
            .labels(COUNT, "^(?:image|photo|media)\\s+\\p{Nd}+\\s+of\\s+(\\p{Nd}{1,3})(?![\\p{L}\\p{Nd}_])|" +
                "^صورة\\s+\\p{Nd}+\\s+من\\s+(\\p{Nd}{1,3})(?![\\p{L}\\p{Nd}_])|" +
                "^图片\\s*\\p{Nd}+\\s*/\\s*(\\p{Nd}{1,3})(?!\\p{Nd})")
            .labels(PERMALINK, "(?:permalink|current (?:post|video|pin|tweet) link)\\s*[:：]\\s*(https://\\S+)")
            .labels(PERMALINK_ID, "(?:post_|video_|pin_|tweet_)?permalink");
        if (source == PublicSource.NINEGAG) {
            builder.rowActions("postContainer", "postFooterContainerCompose")
                .viewerActions("overlayViewContainer", "postActionCompose");
        }
        if (source == PublicSource.X) {
            // A virtual pager can omit every nested button from both Android indexes.
            builder.labels(ROW_LIST, "scaffold_home_tabbed")
                .labels(ROW_MARKER, "timeline_post");
        }
        if (source == PublicSource.THREADS) {
            // One post occupies several siblings in the virtual feed, sometimes out of tree order.
            builder.labels(ROW_LIST, "IgLazyColumn")
                .labels(ROW_CONTAINER, "FeedPostRow")
                .labels(ROW_HEADER, "feed_post_action_menu_button|feed_post_header");
        }
        if (source == PublicSource.REDDIT) {
            // Compose exposes the post summary and footer tag, but no individual icon IDs.
            builder.labels(ROW_LIST, "feed_lazy_column")
                .labels(ROW_CONTAINER, "post_unit")
                .labels(ROW_FOOTER, "post_footer", "post_footer")
                .labels(ROW_SUMMARY, ".{12,2000}", "comments", "upvotes", "comment", "تعليق", "تصويت")
                .labels(VIEWER_PAGER, "fbp_vertical_pager")
                .labels(VIEWER_ROOT, "video_metadata")
                .labels(VIEWER_ACTIONS, "action_bar")
                .labels(OBSTRUCTING_LAYER, "bottom_sheet_layout|share_bottom_sheet|fbp_overflow_item_text")
                .labels(ITEM_LABEL, "(?:post title, .{1,300}|.{1,96}, post creator)");
        }
        if (source.viewer != null) {
            ControlProfile.LayoutRule viewer = new ControlProfile.LayoutRule(source.viewer.name(), source.viewer,
                Screen.VIEWER, Kind.AUTO, source.resolver, ControlRoute.SHARE_COPY).withShareVia();
            if (source == PublicSource.SNAPCHAT) {
                // A generic Share or a video in Chat, Camera or Stories is insufficient.
                builder.labels(ACTIVE_TAB, "spotlight|منصة الأضواء|الأضواء", "Spotlight", "الأضواء");
                viewer.when(ACTIVE_TAB, SHARE);
            } else if (source.feed == null) viewer.when(SHARE).when(CLIP).when(FULL_MEDIA);
            else viewer.when(PLAYER, SHARE).when(FULL_MEDIA, SHARE).unless(SCROLLING_SHARE);
            builder.layout(viewer);
        }
        if (source.feed != null) builder.layout(new ControlProfile.LayoutRule(source.feed.name(), source.feed,
            Screen.FEED, Kind.AUTO, source.resolver, ControlRoute.SHARE_COPY).withShareVia().when(ROW_SHARE));
        return builder.build();
    }
}
