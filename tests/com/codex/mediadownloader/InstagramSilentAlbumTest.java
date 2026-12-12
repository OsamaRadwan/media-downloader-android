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
        gate.put("pk", "4027504812815789039");
        check(modernError(gate).getMessage().equals(
            "Instagram exposed no usable public media for this post"),
            "a different post's age gate cannot explain this failure");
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
