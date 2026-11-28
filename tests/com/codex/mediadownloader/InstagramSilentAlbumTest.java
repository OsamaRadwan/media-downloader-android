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

    public static void main(String[] args) throws Exception {
        JSONObject product = product();
        StreamResolver.Result modern = parseModern(product);
        check(modern.albumItems.get(1).video.get(0).sourceSilent, "explicitly silent child is marked");
        check(!modern.albumItems.get(2).video.get(0).sourceSilent, "audible child stays strict");
        StreamResolver.Result legacy = legacy(PHOTO, SILENT, AUDIBLE, ID, "42");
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
        check(!parseModern(standalone).candidates.get(0).sourceSilent,
            "standalone video keeps its current audio requirement");
        System.out.println("InstagramSilentAlbumTest passed");
    }

    private static JSONObject product() {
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
        Method method = InstagramResolver.class.getDeclaredMethod("parseModern", String.class,
            String.class, String.class, StreamResolver.Trace.class);
        method.setAccessible(true);
        try { return (StreamResolver.Result) method.invoke(null,
            "<script data-sjs>" + data + "</script>", URL, CODE, null); }
        catch (java.lang.reflect.InvocationTargetException error) { throw (Exception) error.getCause(); }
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

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
