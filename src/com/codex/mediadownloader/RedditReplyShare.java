package com.codex.mediadownloader;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** One foreground reply menu -> Reddit Share -> Android preview -> matching text delivery. */
final class RedditReplyShare {
    private static final Pattern IMAGE = Pattern.compile(
        "!\\[img\\]\\(([a-z0-9]{6,40})\\)|!\\[gif\\]\\(giphy\\|(" + PublicLink.REDDIT_GIF_ID + ")\\)");
    private static final long LIFETIME = 60_000;
    private String asset, alias;
    private int window, chooser = -1;
    private long expires, transition;
    private boolean sharing;

    static boolean previewOnly(String link) {
        java.net.URI uri = PublicLink.https(link, 4096);
        return uri != null && "external-preview.redd.it".equalsIgnoreCase(uri.getHost()) &&
            uri.getRawPath().matches("/[a-zA-Z0-9_-]{6,180}\\.gif");
    }

    static String attachment(String summary) {
        if (summary == null || summary.length() > 2048 || !summary.startsWith("Comment by ")) return null;
        int author = summary.indexOf(", ", 11);
        int date = summary.indexOf(", ", author + 2);
        if (author <= 11 || date <= author + 2) return null;
        String body = summary.substring(date + 2).trim();
        Matcher image = IMAGE.matcher(body);
        if (!image.find() || body.indexOf("![") != image.start() ||
            body.indexOf("![", image.end()) != -1 || body.contains(">") || body.contains("`") ||
            image.start() > 0 && !Character.isWhitespace(body.charAt(image.start() - 1))) return null;
        return image.group(1) != null ? "https://i.redd.it/" + image.group(1) :
            PublicLink.redditGifUrl(image.group(2));
    }

    void clear() {
        asset = alias = null;
        chooser = -1;
        sharing = false;
        expires = transition = 0;
    }

    boolean pending(long now) {
        if (asset == null) return false;
        if (now >= expires || transition != 0 && now >= transition) clear();
        return asset != null;
    }

    void menu(String summary, int id, long now) {
        String picture = attachment(summary);
        if (pending(now) && window == id && !sharing && asset.equals(picture)) {
            transition = 0;
            return;
        }
        clear();
        if (picture == null) return;
        asset = picture;
        window = id;
        expires = now + LIFETIME;
    }

    void sheet(int id, long now) {
        if (!pending(now) || window != id || chooser != -1) { clear(); return; }
        sharing = true;
        transition = 0;
    }

    // Reddit briefly reveals the same underlying window between its two sheets.
    // A second ordinary screen event must never renew this grace interval.
    void uncovered(int id, long now) {
        if (!pending(now)) return;
        if (window != id) clear();
        else if (transition == 0) transition = now + 450;
    }

    boolean awaitingPreview(long now) { return pending(now) && sharing; }

    // A newly opened Android chooser can expose its preview before the text
    // becomes visible. An unfinished preview can bind a window, never a URL.
    void loadingPreview(int id, long now) {
        if (!awaitingPreview(now) || id < 0 || alias != null || chooser != -1 && chooser != id) {
            clear();
            return;
        }
        chooser = id;
    }

    void preview(String text, int id, long now) {
        if (!awaitingPreview(now) || id < 0 || chooser != -1 && chooser != id) { clear(); return; }
        PublicLink shortLink = PublicLink.parse(text);
        if (shortLink == null || shortLink.source != PublicSource.REDDIT || !shortLink.needsRedirect() ||
            alias != null && !alias.equals(shortLink.url)) {
            clear();
            return;
        }
        alias = shortLink.url;
        chooser = id;
        transition = 0;
    }

    String consume(String delivered, long now) {
        String selected = pending(now) && alias != null && alias.equals(delivered) ? asset : delivered;
        clear();
        return selected;
    }
}
