package com.codex.mediadownloader;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/** One anonymous public lookup. No WebView, Android account or source-app cookies. */
final class FacebookResolver {
    static final int MAX_CHARS = 8 * 1024 * 1024;
    private static final String AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) " +
        "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";
    private final StreamResolver.Trace trace;
    private final CookieManager visitor = new CookieManager(null, CookiePolicy.ACCEPT_ORIGINAL_SERVER);
    private boolean initialized;

    private FacebookResolver(StreamResolver.Trace trace) { this.trace = trace; }

    static StreamResolver.Result resolve(String raw, StreamResolver.Trace trace) throws Exception {
        FacebookLinks.Link link = FacebookLinks.parse(raw);
        if (link == null) throw new IOException("Invalid Facebook post link");
        return new FacebookResolver(trace).resolve(link);
    }

    private StreamResolver.Result resolve(FacebookLinks.Link request) throws Exception {
        FacebookPage page = load(request);
        if (page.items.isEmpty()) {
            // Keep report context separate from the short, user-visible error.
            // Counts only. No URLs, cookies, post IDs or page content.
            String summary = page.resolutionSummary();
            log("unavailable", summary);
            throw new IOException(page.link.kind == FacebookLinks.Kind.STORY ?
                "Facebook did not publish this Story tab for anonymous viewing" :
                "Facebook did not publish media for this post",
                new IOException("Facebook media lookup " + summary));
        }
        int prefix = FacebookAlbum.complete(page, this::load);
        int count = page.items.size(), expanded = count - prefix;
        for (int index = 0; index < prefix; index++) {
            FacebookMedia item = page.items.get(index);
            // The feed often exposes only a scaled photo or video poster.
            // Never substitute a neighbour from the viewer or the parent cover.
            boolean attached = !item.id.equals(page.link.id) ||
                page.link.kind == FacebookLinks.Kind.POST || page.link.kind == FacebookLinks.Kind.ALBUM;
            if (attached && page.link.kind != FacebookLinks.Kind.STORY &&
                item.id.matches("[1-9][0-9]{4,24}") && (!item.video || !item.hasDash())) {
                String path = item.video ? "/reel/" + item.id + "/" : "/photo/?fbid=" + item.id;
                try {
                    FacebookPage detail = load(FacebookLinks.parse(FacebookLinks.ROOT + path));
                    if (detail.items.size() == 1 && item.id.equals(detail.items.get(0).id)) {
                        item.merge(detail.items.get(0));
                        expanded++;
                    }
                } catch (AccessFailure unavailable) {
                    if (unavailable.status == 429 || !item.available()) throw unavailable;
                    log("detail", "http=" + unavailable.status);
                } catch (Exception unavailable) {
                    if (!item.available()) throw unavailable;
                    log("detail", "unavailable=" + unavailable.getClass().getSimpleName());
                }
            }
            if (item.video && !item.hasDash() && page.link.kind != FacebookLinks.Kind.STORY &&
                item.id.matches("[1-9][0-9]{4,24}")) {
                try {
                    FacebookLinks.Link video = FacebookLinks.parse(FacebookLinks.ROOT + "/reel/" + item.id + "/");
                    String player = FacebookLinks.ROOT + "/plugins/video.php?href=" +
                        URLEncoder.encode(video.url, "UTF-8") + "&show_text=true&width=500";
                    FacebookPage embed = FacebookPage.parse(request(player, null, false), video);
                    item.merge(embed.items.get(0));
                    if (!attached) {
                        if (page.title.isEmpty()) page.title = embed.title;
                        if (page.profile.isEmpty()) page.profile = embed.profile;
                    }
                } catch (Exception unavailable) {
                    if (!item.available()) throw unavailable;
                    log("player", "unavailable=" + unavailable.getClass().getSimpleName());
                }
            }
        }
        StreamResolver.Result result = page.result();
        log("resolved", "kind=" + page.link.kind + " items=" + count + " enlarged=" +
            expanded + " streams=" + result.candidates.size() + " dated=" + (page.date > 0));
        return result;
    }

    private FacebookPage load(FacebookLinks.Link input) throws Exception {
        return load(input, "");
    }

    private FacebookPage load(FacebookLinks.Link input, String set) throws Exception {
        String url = input.url + (set.isEmpty() ? "" : "&set=" + set);
        FacebookLinks.Link[] target = {input};
        String html = null;
        boolean retry = false;
        try { html = request(url, target, false); }
        catch (AccessFailure error) {
            if (error.status != 400 && error.status != 403) throw error;
            retry = true;
        }
        FacebookPage page = null;
        if (html != null) {
            if (target[0].kind == FacebookLinks.Kind.SHORT &&
                FacebookHtml.canonical(PublicData.head(html)) == null) retry = true;
            else {
                page = FacebookPage.parse(html, target[0], set);
                retry = !page.complete() && !page.needsContinuation();
            }
        }
        if (retry) {
            try {
                if (!initialized) {
                    initialized = true;
                    request(FacebookLinks.ROOT + "/", null, true);
                }
                target[0] = input;
                String fresh = request(url, target, true);
                FacebookPage next = FacebookPage.parse(fresh, target[0], set);
                if (page == null || !next.items.isEmpty()) page = next;
            } catch (Exception e) {
                if (e instanceof AccessFailure && ((AccessFailure) e).status == 429) throw e;
                if (page == null && target[0].kind == FacebookLinks.Kind.VIDEO)
                    page = new FacebookPage(target[0]);
                if (page == null || page.items.isEmpty()) throw e;
                log("page", "visitor_unavailable=" + e.getClass().getSimpleName());
            }
        }
        return page;
    }

    static FacebookLinks.Link redirect(FacebookLinks.Link from, String location) throws IOException {
        FacebookLinks.Link next = FacebookLinks.parse(location);
        if (next == null) {
            try {
                java.net.URI destination = java.net.URI.create(location);
                if (FacebookLinks.host(destination.getHost()) &&
                    destination.getPath().matches("/(?:login(?:\\.php)?|checkpoint|recover)(?:/.*)?")) {
                    String item = FacebookLinks.isStory(from.url) ? "Story tab" : "item";
                    throw new IOException("Facebook requires sign-in for this " + item +
                        ". No public media was returned.");
                }
            } catch (IllegalArgumentException ignored) { }
            throw new IOException("Facebook redirected outside the public post");
        }
        if (FacebookLinks.permitsDestination(from, next)) return next;
        if (!FacebookLinks.sameOwner(from, next))
            throw new IOException("Facebook redirected to a different profile");
        if (from.id.equals(next.id) && next.kind == from.kind) return next;
        if (from.kind == FacebookLinks.Kind.POST && (next.kind == FacebookLinks.Kind.VIDEO ||
            next.kind == FacebookLinks.Kind.PHOTO ||
            from.id.startsWith("pfbid") && next.kind == FacebookLinks.Kind.POST)) return next;
        throw new IOException("Facebook redirected to a different post");
    }

    private String request(String location, FacebookLinks.Link[] target, boolean useVisitor) throws Exception {
        URL url = new URL(location);
        for (int hop = 0; hop < 6; hop++) {
            HttpURLConnection connection = NetworkRouteStore.open(url);
            HttpDeadline deadline = new HttpDeadline(connection, 20);
            try {
                connection.setConnectTimeout(9500);
                connection.setReadTimeout(14000);
                connection.setInstanceFollowRedirects(false);
                connection.setRequestProperty("User-Agent", AGENT);
                connection.setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8");
                connection.setRequestProperty("Accept-Language", "en-US,en;q=0.9");
                connection.setRequestProperty("Accept-Encoding", "gzip");
                connection.setRequestProperty("Sec-Fetch-Dest", "document");
                connection.setRequestProperty("Sec-Fetch-Mode", "navigate");
                connection.setRequestProperty("Sec-Fetch-Site", "none");
                connection.setRequestProperty("Upgrade-Insecure-Requests", "1");
                if (useVisitor) {
                    for (Map.Entry<String, List<String>> header :
                        visitor.get(url.toURI(), Collections.emptyMap()).entrySet())
                        if ("Cookie".equalsIgnoreCase(header.getKey()) && !header.getValue().isEmpty())
                            connection.setRequestProperty("Cookie", String.join("; ", header.getValue()));
                }
                int status = connection.getResponseCode();
                log("http", "http=" + status + " hop=" + hop + " visitor=" + useVisitor +
                    " kind=" + (target == null ? "aux" : target[0].kind));
                if (useVisitor) visitor.put(url.toURI(), connection.getHeaderFields());
                if (status >= 300 && status < 400) {
                    String field = connection.getHeaderField("Location");
                    if (target == null || field == null) throw new IOException("Facebook public page unavailable");
                    URL next = new URL(url, field);
                    target[0] = redirect(target[0], next.toString());
                    url = new URL(target[0].url);
                    continue;
                }
                if (status != 200) throw new AccessFailure(status);
                if (target == null && useVisitor) return "";
                try (InputStream stream = "gzip".equalsIgnoreCase(connection.getContentEncoding()) ?
                        new GZIPInputStream(connection.getInputStream()) : connection.getInputStream();
                     ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                    byte[] buffer = new byte[32768];
                    int count;
                    while ((count = stream.read(buffer)) != -1) {
                        if (output.size() + count > MAX_CHARS)
                            throw new IOException("Facebook public response is too large");
                        output.write(buffer, 0, count);
                    }
                    return PageEvidence.remember(connection, output.toString(StandardCharsets.UTF_8.name()));
                }
            } catch (Exception failure) {
                throw deadline.translate(failure);
            } finally {
                deadline.close();
                connection.disconnect();
            }
        }
        throw new IOException("Facebook redirected too many times");
    }

    private void log(String event, String detail) {
        if (trace != null) trace.event("facebook." + event, detail);
    }

    private static final class AccessFailure extends IOException {
        final int status;
        AccessFailure(int status) { super("Facebook public page returned HTTP " + status); this.status = status; }
    }
}
