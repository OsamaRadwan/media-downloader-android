package com.codex.mediadownloader;

import java.io.IOException;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.regex.Pattern;
import static com.codex.mediadownloader.PublicData.*;
import static com.codex.mediadownloader.StreamResolver.Result;

/** Verify the selected post or comment before reading any embedded media. */
final class RedditPage {
    private static final Pattern POST = Pattern.compile("(?i)<shreddit-post\\b([^>]{1,50000})>");
    private RedditPage() { }

    private static final Pattern DATA = Pattern.compile("(?i)<shreddit-screenview-data\\b([^>]{1,131072})>");
    private static final Pattern HANDLER = Pattern.compile("(?i)<embed-event-handler\\b([^>]{1,16384})>");
    private static final Pattern HEADING = Pattern.compile("(?is)<h1\\b[^>]{0,2048}>(.{1,4096}?)</h1>");
    private static final Pattern AUTHOR = Pattern.compile(
        "(?i)<a\\b[^>]{0,2048}?\\bhref=[\"'](?:https://www\\.reddit\\.com)?/(?:u|user)/([a-z0-9_-]{2,32})/?" +
        "(?:\\?[^\"'<>]{0,2048})?[\"']");

    static Result embed(PublicLink item, PublicRequest client) throws Exception {
        if (item.redditPath.isEmpty()) return null;
        String page;
        try {
            page = client.document("https://embed.reddit.com" + item.redditPath);
        } catch (IOException unavailable) {
            if (Thread.currentThread().isInterrupted() || HttpDeadline.nameLookupFailed(unavailable)) throw unavailable;
            if (item.redditComment() && unavailable instanceof PublicRequest.Status &&
                    ((PublicRequest.Status) unavailable).code == 429) throw unavailable;
            return null;
        }
        return embedded(item, page, client);
    }

    /** Limit the read to Reddit's selected item. Ignore thumbnails, ads and recommendations. */
    static Result embedded(PublicLink item, String page, PublicRequest client) throws Exception {
        return embedded(item, page, client, null);
    }

    static Result embedded(PublicLink item, String page, PublicRequest client,
                           RedditCommunity.Match selected) throws Exception {
        Matcher header = HANDLER.matcher(page);
        if (!header.find()) return null;
        String link = attribute(header.group(1), "link");
        String handlerId = attribute(header.group(1), "id");
        if (link.startsWith("/")) link = "https://www.reddit.com" + link;
        if (header.find() || !samePost(item, link)) throw new IOException("Reddit embed pointed to another post");
        Matcher data = DATA.matcher(page);
        if (!data.find()) return null;
        JSONObject root = object(attribute(data.group(1), "data"));
        if (item.redditComment()) {
            if (data.find()) throw new IOException("Ambiguous Reddit comment");
            return RedditComment.embedded(item, root, handlerId, page);
        }
        JSONObject row = child(root, "post");
        if (row == null) return null;
        if (data.find() || !("t3_" + item.id).equals(text(row, "id")) ||
            row.optBoolean("removed") || row.optBoolean("private") || row.optBoolean("is_promoted") ||
            "private".equals(text(child(root, "subreddit"), "type")))
            throw new IOException("Unexpected Reddit embed identity");
        String type = text(row, "type");
        String asset = entity(text(row, "url"));
        if (!"gallery".equals(type) && !"image".equals(type) && !"video".equals(type) &&
            !"gif".equals(type)) return null;
        PublicPost post = new PublicPost(item);
        post.published = time(text(row, "created_timestamp", "created_utc"));
        Matcher title = HEADING.matcher(page);
        if (title.find()) post.title = entity(title.group(1).replaceAll("<[^>]*>", "")).trim();
        Matcher author = AUTHOR.matcher(page);
        if (author.find()) post.profile = author.group(1);
        if (selected != null) {
            boolean translated = Boolean.TRUE.equals(row.opt("translation_state")) &&
                text(row, "translation_language").matches("[A-Za-z-]{2,15}");
            if (!selected.confirms(handlerId, link, type, post, translated, page) ||
                row.optBoolean("promoted") || row.optBoolean("quarantine"))
                throw new IOException("Reddit post identity mismatch. Reopen the selected post and try again.");
            // An explicitly translated heading may differ from the exact title on the original card.
            if (!selected.remembered) post.title = selected.title;
        }
        if ("gallery".equals(type)) {
            if (!asset.isEmpty() && !samePost(item, asset)) return null;
            return gallery(post, page);
        }
        if (!asset.startsWith("https://i.redd.it/") && RedditVideo.identity(asset).isEmpty())
            return null;
        return single(post, type, asset, client);
    }

    private static boolean samePost(PublicLink expected, String link) {
        PublicLink actual = PublicLink.parse(link);
        return actual != null && actual.source == PublicSource.REDDIT && !actual.unresolved &&
            !expected.unresolved && expected.id.equals(actual.id);
    }

    private static final Pattern GALLERY = Pattern.compile("(?i)<gallery-carousel\\b([^>]{1,8192})>");
    private static final Pattern GALLERY_END = Pattern.compile("(?i)</gallery-carousel\\s*>");
    private static final Pattern SLOT = Pattern.compile("(?i)<li\\b([^>]{0,4096})>");
    private static final Pattern IMAGE = Pattern.compile("(?i)<img\\b([^>]{1,16384})>");
    private static final Pattern WIDTH = Pattern.compile("(?:^|&)width=([1-9][0-9]{0,4})(?=&|$)");
    private static final Pattern WIDTH_SOURCE = Pattern.compile("(https://\\S{1,4096})\\s+([1-9][0-9]{0,4})w");

    private static int widthOf(String url) {
        String query = java.net.URI.create(url).getRawQuery();
        if (query == null) return 0;
        Matcher match = WIDTH.matcher(query);
        if (!match.find()) return 0;
        int value = Integer.parseInt(match.group(1));
        return match.find() ? 0 : value;
    }

    /** Mobile markup can expose one sized source. If multiple sizes are listed,
     * all must name the same original. Never send any preview URL to the transfer. */
    private static int galleryWidth(String sourceUrl, String sources, PublicLink original) {
        if (sources.length() > 14000) return 0;
        int widest = widthOf(sourceUrl);
        if (sources.isEmpty()) return widest;
        String[] options = sources.split(",", -1);
        if (options.length > 24) return 0;
        for (String option : options) {
            Matcher source = WIDTH_SOURCE.matcher(option.trim());
            if (!source.matches() || !source.group(1).startsWith("https://preview.redd.it/")) return 0;
            PublicLink image = PublicLink.parse(source.group(1));
            if (image == null || !image.url.equals(original.url)) return 0;
            int width = widthOf(source.group(1));
            if (width != Integer.parseInt(source.group(2))) return 0;
            widest = Math.max(widest, width);
        }
        return widest;
    }

    /** Read only originals in the numbered carousel belonging to this post. */
    private static Result gallery(PublicPost post, String html) throws Exception {
        Matcher opening = GALLERY.matcher(html);
        if (!opening.find()) return null;
        String id = "t3_" + post.link.id;
        if (!id.equals(attribute(opening.group(1), "post-id"))) return null;
        int start = opening.end();
        Matcher end = GALLERY_END.matcher(html);
        if (!end.find(start) || opening.find()) return null;
        String contents = html.substring(start, end.start());
        Matcher slots = SLOT.matcher(contents);
        int position = 0;
        Set<String> originals = new HashSet<>();
        while (slots.find()) {
            String slot = attribute(slots.group(1), "slot");
            if (!slot.startsWith("page-")) continue;
            if (++position > 100 || !slot.equals("page-" + position)) return null;
            int close = contents.indexOf("</li>", slots.end());
            if (close < 0 || close - slots.end() > 65536) return null;
            Matcher images = IMAGE.matcher(contents).region(slots.end(), close);
            PublicLink original = null;
            int minimumWidth = 0;
            while (images.find()) {
                String source = attribute(images.group(1), "src");
                boolean responsive = source.startsWith("https://preview.redd.it/");
                if (!responsive && !source.startsWith("https://i.redd.it/")) continue;
                PublicLink asset = PublicLink.parse(source);
                if (asset == null || !asset.id.startsWith("img_") ||
                    !asset.url.startsWith("https://i.redd.it/")) return null;
                int width = 0;
                if (responsive) {
                    String set = attribute(images.group(1), "srcset");
                    width = galleryWidth(source, set, asset);
                    // Ignore an unsized decorative thumbnail alongside the explicit original.
                    if (width == 0 && set.isEmpty() && !source.contains("?")) continue;
                    if (width == 0) return null;
                }
                if (original != null && !original.url.equals(asset.url)) return null;
                original = asset;
                minimumWidth = Math.max(minimumWidth, width);
            }
            if (original == null || !originals.add(original.id)) return null;
            RedditResolver.addImage(post, original.id.substring(4), original.url, minimumWidth, 0);
        }
        return position < 2 ? null : post.finish(position);
    }

    static boolean allowed(PublicLink selected, String url) {
        PublicLink actual = PublicLink.parse(url);
        if (selected == null || selected.source != PublicSource.REDDIT || actual == null ||
            actual.source != selected.source || !url.startsWith("https://www.reddit.com/")) return false;
        if (actual.unresolved) return selected.needsRedirect() && selected.url.equals(actual.url);
        return (actual.redditComment() || !actual.id.contains("_")) &&
            (selected.needsRedirect() || selected.id.equals(actual.id));
    }

    static Result rendered(PublicLink selected, JSONObject data, PublicRequest client) throws Exception {
        String url = text(data, "location");
        if (!allowed(selected, url)) throw new IOException("Unexpected Reddit page");
        PublicLink item = PublicLink.parse(url);
        // A short URL can lead to a reply. Its page also shows a t3 post card.
        if (item != null && item.redditComment()) return RedditComment.resolve(item, client);
        if (item == null || item.unresolved || !("t3_" + item.id).equals(text(data, "id")))
            throw new IOException("Reddit did not show the selected post");
        String permalink = text(data, "permalink");
        if (permalink.startsWith("/")) permalink = "https://www.reddit.com" + permalink;
        if (!permalink.isEmpty() && !allowed(item, permalink)) throw new IOException("Conflicting Reddit permalink");
        PublicPost post = new PublicPost(item);
        post.profile = text(data, "author");
        post.account = text(data, "account");
        post.title = text(data, "title");
        post.published = time(text(data, "date"));
        String type = text(data, "type");
        if (!"gallery".equals(type)) return single(post, type, text(data, "href"), client);
        JSONArray pages = list(data, "pages");
        if (!text(data, "id").equals(text(data, "gallery")) || pages == null || pages.length() > 100)
            throw new IOException("Reddit did not supply the selected gallery");
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < pages.length(); i++) {
            JSONObject page = pages.optJSONObject(i);
            PublicLink original = PublicLink.parse(text(page, "original"));
            if (original == null || original.source != PublicSource.REDDIT || !original.id.startsWith("img_") ||
                !("page-" + (i + 1)).equals(text(page, "slot")) || !seen.add(original.id))
                throw new IOException("Reddit did not supply every gallery original in order");
            RedditResolver.addImage(post, original.id.substring(4), original.url,
                page.optInt("width"), page.optInt("height"));
        }
        return post.finish(pages.length());
    }

    static Result parse(PublicLink item, String html, PublicRequest client) throws Exception {
        String canonical = canonical(html);
        if (!canonical.isEmpty()) {
            PublicLink actual = PublicLink.parse(canonical);
            if (actual == null || actual.source != item.source || !item.id.equals(actual.id))
                throw new IOException("Reddit opened a different post");
        }
        Matcher cards = POST.matcher(html);
        String selected = null;
        for (int i = 0; i < 128 && cards.find(); i++) {
            String card = cards.group(1);
            String id = attribute(card, "id");
            if (id.isEmpty()) id = attribute(card, "thingid");
            if (!id.equals("t3_" + item.id)) continue;
            if (selected != null) throw new IOException("Ambiguous Reddit post");
            selected = card;
        }
        if (selected == null)
            throw new IOException("Reddit did not expose this public post. Try the original i.redd.it image or v.redd.it video link.");
        PublicPost post = new PublicPost(item);
        post.profile = attribute(selected, "author");
        post.account = attribute(selected, "author-id");
        post.title = attribute(selected, "post-title");
        post.published = time(attribute(selected, "created-timestamp"));
        return single(post, attribute(selected, "post-type"), attribute(selected, "content-href"), client);
    }

    private static Result single(PublicPost post, String type, String url, PublicRequest client) throws Exception {
        PublicLink item = post.link;
        if ("video".equals(type) || "gif".equals(type) && !RedditVideo.identity(url).isEmpty()) {
            RedditVideo.add(post, client, item.id, url, "", 0, 0, "gif".equals(type) ? Boolean.FALSE : null);
        } else if ("image".equals(type) || "gif".equals(type)) {
            RedditResolver.addImage(post, item.id, url, 0, 0);
        } else throw new IOException("Reddit did not expose the full media for this post");
        return post.finish(1);
    }
}
