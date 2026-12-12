package com.codex.mediadownloader;

import java.net.URI;
import java.util.Locale;
import java.util.regex.Pattern;

/** Public RedNote post-link policy shared by capture, downloads, and history. */
final class RedNoteLinks {
    private static final Pattern SHORT_PATH = Pattern.compile("^/o/[A-Za-z0-9]{6,32}$");
    private static final Pattern POST_PATH = Pattern.compile(
        "^/(?:discovery/item|explore)/[a-fA-F0-9]{24}/?$");

    private RedNoteLinks() { }

    static boolean isShortHost(String host) {
        if (host == null) return false;
        String value = host.toLowerCase(Locale.ROOT);
        return value.equals("xhslink.cn") || value.equals("www.xhslink.cn") ||
            value.equals("xhslink.com") || value.equals("www.xhslink.com");
    }

    static boolean isPostHost(String host) {
        if (host == null) return false;
        String value = host.toLowerCase(Locale.ROOT);
        return value.equals("rednote.com") || value.equals("www.rednote.com") ||
            value.equals("xiaohongshu.com") || value.equals("www.xiaohongshu.com");
    }

    static boolean accepts(String link) {
        try {
            URI uri = new URI(link);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null ||
                uri.getRawUserInfo() != null || uri.getPort() != -1 || uri.getPath() == null)
                return false;
            if (isShortHost(uri.getHost()))
                return SHORT_PATH.matcher(uri.getPath()).matches();
            return isPostHost(uri.getHost()) && POST_PATH.matcher(uri.getPath()).matches();
        } catch (Exception ignored) { return false; }
    }

    static boolean isShortLink(String link) {
        try {
            URI uri = new URI(link);
            return isShortHost(uri.getHost()) && accepts(link);
        } catch (Exception ignored) { return false; }
    }
}
