package com.codex.mediadownloader;

import java.net.URI;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parse exact public item links locally. Discard session, referral and playlist data. */
final class YouTubeLinks {
    static final String ROOT = "https://www.youtube.com";
    private static final String VIDEO = "[A-Za-z0-9_-]{11}";
    private static final String POST = "Ug[A-Za-z0-9_-]{14,78}";
    private static final Pattern SHORTS = Pattern.compile("/shorts/(" + VIDEO + ")/?");
    private static final Pattern SHORT_LINK = Pattern.compile("/(" + VIDEO + ")/?");
    private static final Pattern ITEM = Pattern.compile("/post/(" + POST + ")/?");

    final String id;
    final String url;
    final boolean post;

    private YouTubeLinks(String id, String path, boolean post) {
        this.id = id;
        this.url = ROOT + path + id;
        this.post = post;
    }

    static boolean mediaId(String id) {
        return id != null && (id.matches(VIDEO) || id.matches(POST));
    }

    static boolean host(String domain) {
        return "youtube.com".equals(domain) || "www.youtube.com".equals(domain) ||
            "m.youtube.com".equals(domain) || "youtu.be".equals(domain);
    }

    /** Older Share sheets can emit http://youtube.com/post/… as text.
     * Construct the canonical HTTPS item locally. Never follow the input address. */
    static String upgradePost(String token) {
        if (token == null || !token.regionMatches(true, 0, "http://", 0, 7)) return "";
        YouTubeLinks item = parse("https:" + token.substring(5));
        return item != null && item.post ? item.url : "";
    }

    static boolean accepts(String value) { return parse(value) != null; }

    static String clean(String value) {
        YouTubeLinks item = parse(value);
        return item == null ? "" : item.url;
    }

    static YouTubeLinks parse(String value) {
        if (value == null || value.length() > 8192) return null;
        try {
            URI uri = new URI(value);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null ||
                !uri.getHost().equalsIgnoreCase(uri.getRawAuthority())) return null;
            String host = uri.getHost().toLowerCase(Locale.ROOT);
            if (!host(host)) return null;
            String path = uri.getRawPath();
            String video = null, post = null;
            if (uri.getRawQuery() != null) {
                for (String field : uri.getRawQuery().split("&")) {
                    if (field.startsWith("v=")) {
                        if (video != null) return null;
                        video = field.substring(2);
                    } else if (field.startsWith("lb=")) {
                        if (post != null) return null;
                        post = field.substring(3);
                    }
                }
            }
            if (video != null && post != null) return null;
            if ("youtu.be".equals(host)) {
                Matcher shortLink = SHORT_LINK.matcher(path);
                if (!shortLink.matches() || post != null || video != null) return null;
                return new YouTubeLinks(shortLink.group(1), "/watch?v=", false);
            }
            if (video != null)
                return "/watch".equals(path) && video.matches(VIDEO) ?
                    new YouTubeLinks(video, "/watch?v=", false) : null;
            if (post != null)
                return path.matches("/(?:(?:@[\\p{L}\\p{N}_.-]+|channel/[\\w-]+)/)?community/?") &&
                    post.matches(POST) ? new YouTubeLinks(post, "/post/", true) : null;
            Matcher shorts = SHORTS.matcher(path);
            if (shorts.matches()) return new YouTubeLinks(shorts.group(1), "/shorts/", false);
            Matcher item = ITEM.matcher(path);
            if (item.matches()) return new YouTubeLinks(item.group(1), "/post/", true);
        } catch (Exception ignored) {
            // A malformed share is not a media item. Never echo it into diagnostics.
        }
        return null;
    }
}
