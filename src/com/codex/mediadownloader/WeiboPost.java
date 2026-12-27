package com.codex.mediadownloader;

import java.io.IOException;
import java.util.Iterator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

/** Only the selected status in the page can contribute media. Page preload tags also include replies. */
final class WeiboPost {
    private static final Pattern CHUNK = Pattern.compile("(?:self|window)\\.__next_f\\.push\\(\\s*(?=\\[)");
    private static final Pattern PLAYER = Pattern.compile(
        "https://m\\.weibo\\.cn/s/video/show\\?(?:[^&\"'<>\\s]{1,256}&){0,6}object_id=1034(?::|%3[Aa])([0-9]{12,20})(?=[&\"'])");
    final JSONObject content, header, card;
    final String uid;
    final boolean video;

    private WeiboPost(PublicLink selected, JSONObject item) throws IOException {
        content = item.optJSONObject("content");
        header = item.optJSONObject("header");
        uid = PublicData.text(item, "uid");
        if (content == null || !selected.id.equals(PublicData.text(content, "id")) ||
            !uid.matches("[1-9][0-9]{4,15}") || !uid.equals(PublicData.text(content, "uid")) ||
            !selected.author.isEmpty() && !selected.author.equals(uid))
            throw new IOException("Weibo returned a different author or post");
        JSONObject attachment = content.optJSONObject("card");
        card = PublicData.child(attachment, "data");
        String type = PublicData.text(attachment, "name");
        video = "CardVideo".equals(type);
        if (card == null || !video && !"CardPicture".equals(type))
            throw new IOException("Weibo did not list a supported video or picture card");
    }

    static WeiboPost read(PublicLink item, String html) throws IOException {
        Matcher chunks = CHUNK.matcher(html);
        StringBuilder data = new StringBuilder();
        for (int i = 0; i < 256 && chunks.find(); i++) {
            int end = html.indexOf("</script", chunks.end());
            if (end < 0) break;
            try {
                JSONArray frame = (JSONArray) new JSONTokener(html.substring(chunks.end(), end)).nextValue();
                if (frame.optInt(0) == 1 && frame.opt(1) instanceof String) data.append(frame.optString(1));
            } catch (Exception malformed) { /* An unrelated script is not post data. */ }
            if (data.length() > 4194304) throw new IOException("Weibo page data is too large");
        }
        int[] remaining = {16000};
        WeiboPost found = null;
        for (String line : data.toString().split("\n", 2048)) {
            int start = line.indexOf(':') + 1;
            if (start == 0 || start >= line.length() || !line.contains(item.id) ||
                line.charAt(start) != '{' && line.charAt(start) != '[') continue;
            Object root;
            try { root = new JSONTokener(line.substring(start)).nextValue(); }
            catch (Exception malformed) { continue; }
            WeiboPost match = find(item, root, 0, remaining);
            if (match == null) continue;
            if (found != null) throw new IOException("Ambiguous Weibo status data");
            found = match;
        }
        if (found == null) throw new IOException("Weibo did not expose the selected public post");
        return found;
    }

    private static WeiboPost find(PublicLink item, Object value, int depth, int[] remaining) throws IOException {
        if (depth > 36 || --remaining[0] < 0) throw new IOException("Weibo page is too complex");
        JSONObject node = value instanceof JSONObject ? (JSONObject) value : null;
        JSONArray list = value instanceof JSONArray ? (JSONArray) value : null;
        if (node == null && list == null) return null;
        if (node != null && node.optJSONObject("content") != null && node.has("uid")) {
            if (!item.id.equals(PublicData.text(node, "id"))) return null;
            return new WeiboPost(item, node);
        }
        WeiboPost match = null;
        Iterator<String> keys = node == null ? null : node.keys();
        int i = 0;
        while (keys != null ? keys.hasNext() : i < list.length()) {
            String key = keys == null ? "" : keys.next();
            if ("comments".equals(key) || "recommend".equals(key) || "retweeted_status".equals(key)) continue;
            WeiboPost next = find(item, keys == null ? list.opt(i++) : node.opt(key), depth + 1, remaining);
            if (next == null) continue;
            if (match != null) throw new IOException("Conflicting Weibo cards");
            match = next;
        }
        return match;
    }

    static String playerId(String html, String bid) throws IOException {
        int start = html.indexOf("id=\"M_\"");
        int end = html.indexOf("<div class=\"c\">", Math.max(0, start));
        if (start < 0 || end < start || end - start > 131072 ||
            !Pattern.compile("/comment/" + Pattern.quote(bid) + "[?\"']").matcher(html).find())
            throw new IOException("Weibo did not identify the video post");
        Matcher links = PLAYER.matcher(PublicData.entity(html.substring(start, end)));
        String id = "";
        while (links.find()) {
            if (!id.isEmpty() && !id.equals(links.group(1))) throw new IOException("Ambiguous Weibo video");
            id = links.group(1);
        }
        if (id.isEmpty()) throw new IOException("No public Weibo player for this post");
        return id;
    }
}
