package com.codex.mediadownloader;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** One post request. A server cooldown also applies to optional quality and metadata reads. */
final class InstagramPostPages {
    private static final Pattern POST = Pattern.compile(
        "/(?:p|reel|tv)/([A-Za-z0-9_-]{5,20})(/embed(?:/captioned)?)?/?");
    private final VideoStreamProbe.ConnectionFactory http;
    private final StreamResolver.Trace trace;
    private PublicRequest.Status stopped;
    private boolean attempted;
    private boolean postRead;
    private boolean rejectedRedirect;

    /** The public page is unavailable. Never send a request to the sign-in destination. */
    static final class PageUnavailable extends IOException {
        PageUnavailable() { super("Instagram did not return public media for this post"); }
    }

    InstagramPostPages(StreamResolver.Trace trace) { this(NetworkRouteStore::open, trace); }

    InstagramPostPages(VideoStreamProbe.ConnectionFactory http, StreamResolver.Trace trace) {
        this.http = http;
        this.trace = trace;
    }

    boolean canRead() { return stopped == null && !rejectedRedirect && !Thread.currentThread().isInterrupted(); }
    boolean readPostRoute() { return postRead; }

    String embed(String url, String agent) throws Exception {
        if (stopped != null) throw stopped;
        return fetch(url, agent, false, true);
    }

    String modern(String url) throws Exception {
        if (stopped != null) throw stopped;
        return fetch(url, null, true, true);
    }

    String afterTemporaryFailure(String embed, PublicRequest.Status status) throws Exception {
        if (attempted || status != stopped || status.code == 429 && !status.serverDelay) throw status;
        attempted = true;
        status.beforeAlternative();
        if (trace != null) trace.event("instagram.public_alternative",
            "route=embed status=" + status.code + " waitMs=" + status.delayMs);
        return fetch(embed, null, false, true);
    }

    /** A normal Reel-to-post redirect may keep the shortcode. Never follow a login, new post or external host. */
    private static String samePost(String original, String location) throws IOException {
        if (location != null && location.length() <= 4096) {
            try {
                URI start = URI.create(original);
                URI target = PublicLink.https(start.resolve(location).toString(), 8192);
                if (target != null && ("www.instagram.com".equalsIgnoreCase(target.getHost()) ||
                        "instagram.com".equalsIgnoreCase(target.getHost()))) {
                    Matcher from = POST.matcher(start.getRawPath());
                    Matcher to = POST.matcher(target.getRawPath());
                    // A sign-in URL, even with a next parameter, is never a post address.
                    if (from.matches() && (target.getRawPath().matches("/accounts/login/?") ||
                            from.group(2) != null && to.matches() && from.group(1).equals(to.group(1)) &&
                            to.group(2) == null))
                        throw new PageUnavailable();
                    if (from.matches() && to.matches() && from.group(1).equals(to.group(1)) &&
                            (from.group(2) == null) == (to.group(2) == null)) {
                        String next = "https://" + target.getHost() + target.getRawPath();
                        if (!next.equals(original)) return next;
                    }
                }
            } catch (IllegalArgumentException invalid) { /* No raw redirect in diagnostics. */ }
        }
        throw new IOException("Instagram did not open the selected public post");
    }

    private String fetch(String url, String agent, boolean modern, boolean allowRedirect) throws Exception {
        String next;
        if (Thread.currentThread().isInterrupted()) throw new InterruptedException("Stopped");
        URL request = new URL(url);
        if (modern && request.getPath().startsWith("/p/")) postRead = true;
        HttpURLConnection connection = http.open(request);
        HttpDeadline deadline = new HttpDeadline(connection, 23);
        try {
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(20000);
            connection.setUseCaches(false);
            connection.setInstanceFollowRedirects(false);
            // Let Android identify its own HTTP client for public post and embed requests.
            // The separate Story profile lookup retains its existing request settings.
            if (agent != null) connection.setRequestProperty("User-Agent", agent);
            connection.setRequestProperty("Accept", "text/html,application/xhtml+xml");
            connection.setRequestProperty("Accept-Language", "en-US,en;q=0.9");
            int status = connection.getResponseCode();
            if (trace != null) trace.event(modern ? "instagram.page" : "instagram.embed",
                "route=" + (modern ? request.getPath().startsWith("/p/") ? "post" : "reel" : "embed") +
                " http=" + status + " bytes=" + connection.getContentLengthLong());
            if (status == 301 || status == 302 || status == 303 || status == 307 || status == 308) {
                try {
                    next = samePost(url, connection.getHeaderField("Location"));
                    if (!allowRedirect) throw new IOException("Instagram redirected this post twice");
                } catch (PageUnavailable unavailable) {
                    if (trace != null) trace.event("instagram.redirect", "public_page_unavailable=true");
                    throw unavailable;
                } catch (IOException invalid) {
                    rejectedRedirect = true;
                    throw invalid;
                }
            } else if (status != 200) {
                PublicRequest.Status error = new PublicRequest.Status(status, connection.getHeaderField("Retry-After"));
                if (status == 401 || status == 403 || status == 429 || status == 502 || status == 503 || status == 504)
                    stopped = error;
                throw error;
            } else return PageEvidence.remember(connection, body(connection));
        } catch (Exception failure) {
            throw deadline.translate(failure);
        } finally {
            deadline.close();
            connection.disconnect();
        }
        return fetch(next, agent, modern, false);
    }

    private static String body(HttpURLConnection connection) throws IOException {
        try (InputStream input = connection.getInputStream(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[32768];
            int count;
            while ((count = input.read(buffer)) != -1) {
                if (output.size() + count > InstagramResolver.MAX_PAGE_BYTES)
                    throw new IOException("Instagram public page is too large");
                output.write(buffer, 0, count);
            }
            return output.toString(StandardCharsets.UTF_8.name());
        }
    }
}
