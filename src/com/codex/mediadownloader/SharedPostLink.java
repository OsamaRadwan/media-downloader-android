package com.codex.mediadownloader;

import java.net.URI;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Selects one supported post link from text sent through Android's Share menu. */
final class SharedPostLink {
    private static final Pattern URL = Pattern.compile("https?://[^\\s<>\"']+", Pattern.CASE_INSENSITIVE);
    private static final int MAX_TEXT_LENGTH = 16384;

    private SharedPostLink() { }

    private static String secureToken(Matcher links) {
        String token = links.group().replaceAll("[),.;!?]+$", "");
        return token.regionMatches(true, 0, "http://", 0, 7) ? YouTubeLinks.upgradePost(token) : token;
    }

    static String fromText(String text) {
        if (text == null || text.length() > MAX_TEXT_LENGTH) return null;
        Matcher links = URL.matcher(text);
        String selected = null;
        while (links.find()) {
            String candidate = secureToken(links);
            if (!supported(candidate)) continue;
            PublicLink publicPost = PublicLink.parse(candidate);
            if (publicPost != null) {
                if (selected != null && publicPost.source == PublicSource.REDDIT) {
                    PublicLink previous = PublicLink.parse(selected);
                    if (previous != null && previous.key().equals(publicPost.key())) {
                        if (!publicPost.redditPath.isEmpty() && previous.redditPath.isEmpty())
                            selected = publicPost.readUrl();
                        continue;
                    }
                }
                candidate = publicPost.readUrl();
            }
            if (YouTubeLinks.accepts(candidate)) candidate = YouTubeLinks.clean(candidate);
            if (selected != null && !selected.equals(candidate)) return null;
            selected = candidate;
        }
        return selected;
    }

    /** Allows a distinct resolver-required result during setup. Unknown URLs
     * never leave the device or reach the download service. */
    static String singleHttps(String text) {
        if (text == null || text.length() > MAX_TEXT_LENGTH) return null;
        Matcher links = URL.matcher(text);
        String result = null;
        while (links.find()) {
            String next = secureToken(links);
            if (next.isEmpty()) return null;
            if (result != null && !result.equals(next)) return null;
            try {
                URI uri = new URI(next);
                if (uri.getHost() == null || uri.getRawUserInfo() != null || uri.getPort() != -1 ||
                    uri.getPath() == null || uri.getPath().length() < 2) return null;
            } catch (Exception invalid) { return null; }
            result = next;
        }
        return result;
    }

    private static boolean supported(String value) {
        try {
            URI uri = new URI(value);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getRawUserInfo() != null ||
                uri.getPort() != -1 || uri.getHost() == null || uri.getPath() == null ||
                uri.getPath().length() < 2) return false;
            String host = uri.getHost().toLowerCase(Locale.ROOT);
            return host.equals("tiktok.com") || host.endsWith(".tiktok.com") ||
                host.equals("instagram.com") || host.equals("www.instagram.com") ||
                RedNoteLinks.accepts(value) || FacebookLinks.accepts(value) || YouTubeLinks.accepts(value) ||
                PublicLink.parse(uri) != null;
        } catch (Exception ignored) { return false; }
    }
}
