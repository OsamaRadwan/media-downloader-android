package com.codex.mediadownloader;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.zip.GZIPInputStream;

/** A public browser document GET. The normal downloader alone fetches media bytes. */
final class BrowserPageRequest {
    static final int MAX_BYTES = 4 * 1024 * 1024;
    final BrowserPost post;
    final String html;
    final String policy;
    private final VideoStreamProbe.ConnectionFactory embedTransport;

    static final class InstagramSignIn extends IOException {
        final int status;
        InstagramSignIn(int status) {
            super("Instagram redirected the public browser request to sign-in");
            this.status = status;
        }
    }

    static final class UnverifiedRedirect extends IOException {
        UnverifiedRedirect() { super("Public redirect did not identify the selected post"); }
    }

    private static boolean signIn(BrowserPost post, String location) {
        if (!"instagram".equals(post.platform) || location == null || location.length() > 8192) return false;
        try {
            URI next = PublicLink.https(URI.create(post.url).resolve(location).toString(), 8192);
            return next != null && ("www.instagram.com".equalsIgnoreCase(next.getHost()) ||
                "instagram.com".equalsIgnoreCase(next.getHost())) &&
                next.getRawPath().matches("/accounts/login/?");
        } catch (IllegalArgumentException bad) { return false; }
    }

    BrowserPageRequest(BrowserPost post, String html, String policy,
                       VideoStreamProbe.ConnectionFactory embedTransport) {
        this.post = post;
        this.html = html;
        this.policy = policy == null ? "" : policy;
        this.embedTransport = embedTransport;
    }

    boolean canRender() {
        return embedTransport == null && policy.length() <= 8192 && !policy.contains("\r") && !policy.contains("\n");
    }

    StreamResolver.Result media(int expected) throws Exception {
        if (embedTransport == null) return BrowserDocument.read(post, html, expected);
        StreamResolver.Result result = RedditPage.embedded(post.link, html, new PublicRequest(embedTransport));
        if (result == null) throw BrowserPost.invalid();
        return result;
    }

    static BrowserPageRequest load(BrowserPost post, String agent,
            VideoStreamProbe.ConnectionFactory transport) throws Exception {
        Set<String> visited = new HashSet<>();
        boolean redditShort = post.alias() && "reddit".equals(post.platform);
        String issued=null;
        long deadline = System.nanoTime() + 12_000_000_000L;
        while (visited.size() < 3 && visited.add(post.url)) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException("Stopped");
            int budget = (int) ((deadline - System.nanoTime()) / 1_000_000L);
            if (budget < 500) throw new IOException("Browser request timed out");
            // The native short-link redirect can supply a public community permalink.
            // Use the normal reader's exact embed as the single destination document.
            // Never try the embed after a refusal or follow a redirect out of it.
            boolean embed = redditShort && !post.alias() && post.link != null &&
                post.link.redditPath.startsWith("/r/");
            String address = embed ? "https://embed.reddit.com" + post.link.redditPath :
                issued!=null ? issued : post.url;
            issued=null;
            HttpURLConnection http = transport.open(new URL(address));
            try (HttpDeadline timeout = new HttpDeadline(http, (budget + 999) / 1000)) {
                http.setInstanceFollowRedirects(false);
                http.setUseCaches(false);
                http.setConnectTimeout(Math.min(budget, 5000));
                http.setReadTimeout(Math.min(budget, 7500));
                http.setRequestMethod("GET");
                http.setRequestProperty("User-Agent", agent);
                http.setRequestProperty("Accept", "text/html,application/xhtml+xml;q=0.9");
                http.setRequestProperty("Accept-Language", Locale.getDefault().toLanguageTag() + ",en;q=0.7");
                http.setRequestProperty("Accept-Encoding", "gzip");
                http.setRequestProperty("Upgrade-Insecure-Requests", "1");
                int status = http.getResponseCode();
                if (status == 301 || status == 302 || status == 303 || status == 307 || status == 308) {
                    if (embed) throw BrowserPost.invalid();
                    String location = http.getHeaderField("Location");
                    if (signIn(post, location)) throw new InstagramSignIn(status);
                    BrowserPost prior=post;
                    try { post = prior.redirect(location); }
                    catch(IOException different) { throw new UnverifiedRedirect(); }
                    issued=publicDestination(prior,post,location);
                    continue;
                }
                if (status != 200) throw new PublicRequest.Status(status, http.getHeaderField("Retry-After"));
                String content = http.getContentType();
                String type = content == null ? "" : content.split(";", 2)[0].trim();
                if (!("text/html".equalsIgnoreCase(type) ||
                    "application/xhtml+xml".equalsIgnoreCase(type)) ||
                    http.getContentLengthLong() > MAX_BYTES || http.getHeaderField("Content-Disposition") != null &&
                    http.getHeaderField("Content-Disposition").toLowerCase(Locale.ROOT).contains("attachment"))
                    throw BrowserPost.invalid();
                try (InputStream raw = http.getInputStream();
                     InputStream in = "gzip".equalsIgnoreCase(http.getContentEncoding()) ?
                        new GZIPInputStream(raw) : raw) {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    byte[] buffer = new byte[16384];
                    int size;
                    while ((size = in.read(buffer)) != -1) {
                        if (Thread.currentThread().isInterrupted()) throw new InterruptedException("Stopped");
                        if (out.size() + size > MAX_BYTES || System.nanoTime() > deadline)
                            throw new IOException("Browser response exceeded the read budget");
                        out.write(buffer, 0, size);
                    }
                    String document=out.toString(StandardCharsets.UTF_8.name());
                    if (post.alias()) {
                        // A public share landing page can name the exact permalink twice rather
                        // than issue a redirect. Never execute its HTML at a different origin.
                        post=landing(post,document);
                        continue;
                    }
                    return new BrowserPageRequest(post, document,
                        http.getHeaderField("Content-Security-Policy"),
                        embed ? transport : null);
                }
            } finally { http.disconnect(); }
        }
        throw BrowserPost.invalid();
    }

    // A first-party short-link response can supply a temporary GET address. Keep it only
    // for the exact hop the public server named. Never accept share parameters from the
    // original input, append them to the next hop or expose them to WebView or history.
    static String publicDestination(BrowserPost before,BrowserPost after,String location) {
        if (!before.alias() || !"rednote".equals(before.platform) || !"rednote".equals(after.platform) ||
            after.alias() || location==null) return null;
        URI issued=PublicLink.https(location,8192);
        if (issued==null || issued.getRawFragment()!=null || issued.getRawQuery()==null ||
            !RedNoteLinks.postId(location).equalsIgnoreCase(after.id) ||
            !after.url.equals("https://"+issued.getHost().toLowerCase(Locale.ROOT)+issued.getRawPath())) return null;
        return issued.toString();
    }

    static BrowserPost landing(BrowserPost alias,String html) throws IOException {
        if (!alias.alias() || !("rednote".equals(alias.platform)||"tiktok".equals(alias.platform)) ||
            PageOutcome.accessGate(html)) throw new UnverifiedRedirect();
        java.util.Map<String,String> meta=PublicData.head(html);
        String address=meta.get("canonical"), openGraph=meta.get("og:url");
        if (address==null || openGraph==null) throw new UnverifiedRedirect();
        BrowserPost exact=alias.redirect(address);
        if (exact.alias() || !exact.matches(openGraph) || !exact.url.equals(alias.redirect(openGraph).url))
            throw new UnverifiedRedirect();
        return exact;
    }
}
