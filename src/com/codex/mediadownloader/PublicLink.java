package com.codex.mediadownloader;

import java.net.URI;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A clean permalink or a link that requires a redirect or a provider identity lookup. */
final class PublicLink {
    final PublicSource source;
    final String id, url, author;
    final boolean unresolved;
    // Use the full, query-free public path for reads. History and metadata keep the stable ID URL.
    final String redditPath;

    private PublicLink(PublicSource source, String id, String url, String author, boolean unresolved) {
        this(source, id, url, author, unresolved, "");
    }

    private PublicLink(PublicSource source, String id, String url, String author, boolean unresolved,
                       String redditPath) {
        this.redditPath = redditPath;
        this.source = source;
        this.id = id;
        this.url = url;
        this.author = author;
        this.unresolved = unresolved;
    }

    private static PublicLink item(PublicSource source, String id, String url, String author) {
        return source.validId(id) ? new PublicLink(source, id, url, author, false) : null;
    }

    private static PublicLink alias(PublicSource source, String host, String path) {
        return new PublicLink(source, "", "https://" + host + path, "", true);
    }

    // A provider lookup has an intermediate ID (e.g. the video object or record key).
    // Ordinary short links have no ID until their destination has been checked.
    boolean needsRedirect() { return unresolved && id.isEmpty(); }

    boolean redditComment() { return source == PublicSource.REDDIT && id.startsWith("comment_"); }

    // Only this exact attachment may use its external origin. It does not
    // become a general media host for posts, galleries or redirect targets.
    boolean permitsMedia(String address) {
        if (source == PublicSource.REDDIT && id.startsWith("giphy_")) return url.equals(address);
        return source.media(address);
    }

    /** Query-free retrieval address. Identity, history links and file metadata always use url. */
    String readUrl() {
        return redditPath.isEmpty() ? url : "https://www.reddit.com" + redditPath;
    }

    String key() {
        if (!unresolved) return source.platform + ":id:" + id;
        // A named record still identifies a post before its stable owner ID is known.
        // Only an opaque redirect lacks independent on-screen evidence.
        return source.platform + (needsRedirect() ? ":link:" : ":lookup:") + url.substring(8);
    }

    static URI https(String value, int maxLength) {
        if (value == null || value.length() > maxLength || !value.regionMatches(true, 0, "https://", 0, 8))
            return null;
        try {
            URI uri = new URI(value);
            if (uri.getHost() == null || !uri.getHost().equalsIgnoreCase(uri.getRawAuthority()) ||
                uri.getRawPath() == null || !uri.getRawPath().startsWith("/")) return null;
            return uri;
        } catch (Exception ignored) { return null; }
    }

    static PublicLink parse(String value) {
        URI uri = https(value, 8192);
        return uri == null ? null : parse(uri);
    }

    static PublicLink parse(URI uri) {
        if (uri == null || !"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null ||
            !uri.getHost().equalsIgnoreCase(uri.getRawAuthority()) || uri.getRawPath() == null) return null;
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        String path = uri.getRawPath();
        if (path.length() > 512 || path.contains("//")) return null;
        if (path.startsWith("/pin/") && PIN_HOST.matcher(host).matches()) return pinterest(path);
        switch (host) {
            case "kwai.com": case "www.kwai.com": case "m.kwai.com":
                return kwai(path);
            case "k.kwai.com": case "s.kw.ai": case "kw.ai": case "s.kwai.app":
            case "kwai-video.com": case "www.kwai-video.com":
                if (path.matches("/(?:(?:p|s)/)?[a-zA-Z0-9_-]{4,64}/?"))
                    return alias(PublicSource.KWAI, host, path);
                return null;
            case "likee.video": case "www.likee.video": case "l.likee.video":
            case "v.likee.video": case "link.likee.video":
                return likee(host, path);
            case "pin.it":
                return path.matches("/[A-Za-z0-9_-]{4,36}/?") ? alias(PublicSource.PINTEREST, host, path) : null;
            case "api.pinterest.com":
                return path.matches("/url_shortener/[A-Za-z0-9_-]{4,36}/redirect/?") ?
                    alias(PublicSource.PINTEREST, host, path) : null;
            case "threads.net": case "www.threads.net": case "threads.com": case "www.threads.com":
                return threads(path);
            case "x.com": case "www.x.com": case "mobile.x.com":
            case "twitter.com": case "www.twitter.com": case "mobile.twitter.com": case "m.twitter.com":
                return status(path);
            case "v.douyin.com":
                return path.matches("/[A-Za-z0-9_-]{4,70}/?") ? alias(PublicSource.DOUYIN, host, path) : null;
            case "douyin.com": case "www.douyin.com": case "m.douyin.com":
            case "www.iesdouyin.com": case "iesdouyin.com":
                return douyin(path);
            case "weibo.com": case "www.weibo.com": case "m.weibo.cn": case "weibo.cn":
            case "video.weibo.com": case "h5.video.weibo.com":
                return weibo(host, path, uri.getRawQuery());
            case "t.cn":
                return path.matches("/[A-Za-z0-9]{5,14}/?") ? alias(PublicSource.WEIBO, host, path) : null;
            case "www.reddit.com": case "reddit.com": case "old.reddit.com": case "m.reddit.com":
            case "redd.it": case "i.redd.it": case "v.redd.it":
                return reddit(host, path, uri.getRawQuery());
            case "preview.redd.it":
                return redditPreview(uri);
            case "media.giphy.com":
                Matcher gif = REDDIT_GIF.matcher(path);
                if (uri.getRawQuery() != null || uri.getRawFragment() != null || !gif.matches()) return null;
                return item(PublicSource.REDDIT, "giphy_" + gif.group(1), redditGifUrl(gif.group(1)), "");
            case "www.snapchat.com": case "snapchat.com":
                return snapchat(host, path);
            case "9gag.com": case "www.9gag.com": case "m.9gag.com":
            case "img-9gag-fun.9cache.com":
                Matcher gag = NINEGAG.matcher(path);
                String key = host.equals("img-9gag-fun.9cache.com") ? NineGagResolver.assetId(uri) :
                    gag.matches() ? gag.group(1) : "";
                return item(PublicSource.NINEGAG, key, "https://9gag.com/gag/" + key, "");
            case "www.bsky.app": case "bsky.app":
                return bluesky(path);
            default: return null;
        }
    }

    private static final Pattern KWAI_ITEM = Pattern.compile(
        "/(?:@([\\p{L}\\p{N}_.-]{1,80})/)?(?:video|photo|embed|short-video)/([0-9]{10,22})/?");
    private static final Pattern KWAI_MOBILE = Pattern.compile("/photo/[A-Za-z0-9_-]{1,80}/([0-9]{10,22})/?");

    private static PublicLink kwai(String path) {
        Matcher match = KWAI_ITEM.matcher(path);
        String user = "", id;
        if (match.matches()) {
            if (match.group(1) != null) user = match.group(1);
            id = match.group(2);
        } else {
            match = KWAI_MOBILE.matcher(path);
            if (!match.matches()) return null;
            id = match.group(1);
        }
        return item(PublicSource.KWAI, id, "https://www.kwai.com/" +
            (user.isEmpty() ? "" : "@" + user + "/") + "video/" + id, user);
    }

    private static final Pattern LIKEE_ITEM = Pattern.compile(
        "/@?([\\p{L}\\p{N}_.-]{1,80})/video/([0-9]{10,22})/?");

    private static PublicLink likee(String host, String path) {
        if (path.matches("/v/[A-Za-z0-9_-]{4,42}/?"))
            return alias(PublicSource.LIKEE, host, path);
        Matcher match = LIKEE_ITEM.matcher(path);
        if (!match.matches()) return null;
        String user = match.group(1);
        return item(PublicSource.LIKEE, match.group(2), "https://likee.video/@" + user +
            "/video/" + match.group(2), user);
    }

    private static final Pattern PIN_HOST = Pattern.compile(
        "(?:(?:www|m|[a-z]{2,3})\\.)?pinterest\\.(?:com|ca|co\\.uk|com\\.au|com\\.mx|com\\.br|co\\.kr|" +
        "co\\.nz|co\\.in|at|ch|cl|de|dk|es|fr|id|ie|in|it|jp|kr|nl|nz|ph|pl|pt|ru|se|uk)");
    private static final Pattern PIN = Pattern.compile(
        "/pin/(?:[^/?#]{1,410}--)?([0-9]{6,24})(?:/sent)?/?");

    private static PublicLink pinterest(String path) {
        Matcher match = PIN.matcher(path);
        if (!match.matches()) return null;
        String id = match.group(1);
        return item(PublicSource.PINTEREST, id, "https://www.pinterest.com/pin/" + id + "/", "");
    }

    private static final Pattern THREAD = Pattern.compile(
        "/(?:@([A-Za-z0-9_.]{1,64})/post|t|post)/([A-Za-z0-9_-]{7,20})(?:/embed)?/?");

    private static PublicLink threads(String path) {
        Matcher match = THREAD.matcher(path);
        if (!match.matches()) return null;
        String user = match.group(1) == null ? "" : match.group(1);
        String route = user.isEmpty() ? "t/" : "@" + user + "/post/";
        return item(PublicSource.THREADS, match.group(2), "https://www.threads.com/" + route + match.group(2), user);
    }

    private static final Pattern STATUS = Pattern.compile(
        "/(?:i/web|([a-zA-Z0-9_]{1,15}))/status(?:es)?/([1-9][0-9]{0,19})(?:/(?:photo|video)/[1-9][0-9]?)?/?");

    private static PublicLink status(String path) {
        Matcher match = STATUS.matcher(path);
        if (!match.matches()) return null;
        String user = match.group(1);
        if (user == null || user.equals("i")) user = "";
        String id = match.group(2);
        return item(PublicSource.X, id, "https://x.com/" + (user.isEmpty() ? "i" : user) + "/status/" + id, user);
    }

    private static final Pattern DOUYIN_ITEM = Pattern.compile(
        "/(?:share/)?(video|note|slides)/([0-9]{15,22})/?");

    private static PublicLink douyin(String path) {
        Matcher match = DOUYIN_ITEM.matcher(path);
        if (!match.matches()) return null;
        String id = match.group(2), type = match.group(1).equals("video") ? "video" : "note";
        return item(PublicSource.DOUYIN, id, "https://www.douyin.com/" + type + "/" + id, "");
    }

    private static final Pattern WEIBO_POST = Pattern.compile(
        "/(?:([1-9][0-9]{4,15})|2/detail|detail|status|comment)/([0-9a-zA-Z]{7,20})/?");
    private static final Pattern WEIBO_VIDEO = Pattern.compile("/(?:tv/)?show/1034(?::|%3[Aa])([0-9]{12,20})/?");
    private static final Pattern WEIBO_FID = Pattern.compile("(?:^|&)(?:fid|object_id)=1034(?::|%3[Aa])([0-9]{12,20})(?:&|$)");

    private static PublicLink weibo(String host, String path, String query) {
        Matcher match = WEIBO_POST.matcher(path);
        if (match.matches() && !host.contains("video.")) {
            String mid = WeiboIds.decimal(match.group(2));
            if (mid.isEmpty()) return null;
            String owner = match.group(1);
            return item(PublicSource.WEIBO, mid, owner == null ? "https://m.weibo.cn/detail/" + mid :
                "https://weibo.com/" + owner + "/" + WeiboIds.compact(mid), owner == null ? "" : owner);
        }
        Matcher object = WEIBO_VIDEO.matcher(path);
        if (!object.matches()) {
            if (query == null || !(path.equals("/s/video/show") || path.equals("/show"))) return null;
            object = WEIBO_FID.matcher(query);
            if (!object.find()) return null;
        }
        String number = object.group(1);
        return new PublicLink(PublicSource.WEIBO, number, "https://weibo.com/tv/show/1034:" + number, "", true);
    }

    // Native short-link redirects can contain longer reply IDs than the parent post.
    static final String REDDIT_REPLY_ID = "[a-z0-9]{4,32}";
    static final String REDDIT_GIF_ID = "[A-Za-z0-9]{6,40}";
    private static final Pattern REDDIT_GIF = Pattern.compile("/media/(" + REDDIT_GIF_ID + ")/giphy\\.gif");
    static String redditGifUrl(String id) { return "https://media.giphy.com/media/" + id + "/giphy.gif"; }
    private static final Pattern REDDIT_POST = Pattern.compile(
        "/((?:(?:r|user)/[A-Za-z0-9_-]{1,32}/)?)comments/([A-Za-z0-9]{4,12})" +
        "(?:/([\\p{L}\\p{M}\\p{N}_%.-]{1,400})(?:/((?i:" + REDDIT_REPLY_ID + ")))?)?/?");
    private static final Pattern REDDIT_COMMENT_PARAM = Pattern.compile(
        "(?i)(?:^|&)comment(?:_?id)?(?:=([^&]*))?(?=&|$)");
    private static final Pattern REDDIT_ASSET = Pattern.compile(
        "/([A-Za-z0-9_-]{6,40})(?:\\.(jpg|jpeg|png|webp|gif))?/?", Pattern.CASE_INSENSITIVE);
    private static final Pattern REDDIT_MEDIA_PARAM = Pattern.compile("(?:^|&)url=([^&]{1,1024})(?:&|$)");

    /** Android's opened-image Share sends a sized URL. Only retain the selected asset ID. */
    private static PublicLink redditPreview(URI uri) {
        String key = RedditComment.assetId(uri.toString());
        if (key.isEmpty()) return null;
        return item(PublicSource.REDDIT, "img_" + key, RedditComment.originalUrl(key, uri), "");
    }

    private static PublicLink reddit(String host, String path, String query) {
        if (host.equals("i.redd.it") || host.equals("v.redd.it")) {
            Matcher asset = REDDIT_ASSET.matcher(path);
            boolean video = host.equals("v.redd.it");
            if (!asset.matches() || video && asset.group(2) != null) return null;
            // A native reply menu supplies the original asset key without its
            // extension. The resolver must confirm its type before saving it.
            if (!video && asset.group(2) == null && !asset.group(1).matches("[a-z0-9]{6,40}")) return null;
            return item(PublicSource.REDDIT, (video ? "vid_" : "img_") + asset.group(1),
                "https://" + host + path.replaceFirst("/$", ""), "");
        }
        boolean shortDomain = host.equals("redd.it");
        if (!shortDomain && path.matches("/(?:(?:r|user)/[A-Za-z0-9_-]{1,32}/)?s/[a-zA-Z0-9_-]{5,64}/?"))
            return alias(PublicSource.REDDIT, "www.reddit.com", path);
        if (!shortDomain && (path.equals("/media") || path.equals("/media/")) && query != null) {
            Matcher param = REDDIT_MEDIA_PARAM.matcher(query);
            if (!param.find()) return null;
            try {
                URI target = https(java.net.URLDecoder.decode(param.group(1), "UTF-8"), 1024);
                if (target != null && "i.redd.it".equalsIgnoreCase(target.getHost()))
                    return reddit("i.redd.it", target.getRawPath(), null);
                if (target != null && "preview.redd.it".equalsIgnoreCase(target.getHost()))
                    return redditPreview(target);
            } catch (Exception ignored) { }
            return null;
        }
        Matcher post = REDDIT_POST.matcher(path);
        String id, community = "", title = null, comment = null;
        if (!shortDomain && post.matches()) {
            community = post.group(1);
            id = post.group(2);
            title = post.group(3);
            comment = post.group(4);
        } else {
            Matcher simple = Pattern.compile(shortDomain ? "/([A-Za-z0-9]{4,12})/?" :
                "/gallery/([A-Za-z0-9]{4,12})/?").matcher(path);
            if (!simple.matches()) return null;
            id = simple.group(1);
        }
        id = id.toLowerCase(Locale.ROOT);
        if (query != null) {
            Matcher param = REDDIT_COMMENT_PARAM.matcher(query);
            while (param.find()) {
                String value = param.group(1);
                if (value == null || !value.matches("(?i)(?:t1_)?" + REDDIT_REPLY_ID)) return null;
                value = value.replaceFirst("(?i)^t1_", "");
                if (comment != null && !comment.equalsIgnoreCase(value)) return null;
                comment = value;
            }
        }
        String page = "/" + community + "comments/" + id + "/";
        if (comment != null) {
            // Both /title/reply/ and /comment/reply/ identify the same comment, never the post.
            comment = comment.toLowerCase(Locale.ROOT);
            page += "comment/" + comment + "/";
            return new PublicLink(PublicSource.REDDIT, "comment_" + id + "_" + comment,
                "https://www.reddit.com" + page, "", false, community.isEmpty() ? "" : page);
        }
        if (community.isEmpty()) page = "";
        else if (title != null && title.matches("(?i)(?:[a-z0-9_-]|%[89a-f][0-9a-f])+"))
            page += title + "/";
        return new PublicLink(PublicSource.REDDIT, id, "https://www.reddit.com/comments/" + id + "/",
            "", false, page);
    }

    private static final Pattern NINEGAG = Pattern.compile("/gag/([a-zA-Z0-9]{5,14})/?");
    private static final Pattern SPOTLIGHT = Pattern.compile(
        "/(?:@([a-zA-Z0-9._-]{1,40})/)?spotlight/([A-Za-z0-9_-]{24,180})(?:/embed)?/?");

    private static PublicLink snapchat(String host, String path) {
        if (path.matches("/t/[a-zA-Z0-9_-]{5,90}/?")) return alias(PublicSource.SNAPCHAT, host, path);
        Matcher clip = SPOTLIGHT.matcher(path);
        if (!clip.matches()) return null;
        String user = clip.group(1) == null ? "" : clip.group(1);
        return item(PublicSource.SNAPCHAT, clip.group(2), "https://www.snapchat.com/" +
            (user.isEmpty() ? "" : "@" + user + "/") + "spotlight/" + clip.group(2), user);
    }

    private static final Pattern BLUESKY_POST = Pattern.compile(
        "/profile/([^/]{3,253})/post/([A-Za-z0-9._~-]{1,64})/?");
    private static final Pattern HANDLE = Pattern.compile(
        "(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z](?:[a-z0-9-]{0,61}[a-z0-9])?");

    static boolean blueskyDid(String value) {
        return value != null && value.length() <= 253 && (value.matches("did:plc:[a-z2-7]{24}") ||
            value.startsWith("did:web:") && HANDLE.matcher(value.substring(8)).matches());
    }

    private static PublicLink bluesky(String path) {
        Matcher match = BLUESKY_POST.matcher(path);
        if (!match.matches()) return null;
        String author = match.group(1).toLowerCase(Locale.ROOT).replace("%3a", ":");
        String key = match.group(2);
        if (key.equals(".") || key.equals("..")) return null;
        String url = "https://bsky.app/profile/" + author + "/post/" + key;
        if (!blueskyDid(author)) return HANDLE.matcher(author).matches() ?
            new PublicLink(PublicSource.BLUESKY, key, url, author, true) : null;
        String stable = author.startsWith("did:plc:") ? author.substring(8) :
            "w" + java.util.UUID.nameUUIDFromBytes(author.getBytes(java.nio.charset.StandardCharsets.UTF_8))
                .toString().replace("-", "");
        return item(PublicSource.BLUESKY, stable + "_" + key, url, author);
    }
}
