package com.codex.mediadownloader;

import java.io.IOException;
import java.net.URI;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;
import static com.codex.mediadownloader.PublicData.*;
import static com.codex.mediadownloader.StreamResolver.Result;

/** Resolve only the selected reply's own attachment. No parent post or replies lookup. */
final class RedditComment {
    private static final Pattern CONTENT = Pattern.compile(
        "(?i)<div\\b[^>]{0,1024}?\\sid\\s*=\\s*[\"'](t1_[a-z0-9]+)-post-rtjson-content[\"'][^>]{0,2048}>");
    private static final Pattern NESTED = Pattern.compile("(?i)<(?:div|shreddit-comment|shreddit-post)\\b");
    private static final Pattern PICTURE = Pattern.compile("(?i)<figure\\b");
    private static final Pattern FIGURE = Pattern.compile(
        "(?is)<figure\\b[^>]{0,1024}>\\s*<a\\s([^>]{1,8192})>\\s*<img\\s([^>]{1,16384})>\\s*</a>\\s*</figure>");
    private static final Pattern USER = Pattern.compile("(?i)<a\\s([^>]{1,2048})>");
    private static final Pattern IMAGE = Pattern.compile(
        "(?i)/(?:[a-z0-9_%.-]{1,400}-v0-)?([a-z0-9]{6,40})\\.(jpe?g|png|webp|gif)");
    private static final Pattern WIDTH = Pattern.compile("(?:^|&)width=([0-9]{1,5})(?=&|$)");
    private static final Pattern CROP = Pattern.compile("(?i)(?:^|&)(?:crop|fit|height|resize)=");
    private static final String MISSING = "This Reddit comment has no accessible full-size picture";

    private RedditComment() { }

    // The native menu identifies the original, but omits its file format.
    // Only an explicit 404 permits trying a different format of the same ID.
    static PublicLink original(PublicLink asset, PublicRequest client) throws Exception {
        for (String type : new String[]{"jpeg", "png", "jpg", "gif", "webp"}) {
            String address = asset.url + "." + type;
            String mime = "image/" + ("jpg".equals(type) ? "jpeg" : type);
            if (client.hasMedia(asset, address, mime)) return PublicLink.parse(address);
        }
        throw new IOException(MISSING);
    }

    static Result resolve(PublicLink item, PublicRequest client) throws Exception {
        Result result = RedditPage.embed(item, client);
        if (result != null) return result;
        // A t1 lookup also supports links without a community name. Never ask for t3 media.
        String id = item.id.substring(item.id.lastIndexOf('_') + 1);
        JSONObject listing = client.json("https://www.reddit.com/api/info.json?id=t1_" + id + "&raw_json=1");
        return listing(item, listing);
    }

    private static boolean matches(PublicLink item, String post, String comment) {
        return post.startsWith("t3_") && comment.startsWith("t1_") &&
            item.id.equals("comment_" + post.substring(3) + "_" + comment.substring(3));
    }

    static Result embedded(PublicLink item, JSONObject data, String handlerId, String page) throws Exception {
        JSONObject row = child(data, "comment");
        if (row == null) return null;
        String id = text(row, "id");
        if (!matches(item, text(row, "post_id"), id) || !handlerId.isEmpty() && !handlerId.equals(id) ||
            row.optBoolean("removed") || row.optBoolean("deleted") || row.optBoolean("private") ||
            "private".equals(text(child(data, "subreddit"), "type")))
            throw new IOException("Reddit did not return the selected public comment");
        Matcher content = CONTENT.matcher(page);
        int start = -1;
        while (content.find()) {
            if (!id.equals(content.group(1))) continue;
            if (start != -1) throw new IOException("Ambiguous Reddit comment");
            start = content.end();
        }
        if (start == -1) return null;
        int end = page.indexOf("</div>", start);
        if (end < 0 || end - start > 65536) return null;
        String body = page.substring(start, end);
        // The first closing div only delimits this reply if no other content block began inside it.
        // A nested reply or quoted post must never supply the selected comment's attachment.
        if (NESTED.matcher(body).find()) throw new IOException("Ambiguous Reddit comment body");
        Matcher pictures = PICTURE.matcher(body);
        boolean present = pictures.find();
        if (present && pictures.find()) throw new IOException("Multiple Reddit comment pictures");
        Matcher figure = FIGURE.matcher(body);
        if (!figure.find()) {
            if (present || "image".equals(text(row, "content_type"))) return null;
            throw new IOException(MISSING);
        }
        String href = attribute(figure.group(1), "href");
        String src = attribute(figure.group(2), "src");
        String key = assetId(href);
        if (key.isEmpty() || !key.equals(assetId(src)))
            throw new IOException("Reddit did not identify a unique comment picture");
        PublicPost photo = new PublicPost(item);
        photo.published = time(text(row, "created_timestamp", "created_utc"));
        photo.caption = entity(body.replaceAll("<[^>]*>", " ")).trim();
        Matcher author = USER.matcher(page).region(0, start);
        while (author.find()) {
            if (!"user-name".equals(attribute(author.group(1), "data-testid"))) continue;
            URI profile = PublicLink.https(attribute(author.group(1), "href"), 2048);
            if (profile != null && "www.reddit.com".equalsIgnoreCase(profile.getHost()) &&
                profile.getPath().matches("/user/[a-zA-Z0-9_-]{2,32}/?"))
                photo.profile = profile.getPath().split("/")[2];
            break;
        }
        return picture(photo, key, href, 0, 0);
    }

    static Result listing(PublicLink item, JSONObject data) throws Exception {
        JSONArray entries = list(child(data, "data"), "children");
        JSONObject selected = null;
        if (entries != null && entries.length() <= 100) {
            for (int i = 0; i < entries.length(); i++) {
                JSONObject entry = entries.optJSONObject(i), row = child(entry, "data");
                if (!"t1".equals(text(entry, "kind")) ||
                    !matches(item, text(row, "link_id"), "t1_" + text(row, "id"))) continue;
                if (selected != null || !("t1_" + text(row, "id")).equals(row.optString("name", "t1_" + text(row, "id"))))
                    throw new IOException("Ambiguous Reddit comment");
                selected = row;
            }
        }
        String body = text(selected, "body");
        if (selected == null || selected.optBoolean("removed") || selected.optBoolean("deleted") ||
            selected.optBoolean("quarantine") || !text(selected, "removed_by_category").isEmpty() ||
            "private".equals(text(selected, "subreddit_type")) || "[deleted]".equals(body) || "[removed]".equals(body))
            throw new IOException("Reddit did not return the selected public comment");
        JSONObject media = child(selected, "media_metadata");
        if (media == null || media.length() != 1) throw new IOException(MISSING);
        String key = media.keys().next();
        JSONObject image = child(media, key), source = child(image, "s");
        String url = entity(text(source, "u", "gif"));
        if (source == null || key.isEmpty() || !key.equals(assetId(url)) || !key.equals(image.optString("id", key)) ||
            !image.optString("status", "valid").equals("valid") ||
            body.contains("![img](") && !body.contains("![img](" + key + ")"))
            throw new IOException(MISSING);
        PublicPost photo = new PublicPost(item);
        photo.profile = text(selected, "author");
        photo.account = text(selected, "author_fullname");
        photo.caption = entity(body.replace("![img](" + key + ")", "")).trim();
        photo.published = Math.max(0L, selected.optLong("created_utc"));
        return picture(photo, key, url, source.optInt("x"), source.optInt("y"));
    }

    static String assetId(String url) {
        URI image = PublicLink.https(url, 4096);
        if (image == null || image.getRawFragment() != null ||
            !"preview.redd.it".equalsIgnoreCase(image.getHost()) && !"i.redd.it".equalsIgnoreCase(image.getHost()))
            return "";
        Matcher path = IMAGE.matcher(image.getRawPath());
        return path.matches() ? path.group(1) : "";
    }

    static boolean fullSize(StreamResolver.PhotoCandidate photo, int width, int height) {
        if (width <= 0 || height <= 0) return false;
        if (photo.height == 0) return width >= photo.width;
        return PhotoQuality.matchesListed(width, height, photo.width, photo.height);
    }

    static String originalUrl(String key, URI image) {
        // Reddit labels the same asset as <title>-v0-<id> on preview and <id> on the original host.
        String path = image.getRawPath();
        return "https://i.redd.it/" + key + path.substring(path.lastIndexOf('.'));
    }

    private static Result picture(PublicPost photo, String key, String url, int width, int height) throws Exception {
        // The HTML width attribute and srcset describe the small inline display only.
        URI image = URI.create(url);
        String original = originalUrl(key, image);
        String query = image.getRawQuery() == null ? "" : image.getRawQuery();
        Matcher requested = WIDTH.matcher(query);
        int fullWidth = requested.find() ? Integer.parseInt(requested.group(1)) : 0;
        boolean cropped = CROP.matcher(query).find();
        boolean sized = width > 0 && height > 0;
        boolean useBackup = "preview.redd.it".equalsIgnoreCase(image.getHost()) && !cropped &&
            (sized ? fullWidth == 0 || fullWidth >= width : fullWidth > 0);
        if (!sized) {
            width = cropped ? 0 : fullWidth;
            height = 0;
        }
        photo.cover = original;
        photo.photo(key, width, height, original, useBackup ? url : "");
        return photo.finish(1);
    }
}
