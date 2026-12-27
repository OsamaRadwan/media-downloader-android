package com.codex.mediadownloader;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;
import static com.codex.mediadownloader.StreamResolver.*;

final class WeiboResolver {
    private static final String PLAYER = "https://h5.video.weibo.com";
    private static final Pattern IMAGE = Pattern.compile(
        "/(?:cmw[0-9]+|orj[0-9]+|mw[0-9]+|wap[0-9]+|large|original|bmiddle|thumbnail)/([A-Za-z0-9_-]{8,100})\\.(jpe?g|png|gif|webp)");
    private static final Pattern QUALITY = Pattern.compile("([1-9][0-9]{2,3})[pP]");

    private WeiboResolver() { }

    static Result resolve(PublicLink item, PublicRequest client) throws Exception {
        if (item.unresolved) return player(item, item.id, "", client);
        String detail = client.document("https://weibo.com/2/detail/" + item.id);
        WeiboPost status = WeiboPost.read(item, detail);
        if (!status.video) return photos(item, status);
        String number = PublicData.text(status.card, "object_id", "oid");
        if (number.matches("1034:[0-9]{12,20}")) number = number.substring(5);
        else {
            String bid = WeiboIds.compact(item.id);
            String html = client.document("https://weibo.cn/comment/" + bid);
            number = WeiboPost.playerId(html, bid);
        }
        return player(item, number, status.uid, client);
    }

    private static PublicPost post(String mid, String uid) throws IOException {
        if (!PublicSource.WEIBO.validId(mid) || !uid.matches("[1-9][0-9]{4,15}"))
            throw new IOException("Incomplete Weibo post identity");
        PublicPost post = new PublicPost(PublicLink.parse("https://weibo.com/" + uid + "/" + WeiboIds.compact(mid)));
        post.account = uid;
        return post;
    }

    static Result photos(PublicLink item, WeiboPost status) throws IOException {
        PublicPost post = post(item.id, status.uid);
        post.profile = PublicData.text(status.header, "name");
        post.caption = PublicData.text(status.content, "textRaw", "text_raw");
        post.published = PublicData.time(PublicData.text(status.header, "timestamp", "created_at", "createAt"));
        JSONArray images = PublicData.list(status.card, "pics");
        if (images == null || images.length() > 100 || status.card.optInt("extraCount") > 0)
            throw new IOException("Weibo did not provide the complete public gallery");
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < images.length(); i++) {
            JSONObject image = images.optJSONObject(i);
            String id = PublicData.text(image, "pid");
            String url = post.asset(PublicData.text(image, "url"));
            if (image == null || !image.optString("type", "pic").equals("pic") ||
                !ids.add(id) || url.isEmpty()) throw new IOException("Incomplete Weibo picture data");
            URI media = URI.create(url);
            Matcher path = IMAGE.matcher(media.getRawPath());
            if (!media.getHost().endsWith(".sinaimg.cn") || !path.matches() || !id.equals(path.group(1)))
                throw new IOException("Weibo picture did not match the original asset identifier");
            String root = "https://" + media.getHost();
            String imageName = "/" + id + "." + path.group(2);
            if (i == 0) post.cover = url;
            post.photo(id, image.optInt("width"), image.optInt("height"),
                root + "/original" + imageName, root + "/large" + imageName);
        }
        return post.finish(status.card.optInt("total", images.length()));
    }

    private static Result player(PublicLink item, String number, String owner, PublicRequest client) throws Exception {
        if (!number.matches("[0-9]{12,20}")) throw new IOException("Invalid Weibo video number");
        String oid = "1034:" + number;
        String form = "data=" + URLEncoder.encode("{\"Component_Play_Playinfo\":{\"oid\":\"" + oid + "\"}}", "UTF-8");
        JSONObject response = client.jsonForm(PLAYER + "/api/component?page=/show/" + oid,
            PLAYER + "/show/" + oid, form);
        return video(item, number, owner, PublicData.child(response, "data", "Component_Play_Playinfo"));
    }

    static Result video(PublicLink item, String number, String owner, JSONObject player) throws IOException {
        String uid = PublicData.text(player, "author_id");
        String mid = PublicData.text(player, "mid");
        if (player == null || !("1034:" + number).equals(PublicData.text(player, "oid", "id")) ||
            !item.id.equals(item.unresolved ? number : mid) ||
            !owner.isEmpty() && !uid.equals(owner) || !item.author.isEmpty() && !item.author.equals(uid) ||
            !"video".equals(player.optString("object_type", "video")) || player.optBoolean("is_paid") ||
            player.optInt("is_paid") > 0 || player.optBoolean("live"))
            throw new IOException("The public Weibo video does not match the selected post");
        PublicPost post = post(mid, uid);
        post.profile = PublicData.text(player, "nickname", "author");
        post.caption = PublicData.text(player, "text");
        post.title = PublicData.text(player, "title");
        post.cover = PublicData.text(player, "cover_image");
        post.published = PublicData.time(PublicData.text(player, "real_date", "created_at"));
        JSONObject versions = player.optJSONObject("urls");
        List<Candidate> options = new ArrayList<>();
        boolean silent = Boolean.FALSE.equals(player.opt("has_audio"));
        int highest = 0;
        if (versions != null) {
            Iterator<String> names = versions.keys();
            for (int i = 0; names.hasNext() && i < 32; i++) {
                String name = names.next();
                Matcher label = QUALITY.matcher(name);
                int size = label.find() ? Integer.parseInt(label.group(1)) :
                    name.toUpperCase(java.util.Locale.ROOT).contains("4K") ? 2160 : 0;
                String url = post.asset(PublicData.text(versions, name));
                if (url.isEmpty() || size < highest || !URI.create(url).getPath().endsWith(".mp4")) continue;
                if (size > highest) options.clear();
                highest = size;
                // A quality label specifies one dimension only. Verify the actual geometry in the file.
                post.addVideo(options, url, 0, 0, 0, silent);
            }
        }
        if (options.isEmpty()) post.addVideo(options, PublicData.text(player, "stream_url_hd", "stream_url"),
            0, 0, 0, silent);
        post.video(number, options);
        return post.finish(1);
    }
}
