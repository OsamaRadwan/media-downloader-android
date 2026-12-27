package com.codex.mediadownloader;

import java.io.IOException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import static com.codex.mediadownloader.StreamResolver.*;

final class BlueskyResolver {
    private static final String API = "https://public.api.bsky.app/xrpc/";
    private static final String COLLECTION = "app.bsky.feed.post";
    private static final String VIDEO = "app.bsky.embed.video", IMAGES = "app.bsky.embed.images";
    private static final String QUOTE = "app.bsky.embed.recordWithMedia";

    private BlueskyResolver() { }

    static Result resolve(PublicLink item, PublicRequest client) throws Exception {
        String did = item.author;
        if (item.unresolved) {
            JSONObject identity = client.json(API + "com.atproto.identity.resolveHandle?handle=" +
                URLEncoder.encode(item.author, "UTF-8"));
            did = PublicData.text(identity, "did");
        }
        String uri = recordUri(item, did);
        JSONObject hits = client.json(API + "app.bsky.feed.getPosts?uris=" + URLEncoder.encode(uri, "UTF-8"));
        return parse(item, did, hits);
    }

    private static String recordUri(PublicLink item, String did) throws IOException {
        if (!PublicLink.blueskyDid(did) || !item.unresolved && !did.equals(item.author))
            throw new IOException("Could not confirm the Bluesky author");
        return "at://" + did + "/" + COLLECTION + "/" + item.url.substring(item.url.lastIndexOf('/') + 1);
    }

    static Result parse(PublicLink item, String did, JSONObject hits) throws IOException {
        String address = recordUri(item, did);
        JSONArray list = PublicData.list(hits, "posts");
        JSONObject row = list != null && list.length() == 1 ? list.optJSONObject(0) : null;
        JSONObject author = PublicData.child(row, "author");
        String handle = PublicData.text(author, "handle");
        if (row == null || !address.equals(PublicData.text(row, "uri")) ||
            !did.equals(PublicData.text(author, "did")) || item.unresolved && !item.author.equalsIgnoreCase(handle))
            throw new IOException("Bluesky did not return the selected public post and author");
        JSONObject record = row.optJSONObject("record");
        if (!COLLECTION.equals(PublicData.text(record, "$type")))
            throw new IOException("No public Bluesky post record");
        String key = address.substring(address.lastIndexOf('/') + 1);
        PublicPost post = new PublicPost(PublicLink.parse("https://bsky.app/profile/" + did + "/post/" + key));
        post.profile = handle;
        post.account = did.substring(8);
        post.published = PublicData.time(PublicData.text(record, "createdAt"));
        post.caption = PublicData.text(record, "text");
        JSONObject media = record.optJSONObject("embed");
        JSONObject view = row.optJSONObject("embed");
        if (QUOTE.equals(PublicData.text(media, "$type"))) {
            // Only attachments added by this post. Never descend into the quoted record.
            media = media.optJSONObject("media");
            view = PublicData.child(view, "media");
        }
        String type = PublicData.text(media, "$type");
        if (VIDEO.equals(type)) {
            String cid = reference(media.optJSONObject("video"), true);
            String viewId = PublicData.text(view, "cid");
            if (!viewId.isEmpty() && !viewId.equals(cid))
                throw new IOException("Bluesky video identifiers disagree");
            List<Candidate> options = new ArrayList<>();
            // AT Protocol aspectRatio is a display hint, not a promise of original pixel dimensions.
            post.addVideo(options, BlueskyBlob.url(did, cid), 0, 0, 0, false);
            post.video(cid, options);
            return post.finish(1);
        }
        JSONArray images = IMAGES.equals(type) ? PublicData.list(media, "images") : null;
        if (images == null || images.length() > 100)
            throw new IOException("No supported original Bluesky media on this post");
        JSONArray displayed = view == null ? null : view.optJSONArray("images");
        if (displayed != null && displayed.length() != images.length())
            throw new IOException("Bluesky did not return the complete image set");
        for (int i = 0; i < images.length(); i++) {
            JSONObject image = images.optJSONObject(i);
            String cid = reference(PublicData.child(image, "image"), false);
            post.photo(cid, 0, 0, BlueskyBlob.url(did, cid));
        }
        return post.finish(images.length());
    }

    private static String reference(JSONObject blob, boolean video) throws IOException {
        String mime = PublicData.text(blob, "mimeType");
        boolean valid = video ? "video/mp4".equals(mime) : mime.matches("image/(?:jpeg|png|webp|heic|avif)");
        if (!valid || !"blob".equals(PublicData.text(blob, "$type")))
            throw new IOException("Missing or unsupported Bluesky original");
        return PublicData.text(PublicData.child(blob, "ref"), "$link");
    }
}
