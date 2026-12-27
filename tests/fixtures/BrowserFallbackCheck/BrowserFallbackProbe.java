package com.codex.mediadownloader;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.UUID;
import static com.codex.mediadownloader.BrowserFallbackTest.*;

/** Test-only package without INTERNET. The real service writes and validates its own files. */
public final class BrowserFallbackProbe extends Instrumentation {
    public static final class LocalService extends DownloadService {
        @Override public Object getSystemService(String name) {
            return CONNECTIVITY_SERVICE.equals(name) ? null : super.getSystemService(name);
        }
    }

    private enum Case {
        NORMAL, PAGE, EXHAUSTED, PHOTOS, MISMATCH, LIMITED, UNAVAILABLE, RENEW, PARTIAL, WAIT, CAROUSEL,
        REDIRECT, DENIED, COMMENT, COMMUNITY
    }
    private static Context app;
    private static volatile Case mode;
    private static volatile String post, shared;
    private static volatile int browser, primary, full, exhausted, removed, mismatches, redirects;
    private static volatile long limitedAt, resumedAfter;
    private static byte[] movie, blue, amber;
    private static final String BAD = "https://video.xx.fbcdn.net/cloud/old.mp4";
    private static final String SECOND = PHOTO.replace("full.", "second.");
    private static final String REDDIT_PHOTO = "https://i.redd.it/sampleimage123.png";
    private static final String REDDIT_POST = "https://www.reddit.com/comments/abc123/";
    private static final String COMMUNITY_PATH = "/r/fixture/comments/abc125/example/";
    // Different public photo sizes observed for a seven-item carousel. Generated images only.
    private static final int[][] SIZES = {{1536,2048}, {1492,1989}, {2172,2896}, {3072,4096},
        {1086,1448}, {1397,1862}, {2640,3520}};
    private static final byte[][] slides = new byte[SIZES.length][];
    private static final String[] CODES = {"DQEmdfkkSNE","DQEmdfkkSNF","DQEmdfkkSNG","DQEmdfkkSNH",
        "DQEmdfkkSNI","DQEmdfkkSNJ","DQEmdfkkSNK","DQEmdfkkSNL","DQEmdfkkSNM","DQEmdfkkSNN","DQEmdfkkSNO"};

    private static int slideColor(int n) { return 0xff204005 + n * 0x1c101e; }

    private static String slideUrl(int n) { return PHOTO.replace("full.", "slide" + n + "."); }

    private static String carousel() {
        StringBuilder out = new StringBuilder("<script type='application/json'>{\"post\":{\"code\":\"")
            .append(CODES[Case.CAROUSEL.ordinal()])
            .append("\",\"media_type\":8,\"carousel_media_count\":7,\"carousel_media\":[");
        for (int i = 0; i < slides.length; ++i) {
            if (i != 0) out.append(',');
            out.append("{\"media_type\":1,\"pk\":\"slide").append(i)
                .append("\",\"image_versions2\":{\"candidates\":[{\"width\":30,\"height\":35,\"url\":\"")
                .append(PHOTO).append("\"},{\"width\":").append(SIZES[i][0])
                .append(",\"height\":").append(SIZES[i][1])
                .append(",\"url\":\"").append(slideUrl(i)).append("\"}]}}");
        }
        return out.append("]}}</script>").toString();
    }

    private static void require(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
    }

    @Override public void onCreate(Bundle args) { super.onCreate(args); start(); }

    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            app = getTargetContext();
            require("com.codex.mediadownloader.browsercheck".equals(app.getPackageName()) &&
                android.os.Build.HARDWARE.matches("ranchu|goldfish"), "Only the offline fixture emulator");
            require(app.checkSelfPermission(android.Manifest.permission.INTERNET) != 0, "Unexpected permission");
            BrowserFallbackTest.main(new String[0]);
            movie = read(app.getAssets().open("original.mp4"));
            blue = image(900, 600, 0xff0c37bd);
            amber = image(880, 990, 0xffbe8203);
            URL.setURLStreamHandlerFactory(protocol -> "https".equals(protocol) ? new URLStreamHandler() {
                @Override protected URLConnection openConnection(URL url) { return new Local(url); }
            } : null);
            for (Case test : Case.values()) exercise(test, result);
            require(removed == 18, "Exact cleanup");
            result.putInt("removed", removed);
            result.putInt("failures", 0);
            finish(Activity.RESULT_OK, result);
        } catch (Throwable issue) {
            result.putString("error", android.util.Log.getStackTraceString(issue));
            finish(Activity.RESULT_CANCELED, result);
        }
    }

    private void exercise(Case test, Bundle report) throws Exception {
        mode = test;
        boolean reddit = test == Case.REDIRECT || test == Case.DENIED || test == Case.COMMENT || test == Case.COMMUNITY;
        post = reddit ? REDDIT_POST : POST.replace("DQEmdfkkSNE", CODES[test.ordinal()]);
        if (test == Case.COMMUNITY) post = "https://www.reddit.com/comments/abc125/";
        shared = reddit ? "https://www.reddit.com/r/fixture/s/AbCd" + test.name() : post;
        browser = primary = full = exhausted = mismatches = redirects = 0;
        if (test == Case.CAROUSEL) for (int i = 0; i < slides.length; ++i)
            slides[i] = image(SIZES[i][0], SIZES[i][1], slideColor(i));
        String request = UUID.randomUUID().toString();
        boolean album = test == Case.PHOTOS || test == Case.RENEW || test == Case.PARTIAL;
        Intent intent = new Intent(app, LocalService.class)
            .putExtra(DownloadIntake.REQUEST, request)
            .putExtra("shareUrl", shared + "?xmt=discard-me")
            .putExtra("expectedMediaCount", test == Case.CAROUSEL ? slides.length : album ? 2 : 0);
        app.startForegroundService(intent);
        long until = SystemClock.elapsedRealtime() + 30000;
        DownloadStore.Entry entry = null;
        do {
            SystemClock.sleep(110);
            int id = DownloadStore.acceptedJob(app, request);
            if (id > 0) entry = DownloadStore.find(app, id);
        } while ((entry == null || entry.isActive()) && SystemClock.elapsedRealtime() < until);
        require(entry != null, test + " request missing");
        String stats = entry.state + " normal=" + primary + " browser=" + browser +
            " exhausted=" + exhausted + " files=" + full + (reddit ? " follow=" + redirects : "");
        report.putString(test.name(), stats);
        try {
            require(!entry.isActive() && mismatches == 0, test + " " + stats + " " + entry.stage);
            if (test == Case.PARTIAL) {
                require(entry.state.equals("partial") && browser == 0 && full == 1 && exhausted > 0 &&
                    entry.photos.size() == 2 && entry.photos.get(1).savedUri.isEmpty(), "Preserve partial " + stats);
                picture(entry.photos.get(0), 900, 600, 0xff0c37bd);
                return;
            }
            boolean success = test == Case.NORMAL || test == Case.PAGE || test == Case.EXHAUSTED ||
                test == Case.WAIT || album || test == Case.CAROUSEL || test == Case.REDIRECT || test == Case.COMMUNITY;
            if (reddit) require(primary == 1 && redirects == (test == Case.DENIED ? 0 : 1), "Short redirect " + stats);
            if (test == Case.WAIT || test == Case.CAROUSEL) {
                require(primary == 2 && resumedAfter >= 1000, "Browser request before Retry-After");
                report.putLong(test == Case.WAIT ? "browserWaitMs" : "carouselWaitMs", resumedAfter);
            }
            require((success ? "complete" : "failed").equals(entry.state), test + " " + stats + " " + entry.error);
            require(browser == (reddit || test == Case.NORMAL || test == Case.LIMITED ? 0 : 1), test + " requests " + stats);
            require(primary > 0 && primary <= 2, test + " primary " + stats);
            if (test == Case.EXHAUSTED) require(exhausted > 0, "Existing streams must fail first");
            if (test == Case.RENEW) require(exhausted >= 2, "Both stale album links failed");
            int expected = test == Case.CAROUSEL ? slides.length : album ? 2 : 1;
            require(full == (success ? expected : 0), test + " transfer count " + stats);
            if (success) {
                require(entry.sourceUrl.equals(post) && entry.videoId.equals(PublicLink.parse(post).id),
                    test + " clean, exact link");
                if (test == Case.COMMUNITY) require(
                    entry.shareUrl.equals("https://www.reddit.com" + COMMUNITY_PATH),
                    "Verified, query-free community address retained for retry");
                if (test == Case.CAROUSEL) {
                    require(entry.photos.size() == slides.length, "Complete seven-item carousel");
                    for (int i = 0; i < slides.length; ++i)
                        picture(entry.photos.get(i), SIZES[i][0], SIZES[i][1], slideColor(i));
                } else if (reddit) {
                    require(entry.photos.size() == 1, "Exact short-link image");
                    picture(entry.photos.get(0), 880, 990, 0xffbe8203);
                } else if (album) {
                    require(entry.photos.size() == 2, "Two photos");
                    picture(entry.photos.get(0), 900, 600, 0xff0c37bd);
                    picture(entry.photos.get(1), 880, 990, 0xffbe8203);
                } else {
                    require(entry.width == 640 && entry.height == 360 && entry.videoMime.equals("video/avc") &&
                        entry.audioMime.equals("audio/mp4a-latm"), "AVC + AAC " + test);
                    compare(Uri.parse(entry.savedUri));
                }
                int reads = primary + browser;
                app.startForegroundService(intent);
                SystemClock.sleep(400);
                require(DownloadStore.acceptedJob(app, request) == entry.id && reads == primary + browser,
                    test + " replay must not repeat");
            } else {
                require(entry.savedUri.isEmpty() && entry.photos.isEmpty() && entry.downloadedBytes == 0,
                    test + " must not publish a file");
                if (test == Case.LIMITED) require(entry.error.contains("429"), "Preserve the limit");
                if (reddit) require(entry.error.contains("403"), "Preserve initial short-link failure");
            }
        } finally {
            remove(entry.savedUri);
            for (DownloadStore.Entry.Photo photo : entry.photos) remove(photo.savedUri);
            DownloadStore.delete(app, entry.id);
        }
    }

    private static void remove(String link) {
        if (link == null || link.isEmpty()) return;
        Uri uri = Uri.parse(link);
        require("media".equals(uri.getAuthority()), "Test output URI");
        removed += app.getContentResolver().delete(uri, null, null);
    }

    private static byte[] read(InputStream input) throws Exception {
        try (InputStream in = input; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] bytes = new byte[16384];
            int n;
            while ((n = in.read(bytes)) >= 0) out.write(bytes, 0, n);
            return out.toByteArray();
        }
    }

    private static byte[] image(int w, int h, int color) {
        Bitmap bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        try {
            bitmap.eraseColor(color);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            require(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out), "Create original");
            return out.toByteArray();
        } finally { bitmap.recycle(); }
    }

    private static void picture(DownloadStore.Entry.Photo image, int w, int h, int color) throws Exception {
        byte[] bytes = read(app.getContentResolver().openInputStream(Uri.parse(image.savedUri)));
        Bitmap bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
        try {
            require(bitmap.getWidth() == w && bitmap.getHeight() == h &&
                bitmap.getPixel(w / 2, h / 2) == color, "Expected original photo in sequence");
            String metadata = new String(bytes, StandardCharsets.ISO_8859_1);
            require(metadata.contains(post) && !metadata.contains("discard-me"), "Clean image metadata");
        } finally { bitmap.recycle(); }
    }

    private static void compare(Uri uri) throws Exception {
        File source = File.createTempFile("original", ".mp4", app.getCacheDir());
        try {
            try (FileOutputStream out = new FileOutputStream(source)) { out.write(movie); }
            for (String kind : new String[]{"video/", "audio/"})
                require(Arrays.equals(samples(kind, source, null), samples(kind, null, uri)), "Sample mismatch " + kind);
            String embedded = new String(read(app.getContentResolver().openInputStream(uri)), StandardCharsets.UTF_8);
            require(embedded.contains(post) && !embedded.contains("discard-me"), "Video metadata");
        } finally { source.delete(); }
    }

    private static byte[] samples(String kind, File source, Uri uri) throws Exception {
        MediaExtractor extractor = new MediaExtractor();
        try {
            if (source != null) extractor.setDataSource(source.getAbsolutePath());
            else extractor.setDataSource(app, uri, null);
            int track = -1;
            for (int i = 0; i < extractor.getTrackCount(); ++i)
                if (extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME).startsWith(kind)) track = i;
            require(track != -1, "Missing " + kind);
            extractor.selectTrack(track);
            ByteBuffer buffer = ByteBuffer.allocate(512 * 1024);
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            int count = 0;
            do {
                buffer.clear();
                int bytes = extractor.readSampleData(buffer, 0);
                if (bytes < 0) break;
                digest.update(buffer.array(), 0, bytes);
                count++;
            } while (extractor.advance());
            require(count > 40, "Missing samples " + kind);
            return digest.digest();
        } finally { extractor.release(); }
    }

    private static final class Local extends HttpURLConnection {
        byte[] data;
        String mime, range, location;
        int start, len;
        Local(URL url) { super(url); }

        @Override public synchronized int getResponseCode() {
            if (responseCode != -1) return responseCode;
            String address = url.toExternalForm();
            boolean fallback = "1".equals(getRequestProperty("Upgrade-Insecure-Requests"));
            if (!shared.equals(post) && address.equals(shared)) {
                if (fallback) ++browser;
                else ++primary;
                if (primary != 1 || !"GET".equals(getRequestMethod()) || getRequestProperty("Cookie") != null ||
                    getRequestProperty("Authorization") != null || getRequestProperty("Range") != null)
                    ++mismatches;
                if (mode == Case.DENIED) return responseCode = 403;
                location = REDDIT_POST + (mode == Case.COMMENT ? "comment/xyz987/" : "?ref=discard-me");
                if (mode == Case.COMMUNITY) location = COMMUNITY_PATH + "?share_id=discard-me";
                return responseCode = 302;
            }
            if (mode == Case.COMMUNITY && address.equals("https://embed.reddit.com" + COMMUNITY_PATH)) {
                ++redirects;
                if (fallback || browser != 0 || !"GET".equals(getRequestMethod())) ++mismatches;
                data = ("<embed-event-handler link='" + COMMUNITY_PATH + "'>" +
                    "<shreddit-screenview-data data='{\"post\":{\"id\":\"t3_abc125\",\"type\":\"image\"," +
                    "\"url\":\"" + REDDIT_PHOTO + "\"}}'>").getBytes(StandardCharsets.UTF_8);
                mime = "text/html";
                len = data.length;
                return responseCode = 200;
            }
            if (mode == Case.COMMENT && address.equals("https://www.reddit.com/api/info.json?id=t1_xyz987&raw_json=1")) {
                ++redirects;
                if (fallback || browser != 0 || !"GET".equals(getRequestMethod())) ++mismatches;
                return responseCode = 403;
            }
            if (address.equals("https://www.reddit.com/by_id/t3_abc123.json?raw_json=1")) {
                ++redirects;
                if (mode != Case.REDIRECT || fallback || browser != 0 || !"GET".equals(getRequestMethod()))
                    ++mismatches;
                data = ("{\"data\":{\"children\":[{\"kind\":\"t3\",\"data\":{\"id\":\"wrong1\"," +
                    "\"url\":\"https://i.redd.it/other.png\"}},{\"kind\":\"t3\",\"data\":{\"id\":\"abc123\"," +
                    "\"url\":\"" + REDDIT_PHOTO + "\"}}]}}").getBytes(StandardCharsets.UTF_8);
                mime = "application/json";
                len = data.length;
                return responseCode = 200;
            }
            if (address.equals(post) || address.equals(post + "/embed")) {
                if (fallback) ++browser; else ++primary;
                if (fallback && (!address.equals(post) || getRequestProperty("Cookie") != null ||
                        getRequestProperty("Authorization") != null || getRequestProperty("Range") != null ||
                        !getRequestProperty("Accept").startsWith("text/html") || !"GET".equals(getRequestMethod()) ||
                        primary == 0 || mode == Case.EXHAUSTED && exhausted == 0)) ++mismatches;
                if (mode == Case.LIMITED) return responseCode = 429;
                if (mode == Case.WAIT || mode == Case.CAROUSEL) {
                    if (!fallback) {
                        limitedAt = SystemClock.elapsedRealtime();
                        return responseCode = 429;
                    }
                    resumedAfter = SystemClock.elapsedRealtime() - limitedAt;
                }
                String text = "<html></html>";
                if (fallback) {
                    if (mode == Case.PHOTOS || mode == Case.RENEW) text = pictures(post);
                    else if (mode == Case.CAROUSEL) text = carousel();
                    else text = meta(mode == Case.MISMATCH ? POST : post,
                        mode == Case.UNAVAILABLE ? BAD : VIDEO, 640, 360);
                } else if (mode == Case.RENEW || mode == Case.PARTIAL) {
                    String first = PHOTO + (mode == Case.RENEW ? "?stale" : "");
                    text = "<body><div class='LinkContainer'><a href='" + post + "'>Post</a></div>" +
                        "<div class='BodyContainer'><div class='MediaScrollImageContainer'><img src='" + first +
                        "'></div><div class='MediaScrollImageContainer'><img src='" + SECOND +
                        "?stale'></div></div></body>";
                } else if (mode == Case.NORMAL || mode == Case.EXHAUSTED) {
                    text = "<body><div class='LinkContainer'><a href='" + post + "'>Post</a></div>" +
                        "<div class='BodyContainer'><div class='SingleInnerMediaContainer'>" +
                        "<video><source src='" + (mode == Case.NORMAL ? VIDEO : BAD) +
                        "'></video></div></div></body>";
                }
                data = text.getBytes(StandardCharsets.UTF_8);
                mime = "text/html";
                len = data.length;
                return responseCode = 200;
            }
            if (BAD.equals(address) || address.endsWith("?stale")) { ++exhausted; return responseCode = 404; }
            if (VIDEO.equals(address)) { mime = "video/mp4"; data = movie; }
            else if (REDDIT_PHOTO.equals(address) && (mode == Case.REDIRECT || mode == Case.COMMUNITY)) {
                mime = "image/png"; data = amber;
            }
            else if (mode == Case.CAROUSEL) {
                for (int i = 0; i < slides.length; ++i)
                    if (address.equals(slideUrl(i))) { mime = "image/png"; data = slides[i]; break; }
                if (data == null) { ++mismatches; return responseCode = 404; }
            }
            else if (PHOTO.equals(address)) { mime = "image/png"; data = blue; }
            else if (SECOND.equals(address)) { mime = "image/png"; data = amber; }
            else { ++mismatches; return responseCode = 404; }
            String header = getRequestProperty("Range");
            len = data.length;
            if (header != null && header.startsWith("bytes=")) {
                String[] bounds = header.substring(6).split("-", -1);
                start = bounds[0].isEmpty() ? Math.max(0, len - Integer.parseInt(bounds[1])) : Integer.parseInt(bounds[0]);
                int end = bounds[0].isEmpty() || bounds[1].isEmpty() ? len - 1 :
                    Math.min(len - 1, Integer.parseInt(bounds[1]));
                if (start > end) return responseCode = 416;
                len = end - start + 1;
                range = "bytes " + start + "-" + end + "/" + data.length;
                return responseCode = 206;
            }
            if ("GET".equals(getRequestMethod())) ++full;
            return responseCode = 200;
        }
        @Override public InputStream getInputStream() {
            getResponseCode();
            return new ByteArrayInputStream(data, start, len);
        }
        @Override public String getHeaderField(String key) {
            if ("location".equalsIgnoreCase(key)) return location;
            if ("content-range".equalsIgnoreCase(key)) return range;
            if ("content-length".equalsIgnoreCase(key)) return Long.toString(len);
            if ("retry-after".equalsIgnoreCase(key)) return mode == Case.WAIT || mode == Case.CAROUSEL ? "1" : "0";
            if ("content-type".equalsIgnoreCase(key)) return mime;
            return null;
        }
        @Override public String getContentType() { return mime; }
        @Override public long getContentLengthLong() { return len; }
        @Override public int getContentLength() { return len; }
        @Override public void disconnect() { }
        @Override public void connect() { }
        @Override public boolean usingProxy() { return false; }
    }
}
