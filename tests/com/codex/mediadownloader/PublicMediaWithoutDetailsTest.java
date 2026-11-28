package com.codex.mediadownloader;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.util.Base64;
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
        rednote();
        instagramModern();
        instagramLegacy();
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
        expectNoMedia(() -> StreamResolver.fromItem(new JSONObject().put("id", TIKTOK_ID),
            TIKTOK_ID, false, page, page,
            new CookieManager(null, CookiePolicy.ACCEPT_NONE), null));
        expectDifferentPost(() -> StreamResolver.fromItem(item, "7708810139658128648", false,
            page, page, new CookieManager(null, CookiePolicy.ACCEPT_NONE), null));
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
        note.remove("imageList");
        expectNoMedia(() -> RedNoteResolver.parse(rednoteHtml(note), link, null));
        note.put("imageList", new JSONArray().put(new JSONObject().put("url", REDNOTE_MEDIA)));
        expectDifferentPost(() -> RedNoteResolver.parse(rednoteHtml(note),
            "https://www.rednote.com/discovery/item/6ae306f60000000007038cba", null));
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
