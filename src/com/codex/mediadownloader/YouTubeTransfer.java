package com.codex.mediadownloader;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.RandomAccessFile;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** One media representation, requested in contiguous bounded ranges. */
final class YouTubeTransfer {
    private static final int CHUNK = 4 * 1024 * 1024;
    private static final Pattern LENGTH = Pattern.compile("[?&]clen=(\\d+)(?:&|$)");
    private static final Pattern RANGE = Pattern.compile("bytes (\\d+)-(\\d+)/(\\d+)", Pattern.CASE_INSENSITIVE);

    private static final Pattern DURATION = Pattern.compile("[?&]dur=([0-9]{1,9}(?:\\.[0-9]{1,6})?)(?:&|$)");

    interface Progress {
        void update(long written, long total);
        void waitForNetwork() throws IOException;
    }

    private YouTubeTransfer() { }

    static long length(String url) {
        Matcher matcher = LENGTH.matcher(url);
        if (!matcher.find()) return -1;
        try { return Long.parseLong(matcher.group(1)); }
        catch (NumberFormatException invalid) { return -1; }
    }

    static long durationMs(String url) {
        Matcher match = DURATION.matcher(url);
        return match.find() ? Math.round(Double.parseDouble(match.group(1)) * 1000) : -1;
    }

    /** Try another equally large rendition only when the preferred format is refused.
     * Never download an entire track to compare options or fall back to a smaller video. */
    static StreamResolver.Candidate select(List<StreamResolver.Candidate> ranked,
            VideoStreamProbe.ConnectionFactory factory) throws Exception {
        Invalid refused = null;
        Set<String> failed = new HashSet<>();
        for (StreamResolver.Candidate candidate : ranked) {
            if (candidate.width != ranked.get(0).width || candidate.height != ranked.get(0).height)
                continue;
            if (failed.contains(candidate.url) || failed.contains(candidate.audioUrl)) continue;
            String checking = candidate.url;
            try {
                verifyEnd(checking, factory);
                checking = candidate.audioUrl;
                verifyEnd(checking, factory);
                return candidate;
            } catch (Invalid unavailable) {
                if (!unavailable.alternativeAllowed) throw unavailable;
                failed.add(checking);
                refused = unavailable;
            }
        }
        if (refused != null) throw new Invalid("YouTube did not provide a complete full-resolution stream (" +
            refused.getMessage() + ")");
        throw new Invalid("YouTube did not provide a usable stream");
    }

    /** A player can advertise a complete file but serve only its beginning.
     * Check the final KiB before committing to a large or long transfer. */
    static void verifyEnd(String url, VideoStreamProbe.ConnectionFactory factory) throws Exception {
        if (url == null || url.isEmpty()) return;
        if (!YouTubeVideo.streamUrl(url)) throw new Invalid("Invalid YouTube stream");
        long total = length(url);
        if (total <= 1024 || (total <= CHUNK && durationMs(url) < 60000)) return;
        long start = total - 1024;
        try (Part part = range(factory, url, start, total - 1, null)) {
            HttpURLConnection connection = part.connection;
            int code = part.status;
            long bytes = connection.getContentLengthLong();
            String header = connection.getHeaderField("Content-Range");
            if (code == 200 && bytes == total && header == null) return;
            if (code != 206)
                throw new Invalid("HTTP " + code, code == 403 || code == 404 || code == 410);
            Matcher match = RANGE.matcher(header == null ? "" : header);
            if (!match.matches() || number(match.group(1)) != start || number(match.group(2)) != total - 1 ||
                number(match.group(3)) != total || bytes >= 0 && bytes != 1024)
                throw new Invalid("YouTube returned a different final range");
            try (InputStream input = connection.getInputStream()) {
                byte[] last = new byte[1024];
                int received = 0;
                while (received < last.length) {
                    int n = input.read(last, received, last.length - received);
                    if (n < 0) throw new Invalid("YouTube returned an incomplete final range");
                    received += n;
                }
                if (input.read() != -1) throw new Invalid("Unexpected bytes in YouTube final range");
            }
        }
    }

    private static final class Part implements AutoCloseable {
        final HttpURLConnection connection;
        final int status;
        Part(HttpURLConnection connection, int status) {
            this.connection = connection;
            this.status = status;
        }
        @Override public void close() { connection.disconnect(); }
    }

    private static Part range(VideoStreamProbe.ConnectionFactory factory, String url,
            long start, long end, String validator) throws Exception {
        for (int hop = 0; hop < 4; hop++) {
            HttpURLConnection connection = factory.open(new URL(url));
            boolean handedOff = false;
            HttpDeadline deadline = new HttpDeadline(connection, 20);
            try {
                connection.setUseCaches(false);
                connection.setInstanceFollowRedirects(false);
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(30000);
                connection.setRequestProperty("User-Agent", YouTubeResolver.AGENT);
                connection.setRequestProperty("Accept", "*/*");
                connection.setRequestProperty("Accept-Encoding", "identity");
                connection.setRequestProperty("Range", "bytes=" + start + "-" + end);
                if (validator != null) connection.setRequestProperty("If-Range", validator);
                int code = connection.getResponseCode();
                if (code != 301 && code != 302 && code != 303 && code != 307 && code != 308) {
                    handedOff = true;
                    return new Part(connection, code);
                }
                String target = connection.getHeaderField("Location");
                if (!YouTubeVideo.streamUrl(target) || !identity(url).equals(identity(target)))
                    throw new Invalid("YouTube redirected to another stream");
                url = target;
            } catch (Exception failure) {
                throw deadline.translate(failure);
            } finally {
                deadline.close();
                if (!handedOff) connection.disconnect();
            }
        }
        throw new Invalid("Too many YouTube stream redirects");
    }

    /** Media servers may change during a download. The resource and track must stay identical. */
    private static Map<String, String> identity(String url) throws Invalid {
        Map<String, String> values = new HashMap<>();
        for (String pair : URI.create(url).getRawQuery().split("&")) {
            int equals = pair.indexOf('=');
            if (equals < 1) continue;
            String key = pair.substring(0, equals);
            switch (key) {
                case "id": case "itag": case "clen": case "mime": case "lmt": case "dur": case "source":
                    if (values.put(key, pair.substring(equals + 1)) != null)
                        throw new Invalid("Ambiguous YouTube stream identity");
                    break;
            }
        }
        if (values.getOrDefault("id", "").isEmpty() || values.getOrDefault("itag", "").isEmpty())
            throw new Invalid("Missing YouTube stream identity");
        return values;
    }

    static void receive(String url, File target, Progress progress, boolean webmVp9) throws Exception {
        receive(url, target, progress, NetworkRouteStore::open, CHUNK, webmVp9);
    }

    static void receive(String url, File target, Progress progress,
                        VideoStreamProbe.ConnectionFactory factory, int chunk) throws Exception {
        receive(url, target, progress, factory, chunk, false);
    }

    static void receive(String url, File target, Progress progress,
                        VideoStreamProbe.ConnectionFactory factory, int chunk, boolean webmVp9) throws Exception {
        if (!YouTubeVideo.streamUrl(url) || chunk < 1024) throw new IOException("Invalid YouTube stream");
        long total = length(url);
        long offset = 0;
        int retries = 0;
        String validator = null;
        byte[] buffer = new byte[65536];
        try (RandomAccessFile file = new RandomAccessFile(target, "rw")) {
            file.setLength(0);
            while (total < 0 || offset < total) {
                if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Stopped");
                progress.waitForNetwork();
                long end = offset + chunk - 1;
                if (total > 0) end = Math.min(end, total - 1);
                try (Part part = range(factory, url, offset, end, validator)) {
                    HttpURLConnection connection = part.connection;
                    url = connection.getURL().toString();
                    int code = part.status;
                    long bytes = connection.getContentLengthLong();
                    String header = connection.getHeaderField("Content-Range");
                    if (code == 200 && offset == 0 && header == null && bytes > 0) {
                        if (total > 0 && total != bytes) throw new Invalid("YouTube stream size changed");
                        total = bytes;
                        end = total - 1;
                    } else if (code == 206) {
                        Matcher m = RANGE.matcher(header == null ? "" : header);
                        if (!m.matches()) throw new Invalid("Missing YouTube Content-Range");
                        long declared = number(m.group(3));
                        if (declared < 1024 || total > 0 && declared != total || number(m.group(1)) != offset ||
                            number(m.group(2)) != Math.min(end, declared - 1))
                            throw new Invalid("YouTube returned a different byte range");
                        end = Math.min(end, declared - 1);
                        total = declared;
                    } else if (code >= 500 && code <= 599) {
                        throw new IOException("YouTube stream returned HTTP " + code);
                    } else {
                        throw new Invalid("YouTube stream returned HTTP " + code);
                    }
                    if (bytes >= 0 && bytes != end - offset + 1)
                        throw new Invalid("Inconsistent YouTube response length");
                    String etag = connection.getHeaderField("ETag");
                    String current = etag != null && !etag.startsWith("W/") ? etag :
                        connection.getHeaderField("Last-Modified");
                    if (validator != null && !validator.equals(current))
                        throw new Invalid("YouTube stream changed while downloading");
                    validator = current;
                    file.seek(offset);
                    try (InputStream input = connection.getInputStream()) {
                        boolean headerChecked = offset != 0;
                        while (file.getFilePointer() <= end) {
                            int count = input.read(buffer, 0, (int) Math.min(buffer.length, end + 1 - file.getFilePointer()));
                            if (count == -1) throw new IOException("YouTube transfer interrupted");
                            file.write(buffer, 0, count);
                            if (!headerChecked && file.getFilePointer() >= 8) {
                                long position = file.getFilePointer();
                                file.seek(webmVp9 ? 0 : 4);
                                // WebM begins with an EBML header. MP4 starts with an ftyp box.
                                if (file.readInt() != (webmVp9 ? 0x1a45dfa3 : 0x66747970))
                                    throw new Invalid(webmVp9 ? "Expected WebM from YouTube" : "Expected MP4 from YouTube");
                                file.seek(position);
                                headerChecked = true;
                            }
                            progress.update(file.getFilePointer(), total);
                        }
                        if (input.read() != -1) throw new Invalid("Excess data in YouTube stream");
                    }
                    offset = end + 1;
                    retries = 0;
                } catch (Invalid invalid) {
                    throw invalid;
                } catch (IOException interrupted) {
                    if (++retries > 2 || Thread.currentThread().isInterrupted()) throw interrupted;
                    file.setLength(offset);
                }
            }
            if (total < 1024 || file.length() != total) throw new IOException("Incomplete YouTube stream");
        }
    }

    private static long number(String value) throws IOException {
        try { return Long.parseLong(value); }
        catch (NumberFormatException invalid) { throw new Invalid("Invalid stream size"); }
    }

    private static final class Invalid extends IOException {
        final boolean alternativeAllowed;
        Invalid(String message) { this(message, false); }
        Invalid(String message, boolean alternativeAllowed) {
            super(message);
            this.alternativeAllowed = alternativeAllowed;
        }
    }
}
