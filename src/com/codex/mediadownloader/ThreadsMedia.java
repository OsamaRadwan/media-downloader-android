package com.codex.mediadownloader;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;
import static com.codex.mediadownloader.StreamResolver.*;

/** The public permalink can expose better video renditions than its lightweight embed. */
final class ThreadsMedia {
    private static final Pattern SCRIPT = Pattern.compile(
        "(?i)<script\\b[^>]{0,1500}\\btype=[\"']application/json[\"'][^>]{0,1500}>");

    private ThreadsMedia() { }

    static Result read(PublicLink link, String html) throws Exception {
        Matcher scripts = SCRIPT.matcher(html);
        int[] remaining = {30000};
        String expectedId;
        try { expectedId = InstagramResolver.idFromShortcode(link.id); }
        catch (Exception notNumeric) { expectedId = ""; }
        while (scripts.find() && remaining[0] > 0) {
            int end = html.indexOf("</script", scripts.end());
            if (end < 0) break;
            String data = html.substring(scripts.end(), end);
            if (!data.contains(link.id) || !data.contains("media_type")) continue;
            JSONObject selected = find(PublicData.object(data), link.id, expectedId, 0, remaining);
            if (selected != null) return fromRecord(link, selected);
        }
        return null;
    }

    private static JSONObject find(Object node, String code, String id, int depth, int[] remaining)
            throws IOException {
        if (depth > 48 || --remaining[0] < 0) return null;
        if (node instanceof JSONObject) {
            JSONObject row = (JSONObject) node;
            if (code.equals(row.optString("code")) && row.has("media_type")) {
                String pk = PublicData.text(row, "pk");
                if (!pk.isEmpty() && !id.isEmpty() && !pk.equals(id))
                    throw new IOException("Threads media ID does not match the post");
                return row;
            }
            Iterator<String> keys = row.keys();
            while (keys.hasNext() && remaining[0] > 0) {
                JSONObject hit = find(row.opt(keys.next()), code, id, depth + 1, remaining);
                if (hit != null) return hit;
            }
        } else if (node instanceof JSONArray) {
            JSONArray list = (JSONArray) node;
            for (int i = 0; i < list.length() && remaining[0] > 0; i++) {
                JSONObject hit = find(list.opt(i), code, id, depth + 1, remaining);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    private static Result fromRecord(PublicLink link, JSONObject selected) throws Exception {
        JSONObject user = selected.optJSONObject("user");
        if (user != null && user.optBoolean("is_private") || selected.optJSONObject("gating_ruling") != null)
            throw new IOException("This Threads post is not public");
        String handle = PublicData.text(user, "username");
        PublicLink full = PublicLink.parse("https://www.threads.com/@" + handle + "/post/" + link.id);
        PublicPost post = new PublicPost(full == null ? link : full);
        post.account = PublicData.text(user, "pk", "id");
        post.published = PublicData.time(PublicData.text(selected, "taken_at"));
        post.caption = PublicData.text(selected.optJSONObject("caption"), "text");
        JSONArray album = selected.optJSONArray("carousel_media");
        int count = selected.optInt("carousel_media_count", 0);
        if (selected.optInt("media_type") == 8 || count > 1 || album != null && album.length() > 0) {
            if (album == null || album.length() < 1 || album.length() > 100 || count > 0 && album.length() != count)
                throw new IOException("Threads returned an incomplete carousel");
            count = album.length();
        } else count = 1;
        Set<String> seen = new LinkedHashSet<>();
        for (int i = 0; i < count; i++) {
            JSONObject row = album != null && album.length() > 0 ? album.optJSONObject(i) : selected;
            if (row == null) throw new IOException("Missing Threads attachment");
            String id = PublicData.text(row, "pk", "id");
            if (id.isEmpty()) id = link.id + "/" + i;
            if (!seen.add(id)) throw new IOException("Repeated Threads attachment");
            JSONArray images = PublicData.list(row.optJSONObject("image_versions2"), "candidates");
            if (i == 0 && images != null) post.cover = post.asset(PublicData.text(images.optJSONObject(0), "url"));
            switch (row.optInt("media_type")) {
                case 1: photo(post, row, images, id); break;
                case 2: video(post, row, id); break;
                default: throw new IOException("This Threads item has no downloadable photo or video");
            }
        }
        return post.finish(count);
    }

    private static void photo(PublicPost post, JSONObject row, JSONArray images, String id) throws IOException {
        int originalWidth = row.optInt("original_width"), originalHeight = row.optInt("original_height");
        boolean listed = originalWidth > 0 && originalHeight > 0;
        int width = listed ? originalWidth : 0, height = listed ? originalHeight : 0;
        List<String> urls = new ArrayList<>();
        for (int i = 0; images != null && i < Math.min(48, images.length()); i++) {
            JSONObject item = images.optJSONObject(i);
            if (item == null) continue;
            long rawWidth = item.optLong("width"), rawHeight = item.optLong("height");
            if (rawWidth < 0 || rawHeight < 0 || rawWidth > 32768 || rawHeight > 32768) continue;
            int w = (int) rawWidth, h = (int) rawHeight;
            String url = post.asset(PublicData.text(item, "url"));
            // A cropped preview can come before the original. Only dimensions
            // declared by the post establish its aspect, never the previous candidate.
            if (url.isEmpty() || !PhotoQuality.matchesAspect(w, h, originalWidth, originalHeight)) continue;
            if (w == 0 || h == 0) w = h = 0;
            long size = (long) w * h, best = (long) width * height;
            if (size > best || size == best && urls.isEmpty()) {
                width = w;
                height = h;
                urls.clear();
            }
            if (w == width && h == height) urls.add(url);
        }
        post.photo(id, width, height, urls.toArray(new String[0]));
    }

    private static void video(PublicPost post, JSONObject row, String id) throws IOException {
        boolean silent = Boolean.FALSE.equals(row.opt("has_audio"));
        List<Candidate> options = new ArrayList<>();
        JSONArray versions = PublicData.list(row, "video_versions");
        for (int i = 0; versions != null && i < Math.min(32, versions.length()); i++) {
            JSONObject item = versions.optJSONObject(i);
            if (item != null) post.addVideo(options, PublicData.text(item, "url"), item.optInt("width"),
                item.optInt("height"), item.optInt("bitrate"), silent);
        }
        long combined = PublicPost.listedPixels(options);
        for (InstagramDashManifest.Rendition d :
                InstagramDashManifest.parse(row.optString("video_dash_manifest"), silent)) {
            if (!post.link.source.media(d.videoUrl) || !d.audioUrl.isEmpty() && !post.link.source.media(d.audioUrl))
                continue;
            if (combined > 0 && (long) d.width * d.height <= combined) continue;
            options.add(new Candidate(d.videoUrl, d.width, d.height, d.bitrate, "threads-dash", silent, d.audioUrl));
        }
        post.video(id, options);
    }
}
