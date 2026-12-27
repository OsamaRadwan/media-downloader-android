package com.codex.mediadownloader;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class YouTubeTransferTest {
    private static final String STREAM = "https://r1.googlevideo.com/videoplayback?id=selected&itag=299&clen=3456&dur=73.125";
    private static final Pattern RANGE = Pattern.compile("bytes=(\\d+)-(\\d+)");
    private static final byte[] DATA = new byte[3456];
    private static final YouTubeTransfer.Progress PROGRESS = new YouTubeTransfer.Progress() {
        @Override public void update(long written, long total) {
            check(total == DATA.length && written <= total, "invalid transfer progress");
        }
        @Override public void waitForNetwork() { }
    };

    public static void main(String[] args) throws Exception {
        for (int i = 0; i < DATA.length; i++) DATA[i] = (byte) (i * 29);
        System.arraycopy(new byte[] {'f', 't', 'y', 'p'}, 0, DATA, 4, 4);
        check(YouTubeTransfer.durationMs(STREAM) == 73125 && YouTubeTransfer.length(STREAM) == 3456,
            "published track size and duration");
        File target = File.createTempFile("media-youtube-range", ".part");
        try {
            Server good = new Server("normal");
            YouTubeTransfer.verifyEnd(STREAM, good);
            check(good.requests.equals(Arrays.asList("bytes=2432-3455")) && good.received == 1024,
                "one small final probe for long recordings");
            good = new Server("normal");
            YouTubeTransfer.verifyEnd(STREAM.replace("73.125", "10"), good);
            check(good.requests.isEmpty(), "small, brief tracks need no extra request");
            YouTubeTransfer.receive(STREAM, target, PROGRESS, good, 1024);
            check(good.requests.equals(Arrays.asList("bytes=0-1023", "bytes=1024-2047",
                "bytes=2048-3071", "bytes=3072-3455")), "contiguous ranges with exact final end");
            check(Arrays.equals(DATA, Files.readAllBytes(target.toPath())) && good.received == DATA.length,
                "one full representation");
            Server webm = new Server("webm");
            YouTubeTransfer.receive(STREAM, target, PROGRESS, webm, 1024, true);
            check(webm.received == DATA.length && Files.readAllBytes(target.toPath())[0] == 0x1a,
                "verified WebM track with contiguous ranges");
            try {
                YouTubeTransfer.receive(STREAM, target, PROGRESS, new Server("normal"), 1024, true);
                throw new AssertionError("MP4 accepted as WebM");
            } catch (IOException expected) { }
            try {
                YouTubeTransfer.receive(STREAM, target, PROGRESS, new Server("webm"), 1024);
                throw new AssertionError("WebM accepted as MP4");
            } catch (IOException expected) { }
            StreamResolver.Candidate high = new StreamResolver.Candidate(STREAM, 1080, 1920,
                4000000, "youtube_mp4");
            StreamResolver.Candidate alternate = new StreamResolver.Candidate(STREAM.replace("299", "399"),
                1080, 1920, 2000000, "youtube_mp4");
            StreamResolver.Candidate small = new StreamResolver.Candidate(STREAM.replace("299", "136"),
                720, 1280, 1000000, "youtube_mp4");
            Server unavailable = new Server("refused"), other = new Server("normal");
            VideoStreamProbe.ConnectionFactory redirectedChoice = address ->
                address.toString().equals(STREAM) ? unavailable.open(address) : other.open(address);
            check(YouTubeTransfer.select(Arrays.asList(high, alternate), redirectedChoice) == alternate &&
                unavailable.requests.size() == 1 && other.received == 1024, "another full-size source");
            try {
                YouTubeTransfer.select(Arrays.asList(high, small), redirectedChoice);
                throw new AssertionError("silent resolution downgrade");
            } catch (IOException expected) {
                check(other.requests.size() == 1, "never request a smaller alternative");
            }
            Server redirected = new Server("redirect");
            YouTubeTransfer.receive(STREAM, target, PROGRESS, redirected, 1024);
            check(redirected.requests.size() == 5 && Arrays.equals(DATA, Files.readAllBytes(target.toPath())),
                "follow a verified CDN hop and keep the new destination");
            Server interrupted = new Server("interrupt");
            YouTubeTransfer.receive(STREAM, target, PROGRESS, interrupted, 1024);
            check(Arrays.equals(DATA, Files.readAllBytes(target.toPath())) &&
                interrupted.requests.equals(Arrays.asList("bytes=0-1023", "bytes=1024-2047",
                    "bytes=1024-2047", "bytes=2048-3071", "bytes=3072-3455")), "retry incomplete range only");
            Server full = new Server("full");
            YouTubeTransfer.receive(STREAM, target, PROGRESS, full, 1024);
            check(full.requests.size() == 1 && Arrays.equals(DATA, Files.readAllBytes(target.toPath())),
                "complete response when range ignored");
            Server inferred = new Server("normal");
            YouTubeTransfer.receive(STREAM.replace("clen=", "unknown="), target, PROGRESS, inferred, 1024);
            check(Arrays.equals(DATA, Files.readAllBytes(target.toPath())), "total inferred from Content-Range");
            for (String mode : new String[]{"offset", "size", "missing", "refused", "truncated", "overrun"}) {
                Server server = new Server(mode);
                try {
                    YouTubeTransfer.verifyEnd(STREAM, server);
                    throw new AssertionError("unverified tail " + mode);
                } catch (IOException expected) {
                    check(server.requests.size() == 1 && server.received <= 1025, "bounded failed probe " + mode);
                }
            }
            for (String mode : new String[]{"offset", "size", "missing", "changed", "overrun", "truncated",
                "wrongtype", "refused", "changedToFull", "badlength", "redirectHost", "redirectTrack",
                "redirectId", "redirectDuplicate"}) {
                Server server = new Server(mode);
                try {
                    YouTubeTransfer.receive(STREAM, target, PROGRESS, server, 1024);
                    throw new AssertionError("accepted malformed transfer " + mode);
                } catch (IOException expected) {
                    check(server.requests.size() <= 3 && target.length() < DATA.length, "bounded failure " + mode);
                }
            }
            Server noRequest = new Server("normal");
            try {
                YouTubeTransfer.receive("https://example.org/videoplayback?itag=1", target, PROGRESS, noRequest, 1024);
                throw new AssertionError("untrusted stream");
            } catch (IOException expected) { check(noRequest.requests.isEmpty(), "no untrusted connection"); }
        } finally {
            Files.deleteIfExists(target.toPath());
        }
        System.out.println("YouTubeTransferTest passed");
    }

    private static final class Server implements VideoStreamProbe.ConnectionFactory {
        final String mode;
        final List<String> requests = new ArrayList<>();
        int received;

        Server(String mode) { this.mode = mode; }

        @Override public HttpURLConnection open(URL address) {
            return new HttpURLConnection(address) {
                int start, end;

                @Override public int getResponseCode() {
                    check(!getInstanceFollowRedirects() && !getUseCaches() && getRequestProperty("Cookie") == null,
                        "anonymous direct stream");
                    String range = getRequestProperty("Range");
                    Matcher match = RANGE.matcher(range);
                    check(match.matches(), "range request");
                    requests.add(range);
                    start = Integer.parseInt(match.group(1));
                    end = Integer.parseInt(match.group(2));
                    if (start > 0 && requests.get(0).startsWith("bytes=0-"))
                        check("\"media\"".equals(getRequestProperty("If-Range")), "original validator");
                    if (mode.startsWith("redirect") && requests.size() == 1) return 302;
                    if (mode.equals("redirect") && !"rr2.googlevideo.com".equals(address.getHost()))
                        throw new AssertionError("redirect discarded");
                    if (mode.equals("refused")) return 403;
                    if (mode.equals("full") || mode.equals("changedToFull") && start > 0) {
                        start = 0;
                        end = DATA.length - 1;
                        return 200;
                    }
                    return 206;
                }

                @Override public String getHeaderField(String name) {
                    if ("Location".equals(name)) {
                        String destination = STREAM.replace("r1.", "rr2.") + "&redirect_counter=1";
                        if ("redirectHost".equals(mode)) return destination.replace("googlevideo.com", "example.org");
                        if ("redirectTrack".equals(mode)) return destination.replace("299", "401");
                        if ("redirectId".equals(mode)) return destination.replace("selected", "other");
                        if ("redirectDuplicate".equals(mode)) return destination + "&id=other";
                        return destination;
                    }
                    if ("ETag".equals(name)) return mode.equals("changed") && start > 0 ? "\"other\"" : "\"media\"";
                    if (!"Content-Range".equals(name) || mode.equals("missing") || mode.equals("full")) return null;
                    return "bytes " + (mode.equals("offset") ? start + 1 : start) + "-" + end + "/" +
                        (mode.equals("size") ? DATA.length + 1 : DATA.length);
                }

                @Override public long getContentLengthLong() { return end - start + (mode.equals("badlength") ? 3 : 1); }

                @Override public InputStream getInputStream() {
                    int until = end + 1;
                    if (mode.equals("interrupt") && requests.size() == 2 || mode.equals("truncated")) until -= 8;
                    if (mode.equals("overrun")) until++;
                    byte[] bytes = Arrays.copyOfRange(DATA, start, until);
                    if (mode.equals("webm") && start == 0)
                        System.arraycopy(new byte[]{0x1a, 0x45, (byte) 0xdf, (byte) 0xa3, 0, 0, 0, 0}, 0, bytes, 0, 8);
                    if (mode.equals("wrongtype")) bytes[4] = 'x';
                    received += bytes.length;
                    return new ByteArrayInputStream(bytes);
                }

                @Override public void connect() { }
                @Override public boolean usingProxy() { return false; }
                @Override public void disconnect() { }
            };
        }
    }

    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }
}
