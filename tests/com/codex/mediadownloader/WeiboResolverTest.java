package com.codex.mediadownloader;

import org.json.JSONArray;
import org.json.JSONObject;
import static com.codex.mediadownloader.PublicSource.WEIBO;
import static com.codex.mediadownloader.PublicSourcesTest.*;
import static com.codex.mediadownloader.StreamResolver.*;

public final class WeiboResolverTest {
    private static final String BID = "Rvt1udija";
    private static final String MID = "5374997363168644";
    private static final String OWNER = "2656274875";
    private static final String VIDEO = "5374996932132879";
    private static final String BASE = "https://weibo.com/" + OWNER + "/" + BID;
    private static final String TV = "https://weibo.com/tv/show/1034:" + VIDEO;
    private static final String URL = "https://wx1.sinaimg.cn/cmw960/";
    private static final String PLAYER = "<a href=\"/comment/" + BID + "?rl=1\">refresh</a><div id=\"M_\">" +
        "<a href='https://m.weibo.cn/s/video/show?object_id=1034:" + VIDEO + "&amp;fromWap=1'>video</a>" +
        "</div><div class=\"c\">unrelated comment</div>";
    private static final String PAYLOAD = "{\"id\":\"" + MID + "\",\"uid\":\"" + OWNER +
        "\",\"header\":{\"name\":\"Artist\"},\"content\":{\"id\":\"" + MID + "\",\"uid\":\"" + OWNER +
        "\",\"card\":{\"name\":\"CardPicture\",\"data\":{\"pics\":[" +
        "{\"type\":\"pic\",\"pid\":\"picture01\",\"url\":\"" + URL + "picture01.jpg\"}," +
        "{\"type\":\"pic\",\"pid\":\"picture02\",\"url\":\"" + URL + "picture02.png\"}],\"extraCount\":0}}}}";
    private static final String MOVIE = "{\"oid\":\"1034:" + VIDEO + "\",\"mid\":" + MID +
        ",\"author_id\":" + OWNER + ",\"real_date\":1747772001,\"urls\":{\"480P\":\"//f.video.weibocdn.com/low.mp4\"," +
        "\"高清 1080P\":\"//f.video.weibocdn.com/full.mp4?video=1\",\"720P\":\"//f.video.weibocdn.com/b.mp4\"}}";

    private static String chunk(String frame) {
        return "<script>self.__next_f.push(" + new JSONArray().put(1).put(frame) + ")</script>";
    }

    private static WeiboPost status(PublicLink item, String payload) throws Exception {
        String frame = "0:{\"children\":[{\"data\":" + payload + "}],\"comments\":[" + PAYLOAD + "]}\n";
        return WeiboPost.read(item, "<img src=\"" + URL + "another.jpg\">" + chunk(frame.substring(0, 120)) +
            chunk(frame.substring(120)));
    }

    public static void main(String[] args) throws Exception {
        check(MID.equals(WeiboIds.decimal(BID)) && BID.equals(WeiboIds.compact(MID)), "Weibo MID conversion");
        for (String k : new String[] {"4709596696153072", "5000000000000100", "5000001000000001", MID})
            check(k.equals(WeiboIds.decimal(WeiboIds.compact(k))), "Group padding");
        check(WeiboIds.decimal("ZZZZZZZZZ").isEmpty(), "Noncanonical base-62 value");
        PublicLink item = link(WEIBO, BASE + "?share_token=secret", BASE);
        PublicLink mobile = link(WEIBO, "https://m.weibo.cn/status/" + BID,
            "https://m.weibo.cn/detail/" + MID);
        check(item.key().equals(mobile.key()) && PublicLink.parse("https://weibo.com/2/detail/" + MID)
            .key().equals(item.key()), "Post aliases deduplicate");
        PublicLink player = link(WEIBO, "https://m.weibo.cn/s/video/show?object_id=1034%3A" + VIDEO +
            "&share=secret", TV);
        link(WEIBO, "https://h5.video.weibo.com/show/1034:" + VIDEO, TV);
        check(!player.needsRedirect() && player.unresolved, "Resolve a video object through its own player");
        check(PublicLink.parse("https://weibo.com/" + OWNER) == null, "No user page");
        check(WeiboPost.playerId(PLAYER, BID).equals(VIDEO), "Only the selected video object");
        rejects(() -> WeiboPost.playerId(PLAYER.replace(BID, "otherPost"), BID));
        rejects(() -> WeiboPost.playerId(PLAYER.replace("</div><div", "<a href='https://m.weibo.cn/s/video/show?object_id=1034:1234567890123456'></a></div><div"), BID));
        Result photos = WeiboResolver.photos(item, status(item, PAYLOAD));
        check(photos.photos.size() == 2 && photos.photos.get(1).urls.get(0).endsWith("/original/picture02.png") &&
            photos.profileName.equals("Artist"), "Original media in post order, skip comments");
        rejects(() -> status(item, PAYLOAD.replace(MID, "1111111111111111")));
        rejects(() -> status(item, PAYLOAD.replace(OWNER, "123456")));
        rejects(() -> WeiboResolver.photos(item, status(item, PAYLOAD.replace("Count\":0", "Count\":1"))));
        rejects(() -> WeiboResolver.photos(item, status(item, PAYLOAD.replace("picture01.jpg", "wrongbody.jpg"))));
        rejects(() -> WeiboResolver.photos(item, status(item, PAYLOAD.replace("picture02", "picture01"))));
        Result video = WeiboResolver.video(item, VIDEO, OWNER, new JSONObject(MOVIE));
        check(video.candidates.size() == 1 && video.candidates.get(0).url.endsWith("/full.mp4?video=1") &&
            video.publishTimeSeconds == 1747772001L, "Strongest public player stream");
        PublicResolver.validate(player, WeiboResolver.video(player, VIDEO, "", new JSONObject(MOVIE)), 1);
        rejects(() -> WeiboResolver.video(item, VIDEO, OWNER, new JSONObject(MOVIE.replace(MID, "1111111111111111"))));
        rejects(() -> WeiboResolver.video(item, VIDEO, OWNER, new JSONObject(MOVIE.replace(VIDEO, "1000000000000000"))));
        rejects(() -> WeiboResolver.video(item, VIDEO, OWNER, new JSONObject(MOVIE).put("is_paid", true)));
        rejects(() -> WeiboResolver.video(item, VIDEO, OWNER, new JSONObject(MOVIE.replace("weibocdn.com","invalid.test"))));
        System.out.println("WeiboResolverTest passed");
    }
}
