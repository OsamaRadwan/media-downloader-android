package com.codex.mediadownloader;

import java.net.URI;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Payload capabilities shipped in this APK. The originating app need not be the provider. */
final class MediaLinks {
    enum Resolver { TIKTOK, INSTAGRAM, REDNOTE, SHARED_IMAGE, FACEBOOK, YOUTUBE, KWAI, LIKEE, PINTEREST, THREADS, X, DOUYIN, WEIBO, BLUESKY, REDDIT, SNAPCHAT, NINEGAG }
    private static final Pattern LINK = Pattern.compile(
        "(?:https|content)://[^\\s<>\"']+", Pattern.CASE_INSENSITIVE);

    private MediaLinks() { }

    static Resolver resolver(String value) {
        if (value == null || value.length() > 8192) return null;
        if (sharedImageKey(value) != null) return Resolver.SHARED_IMAGE;
        if (RedNoteLinks.accepts(value)) return Resolver.REDNOTE;
        String key = DownloadIdentity.fromUrl(value);
        int separator = key.indexOf(':');
        PublicSource source = separator < 1 ? null : PublicSource.platform(key.substring(0, separator));
        if (source != null) return source.resolver;
        if (key.startsWith("youtube:")) return Resolver.YOUTUBE;
        if (key.startsWith("facebook:")) return Resolver.FACEBOOK;
        if (key.startsWith("instagram:")) return Resolver.INSTAGRAM;
        if (key.startsWith("tiktok:")) return Resolver.TIKTOK;
        return null;
    }

    /** A shared image additionally requires a read grant and matching provider owner
     * at the platform boundary. A text intent can never grant this capability. */
    static String sharedImageKey(String value) {
        if (value == null || !value.startsWith("content://") || value.length() > 1024) return null;
        try {
            URI uri = new URI(value);
            String authority = uri.getRawAuthority();
            String path = uri.getRawPath();
            if (authority == null || !authority.matches("[a-zA-Z0-9_.-]{3,180}") ||
                path == null || !path.matches("(?:/[a-zA-Z0-9_-][a-zA-Z0-9._-]{0,119}){1,8}") ||
                uri.getRawQuery() != null || uri.getRawFragment() != null) return null;
            return "image:" + authority + path;
        } catch (Exception ignored) { return null; }
    }

    static String key(String url) {
        String image = sharedImageKey(url);
        return image == null ? DownloadIdentity.fromUrl(url) : image;
    }

    /** Resolve only explicit identifiers collected in the selected item before Share. */
    static String selectedKey(CharSequence value) {
        return selectedKey(value, false);
    }

    /** Unknown web origins can still expose contradictory A/B evidence.
     * This transient key never confers resolver support or leaves the request. */
    private static final Pattern ITEM_NUMBER = Pattern.compile(
        "(?iu)(?:^|[\\s,;])(?:post|photo|story|video|item|media)[ _-]?id\\s*[:=#]\\s*([a-zA-Z0-9_-]{1,140})(?=$|[\\s,;])");
    static String observedKey(CharSequence value) {
        String found = selectedKey(value, true);
        if (value == null || value.length() > 4096) return found;
        Matcher number = ITEM_NUMBER.matcher(value);
        while (number.find()) found = mergeKeys(found, "item:" + number.group(1));
        return found;
    }

    static boolean agrees(String expected, String actual) {
        if (actual.isEmpty() || actual.equals(AMBIGUOUS)) return false;
        if (expected.isEmpty() || actual.equals(expected)) return true;
        if (!expected.startsWith("item:")) return false;
        if (actual.startsWith("image:")) return actual.endsWith("/" + expected.substring(5));
        if (actual.contains(":link:") || actual.startsWith("web:")) return false;
        return actual.endsWith(":" + expected.substring(5));
    }

    private static String selectedKey(CharSequence value, boolean allowUnknown) {
        if (value == null || value.length() > 4096) return "";
        Matcher links = LINK.matcher(value);
        String result = "";
        while (links.find()) {
            String url = links.group().replaceAll("[),.;!?]+$", "");
            String found = key(url);
            if (found.isEmpty() && allowUnknown && url.equals(SharedPostLink.singleHttps(url))) {
                // The provider has no canonicalization policy. Require the exact URL.
                found = "web:" + java.util.UUID.nameUUIDFromBytes(
                    url.getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
            }
            if (found.isEmpty()) continue;
            if (!result.isEmpty() && !result.equals(found)) return AMBIGUOUS;
            result = found;
        }
        return result;
    }

    static final String AMBIGUOUS = "ambiguous";
    static String mergeKeys(String previous, String next) {
        if (next.isEmpty()) return previous;
        if (previous.isEmpty() || previous.equals(next)) return next;
        if (previous.startsWith("item:") && agrees(previous, next)) return next;
        if (next.startsWith("item:") && agrees(next, previous)) return previous;
        return AMBIGUOUS;
    }
}
