package com.codex.mediadownloader;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;
import static com.codex.mediadownloader.PublicSourcesTest.*;
import static com.codex.mediadownloader.PublicSource.BLUESKY;
import static com.codex.mediadownloader.StreamResolver.*;

public final class BlueskyResolverTest {
    private static final String DID = "did:plc:abcdefghijklmnopqrstuvwx";
    private static final String KEY = "3n4purciuxk24";
    private static final String LINK = "https://bsky.app/profile/sample.example/post/" + KEY;
    private static final String PAGE = LINK.replace("sample.example", DID);
    private static final String ONE = "bafkreibm6jg3ux5qumhcn2b3flc3tyu6dmlb4xa7u5bf44yegnrjhc4yeq";
    private static final String TWO = "bafkreignfq7wxqtstmmdjevoaw5jhknlnzx2a2vbka7bk2cmzfbupsknzi";
    private static final String BLOB = "{\"$type\":\"blob\",\"ref\":{\"$link\":\"" + ONE +
        "\"},\"mimeType\":\"image/jpeg\",\"size\":5}";
    private static final String IMAGES = "{\"$type\":\"app.bsky.embed.images\",\"images\":[{\"image\":" + BLOB +
        "},{\"image\":" + BLOB.replace(ONE, TWO) + "}]}";
    private static final String VIDEO = "{\"$type\":\"app.bsky.embed.video\",\"aspectRatio\":{\"width\":16,\"height\":9}," +
        "\"video\":" + BLOB.replace("image/jpeg", "video/mp4") + "}";

    private static String response(String embed) {
        return "{\"posts\":[{\"uri\":\"at://" + DID + "/app.bsky.feed.post/" + KEY + "\",\"author\":{\"did\":\"" +
            DID + "\",\"handle\":\"sample.example\"},\"record\":{\"$type\":\"app.bsky.feed.post\"," +
            "\"createdAt\":\"2025-08-01T19:01:10.928Z\",\"text\":\"Full post #photo\",\"embed\":" + embed + "}}]}";
    }

    public static void main(String[] args) throws Exception {
        PublicLink handle = link(BLUESKY, LINK.replace("sample", "Sample") + "?utm_source=drop", LINK);
        PublicLink stable = link(BLUESKY, PAGE.replace(":", "%3A").replace("https%3A", "https:"), PAGE);
        check(handle.unresolved && !handle.needsRedirect() && !stable.unresolved, "Resolve handle before submission");
        check(PublicLink.parse(LINK.replace("sample.example","127.0.0.1")) == null &&
            PublicLink.parse(LINK.replace(KEY, "..")) == null && PublicLink.parse(LINK.replace("bsky.app",
            "bsky.app.invalid")) == null, "Handle and page limits");
        check(!stable.key().equals(PublicLink.parse(PAGE.replace("plc:a", "plc:b")).key()),
            "Two authors with the same record key are different downloads");
        String observed = SourceControlCatalog.profile(BLUESKY.packageName)
            .selectionKey("", "Current post link: " + LINK, "");
        check(!observed.isEmpty() && MediaLinks.agrees(observed, handle.key()) &&
            !MediaLinks.agrees(observed, MediaLinks.key(LINK.replace(KEY, "3different"))) &&
            !MediaLinks.agrees(observed, MediaLinks.key(LINK.replace("sample", "other"))),
            "A visible handle and key reject another post before submission");
        Result album = BlueskyResolver.parse(handle, DID, new JSONObject(response(IMAGES)));
        PublicResolver.validate(handle, album, 2);
        rejects(() -> PublicResolver.validate(PublicLink.parse(LINK.replace(KEY, "3other")), album, 2));
        check(album.pageUrl.equals(PAGE) && album.videoId.equals(stable.id) && album.profileName.equals("sample.example") &&
            album.publishTimeSeconds > 0, "Save a verified stable permalink and original handle");
        check(album.photos.size() == 2 && album.photos.get(0).urls.get(0).endsWith(ONE) &&
            album.photos.get(1).urls.get(0).endsWith(TWO), "Only the original image references in order");
        String own = "{\"$type\":\"app.bsky.embed.recordWithMedia\",\"record\":" + IMAGES + ",\"media\":" + VIDEO + "}";
        Result movie = BlueskyResolver.parse(stable, DID, new JSONObject(response(own)));
        check(movie.candidates.size() == 1 && movie.candidates.get(0).url.endsWith(ONE) &&
            movie.candidates.get(0).width == 0 && movie.photos.isEmpty(), "Ignore a quoted post and presentation ratio");
        rejects(() -> BlueskyResolver.parse(handle, DID, new JSONObject(response(IMAGES).replace(KEY, "3abc2222"))));
        rejects(() -> BlueskyResolver.parse(handle, DID, new JSONObject(response(IMAGES).replace("sample.example", "other.example"))));
        rejects(() -> BlueskyResolver.parse(handle, DID, new JSONObject(response(IMAGES).replace("plc:a", "plc:b"))));
        rejects(() -> BlueskyResolver.parse(handle, DID, new JSONObject(response(IMAGES).replace(TWO, "invalid"))));
        rejects(() -> BlueskyResolver.parse(stable, DID, new JSONObject(response("{\"$type\":\"app.bsky.embed.external\"}"))));
        rejects(() -> BlueskyResolver.parse(stable, DID, new JSONObject(response(VIDEO)
            .replace("\"author\":", "\"embed\":{\"cid\":\"" + TWO + "\"},\"author\":"))));
        rejects(() -> BlueskyResolver.parse(stable, DID, new JSONObject(response(IMAGES)
            .replace("\"author\":", "\"embed\":{\"images\":[{}]},\"author\":"))));
        checkOriginal();
        System.out.println("BlueskyResolverTest passed");
    }

    private static void checkOriginal() throws Exception {
        String blob = BlueskyBlob.url(DID, ONE);
        File body = File.createTempFile("original", ".bin");
        try {
            try (FileOutputStream out = new FileOutputStream(body)) { out.write("hello".getBytes(StandardCharsets.UTF_8)); }
            BlueskyBlob.verify(blob, body);
            rejects(() -> BlueskyBlob.verify(blob.replace(ONE, TWO), body));
            try (FileOutputStream out = new FileOutputStream(body, true)) { out.write(1); }
            rejects(() -> BlueskyBlob.verify(blob, body));
        } finally {
            if (!body.delete()) throw new IOException("Test scratch cleanup failed");
        }
        String target = "https://pds-us-east-host-bsky-network-public.11111111111111111111111111111111.r2.cloudflarestorage.com" +
            "/blocks/" + DID.replace(":", "%3A") + "/" + ONE + "?temporary=drop";
        check(BLUESKY.media(blob) && BLUESKY.media(target) && !BLUESKY.media(target.replace("bsky-network","other")) &&
            !BLUESKY.media(blob.replace("sync.getBlob", "other")), "Only the public blob endpoint and storage path");
        for (String next : new String[] {target.replace(ONE, TWO), target.replace("plc%3Aa", "plc%3Ab")}) {
            Response first = new Response(new URL(blob), 302, "", next);
            first.setReadTimeout(200);
            rejects(() -> PublicMediaRedirects.open(first, PAGE, u -> {
                throw new AssertionError("An unrelated blob was contacted");
            }));
        }
    }
}
