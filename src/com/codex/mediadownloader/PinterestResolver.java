package com.codex.mediadownloader;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;
import static com.codex.mediadownloader.StreamResolver.*;

/** Pin pages can provide the selected record in the initial state or as a separate Relay result. */
final class PinterestResolver {
    private static final Pattern STATE = Pattern.compile(
        "<script\\b[^>]{0,900}\\bid=[\"']__PWS_(?:INITIAL_PROPS|DATA)__[\"'][^>]{0,900}>",
        Pattern.CASE_INSENSITIVE);
    private static final Pattern RELAY = Pattern.compile(
        "window\\.__PWS_RELAY_REGISTER_COMPLETED_REQUEST__\\(\\s*\"[^\"\\r\\n]{1,32768}\"\\s*,\\s*");

    private PinterestResolver() { }

    static Result resolve(PublicLink item, PublicRequest client) throws Exception {
        PublicRequest.Page page = client.page(item);
        return parse(page.item, page.text);
    }

    static Result parse(PublicLink item, String page) throws IOException {
        // Canonical HTML sometimes points to a different repin. Inspect the requested ID only.
        List<JSONObject> records = new ArrayList<>();
        matching(records, item.id, page, STATE, false);
        matching(records, item.id, page, RELAY, true);
        if (records.isEmpty()) throw new IOException("Pinterest did not provide this Pin");
        PublicPost post = new PublicPost(item);
        int count = 0;
        for (JSONObject row : records) {
            JSONArray pages = pages(row);
            if (pages != null && pages.length() > 0) {
                if (count != 0 && count != pages.length()) throw new IOException("Inconsistent Pin page counts");
                count = pages.length();
            }
            if (row.optBoolean("is_private") || row.optBoolean("isSecret") || row.optBoolean("is_deleted"))
                throw new IOException("The selected Pin is unavailable");
            JSONObject pinner = row.optJSONObject("pinner");
            if (post.profile.isEmpty()) post.profile = PublicData.text(pinner, "username", "full_name", "fullName");
            if (post.account.isEmpty()) post.account = PublicData.text(pinner, "entityId", "id");
            if (post.title.isEmpty()) post.title = PublicData.text(row, "title", "grid_title", "gridTitle", "seo_title");
            if (post.caption.isEmpty()) post.caption = PublicData.text(row, "description", "grid_description");
            if (post.published == 0) post.published = PublicData.time(PublicData.text(row, "created_at", "createdAt"));
        }

        if (count == 0) count = 1;
        if (count > 100) throw new IOException("Invalid Pin page count");
        for (int i = 0; i < count; i++) {
            String key = item.id + "/" + i;
            Page part = new Page();
            for (JSONObject row : records) {
                if (count == 1) {
                    part.read(post, row);
                    part.image(post, original(row, row));
                }
                part.blocks(post, pages(row), i);
            }
            if (part.video) {
                post.video(key, part.options);
            } else {
                if (part.originals.isEmpty()) throw new IOException("Pinterest did not return this Pin's original image");
                post.photo(key, part.width, part.height, part.originals.toArray(new String[0]));
            }
        }
        return post.finish(count);
    }

    // Later fragments can fill in an MP4 or image missing from the first response.
    private static void matching(List<JSONObject> records, String id, String page, Pattern tag, boolean relay) {
        Matcher m = tag.matcher(page);
        int budget = 32;
        while (budget-- > 0 && records.size() < 12 && m.find()) {
            int end = page.indexOf("</script", m.end());
            if (end < 0 || end - m.end() > 4 * 1024 * 1024) continue;
            String body = page.substring(m.end(), end);
            if (!body.contains(id)) continue;
            JSONObject state = PublicData.object(body);
            if (state == null) continue;
            if (!relay) {
                JSONObject row = PublicData.child(state, "initialReduxState", "pins", id);
                if (row == null) row = PublicData.child(state, "props", "initialReduxState", "pins", id);
                if (id.equals(PublicData.text(row, "id"))) records.add(row);
            } else {
                JSONObject data = state.optJSONObject("data");
                if (data == null) continue;
                Iterator<String> keys = data.keys();
                int limit = 32;
                while (keys.hasNext() && limit-- > 0) {
                    JSONObject response = data.optJSONObject(keys.next());
                    if (response == null || !"PinResponse".equals(response.optString("__typename"))) continue;
                    JSONObject row = response.optJSONObject("data");
                    if (id.equals(PublicData.text(row, "entityId")) &&
                        "Pin".equals(row.optString("__typename", "Pin"))) records.add(row);
                }
            }
        }
    }

    private static JSONArray pages(JSONObject row) {
        JSONObject story = PublicData.child(row, "story_pin_data");
        if (story == null) story = PublicData.child(row, "storyPinData");
        return story == null ? null : story.optJSONArray("pages");
    }

    private static JSONObject original(JSONObject state, JSONObject relay) {
        JSONObject fromState = PublicData.child(state, "images", "orig");
        if (fromState == null) fromState = PublicData.child(state, "images", "originals");
        return fromState != null ? fromState : PublicData.child(relay, "images_orig");
    }

    private static final class Page {
        int width, height;
        boolean video;
        final List<String> originals = new ArrayList<>();
        final List<Candidate> options = new ArrayList<>();

        void image(PublicPost post, JSONObject image) {
            if (image == null) return;
            String url = post.asset(PublicData.text(image, "url"));
            if (url.isEmpty()) return;
            if (post.cover.isEmpty()) post.cover = url;
            int w = image.optInt("width"), h = image.optInt("height");
            if ((long) w * h > (long) width * height) {
                width = w;
                height = h;
            }
            if (!originals.contains(url)) originals.add(url);
        }

        void blocks(PublicPost post, JSONArray pages, int index) throws IOException {
            if (pages == null) return;
            JSONObject row = pages.optJSONObject(index);
            JSONArray blocks = PublicData.list(row, "blocks", "videoBlocks");
            if (blocks == null) return;
            if (blocks.length() > 100) throw new IOException("Missing Pin content");
            for (int i = 0; i < blocks.length(); i++) {
                JSONObject block = blocks.optJSONObject(i);
                if (block == null) throw new IOException("Invalid Pin block");
                read(post, block);
                image(post, original(block.optJSONObject("image"), block));
            }
        }

        void read(PublicPost post, JSONObject row) {
            if (row == null) return;
            video |= row.optBoolean("is_video") || row.optBoolean("isVideo") ||
                PublicData.text(row, "type", "__typename").toLowerCase(Locale.ROOT).contains("video");
            for (String name : new String[] {"videos", "video", "videoDataV2"}) {
                JSONObject set = row.optJSONObject(name);
                if (set == null) continue;
                video = true;
                Iterator<String> keys = set.keys();
                int budget = 40;
                while (keys.hasNext() && budget-- > 0) {
                    String key = keys.next();
                    if (!key.startsWith("videoList") && !key.endsWith("video_list")) continue;
                    JSONObject list = set.optJSONObject(key);
                    if (list == null) continue;
                    Iterator<String> names = list.keys();
                    int limit = 40;
                    while (names.hasNext() && limit-- > 0) {
                        JSONObject value = list.optJSONObject(names.next());
                        if (value == null) continue;
                        String url = PublicData.text(value, "url");
                        if (!url.matches("(?i)https://[^?#]+\\.mp4(?:\\?[^#]*)?")) continue;
                        post.addVideo(options, url, value.optInt("width"), value.optInt("height"),
                            value.optInt("bitrate"), !value.optBoolean("has_audio", true));
                    }
                }
            }
        }
    }
}
