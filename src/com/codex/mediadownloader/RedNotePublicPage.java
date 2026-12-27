package com.codex.mediadownloader;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.ConnectException;
import java.net.HttpURLConnection;
import java.net.NoRouteToHostException;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

/** Public redirects and the final note are read on the configured connection. */
final class RedNotePublicPage {
    private static final String MOBILE_AGENT = "Mozilla/5.0 (Linux; Android 15; Pixel 9 Pro) " +
        "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36";
    final String url, html;

    private RedNotePublicPage(String url, String html) {
        this.url = url;
        this.html = html;
    }

    static RedNotePublicPage read(String input, String savedId, StreamResolver.Trace trace,
            VideoStreamProbe.ConnectionFactory http) throws Exception {
        if (!RedNoteLinks.accepts(input)) throw new IOException("Invalid RedNote post link");
        String expected = savedId != null && savedId.matches("[a-fA-F0-9]{24}") ? savedId : "";
        boolean switched = false;
        String current = input;
        Set<String> seen = new HashSet<>();
        for (int hop = 0; hop < 6; hop++) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException("Stopped");
            if (!RedNoteLinks.accepts(current)) throw new IOException("RedNote did not open a public post");
            boolean shortLink = RedNoteLinks.isShortLink(current);
            if (shortLink) current = RedNoteLinks.cleanShort(current);
            String id = RedNoteLinks.postId(current);
            if (!id.isEmpty()) {
                if (!expected.isEmpty() && !id.equalsIgnoreCase(expected))
                    throw new IOException("RedNote redirected to another post");
                expected = id;
            }
            if (!seen.add(current)) throw new IOException("RedNote repeated a redirect");
            Reply reply;
            try {
                reply = request(current, shortLink, http, trace);
            } catch (IOException failure) {
                if (!shortLink || Thread.currentThread().isInterrupted() || !transientConnection(failure))
                    throw failure;
                if (trace != null) trace.event("rednote.redirect", "reason=" +
                    failure.getClass().getSimpleName() + " alternateUsed=" + switched + " known=" + !expected.isEmpty());
                if (!switched) {
                    current = RedNoteLinks.otherShortHost(current);
                    switched = true;
                    continue;
                }
                // Only a previously verified note ID can supply an independent public permalink.
                if (expected.isEmpty())
                    throw new IOException("RedNote's short link could not be reached. Retry or use the full post link.");
                current = "https://www.rednote.com/discovery/item/" + expected;
                continue;
            }
            if (reply.next != null) {
                current = reply.next;
                continue;
            }
            if (shortLink && switched)
                throw new IOException("RedNote did not confirm the destination of its short link");
            return new RedNotePublicPage(current, reply.body);
        }
        throw new IOException("RedNote redirected too many times");
    }

    private static boolean transientConnection(IOException e) {
        return e instanceof SocketTimeoutException || e instanceof ConnectException ||
            e instanceof NoRouteToHostException || HttpDeadline.nameLookupFailed(e);
    }

    private static final class Reply {
        final String next, body;
        Reply(String next, String body) { this.next = next; this.body = body; }
    }

    private static Reply request(String address, boolean shortLink,
            VideoStreamProbe.ConnectionFactory http, StreamResolver.Trace trace) throws Exception {
        URL url = new URL(address);
        HttpURLConnection connection = http.open(url);
        HttpDeadline deadline = new HttpDeadline(connection, shortLink ? 9 : 23);
        try {
            connection.setUseCaches(false);
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(shortLink ? 3500 : 15000);
            connection.setReadTimeout(shortLink ? 5000 : 20000);
            connection.setRequestProperty("User-Agent", MOBILE_AGENT);
            connection.setRequestProperty("Accept", "text/html,application/xhtml+xml");
            int status = connection.getResponseCode();
            if (trace != null) trace.event("rednote.page", "host=" + url.getHost() + " http=" + status +
                " bytes=" + connection.getContentLengthLong());
            if (status == 301 || status == 302 || status == 303 || status == 307 || status == 308) {
                String target = connection.getHeaderField("Location");
                if (target == null || target.length() > 8192) throw new IOException("Invalid RedNote redirect");
                return new Reply(new URL(url, target).toString(), null);
            }
            if (status != 200) throw new PublicRequest.Status(status, connection.getHeaderField("Retry-After"));
            try (InputStream in = connection.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[16384];
                int count;
                while ((count = in.read(buffer)) != -1) {
                    if (out.size() + count > RedNoteResolver.MAX_PAGE_BYTES)
                        throw new IOException("RedNote post page is too large");
                    out.write(buffer, 0, count);
                }
                return new Reply(null, PageEvidence.remember(connection, out.toString(StandardCharsets.UTF_8.name())));
            }
        } catch (Exception failure) {
            throw deadline.translate(failure);
        } finally {
            deadline.close();
            connection.disconnect();
        }
    }
}
