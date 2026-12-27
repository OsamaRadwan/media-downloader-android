package com.codex.mediadownloader;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;
import static com.codex.mediadownloader.StreamResolver.*;

final class DouyinResolver {
    private static final Pattern DATA = Pattern.compile("(?:window\\.)?_ROUTER_DATA\\s*=\\s*(?=\\{)");

    private DouyinResolver() { }

    static Result resolve(PublicLink item, PublicRequest client) throws Exception {
        String type = item.url.contains("/note/") ? "note" : "video";
        String page = client.document("https://www.iesdouyin.com/share/" + type + "/" + item.id + "/");
        return parse(item, page);
    }

    static Result parse(PublicLink item, String page) throws IOException {
        JSONObject data = PublicData.assignment(page, DATA);
        JSONObject layouts = PublicData.child(data, "loaderData");
        JSONObject match = null;
        if (layouts != null) {
            Iterator<String> names = layouts.keys();
            for (int i = 0; names.hasNext() && i < 48; i++) {
                JSONObject layout = layouts.optJSONObject(names.next());
                if (layout == null) continue;
                String owner = PublicData.text(layout, "itemId", "item_id");
                if (!owner.isEmpty() && !owner.equals(item.id)) continue;
                JSONObject response = layout.optJSONObject("videoInfoRes");
                if (response == null) response = layout.optJSONObject("awemeInfoRes");
                JSONArray list = PublicData.list(response, "item_list", "itemList", "aweme_list");
                for (int j = 0; list != null && j < Math.min(100, list.length()); j++) {
                    JSONObject row = list.optJSONObject(j);
                    if (!item.id.equals(PublicData.text(row, "aweme_id", "awemeId"))) continue;
                    if (match != null) throw new IOException("Conflicting Douyin post data");
                    match = row;
                }
            }
        }
        if (match == null || match.optBoolean("is_private") || match.optBoolean("is_live") ||
            match.optBoolean("is_delete")) throw new IOException("Douyin did not return the selected public post");
        JSONArray images = PublicData.list(match, "images", "image_infos", "imageInfos");
        if (images == null) images = PublicData.list(match.optJSONObject("image_post_info"), "images");
        boolean photos = images != null;
        if (!photos && (match.optInt("aweme_type") == 2 || match.optInt("aweme_type") == 68))
            throw new IOException("Douyin did not provide the original photos");
        PublicLink link = PublicLink.parse("https://www.douyin.com/" + (photos ? "note/" : "video/") + item.id);
        PublicPost post = new PublicPost(link);
        JSONObject author = match.optJSONObject("author");
        post.profile = PublicData.text(author, "unique_id", "uniqueId", "nickname");
        post.account = PublicData.text(author, "uid", "id", "short_id", "shortId");
        if ("0".equals(post.account)) post.account = "";
        post.caption = PublicData.text(match, "desc", "description");
        post.published = PublicData.time(PublicData.text(match, "create_time", "createTime"));
        if (photos) {
            if (images.length() > 100) throw new IOException("Too many Douyin photos");
            for (int i = 0; i < images.length(); i++) {
                JSONObject image = images.optJSONObject(i);
                if (image == null) throw new IOException("Missing Douyin photo");
                Set<String> choices = new LinkedHashSet<>();
                collect(choices, image.optJSONObject("origin_image"));
                collect(choices, image);
                collect(choices, image.optJSONObject("display_image"));
                if (choices.isEmpty()) throw new IOException("No public Douyin image");
                if (i == 0) post.cover = choices.iterator().next();
                post.photo(PublicData.text(image, "uri", "id"), image.optInt("width"), image.optInt("height"),
                    choices.toArray(new String[0]));
            }
            return post.finish(match.optInt("image_count", images.length()));
        }
        JSONObject video = match.optJSONObject("video");
        if (video == null) throw new IOException("No public Douyin video");
        Set<String> covers = new LinkedHashSet<>();
        collect(covers, video.optJSONObject("cover"));
        if (!covers.isEmpty()) post.cover = covers.iterator().next();
        List<Candidate> options = new ArrayList<>();
        boolean silent = Boolean.FALSE.equals(video.opt("has_audio"));
        int width = video.optInt("width"), height = video.optInt("height");
        JSONObject main = video.optJSONObject("play_addr");
        if (main == null) main = video.optJSONObject("playAddr");
        String streamId = PublicData.text(main, "uri");
        // The share rendition can be capped below the size declared by the player.
        // Request the exact public stream using that player ID and its advertised short side.
        if (streamId.matches("[A-Za-z0-9_-]{16,96}") && width > 0 && height > 0) {
            int resolution = Math.min(width, height);
            post.addVideo(options, "https://aweme.snssdk.com/aweme/v1/play/?video_id=" + streamId +
                "&ratio=" + resolution + "p&line=0", width, height, 0, silent);
        }
        JSONArray rates = PublicData.list(video, "bit_rate", "bitRate", "bit_rate_list");
        for (int i = 0; rates != null && i < Math.min(rates.length(), 24); i++) {
            JSONObject rate = rates.optJSONObject(i);
            if (rate == null || rate.optBoolean("is_drm")) continue;
            JSONObject play = rate.optJSONObject("play_addr");
            if (play == null) play = rate.optJSONObject("playAddr");
            add(post, options, play, rate.optInt("bit_rate", rate.optInt("bitRate")), silent);
        }
        add(post, options, main, 0, silent);
        add(post, options, video.optJSONObject("play_addr_h264"), 0, silent);
        add(post, options, video.optJSONObject("play_addr_265"), 0, silent);
        post.video(item.id, options);
        return post.finish(1);
    }

    private static void add(PublicPost post, List<Candidate> options, JSONObject media, int bitrate, boolean silent) {
        if (media == null) return;
        Set<String> urls = new LinkedHashSet<>();
        collect(urls, media);
        for (String url : urls)
            post.addVideo(options, url, media.optInt("width"), media.optInt("height"), bitrate, silent);
    }

    private static void collect(Set<String> output, JSONObject media) {
        JSONArray list = PublicData.list(media, "url_list", "urlList", "urls");
        for (int i = 0; list != null && i < Math.min(list.length(), 12); i++) {
            String url = list.optString(i, "");
            if (!url.isEmpty()) output.add(url);
        }
    }
}
