package com.codex.mediadownloader;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPOutputStream;
import org.json.JSONArray;
import org.json.JSONObject;
import static com.codex.mediadownloader.StreamResolver.*;

public final class BrowserFallbackTest {
    static final String POST = "https://www.threads.com/@fixture/post/DQEmdfkkSNE";
    static final String VIDEO = "https://video.xx.fbcdn.net/cloud/primary.mp4";
    static final String PHOTO = "https://static.cdninstagram.com/cloud/full.png";
    static final String SMALL = "https://video.xx.fbcdn.net/cloud/low.mp4";
    private static final String OTHER = POST.replace("DQE", "BQM");
    private static final String HEAD = "<head><link rel='canonical' href='" + POST + "'></head>";
    private static final String ARTICLE = "<article data-post-id='DQEmdfkkSNE'>";
    private static final String AGENT = "BrowserFixture/12";
    private static int checks;

    private static void check(boolean match, String msg) {
        if (!match) throw new AssertionError(msg);
        checks++;
    }

    private interface Throwing { void run() throws Exception; }
    private static void reject(Throwing request, String msg) throws Exception {
        try { request.run(); throw new AssertionError(msg); }
        catch (IOException expected) { checks++; }
    }

    static String meta(String page, String src, int w, int h) {
        return "<html><head><meta property='og:url' content='" + page + "?xmt=discard'>" +
            "<meta property='og:title' content='Browser test'>" +
            "<meta property='og:description' content='Selected post #fixture'>" +
            "<meta property='og:video:secure_url' content='" + src + "'>" +
            "<meta property='og:video:width' content='" + w + "'>" +
            "<meta property='og:video:height' content='" + h + "'>" +
            "<meta property='og:image' content='" + PHOTO + "'></head><body></body></html>";
    }

    static String pictures(String page) {
        return "<script type='application/ld+json'>{\"@type\":\"SocialMediaPosting\",\"url\":\"" + page +
            "\",\"numberOfItems\":2,\"associatedMedia\":[" +
            "{\"@type\":\"ImageObject\",\"position\":1,\"contentUrl\":\"" + PHOTO +
            "\",\"width\":900,\"height\":600}," +
            "{\"@type\":\"ImageObject\",\"position\":2,\"contentUrl\":\"" +
            PHOTO.replace("full.", "second.") + "\",\"width\":880,\"height\":990}]}</script>";
    }

    private static class Response extends HttpURLConnection {
        final byte[] data;
        int status = 200;
        String location, encoding;
        String type = "text/html; charset=utf-8";
        boolean closed;
        Response(URL url, String text) {
            super(url);
            data = text.getBytes(StandardCharsets.UTF_8);
        }
        @Override public String getHeaderField(String name) {
            return name.equalsIgnoreCase("Location") ? location : null;
        }
        @Override public String getContentType() { return type; }
        @Override public String getContentEncoding() { return encoding; }
        @Override public long getContentLengthLong() { return -1; }
        @Override public int getResponseCode() { return status; }
        @Override public InputStream getInputStream() throws IOException {
            if (encoding == null) return new ByteArrayInputStream(data);
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            try (GZIPOutputStream zip = new GZIPOutputStream(buf)) { zip.write(data); }
            return new ByteArrayInputStream(buf.toByteArray());
        }
        @Override public void connect() { }
        @Override public void disconnect() { closed = true; }
        @Override public boolean usingProxy() { return false; }
    }

    private static void documentTests() throws Exception {
        BrowserPost selected = BrowserPost.from(POST + "?xmt=secret");
        check(selected.url.equals(POST), "Clean document");
        Result item = BrowserDocument.read(selected, meta(POST, VIDEO + "?a=1&amp;b=2", 1920, 1080), 1);
        check(item.candidates.size() == 1 && item.candidates.get(0).url.equals(VIDEO + "?a=1&b=2") &&
            item.candidates.get(0).width == 1920 && "#fixture".equals(item.postText.hashtags) &&
            item.cookies.getCookieStore().getCookies().isEmpty() && POST.equals(item.pageUrl), "Video and metadata");
        String options = "<video muted poster='" + PHOTO + "'><source src='" + SMALL +
            "' width='640' height='360'><source src='" + VIDEO + "' width='1920' height='1080'></video>";
        String nested = "<article data-post-id='wrong'><video src='" + SMALL + "'></video></article>";
        item = BrowserDocument.read(selected, HEAD + nested + ARTICLE + nested + options + "</article>", 0);
        check(item.candidates.size() == 1 && item.candidates.get(0).url.equals(VIDEO) &&
            !item.candidates.get(0).sourceSilent, "Highest option in selected article only");
        item = BrowserDocument.read(selected, pictures(POST), 2);
        check(item.photos.size() == 2 && item.photos.get(1).index == 2 && item.photos.get(0).width == 900 &&
            item.photos.get(1).height == 990 && !item.photos.get(1).sourceId.equals(item.photos.get(0).sourceId),
            "Complete original images in order");
        item = BrowserDocument.read(selected, ARTICLE + options +
            "<img itemprop='contentUrl' src='" + PHOTO + "' width='900' height='600'></article>", 2);
        check(item.albumItems.size() == 2 && item.albumItems.get(0).video != null &&
            item.albumItems.get(1).photo.index == 2, "Mixed ordered items");
        for (String invalid : new String[]{meta(OTHER, VIDEO, 1, 2), meta(POST, "blob:https://no", 1, 2),
                meta(POST, VIDEO.replace(".mp4", ".m3u8"), 1, 2),
                meta(POST, VIDEO.replace("fbcdn.net", "fbcdn.net.fake"), 1, 2),
                meta(POST, VIDEO.replace("https://", "https://user@"), 1, 2),
                meta(POST, PHOTO, 1, 2), HEAD + nested, HEAD + options, HEAD + "<img src='" + PHOTO + "'>",
                "<script>" + meta(POST, VIDEO, 1, 2) + "</script>", "<!--" + meta(POST, VIDEO, 1, 2) + "-->",
                ARTICLE + options + "</article>" + ARTICLE + options + "</article>",
                pictures(POST).replace("\"position\":2", "\"position\":1"),
                pictures(POST).replace("second.png", "full.png"),
                pictures(POST).replace("ImageObject", "Person"),
                pictures(POST).replace("\"numberOfItems\":2", "\"numberOfItems\":3"),
                pictures(POST).replace("associatedMedia", "thumbnailUrl"),
                pictures(POST).replace("\"width\":880", "\"width\":0"),
                pictures(POST).replace("\"position\":2", "\"isAccessibleForFree\":false"),
                pictures(POST).replace("\"numberOfItems\":2", "\"requiresSubscription\":true"),
                pictures(POST).replace("\"position\":2", "\"mainEntityOfPage\":{\"@id\":\"" + OTHER + "\"}"),
                pictures(POST).replace("\"position\":1", "\"url\":\"" + OTHER + "\""),
                meta(POST, VIDEO, 1, 2).replace("<head>", "<head><link rel='canonical' href='" + OTHER + "'>")})
            reject(() -> BrowserDocument.read(selected, invalid, 0), "Do not accept " + invalid.substring(0, 12));
        reject(() -> BrowserDocument.read(selected, meta(POST, VIDEO, 1, 2), 2), "Missing album");
        reject(() -> BrowserPost.from("https://www.reddit.com/r/test/comments/abcd12/name/zyx987/"),
            "Never use the parent for a comment");
        reject(() -> BrowserPost.from("https://www.instagram.com/stories/user/1234567890123456/"), "No Stories");
        reject(() -> BrowserPost.from("https://www.threads.com/accounts/login"), "No sign in");
    }

    private static void requestTests() throws Exception {
        BrowserPost selected = BrowserPost.from(POST);
        List<Response> log = new ArrayList<>();
        BrowserPageRequest page = BrowserPageRequest.load(selected, AGENT, url -> {
            Response response = new Response(url, "café");
            response.encoding = "gzip";
            log.add(response);
            return response;
        });
        Response call = log.get(0);
        check(call.closed && !call.getInstanceFollowRedirects() && !call.getUseCaches() &&
            page.html.equals("café") && "GET".equals(call.getRequestMethod()) &&
            AGENT.equals(call.getRequestProperty("User-Agent")) &&
            call.getRequestProperty("Accept").startsWith("text/html") &&
            call.getRequestProperty("Range") == null && call.getRequestProperty("Cookie") == null &&
            call.getRequestProperty("Authorization") == null && call.getRequestProperty("Referer") == null,
            "One anonymous document GET");
        for (String location : new String[]{OTHER, "https://example.org/redirect", POST, "http://localhost/",
                "https://www.reddit.com/comments/aaaaaa/"}) {
            log.clear();
            reject(() -> BrowserPageRequest.load(selected, AGENT, url -> {
                Response redirect = new Response(url, "");
                redirect.status = 302; redirect.location = location;
                log.add(redirect); return redirect;
            }), "Unexpected redirect");
            check(log.size() == 1 && log.get(0).closed, "Unsafe or looping redirect rejected before connecting");
        }
        reject(() -> BrowserPageRequest.load(selected, AGENT, url -> {
            Response wrong = new Response(url, "");
            wrong.type = "video/mp4"; return wrong;
        }), "No unsolicited second stream");
        reject(() -> BrowserPageRequest.load(selected, AGENT, url -> {
            Response large = new Response(url, new String(new char[BrowserPageRequest.MAX_BYTES + 1]));
            large.encoding = "gzip"; return large;
        }), "Cap after decompression");
        BrowserPost alias = BrowserPost.from("https://www.reddit.com/r/fixture/s/AbCd12345");
        BrowserPageRequest resolved = BrowserPageRequest.load(alias, AGENT, url -> {
            Response response = new Response(url, "");
            if (url.getPath().contains("/s/")) {
                response.status = 302; response.location = "/r/fixture/comments/abcd12/test/?ref=secret";
            }
            check(url.getQuery() == null, "Do not send a referral");
            return response;
        });
        check(resolved.post.id.equals("abcd12") && resolved.post.url.contains("/comments/"), "Same provider redirect");
        reject(() -> alias.redirect("/r/fixture/comments/abcd12/test/xy1234"), "No comment to parent substitution");
    }

    private static void providerTests() throws Exception {
        BrowserPost selected = BrowserPost.from(POST);
        String json = "<script type='application/json'>{\"wrapper\":[{\"code\":\"DQEmdfkkSNE\"," +
            "\"media_type\":2,\"video_versions\":[{\"width\":640,\"height\":360,\"url\":\"" + SMALL +
            "\"},{\"width\":1920,\"height\":1080,\"url\":\"" + VIDEO + "\"}]}]}</script>";
        Result threads = BrowserDocument.read(selected, json, 0);
        check(threads.candidates.size() == 1 && threads.candidates.get(0).width == 1920 &&
            threads.candidates.get(0).url.equals(VIDEO), "Use exact Threads record in public HTML");
        String photoData = "{\"code\":\"DQEmdfkkSNE\",\"media_type\":1,\"image_versions2\":{\"candidates\":[" +
            "{\"width\":30,\"height\":35,\"url\":\"" + PHOTO.replace("full", "tile") + "\"}," +
            "{\"width\":4096,\"height\":3072,\"url\":\"https://elsewhere.invalid/wrong.png\"}," +
            "{\"width\":1536,\"height\":2048,\"url\":\"" + PHOTO + "\"}]}}";
        String open = "<script type='application/json'>{\"wrapper\":[";
        String end = "]}</script>";
        Result full = BrowserDocument.read(selected, open + photoData + end, 0);
        check(full.photos.size() == 1 && full.photos.get(0).urls.size() == 1 &&
            full.photos.get(0).urls.get(0).equals(PHOTO) && full.photos.get(0).width == 1536 &&
            full.photos.get(0).height == 2048, "A cropped thumbnail must not establish the aspect");
        reject(() -> BrowserDocument.read(selected, open + photoData + "," + photoData + end, 0),
            "Two matches in one script");
        reject(() -> BrowserDocument.read(selected, open + photoData.replace("\"media_type\":1",
            "\"media_type\":1,\"original_width\":3000,\"original_height\":2000") + end, 1),
            "A known original aspect must remain authoritative");
        reject(() -> BrowserDocument.read(selected, json.replace("DQE", "XYZ"), 0), "Unrelated JSON record");
        reject(() -> BrowserDocument.read(selected, json + json, 1), "Competing records");
        reject(() -> BrowserDocument.read(selected, json.replace("\"media_type\":2",
            "\"user\":{\"username\":\"elsewhere\"},\"media_type\":2"), 1), "Account changed");
        reject(() -> BrowserDocument.read(selected, json.replace("\"media_type\":2",
            "\"user\":{\"is_private\":true},\"media_type\":2") + meta(POST, VIDEO, 0, 0), 1),
            "A preview cannot override a restricted post");
        BrowserPost reddit = BrowserPost.from("https://www.reddit.com/r/sample/comments/abc123/test/");
        String tag = "<shreddit-post id='t3_abc123' post-type='image' author='tester' " +
            "permalink='/r/sample/comments/abc123/test/' content-href='https://i.redd.it/photoabcdef.png'>";
        Result photo = BrowserDocument.read(reddit, tag.replace("t3_abc123","t3_xyz987") + tag, 1);
        check(photo.photos.size() == 1 && photo.photos.get(0).urls.get(0).endsWith("photoabcdef.png"),
            "Exact Reddit card and original");
        reject(() -> BrowserDocument.read(reddit, tag.replace("/abc123/", "/xyz987/"), 1), "Conflicting card");
        reject(() -> BrowserDocument.read(reddit, tag + tag, 1), "Multiple cards");
        reject(() -> BrowserDocument.read(reddit, tag.replace("i.redd.it", "external-preview.redd.it"), 1),
            "Opaque external image");
        check(BrowserPost.from("https://vt.tiktok.com/ZSc123456/?a=discard")
            .redirect("https://www.tiktok.com/@name/video/7323245253265234987").id.equals("7323245253265234987"),
            "Short TikTok link must resolve to the platform");
        check(BrowserPost.from("https://xhslink.com/o/abcdef123?a=discard").url.equals("https://xhslink.com/o/abcdef123"),
            "Clean RedNote link");
        reject(() -> BrowserPost.from("https://evil.tiktok.com/ZSc123456/"), "Unrecognized short host");
        Result first = BrowserDocument.read(selected, pictures(POST), 2);
        Result changed = BrowserDocument.read(selected, pictures(POST).replace(".png", ".png?v=2"), 2);
        Result fresh = BrowserReplacements.forFailedTransfer(first, changed);
        check(fresh.albumItems.size() == 2 && fresh.photos.get(0).urls.get(0).endsWith("full.png?v=2") &&
            first.albumItems.get(1).sourceId.equals(fresh.albumItems.get(1).sourceId), "New signed album sources");
        reject(() -> BrowserReplacements.forFailedTransfer(first, first), "Exhausted album not replayed");
        reject(() -> BrowserReplacements.forFailedTransfer(first,
            BrowserDocument.read(selected, pictures(POST).replace("full.png", "unknown.png"), 2)), "Moved photo");
        reject(() -> BrowserReplacements.forFailedTransfer(first,
            BrowserDocument.read(selected, pictures(POST).replace("900", "450"), 2)), "No smaller photo");
    }

    private static void sources() throws Exception {
        String[][] examples = {
            {"tiktok", "https://www.tiktok.com/@test/video/7312345678901234567", "https://v.tiktokcdn.com/c.mp4"},
            {"instagram", "https://www.instagram.com/reel/DQEmdfkkSNE/", VIDEO},
            {"rednote", "https://www.rednote.com/discovery/item/600000000000000000000001", "https://sns.xhscdn.com/c.mp4"},
            {"facebook", "https://www.facebook.com/reel/123456789123456", VIDEO},
            {"youtube", "https://www.youtube.com/shorts/AbcdEFGHijk", "https://media.googlevideo.com/videoplayback?itag=22"},
            {"kwai", "https://www.kwai.com/@sample/video/5217007328706437239", "https://v.kwai.net/clip.mp4"},
            {"likee", "https://likee.video/@author/video/7627102444256621106", "https://video.like.video/test.mp4"},
            {"pinterest", "https://www.pinterest.com/pin/310000000123456789/", "https://v1.pinimg.com/videos/main.mp4"},
            {"threads", POST, VIDEO},
            {"x", "https://x.com/sample/status/1200000000123456789", "https://video.twimg.com/ext/main.mp4"},
            {"douyin", "https://www.douyin.com/video/7100000000123456789", "https://v.douyinvod.com/video.mp4"},
            {"weibo", "https://m.weibo.cn/detail/5300000123456789", "https://clip.weibocdn.com/main.mp4"},
            {"reddit", "https://www.reddit.com/comments/abc123/", "https://v.redd.it/source12/stream.mp4"},
            {"snapchat", "https://www.snapchat.com/spotlight/W7_OfflineMediaItem_123456789", "https://bolt-gcdn.sc-cdn.net/video.mp4"},
            {"ninegag", "https://9gag.com/gag/abc1234", "https://img-9gag-fun.9cache.com/photo/abc1234_460sv.mp4"}
        };
        for (String[] row : examples) {
            BrowserPost target = BrowserPost.from(row[1]);
            Result resolved = BrowserDocument.read(target, meta(row[1], row[2], 1280, 720), 1);
            check(row[0].equals(resolved.platform) && row[2].equals(resolved.candidates.get(0).url),
                "Constrained public video for " + row[0]);
            if ("tiktok".equals(row[0]) || "threads".equals(row[0])) {
                boolean tiktok="tiktok".equals(row[0]);
                String play=row[2]+"?copy=2";
                String html="<article data-post-id='"+target.id+"'><video src='"+row[2]+"' width='1280' height='720'>"+
                    "<source data-watermarked='true' src='"+row[2]+"'>"+
                    "<source width='960' height='540' src='"+play+"'></video></article>";
                String schema="<script type='application/ld+json'>{\"@type\":\"VideoObject\",\"url\":\""+row[1]+
                    "\",\"contentUrl\":\""+row[2]+"\",\"watermarked\":true,\"width\":1280,\"height\":720,"+
                    "\"encoding\":[{\"contentUrl\":\""+play+"\",\"width\":960,\"height\":540}]}</script>";
                for (String doc:new String[]{html,schema}) {
                    Result parsed=BrowserDocument.read(target,doc,1);
                    check(parsed.candidates.size()==(tiktok?2:1) &&
                        parsed.candidates.get(0).url.equals(tiktok?play:row[2]) &&
                        (!tiktok || TikTokVideoPolicy.reserve(parsed.candidates.get(1).variant)),
                        "HTML and schema mark only TikTok exports and preserve clean playback for "+row[0]);
                }
            }
            String clean = SourcePostUrl.forResolved(resolved.platform, resolved.profileName, resolved.videoId, resolved.pageUrl);
            check(target.matches(clean), "Clean source attribution for " + row[0]);
            reject(() -> BrowserDocument.read(target, meta(row[1], "https://unexpected.invalid/v.mp4", 640, 480), 0),
                "Unrelated recipient for " + row[0]);
        }
        String did = "did:plc:abcdefghijklmnopqrstuvwx";
        String page = "https://bsky.app/profile/" + did + "/post/3n4purciuxk24";
        String first = BlueskyBlob.url(did, "bafkreibm6jg3ux5qumhcn2b3flc3tyu6dmlb4xa7u5bf44yegnrjhc4yeq");
        String second = BlueskyBlob.url(did, "bafkreignfq7wxqtstmmdjevoaw5jhknlnzx2a2vbka7bk2cmzfbupsknzi");
        String album = pictures(page).replace(PHOTO, first).replace(PHOTO.replace("full.", "second."), second);
        BrowserPost sky = BrowserPost.from(page);
        Result result = BrowserDocument.read(sky, album, 2);
        check("bluesky".equals(result.platform) && result.photos.size() == 2 &&
            !result.photos.get(0).sourceId.equals(result.photos.get(1).sourceId), "Distinct blobs on one endpoint");
        reject(() -> BrowserDocument.read(sky, album.replace(first, first.replace("abcde", "edcba")), 2),
            "Do not take media from another account");
    }

    private static String instagramScript(JSONObject data) {
        return "<script type='application/json' data-sjs>" + data + "</script>";
    }

    private static void instagramRecovery() throws Exception {
        String code = "DfkkknjD6vm";
        String id = "4027504812815789030";
        String clean = "https://www.instagram.com/p/" + code + "/";
        String link = clean + "?img_index=3&igsh=discard";
        BrowserPost page = BrowserPost.from(link);
        DownloadStore.Entry job = new DownloadStore.Entry(12);
        job.shareUrl = link;
        job.mediaType = "album";
        job.expectedMediaCount = 3;
        job.state = "resolving";
        JSONObject post = new JSONObject().put("pk", id).put("code", code).put("media_type", 8)
            .put("carousel_media_count", 3).put("user", new JSONObject().put("pk", "88"));
        JSONArray images = new JSONArray(), edges = new JSONArray();
        for (int i = 1; i <= 3; i++) {
            String child = Long.toString(Long.parseLong(id) + i);
            String original = PHOTO.replace("full.", "full" + i + ".");
            images.put(new JSONObject().put("pk", child).put("media_type", 1)
                .put("original_width", 1440).put("original_height", 1800)
                .put("image_versions2", new JSONObject().put("candidates", new JSONArray().put(
                    new JSONObject().put("width", 360).put("height", 450).put("url", original.replace("full", "preview"))).put(
                    new JSONObject().put("width", 1440).put("height", 1800).put("url", original)))));
            edges.put(new JSONObject().put("node", new JSONObject().put("id", child).put("display_url", original)
                .put("dimensions", new JSONObject().put("width", 1440).put("height", 1800))));
        }
        post.put("carousel_media", images);
        JSONObject sidecar = new JSONObject().put("shortcode", code).put("id", id)
            .put("edge_sidecar_to_children", new JSONObject().put("count", 3).put("edges", edges));
        JSONObject old = new JSONObject().put("gql_data", new JSONObject().put("shortcode_media", sidecar));
        String current = instagramScript(new JSONObject().put("xig_polaris_media",
            new JSONObject().put("if_not_gated_logged_out", post)));
        // A real Instagram album supplied /p/code/ and /creator/p/code/ together.
        String canonical = "<link rel='canonical' href='" + clean + "'>";
        String ownerUrl = clean.replace("/p/", "/test.author/p/");
        String social = "<meta property='og:url' content='" + ownerUrl + "'>";
        JSONObject byAuthor = new JSONObject(post.toString());
        byAuthor.getJSONObject("user").put("username", "Test.Author");
        String namedPost = instagramScript(new JSONObject().put("xig_polaris_media",
            new JSONObject().put("if_not_gated_logged_out", byAuthor)));
        check(!page.matches(ownerUrl), "A metadata alias must never be a navigation target");
        for (String headers : new String[]{canonical + social, social + canonical}) {
            Result verified = BrowserDocument.read(page, "<head>" + headers + "</head>" + namedPost, 3);
            check(verified.videoId.equals(id) && verified.pageUrl.equals(clean) && verified.albumItems.size() == 3,
                "Author and canonical permalink describe one complete album");
            for (int i = 0; i < 3; i++) {
                check(verified.albumItems.get(i).sourceId.equals(images.getJSONObject(i).getString("pk")) &&
                    verified.photos.get(i).width == 1440 && verified.photos.get(i).height == 1800 &&
                    verified.photos.get(i).urls.get(0).endsWith("full" + (i + 1) + ".png"),
                    "Metadata alias keeps exact original and slide order");
            }
        }
        for (String bad : new String[]{social + namedPost, canonical + social + current,
                canonical + social.replace("test.author", "other.author") + namedPost,
                canonical + social + social.replace("test.author", "other") + namedPost,
                canonical + social.replace(code, "otherCode") + namedPost,
                canonical.replace(code, "otherCode") + social + namedPost,
                canonical + social.replace("instagram.com", "instagram.com.invalid") + namedPost,
                canonical + social.replace("https:", "http:") + namedPost,
                canonical + social.replace("/p/", "/stories/") + namedPost,
                canonical + social.replace(ownerUrl, ownerUrl + "?next=elsewhere") + namedPost,
                canonical + social + namedPost.replace("full2.png", "full1.png")}) {
            reject(() -> BrowserDocument.read(page, bad, 3), "Do not infer an album from a social URL alone");
        }
        String shortList = instagramScript(new JSONObject(post.toString()).put("carousel_media",
            new JSONArray().put(images.get(0)).put(images.get(1))));
        String gate = instagramScript(new JSONObject().put("pk", id).put("code", code)
            .put("gating_ruling", new JSONObject().put("gating_type", 3)));
        for (String html : new String[]{current, shortList + current, instagramScript(old),
                instagramScript(new JSONObject().put("contextJSON", old.toString())),
                "<script>window.__additionalDataLoaded('/p/" + code + "/'," + old + ");</script>"}) {
            int[] requests = {0};
            ArrayList<String> events = new ArrayList<>();
            Result recovered = BrowserFallback.recover(link, job, null, (name, msg) -> events.add(msg),
                new InstagramResolver.AlbumUnavailable(3), p -> BrowserPageRequest.load(p, AGENT, url -> {
                    check(++requests[0] == 1 && url.toString().equals(clean), "One clean browser request");
                    Response response = new Response(url, html);
                    response.encoding = "gzip";
                    return response;
                }));
            check(recovered.albumItems.size() == 3 && recovered.photos.size() == 3 &&
                recovered.videoId.equals(id) && recovered.pageUrl.equals(clean) &&
                recovered.cookies.getCookieStore().getCookies().isEmpty() &&
                events.toString().contains("result=matched") && !events.toString().contains("discard"),
                "Restored exact public album from signed-out browser document");
            for (int i = 0; i < 3; i++) {
                PhotoCandidate photo = recovered.photos.get(i);
                check(photo.index == i + 1 && photo.width == 1440 && photo.height == 1800 &&
                    photo.urls.get(0).endsWith("full" + (i + 1) + ".png") &&
                    recovered.albumItems.get(i).sourceId.equals(images.getJSONObject(i).getString("pk")),
                    "First choice, size and child identity stay together");
            }
        }
        for (String bad : new String[]{shortList, current.replace(code, "anotherCode"), current.replace(id, "123"),
                current.replace("full2.png", "full1.png"), current.replace("static.cdninstagram.com", "example.org"),
                current + current, current + gate, "<template>" + current + "</template>",
                instagramScript(new JSONObject(post.toString()).put("is_private", true)),
                "<link rel='canonical' href='" + clean.replace(code, "otherCode") + "'>" + current}) {
            reject(() -> BrowserDocument.read(page, bad, 3), "No partial, gated or mismatched album");
        }
        int[] redirects = {0};
        ArrayList<String> events = new ArrayList<>();
        InstagramResolver.AlbumUnavailable original = new InstagramResolver.AlbumUnavailable(3);
        try {
            BrowserFallback.recover(link, job, null, (name, msg) -> events.add(msg), original,
                p -> BrowserPageRequest.load(p, AGENT, url -> {
                    check(++redirects[0] == 1 && url.toString().equals(clean), "Do not follow sign-in");
                    Response r = new Response(url, "");
                    r.status = 302;
                    r.location = "/accounts/login/?next=private-marker";
                    return r;
                }));
            throw new AssertionError("Accepted a sign-in page");
        } catch (InstagramResolver.AlbumUnavailable failure) {
            check(failure == original && redirects[0] == 1 &&
                events.toString().contains("reason=instagram_sign_in http=302") &&
                !events.toString().contains("private-marker") && !events.toString().contains(code) &&
                BrowserFallback.failureMessage(failure, 3).contains("sign-in") &&
                BrowserFallback.failureMessage(failure, 3).contains("3 album items"),
                "Original cause retained with a safe and specific browser diagnostic");
        }
    }

    private static void gateTests() throws Exception {
        DownloadStore.Entry entry = new DownloadStore.Entry(8);
        entry.state = "resolving";
        entry.shareUrl = POST;
        IOException original = new IOException("Missing public video");
        check(BrowserFallback.eligible(entry, null, new IOException("No album",
            new InstagramResolver.AlbumUnavailable(3))),
            "An empty public album can still resolve in the browser");
        List<String> events = new ArrayList<>();
        int[] calls = {0};
        BrowserFallback.Reader reader = post -> {
            ++calls[0];
            return BrowserPageRequest.load(post, AGENT, url -> new Response(url, meta(POST, VIDEO, 1920, 1080)));
        };
        Result video = BrowserFallback.recover(POST, entry, null, (a,b) -> events.add(b), original, reader);
        check(calls[0] == 1 && video.videoId.equals("DQEmdfkkSNE") &&
            !events.toString().contains("https://"), "One private fallback");
        IOException suppressed = new IOException("Missing embed");
        suppressed.addSuppressed(new PublicRequest.Status(429, "2"));
        for (Exception stop : new Exception[]{suppressed, new IOException("Login required"),
                new IOException("Different post"), new PublicRequest.Status(403, null),
                new IOException("Could not load", new PublicRequest.Status(429, "30")),
                new PublicRequest.Status(429, "0"), new IOException("HTTP 429"),
                ThreadsReadLimit.unavailable(30000, new PublicRequest.Status(429, null)),
                ThreadsReadLimit.unavailable(3000, null),
                new InterruptedException(), new java.net.UnknownHostException(),
                new SecurityException(), new IOException("private item"), new IOException("DRM protected")}) {
            try { BrowserFallback.recover(POST, entry, null, (a,b) -> {}, stop, reader);
                throw new AssertionError("Unexpected request after " + stop); }
            catch (Exception actual) { check(actual == stop, "Keep original reason"); }
        }
        check(calls[0] == 1, "Skip blocked requests");
        long start = System.nanoTime();
        BrowserFallback.recover(POST, entry, null, (a,b) -> {},
            ThreadsReadLimit.unavailable(1000, new PublicRequest.Status(429, "1")), reader);
        check(calls[0] == 2 && System.nanoTime() - start >= 990000000L, "Honor server wait before recovery");
        entry.story = true;
        check(!BrowserFallback.eligible(entry, null, original), "Story untouched");
        entry.story = false;
        entry.state = "saving";
        check(!BrowserFallback.eligible(entry, video, original), "No retry after storage problems");
        entry.state = "connecting";
        check(!BrowserFallback.eligible(entry, null, original), "No transfer without matching identity");
        entry.videoId = video.videoId;
        try { BrowserFallback.recover(POST, entry, video, (a,b) -> {}, original, reader);
            throw new AssertionError("Same exhausted video must not be transferred again"); }
        catch (Exception actual) { check(actual == original, "Preserve error"); }
        Result old = BrowserDocument.read(BrowserPost.from(POST), meta(POST, SMALL, 640, 360), 0);
        Result fresh = BrowserFallback.recover(POST, entry, old, (a,b) -> {}, original, reader);
        check(fresh.candidates.size() == 1 && fresh.candidates.get(0).url.equals(VIDEO) &&
            fresh.postText == old.postText && fresh.videoId.equals(old.videoId), "Only new options, retain metadata");
        Result higher = BrowserDocument.read(BrowserPost.from(POST), meta(POST, SMALL, 3840, 2160), 0);
        reject(() -> BrowserFallback.recover(POST, entry, higher, (a,b) -> {}, original, reader), "No lower quality");
    }

    private static void shortLinkTests() throws Exception {
        String share = "https://www.reddit.com/r/fixture/s/AbCd12345";
        String permalink = "https://www.reddit.com/comments/abc123/";
        DownloadStore.Entry entry = new DownloadStore.Entry(9);
        entry.state = "resolving";
        entry.shareUrl = share;
        int[] headers = {0}, reads = {0};
        PublicRequest client = new PublicRequest(url -> new Response(url, "") {
            @Override public int getResponseCode() {
                check("GET".equals(getRequestMethod()) && url.toString().equals(share), "Normal redirect request first");
                ++headers[0];
                return 403;
            }
        });
        IOException original;
        try {
            RedditResolver.resolve(PublicLink.parse(share), client);
            throw new AssertionError("Refused redirect was accepted");
        } catch (IOException unavailable) { original = unavailable; }
        check(headers[0] == 1 && original.getMessage().contains("403"), "Original short-link error");
        IOException denied = original;
        check(!BrowserFallback.eligible(entry, null, denied), "Never repeat an actual 403 GET in the browser");
        try {
            RedditResolver.resolve(PublicLink.parse(share), new PublicRequest(url -> new Response(url, "<html></html>")));
            throw new AssertionError("Unidentified redirect was accepted");
        } catch (IOException missing) { original = missing; }
        BrowserFallback.Reader reader = target -> BrowserPageRequest.load(target, AGENT, url -> {
            ++reads[0];
            if (url.toString().equals(share)) {
                Response redirect = new Response(url, "");
                redirect.status = 302;
                redirect.location = permalink + "?utm_source=discard";
                return redirect;
            }
            check(url.toString().equals(permalink), "Read only the clean public redirect");
            return new Response(url, "<shreddit-post id='t3_abc123' post-type='image' " +
                "content-href='https://i.redd.it/secondreply123.png'>");
        });
        Result result = BrowserFallback.recover(share, entry, null, (a,b) -> {}, original, reader);
        check(headers[0] == 1 && reads[0] == 2 && result.videoId.equals("abc123") &&
            result.photos.size() == 1, "Recover a public redirect after a page with no destination");
        String community = "/r/fixture/comments/abc123/test/";
        String shell = "<embed-event-handler link='" + community + "'>" +
            "<shreddit-screenview-data data='{\"post\":{\"id\":\"t3_abc123\",\"type\":\"image\"," +
            "\"url\":\"https://i.redd.it/original123.png\"}}'>";
        for (String scenario : new String[]{"ok", "wrong", "private", "absent", "denied", "redirect"}) {
            int[] visits = {0};
            BrowserFallback.Reader anonymous = target -> BrowserPageRequest.load(target, AGENT, url -> {
                if (++visits[0] == 1) {
                    check(url.toString().equals(share), "Start at the short link");
                    Response redirect = new Response(url, "");
                    redirect.status = 301;
                    redirect.location = community + "?share_id=discard";
                    return redirect;
                }
                check(visits[0] == 2 && url.toString().equals("https://embed.reddit.com" + community),
                    "One query-free final page at the exact community path");
                String html = scenario.equals("wrong") ? shell.replace("t3_abc123", "t3_xyz987") :
                    scenario.equals("private") ? shell.replace("\"type\"", "\"private\":true,\"type\"") :
                    scenario.equals("absent") ? "<html></html>" : shell;
                Response page = new Response(url, html);
                if (scenario.equals("denied")) page.status = 403;
                if (scenario.equals("redirect")) {
                    page.status = 302;
                    page.location = "https://www.reddit.com" + community;
                }
                return page;
            });
            if (scenario.equals("ok")) {
                Result photo = BrowserFallback.recover(share, entry, null, (a,b) -> {}, original, anonymous);
                check(photo.pageUrl.equals(permalink) && photo.photos.size() == 1 &&
                    photo.photos.get(0).urls.get(0).equals("https://i.redd.it/original123.png"),
                    "Use the verified original and keep the stable post URL");
            } else {
                try {
                    BrowserFallback.recover(share, entry, null, (a,b) -> {}, original, anonymous);
                    throw new AssertionError("Unverified embed succeeded");
                } catch (IOException stopped) {
                    check(stopped == original, "No unverified community embed or recursive recovery");
                }
            }
            check(visits[0] == 2, "No extra requests after the final embed");
        }
        for (String target : new String[]{"", community + "xzy987/", permalink + "?comment=xyz987",
                "https://www.threads.com/@fixture/post/DQEmdfkkSNE"}) {
            int[] seen = {0};
            try {
                BrowserFallback.recover(share, entry, null, (a,b) -> {}, original,
                    post -> BrowserPageRequest.load(post, AGENT, url -> {
                        ++seen[0];
                        Response response = new Response(url, "");
                        response.status = target.isEmpty() ? 403 : 302;
                        response.location = target;
                        return response;
                    }));
                throw new AssertionError("Invalid short link accepted");
            } catch (IOException error) {
                check(error == original && seen[0] == 1, "Stop on denial, comment or wrong provider");
            }
        }
        entry.shareUrl = permalink;
        check(!BrowserFallback.eligible(entry, null, denied), "No exception for a public post refusal");
    }

    private static void sharedWaitTests() throws Exception {
        BrowserPost post = BrowserPost.from(POST);
        BrowserReadWindow window = BrowserReadWindow.forPlatform(post.platform);
        BrowserFallback.Reader normal = item -> BrowserPageRequest.load(item, AGENT,
            url -> new Response(url, "<html></html>"));
        CountDownLatch started = new CountDownLatch(1), release = new CountDownLatch(1);
        FutureTask<BrowserPageRequest> first = new FutureTask<>(() -> window.read(post, item -> {
            started.countDown();
            if (!release.await(10, TimeUnit.SECONDS)) throw new AssertionError("Recovery stalled");
            return normal.load(item);
        }, 20));
        Thread worker = new Thread(first, "test-browser-read");
        worker.start();
        try {
            check(started.await(5, TimeUnit.SECONDS), "First recovery entered its read");
            reject(() -> window.read(post, item -> {
                throw new AssertionError("Parallel retry reached the same service");
            }, 0), "No racing probe after a server wait");
            BrowserPost other = BrowserPost.from("https://www.reddit.com/comments/abc123/");
            check(BrowserReadWindow.forPlatform(other.platform).read(other, normal, 0).post == other,
                "Independent service remains usable");
        } finally {
            release.countDown();
            worker.join(5000);
            if (worker.isAlive()) worker.interrupt();
        }
        check(first.get(5, TimeUnit.SECONDS).post == post && window.read(post, normal, 0).post == post,
            "Recovery releases the next read");
        // Cancelling during the server pause cannot perform a read or leave a guard set.
        Thread.currentThread().interrupt();
        try {
            window.read(post, item -> { throw new AssertionError("Read after cancellation"); }, 25);
            throw new AssertionError("Cancelled worker was not stopped");
        } catch (InterruptedException expected) {
            checks++;
        } finally { Thread.interrupted(); }
        check(window.read(post, normal, 0).post == post, "No stale recovery guard after cancellation");
    }

    public static void main(String[] args) throws Exception {
        checks = 0;
        BrowserPost red=BrowserPost.from("https://xhslink.com/o/AbC1258");
        check(red.redirect("https://xhslink.cn/o/AbC1258").key.equals(red.key),"same short path");
        reject(()->red.redirect("https://xhslink.cn/o/AbC1259"),"different short path");
        String note="https://www.xiaohongshu.com/explore/1234567890abcdef12345678";
        String landing="<head><link rel='canonical' href='"+note+"'><meta property='og:url' content='"+note+"'></head>";
        check(BrowserPageRequest.landing(red,landing).matches(note),"agreed official landing identity");
        check(note.equals(red.redirect(note+"?share=remove").url),"RedNote publisher's clean read route");
        String issued=note+"?temporary=issuedByAnonymousRequest";
        BrowserPost selectedNote=red.redirect(issued);
        check(issued.equals(BrowserPageRequest.publicDestination(red,selectedNote,issued)) &&
            selectedNote.url.equals(note),"one public response destination, clean persistent identity");
        for(String other:new String[]{issued.replace("www.",""),issued+"#more",
            issued.replace("5678","5679"),issued.replace("xiaohongshu.com","other.example")})
            check(BrowserPageRequest.publicDestination(red,selectedNote,other)==null,"no forwarded parameters");
        check(BrowserPageRequest.publicDestination(selectedNote,selectedNote,issued)==null,
            "do not propagate redirect across subsequent requests");
        check(red.redirect(note).matches("https://www.rednote.com/discovery/item/1234567890abcdef12345678"),
            "RedNote origin may differ from metadata");
        BrowserPost desktop=BrowserPost.from("https://www.youtube.com/shorts/AbcdEFGHijk");
        String mobile="https://m.youtube.com/watch?v=AbcdEFGHijk";
        check(mobile.equals(desktop.redirect(mobile+"&feature=share").url),"mobile origin retained");
        reject(()->desktop.redirect(mobile.replace("Abcd","DEFG")),"unrelated YouTube video");
        reject(()->BrowserPageRequest.landing(red,landing.replaceFirst("5678","5679")),"wrong note");
        reject(()->BrowserPageRequest.landing(red,landing+"<input type=password>"),"challenge landing");
        reject(()->BrowserPageRequest.landing(red,landing.replace("og:url","og:image")),"missing landing identity");
        reject(()->BrowserPageRequest.landing(red,landing.replace("www.xiaohongshu.com","unsafe.invalid")),
            "outside redirect");
        check(BrowserDocument.embedded(BrowserPost.from("https://www.instagram.com/p/DQEmdfkkSNE/"),
            "<article><img src='https://media.cdninstagram.com/file.png'></article>",3)==null,
            "an embed cover alone is insufficient");
        documentTests();
        requestTests();
        providerTests();
        sources();
        instagramRecovery();
        gateTests();
        shortLinkTests();
        sharedWaitTests();
        System.out.println("BrowserFallbackTest passed " + checks + " checks");
    }
}
