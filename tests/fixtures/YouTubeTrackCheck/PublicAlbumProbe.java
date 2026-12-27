package com.codex.mediadownloader;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import androidx.exifinterface.media.ExifInterface;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/** Offline checks for Douyin, Reddit and Threads. No network permission, application hooks or accounts.
 * The URL handler lives only in this isolated instrumentation process. Each test owns its MediaStore rows. */
public final class PublicAlbumProbe extends Instrumentation {
    private static final String ID = "7100000000000000123";
    private static final String PAGE = "https://www.douyin.com/note/" + ID;
    private static final String REPLY = "https://i.redd.it/secondreply23";
    private static final int[] WIDTH = {1440, 1248, 1080};
    private static final int[] HEIGHT = {960, 1664, 1080};
    private static final int[] COLOR = {0xff3475db, 0xffdb5734, 0xff6bcd49};
    private final Map<String, byte[]> data = new LinkedHashMap<>();
    private int full, ranged, removed;
    private int threadReads, threadImages;
    private int replyHeaders, replyTransfers;
    private boolean secondAvailable;

    @Override public void onCreate(Bundle args) { super.onCreate(args); start(); }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            Context context = new ContextWrapper(getTargetContext()) {
                @Override public Object getSystemService(String name) {
                    return Context.CONNECTIVITY_SERVICE.equals(name) ? null : super.getSystemService(name);
                }
            };
            URL.setURLStreamHandlerFactory(protocol -> "https".equals(protocol) ? new URLStreamHandler() {
                @Override protected URLConnection openConnection(URL url) { return new Local(url); }
            } : null);
            test(context, result);
            check(removed == WIDTH.length, "Test media cleanup");
            testReddit(context, result);
            check(removed == WIDTH.length + 2, "Reddit gallery cleanup");
            testReply(context, result);
            check(removed == WIDTH.length + 3, "Reddit reply cleanup");
            testThreads(context, result);
            check(removed == WIDTH.length + 3 + ThreadsResolverTest.sampleSizes().length, "Threads cleanup");
            testOlderPost(context, result);
            check(removed == WIDTH.length + 5 + ThreadsResolverTest.sampleSizes().length, "Older photo cleanup");
            result.putInt("failures", 0);
            finish(Activity.RESULT_OK, result);
        } catch (Throwable failure) {
            result.putInt("failures", 1);
            result.putString("failure", android.util.Log.getStackTraceString(failure));
            finish(Activity.RESULT_CANCELED, result);
        }
    }

    private byte[] image(int w, int h, int color) {
        Bitmap bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        try {
            bitmap.eraseColor(color);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, bytes), "Generate original photo");
            return bytes.toByteArray();
        } finally { bitmap.recycle(); }
    }

    private void createNote() throws Exception {
        JSONArray images = new JSONArray();
        for (int i = 0; i < WIDTH.length; i++) {
            String prefix = "https://p3-sign.douyinpic.com/" + i;
            data.put(prefix + "/preview", image(WIDTH[i] / 4, HEIGHT[i] / 4, 0xff000000));
            data.put(prefix + "/original", image(WIDTH[i], HEIGHT[i], COLOR[i]));
            JSONArray urls = new JSONArray().put(prefix + "/preview").put(prefix + "/original");
            images.put(new JSONObject().put("uri", "asset" + i).put("width", WIDTH[i])
                .put("height", HEIGHT[i]).put("url_list", urls));
        }
        JSONObject item = new JSONObject().put("aweme_id", ID).put("aweme_type", 2)
            .put("images", images).put("image_count", images.length()).put("desc", "Album #fixture")
            .put("author", new JSONObject().put("unique_id", "MediaTest").put("uid", "710000001234"))
            .put("video", new JSONObject().put("play_addr", new JSONObject()
                .put("url_list", new JSONArray().put("https://v.douyinvod.com/slideshow"))));
        JSONObject response = new JSONObject().put("item_list", new JSONArray().put(item));
        JSONObject slot = new JSONObject().put("itemId", ID).put("videoInfoRes", response);
        JSONObject routes = new JSONObject().put("loaderData", new JSONObject().put("note_(id)/page", slot));
        String html = "<script>window._ROUTER_DATA = " + routes + ";</script>";
        data.put("https://www.iesdouyin.com/share/note/" + ID + "/", html.getBytes(StandardCharsets.UTF_8));
    }

    private void test(Context context, Bundle result) throws Exception {
        createNote();
        StreamResolver.Result album = PublicResolver.resolve(PAGE + "?from=fixture", null);
        check(album.photos.size() == WIDTH.length && album.candidates.isEmpty(), "Photo list");
        DownloadStore.Entry entry = new DownloadStore.Entry(902701);
        entry.sourceUrl = SourcePostUrl.forResolved(album.platform, album.profileName, album.videoId, album.pageUrl);
        check(PAGE.equals(entry.sourceUrl), "Clean post link");
        try {
            AlbumTransfer.Summary first = AlbumTransfer.download(context, album, entry, (a,b,c,d) -> {}, null);
            check(first.complete == 2 && first.failed == 1 && entry.photos.get(1).savedUri.isEmpty(),
                "Reject the undersized second photo and retain both good originals");
            String firstFile = entry.photos.get(0).savedUri, lastFile = entry.photos.get(2).savedUri;
            int before = full;
            secondAvailable = true;
            AlbumTransfer.Summary retry = AlbumTransfer.download(context, album, entry, (a,b,c,d) -> {}, null);
            check(retry.complete == WIDTH.length && retry.failed == 0 && full == before + 1 &&
                entry.photos.get(0).savedUri.equals(firstFile) && entry.photos.get(2).savedUri.equals(lastFile),
                "Retry only the missing photo");
            for (int i = 0; i < WIDTH.length; i++) {
                DownloadStore.Entry.Photo photo = entry.photos.get(i);
                Uri uri = Uri.parse(photo.savedUri);
                check(SavedMedia.matchesSelected(context, uri, photo.fileName, photo.bytes), "File and size");
                try (InputStream input = context.getContentResolver().openInputStream(uri)) {
                    Bitmap read = BitmapFactory.decodeStream(input);
                    check(read != null && read.getWidth() == WIDTH[i] && read.getHeight() == HEIGHT[i] &&
                        read.getPixel(0, 0) == COLOR[i], "Saved file content, size and order " + i);
                    read.recycle();
                }
                try (InputStream input = context.getContentResolver().openInputStream(uri)) {
                    String xmp = new ExifInterface(input).getAttribute(ExifInterface.TAG_XMP);
                    check(xmp != null && xmp.contains(PAGE) && xmp.contains("fixture") && !xmp.contains("?from="),
                        "Clean link and caption " + i);
                }
            }
            result.putString("album", "1440x960,1248x1664,1080x1080; ordered, clean XMP, identity checked");
            result.putInt("byteRanges", ranged);
            result.putInt("retryFiles", full - before);
        } finally {
            for (DownloadStore.Entry.Photo photo : entry.photos)
                if (!photo.savedUri.isEmpty()) removed += context.getContentResolver()
                    .delete(Uri.parse(photo.savedUri), null, null);
            result.putInt("removedTestRows", removed);
        }
    }

    private static byte[] bytes(InputStream source) throws Exception {
        try (InputStream stream = source; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int size;
            while ((size = stream.read(buffer)) != -1) out.write(buffer, 0, size);
            return out.toByteArray();
        }
    }

    private static final class LocalService extends DownloadService {
        LocalService(Context base) { attachBaseContext(base); }
    }

    private void checkRetryAlias(Context context, StreamResolver.Result post,
            DownloadStore.Entry album, Bundle report) throws Exception {
        DownloadStore.Entry failed = new DownloadStore.Entry(902703);
        failed.shareUrl = "https://www.reddit.com/r/example/s/AbC1234567";
        failed.state = "failed";
        album.videoId = post.videoId;
        album.shareUrl = album.sourceUrl;
        album.mediaType = "album";
        album.state = "complete";
        LocalService service = new LocalService(context);
        try {
            check(DownloadStore.save(context, failed, true), "Unresolved failed request");
            check(DownloadStore.save(context, album, true), "Save canonical gallery");
            DownloadStore.Entry retry = DownloadStore.find(context, failed.id);
            retry.state = "resolving";
            int received = full;
            DownloadService.Duplicate other = service.claimResolved(retry, post, true);
            check(other != null && other.entry.id == album.id && other.present && !other.active,
                "Failed alias must find the saved gallery after resolving");
            check(full == received && retry.videoId.isEmpty(), "Do not start another gallery transfer");
            album.photos.get(1).bytes++;
            check(DownloadStore.save(context, album, true), "Change expected byte count");
            other = service.claimResolved(retry, post, true);
            check(other != null && other.entry.id == album.id && !other.present && !other.active,
                "Wrong size must redirect to restore the incomplete album");
            DownloadStore.delete(context, album.id);
            check(service.claimResolved(retry, post, true) == null, "First successful resolution can proceed");
            DownloadStore.Entry claimed = DownloadStore.find(context, retry.id);
            check(post.videoId.equals(claimed.videoId) && "album".equals(claimed.mediaType) &&
                album.sourceUrl.equals(claimed.sourceUrl), "Persist identity and type together");
            report.putString("aliasRetry", "saved gallery blocked, wrong size repairable, fresh identity recorded");
        } finally {
            DownloadStore.delete(context, failed.id);
            DownloadStore.delete(context, album.id);
        }
    }

    private void testReddit(Context context, Bundle result) throws Exception {
        String page = "https://www.reddit.com/comments/1fixture/";
        String picture = "https://i.redd.it/picture1.png";
        String animation = "https://i.redd.it/animated2.gif";
        byte[] gif = bytes(context.getAssets().open("gallery.gif"));
        data.put(picture, image(1280, 720, COLOR[0]));
        data.put(animation, gif);
        JSONObject sources = new JSONObject()
            .put("picture1", new JSONObject().put("s", new JSONObject().put("x", 1280).put("y", 720).put("u", picture)))
            .put("animated2", new JSONObject().put("s", new JSONObject().put("x", 320).put("y", 180).put("gif", animation)));
        JSONArray order = new JSONArray().put(new JSONObject().put("media_id", "animated2"))
            .put(new JSONObject().put("media_id", "picture1"));
        JSONObject gallery = new JSONObject().put("id", "1fixture").put("name", "t3_1fixture")
            .put("title", "Animated #fixture").put("author", "MediaTest")
            .put("gallery_data", new JSONObject().put("items", order)).put("media_metadata", sources);
        JSONObject listing = new JSONObject().put("data", new JSONObject().put("children",
            new JSONArray().put(new JSONObject().put("kind", "t3").put("data", gallery))));
        data.put("https://www.reddit.com/by_id/t3_1fixture.json?raw_json=1",
            listing.toString().getBytes(StandardCharsets.UTF_8));
        StreamResolver.Result post = PublicResolver.resolve(page + "?share_id=discard", null);
        DownloadStore.Entry entry = new DownloadStore.Entry(902702);
        entry.sourceUrl = SourcePostUrl.forResolved(post.platform, post.profileName, post.videoId, post.pageUrl);
        check(page.equals(entry.sourceUrl), "Reddit permalink");
        try {
            AlbumTransfer.Summary saved = AlbumTransfer.download(context, post, entry, (a,b,c,d) -> {}, null);
            check(saved.complete == 2 && saved.failed == 0, "Reddit gallery did not complete");
            DownloadStore.Entry.Photo first = entry.photos.get(0), second = entry.photos.get(1);
            check(first.fileName.endsWith(".gif") && first.mime.equals("image/gif") &&
                first.width == 320 && first.height == 180, "Animation type or order");
            byte[] file = bytes(context.getContentResolver().openInputStream(Uri.parse(first.savedUri)));
            check(java.util.Arrays.equals(gif, file), "GIF data changed");
            android.graphics.ImageDecoder.Source coded = android.graphics.ImageDecoder.createSource(
                java.nio.ByteBuffer.wrap(file));
            check(android.graphics.ImageDecoder.decodeDrawable(coded) instanceof android.graphics.drawable.AnimatedImageDrawable,
                "Saved file no longer animates");
            check(second.fileName.endsWith(".png") && second.width == 1280 && second.height == 720,
                "Still photo type or order");
            try (InputStream in = context.getContentResolver().openInputStream(Uri.parse(second.savedUri))) {
                String xmp = new ExifInterface(in).getAttribute(ExifInterface.TAG_XMP);
                check(xmp != null && xmp.contains(page) && !xmp.contains("discard"), "Reddit image metadata");
            }
            checkRetryAlias(context, post, entry, result);
            result.putString("reddit", "320x180 animated GIF unchanged, 1280x720 PNG, correct order and clean XMP");
        } finally {
            for (DownloadStore.Entry.Photo photo : entry.photos)
                if (!photo.savedUri.isEmpty()) removed += context.getContentResolver()
                    .delete(Uri.parse(photo.savedUri), null, null);
            result.putInt("removedTestRows", removed);
        }
    }

    private void testReply(Context context, Bundle result) throws Exception {
        // The preceding gallery's blue picture is a valid but incorrect selection.
        String alias = "https://www.reddit.com/r/fixture/s/alias75438";
        String original = REPLY + ".png";
        data.put(REPLY + ".jpeg", new byte[0]);
        data.put(original, image(1359, 1600, COLOR[1]));
        RedditReplyShare flow = new RedditReplyShare();
        flow.menu("Comment by first, 2 days ago, ![img](picture1)", 10, 1);
        flow.menu("Comment by second, 1 day ago, ![img](secondreply23)", 10, 200);
        flow.sheet(10, 300);
        flow.loadingPreview(31, 350);
        flow.preview(alias + "?utm_source=discard", 31, 400);
        String selection = flow.consume(alias, 500);
        check(REPLY.equals(selection) && alias.equals(flow.consume(alias, 501)), "One selected reply only");
        StreamResolver.Result post = PublicResolver.resolve(selection, null);
        DownloadStore.Entry entry = new DownloadStore.Entry(902704);
        entry.sourceUrl = SourcePostUrl.forResolved(post.platform, post.profileName, post.videoId, post.pageUrl);
        check(original.equals(entry.sourceUrl) && post.albumItems.size() == 1, "Wrong resolved reply");
        try {
            AlbumTransfer.Summary saved = AlbumTransfer.download(context, post, entry, (a,b,c,d) -> {}, null);
            check(saved.complete == 1 && saved.failed == 0 && replyHeaders == 2 && replyTransfers == 1,
                "Two header checks and one full reply transfer");
            DownloadStore.Entry.Photo photo = entry.photos.get(0);
            Uri uri = Uri.parse(photo.savedUri);
            check(SavedMedia.matchesSelected(context, uri, photo.fileName, photo.bytes), "Saved reply file and size");
            try (InputStream in = context.getContentResolver().openInputStream(uri)) {
                Bitmap bitmap = BitmapFactory.decodeStream(in);
                check(bitmap != null && bitmap.getWidth() == 1359 && bitmap.getHeight() == 1600 &&
                    bitmap.getPixel(679, 800) == COLOR[1], "Selected reply pixels and dimensions");
                bitmap.recycle();
            }
            try (InputStream in = context.getContentResolver().openInputStream(uri)) {
                String xmp = new ExifInterface(in).getAttribute(ExifInterface.TAG_XMP);
                check(xmp != null && xmp.contains(original) && !xmp.contains("picture1") &&
                    !xmp.contains("discard") && !xmp.contains("alias75438"), "Clean reply link");
            }
            result.putString("redditReply", "selected second reply, 1359x1600 PNG, two HEADs, one transfer, clean XMP");
        } finally {
            for (DownloadStore.Entry.Photo photo : entry.photos)
                if (!photo.savedUri.isEmpty()) removed += context.getContentResolver()
                    .delete(Uri.parse(photo.savedUri), null, null);
            result.putInt("removedTestRows", removed);
        }
    }

    private void testOlderPost(Context context, Bundle result) throws Exception {
        String source = RedditPostIndexTest.SOURCE, detail = RedditPostIndexTest.DETAIL;
        String picture = "https://i.redd.it/oldimage123.png";
        String current = RedditPostIndexTest.current();
        RedditPostIndexTest.remember(context.getCacheDir(), current + RedditPostIndexTest.older());
        data.put(source, current.getBytes(StandardCharsets.UTF_8));
        data.put(detail, RedditPostIndexTest.original().replace(RedditResolverTest.PIC, picture)
            .getBytes(StandardCharsets.UTF_8));
        data.put(picture, image(1420, 1030, COLOR[2]));
        DownloadStore.Entry entry = new DownloadStore.Entry(902706);
        entry.redditSelection = RedditPostIndexTest.feed().encode();
        entry.shareUrl = RedditPostIndexTest.SHORT;
        check(DownloadStore.save(context, entry, true), "Save older job");
        try {
            entry = DownloadStore.find(context, entry.id);
            StreamResolver.Result post = PublicResolver.resolve(entry.shareUrl, null, link -> {
                throw new AssertionError("No browser on a prior public match");
            }, RedditSelection.decode(entry.redditSelection), new RedditPostIndex(context.getCacheDir()));
            entry.sourceUrl = SourcePostUrl.forResolved(post.platform, post.profileName, post.videoId, post.pageUrl);
            check(RedditResolverTest.LINK.equals(entry.sourceUrl), "Earlier post ID only");
            AlbumTransfer.Summary saved = AlbumTransfer.download(context, post, entry, (a,b,c,d) -> {}, null);
            check(saved.complete == 1 && saved.failed == 0, "One newly saved photo from prior listing");
            DownloadStore.Entry.Photo photo = entry.photos.get(0);
            Uri uri = Uri.parse(photo.savedUri);
            check(SavedMedia.matchesSelected(context, uri, photo.fileName, photo.bytes), "File name and byte count");
            try (InputStream in = context.getContentResolver().openInputStream(uri)) {
                Bitmap bitmap = BitmapFactory.decodeStream(in);
                check(bitmap != null && bitmap.getWidth() == 1420 && bitmap.getHeight() == 1030 &&
                    bitmap.getPixel(710, 515) == COLOR[2], "Earlier post pixels");
                bitmap.recycle();
            }
            try (InputStream in = context.getContentResolver().openInputStream(uri)) {
                String xmp = new ExifInterface(in).getAttribute(ExifInterface.TAG_XMP);
                check(xmp != null && xmp.contains(entry.sourceUrl) && !xmp.contains("AbCdEf") &&
                    !xmp.contains("2abcd34"), "Clean earlier post metadata");
            }
            result.putString("redditOlder", "previous listing, new selection, verified 1420x1030 PNG and XMP");
            entry.shareUrl = DownloadRetry.verifiedPost(entry.shareUrl, post.readUrl, post.videoId);
            entry.videoId = post.videoId;
            entry.postTitle = post.postText.title;
            entry.publishTimeSeconds = post.publishTimeSeconds;
            entry.profileName = post.profileName;
            entry.redditSelection = "";
            entry.state = "complete";
            check(DownloadStore.save(context, entry, true), "Save verified history");
            check(context.getContentResolver().delete(uri, null, null) == 1, "Remove only our test output");
            removed++;
            RedditPostIndex fresh = new RedditPostIndex(new java.io.File(context.getCacheDir(), "cold"),
                (selection, now) -> DownloadStore.redditPosts(context, selection, now));
            StringBuilder events = new StringBuilder();
            StreamResolver.Result recovered = PublicResolver.resolve(RedditPostIndexTest.SHORT,
                (module, event) -> events.append(event), link -> {
                    throw new AssertionError("No browser for a verified saved post");
                }, RedditPostIndexTest.feed(), fresh);
            check(events.indexOf("result=saved_post") >= 0 && events.indexOf("result=verified") >= 0 &&
                recovered.videoId.equals(post.videoId), "History identifies the same post after cache eviction");
            // Match DownloadService's retry intake. AlbumTransfer skips entries that still have a URI.
            photo.savedUri = SavedMedia.resolve(context, photo.savedUri, photo.fileName, photo.bytes);
            check(photo.savedUri.isEmpty(), "The earlier file is absent");
            entry.downloadedBytes = 0;
            AlbumTransfer.Summary again = AlbumTransfer.download(context, recovered, entry, (a,b,c,d) -> {}, null);
            DownloadStore.Entry.Photo recoveredPhoto = entry.photos.get(0);
            check(again.complete == 1 && again.failed == 0 && !uri.toString().equals(recoveredPhoto.savedUri) &&
                SavedMedia.matchesSelected(context, Uri.parse(recoveredPhoto.savedUri), recoveredPhoto.fileName,
                    recoveredPhoto.bytes), "Repair just the missing original");
            try (InputStream in = context.getContentResolver().openInputStream(Uri.parse(recoveredPhoto.savedUri))) {
                Bitmap bitmap = BitmapFactory.decodeStream(in);
                check(bitmap != null && bitmap.getWidth() == 1420 && bitmap.getHeight() == 1030 &&
                    bitmap.getPixel(710, 515) == COLOR[2], "Repaired original pixels");
                bitmap.recycle();
            }
            result.putString("redditHistory", "empty cache, prior job, fresh fixture verification and missing-file repair");
        } finally {
            if (entry != null) for (DownloadStore.Entry.Photo photo : entry.photos)
                if (!photo.savedUri.isEmpty()) removed += context.getContentResolver()
                    .delete(Uri.parse(photo.savedUri), null, null);
            DownloadStore.delete(context, 902706);
            result.putInt("removedTestRows", removed);
        }
    }

    private void testThreads(Context context, Bundle result) throws Exception {
        String page = ThreadsResolverTest.BASE;
        int[][] sizes = ThreadsResolverTest.sampleSizes();
        data.put(page, new byte[0]);
        data.put(page + "/embed", ThreadsResolverTest.sampleAlbum(PublicLink.parse(page))
            .getBytes(StandardCharsets.UTF_8));
        int color = 0xff174367;
        for (int i = 0; i < sizes.length; i++) {
            data.put("https://scontent.cdninstagram.com/album/" + i + ".png",
                image(sizes[i][0], sizes[i][1], color + i * 0x150600));
        }
        long start = android.os.SystemClock.elapsedRealtime();
        StreamResolver.Result post = PublicResolver.resolve(page + "?xmt=discard", null);
        long elapsed = android.os.SystemClock.elapsedRealtime() - start;
        check(elapsed >= 990 && threadReads == 2, "Wait for Retry-After before the single embed read");
        PublicResolver.validate(PublicLink.parse(page), post, sizes.length);
        DownloadStore.Entry entry = new DownloadStore.Entry(902703);
        entry.sourceUrl = SourcePostUrl.forResolved(post.platform, post.profileName, post.videoId, post.pageUrl);
        check(page.equals(entry.sourceUrl), "Clean Threads permalink");
        try {
            AlbumTransfer.Summary saved = AlbumTransfer.download(context, post, entry, (a,b,c,d) -> {}, null);
            check(saved.complete == sizes.length && saved.failed == 0 && threadImages == sizes.length,
                "One file transfer per carousel item");
            for (int i = 0; i < sizes.length; i++) {
                DownloadStore.Entry.Photo photo = entry.photos.get(i);
                Uri uri = Uri.parse(photo.savedUri);
                check(SavedMedia.matchesSelected(context, uri, photo.fileName, photo.bytes), "File and byte count");
                BitmapFactory.Options sample = new BitmapFactory.Options();
                sample.inSampleSize = 8;
                try (InputStream in = context.getContentResolver().openInputStream(uri)) {
                    Bitmap read = BitmapFactory.decodeStream(in, null, sample);
                    check(read != null && read.getPixel(0, 0) == color + i * 0x150600, "Photo order " + i);
                    read.recycle();
                }
                try (InputStream in = context.getContentResolver().openInputStream(uri)) {
                    BitmapFactory.Options bounds = new BitmapFactory.Options();
                    bounds.inJustDecodeBounds = true;
                    BitmapFactory.decodeStream(in, null, bounds);
                    check(bounds.outWidth == sizes[i][0] && bounds.outHeight == sizes[i][1], "Original size " + i);
                }
                try (InputStream in = context.getContentResolver().openInputStream(uri)) {
                    String xmp = new ExifInterface(in).getAttribute(ExifInterface.TAG_XMP);
                    check(xmp != null && xmp.contains(page) && !xmp.contains("discard"), "Threads metadata " + i);
                }
            }
            result.putString("threads", "429 then embed after " + elapsed + " ms, seven originals in order, clean XMP");
        } finally {
            for (DownloadStore.Entry.Photo photo : entry.photos)
                if (!photo.savedUri.isEmpty()) removed += context.getContentResolver()
                    .delete(Uri.parse(photo.savedUri), null, null);
            result.putInt("removedTestRows", removed);
        }
    }

    private final class Local extends HttpURLConnection {
        final byte[] bytes;
        boolean range;
        Local(URL url) {
            super(url);
            bytes = data.get(url.toExternalForm());
            check(bytes != null, "Unexpected network request");
        }
        @Override public void connect() {}
        @Override public void disconnect() {}
        @Override public boolean usingProxy() { return false; }
        @Override public int getResponseCode() {
            if (responseCode != -1) return responseCode;
            check(getRequestProperty("Cookie") == null && getRequestProperty("Authorization") == null, "Account data");
            range = getRequestProperty("Range") != null;
            if ((REPLY + ".jpeg").equals(url.toString())) {
                check("HEAD".equals(getRequestMethod()) && "image/jpeg".equals(getRequestProperty("Accept")),
                    "Probe for a JPEG first");
                replyHeaders++;
                return responseCode = 404;
            }
            if ((REPLY + ".png").equals(url.toString())) {
                if ("HEAD".equals(getRequestMethod())) {
                    check("image/png".equals(getRequestProperty("Accept")), "PNG header request");
                    replyHeaders++;
                } else if (!range) replyTransfers++;
            }
            if ("www.threads.com".equals(getURL().getHost())) {
                threadReads++;
                return responseCode = getURL().getPath().endsWith("/embed") ? 200 : 429;
            }
            if ("scontent.cdninstagram.com".equals(getURL().getHost()) && !range) threadImages++;
            if (!secondAvailable && getURL().getPath().equals("/1/original")) return responseCode = 503;
            if (range) ranged++;
            else if (getURL().getHost().endsWith(".douyinpic.com")) full++;
            return responseCode = range ? 206 : 200;
        }
        @Override public String getContentType() {
            if ("scontent.cdninstagram.com".equals(getURL().getHost())) return "image/png";
            if ("www.reddit.com".equals(getURL().getHost())) return "application/json";
            if ("i.redd.it".equals(getURL().getHost())) return getURL().getPath().endsWith(".gif") ?
                "image/gif" : "image/png";
            return getURL().getHost().endsWith(".douyinpic.com") ? "image/png" : "text/html";
        }
        @Override public String getHeaderField(String key) {
            if (responseCode == 429 && "Retry-After".equalsIgnoreCase(key)) return "1";
            if (range && "Content-Range".equalsIgnoreCase(key)) return "bytes 0-" + (bytes.length-1) + "/" + bytes.length;
            return null;
        }
        @Override public long getContentLengthLong() { return bytes.length; }
        @Override public InputStream getInputStream() { return new ByteArrayInputStream(bytes); }
    }
}
