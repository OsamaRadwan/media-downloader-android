package com.codex.mediadownloader;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/** Images belonging to the exact selected Community post, in publisher order. */
final class YouTubePost {
    private static final Pattern STRUCTURED = Pattern.compile(
        "<script\\b[^>]*\\btype\\s*=\\s*[\"']application/ld\\+json[\"'][^>]*>(.*?)</script\\s*>",
        Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private final String id;
    private int visited;
    private JSONObject selected;

    private YouTubePost(String id) { this.id = id; }

    static StreamResolver.Result parse(YouTubeLinks item, JSONObject page) throws IOException {
        if (item == null || !item.post) throw new IOException("Expected a YouTube post");
        YouTubePost lookup = new YouTubePost(item.id);
        lookup.find(page.optJSONObject("contents"), 0);
        JSONObject post = lookup.selected;
        if (post == null) throw new IOException("YouTube did not expose the selected post");
        JSONObject attachment = post.optJSONObject("backstageAttachment");
        if (attachment == null) throw new IOException("This post has no public photos");
        // Validate the post-specific structured data independently from the UI renderer.
        // Keep incomplete nonessential metadata optional, including the publication date.
        JSONObject micro = page.optJSONObject("microformat");
        JSONObject info = micro == null ? null : micro.optJSONObject("microformatDataRenderer");
        JSONObject details = info == null ? null : info.optJSONObject("postDetails");
        JSONObject discussion = null;
        long date = 0;
        if (details != null && !details.optString("externalPostId").isEmpty()) {
            if (!item.id.equals(details.optString("externalPostId")))
                throw new IOException("YouTube returned details for a different post");
            discussion = details.optJSONObject("discussionForumPosting");
            if (discussion != null && !discussion.optString("url").isEmpty() &&
                !item.url.equals(YouTubeLinks.clean(discussion.optString("url"))))
                throw new IOException("YouTube returned a different post address");
            date = YouTubeResolver.timestamp(info.optString("publishDate"));
            if (date == 0 && discussion != null)
                date = YouTubeResolver.timestamp(discussion.optString("datePublished"));
        }
        JSONArray originals = discussion == null ? null : discussion.optJSONArray("image");
        JSONObject album = attachment.optJSONObject("postMultiImageRenderer");
        List<StreamResolver.PhotoCandidate> photos = new ArrayList<>();
        if (album != null) {
            JSONArray images = album.optJSONArray("images");
            if (images == null || images.length() < 1 || images.length() > 100 ||
                album.optInt("imageCount", images.length()) != images.length() ||
                attachment.has("backstageImageRenderer"))
                throw new IOException("YouTube did not expose the complete album");
            for (int i = 0; i < images.length(); i++) photos.add(photo(images.optJSONObject(i), i + 1, originals));
        } else {
            photos.add(photo(attachment, 1, originals));
        }
        // Optional structured metadata sometimes lists just the cover. It must
        // agree where present and must never indicate a missing attachment.
        if (originals != null && originals.length() > photos.size())
            throw new IOException("YouTube returned conflicting photo counts");
        JSONObject author = post.optJSONObject("authorEndpoint");
        JSONObject channel = author == null ? null : author.optJSONObject("browseEndpoint");
        String profile = YouTubeVideo.profile(text(post.optJSONObject("authorText")));
        String account = channel == null ? "" : YouTubeVideo.account(channel.optString("browseId"));
        String caption = text(post.optJSONObject("contentText"));
        if (caption.isEmpty() && discussion != null) caption = discussion.optString("text", "");
        return new StreamResolver.Result(profile, account, item.id, "", item.url, PostText.from("", caption, null),
            date, Collections.emptyList(), photos, YouTubeResolver.anonymous(), "youtube");
    }

    /** Independent public JSON-LD contract for pages without a renderer assignment. */
    static StreamResolver.Result structured(YouTubeLinks item, String html) throws IOException {
        if (item == null || !item.post) throw new IOException("Expected a YouTube post");
        Matcher scripts = STRUCTURED.matcher(html);
        JSONObject selected = null;
        for (int i = 0; i < 12 && scripts.find(); i++) {
            if (scripts.end(1) - scripts.start(1) > 512 * 1024) continue;
            JSONObject value;
            try { value = new JSONObject(scripts.group(1)); }
            catch (Exception ignored) { continue; }
            String type = value.optString("@type");
            if (!("DiscussionForumPosting".equals(type) ||
                "https://schema.org/DiscussionForumPosting".equals(type)) ||
                !item.url.equals(YouTubeLinks.clean(value.optString("url")))) continue;
            if (selected != null) throw new IOException("Ambiguous YouTube post metadata");
            selected = value;
        }
        if (selected == null) throw new IOException("YouTube did not return the selected public post");
        JSONArray images = selected.optJSONArray("image");
        if (images == null || images.length() == 0 || images.length() > 100)
            throw new IOException("YouTube did not expose an original photo list");
        List<StreamResolver.PhotoCandidate> photos = new ArrayList<>();
        for (int i = 0; i < images.length(); i++) {
            String base = originalBase(images.optString(i));
            photos.add(original(base, i + 1));
        }
        JSONObject author = selected.optJSONObject("author");
        String profile = YouTubeVideo.profile(author == null ? "" : author.optString("name", ""));
        String channel = author == null ? "" : author.optString("url", "");
        String prefix = YouTubeLinks.ROOT + "/channel/";
        String account = channel.startsWith(prefix) ? YouTubeVideo.account(channel.substring(prefix.length())) : "";
        String caption = selected.optString("text", selected.optString("headline", ""));
        return new StreamResolver.Result(profile, account, item.id, "", item.url, PostText.from("", caption, null),
            YouTubeResolver.timestamp(selected.optString("datePublished")), Collections.emptyList(), photos,
            YouTubeResolver.anonymous(), "youtube");
    }

    private void find(Object value, int depth) throws IOException {
        if (depth > 40 || ++visited > 60000) throw new IOException("YouTube post data exceeded limits");
        if (value instanceof JSONArray) {
            JSONArray list = (JSONArray) value;
            for (int i = 0; i < list.length(); i++) find(list.opt(i), depth + 1);
        } else if (value instanceof JSONObject) {
            JSONObject node = (JSONObject) value;
            JSONObject thread = node.optJSONObject("backstagePostThreadRenderer");
            if (thread != null) {
                JSONObject parent = thread.optJSONObject("post");
                JSONObject post = parent == null ? null : parent.optJSONObject("backstagePostRenderer");
                if (post != null && id.equals(post.optString("postId"))) {
                    if (selected != null) throw new IOException("Ambiguous YouTube post data");
                    selected = post;
                }
                return; // Never walk replies, embedded links or recommendations inside a post.
            }
            Iterator<String> keys = node.keys();
            while (keys.hasNext()) {
                Object child = node.opt(keys.next());
                if (child instanceof JSONObject || child instanceof JSONArray) find(child, depth + 1);
            }
        }
    }

    private static StreamResolver.PhotoCandidate photo(JSONObject row, int index, JSONArray originals)
            throws IOException {
        JSONObject renderer = row == null ? null : row.optJSONObject("backstageImageRenderer");
        JSONObject image = renderer == null ? null : renderer.optJSONObject("image");
        JSONArray variants = image == null ? null : image.optJSONArray("thumbnails");
        if (renderer == null || (variants != null && variants.length() > 100))
            throw new IOException("Missing YouTube photo " + index);
        String base = originals == null ? "" : originalBase(originals.optString(index - 1));
        for (int i = 0; variants != null && i < variants.length(); i++) {
            JSONObject variant = variants.optJSONObject(i);
            if (variant == null) continue;
            String address = originalBase(variant.optString("url"));
            if (address.isEmpty()) continue;
            if (!base.isEmpty() && !base.equals(address))
                throw new IOException("Conflicting YouTube photo identities");
            base = address;
        }
        return original(base, index);
    }

    private static StreamResolver.PhotoCandidate original(String base, int index) throws IOException {
        if (base.isEmpty()) throw new IOException("No original for YouTube photo " + index);
        String sourceId = UUID.nameUUIDFromBytes(base.getBytes(StandardCharsets.UTF_8)).toString();
        // Square thumbnails include crop transforms. Only request the unscaled resource.
        // Its true width and height are read from the saved image by AlbumTransfer.
        return new StreamResolver.PhotoCandidate(index, 0, 0,
            Collections.singletonList(base + "=s0"), sourceId);
    }

    private static String originalBase(String url) {
        if (url == null || url.length() > 4096) return "";
        try {
            URI uri = URI.create(url);
            String host = uri.getHost();
            if (!"https".equals(uri.getScheme()) || host == null || !host.equals(uri.getRawAuthority()) ||
                !("yt3.ggpht.com".equals(host) || "yt3.googleusercontent.com".equals(host) ||
                  "lh3.googleusercontent.com".equals(host)) ||
                uri.getRawQuery() != null || uri.getRawFragment() != null) return "";
            String key = uri.getRawPath().split("=", 2)[0];
            return key.matches("/[a-zA-Z0-9_-]{12,2048}") ? "https://" + host + key : "";
        } catch (IllegalArgumentException invalid) { return ""; }
    }

    private static String text(JSONObject element) {
        if (element == null) return "";
        JSONArray runs = element.optJSONArray("runs");
        if (runs == null) return element.optString("simpleText", "");
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < runs.length() && out.length() < 8192; i++) {
            JSONObject run = runs.optJSONObject(i);
            if (run != null) out.append(run.optString("text", ""));
        }
        return out.toString();
    }
}
