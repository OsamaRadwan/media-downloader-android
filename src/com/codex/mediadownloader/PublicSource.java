package com.codex.mediadownloader;

import java.net.URI;
import java.util.Locale;

/** Providers using the common public-post contract. Never derive a package name from a URL. */
enum PublicSource {
    KWAI("Kwai", "com.kwai.video", MediaLinks.Resolver.KWAI, OverlayPlacement.KWAI_VIDEO, null,
        "kwai.net", "kwai.com", "kwai-video.com"),
    LIKEE("Likee", "video.like", MediaLinks.Resolver.LIKEE, OverlayPlacement.LIKEE_VIDEO, null,
        "like.video", "likee.video", "likeevideo.com", "like-video.com"),
    PINTEREST("Pinterest", "com.pinterest", MediaLinks.Resolver.PINTEREST, OverlayPlacement.PINTEREST_PIN, OverlayPlacement.PINTEREST_FEED,
        "pinimg.com"),
    THREADS("Threads", "com.instagram.barcelona", MediaLinks.Resolver.THREADS, OverlayPlacement.THREADS_VIEWER, OverlayPlacement.THREADS_FEED,
        "cdninstagram.com", "fbcdn.net"),
    X("X", "com.twitter.android", MediaLinks.Resolver.X, OverlayPlacement.X_VIEWER, OverlayPlacement.X_FEED,
        "pbs.twimg.com", "video.twimg.com"),
    DOUYIN("Douyin", "com.ss.android.ugc.aweme", MediaLinks.Resolver.DOUYIN, OverlayPlacement.DOUYIN_VIEWER, null,
        "aweme.snssdk.com", "douyinvod.com", "douyinpic.com", "zjcdn.com", "byteimg.com", "amemv.com", "bytecdn.cn", "douyinstatic.com"),
    WEIBO("Weibo", "com.sina.weibo", MediaLinks.Resolver.WEIBO, OverlayPlacement.WEIBO_VIEWER, OverlayPlacement.WEIBO_FEED,
        "sinaimg.cn", "weibocdn.com"),
    BLUESKY("Bluesky", "xyz.blueskyweb.app", MediaLinks.Resolver.BLUESKY, OverlayPlacement.BLUESKY_VIEWER, OverlayPlacement.BLUESKY_FEED),
    REDDIT("Reddit", "com.reddit.frontpage", MediaLinks.Resolver.REDDIT, OverlayPlacement.REDDIT_VIEWER, OverlayPlacement.REDDIT_FEED,
        "i.redd.it", "v.redd.it", "preview.redd.it"),
    SNAPCHAT("Snapchat Spotlight", "com.snapchat.android", MediaLinks.Resolver.SNAPCHAT, OverlayPlacement.SNAPCHAT_SPOTLIGHT, null,
        "sc-cdn.net"),
    NINEGAG("9GAG", "com.ninegag.android.app", MediaLinks.Resolver.NINEGAG, OverlayPlacement.NINEGAG_VIEWER,
        OverlayPlacement.NINEGAG_FEED);

    final String platform, name, packageName;
    final MediaLinks.Resolver resolver;
    final OverlayPlacement viewer, feed;
    private final String[] mediaDomains;

    /** Settings for the validated document URL, independent of the app's UI profile. */
    enum DocumentClient { DEFAULT, MOBILE, ANDROID }

    DocumentClient documentClient() {
        switch (this) {
            case THREADS: case REDDIT: return DocumentClient.ANDROID;
            case LIKEE: case DOUYIN: case WEIBO: return DocumentClient.MOBILE;
            default: return DocumentClient.DEFAULT;
        }
    }

    PublicSource(String label, String packageName, MediaLinks.Resolver resolver,
                 OverlayPlacement viewer, OverlayPlacement feed, String... domains) {
        this.platform = name().toLowerCase(Locale.ROOT);
        this.name = label;
        this.packageName = packageName;
        this.resolver = resolver;
        this.viewer = viewer;
        this.feed = feed;
        mediaDomains = domains;
    }

    private static final PublicSource[] ALL = values();

    static PublicSource platform(String id) {
        for (PublicSource source : ALL) if (source.platform.equals(id)) return source;
        return null;
    }

    static boolean supportsPairedTracks(String platform) {
        PublicSource source = platform(platform);
        return source == THREADS || source == REDDIT;
    }

    static PublicSource fromPackage(String app) {
        for (PublicSource source : ALL) if (source.packageName.equals(app)) return source;
        return null;
    }

    static PublicSource fromResolver(MediaLinks.Resolver resolver) {
        for (PublicSource source : ALL) if (source.resolver == resolver) return source;
        return null;
    }

    /** Only HTTPS on the provider's own media domains, without credentials or custom ports. */
    boolean media(String url) {
        URI target = PublicLink.https(url, 16384);
        if (target == null || target.getRawFragment() != null || target.getRawPath().length() <= 1) return false;
        if (this == BLUESKY) return !BlueskyBlob.identity(target).isEmpty();
        if (this == NINEGAG) return !NineGagResolver.assetId(target).isEmpty();
        String host = target.getHost().toLowerCase(Locale.ROOT);
        if (this == REDDIT) {
            for (String domain : mediaDomains) if (host.equals(domain)) return true;
            return false;
        }
        for (String domain : mediaDomains)
            if (host.equals(domain) || host.endsWith("." + domain)) return true;
        return false;
    }

    boolean validId(String id) {
        if (id == null) return false;
        switch (this) {
            case KWAI: return id.matches("[0-9]{10,22}");
            case LIKEE: return id.matches("[0-9]{10,22}");
            case PINTEREST: return id.matches("[0-9]{6,24}");
            case THREADS: return id.matches("[A-Za-z0-9_-]{7,20}");
            case X: return id.matches("[1-9][0-9]{0,19}");
            case DOUYIN: return id.matches("[0-9]{15,22}");
            case WEIBO: return id.matches("[1-9][0-9]{12,19}");
            case REDDIT: return id.matches("[a-z0-9]{4,12}|comment_[a-z0-9]{4,12}_" +
                PublicLink.REDDIT_REPLY_ID + "|(?:img|vid)_[A-Za-z0-9_-]{6,40}|giphy_" + PublicLink.REDDIT_GIF_ID);
            case SNAPCHAT: return id.matches("[A-Za-z0-9_-]{24,180}");
            case NINEGAG: return id.matches("[A-Za-z0-9]{5,14}");
            case BLUESKY: return id.matches("(?:[a-z2-7]{24}|w[0-9a-f]{32})_[A-Za-z0-9._~-]{1,64}");
            default: return false;
        }
    }
}
