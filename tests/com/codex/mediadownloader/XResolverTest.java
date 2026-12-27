package com.codex.mediadownloader;

import org.json.JSONObject;
import static com.codex.mediadownloader.PublicSourcesTest.*;
import static com.codex.mediadownloader.PublicSource.X;
import static com.codex.mediadownloader.StreamResolver.*;

public final class XResolverTest {
    private static final String ID = "1816862466816496101";
    private static final String POST = "https://x.com/sample/status/" + ID;
    private static final String PHOTO = "{\"type\":\"photo\",\"media_url_https\":\"https://pbs.twimg.com/media/ABC-d.png\"," +
        "\"original_info\":{\"width\":1024,\"height\":800}}";
    private static final String VIDEO = "{\"type\":\"video\",\"original_info\":{\"width\":720,\"height\":405}," +
        "\"video_info\":{\"variants\":[{\"url\":\"https://video.twimg.com/i/640x360/low.mp4\"," +
        "\"content_type\":\"video/mp4\",\"bitrate\":991000},{\"url\":\"https://video.twimg.com/i/1920x1080/hi.mp4\"," +
        "\"content_type\":\"video/mp4\",\"bitrate\":882000}]}}";
    private static final String GIF = "{\"type\":\"animated_gif\",\"original_info\":{\"width\":600,\"height\":342}," +
        "\"video_info\":{\"variants\":[{\"url\":\"https://video.twimg.com/tweet_video/repeat.mp4\"," +
        "\"content_type\":\"video/mp4\",\"bitrate\":0}]}}";

    private static JSONObject status(String media) throws Exception {
        return new JSONObject("{\"id_str\":\"" + ID + "\",\"text\":\"Caption #art\", \"created_at\":\"2024-08-18T15:32:11Z\"," +
            "\"user\":{\"id_str\":\"12345\",\"screen_name\":\"sample\"},\"mediaDetails\":[" + media + "]," +
            "\"quoted_tweet\":{\"mediaDetails\":[" + VIDEO + "]}}");
    }

    public static void main(String[] args) throws Exception {
        check(XResolver.widgetParameter(ID).equals("4ejuaycvp6") &&
            XResolver.widgetParameter("1334972891864055813").equals("38hxvkoqte5"), "Browser widget parameters");
        PublicLink post = link(X, POST.replace("x.com", "mobile.twitter.com") + "/photo/1?s=123&t=discard", POST);
        link(X, "https://twitter.com/i/web/status/" + ID + "/video/1", "https://x.com/i/status/" + ID);
        Result set = XResolver.parse(post, status(PHOTO + "," + GIF + "," + VIDEO));
        check(set.albumItems.size() == 3 && set.albumItems.get(0).photo.urls.get(0)
            .equals("https://pbs.twimg.com/media/ABC-d?format=png&name=orig"), "Ordered original photos");
        check(XResolver.ANIMATION.equals(set.albumItems.get(1).video.get(0).variant) &&
            set.albumItems.get(1).video.get(0).sourceSilent &&
            set.albumItems.get(1).video.get(0).height == 342, "Silent animation");
        Candidate highest = set.albumItems.get(2).video.get(0);
        check(!highest.sourceSilent && highest.height == 1080 && highest.width == 1920, "MP4 resolution beats poster and bitrate");
        check(XResolver.parse(post, status(PHOTO.replace(".png", "?format=png&name=small"))).photos.get(0)
            .urls.get(0).endsWith("format=png&name=orig"), "Modern media link");
        rejects(() -> XResolver.parse(post, status("")));
        rejects(() -> XResolver.parse(post, status(VIDEO).put("id_str", "11111111111")));
        rejects(() -> XResolver.parse(post, status(VIDEO.replace("video.twimg.com", "video.example.org"))));
        rejects(() -> XResolver.parse(post, status(PHOTO.replace("pbs.twimg.com", "127.0.0.1"))));
        rejects(() -> XResolver.parse(post, status(GIF.replace("video/mp4", "application/x-mpegURL"))));
        check(PublicLink.parse(POST.replace("status", "lists")) == null && PublicLink.parse("https://x.com/home") == null,
            "Exclude unrelated X screens");
        System.out.println("XResolverTest passed");
    }
}
