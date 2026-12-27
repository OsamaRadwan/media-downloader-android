package com.codex.mediadownloader;

import java.net.URI;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Stable post keys; tracking parameters and profile-name changes do not make a new post. */
final class DownloadIdentity {
    private static final Pattern TIKTOK = Pattern.compile("^/@[^/]+/(?:video|photo)/([0-9]{15,22})/?$");
    private static final Pattern INSTAGRAM = Pattern.compile("^/(?:p|reel|tv)/([A-Za-z0-9_-]{5,20})/?$");
    private static final Pattern INSTAGRAM_STORY = Pattern.compile("^/stories/[^/]+/([0-9]{15,22})/?$");
    private static final Pattern REDNOTE = Pattern.compile("^/(?:discovery/item|explore)/([a-fA-F0-9]{24})/?$");

    private DownloadIdentity() { }

    static String fromUrl(String value) {
        if (value == null || value.isEmpty()) return "";
        if (value.startsWith("content://")) {
            String image = MediaLinks.sharedImageKey(value);
            return image == null ? "" : image;
        }
        try {
            URI uri = new URI(value);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getRawUserInfo() != null ||
                uri.getPort() != -1 || uri.getHost() == null || uri.getPath() == null) return "";
            String host = uri.getHost().toLowerCase(Locale.ROOT);
            String path = uri.getPath();
            Matcher match;
            if (host.equals("tiktok.com") || host.endsWith(".tiktok.com")) {
                match = TIKTOK.matcher(path);
                if (match.matches()) return "tiktok:id:" + match.group(1);
                return "tiktok:link:" + host + path.replaceAll("/$", "");
            }
            if (host.equals("instagram.com") || host.equals("www.instagram.com")) {
                match = INSTAGRAM.matcher(path);
                if (match.matches()) return "instagram:post:" + match.group(1);
                match = INSTAGRAM_STORY.matcher(path);
                if (match.matches()) return "instagram:story:" + match.group(1);
            }
            PublicLink publicPost = PublicLink.parse(uri);
            if (publicPost != null) return publicPost.key();
            if (YouTubeLinks.host(host)) {
                YouTubeLinks item = YouTubeLinks.parse(value);
                return item == null ? "" : "youtube:id:" + item.id;
            }
            if (FacebookLinks.host(host)) {
                FacebookLinks.Link link = FacebookLinks.parse(value);
                return link == null ? "" : link.key();
            }
            if (RedNoteLinks.isPostHost(host)) {
                match = REDNOTE.matcher(path);
                if (match.matches()) return "rednote:id:" + match.group(1).toLowerCase(Locale.ROOT);
            }
            if (RedNoteLinks.isShortLink(value))
                return "rednote:link:" + path.replaceAll("/$", "");
        } catch (Exception ignored) { }
        return "";
    }

    static String fromResolved(String platform, String id) {
        if (platform == null || id == null || id.isEmpty()) return "";
        PublicSource source = PublicSource.platform(platform);
        if (source != null) return source.validId(id) ? platform + ":id:" + id : "";
        if ("youtube".equals(platform) && YouTubeLinks.mediaId(id)) return "youtube:id:" + id;
        if ("facebook".equals(platform) && FacebookLinks.mediaId(id)) return "facebook:id:" + id;
        if ("tiktok".equals(platform) && id.matches("[0-9]{15,22}")) return "tiktok:id:" + id;
        if ("instagram".equals(platform) && id.matches("[0-9]{1,24}")) return "instagram:id:" + id;
        if ("rednote".equals(platform) && id.matches("[a-fA-F0-9]{24}"))
            return "rednote:id:" + id.toLowerCase(Locale.ROOT);
        return "";
    }

    static String fromEntry(String sourceUrl, String shareUrl, String videoId) {
        String platform = platform(sourceUrl);
        if (platform.isEmpty()) platform = platform(shareUrl);
        if (platform.isEmpty() && videoId != null && videoId.matches("[0-9]{15,22}")) platform = "tiktok";
        return fromResolved(platform, videoId);
    }

    private static String platform(String url) {
        String key = fromUrl(url);
        int separator = key.indexOf(':');
        return separator < 0 ? "" : key.substring(0, separator);
    }

    static boolean matches(String requestedUrlKey, String resolvedKey,
                           String sourceUrl, String shareUrl, String videoId) {
        String entryResolved = fromEntry(sourceUrl, shareUrl, videoId);
        if (!resolvedKey.isEmpty() && resolvedKey.equals(entryResolved)) return true;
        // Older versions could record a comment's short link against the parent post.
        // Re-resolve that opaque link before trusting the historical association.
        if (requestedUrlKey.startsWith("reddit:link:") && entryResolved.startsWith("reddit:id:") &&
            (!resolvedKey.isEmpty() || !videoId.contains("_"))) return false;
        if (!requestedUrlKey.isEmpty() && requestedUrlKey.equals(entryResolved)) return true;
        // A canonical request may be active before its resolver fills in videoId.
        boolean compareLink = !resolvedKey.isEmpty() && entryResolved.isEmpty();
        if (requestedUrlKey.isEmpty() && !compareLink) return false;
        String source = fromUrl(sourceUrl), shared = fromUrl(shareUrl);
        return !requestedUrlKey.isEmpty() && (requestedUrlKey.equals(source) || requestedUrlKey.equals(shared)) ||
            compareLink && (resolvedKey.equals(source) || resolvedKey.equals(shared));
    }
}
