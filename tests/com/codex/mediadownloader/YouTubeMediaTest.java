package com.codex.mediadownloader;

import java.io.IOException;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

public final class YouTubeMediaTest {
    private static final String ID = "Aa-bb_CC123";
    private static final YouTubeLinks VIDEO = YouTubeLinks.parse(YouTubeLinks.ROOT + "/shorts/" + ID);
    private static final YouTubeLinks POST = YouTubeLinks.parse(
        YouTubeLinks.ROOT + "/post/UgkxAb23fGhIj098gA1234");
    private static final String CDN = "https://media.googlevideo.com/videoplayback?itag=";
    private static final String IMAGE = "https://yt3.ggpht.com/uniquePictureId_";

    public static void main(String[] args) throws Exception {
        video();
        images();
        documents();
        browse();
        System.out.println("YouTubeMediaTest passed");
    }

    private static void video() throws Exception {
        JSONObject top = videoFormat(401, 2160, 3840, 8000000);
        JSONObject small = videoFormat(137, 1080, 1920, 10000000);
        JSONObject original = audio(140, "ar.4", "Arabic original", false);
        JSONObject dub = audio(141, "en.3", "English dubbed", true).put("bitrate", 256000);
        JSONObject compressed = audio(142, "ar.4", "Arabic original", false).put("isDrc", true);
        JSONObject publicItem = player(small, dub, compressed, top, original);
        JSONObject details = publicItem.getJSONObject("videoDetails");
        details.put("author", "Creator / Test").put("title", "The sky #stars")
            .put("shortDescription", "Public caption #night").put("channelId", "UCabcdefghijklmnopqrstuv");
        StreamResolver.Result result = YouTubeVideo.parse(VIDEO, publicItem).result(0);
        check(result.candidates.size() == 1, "one requested transfer");
        StreamResolver.Candidate selected = result.candidates.get(0);
        check(selected.width == 2160 && selected.height == 3840 && selected.url.equals(CDN + "401") &&
            !selected.sourceSilent && selected.audioUrl.equals(CDN + "140"), "largest video and original audio");
        check(result.postText.hashtags.contains("#stars") && result.postText.hashtags.contains("#night") &&
            result.profileName.equals("Creator _ Test") && "youtube".equals(result.platform) &&
            result.accountId.equals("UCabcdefghijklmnopqrstuv") && result.videoId.equals(ID), "metadata");
        check(result.cookies.getCookieStore().getCookies().isEmpty(), "anonymous playback");
        JSONObject highFps = videoFormat(299, 1080, 1920, 1000000).put("fps", 60);
        List<StreamResolver.Candidate> choices =
            YouTubeVideo.parse(VIDEO, player(highFps, small, original)).result(0).candidates;
        check(choices.size() == 2 && choices.get(0).url.equals(CDN + "299") &&
            choices.get(1).url.equals(CDN + "137"), "same-size options ranked by frame rate");
        JSONObject vp9 = videoFormat(313, 2160, 3840, 14000000)
            .put("mimeType", "video/webm; codecs=\"vp9\"");
        choices = YouTubeVideo.parse(VIDEO, player(vp9, small, original)).result(0).candidates;
        check(choices.size() == 1 && choices.get(0).width == 2160 &&
            YouTubeVideo.WEBM_VP9.equals(choices.get(0).variant) &&
            choices.get(0).audioUrl.equals(CDN + "140"), "VP9 maximum preferred over smaller AVC");
        choices = YouTubeVideo.parse(VIDEO, player(vp9, top, original)).result(0).candidates;
        check(choices.size() == 2 && choices.get(0).url.equals(CDN + "401") &&
            choices.get(1).url.equals(CDN + "313"), "same-rate MP4 first, full-size WebM fallback");
        vp9.put("mimeType", "video/webm; codecs=\"vp09.02.51.10\"").put("fps", 60);
        check(YouTubeVideo.parse(VIDEO, player(top, vp9, original)).result(0).candidates.get(0).url
            .equals(CDN + "313"), "higher frame rate over container");
        reject(() -> YouTubeVideo.parse(VIDEO, player(vp9)), "WebM missing matching audio");
        reject(() -> YouTubeVideo.parse(VIDEO, player(vp9.put("mimeType", "video/webm; codecs=\"vp8\""),
            small, original)), "unsupported maximum cannot be replaced by smaller MP4");
        JSONObject mux = videoFormat(18, 720, 1280, 800000)
            .put("mimeType", "video/mp4; codecs=\"avc1.4200, mp4a.40.2\"");
        JSONObject muxed = player();
        muxed.getJSONObject("streamingData").put("formats", new JSONArray().put(mux));
        check(YouTubeVideo.parse(VIDEO, muxed).result(0).candidates.get(0).audioUrl.isEmpty(),
            "already combined stream");
        muxed.getJSONObject("streamingData").getJSONArray("adaptiveFormats").put(top);
        reject(() -> YouTubeVideo.parse(VIDEO, muxed), "no silent quality downgrade");
        reject(() -> YouTubeVideo.parse(VIDEO, player(top)), "missing audio");
        reject(() -> YouTubeVideo.parse(VIDEO, player(top, audio(140, "a", "Track A", false),
            audio(141, "b", "Track B", false))), "ambiguous audio");
        reject(() -> YouTubeVideo.parse(VIDEO, player(top, audio(140, "a", "Track A", true)
            .put("approxDurationMs", "2000"))), "short audio");
        reject(() -> YouTubeVideo.parse(VIDEO, player(top, original).put("playabilityStatus",
            new JSONObject().put("status", "LOGIN_REQUIRED"))), "restricted");
        try {
            YouTubeVideo.parse(VIDEO, player(top, original).put("playabilityStatus",
                new JSONObject().put("status", "LOGIN_REQUIRED")
                    .put("reason", "Please confirm you're not a bot. https://example.invalid/?token=secret")));
            throw new AssertionError("verification challenge accepted");
        } catch (IOException expected) {
            check(expected.getMessage().equals("YouTube requires viewer verification for this request"),
                "clear challenge category, no server text or private URL");
        }
        reject(() -> YouTubeVideo.parse(VIDEO, player(top, original).put("videoDetails",
            new JSONObject().put("videoId", ID).put("isPrivate", true))), "private");
        reject(() -> YouTubeVideo.parse(VIDEO, player(top, original).put("videoDetails",
            new JSONObject().put("videoId", "Another_ID1"))), "wrong video");
        reject(() -> YouTubeVideo.parse(VIDEO, player(top, original).put("videoDetails",
            new JSONObject().put("videoId", ID).put("isLive", true))), "live stream");
        reject(() -> YouTubeVideo.parse(VIDEO, player(videoFormat(99, 1080, 1920, 30000)
            .put("drmFamilies", new JSONArray().put("protected")), original)), "protected listing");
        reject(() -> YouTubeVideo.parse(VIDEO, player(videoFormat(99, 1080, 1920, 30000)
            .put("url", "https://media.googlevideo.com.evil.example/videoplayback?id=1"), original)),
            "invalid media host");
        publicItem.put("microformat", new JSONObject().put("playerMicroformatRenderer",
            new JSONObject().put("publishDate", "2026-01-01T00:00:00+00:00")));
        check(YouTubeResolver.publishedAt(publicItem, ID) == 1767225600L &&
            YouTubeResolver.publishedAt(publicItem, "other") == 0, "date scoped to exact video");
    }

    private static JSONObject videoFormat(int tag, int width, int height, int bitrate) throws Exception {
        return new JSONObject().put("url", CDN + tag).put("mimeType", "video/mp4; codecs=\"" +
            (tag == 401 ? "av01.0.12M.08" : "avc1.64") + "\"").put("width", width).put("height", height)
            .put("bitrate", bitrate).put("fps", 30).put("approxDurationMs", "50121");
    }

    private static JSONObject audio(int tag, String id, String name, boolean byDefault) throws Exception {
        return new JSONObject().put("url", CDN + tag).put("mimeType", "audio/mp4; codecs=\"mp4a.40.2\"")
            .put("bitrate", 128000).put("approxDurationMs", "50130").put("audioTrack",
                new JSONObject().put("id", id).put("displayName", name).put("audioIsDefault", byDefault));
    }

    private static JSONObject player(JSONObject... formats) throws Exception {
        JSONArray items = new JSONArray();
        for (JSONObject format : formats) items.put(format);
        return new JSONObject().put("playabilityStatus", new JSONObject().put("status", "OK"))
            .put("videoDetails", new JSONObject().put("videoId", ID))
            .put("streamingData", new JSONObject().put("adaptiveFormats", items));
    }

    private static void images() throws Exception {
        JSONObject image1 = photo("01"), image2 = photo("02");
        JSONObject single = thread(POST.id, image1);
        StreamResolver.Result r = YouTubePost.parse(POST, page(thread("neighbour", image2), single));
        check(r.isAlbum() && r.albumItems.size() == 1 && r.photos.get(0).urls.size() == 1 &&
            r.photos.get(0).urls.get(0).equals(IMAGE + "01=s0"), "single original without crop");
        check(r.postText.hashtags.equals("#Earth") && r.publishTimeSeconds == 0, "caption without date");
        JSONObject structured = new JSONObject().put("url", POST.url).put("image",
            new JSONArray().put(IMAGE + "01"));
        JSONObject details = new JSONObject().put("externalPostId", POST.id)
            .put("discussionForumPosting", structured);
        JSONObject published = new JSONObject().put("postDetails", details)
            .put("publishDate", "2026-01-01T00:00:00.71234+00:00");
        JSONObject annotated = page(single).put("microformat",
            new JSONObject().put("microformatDataRenderer", published));
        check(YouTubePost.parse(POST, annotated).publishTimeSeconds == 1767225600L,
            "structured post timestamp with fractional seconds");
        published.put("publishDate", "yesterday");
        check(YouTubePost.parse(POST, annotated).publishTimeSeconds == 0, "date is optional");
        details.put("externalPostId", "different");
        reject(() -> YouTubePost.parse(POST, annotated), "mismatched structured data");
        details.put("externalPostId", POST.id);
        structured.put("image", new JSONArray().put(IMAGE + "02"));
        reject(() -> YouTubePost.parse(POST, annotated), "wrong image at selected position");
        structured.put("image", new JSONArray().put(IMAGE + "01").put(IMAGE + "02"));
        reject(() -> YouTubePost.parse(POST, annotated), "unreported missing image");
        String firstId = r.photos.get(0).sourceId;
        JSONObject album = album(new JSONArray().put(image2).put(image1));
        List<StreamResolver.PhotoCandidate> ordered = YouTubePost.parse(POST, page(thread(POST.id, album))).photos;
        check(ordered.size() == 2 && ordered.get(0).index == 1 && ordered.get(1).index == 2 &&
            !firstId.equals(ordered.get(0).sourceId) && firstId.equals(ordered.get(1).sourceId),
            "stable image identities and source order");
        structured.put("image", new JSONArray().put(IMAGE + "02"));
        JSONObject coverOnly = page(thread(POST.id, album)).put("microformat", annotated.getJSONObject("microformat"));
        check(YouTubePost.parse(POST, coverOnly).photos.size() == 2, "partial metadata does not truncate album");
        structured.put("image", new JSONArray().put(IMAGE + "01"));
        reject(() -> YouTubePost.parse(POST, coverOnly), "partial metadata has conflicting cover");
        reject(() -> YouTubePost.parse(POST, page(thread("other", image1))), "wrong post");
        reject(() -> YouTubePost.parse(POST, page(single, single)), "ambiguous post");
        reject(() -> YouTubePost.parse(POST, page(thread(POST.id, new JSONObject().put("videoRenderer",
            image1)))), "video cover is not a photo");
        JSONObject incomplete = album(new JSONArray().put(image1).put(new JSONObject()));
        reject(() -> YouTubePost.parse(POST, page(thread(POST.id, incomplete))), "missing album member");
        album.getJSONObject("postMultiImageRenderer").put("imageCount", 6);
        reject(() -> YouTubePost.parse(POST, page(thread(POST.id, album))), "incomplete listing");
        JSONObject bad = photo("bad");
        JSONArray variants = bad.getJSONObject("backstageImageRenderer").getJSONObject("image")
            .getJSONArray("thumbnails");
        variants.getJSONObject(0).put("url", "https://yt3.ggpht.com.evil.example/fakePhoto=s800");
        reject(() -> YouTubePost.parse(POST, page(thread(POST.id, bad))), "untrusted image host");
    }

    private static void documents() throws Exception {
        JSONObject structured = new JSONObject().put("@type", "https://schema.org/DiscussionForumPosting")
            .put("url", POST.url).put("datePublished", "2026-01-01T00:00:00Z")
            .put("image", new JSONArray().put(IMAGE + "02").put(IMAGE + "01"));
        String ld = "<script type='application/ld+json'>" + structured + "</script>";
        StreamResolver.Result fallback = YouTubeResolver.postDocument(POST, ld);
        check(fallback.photos.size() == 2 && fallback.publishTimeSeconds == 1767225600L &&
            fallback.photos.get(0).urls.get(0).equals(IMAGE + "02=s0"), "exact structured original order");
        reject(() -> YouTubeResolver.postDocument(POST, ld + ld), "two structured posts");
        reject(() -> YouTubeResolver.postDocument(POST, ld.replace(POST.id, POST.id + "1")), "different URL");
        reject(() -> YouTubeResolver.postDocument(POST, ld.replace("DiscussionForumPosting", "VideoObject")),
            "linked video thumbnails");
        reject(() -> YouTubeResolver.postDocument(POST, ld.replace("yt3.ggpht.com", "untrusted.invalid")),
            "untrusted structured image");
        String exact = "<script>window['ytInitialData'] = " + page(thread(POST.id, photo("01"))) + ";</script>";
        check(YouTubeResolver.postDocument(POST, exact).photos.size() == 1, "window assignment");
        reject(() -> YouTubeResolver.postDocument(POST, exact.replace(POST.id, "different") + ld),
            "fallback cannot hide an identity mismatch");
    }

    private static void browse() throws Exception {
        JSONObject web = new JSONObject().put("url", "/post/" + POST.id)
            .put("apiUrl", "/youtubei/v1/browse");
        JSONObject details = new JSONObject().put("browseId", "FEpost_detail").put("params", "abc-09_==")
            .put("tracking", "drop");
        JSONObject navigation = new JSONObject().put("endpoint", new JSONObject()
            .put("commandMetadata", new JSONObject().put("webCommandMetadata", web))
            .put("browseEndpoint", details));
        JSONObject body = YouTubeResolver.browseRequest(POST, navigation);
        check(body.length() == 2 && "FEpost_detail".equals(body.getString("browseId")) &&
            "abc-09_==".equals(body.getString("params")), "only exact navigation parameters");
        reject(() -> YouTubeResolver.browseRequest(VIDEO, navigation), "no video browse");
        web.put("url", POST.url + "1");
        reject(() -> YouTubeResolver.browseRequest(POST, navigation), "wrong navigation target");
        web.put("url", POST.url).put("apiUrl", "https://other.invalid/youtubei/v1/browse");
        reject(() -> YouTubeResolver.browseRequest(POST, navigation), "untrusted endpoint");
        web.put("apiUrl", "/youtubei/v1/browse");
        details.put("browseId", "FEhome");
        reject(() -> YouTubeResolver.browseRequest(POST, navigation), "home feed cannot replace a post");
        details.put("browseId", "FEpost_detail").put("params", "");
        reject(() -> YouTubeResolver.browseRequest(POST, navigation), "missing navigation data");
    }

    private static JSONObject photo(String key) throws Exception {
        JSONObject data = new JSONObject().put("url", IMAGE + key + "=s1080-c-fcrop64=1,abcd-rw-nd-v1")
            .put("width", 1080).put("height", 1080);
        return new JSONObject().put("backstageImageRenderer", new JSONObject()
            .put("image", new JSONObject().put("thumbnails", new JSONArray().put(data))));
    }

    private static JSONObject album(JSONArray images) throws Exception {
        return new JSONObject().put("postMultiImageRenderer", new JSONObject().put("images", images));
    }

    private static JSONObject thread(String id, JSONObject attachment) throws Exception {
        JSONObject content = new JSONObject().put("postId", id).put("contentText", new JSONObject()
            .put("runs", new JSONArray().put(new JSONObject().put("text", "Our "))
                .put(new JSONObject().put("text", "#Earth")))).put("backstageAttachment", attachment);
        return new JSONObject().put("backstagePostThreadRenderer", new JSONObject().put("post",
            new JSONObject().put("backstagePostRenderer", content)));
    }

    private static JSONObject page(JSONObject... threads) throws Exception {
        JSONArray items = new JSONArray();
        for (JSONObject thread : threads) items.put(thread);
        return new JSONObject().put("contents", new JSONObject().put("tabs", items));
    }

    private interface Action { void run() throws Exception; }

    private static void reject(Action action, String reason) throws Exception {
        try { action.run(); }
        catch (IOException expected) { return; }
        throw new AssertionError(reason);
    }

    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }
}
