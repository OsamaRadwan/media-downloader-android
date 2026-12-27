package com.codex.mediadownloader;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.util.HashSet;
import java.util.Set;
import java.util.zip.GZIPInputStream;
import org.json.JSONObject;

/** Bounded anonymous page reads. Redirects must resolve to a known post on the same service. */
final class PublicRequest {
    private static final int LIMIT = 6 * 1024 * 1024;
    private static final String PAGE_ACCEPT = "text/html,application/xhtml+xml,*/*;q=0.8";
    private final VideoStreamProbe.ConnectionFactory connection;
    private static final String MOBILE = "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36";
    private int remaining = 10;
    private Page expanded;
    private StreamResolver.Trace trace;

    void traceTo(StreamResolver.Trace sink) { trace = sink; }
    private void report(String host, String result) {
        if (trace != null) trace.event("public.http", "host=" + host + " " + result);
    }

    void redditSelection(String stage) {
        if (trace != null) trace.event("public.http", "host=embed.reddit.com phase=selection result=" + stage);
    }

    // Report the shape of an unusable document only. Never retain the post, account,
    // response body, signed asset URLs or an authentication challenge.
    void threadsMissing(PublicLink item, String body, boolean embed) {
        if (trace == null || item.source != PublicSource.THREADS) return;
        String pk;
        try { pk = InstagramResolver.idFromShortcode(item.id); }
        catch (Exception invalid) { pk = ""; }
        report("www.threads.com", "phase=selection document=" + (embed ? "embed" : "page") +
            " chars=" + body.length() + " code=" + body.contains(item.id) +
            " pk=" + (!pk.isEmpty() && body.contains(pk)) +
            " json=" + body.contains("application/json") +
            " media=" + body.contains("media_type") + " album=" + body.contains("carousel_media") +
            " photos=" + body.contains("image_versions2") + " videos=" + body.contains("video_versions") +
            " preview=" + body.contains("og:image"));
    }

    PublicRequest(VideoStreamProbe.ConnectionFactory connection) { this.connection = connection; }

    static final class Page {
        final PublicLink item;
        final String text;
        Page(PublicLink link, String body) { item = link; text = body; }
    }

    /** Never log or surface arbitrary response text. The worker may wait once for another public representation. */
    static final class Status extends IOException {
        static final long MAX_WAIT_MS = 5000;
        private static final long DEFAULT_DELAY_MS = 2000;
        final int code;
        final long delayMs;
        final boolean serverDelay;
        final boolean networkRefusal;

        Status(int status, String retryAfter) {
            this(status, retryAfter, false);
        }

        Status(int status, String retryAfter, boolean networkRefusal) {
            this(status, parseDelay(retryAfter, System.currentTimeMillis()), networkRefusal);
        }

        private Status(int status, long delayMs, boolean networkRefusal) {
            super("Public post request returned HTTP " + status + (status == 429 ?
                delayMs > MAX_WAIT_MS && delayMs < 86_400_000L ? ". Try again after " + ((delayMs + 999) / 1000) + " seconds."
                    : ". Please retry later." : ""));
            code = status;
            serverDelay = delayMs >= 0;
            this.delayMs = serverDelay ? delayMs : DEFAULT_DELAY_MS;
            this.networkRefusal = networkRefusal;
        }

        static long delay(String value, long now) {
            long millis = parseDelay(value, now);
            return millis < 0 ? DEFAULT_DELAY_MS : millis;
        }

        private static long parseDelay(String value, long now) {
            if (value == null || value.trim().isEmpty()) return -1;
            String raw = value.trim();
            if (raw.matches("[0-9]+")) {
                if (raw.length() > 10) return Long.MAX_VALUE / 2;
                return Long.parseLong(raw) * 1000L;
            }
            try {
                long until = java.time.ZonedDateTime.parse(raw, java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME)
                    .toInstant().toEpochMilli();
                return Math.max(0L, until - now);
            } catch (RuntimeException invalid) { return -1; }
        }

        void beforeAlternative() throws IOException, InterruptedException {
            if ((code != 429 && code != 502 && code != 503 && code != 504) || delayMs > MAX_WAIT_MS)
                throw this;
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException("Stopped");
            if (delayMs > 0) Thread.sleep(delayMs);
        }
    }

    private static final class Reply {
        final String text, target, type;
        Reply(String body, String redirect) { this(body, redirect, ""); }
        Reply(String body, String redirect, String type) {
            text = body; target = redirect; this.type = type;
        }
    }

    PublicLink expand(PublicLink start) throws Exception {
        if (!start.needsRedirect()) return start;
        expanded = follow(start, true);
        return expanded.item;
    }

    Page page(PublicLink start) throws Exception {
        if (expanded != null && !expanded.text.isEmpty() && expanded.item.url.equals(start.url)) return expanded;
        return follow(start, false);
    }

    private Page follow(PublicLink start, boolean resolveOnly) throws Exception {
        Set<String> visited = new HashSet<>();
        PublicLink current = start;
        for (int hop = 0; hop < 5; hop++) {
            if (!visited.add(current.url)) break;
            if (resolveOnly && !current.needsRedirect()) return new Page(current, "");
            // One ordinary GET handles both a redirect and a document with a canonical link.
            // No response body is read for 3xx. HEAD remains reserved for file type checks.
            Reply response = get(current.readUrl(), false);
            if (response.target == null && !current.unresolved) return new Page(current, response.text);
            String destination = response.target;
            if (destination == null) destination = PublicData.canonical(response.text);
            if (destination == null || destination.isEmpty())
                throw new IOException("No public post destination for " + start.source.name);
            PublicLink next = null;
            try { next = PublicLink.parse(URI.create(current.readUrl()).resolve(destination).toString()); }
            catch (IllegalArgumentException ignored) { }
            if (next == null && start.source == PublicSource.LIKEE && !start.unresolved)
                throw new IOException("Likee redirected away from this video. Use Share → Copy link in Likee.");
            if (next == null || next.source != start.source || !current.unresolved && !current.id.equals(next.id))
                throw new IOException("The " + start.source.name + " link did not lead to the selected post");
            // A short share page may itself contain the only copy of the public player.
            if (response.target == null && !next.needsRedirect()) return new Page(next, response.text);
            current = next;
        }
        throw new IOException("Could not expand this " + start.source.name + " post link");
    }

    /** Only for fixed provider endpoints constructed by the resolver. Never follow arbitrary response URLs. */
    String document(String address) throws Exception {
        Reply response = get(address, false);
        if (response.target != null) throw new IOException("The public post page redirected");
        return response.text;
    }

    /** A timeout, denial or unexpected response cannot establish that media is absent. */
    boolean hasMedia(PublicLink post, String address, String mime) throws Exception {
        if (!post.source.media(address)) throw new IOException("Unexpected media location");
        try {
            // Asking for HTML on an image endpoint can redirect a real file to a viewer page.
            Reply reply = get(address, false, null, null, mime);
            if (reply.target != null || reply.type == null || !reply.type.split(";", 2)[0].trim().equalsIgnoreCase(mime))
                throw new IOException("Could not confirm the public media type");
            return true;
        } catch (Status status) {
            if (status.code == 404) return false;
            throw status;
        }
    }

    JSONObject json(String address) throws Exception {
        return jsonForm(address, null, null);
    }

    /** For read-only, first-party public player queries made with a form body. */
    JSONObject jsonForm(String address, String referer, String form) throws Exception {
        Reply response = get(address, true, referer, form);
        if (response.target != null) throw new IOException("The public post service redirected");
        try { return new JSONObject(response.text); }
        catch (Exception malformed) { throw new IOException("No readable public post data"); }
    }

    private Reply get(String address, boolean json) throws Exception {
        return get(address, json, null, null);
    }

    private Reply get(String address, boolean json, String referer, String form) throws Exception {
        return get(address, json, referer, form, null);
    }

    private Reply get(String address, boolean json, String referer, String form, String headAccept) throws Exception {
        boolean headersOnly = headAccept != null;
        if (--remaining < 0 || PublicLink.https(address, 8192) == null)
            throw new IOException("Invalid public post request");
        if (Thread.currentThread().isInterrupted()) throw new IOException("Stopped");
        HttpURLConnection http = connection.open(new URL(address));
        HttpDeadline deadline = new HttpDeadline(http, 18);
        try {
            if (headersOnly) http.setRequestMethod("HEAD");
            http.setUseCaches(false);
            http.setInstanceFollowRedirects(false);
            http.setConnectTimeout(9000);
            http.setReadTimeout(14000);
            PublicLink post = PublicLink.parse(address);
            boolean embedded = address.endsWith("/embed") || "embed.reddit.com".equals(http.getURL().getHost());
            PublicSource.DocumentClient profile = "embed.reddit.com".equals(http.getURL().getHost()) ?
                PublicSource.DocumentClient.ANDROID : form != null ? PublicSource.DocumentClient.MOBILE :
                post == null ? PublicSource.DocumentClient.DEFAULT : post.source.documentClient();
            // Keep the selected source's client across document types, including an embed.
            if (profile != PublicSource.DocumentClient.ANDROID) {
                String agent = profile == PublicSource.DocumentClient.MOBILE ? MOBILE : StreamResolver.USER_AGENT;
                http.setRequestProperty("User-Agent", agent);
            }
            http.setRequestProperty("Accept", headersOnly ? headAccept : json ? "application/json" : PAGE_ACCEPT);
            http.setRequestProperty("Accept-Language", "en-US,en;q=0.9");
            http.setRequestProperty("Accept-Encoding", "gzip");
            if (form != null) {
                URI page = PublicLink.https(referer, 2048);
                if (form.length() > 4096 || page == null || !page.getHost().equals(http.getURL().getHost()))
                    throw new IOException("Invalid public player request");
                byte[] body = form.getBytes(StandardCharsets.UTF_8);
                http.setRequestMethod("POST");
                http.setDoOutput(true);
                http.setFixedLengthStreamingMode(body.length);
                http.setRequestProperty("Referer", referer);
                http.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
                try (OutputStream out = http.getOutputStream()) { out.write(body); }
            }
            int status = http.getResponseCode();
            boolean networkRefusal = status == 403 && !headersOnly && post != null &&
                post.source == PublicSource.REDDIT && post.needsRedirect() && redditNetworkRefusal(http);
            String retry = status == 429 ? http.getHeaderField("Retry-After") : null;
            Status limit = status == 429 ? new Status(status, retry) : null;
            boolean threads = post != null && post.source == PublicSource.THREADS;
            report(http.getURL().getHost(), "status=" + status + " phase=" +
                (json ? "data" : post != null && post.needsRedirect() ? "link" : headersOnly ? "media" :
                    embedded ? "embed" : "page") +
                (networkRefusal ? " reason=network_policy" : "") +
                (limit == null ? "" : " retryHeader=" + (retry != null && !retry.trim().isEmpty()) +
                    " delayMs=" + (threads ? ThreadsReadLimit.waitMillis(limit) : limit.delayMs)) +
                (threads ? " profile=" + profile.name().toLowerCase(java.util.Locale.ROOT) : "") +
                (threads && limit != null ? " notice=" + threadsNotice(http) +
                    " originMarker=" + (http.getHeaderField("X-FB-Request-ID") != null ||
                        http.getHeaderField("X-FB-Debug") != null || http.getHeaderField("X-FB-Trace-ID") != null) : ""));
            if (limit != null) throw limit;
            if (status == 301 || status == 302 || status == 303 || status == 307 || status == 308) {
                String next = http.getHeaderField("Location");
                if (next == null || next.length() > 8192) throw new IOException("Missing post redirect");
                return new Reply("", next);
            }
            if (status != 200) throw new Status(status, http.getHeaderField("Retry-After"), networkRefusal);
            if (headersOnly) return new Reply("", null, http.getContentType());
            try (InputStream raw = http.getInputStream();
                 InputStream stream = "gzip".equalsIgnoreCase(http.getContentEncoding()) ? new GZIPInputStream(raw) : raw) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[16384];
                int count;
                while ((count = stream.read(buffer)) != -1) {
                    if (out.size() + count > LIMIT) throw new IOException("Public post response is too large");
                    out.write(buffer, 0, count);
                }
                return new Reply(PageEvidence.remember(http, out.toString("UTF-8")), null);
            }
        } catch (Exception failure) {
            Exception error = deadline.translate(failure);
            if (!(error instanceof Status))
                report(http.getURL().getHost(), "failure=" + error.getClass().getSimpleName());
            throw error;
        } finally {
            deadline.close();
            http.disconnect();
        }
    }

    // Classify only the existing response. Never persist server text, correlation
    // identifiers, cookies, IP addresses or the contents of a response header.
    private static String threadsNotice(HttpURLConnection http) {
        try {
            InputStream error = http.getErrorStream();
            if (error == null) return "empty";
            try (InputStream raw = error;
                 InputStream input = "gzip".equalsIgnoreCase(http.getContentEncoding()) ?
                     new GZIPInputStream(raw) : raw) {
                byte[] bytes = new byte[16384];
                int total = 0;
                while (total < bytes.length && !Thread.currentThread().isInterrupted()) {
                    int count = input.read(bytes, total, bytes.length - total);
                    if (count <= 0) break;
                    total += count;
                }
                if (total == 0) return "empty";
                String text = new String(bytes, 0, total, StandardCharsets.UTF_8)
                    .toLowerCase(java.util.Locale.ROOT);
                if (text.contains("ip address") && (text.contains("blocked") ||
                        text.contains("limit") || text.contains("too many"))) return "address_limit";
                if (text.contains("automated behavior") || text.contains("automated requests"))
                    return "automation_notice";
                if (text.contains("please wait a few minutes") || text.contains("try again later") ||
                        text.contains("limit how often")) return "temporary_limit";
                if (text.contains("too many requests") || text.contains("rate limit"))
                    return "rate_limit";
                if (text.contains("login_required") || text.contains("log in to continue"))
                    return "login_required";
                return "unspecified";
            }
        } catch (IOException | RuntimeException ignored) {
            return "unreadable";
        }
    }

    // Classify only an explicit notice in the existing error response. Never retain
    // the body or record its text, addresses, arbitrary headers or account data.
    private static boolean redditNetworkRefusal(HttpURLConnection http) {
        final int max = 256 * 1024;
        try {
            String type = http.getContentType();
            if (type == null || !type.split(";", 2)[0].trim().equalsIgnoreCase("text/html")) return false;
            InputStream error = http.getErrorStream();
            if (error == null) return false;
            try (InputStream raw = error;
                 InputStream input = "gzip".equalsIgnoreCase(http.getContentEncoding()) ?
                     new GZIPInputStream(raw) : raw) {
                byte[] bytes = new byte[8192];
                String tail = "";
                int left = max;
                while (left > 0 && !Thread.currentThread().isInterrupted()) {
                    int count = input.read(bytes, 0, Math.min(left, bytes.length));
                    if (count <= 0) return false;
                    left -= count;
                    String chunk = tail + new String(bytes, 0, count, StandardCharsets.US_ASCII)
                        .toLowerCase(java.util.Locale.ROOT);
                    if (chunk.contains("blocked by network security")) return true;
                    tail = chunk.substring(Math.max(0, chunk.length() - 32));
                }
            }
        } catch (IOException | RuntimeException ignored) { /* The original HTTP status still applies. */ }
        return false;
    }
}
