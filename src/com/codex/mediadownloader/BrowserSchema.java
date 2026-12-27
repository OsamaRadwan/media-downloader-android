package com.codex.mediadownloader;

import java.io.IOException;
import org.json.JSONArray;
import org.json.JSONObject;
import static com.codex.mediadownloader.PublicData.*;

/** Read explicit Schema.org media objects, never recommendations, thumbnails or arbitrary URL fields. */
final class BrowserSchema {
    private BrowserSchema() { }

    static JSONObject selected(BrowserPost page, String source) throws IOException {
        guardDepth(source);
        JSONObject root = object(source);
        if (root == null) return null;
        JSONArray graph = root.optJSONArray("@graph");
        if (graph == null) return matches(page, root) ? root : null;
        if (graph.length() > 100) throw BrowserPost.invalid();
        JSONObject hit = null;
        for (int i = 0; i < graph.length(); ++i) {
            JSONObject node = graph.optJSONObject(i);
            if (matches(page, node)) {
                if (hit != null) throw BrowserPost.invalid();
                hit = node;
            }
        }
        return hit;
    }

    static void guardDepth(String source) throws IOException {
        boolean quoted = false;
        int depth = 0;
        for (int i = 0; i < source.length(); ++i) {
            char c = source.charAt(i);
            if (quoted && c == '\\') { ++i; continue; }
            if (c == '"') quoted = !quoted;
            if (quoted) continue;
            if (c == '[' || c == '{') {
                if (++depth > 48) throw BrowserPost.invalid();
            } else if (c == ']' || c == '}') {
                if (--depth < 0) throw BrowserPost.invalid();
            }
        }
        if (quoted || depth != 0) throw BrowserPost.invalid();
    }

    private static boolean matches(BrowserPost page, JSONObject entry) throws IOException {
        String type = text(entry, "@type");
        if (!type.equals("VideoObject") && !type.equals("ImageObject") &&
            !type.equals("SocialMediaPosting") && !type.equals("ImageGallery")) return false;
        String link = text(entry, "url");
        String main = owner(entry);
        if (!page.matches(link) && !page.matches(main)) return false;
        if (!link.isEmpty() && !page.matches(link) || !main.isEmpty() && !page.matches(main))
            throw BrowserPost.invalid();
        return true;
    }

    private static String owner(JSONObject object) {
        String main = text(object, "mainEntityOfPage");
        return main.isEmpty() ? text(object.optJSONObject("mainEntityOfPage"), "@id", "url") : main;
    }

    private static void verify(BrowserPost page, JSONObject item) throws IOException {
        if (item == null || !item.optBoolean("isAccessibleForFree", true) ||
            item.has("requiresSubscription") && item.optBoolean("requiresSubscription", true))
            throw BrowserPost.invalid();
        String main = owner(item);
        if (!main.isEmpty() && !page.matches(main)) throw BrowserPost.invalid();
        String link = text(item, "url");
        if (!link.isEmpty() && !link.equals(text(item, "contentUrl")) && !page.matches(link))
            throw BrowserPost.invalid();
    }

    static BrowserMedia read(BrowserPost page, JSONObject item) throws IOException {
        BrowserMedia result = new BrowserMedia(page);
        result.title = text(item, "headline", "name");
        result.caption = text(item, "articleBody", "description");
        result.date = time(text(item, "datePublished", "uploadDate"));
        verify(page, item);
        if (text(item, "@type").endsWith("Object")) {
            add(page, result, item);
            return result;
        }
        Object value = item.opt("associatedMedia");
        if (value == null) value = item.opt("hasPart");
        if (value == null) {
            if (item.has("video") && item.has("image")) throw BrowserPost.invalid();
            value = item.has("video") ? item.opt("video") : item.opt("image");
        }
        if (value instanceof JSONObject) add(page, result, (JSONObject) value);
        else if (value instanceof JSONArray) {
            JSONArray media = (JSONArray) value;
            if (media.length() == 0 || media.length() > 100) throw BrowserPost.invalid();
            for (int i = 0; i < media.length(); ++i) {
                JSONObject child = media.optJSONObject(i);
                if (child == null || child.optInt("position", i + 1) != i + 1) throw BrowserPost.invalid();
                add(page, result, child);
            }
        }
        if (item.optInt("numberOfItems", result.count()) != result.count()) throw BrowserPost.invalid();
        return result;
    }

    private static void add(BrowserPost page, BrowserMedia result, JSONObject child) throws IOException {
        verify(page, child);
        String type = text(child, "@type");
        String src = text(child, "contentUrl");
        int w = BrowserMedia.dimension(text(child, "width"));
        int h = BrowserMedia.dimension(text(child, "height"));
        if ("ImageObject".equals(type)) {
            result.photo(src, w, h);
        } else if ("VideoObject".equals(type)) {
            BrowserMedia.Video video = new BrowserMedia.Video();
            boolean tiktok="tiktok".equals(page.platform);
            video.add(page, src, text(child, "encodingFormat"), w, h, tiktok && TikTokVideoPolicy.marked(child));
            JSONArray variants = child.optJSONArray("encoding");
            if (variants != null) {
                if (variants.length() > 31) throw BrowserPost.invalid();
                for (int i = 0; i < variants.length(); ++i) {
                    JSONObject source = variants.optJSONObject(i);
                    verify(page, source);
                    video.add(page, text(source, "contentUrl"), text(source, "encodingFormat"),
                        BrowserMedia.dimension(text(source, "width")), BrowserMedia.dimension(text(source, "height")),
                        tiktok && TikTokVideoPolicy.marked(source));
                }
            }
            result.video(video);
        } else throw BrowserPost.invalid();
    }
}
