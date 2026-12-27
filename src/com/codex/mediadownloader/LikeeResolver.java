package com.codex.mediadownloader;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;
import static com.codex.mediadownloader.StreamResolver.*;

final class LikeeResolver {
    private static final Pattern DATA = Pattern.compile("(?:^|>|;)\\s*window\\.data\\s*=\\s*(?=\\{)");

    private LikeeResolver() { }

    static Result resolve(PublicLink item, PublicRequest client) throws Exception {
        PublicRequest.Page page = client.page(item);
        return parse(page.item, page.text);
    }

    static Result parse(PublicLink item, String page) throws IOException {
        JSONObject row = PublicData.assignment(page, DATA);
        if (row == null || !item.id.equals(PublicData.text(row, "post_id", "postId")))
            throw new IOException("Likee did not return the selected video");
        String canonical = PublicData.canonical(page);
        if (!canonical.isEmpty()) {
            PublicLink link = PublicLink.parse(canonical);
            if (link == null || !item.key().equals(link.key()))
                throw new IOException("Likee returned a different post");
            item = link;
        }
        if (row.optBoolean("is_private") || row.optBoolean("isPrivate") || row.optBoolean("is_live"))
            throw new IOException("This Likee item is not a public recording");
        PublicPost post = new PublicPost(item);
        String author = PublicData.text(row, "likeeId", "like_id", "user_name");
        if (!author.isEmpty()) post.profile = author;
        post.account = PublicData.text(row, "poster_uid", "uid");
        post.caption = PublicData.text(row, "msg_text", "msgText");
        post.cover = PublicData.text(row, "image1", "coverUrl");
        post.published = PublicData.time(PublicData.text(row, "uploadDate", "postTime", "post_time"));
        List<Candidate> videos = new ArrayList<>();
        add(post, videos, row);
        JSONArray options = PublicData.list(row, "video_list", "videoList", "video_versions");
        for (int i = 0; options != null && i < Math.min(32, options.length()); i++)
            add(post, videos, options.optJSONObject(i));
        post.video(item.id, videos);
        return post.finish(1);
    }

    private static void add(PublicPost post, List<Candidate> options, JSONObject row) {
        if (row == null) return;
        post.addVideo(options, PublicData.text(row, "video_url", "videoUrl", "playUrl"),
            row.optInt("video_width", row.optInt("videoWidth", row.optInt("width"))),
            row.optInt("video_height", row.optInt("videoHeight", row.optInt("height"))),
            row.optInt("bitrate"), false);
    }
}
