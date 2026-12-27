package com.codex.mediadownloader;

import static com.codex.mediadownloader.PublicSourcesTest.*;
import static com.codex.mediadownloader.PublicSource.DOUYIN;
import static com.codex.mediadownloader.StreamResolver.*;

public final class DouyinResolverTest {
    private static final String ID = "7364955261448064283";
    private static final String BASE = "https://www.douyin.com/";
    private static final String MP4 = "https://v.douyinvod.com/video.mp4";
    private static final String VIDEO = "\"video\":{\"width\":1080,\"height\":1920,\"play_addr\":{\"uri\":" +
        "\"v0300shortVideoSampleId\",\"url_list\":[\"" + MP4 + "\"]},\"bit_rate\":[{\"play_addr\":" +
        "{\"width\":720,\"height\":1280,\"url_list\":[\"https://v.zjcdn.com/small.mp4\"]}}]}";
    private static final String IMAGE = "{\"uri\":\"asset\",\"width\":940,\"height\":680,\"url_list\":" +
        "[\"https://p3-sign.douyinpic.com/one.jpeg?sig=sample\"]}";
    private static final String PICTURES = "\"aweme_type\":2,\"image_count\":2,\"images\":[" + IMAGE +
        "," + IMAGE.replace("one", "two").replace("asset", "another") + "]";

    private static String html(String body) {
        return "<script>window._ROUTER_DATA = {\"loaderData\":{\"video_(id)/page\":{\"itemId\":\"" +
            ID + "\",\"videoInfoRes\":{\"item_list\":[{\"aweme_id\":\"123\"," + VIDEO + "}," +
            "{\"aweme_id\":\"" + ID + "\",\"author\":{\"uid\":\"71\",\"unique_id\":\"test\"}," +
            "\"create_time\":1700000100,\"desc\":\"Hello #one\"," + body + "}]}}}};</script>";
    }

    public static void main(String[] args) throws Exception {
        PublicLink v = link(DOUYIN, "https://www.iesdouyin.com/share/video/" + ID + "/?token=secret",
            BASE + "video/" + ID);
        PublicLink p = link(DOUYIN, BASE + "slides/" + ID, BASE + "note/" + ID);
        PublicLink alias = link(DOUYIN, "https://v.douyin.com/Ab_-123a/?utm_source=s", "https://v.douyin.com/Ab_-123a/");
        PublicRequest client = new PublicRequest(url -> new Response(url, 302, "", p.url + "/?tag=drop"));
        check(client.expand(alias).url.equals(p.url), "Short link expands to an exact post");
        Result video = DouyinResolver.parse(v, html(VIDEO));
        check(video.candidates.size() == 2 && video.candidates.get(0).url.contains("ratio=1080p") &&
            video.candidates.get(1).url.equals(MP4), "Highest advertised stream plus unlabelled fallback");
        check(video.profileName.equals("test") && video.publishTimeSeconds == 1700000100, "Metadata");
        Result photo = DouyinResolver.parse(p, html(PICTURES + "," + VIDEO));
        check(photo.photos.size() == 2 && photo.albumItems.size() == 2 && photo.candidates.isEmpty() &&
            photo.photos.get(1).urls.get(0).contains("two.jpeg") && photo.photos.get(0).width == 940,
            "Keep the original photos in order, ignore slideshow movies");
        PublicResolver.validate(v, photo, 2);
        rejects(() -> DouyinResolver.parse(v, html(VIDEO).replace("\"aweme_id\":\"" + ID, "\"aweme_id\":\"99")));
        rejects(() -> DouyinResolver.parse(v, html(VIDEO).replace("itemId\":\"7", "itemId\":\"6")));
        rejects(() -> DouyinResolver.parse(v, html("\"is_private\":true," + VIDEO)));
        rejects(() -> DouyinResolver.parse(p, html("\"aweme_type\":68," + VIDEO)));
        rejects(() -> DouyinResolver.parse(p, html(PICTURES.replace("count\":2", "count\":4"))));
        rejects(() -> DouyinResolver.parse(p, html(PICTURES.replace("douyinpic.com", "other.org"))));
        rejects(() -> DouyinResolver.parse(p, "<script>window._ROUTER_DATA={}</script>"));
        check(PublicLink.parse(BASE + "user/" + ID) == null, "No profile pages");
        System.out.println("DouyinResolverTest passed");
    }
}
