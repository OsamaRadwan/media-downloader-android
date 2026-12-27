package com.codex.mediadownloader;

import static com.codex.mediadownloader.PublicSourcesTest.*;
import static com.codex.mediadownloader.PublicSource.LIKEE;

public final class LikeeResolverTest {
    static final String URL = "https://likee.video/@author/video/7627102444256621106";
    static final String SHARE = "https://l.likee.video/v/abc123";
    static final String PAGE = "<link rel=\"canonical\" href=\"" + URL + "\">" +
        "<script>window.data = {\"post_id\":\"7627102444256621106\",\"likeeId\":\"author\"," +
        "\"poster_uid\":\"123\",\"share_uid\":\"99999\",\"share_nick\":\"someoneElse\"," +
        "\"uploadDate\":\"2026-04-10T12:12:51+0000\",\"video_url\":\"https://video.like.video/test.mp4\"," +
        "\"video_water_url\":\"https://video.like.video/other.mp4\",\"video_width\":1080,\"video_height\":1920," +
        "\"video_list\":[{\"videoUrl\":\"https://video.like.video/small.mp4\",\"width\":720,\"height\":1280}]}" +
        ";</script>";

    public static void main(String[] args) throws Exception {
        PublicLink full = link(LIKEE, URL + "?share=secret", URL);
        PublicLink alias = link(LIKEE, SHARE + "?share=secret", SHARE);
        int[] requests = {0};
        PublicRequest client = new PublicRequest(url -> {
            requests[0]++;
            return url.getHost().startsWith("l.") ? new Response(url, 307, "", "https://likee.video/v/abc123")
                : new Response(url, 200, PAGE, null);
        });
        StreamResolver.Result result = LikeeResolver.resolve(client.expand(alias), client);
        check(requests[0] == 2 && result.pageUrl.equals(URL) && result.publishTimeSeconds > 0,
            "Reuse the mobile share page and parse the time zone");
        check(result.profileName.equals("author") && result.accountId.equals("123"), "Use only the poster");
        check(result.candidates.size() == 1 && result.candidates.get(0).url.endsWith("/test.mp4"),
            "Largest matching original");
        check(DownloadRetry.url(SHARE, URL).equals(SHARE), "Use the accessible share page on retry");
        String replacement = "https://l.likee.video/v/newId1";
        check(DownloadRetry.retryUrl(SHARE, URL, full.id, replacement + "?share=discard").equals(replacement),
            "A newly resolved share can repair an expired short link for the recorded post");
        check(DownloadRetry.retryUrl(SHARE, URL, full.id, "https://pin.it/abcxyz").equals(SHARE) &&
            DownloadRetry.retryUrl(SHARE, URL, "", replacement).equals(SHARE),
            "A different provider or missing post ID cannot take over a retry");
        rejects(() -> LikeeResolver.parse(full, PAGE.replace("7627102444256621106", "7627102444256621107")));
        rejects(() -> LikeeResolver.parse(full, PAGE.replace("video.like.video", "video.other.test")));
        rejects(() -> new PublicRequest(url -> new Response(url, 307, "", "https://likee.video")).expand(alias));
        PublicRequest home = new PublicRequest(url -> new Response(url, 307, "", "https://likee.video"));
        try {
            LikeeResolver.resolve(full, home);
            throw new AssertionError("A redirect to the homepage is not this video");
        } catch (java.io.IOException expected) {
            check(expected.getMessage().contains("Copy link"), "Explain how to get the short link");
        }
        check(PublicLink.parse(URL.replace("/video/", "/profile/")) == null, "Reject generic profiles");
        System.out.println("LikeeResolverTest passed");
    }
}
