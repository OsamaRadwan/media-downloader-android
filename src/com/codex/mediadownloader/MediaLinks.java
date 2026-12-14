package com.codex.mediadownloader;

import java.net.URI;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Payload capabilities shipped in this APK. The originating app need not be the provider. */
final class MediaLinks {
    enum Resolver { TIKTOK, INSTAGRAM, REDNOTE, SHARED_IMAGE }
    private static final Pattern LINK = Pattern.compile(
        "(?:https|content)://[^\\s<>\"']+", Pattern.CASE_INSENSITIVE);

    private MediaLinks() { }

    static Resolver resolver(String value) {
        if (value == null || value.length() > 8192) return null;
        if (sharedImageKey(value) != null) return Resolver.SHARED_IMAGE;
        if (RedNoteLinks.accepts(value)) return Resolver.REDNOTE;
        String key = DownloadIdentity.fromUrl(value);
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
        if (value == null || value.length() > 4096) return "";
        Matcher links = LINK.matcher(value);
        String result = "";
        while (links.find()) {
            String found = key(links.group().replaceAll("[),.;!?]+$", ""));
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
        return AMBIGUOUS;
    }
}
