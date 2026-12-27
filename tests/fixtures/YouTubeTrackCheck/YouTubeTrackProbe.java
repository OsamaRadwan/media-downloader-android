package com.codex.mediadownloader;

import android.app.Activity;
import android.app.Instrumentation;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.Bundle;
import android.os.SystemClock;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/** Standalone, no-permission Android checks. All inputs are packaged local fixtures. */
public final class YouTubeTrackProbe extends Instrumentation {
    private static final String ID = "Test_Id0001";
    private static final String LINK = "https://www.youtube.com/shorts/" + ID;
    private static final int CHUNK = 32768;
    private final Bundle results = new Bundle();
    private int failures;
    private File cache;
    private boolean exportSamples;

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        exportSamples = args != null && "1".equals(args.getString("exportSamples"));
        start();
    }

    @Override public void onStart() {
        cache = getTargetContext().getCacheDir();
        try {
            System.setProperty("java.io.tmpdir", cache.getAbsolutePath());
            runGroups();
        } catch (Throwable failure) {
            failed("testSetup", failure);
        }
        checkVideo("stripe.mp4", 1080, 1920, "avc1.64002A", "video/avc");
        checkVideo("orbit.mp4", 2160, 3840, "av01.0.12M.08", "video/av01");
        checkVideo("grid.webm", 2160, 3840, "vp9", "video/x-vnd.on2.vp9");
        results.putInt("failures", failures);
        finish(failures == 0 ? Activity.RESULT_OK : Activity.RESULT_CANCELED, results);
    }

    private void runGroups() throws Exception {
        File manifest = new File(cache, "AndroidManifest.xml");
        File catalog = new File(cache, "FEATURES.md");
        Files.write(manifest.toPath(), asset("base.xml"));
        Files.write(catalog.toPath(), asset("features.md"));
        String[] groups = new String(asset("groups.txt"), StandardCharsets.US_ASCII).trim().split("\\s+");
        int passed = 0;
        for (String name : groups) {
            String[] args = name.equals("ShareControlPolicyTest") ?
                new String[]{manifest.getAbsolutePath(), catalog.getAbsolutePath()} : new String[0];
            try {
                Class<?> group = Class.forName("com.codex.mediadownloader." + name);
                group.getMethod("main", String[].class).invoke(null, (Object) args);
                passed++;
            } catch (Throwable problem) {
                failed(name, problem.getCause() == null ? problem : problem.getCause());
            }
        }
        results.putString("appGroups", passed + "/" + groups.length);
    }

    private void failed(String test, Throwable failure) {
        failures++;
        StringWriter text = new StringWriter();
        failure.printStackTrace(new PrintWriter(text));
        results.putString(test + "_failure", text.toString().substring(0, Math.min(800, text.getBuffer().length())));
    }

    private static void check(boolean valid, String reason) {
        if (!valid) throw new AssertionError(reason);
    }

    private byte[] asset(String name) throws IOException {
        try (InputStream input = getTargetContext().getAssets().open(name);
             ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            byte[] temp = new byte[65536];
            int count;
            while ((count = input.read(temp)) > 0) bytes.write(temp, 0, count);
            return bytes.toByteArray();
        }
    }

    // Supply the original bytes for each requested interval without opening a socket.
    private static final class Part extends HttpURLConnection {
        final byte[] data;
        int start, end;

        Part(URL url, byte[] data) {
            super(url);
            this.data = data;
        }

        @Override public void connect() {}
        @Override public void disconnect() {}
        @Override public boolean usingProxy() { return false; }
        @Override public int getResponseCode() {
            String[] bounds = getRequestProperty("Range").substring(6).split("-");
            start = Integer.parseInt(bounds[0]);
            end = Integer.parseInt(bounds[1]);
            check(start >= 0 && start <= end && end < data.length, "Invalid byte range");
            return 206;
        }
        @Override public long getContentLengthLong() { return end - start + 1; }
        @Override public String getHeaderField(String name) {
            if (name.equalsIgnoreCase("ETag")) return "\"abc\"";
            if (name.equalsIgnoreCase("Content-Range")) return "bytes " + start + "-" + end + "/" + data.length;
            return null;
        }
        @Override public InputStream getInputStream() {
            return new ByteArrayInputStream(data, start, end - start + 1);
        }
    }

    private static String route(int tag, int size) {
        return "https://fixture.googlevideo.com/videoplayback?id=fixture&itag=" + tag + "&clen=" + size + "&dur=3.000";
    }

    private static JSONObject format(String address, String mime, int width, int height) throws Exception {
        return new JSONObject().put("url", address).put("mimeType", mime).put("width", width).put("height", height)
            .put("approxDurationMs", "3000").put("fps", 25).put("bitrate", 123000);
    }

    private File receive(String name, String url, byte[] data, boolean webm) throws Exception {
        File file = new File(cache, name);
        class Progress implements YouTubeTransfer.Progress {
            long previous;
            int chunks;
            @Override public void update(long bytes, long total) {
                check(total == data.length && bytes > previous && bytes <= data.length, "Incorrect byte count");
                previous = bytes;
            }
            @Override public void waitForNetwork() { chunks++; }
        }
        Progress progress = new Progress();
        YouTubeTransfer.receive(url, file, progress, u -> new Part(u, data), CHUNK, webm);
        check(progress.chunks == (data.length + CHUNK - 1) / CHUNK && progress.previous == data.length,
            "Expected one transfer");
        check(Arrays.equals(data, Files.readAllBytes(file.toPath())), "Changed track bytes");
        return file;
    }

    private void checkVideo(String assetName, int width, int height, String codec, String expectedMime) {
        try {
            boolean webm = assetName.endsWith(".webm");
            byte[] video = asset(assetName), audio = asset("tone.m4a");
            String videoUrl = route(10, video.length), audioUrl = route(20, audio.length);
            String mime = (webm ? "video/webm" : "video/mp4") + "; codecs=\"" + codec + "\"";
            JSONArray formats = new JSONArray()
                .put(format(route(11, 888888), "video/mp4; codecs=\"avc1.4d0020\"", 360, 640))
                .put(format(audioUrl, "audio/mp4; codecs=\"mp4a.40.2\"", 0, 0))
                .put(format(videoUrl, mime, width, height));
            JSONObject player = new JSONObject()
                .put("streamingData", new JSONObject().put("adaptiveFormats", formats))
                .put("videoDetails", new JSONObject().put("videoId", ID).put("title", "Check #tracks"))
                .put("playabilityStatus", new JSONObject().put("status", "OK"));
            YouTubeLinks item = YouTubeLinks.parse(LINK + "?si=discarded");
            check(item != null && LINK.equals(item.url), "Expected clean link");
            StreamResolver.Result result = YouTubeVideo.parse(item, player).result(1767225600L);
            StreamResolver.Candidate selected = YouTubeTransfer.select(result.candidates,
                u -> { throw new AssertionError("Unexpected extra probe on a small file"); });
            check(videoUrl.equals(selected.url) && audioUrl.equals(selected.audioUrl) &&
                selected.width == width && selected.height == height, "Incorrect source format");
            check(webm == YouTubeVideo.WEBM_VP9.equals(selected.variant), "Incorrect container");
            File visual = receive(assetName, selected.url, video, webm);
            File audible = receive("tone.m4a", selected.audioUrl, audio, false);
            File combined = new File(cache, "out-" + assetName + ".mp4");
            DashMp4Mux.join(visual, audible, combined, webm);
            if (webm) {
                MediaMux.inspectJoinedVp9(combined);
                requireRejectedVp9(audible);
            } else {
                MediaMux.inspectMuxedCompleteAudio(combined, false, 0);
                requireRejectedVp9(combined);
            }
            Mp4SourceMetadata.write(combined, item.url, "Fixture",
                PostText.fromTitleAndCaption("Check #tracks", "Motion"), 1767225600L);
            check(Mp4SourceMetadata.contains(combined, LINK), "Missing source");
            MediaMux.Tracks t = webm ? MediaMux.inspectJoinedVp9(combined) :
                MediaMux.inspectMuxedCompleteAudio(combined, false, 0);
            if (webm) {
                MediaFormat fallback = DashMp4Mux.readVp9Output(combined);
                check(fallback.getInteger(MediaFormat.KEY_WIDTH) == width &&
                    fallback.getInteger(MediaFormat.KEY_HEIGHT) == height &&
                    Math.abs(fallback.getLong(MediaFormat.KEY_DURATION) - 3000000L) < 160000L,
                    "Incorrect independent VP9 sample table");
                results.putString("vp9Reader", "tagged output dimensions, duration and keyframe verified");
            }
            check(t.width == width && t.height == height && expectedMime.equals(t.videoMime) &&
                "audio/mp4a-latm".equals(t.audioMime) && Math.abs(t.durationMs - 3000) < 160,
                "Unexpected saved format or duration");
            results.putString(assetName + "_tracks", t.videoMime + " " + t.width + "x" + t.height +
                " " + t.durationMs + "ms " + t.audioMime + " " + combined.length() + " bytes");
            if (exportSamples) {
                // Test-only, generated local clips for independent desktop verification.
                File[] locations = getTargetContext().getExternalMediaDirs();
                check(locations.length > 0 && locations[0] != null, "Sample export unavailable");
                File dir = locations[0];
                Files.copy(combined.toPath(), new File(dir, "verified-" + assetName + ".mp4").toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            checkTrack(assetName, "audio", audible, combined);
            checkTrack(assetName, "video", visual, combined);
        } catch (Throwable problem) {
            failed(assetName, problem);
        }
    }

    private static void requireRejectedVp9(File other) {
        try {
            MediaMux.inspectJoinedVp9(other);
        } catch (Exception expected) {
            return;
        }
        throw new AssertionError("A different codec or audio-only input passed as VP9");
    }

    private void checkTrack(String name, String kind, File input, File output) {
        String key = name + "_" + kind;
        try {
            String hash = samples(output, kind);
            check(hash.equals(samples(input, kind)), "Encoded samples changed");
            results.putString(key, hash);
            results.putString(key + "_decoded", decode(output, kind));
        } catch (Throwable problem) {
            failed(key, problem);
        }
    }

    private static MediaFormat select(MediaExtractor reader, File file, String kind) throws IOException {
        reader.setDataSource(file.getAbsolutePath());
        for (int index = 0; index < reader.getTrackCount(); index++) {
            MediaFormat format = reader.getTrackFormat(index);
            if (format.getString(MediaFormat.KEY_MIME).startsWith(kind + "/")) {
                reader.selectTrack(index);
                return format;
            }
        }
        throw new IOException("Missing " + kind);
    }

    private static String samples(File file, String kind) throws Exception {
        MediaExtractor reader = new MediaExtractor();
        try {
            select(reader, file, kind);
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            ByteBuffer buffer = ByteBuffer.allocateDirect(1024 * 1024);
            int count = 0;
            do {
                buffer.clear();
                int size = reader.readSampleData(buffer, 0);
                if (size < 0) break;
                check(size > 0 && size <= buffer.capacity(), "Bad sample size");
                count++;
                buffer.position(0);
                buffer.limit(size);
                digest.update(buffer);
            } while (reader.advance());
            check(count > 0, "Empty track");
            StringBuilder result = new StringBuilder(count + " ");
            for (byte b : digest.digest()) result.append(String.format(Locale.ROOT, "%02x", b & 255));
            return result.toString();
        } finally {
            reader.release();
        }
    }

    // Decode without a display surface or audio output. Bound the wait for the last buffer.
    private static String decode(File file, String kind) throws Exception {
        MediaExtractor reader = new MediaExtractor();
        MediaCodec codec = null;
        try {
            MediaFormat format = select(reader, file, kind);
            codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME));
            codec.configure(format, null, null, 0);
            codec.start();
            long end = SystemClock.elapsedRealtime() + 22000L;
            boolean fed = false, done = false;
            int frames = 0;
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            while (!done && SystemClock.elapsedRealtime() < end) {
                if (!fed) {
                    int slot = codec.dequeueInputBuffer(3000);
                    if (slot >= 0) {
                        ByteBuffer input = codec.getInputBuffer(slot);
                        input.clear();
                        int bytes = reader.readSampleData(input, 0);
                        if (bytes < 0) {
                            codec.queueInputBuffer(slot, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            fed = true;
                        } else {
                            codec.queueInputBuffer(slot, 0, bytes, reader.getSampleTime(), 0);
                            reader.advance();
                        }
                    }
                }
                int slot = codec.dequeueOutputBuffer(info, 3000);
                if (slot >= 0) {
                    if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) frames++;
                    done = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                    codec.releaseOutputBuffer(slot, false);
                }
            }
            check(done && ("video".equals(kind) ? frames == 75 : frames >= 120),
                "Incomplete decode with " + codec.getName() + ", frames=" + frames + ", eos=" + done);
            return codec.getName() + " " + frames + " buffers to EOS";
        } finally {
            if (codec != null) codec.release();
            reader.release();
        }
    }
}
