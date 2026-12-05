package com.codex.mediadownloader;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.nio.charset.StandardCharsets;
import org.json.JSONArray;
import org.json.JSONObject;

/** Synthetic public-page shapes exercise real source parsers without a source session. */
public final class PublicMediaWithoutDetailsTest {
    private static final String TIKTOK_ID = "7708810139658128647";
    private static final String REDNOTE_ID = "6ae306f60000000007038cbf";
    private static final String IG_CODE = "DfkkknjD6vm";
    private static final String IG_ID = "4027504812815789030";
    private static final String TIKTOK_MEDIA = "https://media.example.test/video.mp4";
    private static final String REDNOTE_MEDIA = "https://sns-img.rednotecdn.com/photo.jpg";
    private static final String IG_MEDIA = "https://cdn.example.test/video.mp4";

    public static void main(String[] args) throws Exception {
        tiktok();
        tiktokPublicPageFallback();
        rednote();
        renamedMediaFields();
        encodedPageJson();
        rednoteVideoSchema();
        instagramModern();
        instagramLegacy();
        instagramLegacyUnknownDate();
        instagramVideoRenditions();
        instagramPhotoWithoutOwner();
        System.out.println("PublicMediaWithoutDetailsTest passed");
    }

    private static void tiktok() throws Exception {
        String page = "https://www.tiktok.com/@_/video/" + TIKTOK_ID;
        JSONObject item = new JSONObject().put("id", TIKTOK_ID)
            .put("video", new JSONObject().put("playAddr", TIKTOK_MEDIA));
        StreamResolver.Result absent = StreamResolver.fromItem(item, TIKTOK_ID, false, page,
            page, new CookieManager(null, CookiePolicy.ACCEPT_NONE), null);
        check(absent.candidates.size() == 1 && absent.candidates.get(0).url.equals(TIKTOK_MEDIA),
            "TikTok media remains usable without descriptive fields");
        check(absent.profileName.isEmpty() && absent.accountId.isEmpty() &&
            absent.publishTimeSeconds == 0, "TikTok unknown fields stay unset");
        item.put("author", new JSONObject().put("uniqueId", "known_creator"));
        StreamResolver.Result partial = StreamResolver.fromItem(item, TIKTOK_ID, false, page,
            page, new CookieManager(null, CookiePolicy.ACCEPT_NONE), null);
        check(partial.profileName.equals("known_creator") && partial.accountId.isEmpty() &&
            partial.candidates.size() == 1, "TikTok keeps the known creator only");
        check(!StreamResolver.hasPostMedia(new JSONObject().put("video",
            new JSONObject().put("width", 1080)), false),
            "TikTok video dimensions without a stream need an alternate page");
        check(!StreamResolver.hasPostMedia(new JSONObject().put("imagePost",
            new JSONObject().put("images", new JSONArray())), true),
            "TikTok empty photo list needs an alternate page");
        check(!StreamResolver.hasPostMedia(new JSONObject().put("video",
            new JSONObject().put("playAddr", TIKTOK_MEDIA)), true),
            "TikTok photo link needs photos even when a video URL is present");
        check(StreamResolver.hasPostMedia(new JSONObject().put("imagePost",
            new JSONObject().put("images", new JSONArray().put(new JSONObject()))), true),
            "TikTok populated album remains available for rendition merging");
        item.put("music", new JSONObject().put("duration", 1).put("preciseDuration",
            new JSONObject().put("preciseDuration", 0.235063)));
        StreamResolver.Result shortSound = StreamResolver.fromItem(item, TIKTOK_ID, false, page,
            page, new CookieManager(null, CookiePolicy.ACCEPT_NONE), null);
        check(shortSound.candidates.get(0).shortSourceAudioMs == 235,
            "TikTok's explicitly subsecond original sound travels with its video candidate");
        item.getJSONObject("music").put("duration", 6);
        check(StreamResolver.shortSourceAudioMs(item) == 0,
            "a longer declared soundtrack still requires full MP4 audio coverage");
        expectNoMedia(() -> StreamResolver.fromItem(new JSONObject().put("id", TIKTOK_ID),
            TIKTOK_ID, false, page, page,
            new CookieManager(null, CookiePolicy.ACCEPT_NONE), null));
        expectDifferentPost(() -> StreamResolver.fromItem(item, "7708810139658128648", false,
            page, page, new CookieManager(null, CookiePolicy.ACCEPT_NONE), null));
    }

    private static void tiktokPublicPageFallback() throws Exception {
        String direct = "https://www.tiktok.com/@creator/video/" + TIKTOK_ID;
        String anonymous = "https://www.tiktok.com/@_/video/" + TIKTOK_ID;
        JSONObject exact = new JSONObject().put("id", TIKTOK_ID)
            .put("video", new JSONObject().put("playAddr", TIKTOK_MEDIA));
        List<String> calls = new ArrayList<>();
        JSONObject directMedia = StreamResolver.firstPublicPostWithMedia(direct, anonymous,
            TIKTOK_ID, false, (url, profile) -> {
                calls.add(url);
                return exact;
            }, null);
        check(directMedia == exact && calls.size() == 1 && calls.get(0).equals(direct),
            "A complete exact creator page should not request another public page");
        calls.clear();
        JSONObject recovered = StreamResolver.firstPublicPostWithMedia(direct, anonymous,
            TIKTOK_ID, false, (url, profile) -> {
                calls.add(profile + " " + url);
                if (!"wide_desktop".equals(profile))
                    throw new SocketTimeoutException("public page unavailable");
                return exact;
            }, null);
        check(recovered == exact && calls.size() == 4 &&
            calls.get(1).endsWith(anonymous) && calls.get(3).startsWith("wide_desktop"),
            "A missing desktop detail still reaches the exact wide public page");

        String unavailablePage = "<script id=\"__UNIVERSAL_DATA_FOR_REHYDRATION__\">" +
            new JSONObject().put("__DEFAULT_SCOPE__", new JSONObject().put(
                "webapp.video-detail", new JSONObject().put("statusCode", 10249))) +
            "</script>";
        calls.clear();
        recovered = StreamResolver.firstPublicPostWithMedia(direct, anonymous, TIKTOK_ID,
            false, (url, profile) -> {
                calls.add(profile);
                return "wide_desktop".equals(profile) ? exact :
                    StreamResolver.itemFromPage(unavailablePage, "webapp.video-detail", null);
            }, null);
        check(recovered == exact && calls.size() == 4,
            "TikTok's page-data status must not skip the exact wide public variant");

        calls.clear();
        JSONObject sparseDirect = new JSONObject().put("id", TIKTOK_ID);
        recovered = StreamResolver.firstPublicPostWithMedia(direct, anonymous, TIKTOK_ID,
            false, (url, profile) -> {
                calls.add(url);
                return anonymous.equals(url) ? exact : sparseDirect;
            }, null);
        check(recovered == exact && calls.size() == 2 && calls.get(1).equals(anonymous),
            "An exact creator page without media must try the exact anonymous page");

        calls.clear();
        JSONObject sparse = new JSONObject().put("id", TIKTOK_ID);
        recovered = StreamResolver.firstPublicPostWithMedia(direct, anonymous, TIKTOK_ID,
            false, (url, profile) -> {
                calls.add(profile);
                if ("desktop".equals(profile)) return sparse;
                if ("mobile".equals(profile)) return new JSONObject().put("id", "9999999999999999999")
                    .put("video", new JSONObject().put("playAddr", TIKTOK_MEDIA));
                return exact;
            }, null);
        check(recovered == exact && calls.size() == 4,
            "A sparse exact page tries other profiles without accepting another post");

        expectDifferentPost(() -> StreamResolver.firstPublicPostWithMedia(direct, anonymous,
            TIKTOK_ID, false, (url, profile) -> new JSONObject()
                .put("id", "9999999999999999999").put("video",
                    new JSONObject().put("playAddr", TIKTOK_MEDIA)), null));
        calls.clear();
        try {
            StreamResolver.firstPublicPostWithMedia(direct, anonymous, TIKTOK_ID, false,
                (url, profile) -> {
                    calls.add(profile);
                    throw new Exception("TikTok page returned 429");
                }, null);
            throw new AssertionError("HTTP rejection was retried");
        } catch (Exception expected) {
            check(expected.getMessage().contains("429") && calls.size() == 1,
                "HTTP rejection should stop public profile retries");
        }
    }

    private static void rednote() throws Exception {
        JSONObject note = new JSONObject().put("noteId", REDNOTE_ID)
            .put("imageList", new JSONArray().put(new JSONObject().put("url", REDNOTE_MEDIA)));
        String link = "https://www.rednote.com/discovery/item/" + REDNOTE_ID;
        StreamResolver.Result absent = RedNoteResolver.parse(rednoteHtml(note), link, null);
        check(absent.photos.size() == 1 && absent.photos.get(0).urls.contains(REDNOTE_MEDIA),
            "RedNote photo remains usable without descriptive fields");
        check(absent.profileName.isEmpty() && absent.accountId.isEmpty() &&
            absent.publishTimeSeconds == 0, "RedNote unknown fields stay unset");
        note.put("user", new JSONObject().put("nickName", "Known creator"));
        StreamResolver.Result partial = RedNoteResolver.parse(rednoteHtml(note), link, null);
        check(partial.profileName.equals("Known creator") && partial.accountId.isEmpty() &&
            partial.photos.size() == 1, "RedNote keeps partial metadata");
        String asset = "0123456789abcdef0123456789abcdef01234567";
        note.put("imageList", new JSONArray()
            .put(new JSONObject().put("fileId", "future_photo_kind/" + asset)
                .put("width", 1920).put("height", 2560).put("url", REDNOTE_MEDIA))
            .put(new JSONObject().put("fileId", "another/photo_kind/" + asset)
                .put("width", 1920).put("height", 2560).put("url", REDNOTE_MEDIA)));
        StreamResolver.Result namespaced = RedNoteResolver.parse(rednoteHtml(note), link, null);
        check(namespaced.photos.size() == 2 && namespaced.albumItems.size() == 2 &&
            namespaced.photos.get(0).urls.get(0).equals(
                "https://sns-img-hw.xhscdn.com/future_photo_kind/" + asset) &&
            namespaced.photos.get(1).urls.get(0).equals(
                "https://sns-img-hw.xhscdn.com/another/photo_kind/" + asset) &&
            namespaced.albumItems.get(0).index == 1 && namespaced.albumItems.get(1).index == 2,
            "RedNote original candidates preserve order across new safe asset namespaces");
        for (String unsafe : new String[]{"../" + asset, "x/../" + asset,
                "x/%2F" + asset, "x/" + asset + "?token=secret", "https://other/" + asset})
            check(RedNotePhotoPath.originalUrl(unsafe).isEmpty(),
                "Untrusted asset path cannot escape the original CDN");
        note.remove("imageList");
        expectNoMedia(() -> RedNoteResolver.parse(rednoteHtml(note), link, null));
        note.put("imageList", new JSONArray().put(new JSONObject().put("url", REDNOTE_MEDIA)));
        expectDifferentPost(() -> RedNoteResolver.parse(rednoteHtml(note),
            "https://www.rednote.com/discovery/item/6ae306f60000000007038cba", null));
    }

    private static void renamedMediaFields() throws Exception {
        String videoUrl = "https://cdn.example.test/future-video.mp4";
        String photoUrl = "https://sns-img-hw.xhscdn.com/future-photo.jpg";
        JSONObject futureVideo = new JSONObject().put("width", 1080).put("height", 1920)
            .put("nextPlaybackSchema", new JSONObject().put("sources", new JSONArray().put(videoUrl)))
            .put("cover", "https://cdn.example.test/cover.jpg");
        check(StreamResolver.hasPostMedia(new JSONObject().put("id", TIKTOK_ID)
            .put("video", futureVideo), false),
            "TikTok exact-post video survives a renamed playback field");
        futureVideo.put("relatedVideo", new JSONObject().put("source",
            "https://cdn.example.test/other-post.mp4"));
        JSONObject renamedVideoItem = new JSONObject().put("id", TIKTOK_ID)
            .put("futureVideoSchema", futureVideo)
            .put("recommendedVideo", new JSONObject().put("source",
                "https://cdn.example.test/recommended-post.mp4"));
        check(StreamResolver.hasPostMedia(renamedVideoItem, false),
            "TikTok finds a media-bearing direct video container after its name changes");
        StreamResolver.Result renamedVideo = StreamResolver.fromItem(renamedVideoItem,
            TIKTOK_ID, false, "invalid-page", "https://www.tiktok.com/@_/video/" + TIKTOK_ID,
            new CookieManager(null, CookiePolicy.ACCEPT_NONE), null);
        check(renamedVideo.candidates.size() == 1 &&
            renamedVideo.candidates.get(0).url.equals(videoUrl),
            "TikTok renamed video container does not include related or recommended media");
        JSONObject opaqueItem = new JSONObject().put("id", TIKTOK_ID)
            .put("futurePayload", futureVideo)
            .put("relatedPayload", new JSONObject().put("width", 1080)
                .put("height", 1920).put("source", "https://cdn.example.test/other-post.mp4"));
        check(StreamResolver.hasPostMedia(opaqueItem, false),
            "TikTok finds exact media in an opaque direct field");
        StreamResolver.Result opaqueVideo = StreamResolver.fromItem(opaqueItem,
            TIKTOK_ID, false, "invalid-page", "https://www.tiktok.com/@_/video/" + TIKTOK_ID,
            new CookieManager(null, CookiePolicy.ACCEPT_NONE), null);
        check(opaqueVideo.candidates.size() == 1 &&
            opaqueVideo.candidates.get(0).url.equals(videoUrl),
            "TikTok opaque direct field excludes related media");
        JSONObject foreignBranch = new JSONObject().put("id", "7708810139658128648")
            .put("width", 1080).put("height", 1920).put("source", videoUrl);
        check(!StreamResolver.hasPostMedia(new JSONObject().put("id", TIKTOK_ID)
            .put("futurePayload", foreignBranch), false),
            "TikTok opaque direct field rejects a different post ID");
        JSONObject onlyRelated = new JSONObject().put("id", TIKTOK_ID)
            .put("relatedVideo", new JSONObject().put("source",
                "https://cdn.example.test/other-post.mp4"));
        check(!StreamResolver.hasPostMedia(onlyRelated, false),
            "TikTok does not treat a related post as the requested video's media");
        expectNoMedia(() -> StreamResolver.fromItem(onlyRelated, TIKTOK_ID, false,
            "invalid-page", "https://www.tiktok.com/@_/video/" + TIKTOK_ID,
            new CookieManager(null, CookiePolicy.ACCEPT_NONE), null));
        String assetOne = "f7cf550d212e450e8db0190589ba292e";
        String assetTwo = "a6bf550d212e450e8db0190589ba292f";
        String firstPhotoUrl = "https://p16-sign.tiktokcdn-us.com/new-gallery/" +
            assetOne + "~tplv-small.jpeg";
        String secondPhotoUrl = "https://p16-sign.tiktokcdn-us.com/new-gallery/" +
            assetTwo + "~tplv-small.jpeg";
        JSONArray futureRows = new JSONArray()
            .put(new JSONObject().put("id", "9000000000000000001")
                .put("futureAsset", firstPhotoUrl))
            .put(new JSONObject().put("id", "9000000000000000002")
                .put("futureAsset", secondPhotoUrl));
        JSONObject renamedPhotos = new JSONObject().put("id", TIKTOK_ID)
            .put("opaqueAlbumContainer", new JSONObject().put("futureRows", futureRows));
        check(StreamResolver.hasPostMedia(renamedPhotos, true),
            "TikTok exact photo post survives renamed album container and row fields");
        StreamResolver.Result renamedAlbum = StreamResolver.fromItem(renamedPhotos,
            TIKTOK_ID, true, "invalid-page", "https://www.tiktok.com/@_/photo/" + TIKTOK_ID,
            new CookieManager(null, CookiePolicy.ACCEPT_NONE), null);
        check(renamedAlbum.photos.size() == 2 &&
            renamedAlbum.photos.get(0).urls.get(0).equals(firstPhotoUrl) &&
            renamedAlbum.photos.get(1).urls.get(0).equals(secondPhotoUrl) &&
            !renamedAlbum.photos.get(0).sourceId.isEmpty() &&
            !renamedAlbum.photos.get(0).sourceId.equals(renamedAlbum.photos.get(1).sourceId),
            "Renamed photo rows retain order and distinct durable asset identities");
        JSONObject relatedPhotos = new JSONObject().put("id", TIKTOK_ID)
            .put("recommendedPhotos", futureRows);
        check(!StreamResolver.hasPostMedia(relatedPhotos, true),
            "A related photo array cannot replace the exact post album");
        JSONObject foreignAlbum = new JSONObject().put("id", TIKTOK_ID)
            .put("opaqueAlbumContainer", new JSONObject()
                .put("postId", "7708810139658128648")
                .put("futureRows", futureRows));
        check(!StreamResolver.hasPostMedia(foreignAlbum, true),
            "A foreign-post photo container cannot replace the exact album");
        JSONObject ambiguousPhotos = new JSONObject().put("id", TIKTOK_ID)
            .put("opaqueAlbumContainer", new JSONObject().put("futureRows", futureRows))
            .put("otherAlbumContainer", new JSONObject().put("futureRows", new JSONArray()
                .put(new JSONObject().put("futureAsset", secondPhotoUrl))));
        check(!StreamResolver.hasPostMedia(ambiguousPhotos, true),
            "Ambiguous photo arrays must not silently select the wrong album");
        String renamedPhotoPage = "<script id=\"future-photo-data\">window.next=" +
            new JSONObject().put("payload", renamedPhotos) + ";</script>";
        check(StreamResolver.itemFromPage(renamedPhotoPage, "webapp.video-detail",
            null, TIKTOK_ID, true).optString("id").equals(TIKTOK_ID),
            "A renamed script and album field still resolve the exact TikTok photo post");
        JSONObject exactTikTok = new JSONObject().put("id", TIKTOK_ID).put("video", futureVideo);
        JSONObject renamedScope = new JSONObject().put("__DEFAULT_SCOPE__", new JSONObject()
            .put("future_detail_scope", new JSONObject().put("payload", exactTikTok)));
        String renamedPage = "<script id=\"__UNIVERSAL_DATA_FOR_REHYDRATION__\">" +
            renamedScope + "</script>";
        check(StreamResolver.itemFromPage(renamedPage, "webapp.video-detail", null,
            TIKTOK_ID, false).optString("id").equals(TIKTOK_ID),
            "TikTok exact post survives a renamed page-data scope");
        String renamedTikTokScript = "<script id=\"future-post-data\">window.future=" +
            new JSONObject().put("newPayload", exactTikTok) + ";</script>";
        check(StreamResolver.itemFromPage(renamedTikTokScript, "webapp.video-detail", null,
            TIKTOK_ID, false).optString("id").equals(TIKTOK_ID),
            "TikTok exact post survives a renamed script ID and assignment");
        String emptyKnownScript = "<script id=\"__UNIVERSAL_DATA_FOR_REHYDRATION__\">" +
            new JSONObject().put("__DEFAULT_SCOPE__", new JSONObject()) + "</script>";
        check(StreamResolver.itemFromPage(emptyKnownScript + renamedTikTokScript,
            "webapp.video-detail", null, TIKTOK_ID, false).optString("id").equals(TIKTOK_ID),
            "TikTok finds the exact post in another script when the known script loses its detail scope");
        String emptyDetailScript = "<script id=\"__UNIVERSAL_DATA_FOR_REHYDRATION__\">" +
            new JSONObject().put("__DEFAULT_SCOPE__", new JSONObject()
                .put("webapp.video-detail", new JSONObject().put("statusCode", 0))) +
            "</script>";
        check(StreamResolver.itemFromPage(emptyDetailScript + renamedTikTokScript,
            "webapp.video-detail", null, TIKTOK_ID, false).optString("id").equals(TIKTOK_ID),
            "TikTok finds the exact post after a successful but media-empty known scope");
        String staleDetailScript = "<script id=\"__UNIVERSAL_DATA_FOR_REHYDRATION__\">" +
            new JSONObject().put("__DEFAULT_SCOPE__", new JSONObject()
                .put("webapp.video-detail", new JSONObject().put("statusCode", 0)
                    .put("itemInfo", new JSONObject().put("itemStruct",
                        new JSONObject().put("id", "7708810139658128648")
                            .put("video", futureVideo))))) + "</script>";
        check(StreamResolver.itemFromPage(staleDetailScript + renamedTikTokScript,
            "webapp.video-detail", null, TIKTOK_ID, false).optString("id").equals(TIKTOK_ID),
            "TikTok ignores a stale known-scope post when another script carries the requested post");
        String sparseDetailScript = "<script id=\"__UNIVERSAL_DATA_FOR_REHYDRATION__\">" +
            new JSONObject().put("__DEFAULT_SCOPE__", new JSONObject()
                .put("webapp.video-detail", new JSONObject().put("statusCode", 0)
                    .put("itemInfo", new JSONObject().put("itemStruct",
                        new JSONObject().put("id", TIKTOK_ID))))) + "</script>";
        check(StreamResolver.itemFromPage(sparseDetailScript + renamedTikTokScript,
            "webapp.video-detail", null, TIKTOK_ID, false).optJSONObject("video") != null,
            "TikTok prefers exact media from another script over a sparse known-scope post");
        try {
            StreamResolver.itemFromPage(emptyDetailScript + renamedTikTokScript,
                "webapp.video-detail", null, "7708810139658128648", false);
            throw new AssertionError("TikTok mixed-script fallback accepted another post");
        } catch (Exception expected) {
            check(expected.getMessage().contains("video details"),
                "TikTok mixed-script fallback requires the requested ID");
        }
        String deniedDetailScript = emptyDetailScript.replace("\"statusCode\":0",
            "\"statusCode\":10249");
        try {
            StreamResolver.itemFromPage(deniedDetailScript + renamedTikTokScript,
                "webapp.video-detail", null, TIKTOK_ID, false);
            throw new AssertionError("TikTok mixed-script fallback bypassed a source rejection");
        } catch (Exception expected) {
            check(expected.getMessage().contains("10249"),
                "TikTok mixed-script fallback respects source rejection");
        }
        String bothRenamed = "<script id=\"future-post-data\">window.future=" +
            new JSONObject().put("futurePayload", renamedVideoItem) + ";</script>";
        check(StreamResolver.itemFromPage(bothRenamed, "webapp.video-detail", null,
            TIKTOK_ID, false).optString("id").equals(TIKTOK_ID),
            "TikTok exact post survives both renamed script and video container");
        try {
            StreamResolver.itemFromPage(renamedTikTokScript, "webapp.video-detail", null,
                "7708810139658128648", false);
            throw new AssertionError("TikTok renamed script accepted another post");
        } catch (Exception expected) {
            check(expected.getMessage().contains("public video data"),
                "TikTok renamed script still requires the requested ID");
        }
        try {
            StreamResolver.itemFromPage(renamedPage, "webapp.video-detail", null,
                "7708810139658128648", false);
            throw new AssertionError("TikTok wrapper fallback accepted another post");
        } catch (Exception expected) {
            check(expected.getMessage().contains("unavailable"),
                "TikTok wrapper fallback requires the requested post ID");
        }
        JSONObject rejectedScope = new JSONObject().put("__DEFAULT_SCOPE__", new JSONObject()
            .put("webapp.video-detail", new JSONObject().put("statusCode", 10249))
            .put("future_detail_scope", new JSONObject().put("payload", exactTikTok)));
        try {
            StreamResolver.itemFromPage("<script id=\"__UNIVERSAL_DATA_FOR_REHYDRATION__\">" +
                rejectedScope + "</script>", "webapp.video-detail", null, TIKTOK_ID, false);
            throw new AssertionError("TikTok explicit source rejection was bypassed");
        } catch (Exception expected) {
            check(expected.getMessage().contains("10249"),
                "TikTok explicit source status still stops fallback discovery");
        }
        JSONObject renamedRejection = new JSONObject().put("__DEFAULT_SCOPE__", new JSONObject()
            .put("future_detail_scope", new JSONObject().put("statusCode", 10249)
                .put("payload", exactTikTok)));
        try {
            StreamResolver.itemFromPage("<script id=\"__UNIVERSAL_DATA_FOR_REHYDRATION__\">" +
                renamedRejection + "</script>", "webapp.video-detail", null, TIKTOK_ID, false);
            throw new AssertionError("TikTok renamed rejection was bypassed");
        } catch (Exception expected) {
            check(expected.getMessage().contains("unavailable"),
                "TikTok renamed scope with explicit source status stays unavailable");
        }
        check(PublicMediaUrls.collect(futureVideo, PublicMediaUrls.Kind.VIDEO, 8).size() == 1,
            "Video discovery excludes the post cover");
        JSONObject mixedLabel = new JSONObject()
            .put("video_with_audio", videoUrl)
            .put("audio_only", "https://cdn.example.test/sound.m4a");
        check(PublicMediaUrls.collect(mixedLabel, PublicMediaUrls.Kind.VIDEO, 8)
            .equals(java.util.Collections.singletonList(videoUrl)),
            "A renamed muxed-video field is retained while an audio-only field is skipped");
        String tiktokPhotoUrl = "https://cdn.example.test/future-photo.jpg";
        JSONArray renamedImages = new JSONArray().put(new JSONObject()
            .put("imageWidth", 1920).put("imageHeight", 2560)
            .put("nextImageSchema", new JSONObject().put("sources",
                new JSONArray().put(tiktokPhotoUrl))));
        Method tiktokPhotos = StreamResolver.class.getDeclaredMethod("photoCandidates", JSONArray.class);
        tiktokPhotos.setAccessible(true);
        @SuppressWarnings("unchecked")
        List<StreamResolver.PhotoCandidate> discoveredPhotos =
            (List<StreamResolver.PhotoCandidate>) tiktokPhotos.invoke(null, renamedImages);
        check(discoveredPhotos.size() == 1 && discoveredPhotos.get(0).urls.contains(tiktokPhotoUrl),
            "TikTok ordered photo survives a renamed image field");

        JSONObject instagramVideo = new JSONObject().put("code", IG_CODE).put("pk", IG_ID)
            .put("media_type", 2).put("original_width", 1080).put("original_height", 1920)
            .put("nextPlaybackSchema", new JSONObject().put("sources", new JSONArray().put(videoUrl)));
        StreamResolver.Result video = parseModern(modernHtml(instagramVideo),
            "https://www.instagram.com/reel/" + IG_CODE + "/");
        check(video.candidates.size() == 1 && video.candidates.get(0).url.equals(videoUrl),
            "Instagram exact-post video survives a renamed playback field");
        String renamedInstagramPage = "<script data-sjs>" + new JSONObject()
            .put("future_media_wrapper", instagramVideo) + "</script>";
        StreamResolver.Result wrappedVideo = parseModern(renamedInstagramPage,
            "https://www.instagram.com/reel/" + IG_CODE + "/");
        check(wrappedVideo.candidates.size() == 1 &&
            wrappedVideo.candidates.get(0).url.equals(videoUrl),
            "Instagram exact post survives a renamed media wrapper");
        String renamedInstagramScript = "<script id=\"future-post-data\">window.future=" +
            new JSONObject().put("future_media_wrapper", instagramVideo) + ";</script>";
        StreamResolver.Result scriptVideo = parseModern(renamedInstagramScript,
            "https://www.instagram.com/reel/" + IG_CODE + "/");
        check(scriptVideo.candidates.size() == 1 && scriptVideo.candidates.get(0).url.equals(videoUrl),
            "Instagram exact post survives a renamed script attribute and assignment");
        JSONObject foreignNestedVideo = new JSONObject().put("code", IG_CODE).put("pk", IG_ID)
            .put("media_type", 2).put("opaquePayload", new JSONArray().put(new JSONObject()
                .put("pk", "4027504812815789039").put("futureStream", videoUrl)));
        expectNoMedia(() -> parseModern(modernHtml(foreignNestedVideo),
            "https://www.instagram.com/reel/" + IG_CODE + "/"));
        expectNoMedia(() -> parseModern(renamedInstagramPage.replace(IG_CODE, "otherCode"),
            "https://www.instagram.com/reel/" + IG_CODE + "/"));
        JSONObject renamedGate = new JSONObject().put("code", IG_CODE).put("pk", IG_ID)
            .put("gating_ruling", new JSONObject().put("gating_type", 3));
        String laterExactGate = "<script data-sjs>" + new JSONObject()
            .put("future_media_wrapper", renamedGate) + "</script>";
        try {
            parseModern(renamedInstagramScript + laterExactGate,
                "https://www.instagram.com/reel/" + IG_CODE + "/");
            throw new AssertionError("Instagram later exact-post gate was bypassed by earlier media");
        } catch (Exception expected) {
            check(expected.getMessage().contains("age-restricted"),
                "Instagram checks exact-post gates across all public scripts");
        }
        StreamResolver.Result otherGate = parseModern(renamedInstagramScript +
            laterExactGate.replace(IG_CODE, "otherCode"),
            "https://www.instagram.com/reel/" + IG_CODE + "/");
        check(otherGate.candidates.size() == 1 && otherGate.candidates.get(0).url.equals(videoUrl),
            "Instagram does not apply another post's gate to the requested post");
        try {
            parseModern("<script data-sjs>" + new JSONObject()
                .put("future_media_wrapper", renamedGate) + "</script>",
                "https://www.instagram.com/reel/" + IG_CODE + "/");
            throw new AssertionError("Instagram renamed age gate was bypassed");
        } catch (Exception expected) {
            check(expected.getMessage().contains("age-restricted"),
                "Instagram renamed wrapper keeps the exact-post age restriction");
        }
        try {
            parseModern("<script id=\"future-post-data\">window.future=" + new JSONObject()
                .put("future_media_wrapper", renamedGate) + ";</script>",
                "https://www.instagram.com/reel/" + IG_CODE + "/");
            throw new AssertionError("Instagram renamed script bypassed the exact age gate");
        } catch (Exception expected) {
            check(expected.getMessage().contains("age-restricted"),
                "Instagram renamed script keeps the exact-post age restriction");
        }

        JSONObject instagramPhoto = new JSONObject().put("code", IG_CODE).put("pk", IG_ID)
            .put("media_type", 1).put("original_width", 1920).put("original_height", 2560)
            .put("nextImageSchema", new JSONObject().put("sources", new JSONArray().put(photoUrl)));
        StreamResolver.Result photo = parseModern(modernHtml(instagramPhoto),
            "https://www.instagram.com/p/" + IG_CODE + "/");
        check(photo.photos.size() == 1 && photo.photos.get(0).urls.contains(photoUrl),
            "Instagram exact-post photo survives a renamed image field");

        JSONObject rednote = new JSONObject().put("noteId", REDNOTE_ID)
            .put("imageList", new JSONArray().put(new JSONObject()
                .put("width", 1920).put("height", 2560)
                .put("nextImageSchema", new JSONObject().put("sources",
                    new JSONArray().put(photoUrl)))));
        StreamResolver.Result rednotePhoto = RedNoteResolver.parse(rednoteHtml(rednote),
            "https://www.rednote.com/discovery/item/" + REDNOTE_ID, null);
        check(rednotePhoto.photos.size() == 1 && rednotePhoto.photos.get(0).urls.contains(photoUrl),
            "RedNote exact-post photo survives a renamed image field");
        String photoAsset = "0123456789abcdef0123456789abcdef01234567";
        String futureCdn = "https://media.futurecdn.example/" + photoAsset;
        JSONObject futureImage = new JSONObject().put("fileId", photoAsset)
            .put("width", 1920).put("height", 2560)
            .put("url", futureCdn + "?size=small")
            .put("opaqueNested", new JSONObject().put("noteId", "6ae306f60000000007038cba")
                .put("source", "https://media.futurecdn.example/foreign-photo.jpg"));
        JSONObject futurePhotoNote = new JSONObject().put("noteId", REDNOTE_ID)
            .put("imageList", new JSONArray().put(futureImage));
        StreamResolver.Result futurePhoto = RedNoteResolver.parse(rednoteHtml(futurePhotoNote),
            "https://www.rednote.com/discovery/item/" + REDNOTE_ID, null);
        check(futurePhoto.photos.get(0).urls.contains(futureCdn) &&
            futurePhoto.photos.get(0).urls.contains(futureCdn + "?size=small") &&
            !futurePhoto.photos.get(0).urls.contains(
                "https://media.futurecdn.example/foreign-photo.jpg"),
            "RedNote uses a new public photo CDN for the exact asset without borrowing a foreign note");
        check(RedNotePhotoPath.originalUrl(photoAsset,
            "https://media.futurecdn.example/another-asset?size=small").isEmpty() &&
            RedNotePhotoPath.originalUrl(photoAsset,
            "https://localhost/" + photoAsset).isEmpty(),
            "A future CDN original is inferred only from the matching safe asset path");
        JSONObject directFuturePhoto = new JSONObject().put("noteId", REDNOTE_ID)
            .put("imageList", new JSONArray().put(new JSONObject()
                .put("url", "https://media.futurecdn.example/direct-photo.webp")));
        check(RedNoteResolver.parse(rednoteHtml(directFuturePhoto),
            "https://www.rednote.com/discovery/item/" + REDNOTE_ID, null)
            .photos.get(0).urls.contains("https://media.futurecdn.example/direct-photo.webp"),
            "RedNote retains an exact image's public URL on a new CDN without an asset ID");
        String renamedRedNoteScript = "<script id=\"future-post-data\">window.future=" +
            new JSONObject().put("futureNoteWrapper", rednote) + ";</script>";
        StreamResolver.Result scriptPhoto = RedNoteResolver.parse(renamedRedNoteScript,
            "https://www.rednote.com/discovery/item/" + REDNOTE_ID, null);
        check(scriptPhoto.photos.size() == 1 && scriptPhoto.photos.get(0).urls.contains(photoUrl),
            "RedNote exact post survives a renamed script and state wrapper");
        String rednoteLink = "https://www.rednote.com/discovery/item/" + REDNOTE_ID;
        JSONObject staleNote = new JSONObject().put("noteId", "6ae306f60000000007038cba")
            .put("imageList", new JSONArray().put(new JSONObject().put("url", photoUrl)));
        StreamResolver.Result recoveredNote = RedNoteResolver.parse(rednoteHtml(staleNote) +
            renamedRedNoteScript, rednoteLink, null);
        check(recoveredNote.videoId.equals(REDNOTE_ID) && recoveredNote.photos.size() == 1,
            "RedNote ignores a stale known-script note when another script has the exact note");
        JSONObject sparseNote = new JSONObject().put("noteId", REDNOTE_ID)
            .put("imageList", new JSONArray());
        recoveredNote = RedNoteResolver.parse(rednoteHtml(sparseNote) +
            renamedRedNoteScript, rednoteLink, null);
        check(recoveredNote.photos.size() == 1 && recoveredNote.photos.get(0).urls.contains(photoUrl),
            "RedNote recovers exact media from another script after an empty known state");
        expectNoMedia(() -> RedNoteResolver.parse(renamedRedNoteScript,
            "https://www.rednote.com/discovery/item/6ae306f60000000007038cba", null));
        String rejectedRedNoteScript = "<script id=\"future-post-data\">window.future=" +
            new JSONObject().put("status_code", 1002).put("futureNoteWrapper", rednote) +
            ";</script>";
        expectNoMedia(() -> RedNoteResolver.parse(rejectedRedNoteScript,
            "https://www.rednote.com/discovery/item/" + REDNOTE_ID, null));
        check(PublicMediaUrls.collect(new JSONObject().put("user", new JSONObject()
            .put("avatar", photoUrl)).put("source", "http://example.test/no.jpg")
            .put("local", "https://127.0.0.1/private.jpg")
            .put("loopback", "https://localhost/private.jpg"),
            PublicMediaUrls.Kind.PHOTO, 8).isEmpty(),
            "Discovery excludes owner media and unsafe local links");
    }

    private static void encodedPageJson() throws Exception {
        JSONObject tiktok = new JSONObject().put("id", TIKTOK_ID).put("video",
            new JSONObject().put("playAddr", TIKTOK_MEDIA));
        String tiktokPage = jsonParsePage(new JSONObject().put("payload", tiktok).toString());
        check(StreamResolver.itemFromPage(tiktokPage, "webapp.video-detail", null,
            TIKTOK_ID, false).optString("id").equals(TIKTOK_ID),
            "TikTok finds an exact post in an encoded JSON.parse script");
        String encodedKnown = tiktokPage.replace("<script>",
            "<script id=\"__UNIVERSAL_DATA_FOR_REHYDRATION__\">");
        check(StreamResolver.itemFromPage(encodedKnown, "webapp.video-detail", null,
            TIKTOK_ID, false).optString("id").equals(TIKTOK_ID),
            "TikTok finds an exact post when the known script changes encoding");
        JSONObject rejected = new JSONObject().put("__DEFAULT_SCOPE__", new JSONObject()
            .put("webapp.video-detail", new JSONObject().put("statusCode", 10249)))
            .put("payload", tiktok);
        try {
            StreamResolver.itemFromPage(jsonParsePage(rejected.toString()),
                "webapp.video-detail", null, TIKTOK_ID, false);
            throw new AssertionError("TikTok encoded source rejection was bypassed");
        } catch (Exception expected) {
            check(expected.getMessage().contains("10249"),
                "TikTok encoded page still respects the source status");
        }
        try {
            StreamResolver.itemFromPage(tiktokPage, "webapp.video-detail", null,
                "7708810139658128648", false);
            throw new AssertionError("TikTok encoded page accepted another post");
        } catch (Exception expected) {
            check(expected.getMessage().contains("public video data"),
                "TikTok encoded page still requires the requested ID");
        }

        JSONObject instagram = new JSONObject().put("code", IG_CODE).put("pk", IG_ID)
            .put("media_type", 2).put("video_url", IG_MEDIA);
        String instagramPage = jsonParsePage(new JSONArray().put(
            new JSONObject().put("payload", instagram)).toString());
        StreamResolver.Result reel = parseModern(instagramPage,
            "https://www.instagram.com/reel/" + IG_CODE + "/");
        check(reel.candidates.size() == 1 && reel.candidates.get(0).url.equals(IG_MEDIA),
            "Instagram finds exact media in an encoded JSON array");
        expectNoMedia(() -> parseModern(instagramPage.replace(IG_CODE, "anotherCode"),
            "https://www.instagram.com/reel/" + IG_CODE + "/"));

        JSONObject rednote = new JSONObject().put("noteId", REDNOTE_ID)
            .put("imageList", new JSONArray().put(new JSONObject().put("url", REDNOTE_MEDIA)));
        String rednotePage = jsonParsePage(new JSONObject().put("payload", rednote).toString());
        StreamResolver.Result photo = RedNoteResolver.parse(rednotePage,
            "https://www.rednote.com/discovery/item/" + REDNOTE_ID, null);
        check(photo.photos.size() == 1 && photo.photos.get(0).urls.contains(REDNOTE_MEDIA),
            "RedNote finds exact media in an encoded JSON.parse script");
        expectNoMedia(() -> RedNoteResolver.parse(rednotePage,
            "https://www.rednote.com/discovery/item/6ae306f60000000007038cba", null));
    }

    private static String jsonParsePage(String json) {
        String quoted = new JSONArray().put(json).toString();
        return "<script>window.future=JSON.parse(" + quoted.substring(1, quoted.length() - 1) +
            ");</script>";
    }

    private static void rednoteVideoSchema() throws Exception {
        String link = "https://www.rednote.com/discovery/item/" + REDNOTE_ID;
        String clean = "https://sns-video-hw.xhscdn.com/stream/110/258/new_clean.mp4";
        String stamped = "https://sns-video-hw.xhscdn.com/stream/110/259/new_stamped.mp4";
        JSONObject future = new JSONObject().put("newCodec", new JSONArray()
            .put(new JSONObject().put("nextMuxedSource", clean)));
        JSONObject note = new JSONObject().put("noteId", REDNOTE_ID).put("type", "video")
            .put("futureVideoSchema", future)
            .put("futureMediaRecommendations", new JSONObject().put("otherPost",
                new JSONObject().put("nextMuxedSource",
                    "https://sns-video-hw.xhscdn.com/stream/110/258/other_post.mp4")));
        StreamResolver.Result discovered = RedNoteResolver.parse(rednoteHtml(note), link, null);
        check(discovered.candidates.size() == 1 && discovered.candidates.get(0).url.equals(clean),
            "RedNote clean video survives renamed containers without using recommended posts");
        note.remove("futureVideoSchema");
        note.put("opaquePayload", future);
        String opaquePage = "<script id=\"future-post-data\">window.future=" +
            new JSONObject().put("futureNoteWrapper", note) + ";</script>";
        StreamResolver.Result opaque = RedNoteResolver.parse(opaquePage, link, null);
        check(opaque.candidates.size() == 1 && opaque.candidates.get(0).url.equals(clean),
            "RedNote exact video survives an opaque field and renamed page script");
        expectNoMedia(() -> RedNoteResolver.parse(opaquePage,
            "https://www.rednote.com/discovery/item/6ae306f60000000007038cba", null));
        JSONObject foreignNote = new JSONObject().put("noteId", REDNOTE_ID).put("type", "video")
            .put("opaquePayload", new JSONObject()
                .put("noteId", "6ae306f60000000007038cba")
                .put("nextMuxedSource", clean));
        expectNoMedia(() -> RedNoteResolver.parse("<script>window.future=" +
            new JSONObject().put("futureNoteWrapper", foreignNote) + ";</script>", link, null));
        String key = "spectrum/1040g35830vr3bg1860005o6qr60o57fr83a7isg";
        future.put("newOriginContainer", new JSONObject().put("originVideoKey", key));
        StreamResolver.Result original = RedNoteResolver.parse(rednoteHtml(note), link, null);
        check(original.candidates.size() == 2 && original.candidates.get(0).variant.equals("origin") &&
            original.candidates.get(1).url.equals(clean),
            "RedNote original upload keeps priority under a renamed container");
        future.put("newCodec", new JSONArray().put(new JSONObject().put("nextMuxedSource", stamped)));
        future.remove("newOriginContainer");
        expectNoMedia(() -> RedNoteResolver.parse(rednoteHtml(note), link, null));
        future.put("newCodec", new JSONArray().put(new JSONObject()
            .put("nextMuxedSource", "https://sns-video-hw.xhscdn.com/unknown.mp4")));
        expectNoMedia(() -> RedNoteResolver.parse(rednoteHtml(note), link, null));
        String renamedAsset = "https://sns-video-hw.xhscdn.com/future_streams/clean.mp4";
        future.put("newCodec", new JSONArray().put(new JSONObject()
            .put("streamType", 258).put("nextMuxedSource", renamedAsset)));
        StreamResolver.Result declared = RedNoteResolver.parse(rednoteHtml(note), link, null);
        check(declared.candidates.size() == 1 && declared.candidates.get(0).url.equals(renamedAsset),
            "RedNote explicit clean type survives a renamed asset path and opaque field");
        future.put("newCodec", new JSONArray().put(new JSONObject()
            .put("streamType", 258).put("nextMuxedSource", stamped)));
        expectNoMedia(() -> RedNoteResolver.parse(rednoteHtml(note), link, null));
        future.put("newCodec", new JSONArray().put(new JSONObject()
            .put("streamType", 259).put("nextMuxedSource", renamedAsset)));
        expectNoMedia(() -> RedNoteResolver.parse(rednoteHtml(note), link, null));
        future.put("relatedPosts", new JSONObject().put("originVideoKey", key)
            .put("streamType", 258).put("nextMuxedSource", renamedAsset));
        expectNoMedia(() -> RedNoteResolver.parse(rednoteHtml(note), link, null));
        future.remove("relatedPosts");
        future.put("foreignPayload", new JSONObject()
            .put("noteId", "6ae306f60000000007038cba")
            .put("originVideoKey", key).put("nextMuxedSource", clean));
        expectNoMedia(() -> RedNoteResolver.parse(rednoteHtml(note), link, null));
    }

    private static void instagramModern() throws Exception {
        JSONObject post = new JSONObject().put("code", IG_CODE).put("pk", IG_ID)
            .put("media_type", 2).put("video_versions", new JSONArray().put(
                new JSONObject().put("url", IG_MEDIA).put("width", 1080).put("height", 1920)));
        String canonical = "https://www.instagram.com/reel/" + IG_CODE + "/";
        StreamResolver.Result absent = parseModern(modernHtml(post), canonical);
        check(absent.candidates.size() == 1 && absent.candidates.get(0).url.equals(IG_MEDIA),
            "Instagram modern video remains usable without descriptive fields");
        check(absent.profileName.isEmpty() && absent.accountId.isEmpty() &&
            absent.publishTimeSeconds == 0, "Instagram modern unknown fields stay unset");
        post.put("user", new JSONObject().put("username", "known.creator"));
        StreamResolver.Result partial = parseModern(modernHtml(post), canonical);
        check(partial.profileName.equals("known.creator") && partial.accountId.isEmpty() &&
            partial.candidates.size() == 1, "Instagram modern keeps partial metadata");
        post.remove("video_versions");
        expectNoMedia(() -> parseModern(modernHtml(post), canonical));
        post.put("video_versions", new JSONArray().put(new JSONObject().put("url", IG_MEDIA)));
        expectNoMedia(() -> parseModern(modernHtml(post).replace(IG_CODE, "anotherCode"), canonical));
    }

    private static void instagramLegacy() throws Exception {
        JSONObject post = new JSONObject().put("shortcode", IG_CODE).put("id", IG_ID)
            .put("is_video", true).put("video_url", IG_MEDIA);
        String canonical = "https://www.instagram.com/reel/" + IG_CODE + "/";
        StreamResolver.Result result = InstagramResolver.parse(legacyHtml(post), canonical, IG_CODE);
        check(result.candidates.size() == 1 && result.profileName.isEmpty() &&
            result.accountId.isEmpty(), "Instagram legacy video tolerates absent owner");
        post.remove("video_url");
        expectNoMedia(() -> InstagramResolver.parse(legacyHtml(post), canonical, IG_CODE));
        expectNoMedia(() -> InstagramResolver.parse(legacyHtml(null), canonical, IG_CODE));
        expectNoMedia(() -> InstagramResolver.parse(legacyHtml(new JSONObject()
            .put("shortcode", IG_CODE).put("id", IG_ID)), canonical, IG_CODE));
        post.put("video_url", IG_MEDIA).put("shortcode", "anotherCode");
        expectDifferentPost(() -> InstagramResolver.parse(legacyHtml(post), canonical, IG_CODE));
    }

    private static void instagramLegacyUnknownDate() throws Exception {
        long numericId = Long.MAX_VALUE;
        String alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";
        StringBuilder code = new StringBuilder();
        for (long value = numericId; value > 0; value /= 64)
            code.append(alphabet.charAt((int) (value % 64)));
        String shortcode = code.reverse().toString();
        String id = Long.toString(numericId);
        String canonical = "https://www.instagram.com/reel/" + shortcode + "/";
        JSONObject video = new JSONObject().put("shortcode", shortcode).put("id", id)
            .put("is_video", true).put("video_url", IG_MEDIA);
        StreamResolver.Result result = InstagramResolver.parse(legacyHtml(video), canonical, shortcode);
        check(result.videoId.equals(id) && result.candidates.size() == 1 &&
            result.publishTimeSeconds == 0 && result.profileName.isEmpty(),
            "Legacy video keeps exact media when its derived publish date is unusable");

        String cacheKey = Base64.getEncoder().encodeToString(id.getBytes(StandardCharsets.US_ASCII));
        String media = "https://cdn.example.test/photo.jpg?ig_cache_key=" + cacheKey;
        Method parse = InstagramResolver.class.getDeclaredMethod("parseSinglePhoto", String.class,
            String.class, String.class, String.class, String.class);
        parse.setAccessible(true);
        StreamResolver.Result photo = (StreamResolver.Result) parse.invoke(null,
            "<img src=\"" + media + "\">", "", "", canonical, shortcode);
        check(photo.videoId.equals(id) && photo.photos.size() == 1 &&
            photo.photos.get(0).urls.contains(media) && photo.publishTimeSeconds == 0,
            "Legacy photo keeps exact media when its derived publish date is unusable");
    }

    private static void instagramVideoRenditions() throws Exception {
        String canonical = "https://www.instagram.com/reel/" + IG_CODE + "/";
        StreamResolver.Result legacy = InstagramResolver.parse(legacyHtml(new JSONObject()
            .put("shortcode", IG_CODE).put("id", IG_ID).put("is_video", true)
            .put("video_url", IG_MEDIA)), canonical, IG_CODE);
        String largerUrl = IG_MEDIA + "?quality=1080";
        StreamResolver.Result modern = parseModern(modernHtml(new JSONObject()
            .put("code", IG_CODE).put("pk", IG_ID).put("media_type", 2)
            .put("video_versions", new JSONArray()
                .put(new JSONObject().put("url", IG_MEDIA).put("width", 720).put("height", 1280))
                .put(new JSONObject().put("url", largerUrl).put("width", 1080).put("height", 1920)))),
            canonical);
        StreamResolver.Result combined = InstagramResolver.withVideoRenditions(legacy, modern);
        check(combined.candidates.size() == 2 &&
            combined.candidates.get(1).url.equals(largerUrl),
            "Instagram exact modern rendition joins legacy video without repeating the URL");
        String dash = "<MPD><Period><AdaptationSet contentType='video'><Representation " +
            "width='1440' height='2560' bandwidth='3000000'><BaseURL>" +
            "https://cdn.example.test/paired-video.mp4</BaseURL></Representation></AdaptationSet>" +
            "<AdaptationSet contentType='audio'><Representation bandwidth='128000'>" +
            "<BaseURL>https://cdn.example.test/paired-audio.m4a</BaseURL></Representation>" +
            "</AdaptationSet></Period></MPD>";
        StreamResolver.Result paired = parseModern(modernHtml(new JSONObject()
            .put("code", IG_CODE).put("pk", IG_ID).put("media_type", 2)
            .put("video_dash_manifest", dash)
            .put("video_versions", new JSONArray().put(new JSONObject()
                .put("url", IG_MEDIA).put("width", 720).put("height", 1280)))), canonical);
        StreamResolver.Result pairedMerged = InstagramResolver.withVideoRenditions(legacy, paired);
        check(pairedMerged.candidates.size() == 2 &&
            pairedMerged.candidates.get(1).width == 1440 &&
            pairedMerged.candidates.get(1).audioUrl.endsWith("paired-audio.m4a"),
            "exact-post DASH video and audio join the direct fallback");
        StreamResolver.Result bothModernRoutes = InstagramResolver.withVideoRenditions(modern, paired);
        check(bothModernRoutes.candidates.size() == 3 &&
            bothModernRoutes.candidates.get(2).width == 1440 &&
            bothModernRoutes.candidates.get(2).audioUrl.endsWith("paired-audio.m4a"),
            "exact Reel and post routes retain the DASH pair beside direct renditions");
        StreamResolver.Result wrongPost = new StreamResolver.Result(modern.profileName,
            modern.accountId, "4027504812815789031", modern.coverUrl, modern.pageUrl,
            modern.postText, modern.publishTimeSeconds, modern.candidates, modern.photos,
            modern.cookies, modern.platform);
        check(InstagramResolver.withVideoRenditions(legacy, wrongPost) == legacy,
            "Instagram rendition from a different post must be rejected");
    }

    private static void instagramPhotoWithoutOwner() throws Exception {
        String key = Base64.getEncoder().encodeToString(IG_ID.getBytes(StandardCharsets.US_ASCII));
        String media = "https://cdn.example.test/photo.jpg?ig_cache_key=" + key;
        String html = "<img src=\"" + media + "\">";
        Method parse = InstagramResolver.class.getDeclaredMethod("parseSinglePhoto", String.class,
            String.class, String.class, String.class, String.class);
        parse.setAccessible(true);
        StreamResolver.Result result = (StreamResolver.Result) parse.invoke(null, html, "", "",
            "https://www.instagram.com/p/" + IG_CODE + "/", IG_CODE);
        check(result.photos.size() == 1 && result.photos.get(0).urls.contains(media) &&
            result.profileName.isEmpty() && result.accountId.isEmpty(),
            "Instagram photo keeps the exact cache-key media without owner metadata");
    }

    private static StreamResolver.Result parseModern(String html, String canonical) throws Exception {
        Method parse = InstagramResolver.class.getDeclaredMethod("parseModern", String.class,
            String.class, String.class, StreamResolver.Trace.class);
        parse.setAccessible(true);
        try { return (StreamResolver.Result) parse.invoke(null, html, canonical, IG_CODE, null); }
        catch (InvocationTargetException error) { throw (Exception) error.getCause(); }
    }

    private static String rednoteHtml(JSONObject note) {
        JSONObject state = new JSONObject().put("noteData", new JSONObject().put("data",
            new JSONObject().put("noteData", note)));
        return "<script>window.__INITIAL_STATE__=" + state + "</script>";
    }

    private static String modernHtml(JSONObject post) {
        JSONObject data = new JSONObject().put("xig_polaris_media",
            new JSONObject().put("if_not_gated_logged_out", post));
        return "<script data-sjs>" + data + "</script>";
    }

    private static String legacyHtml(JSONObject post) {
        JSONObject gql = new JSONObject();
        if (post != null) gql.put("shortcode_media", post);
        JSONObject data = new JSONObject().put("gql_data", gql);
        return "\"contextJSON\":" + JSONObject.quote(data.toString());
    }

    private interface Checked { void run() throws Exception; }

    private static void expectNoMedia(Checked check) throws Exception {
        try { check.run(); throw new AssertionError("Missing media was accepted"); }
        catch (Exception expected) {
            String message = expected.getMessage().toLowerCase(java.util.Locale.ROOT);
            check(message.contains("media") || message.contains("stream") ||
                message.contains("photos"), "No-media case has its own reason: " + message);
        }
    }

    private static void expectDifferentPost(Checked check) throws Exception {
        try { check.run(); throw new AssertionError("Different post was accepted"); }
        catch (Exception expected) {
            check(expected.getMessage().toLowerCase(java.util.Locale.ROOT).contains("different"),
                "Different identity must be reported");
        }
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
