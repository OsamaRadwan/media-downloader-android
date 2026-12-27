package com.codex.mediadownloader;

import java.io.IOException;
import java.net.URI;
import java.util.Locale;
import org.json.JSONObject;

/** One already accepted post. A page location, a DOM owner and an asset are different checks. */
final class PageTarget {
    private static final java.util.regex.Pattern FRAGMENT=java.util.regex.Pattern.compile(
        "(?i)(?:^|&)(?:range|bytestart|byteend|segment|fragment|chunk|part|sq)=");
    final PageProfile profile;
    final BrowserPost post;
    final String page, id, mediaId;
    final boolean story;
    final int count;

    PageTarget(BrowserPost accepted, int expected, boolean story) throws Exception {
        this(PageProfile.forPlatform(accepted.platform), accepted, accepted.url, expected, story);
    }

    PageTarget(PageProfile profile, BrowserPost accepted, String address, int expected, boolean story)
            throws Exception {
        this.post = accepted;
        this.profile = profile;
        this.page = address;
        this.story = story;
        if (expected < 0 || expected > 100 || story && (!profile.stories || expected > 1) ||
                expected > 1 && !profile.albums || !PageProfile.allowed(profile.resourceHosts, page))
            throw BrowserPost.invalid();
        count = story ? 1 : expected;
        if (accepted != null) {
            if (accepted.alias() || !profile.platform.equals(accepted.platform) ||
                !address.equals(accepted.url)) throw BrowserPost.invalid();
            id = accepted.id;
            mediaId = accepted.mediaId();
            boolean exactStory = accepted.key.startsWith("instagram:story:") || FacebookLinks.isStory(address);
            if (story && !BrowserPost.exactStory(address).key.equals(accepted.key) ||
                    !story && exactStory) throw BrowserPost.invalid();
        } else {
            id = mediaId = profile.customId(address);
        }
        if (id.isEmpty() || mediaId.isEmpty() || !matches(page)) throw BrowserPost.invalid();
    }

    boolean matches(String address) {
        if (!PageProfile.allowed(profile.resourceHosts, address)) return false;
        if (post == null) return id.equals(profile.customId(address));
        try {
            if (story) return page.equals(BrowserPost.exactStory(address).url);
            if (!post.matches(address)) return false;
            if ("tiktok".equals(profile.platform))
                return page.contains("/photo/") == address.contains("/photo/");
            return true;
        } catch (IOException invalid) { return false; }
    }

    boolean owns(String owner) {
        return id.equals(owner) || mediaId.equals(owner) ||
            "reddit".equals(profile.platform) && ("t3_" + id).equals(owner);
    }

    boolean permits(String address, boolean video) {
        URI uri = PublicLink.https(address, 16384);
        if (uri == null || uri.getRawFragment() != null || uri.getPath().length() < 2) return false;
        String path = uri.getPath().toLowerCase(Locale.ROOT);
        if (video && uri.getQuery()!=null && FRAGMENT.matcher(uri.getQuery()).find()) return false;
        if (path.matches(".*\\.(?:ts|m4s|mpd|m3u8|html?|svg|part|cmfv|cmfa|js|css|json|vtt)$") ||
                path.matches(".*(?:^|/)(?:seg(?:ment)?|chunk|fragment|init)[._-]?\\d*\\.(?:mp4|m4a|webm)$") ||
                path.matches(".*(?:^|/)(?:avatar|poster|preview|thumb(?:nail)?|sprite|icon|logo)[-_/\\.].*") ||
                video && path.matches(".*\\.(?:png|jpe?g|gif|webp|avif|heic)$") ||
                !video && path.matches(".*\\.(?:mov|mp4|m4a|aac|mp3|webm|wav)$")) return false;
        return post != null ? post.permits(address, video) : PageProfile.allowed(profile.assetHosts, address);
    }

    boolean supports(boolean video) {
        if (video ? !profile.videos : !profile.photos) return false;
        if (post == null) return true;
        if ("tiktok".equals(profile.platform)) return video == page.contains("/video/");
        if (story) return true;
        if ("youtube".equals(profile.platform)) return video != YouTubeLinks.parse(page).post;
        if ("facebook".equals(profile.platform)) {
            FacebookLinks.Kind kind = FacebookLinks.parse(page).kind;
            if (kind == FacebookLinks.Kind.VIDEO) return video;
            if (kind == FacebookLinks.Kind.PHOTO) return !video;
        }
        return true;
    }

    JSONObject settings() throws Exception {
        return profile.settings().put("id", id).put("numeric", mediaId).put("story", story)
            .put("expected", count).put("platform", profile.platform).put("builtin",post!=null);
    }
}
