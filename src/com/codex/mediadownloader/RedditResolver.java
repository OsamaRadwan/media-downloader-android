package com.codex.mediadownloader;

import java.io.IOException;
import java.net.URI;
import java.util.HashSet;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;
import static com.codex.mediadownloader.PublicData.*;
import static com.codex.mediadownloader.StreamResolver.Result;

/** Keep comment attachments, post media and direct files separate after expanding a share. */
final class RedditResolver {
    private RedditResolver() { }

    interface Renderer { Result load(PublicLink item) throws Exception; }

    static Result resolve(PublicLink item, PublicRequest client) throws Exception {
        return resolve(item, client, null);
    }

    static Result resolve(PublicLink item, PublicRequest client, Renderer browser) throws Exception {
        return resolve(item, client, browser, null);
    }

    static Result resolve(PublicLink item, PublicRequest client, Renderer browser,
                          RedditSelection selection) throws Exception {
        return resolve(item, client, browser, selection, null);
    }

    static Result resolve(PublicLink item, PublicRequest client, Renderer browser,
                          RedditSelection selection, RedditPostIndex index) throws Exception {
        if (item.needsRedirect()) {
            Result known = RedditCommunity.resolve(item, selection, client, index);
            if (known != null) return known;
            try {
                item = client.expand(item);
            } catch (IOException unavailable) {
                if (unavailable instanceof PublicRequest.Status) {
                    PublicRequest.Status response = (PublicRequest.Status) unavailable;
                    int status = response.code;
                    if (response.networkRefusal)
                        throw new IOException("Reddit blocked this connection before identifying the post (HTTP 403). " +
                            "Share the full post link or the original image link. " +
                            "For a comment picture, open it and tap the download arrow.", unavailable);
                    if (status == 403)
                        throw new IOException("Reddit blocked this short link (HTTP 403). Share a full post or comment " +
                            "link. For a comment picture, open the picture and tap the download arrow.", unavailable);
                    if (status == 429)
                        throw new IOException("Reddit limited short links (HTTP 429). Try again later.", unavailable);
                }
                if (browser == null || PageOutcome.failure(unavailable)!=PageOutcome.MISSING ||
                    HttpDeadline.nameLookupFailed(unavailable)) throw unavailable;
                return browser.load(item);
            }
        }
        if (item.redditComment()) return RedditComment.resolve(item, client);
        if (item.id.startsWith("img_") && item.url.equals("https://i.redd.it/" + item.id.substring(4)))
            item = RedditComment.original(item, client);
        PublicPost post = new PublicPost(item);
        if (item.id.startsWith("img_") || item.id.startsWith("giphy_")) {
            post.photo(item.id, 0, 0, item.url);
            return post.finish(1);
        }
        if (item.id.startsWith("vid_")) {
            RedditVideo.add(post, client, item.id, item.url, "", 0, 0, null);
            return post.finish(1);
        }
        // A share redirect carries the community path needed by the public embed.
        // Resolve the selected envelope before falling back to the general listing.
        Result embedded = RedditPage.embed(item, client);
        if (embedded != null) return embedded;
        JSONObject listing;
        try {
            listing = client.json("https://www.reddit.com/by_id/t3_" + item.id + ".json?raw_json=1");
        } catch (IOException unavailable) {
            if (Thread.currentThread().isInterrupted() || HttpDeadline.nameLookupFailed(unavailable))
                throw unavailable;
            // The fallback owns one document and reuses it for any required rendering.
            if (browser != null) {
                if (PageOutcome.failure(unavailable)!=PageOutcome.MISSING) throw unavailable;
                return browser.load(item);
            }
            PublicRequest.Page page = client.page(item);
            return RedditPage.parse(page.item, page.text, client);
        }
        return listing(item, listing, client);
    }

    static Result listing(PublicLink item, JSONObject listing, PublicRequest client) throws Exception {
        JSONArray entries = list(child(listing, "data"), "children");
        JSONObject selected = null;
        if (entries != null && entries.length() <= 100) {
            for (int i = 0; i < entries.length(); i++) {
                JSONObject row = entries.optJSONObject(i), data = child(row, "data");
                if (!"t3".equals(text(row, "kind")) || !item.id.equals(text(data, "id"))) continue;
                if (selected != null) throw new IOException("Ambiguous Reddit post");
                selected = data;
            }
        }
        if (selected == null || !text(selected, "removed_by_category").isEmpty() ||
            "private".equals(text(selected, "subreddit_type")) ||
            selected.optBoolean("quarantine") || selected.optBoolean("is_promoted"))
            throw new IOException("Reddit did not return the selected public post");
        String fullname = text(selected, "name");
        if (!fullname.isEmpty() && !fullname.equals("t3_" + item.id))
            throw new IOException("Reddit post identity changed");
        PublicPost post = new PublicPost(item);
        post.profile = text(selected, "author");
        post.account = text(selected, "author_fullname");
        post.title = entity(text(selected, "title"));
        post.caption = entity(text(selected, "selftext"));
        post.published = Math.max(0, selected.optLong("created_utc", 0L));
        post.cover = entity(text(selected, "thumbnail"));
        if (selected.optBoolean("is_gallery") || child(selected, "gallery_data") != null)
            return gallery(post, selected);
        JSONObject video = child(selected, "secure_media", "reddit_video");
        if (video == null) video = child(selected, "media", "reddit_video");
        String dest = entity(text(selected, "url_overridden_by_dest", "url"));
        if (video != null || !RedditVideo.identity(dest).isEmpty()) {
            String fallback = entity(text(video, "fallback_url"));
            String url = entity(text(video, "dash_url"));
            if (url.isEmpty()) url = fallback.isEmpty() ? dest : fallback;
            if (!RedditVideo.identity(dest).isEmpty() && !RedditVideo.identity(dest).equals(RedditVideo.identity(url)))
                throw new IOException("Reddit video does not belong to this post");
            Boolean audio = null;
            if (video != null && video.opt("has_audio") instanceof Boolean) audio = video.optBoolean("has_audio");
            else if (video != null && video.optBoolean("is_gif")) audio = Boolean.FALSE;
            RedditVideo.add(post, client, item.id, url, fallback,
                video == null ? 0 : video.optInt("width"), video == null ? 0 : video.optInt("height"), audio);
        } else {
            if (selected.optBoolean("is_video") || "link".equals(text(selected, "post_hint")))
                throw new IOException("This Reddit post links to external content");
            addImage(post, item.id, dest, 0, 0);
        }
        return post.finish(1);
    }

    private static Result gallery(PublicPost post, JSONObject data) throws Exception {
        JSONArray order = list(child(data, "gallery_data"), "items");
        JSONObject metadata = child(data, "media_metadata");
        if (order == null || order.length() > 100 || metadata == null)
            throw new IOException("Reddit did not return the complete gallery");
        Set<String> visited = new HashSet<>();
        for (int i = 0; i < order.length(); i++) {
            String id = text(order.optJSONObject(i), "media_id");
            JSONObject media = child(metadata, id), original = child(media, "s");
            if (!id.matches("[A-Za-z0-9_-]{6,40}") || !visited.add(id) || original == null ||
                !id.equals(media.optString("id", id)) || !"valid".equals(media.optString("status", "valid")))
                throw new IOException("A Reddit gallery item is missing or invalid");
            String url = entity(text(original, "u", "gif"));
            URI source = PublicLink.https(url, 4096);
            if (source == null || !source.getRawPath().matches("/(?:[A-Za-z0-9_-]+-v0-)?" + id + "\\.[A-Za-z0-9]{3,5}"))
                throw new IOException("Reddit gallery identity changed");
            addImage(post, id, url, original.optInt("x"), original.optInt("y"));
        }
        return post.finish(order.length());
    }

    static void addImage(PublicPost post, String key, String url, int width, int height) throws IOException {
        URI picture = PublicLink.https(url, 4096);
        if (picture == null || !"i.redd.it".equalsIgnoreCase(picture.getHost()) &&
                !"preview.redd.it".equalsIgnoreCase(picture.getHost()) ||
            !picture.getRawPath().matches("(?i)/[A-Za-z0-9_-]{6,300}\\.(?:jpe?g|png|webp|gif)"))
            throw new IOException("This Reddit post has no public original image");
        if ("preview.redd.it".equalsIgnoreCase(picture.getHost())) {
            // Only the full-size gallery source supplies measured dimensions. Never use a
            // preview thumbnail or convert an external link into an invented CDN address.
            if (width <= 0 || height <= 0) throw new IOException("Reddit supplied only a preview");
        }
        post.photo(key, width, height, url);
        if (post.cover.isEmpty()) post.cover = url;
    }
}
