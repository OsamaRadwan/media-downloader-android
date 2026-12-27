package com.codex.mediadownloader;

import java.io.IOException;
import java.net.URI;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;
import static com.codex.mediadownloader.StreamResolver.*;

/** Reads an album embedded in the selected public document. No requests or scripts run here. */
final class BrowserInstagram {
    private final BrowserPost page;
    private final String postId;
    private final int expected;
    private int scripts, fields, containers, embeddedBytes;
    private boolean incomplete, legacy;
    private JSONObject selected;

    BrowserInstagram(BrowserPost page, int expected) throws Exception {
        this.page = page;
        this.postId = page.mediaId();
        this.expected = expected;
    }

    void inspect(String source) throws Exception {
        if (!source.contains(page.id)) return;
        if (++scripts > 80) throw BrowserPost.invalid();
        String text = source.trim();
        if (text.startsWith("window.__additionalDataLoaded(")) {
            int start = text.indexOf('{'), end = text.lastIndexOf('}');
            if (start < 0 || end <= start) return;
            text = text.substring(start, end + 1);
        }
        if (!text.startsWith("{") && !text.startsWith("[")) return;
        readJson(text, 0);
    }

    private void readJson(String text, int depth) throws Exception {
        BrowserSchema.guardDepth(text);
        visit(text.startsWith("{") ? new JSONObject(text) : new JSONArray(text), depth);
    }

    private void visit(Object value, int depth) throws Exception {
        if (depth > 48 || ++fields > 50000) throw BrowserPost.invalid();
        if (value instanceof JSONArray) {
            if (++containers > 5000) throw BrowserPost.invalid();
            JSONArray array = (JSONArray) value;
            for (int i = 0; i < array.length(); i++) visit(array.opt(i), depth + 1);
        } else if (value instanceof JSONObject) {
            if (++containers > 5000) throw BrowserPost.invalid();
            JSONObject row = (JSONObject) value;
            if (page.id.equals(row.optString("code")) && postId.equals(row.optString("pk"))) {
                checkPublic(row);
                if (row.has("carousel_media") || row.optInt("media_type") == 8) {
                    JSONObject owner = row.optJSONObject("user");
                    String id = owner == null ? "" : owner.optString("pk", owner.optString("id", ""));
                    consider(row, InstagramResolver.albumChildren(row, id, postId),
                        row.optInt("carousel_media_count", -1), false);
                }
            } else if (page.id.equals(row.optString("shortcode")) && postId.equals(row.optString("id"))) {
                checkPublic(row);
                JSONObject list = row.optJSONObject("edge_sidecar_to_children");
                if (list != null) {
                    JSONObject info = list.optJSONObject("page_info");
                    consider(row, info != null && info.optBoolean("has_next_page") ? null : list.optJSONArray("edges"),
                        list.optInt("count", -1), true);
                }
            }
            Iterator<String> keys = row.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                Object child = row.opt(key);
                if ("contextJSON".equals(key) && child instanceof String && ((String) child).contains(page.id)) {
                    String json = ((String) child).trim();
                    embeddedBytes += json.length();
                    if (embeddedBytes > InstagramResolver.MAX_PAGE_BYTES) throw BrowserPost.invalid();
                    if (json.startsWith("{") || json.startsWith("[")) readJson(json, depth + 1);
                } else visit(child, depth + 1);
            }
        }
    }

    private static void checkPublic(JSONObject item) throws IOException {
        JSONObject user = item.optJSONObject("user"), owner = item.optJSONObject("owner");
        if (item.optBoolean("is_private") || item.optBoolean("is_age_gated") ||
            item.optBoolean("requires_subscription") || item.optBoolean("is_unavailable") ||
            item.optJSONObject("gating_ruling") != null && item.optJSONObject("if_not_gated_logged_out") == null ||
            user != null && user.optBoolean("is_private") || owner != null && owner.optBoolean("is_private"))
            throw BrowserPost.invalid();
    }

    private void consider(JSONObject post, JSONArray children, int declared, boolean sidecar) throws Exception {
        if (children == null || children.length() < 2 || children.length() > 100 ||
                declared >= 0 && declared != children.length() ||
                !InstagramVisibleAlbum.matchesResolved(expected, children.length())) {
            incomplete = true;
            return;
        }
        if (selected != null) throw BrowserPost.invalid();
        for (int i = 0; i < children.length(); i++) {
            JSONObject child = children.optJSONObject(i);
            if (sidecar && child != null) child = child.optJSONObject("node");
            if (child == null) throw BrowserPost.invalid();
            checkPublic(child);
            String id = child.optString(sidecar ? "id" : "pk");
            String code = child.optString(sidecar ? "shortcode" : "code");
            if (postId.equals(id) || !code.isEmpty() && !InstagramResolver.idFromShortcode(code).equals(id))
                throw BrowserPost.invalid();
        }
        selected = post;
        legacy = sidecar;
    }

    Result result() throws Exception {
        if (selected == null) {
            if (incomplete) throw BrowserPost.invalid();
            return null;
        }
        Result album = legacy ? InstagramResolver.parseLegacyMedia(selected, page.url, page.id) :
            InstagramResolver.parseProduct(selected, page.url, page.id, null);
        if (!postId.equals(album.videoId) || !page.matches(album.pageUrl) ||
                !InstagramVisibleAlbum.matchesResolved(expected, album.albumItems.size()) ||
                !album.coverUrl.isEmpty() && !page.permits(album.coverUrl, false)) throw BrowserPost.invalid();
        Set<String> seen = new HashSet<>();
        for (AlbumItem item : album.albumItems) {
            if (item.photo != null) {
                PhotoCandidate photo = item.photo;
                if (photo.width < 1 || photo.height < 1 || photo.width > 32768 || photo.height > 32768 ||
                        photo.urls.isEmpty()) throw BrowserPost.invalid();
                Set<String> paths = new HashSet<>();
                for (String url : photo.urls) {
                    if (!page.permits(url, false)) throw BrowserPost.invalid();
                    String path = URI.create(url).getRawPath();
                    if (seen.contains(path)) throw BrowserPost.invalid();
                    paths.add(path);
                }
                seen.addAll(paths);
            } else {
                for (Candidate video : item.video)
                    if (!page.permits(video.url, true) ||
                            !video.audioUrl.isEmpty() && !page.permits(video.audioUrl, true))
                        throw BrowserPost.invalid();
            }
        }
        return album;
    }
}
