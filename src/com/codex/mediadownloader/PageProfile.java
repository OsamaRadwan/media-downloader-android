package com.codex.mediadownloader;

import java.io.IOException;
import java.net.URI;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONObject;

/** Built-in data only. URL ownership and media-host checks still belong to the source. */
final class PageProfile {
    private static final String ROOT = "[data-post-id],[data-story-id],[data-shortcode],[data-item-id],article,[role=article]";
    private static final String SLIDE = "[data-slide-index],[aria-posinset],[data-swiper-slide-index],.swiper-slide,[aria-roledescription=slide]";
    private static final String NEXT = "button[rel=next],[data-carousel-next],[aria-label=Next i],.swiper-button-next";
    private static final String PREV = "button[rel=prev],[data-carousel-prev],[aria-label=Previous i],.swiper-button-prev";
    private static final String END = "[data-carousel-end=true],[data-last-slide=true]";
    private static final String NO_MEDIA = "header,footer,aside,nav,dialog,[role=banner],[data-ad],[data-recommendation]," +
        "[data-avatar],[data-profile-picture],[data-sponsored],[data-testid*=avatar i],[class*=avatar i]," +
        "[class*=recommend i],[class*=suggested i],[class*=related-post i],[class*=sponsor i],[class*=profile-pic i]";
    private static final String MEDIA = "[data-original],[data-original-src],[data-full-src],picture img,video,img[src],img[srcset],img[data-src],img[data-srcset]";
    private static final String ORIGINALS = "data-original data-original-src data-full-src";
    final String platform, roots, slides, next, previous, end, exclude, media, originals;
    final String[] resourceHosts, assetHosts;
    final Pattern exactPath;
    final boolean photos, videos, albums, stories;

    // A compatible provider can supply a full URL expression with a single ID capture.
    // Built-ins use the more restrictive existing URL decoders instead.
    PageProfile(String name, String pagePattern, String resources, String assets, String kinds,
                String root, String slide, String forward, String back, String last, String media, String omit) {
        this(name,pagePattern,resources,assets,kinds,root,slide,forward,back,last,media,omit,ORIGINALS);
    }

    PageProfile(String name, String pagePattern, String resources, String assets, String kinds,
                String root, String slide, String forward, String back, String last, String media, String omit,
                String originals) {
        if (!originals.matches("data-[a-z0-9-]{1,48}(?: data-[a-z0-9-]{1,48}){0,7}"))
            throw new IllegalArgumentException("Invalid original-media attributes");
        this.originals=originals;
        this.platform = name;
        this.exactPath = pagePattern.isEmpty() ? null : Pattern.compile(pagePattern);
        this.resourceHosts = resources.split(" ");
        this.assetHosts = assets.split(" ");
        this.photos = kinds.contains("p");
        this.videos = kinds.contains("v");
        this.albums = kinds.contains("a");
        this.stories = kinds.contains("s");
        this.roots = root; this.slides = slide; this.next = forward; this.previous = back;
        this.end = last; this.media = media; this.exclude = omit.startsWith(NO_MEDIA)?omit:NO_MEDIA + plus(omit);
    }

    private static String plus(String value) { return value.isEmpty() ? "" : "," + value; }

    private static PageProfile source(String name, String kinds, String hosts, String scope, String slides,
                                      String omit) {
        return new PageProfile(name, "", hosts, "", kinds, ROOT + plus(scope), SLIDE + plus(slides),
            NEXT, PREV, END, MEDIA, omit);
    }

    private static final PageProfile[] ALL = {
        source("instagram", "pvas", "instagram.com cdninstagram.com fbcdn.net", "main section[role=presentation]",
            "ul li[role=presentation]", "[data-testid*=suggested]"),
        source("tiktok", "pvas", "tiktok.com tiktokcdn.com tiktokcdn-us.com tiktokcdn-eu.com tiktokv.com ttwstatic.com tiktokcdn-in.com",
            "[data-e2e=browse-video],[data-e2e=video-detail],[data-e2e=photo-detail]", "[data-e2e=photo-slide]",
            "[data-e2e*=recommend],[data-e2e*=comment]"),
        source("rednote", "pva", "xiaohongshu.com rednote.com xhscdn.com rednotecdn.com",
            "#noteContainer,.note-detail-mask .note-container,[data-note-id]", "", ".note-comment,.author-wrapper"),
        source("facebook", "pvas", "facebook.com fbcdn.net fbsbx.com", "[data-pagelet^=Reels],[data-video-id]",
            "", "[data-pagelet^=FeedUnit]:not([data-post-id])"),
        source("youtube", "pva", "youtube.com ytimg.com googlevideo.com ggpht.com googleusercontent.com gstatic.com",
            "ytd-reel-video-renderer[is-active],ytd-backstage-post-renderer,ytm-reel-item-renderer[active],[data-video-id]",
            "", "ytd-compact-video-renderer,#related"),
        source("kwai", "v", "kwai.com kwai.net kwai-video.com", ".video-detail,[data-video-id]", "", ""),
        source("likee", "v", "likee.video like.video likeevideo.com like-video.com", ".video-detail,[data-video-id]", "", ""),
        source("pinterest", "pv", "pinterest.com pinimg.com", "[data-test-id=pin-closeup-image],[data-pin-id]", "", "[data-test-id=pin-grid]"),
        source("threads", "pva", "threads.net threads.com cdninstagram.com fbcdn.net", "[data-pressable-container]", "", "[data-reply]"),
        source("x", "pva", "x.com twitter.com twimg.com", "[data-testid=tweet]", "[data-testid=tweetPhoto]", "[data-testid=cardWrapper]"),
        source("douyin", "pva", "douyin.com douyinvod.com douyinpic.com zjcdn.com byteimg.com amemv.com bytecdn.cn douyinstatic.com",
            "[data-e2e=video-detail],[data-aweme-id]", "", "[data-e2e*=recommend]"),
        source("weibo", "pva", "weibo.com weibo.cn sinaimg.cn weibocdn.com", "[data-mid]", "", ".woo-retweet"),
        source("bluesky", "pva", "bsky.app bsky.social bsky.network bsky.video", "[data-testid^=postThreadItem]", "", "[data-testid=quotePost]"),
        source("reddit", "pva", "reddit.com redditstatic.com redd.it", "shreddit-post", "li[slot^=page-]", "shreddit-comment"),
        source("snapchat", "v", "snapchat.com sc-cdn.net", "[data-video-id],main [data-snap-id]", "", ""),
        source("ninegag", "pv", "9gag.com 9cache.com", "[data-post-id]", "", ".comment-list")
    };

    static PageProfile forPlatform(String name) throws IOException {
        for (PageProfile rule : ALL) if (rule.platform.equals(name)) return rule;
        throw BrowserPost.invalid();
    }

    static boolean allowed(String[] domains, String address) {
        URI uri = PublicLink.https(address, 16384);
        if (uri == null || uri.getRawFragment() != null) return false;
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        for (String domain : domains)
            if (!domain.isEmpty() && (host.equals(domain) || host.endsWith("." + domain))) return true;
        return false;
    }

    String customId(String url) {
        if (exactPath == null || !allowed(resourceHosts, url)) return "";
        Matcher match = exactPath.matcher(url);
        return match.matches() && match.groupCount() == 1 ? match.group(1) : "";
    }

    /** Restrict subresources even on redirect hops that do not reach WebViewClient.
     * Append a separate policy so any stricter original policy still applies. */
    String policy(String original) {
        StringBuilder hosts=new StringBuilder("'self'");
        for (String domain:resourceHosts)
            if (domain.matches("[a-z0-9]+(?:[a-z0-9-]*\\.)+[a-z]{2,}"))
                hosts.append(" https://").append(domain).append(" https://*.").append(domain);
        String policy="default-src 'none'; base-uri 'self'; form-action 'none'; frame-src 'none'; "+
            "object-src 'none'; worker-src 'none'; script-src 'unsafe-inline' "+hosts+
            "; style-src 'unsafe-inline' "+hosts+"; connect-src "+hosts+
            "; img-src data: blob: "+hosts+"; media-src blob: "+hosts+"; font-src data: "+hosts;
        return original==null || original.isEmpty()?policy:original+", "+policy;
    }

    JSONObject settings() throws Exception {
        return new JSONObject().put("root", roots).put("slide", slides).put("next", next).put("prev", previous)
            .put("last", end).put("omit", exclude).put("media", media).put("originals",originals);
    }
}
