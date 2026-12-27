package com.codex.mediadownloader;

import java.lang.reflect.Method;
import java.net.CookieManager;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import org.json.JSONArray;
import org.json.JSONObject;

/** Source-silent media needs an exact matching modern child, never a guessed audio status. */
public final class InstagramSilentAlbumTest {
    private static final String CODE = "DfkkknjD6vm";
    private static final String ID = "4027504812815789030";
    private static final String URL = "https://www.instagram.com/p/" + CODE + "/";
    private static final String PHOTO = "4027504812815789031";
    private static final String SILENT = "4027504812815789032";
    private static final String AUDIBLE = "4027504812815789033";

    private static String page(JSONObject media) throws Exception {
        return "<script data-sjs>" + new JSONObject().put("xig_polaris_media",
            new JSONObject().put("if_not_gated_logged_out", media)) + "</script>";
    }

    private static void directRequests() throws Exception {
        JSONObject photo = new JSONObject().put("pk", ID).put("code", CODE).put("media_type", 1)
            .put("image_versions2", new JSONObject().put("candidates", new JSONArray()
                .put(new JSONObject().put("width", 240).put("height", 300).put("url", "https://cdn.test/thumb.jpg"))
                .put(new JSONObject().put("width", 1440).put("height", 1800).put("url", "https://cdn.test/full.jpg"))));
        JSONObject video = new JSONObject().put("pk", ID).put("code", CODE).put("media_type", 2)
            .put("video_versions", new JSONArray().put(new JSONObject()
                .put("width", 1080).put("height", 1920).put("url", "https://cdn.test/full.mp4")));
        video.put("original_width", 1080).put("original_height", 1920);
        for (JSONObject media : new JSONObject[]{photo, video, product()}) {
            String selected = media == video ? URL.replace("/p/", "/reel/") : URL;
            ArrayList<PublicSourcesTest.Response> reads = new ArrayList<>();
            String html = page(media);
            InstagramPostPages direct = new InstagramPostPages(u -> {
                check(reads.isEmpty() && selected.equals(u.toString()), "Only the clean selected permalink");
                PublicSourcesTest.Response reply = new PublicSourcesTest.Response(u, 200, html, null);
                reads.add(reply);
                return reply;
            }, null);
            ArrayList<String> events = new ArrayList<>();
            StreamResolver.Result firstTry = InstagramResolver.resolve(selected + "?igsh=private",
                (name, detail) -> events.add(name + " " + detail), direct);
            check(firstTry.videoId.equals(ID) && firstTry.pageUrl.equals(selected) && reads.size() == 1 &&
                direct.canRead() && reads.get(0).closed && reads.get(0).getRequestProperty("User-Agent") == null &&
                reads.get(0).getRequestProperty("Sec-Fetch-Mode") == null &&
                reads.get(0).getRequestProperty("Referer") == null &&
                events.toString().contains("source=page") && !events.toString().contains("private"),
                "Native anonymous page is sufficient without an embed, extra profile or browser");
            if (media == video) check(firstTry.candidates.get(0).height == 1920, "Direct full size Reel");
            else if (media == photo) check(firstTry.photos.get(0).width == 1440, "Direct full size photo");
            else check(firstTry.albumItems.size() == 3, "Direct complete album");
            int[] requests = {0};
            InstagramPostPages pages = new InstagramPostPages(u -> {
                boolean first = ++requests[0] == 1;
                check(requests[0] <= 2 && u.toString().equals(first ? selected : URL + "embed/"),
                    "One clean same-post representation only after an explicit short cooldown");
                PublicSourcesTest.Response reply = new PublicSourcesTest.Response(u, first ? 429 : 200,
                    first ? "limit" : "<script data-sjs>" + new JSONObject().put("xig_polaris_media",
                        new JSONObject().put("if_not_gated_logged_out", media)) + "</script>", null);
                reply.retryAfter = "0";
                return reply;
            }, null);
            StreamResolver.Result result = InstagramResolver.resolve(selected + "?igsh=unknown", null, pages);
            check(result.videoId.equals(ID) && result.pageUrl.equals(selected) && requests[0] == 2 &&
                !pages.canRead(), "No repeated page, optional quality or browser lookup during cooldown");
            if (media == video) check(result.candidates.get(0).url.endsWith("full.mp4"), "Exact Reel after 429");
            else if (media == photo) check(result.photos.get(0).width == 1440 &&
                result.photos.get(0).height == 1800 && result.photos.get(0).urls.get(0).endsWith("full.jpg"), "Full image without owner data after 429");
            else check(result.albumItems.size() == 3 && result.albumItems.get(1).video.get(0).sourceSilent &&
                !result.albumItems.get(2).video.get(0).sourceSilent, "Ordered mixed album after 429");
        }
        for (String destination : new String[]{"/accounts/login/?next=%2Fp%2Fother%2F",
                "https://www.instagram.com/accounts/login", null}) {
            int[] attempts = {0};
            String data = "<script data-sjs>" + new JSONObject().put("xig_polaris_media",
                new JSONObject().put("if_not_gated_logged_out", product())) + "</script>";
            InstagramPostPages reader = new InstagramPostPages(u -> {
                if (++attempts[0] == 1) {
                    check(u.toString().equals(URL), "Only the selected public page");
                    return new PublicSourcesTest.Response(u, destination == null ? 200 : 302, "<html></html>", destination);
                }
                check(attempts[0] == 2 && u.toString().equals(URL + "embed/"), "Only the clean original embed");
                return new PublicSourcesTest.Response(u, 200, data, null);
            }, null);
            StreamResolver.Result album = InstagramResolver.resolve(URL + "?igsh=user", null, reader);
            check(attempts[0] == 2 && album.videoId.equals(ID) && album.albumItems.size() == 3 &&
                album.albumItems.get(0).sourceId.equals(PHOTO) && album.albumItems.get(1).sourceId.equals(SILENT),
                "A redirect or empty page can still resolve through the exact public embed");
        }
        int[] hops = {0};
        InstagramPostPages redirect = new InstagramPostPages(u -> {
            if (++hops[0] == 1) return new PublicSourcesTest.Response(u, 302, "", "/p/" + CODE + "/?igsh=test");
            check(u.toString().equals(URL), "Same shortcode redirect without tracking parameters");
            return new PublicSourcesTest.Response(u, 200, "correct", null);
        }, null);
        check(redirect.modern(URL.replace("/p/", "/reel/")).equals("correct") && hops[0] == 2,
            "One verified Reel to post redirect");
        for (String destination : new String[]{"/accounts/login/", "https://example.org/accounts/login/",
                "/p/other123/", "/challenge/", "http://www.instagram.com/accounts/login/"}) {
            int[] attempts = {0};
            InstagramPostPages reader = new InstagramPostPages(u -> {
                if (++attempts[0] == 1) return new PublicSourcesTest.Response(u, 302, "", destination);
                check(u.toString().equals(URL + "embed/") && attempts[0] == 2, "Never request the redirect destination");
                String wrong = "<script data-sjs>" + new JSONObject().put("xig_polaris_media",
                    new JSONObject(photo.toString()).put("pk", PHOTO)) + "</script>";
                return new PublicSourcesTest.Response(u, 200, wrong, null);
            }, null);
            try {
                InstagramResolver.resolve(URL, null, reader);
                throw new AssertionError("An unrelated post was accepted");
            } catch (Exception rejected) {
                check(destination.equals("/accounts/login/") ?
                    "Instagram exposed no usable public media for this post".equals(rejected.getMessage()) :
                    rejected instanceof java.io.IOException, "Unexpected redirect failure");
            }
            check(attempts[0] == (destination.equals("/accounts/login/") ? 2 : 1),
                "Reject unrelated and insecure redirects and mismatched public results");
        }
        for (String other : new String[]{"/p/other123/", "/accounts/login/", "https://other.test/p/" + CODE,
                "http://www.instagram.com/p/" + CODE, "https://user@www.instagram.com/p/" + CODE}) {
            hops[0] = 0;
            InstagramPostPages denied = new InstagramPostPages(u -> {
                hops[0]++;
                return new PublicSourcesTest.Response(u, 302, "", other);
            }, null);
            PublicSourcesTest.rejects(() -> denied.modern(URL));
            check(hops[0] == 1, "No foreign or login redirect");
        }
        JSONObject mixed = new JSONObject(photo.toString());
        mixed.getJSONObject("image_versions2").getJSONArray("candidates").getJSONObject(0).put("height", 240);
        StreamResolver.PhotoCandidate uncertain = parseModern(mixed).photos.get(0);
        check(uncertain.width == 0 && uncertain.height == 0 && uncertain.urls.size() == 2 &&
            uncertain.urls.get(0).endsWith("full.jpg"), "Mixed aspect ratios cannot create an inferred size gate");
        for (String mode : new String[]{"denied", "long", "unspecified", "repeated", "wrong", "missing"}) {
            int[] requests = {0};
            InstagramPostPages pages = new InstagramPostPages(u -> {
                boolean first = ++requests[0] == 1;
                int status = "denied".equals(mode) ? 403 : first || "repeated".equals(mode) ? 429 : 200;
                String body = "wrong".equals(mode) ? "<script data-sjs>" + new JSONObject()
                    .put("xig_polaris_media", new JSONObject(photo.toString()).put("pk", PHOTO)) + "</script>" : "";
                PublicSourcesTest.Response reply = new PublicSourcesTest.Response(u, status, body, null);
                reply.retryAfter = "long".equals(mode) ? "60" : "unspecified".equals(mode) ? null : "0";
                return reply;
            }, null);
            try {
                InstagramResolver.resolve(URL, null, pages);
                throw new AssertionError("Unverified fallback accepted " + mode);
            } catch (Exception expected) {
                check(!pages.canRead() && requests[0] == ("denied".equals(mode) || "long".equals(mode) ||
                    "unspecified".equals(mode) ? 1 : 2),
                    "Refused, repeated and mismatched responses stop safely");
            }
        }
    }

    private static void visibleAlbumRequests() throws Exception {
        JSONObject full = new JSONObject().put("pk", ID).put("code", CODE)
            .put("media_type", 8).put("carousel_media_count", 3);
        JSONArray children = new JSONArray();
        int[][] sizes = {{1440, 1800}, {2048, 1536}, {1080, 1350}};
        String[] ids = {PHOTO, SILENT, AUDIBLE};
        for (int i = 0; i < sizes.length; i++) {
            int w = sizes[i][0], h = sizes[i][1];
            JSONArray options = new JSONArray()
                .put(new JSONObject().put("width", w / 4).put("height", h / 4)
                    .put("url", "https://cdn.test/preview" + i + ".jpg"))
                .put(new JSONObject().put("width", w).put("height", h)
                    .put("url", "https://cdn.test/original" + i + ".jpg"));
            children.put(new JSONObject().put("pk", ids[i]).put("media_type", 1)
                .put("original_width", w).put("original_height", h)
                .put("image_versions2", new JSONObject().put("candidates", options)));
        }
        full.put("carousel_media", children);
        String cover = page(new JSONObject(children.getJSONObject(0).toString()).put("pk", ID).put("code", CODE));
        String shortList = page(new JSONObject(full.toString()).put("carousel_media",
            new JSONArray().put(children.get(0)).put(children.get(1))));
        String error = "<script data-sjs>" + new JSONObject()
            .put("polarisRouteConfig", new JSONObject().put("pageID", "httpErrorPage"))
            .put("url", "/p/" + CODE + "/") + "</script>";
        String complete = page(full);
        // The HMD's live route was the 5,764th field but only the 1,737th
        // container. Exercise both a real album and an exact error after setup.
        JSONArray settings = new JSONArray();
        for (int i = 0; i < 1740; i++)
            settings.put(new JSONArray().put(i).put(false).put("config"));
        String prefix = "<script data-sjs>{\"setup\":" + settings + ",\"data\":";
        String tail = "}</script>";
        String lateAlbum = prefix + full + tail;
        String lateError = prefix + new JSONObject().put("polarisRouteConfig",
            new JSONObject().put("pageID", "httpErrorPage")).put("url", "/p/" + CODE + "/") + tail;
        int[] lateReads = {0};
        InstagramPostPages late = new InstagramPostPages(u -> {
            check(++lateReads[0] == 1, "Do not miss a late exact album or make a second request");
            return new PublicSourcesTest.Response(u, 200, lateAlbum, null);
        }, null);
        check(InstagramResolver.resolve(URL, null, late, 3).photos.size() == 3,
            "A large configuration does not hide an exact album");
        for (String initial : new String[]{complete, cover + complete, shortList + complete,
                error + complete, cover, shortList, error}) {
            int[] count = {0};
            InstagramPostPages pages = new InstagramPostPages(u -> {
                int n = ++count[0];
                check(n <= 2 && u.toString().equals(n == 1 ? URL : URL + "embed/"),
                    "Never query another post or author to expand a cover");
                return new PublicSourcesTest.Response(u, 200, n == 1 ? initial : complete, null);
            }, null);
            StreamResolver.Result result = InstagramResolver.resolve(URL + "?img_index=3&igsh=test", null, pages, 3);
            check(count[0] == (initial.endsWith(complete) ? 1 : 2) && result.albumItems.size() == 3 &&
                result.photos.size() == 3 && result.videoId.equals(ID) && result.pageUrl.equals(URL),
                "Complete exact album beats an early cover, partial response or error route");
            for (int i = 0; i < sizes.length; i++) {
                StreamResolver.PhotoCandidate photo = result.photos.get(i);
                check(photo.index == i + 1 && result.albumItems.get(i).sourceId.equals(ids[i]) &&
                    photo.width == sizes[i][0] && photo.height == sizes[i][1] &&
                    photo.urls.get(0).endsWith("/original" + i + ".jpg"),
                    "Retain each original in source order");
            }
        }
        String unrelated = error.replace(CODE, "anotherID");
        for (String initial : new String[]{error, lateError, unrelated, shortList, cover}) {
            int[] count = {0};
            InstagramPostPages pages = new InstagramPostPages(u -> {
                boolean first = ++count[0] == 1;
                return new PublicSourcesTest.Response(u, 200, first ? initial : cover, null);
            }, null);
            try {
                InstagramResolver.resolve(URL, null, pages, 3);
                throw new AssertionError("Saved a cover or incomplete album");
            } catch (Exception failure) {
                check(count[0] == 2 && (failure instanceof InstagramResolver.AlbumUnavailable) ==
                    (initial.equals(error) || initial.equals(lateError)),
                    "Only an error bound to the selected post explains a missing album");
                if (initial.equals(error)) check(failure.getMessage().contains("3-item"), "Show known item count");
            }
        }
        int[] requests = {0};
        InstagramPostPages cooldown = new InstagramPostPages(u ->
            new PublicSourcesTest.Response(u, ++requests[0] == 1 ? 200 : 429, error, null), null);
        try {
            InstagramResolver.resolve(URL, null, cooldown, 3);
            throw new AssertionError("Ignored an embed cooldown");
        } catch (PublicRequest.Status stopped) {
            check(stopped.code == 429 && requests[0] == 2 && !cooldown.canRead(),
                "A public error page must not mask a later server cooldown");
        }
    }

    private static void legacyPublicResponses() throws Exception {
        JSONObject media = new JSONObject().put("shortcode", CODE).put("id", ID).put("is_video", true)
            .put("video_url", "https://cdn.test/legacy.mp4");
        for (String mode : new String[]{"legacy", "wrong", "redirect"}) {
            media.put("id", "wrong".equals(mode) ? PHOTO : ID);
            JSONObject context = new JSONObject().put("gql_data", new JSONObject().put("shortcode_media", media));
            String html = "<script>" + new JSONObject().put("contextJSON", context.toString()) + "</script>";
            ArrayList<PublicSourcesTest.Response> reads = new ArrayList<>();
            InstagramPostPages pages = new InstagramPostPages(u -> {
                boolean initial = reads.isEmpty();
                check(reads.size() < 2 && u.toString().equals(initial ? URL : URL + "embed/"),
                    "A sign-in redirect cannot send its destination or tracking parameters");
                boolean denied = initial || "redirect".equals(mode);
                PublicSourcesTest.Response response = new PublicSourcesTest.Response(u, denied ? 302 : 200,
                    denied ? "" : html, denied ? "/accounts/login/?next=%2Fp%2Fother123%2F" : null);
                reads.add(response);
                return response;
            }, null);
            if ("legacy".equals(mode)) {
                StreamResolver.Result result = InstagramResolver.resolve(URL + "?igsh=hidden", null, pages);
                check(result.videoId.equals(ID) && result.candidates.get(0).url.endsWith("legacy.mp4"),
                    "An older public embed can still supply the selected video");
            } else if ("wrong".equals(mode)) {
                try {
                    InstagramResolver.resolve(URL, null, pages);
                    throw new AssertionError("Accepted a mismatched legacy post ID");
                } catch (Exception rejected) {
                    check("Instagram returned media for a different post".equals(rejected.getMessage()),
                        "The older response must independently match the selected ID");
                }
            } else {
                PublicSourcesTest.rejects(() -> InstagramResolver.resolve(URL, null, pages));
            }
            check(reads.size() == 2 && reads.get(0).closed && reads.get(1).closed &&
                reads.get(1).getRequestProperty("User-Agent") == null,
                "No login request, repeated embed, or stale client identity");
        }
    }

    private static void directQuality() throws Exception {
        String reel = URL.replace("/p/", "/reel/");
        JSONObject video = new JSONObject().put("pk", ID).put("code", CODE).put("media_type", 2)
            .put("original_width", 1080).put("original_height", 1920);
        String low = page(video.put("video_versions", new JSONArray().put(new JSONObject()
            .put("width", 360).put("height", 640).put("url", "https://cdn.test/preview.mp4"))));
        String high = page(video.put("video_versions", new JSONArray().put(new JSONObject()
            .put("width", 1080).put("height", 1920).put("url", "https://cdn.test/original.mp4"))));
        for (boolean redirect : new boolean[]{false, true}) {
            int[] count = {0};
            InstagramPostPages pages = new InstagramPostPages(u -> {
                if (++count[0] == 1) {
                    check(u.toString().equals(reel), "Use the clean selected Reel first");
                    return new PublicSourcesTest.Response(u, redirect ? 302 : 200, low, URL + "?igsh=discard");
                }
                check(count[0] == 2 && u.toString().equals(URL), "At most one request per post route");
                return new PublicSourcesTest.Response(u, 200, high, null);
            }, null);
            StreamResolver.Result full = InstagramResolver.resolve(reel + "?igsh=secret", null, pages);
            check(count[0] == 2 && full.pageUrl.equals(reel) &&
                full.candidates.stream().anyMatch(c -> c.height == 1920 && c.url.endsWith("original.mp4")),
                "Preserve the higher rendition when the Reel route returns only a preview or a post redirect");
        }

        JSONObject image = product().getJSONArray("carousel_media").getJSONObject(0);
        JSONArray variants = image.getJSONObject("image_versions2").getJSONArray("candidates");
        variants.put(new JSONObject().put("width", 1000).put("height", 1000)
            .put("url", "https://cdn.test/original.jpg"));
        image.put("code", CODE).put("pk", ID).put("original_width", 1000).put("original_height", 1000);
        StreamResolver.PhotoCandidate photo = parseModern(image).photos.get(0);
        check(photo.listing == StreamResolver.PhotoCandidate.Listing.ORIGINAL_FIRST &&
            photo.urls.get(0).endsWith("original.jpg") && photo.urls.get(1).endsWith("photo.jpg"),
            "First try only the declared full-size image");
        image.remove("original_width");
        image.remove("original_height");
        check(parseModern(image).photos.get(0).listing == StreamResolver.PhotoCandidate.Listing.UNKNOWN,
            "Inferred dimensions still require comparison");
        image.put("original_width", 2000).put("original_height", 2000);
        check(parseModern(image).photos.get(0).listing == StreamResolver.PhotoCandidate.Listing.PREVIEWS_ONLY,
            "A preview cannot claim the original");
        String partial = page(image);
        variants.put(new JSONObject().put("width", 2000).put("height", 2000)
            .put("url", "https://cdn.test/larger.jpg"));
        String complete = page(image);
        int[] reads = {0};
        StreamResolver.Result supplemented = InstagramResolver.resolve(URL, null, new InstagramPostPages(u -> {
            boolean first = ++reads[0] == 1;
            check(reads[0] <= 2 && u.toString().equals(first ? URL : URL + "embed/"), "Bounded comparison");
            return new PublicSourcesTest.Response(u, 200, first ? partial : complete, null);
        }, null));
        check(reads[0] == 2 && supplemented.photos.get(0).urls.contains("https://cdn.test/larger.jpg"),
            "An explicitly undersized photo gets its exact matching supplemental rendition");
        image.getJSONObject("image_versions2").put("candidates", new JSONArray()
            .put(new JSONObject().put("url", "https://cdn.test/unlabelled.jpg"))
            .put(new JSONObject().put("url", "https://cdn.test/unlabelled2.jpg")));
        String noSizes = page(image);
        reads[0] = 0;
        StreamResolver.Result listedOnly = InstagramResolver.resolve(URL, null, new InstagramPostPages(u -> {
            check(++reads[0] == 1 && u.toString().equals(URL), "URL-only renditions do not need another post lookup");
            return new PublicSourcesTest.Response(u, 200, noSizes, null);
        }, null));
        check(listedOnly.photos.get(0).listing == StreamResolver.PhotoCandidate.Listing.SIZE_ONLY,
            "Measure unlabeled images against the declared parent size");

        JSONObject album = product().put("carousel_media_count", 4);
        check(modernError(album).getMessage().contains("part of this album"),
            "A shortened modern album is never complete");
        album.put("carousel_media_count", 3);
        JSONObject child = album.getJSONArray("carousel_media").getJSONObject(2);
        child.remove("video_versions");
        child.put("video_dash_manifest", "<MPD><Period>" +
            "<AdaptationSet contentType='video' mimeType='video/mp4'>" +
            "<Representation width='1080' height='1920' bandwidth='1200000'>" +
            "<BaseURL>https://cdn.test/child.mp4</BaseURL></Representation></AdaptationSet>" +
            "<AdaptationSet contentType='audio' mimeType='audio/mp4'>" +
            "<Representation bandwidth='96000'><BaseURL>https://cdn.test/child.m4a</BaseURL></Representation>" +
            "</AdaptationSet></Period></MPD>");
        StreamResolver.Candidate pair = parseModern(album).albumItems.get(2).video.get(0);
        check(pair.width == 1080 && pair.height == 1920 && !pair.sourceSilent &&
            pair.url.endsWith("child.mp4") && pair.audioUrl.endsWith("child.m4a"),
            "A video inside the exact carousel can use its own matching DASH audio and video");
    }

    public static void main(String[] args) throws Exception {
        directRequests();
        visibleAlbumRequests();
        legacyPublicResponses();
        directQuality();
        JSONObject product = product();
        StreamResolver.Result modern = parseModern(product);
        JSONObject stale = new JSONObject().put("code", CODE).put("pk", ID)
            .put("media_type", 2).put("video_versions", new JSONArray());
        JSONObject current = new JSONObject().put("code", CODE).put("pk", ID)
            .put("media_type", 2).put("futurePlayback", new JSONObject()
                .put("opaqueUrl", "https://cdn.test/renamed-stream.mp4"));
        JSONObject stalePage = new JSONObject().put("xig_polaris_media",
            new JSONObject().put("if_not_gated_logged_out", stale))
            .put("futureMedia", current);
        StreamResolver.Result recoveredVideo = parseModernRoot(stalePage);
        check(recoveredVideo.candidates.size() == 1 && recoveredVideo.candidates.get(0).url
            .equals("https://cdn.test/renamed-stream.mp4"),
            "empty legacy wrapper does not hide an exact post's renamed video URL");
        current.put("pk", "4027504812815789039");
        try {
            parseModernRoot(stalePage);
            throw new AssertionError("Foreign renamed video was accepted");
        } catch (Exception expected) {
            check(expected.getMessage().contains("no usable public media"),
                "a foreign post cannot replace an empty exact wrapper");
        }
        JSONObject renamedAlbum = product();
        renamedAlbum.put("media_type", 8);
        JSONArray renamedChildren = renamedAlbum.getJSONArray("carousel_media");
        renamedAlbum.remove("carousel_media");
        renamedAlbum.put("futureEntries", renamedChildren);
        StreamResolver.Result recoveredAlbum = parseModern(renamedAlbum);
        check(recoveredAlbum.albumItems.size() == 3 &&
            recoveredAlbum.albumItems.get(0).sourceId.equals(PHOTO) &&
            recoveredAlbum.albumItems.get(1).sourceId.equals(SILENT) &&
            recoveredAlbum.albumItems.get(2).sourceId.equals(AUDIBLE) &&
            recoveredAlbum.albumItems.get(1).video.get(0).sourceSilent,
            "renamed album field preserves all exact ordered photo and video children");
        JSONObject emptyKnownAlbum = new JSONObject(renamedAlbum.toString());
        emptyKnownAlbum.put("carousel_media", new JSONArray());
        check(parseModern(emptyKnownAlbum).albumItems.size() == 3,
            "empty legacy child field does not hide the exact renamed album");
        JSONObject nestedAlbum = new JSONObject(emptyKnownAlbum.toString());
        nestedAlbum.remove("futureEntries");
        nestedAlbum.put("futurePayload", new JSONObject().put("postBundle",
            new JSONObject().put("orderedAssets", renamedChildren)));
        check(parseModern(nestedAlbum).albumItems.size() == 3,
            "bounded nested renamed album retains ordered exact children");
        JSONObject foreignNested = new JSONObject(nestedAlbum.toString());
        foreignNested.getJSONObject("futurePayload").getJSONObject("postBundle")
            .put("pk", "4027504812815789039");
        try {
            parseModern(foreignNested);
            throw new AssertionError("Foreign nested post was accepted as an album");
        } catch (Exception expected) {
            check(expected.getMessage().contains("ordered items"),
                "foreign nested post cannot supply the requested album");
        }
        JSONObject emptyOnlyAlbum = new JSONObject(emptyKnownAlbum.toString());
        emptyOnlyAlbum.remove("futureEntries");
        try {
            parseModern(emptyOnlyAlbum);
            throw new AssertionError("Empty album child field was accepted");
        } catch (Exception expected) {
            check(expected.getMessage().contains("ordered items"),
                "empty album without replacement reports missing media");
        }
        JSONObject ambiguousAlbum = new JSONObject(renamedAlbum.toString());
        ambiguousAlbum.put("otherEntries", new JSONArray(renamedChildren.toString()));
        try {
            parseModern(ambiguousAlbum);
            throw new AssertionError("Ambiguous renamed album fields were accepted");
        } catch (Exception expected) {
            check(expected.getMessage().contains("ambiguous"),
                "renamed album requires one unambiguous child list");
        }
        JSONObject relatedOnly = new JSONObject(renamedAlbum.toString());
        relatedOnly.remove("futureEntries");
        relatedOnly.put("relatedPosts", renamedChildren);
        try {
            parseModern(relatedOnly);
            throw new AssertionError("Related posts were substituted for an album");
        } catch (Exception expected) {
            check(expected.getMessage().contains("ordered items"),
                "album without exact ordered children does not become a single download");
        }
        JSONObject foreignOwner = new JSONObject(renamedAlbum.toString());
        foreignOwner.getJSONArray("futureEntries").getJSONObject(0)
            .put("user", new JSONObject().put("pk", "99"));
        try {
            parseModern(foreignOwner);
            throw new AssertionError("Foreign-account album child was accepted");
        } catch (Exception expected) {
            check(expected.getMessage().contains("ordered items"),
                "renamed album requires matching known child owners");
        }
        check(modern.albumItems.get(1).video.get(0).sourceSilent, "explicitly silent child is marked");
        check(!modern.albumItems.get(2).video.get(0).sourceSilent, "audible child stays strict");
        StreamResolver.Result legacy = legacy(PHOTO, SILENT, AUDIBLE, ID, "42");
        StreamResolver.Result photoMerged = InstagramResolver.withPhotoRenditions(legacy, modern);
        check(photoMerged.albumItems.get(0).photo.urls.size() == 2 &&
            photoMerged.albumItems.get(0).photo.urls.contains("https://cdn.test/photo.jpg") &&
            photoMerged.photos.get(0) == photoMerged.albumItems.get(0).photo &&
            photoMerged.photos.get(0).width == legacy.photos.get(0).width,
            "exact modern photo adds a rendition without changing the legacy size threshold");
        check(InstagramResolver.withPhotoRenditions(
            legacy(AUDIBLE, SILENT, PHOTO, ID, "42"), modern).albumItems.get(0).photo.urls.size() == 1,
            "swapped child IDs cannot add another photo's URL");
        check(InstagramResolver.withPhotoRenditions(
            legacy(PHOTO, SILENT, AUDIBLE, ID, "99"), modern).albumItems.get(0).photo.urls.size() == 1,
            "different account cannot add photo URLs");
        check(InstagramResolver.withPhotoRenditions(
            legacy(PHOTO, SILENT, AUDIBLE, "4027504812815789039", "42"), modern)
            .albumItems.get(0).photo.urls.size() == 1,
            "different parent cannot add photo URLs");
        StreamResolver.PhotoCandidate first = new StreamResolver.PhotoCandidate(1, 0, 0,
            Collections.singletonList("https://cdn.test/legacy-single.jpg"));
        StreamResolver.PhotoCandidate second = new StreamResolver.PhotoCandidate(1, 1200, 1200,
            Collections.singletonList("https://cdn.test/modern-single.jpg"));
        StreamResolver.Result singleLegacy = single(first), singleModern = single(second);
        StreamResolver.Result singleMerged = InstagramResolver.withPhotoRenditions(singleLegacy, singleModern);
        check(singleMerged.photos.get(0).urls.size() == 2 && singleMerged.photos.get(0).width == 0,
            "single photo may add exact-post URLs while preserving an unknown legacy size");
        StreamResolver.Result merged = InstagramResolver.withSourceSilentEvidence(legacy, modern);
        check(merged != legacy && merged.albumItems.get(1).video.get(0).sourceSilent,
            "exact matching legacy child receives silence evidence");
        check(!merged.albumItems.get(2).video.get(0).sourceSilent,
            "legacy child with audio stays strict");
        check(merged.albumItems.get(0).photo == legacy.albumItems.get(0).photo,
            "legacy photo renditions are preserved");
        check(InstagramResolver.withSourceSilentEvidence(
            legacy(PHOTO, AUDIBLE, SILENT, ID, "42"), modern).albumItems.get(1).video.get(0).sourceSilent == false,
            "swapped child IDs cannot authorize silent media");
        check(InstagramResolver.withSourceSilentEvidence(
            legacy(PHOTO, SILENT, AUDIBLE, "4027504812815789039", "42"), modern)
            .albumItems.get(1).video.get(0).sourceSilent == false,
            "different parent cannot authorize silent media");
        check(InstagramResolver.withSourceSilentEvidence(
            legacy(PHOTO, SILENT, AUDIBLE, ID, "99"), modern)
            .albumItems.get(1).video.get(0).sourceSilent == false,
            "different account cannot authorize silent media");
        product.getJSONArray("carousel_media").getJSONObject(1).put("video_dash_manifest",
            "<AdaptationSet mimeType=\"audio/mp4\" />");
        check(!parseModern(product).albumItems.get(1).video.get(0).sourceSilent,
            "a DASH audio declaration overrides a silent flag");
        product.getJSONArray("carousel_media").getJSONObject(1).remove("has_audio");
        check(!parseModern(product).albumItems.get(1).video.get(0).sourceSilent,
            "missing audio status stays strict");
        JSONObject standalone = new JSONObject().put("code", CODE).put("pk", ID)
            .put("media_type", 2).put("has_audio", false)
            .put("video_versions", new JSONArray().put(new JSONObject().put("url", "https://cdn.test/solo.mp4")));
        StreamResolver.Result exactSilent = parseModern(standalone);
        check(exactSilent.candidates.get(0).sourceSilent,
            "explicitly silent exact video may save without an invented audio track");
        StreamResolver.Result standaloneLegacy = new StreamResolver.Result("creator", "42", ID,
            "", URL, PostText.from("", "", Collections.emptyList()), 0,
            Collections.singletonList(new StreamResolver.Candidate(
                "https://cdn.test/legacy-video.mp4", 0, 0, 0, "legacy")),
            Collections.emptyList(), new CookieManager(), "instagram");
        check(InstagramResolver.withVideoRenditions(standaloneLegacy, exactSilent)
            .candidates.get(0).sourceSilent,
            "exact modern audio status reaches the legacy video URL");
        check(!InstagramResolver.withVideoRenditions(standaloneLegacy,
            new StreamResolver.Result("creator", "42", "4027504812815789039", "", URL,
                PostText.from("", "", Collections.emptyList()), 0,
                exactSilent.candidates, Collections.emptyList(), new CookieManager(), "instagram"))
            .candidates.get(0).sourceSilent,
            "another video ID cannot authorize source-silent transfer");
        standalone.remove("has_audio");
        check(!parseModern(standalone).candidates.get(0).sourceSilent,
            "missing standalone audio status still requires a full audio track");
        standalone.put("has_audio", false).put("video_dash_manifest",
            "<AdaptationSet mimeType=\"audio/mp4\" />");
        check(!parseModern(standalone).candidates.get(0).sourceSilent,
            "standalone DASH audio overrides a silent flag");
        JSONObject gate = new JSONObject().put("pk", ID).put("code", CODE)
            .put("if_not_gated_logged_out", JSONObject.NULL)
            .put("gating_ruling", new JSONObject().put("gating_type", 3));
        check(modernError(gate).getMessage().contains("age-restricted"),
            "exact matching public age gate explains unavailable media");
        int[] reads = {0};
        String gatePage = "<script data-sjs>" + new JSONObject().put("xig_polaris_media", gate) + "</script>";
        String gatedAlbum = page(product()) + gatePage;
        try {
            InstagramResolver.resolve(URL, null, new InstagramPostPages(u ->
                new PublicSourcesTest.Response(u, 200, gatedAlbum, null), null), 3);
            throw new AssertionError("An early carousel hid a later exact gate");
        } catch (InstagramResolver.AgeRestrictedException expected) { /* Gate wins. */ }
        String reel = URL.replace("/p/", "/reel/");
        InstagramPostPages restricted = new InstagramPostPages(u -> {
            check(++reads[0] == 1 && u.toString().equals(reel), "Stop at a verified restriction on this Reel");
            return new PublicSourcesTest.Response(u, 200, gatePage, null);
        }, null);
        try {
            InstagramResolver.resolve(reel, null, restricted);
            throw new AssertionError("Restricted post accepted");
        } catch (InstagramResolver.AgeRestrictedException reason) {
            check(reason.getMessage().contains("age-restricted") && reads[0] == 1, "Preserve the public restriction");
        }
        gate.put("pk", "4027504812815789039");
        check(modernError(gate).getMessage().equals(
            "Instagram exposed no usable public media for this post"),
            "a different post's age gate cannot explain this failure");
        System.out.println("InstagramSilentAlbumTest passed");
    }

    private static JSONObject product() throws org.json.JSONException {
        JSONObject photo = new JSONObject().put("pk", PHOTO).put("media_type", 1)
            .put("original_width", 100).put("original_height", 100)
            .put("image_versions2", new JSONObject().put("candidates", new JSONArray().put(
                new JSONObject().put("url", "https://cdn.test/photo.jpg")
                    .put("width", 100).put("height", 100))));
        JSONObject silent = new JSONObject().put("pk", SILENT).put("media_type", 2)
            .put("has_audio", false).put("video_dash_manifest", "<MPD></MPD>")
            .put("video_versions", new JSONArray().put(new JSONObject()
                .put("url", "https://cdn.test/modern-silent.mp4")));
        JSONObject audible = new JSONObject().put("pk", AUDIBLE).put("media_type", 2)
            .put("has_audio", true).put("video_versions", new JSONArray().put(new JSONObject()
                .put("url", "https://cdn.test/modern-audible.mp4")));
        return new JSONObject().put("code", CODE).put("pk", ID)
            .put("user", new JSONObject().put("pk", "42"))
            .put("carousel_media", new JSONArray().put(photo).put(silent).put(audible));
    }

    private static StreamResolver.Result parseModern(JSONObject product) throws Exception {
        JSONObject data = new JSONObject().put("xig_polaris_media",
            new JSONObject().put("if_not_gated_logged_out", product));
        return parseModernRoot(data);
    }

    private static StreamResolver.Result parseModernRoot(JSONObject data) throws Exception {
        Method method = InstagramResolver.class.getDeclaredMethod("parseModern", String.class,
            String.class, String.class, StreamResolver.Trace.class);
        method.setAccessible(true);
        try { return (StreamResolver.Result) method.invoke(null,
            "<script data-sjs>" + data + "</script>", URL, CODE, null); }
        catch (java.lang.reflect.InvocationTargetException error) { throw (Exception) error.getCause(); }
    }

    private static Exception modernError(JSONObject media) throws Exception {
        JSONObject data = new JSONObject().put("xig_polaris_media", media);
        Method method = InstagramResolver.class.getDeclaredMethod("parseModern", String.class,
            String.class, String.class, StreamResolver.Trace.class);
        method.setAccessible(true);
        try {
            method.invoke(null, "<script data-sjs>" + data + "</script>", URL, CODE, null);
            throw new AssertionError("Expected unavailable public media");
        } catch (java.lang.reflect.InvocationTargetException error) {
            return (Exception) error.getCause();
        }
    }

    private static StreamResolver.Result legacy(String photoId, String silentId,
            String audibleId, String parentId, String account) {
        StreamResolver.PhotoCandidate photo = new StreamResolver.PhotoCandidate(1, 100, 100,
            Collections.singletonList("https://cdn.test/legacy-photo.jpg"));
        return new StreamResolver.Result("creator", account, parentId, "", URL,
            PostText.from("", "", Collections.emptyList()), 0,
            new ArrayList<>(), Collections.singletonList(photo), new CookieManager(), "instagram",
            Arrays.asList(StreamResolver.AlbumItem.photo(photo, photoId),
                StreamResolver.AlbumItem.video(2, Collections.singletonList(new StreamResolver.Candidate(
                    "https://cdn.test/legacy-silent.mp4", 0, 0, 0, "legacy")), silentId),
                StreamResolver.AlbumItem.video(3, Collections.singletonList(new StreamResolver.Candidate(
                    "https://cdn.test/legacy-audible.mp4", 0, 0, 0, "legacy")), audibleId)));
    }

    private static StreamResolver.Result single(StreamResolver.PhotoCandidate photo) {
        return new StreamResolver.Result("creator", "42", ID, "", URL,
            PostText.from("", "", Collections.emptyList()), 0,
            new ArrayList<>(), Collections.singletonList(photo), new CookieManager(), "instagram");
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
