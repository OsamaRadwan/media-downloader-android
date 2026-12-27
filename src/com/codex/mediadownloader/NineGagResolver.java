package com.codex.mediadownloader;

import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONObject;
import org.json.JSONTokener;
import static com.codex.mediadownloader.PublicData.*;
import static com.codex.mediadownloader.StreamResolver.Candidate;
import static com.codex.mediadownloader.StreamResolver.Result;

/** One public 9GAG post. A video and its poster have the same post ID. */
final class NineGagResolver {
    static final String CHECK_AUDIO = "ninegag_mp4";
    private static final String HOST = "img-9gag-fun.9cache.com";
    private static final Pattern FILE = Pattern.compile(
        "/photo/([A-Za-z0-9]{5,14})_[A-Za-z0-9-]{1,40}\\.(?:mp4|webm|jpe?g|webp|png|gif)");
    private static final Pattern CONFIG = Pattern.compile(
        "(?:window\\.)?_config\\s*=\\s*(?:JSON\\.parse\\(\\s*)?|<script\\s+[^>]{0,512}id=[\"']__NEXT_DATA__[\"'][^>]*>");
    private final PublicPost post;
    private final String base;
    private final List<Candidate> videos = new ArrayList<>();
    private final List<String> photos = new ArrayList<>();
    private int width, height;
    private boolean movie, still, soundDeclared;
    private String animation = "";

    private NineGagResolver(PublicLink item) throws IOException {
        if (item == null || item.source != PublicSource.NINEGAG || item.unresolved)
            throw new IOException("Expected a 9GAG post");
        post = new PublicPost(item);
        base = "https://" + HOST + "/photo/" + item.id + "_";
    }

    static String assetId(URI uri) {
        if (uri == null || !"https".equalsIgnoreCase(uri.getScheme()) ||
            !HOST.equalsIgnoreCase(uri.getRawAuthority()) || uri.getRawFragment() != null) return "";
        Matcher match = FILE.matcher(uri.getRawPath());
        return match.matches() ? match.group(1) : "";
    }

    static Result resolve(PublicLink item, PublicRequest client) throws Exception {
        NineGagResolver reader = new NineGagResolver(item);
        String html = "";
        try {
            html = client.page(item).text;
        } catch (PublicRequest.Status status) {
            // The public page can require browser verification while the public files
            // have independent addresses. Never retry a private, missing or rate-limited post.
            if (status.code != 403 && status.code != 502 && status.code != 503 && status.code != 504)
                throw status;
        } catch (java.net.SocketTimeoutException | java.net.UnknownHostException unavailable) {
            if (Thread.currentThread().isInterrupted()) throw unavailable;
        }
        if (!html.isEmpty()) reader.read(html);
        return reader.finish(client);
    }

    private void verify(String url) throws IOException {
        if (url == null || url.isEmpty()) return;
        PublicLink actual = PublicLink.parse(url);
        if (actual == null || actual.source != post.link.source || !post.link.id.equals(actual.id))
            throw new IOException("9GAG returned a different post");
    }

    private void read(String html) throws IOException {
        Map<String, String> head = head(html);
        verify(head.get("canonical"));
        verify(head.get("og:url"));
        post.title = head.getOrDefault("og:title", "");
        post.published = time(head.get("article:published_time"));
        movie = head.getOrDefault("og:type", "").startsWith("video");
        JSONObject row = selected(html);
        if (row != null) {
            if (!post.link.id.equals(text(row, "id")) || row.optBoolean("isPrivate") ||
                row.optBoolean("isDeleted") || row.optBoolean("isRemoved"))
                throw new IOException("9GAG did not return the selected public post");
            verify(text(row, "url"));
            String type = text(row, "type");
            movie |= "Animated".equalsIgnoreCase(type) || "Video".equalsIgnoreCase(type);
            still = "Photo".equalsIgnoreCase(type) || "Image".equalsIgnoreCase(type);
            String title = text(row, "title");
            if (!title.isEmpty()) post.title = entity(title);
            post.caption = entity(text(row, "description"));
            JSONObject owner = child(row, "creator");
            post.profile = text(owner, "username", "displayName");
            post.account = text(owner, "userId", "id");
            long date = time(text(row, "creationTs", "createdAt"));
            if (date > 0) post.published = date;
            JSONObject images = child(row, "images");
            if (images != null) {
                if (images.length() > 64) throw new IOException("Too many 9GAG renditions");
                Iterator<String> keys = images.keys();
                while (keys.hasNext()) {
                    String key = keys.next();
                    if (key.toLowerCase(java.util.Locale.ROOT).contains("thumb")) continue;
                    JSONObject file = child(images, key);
                    if (file != null) add(text(file, "url"), file.optInt("width"), file.optInt("height"),
                        file.optInt("bitrate"), file.opt("hasAudio"));
                }
            }
        }
        if (videos.isEmpty()) {
            String video = head.getOrDefault("og:video:secure_url", head.getOrDefault("og:video:url",
                head.getOrDefault("og:video", "")));
            if (!video.isEmpty()) movie = true;
            add(video, dimension(head.get("og:video:width")), dimension(head.get("og:video:height")), 0, null);
        }
        if (photos.isEmpty() && videos.isEmpty())
            add(head.get("og:image"), dimension(head.get("og:image:width")), dimension(head.get("og:image:height")), 0, null);
    }

    private static int dimension(String raw) {
        return raw != null && raw.matches("[0-9]{1,5}") ? Integer.parseInt(raw) : 0;
    }

    /** Read serialized data as data only. Never execute page scripts or walk the recommended feed. */
    private static JSONObject selected(String html) {
        Matcher match = CONFIG.matcher(html);
        for (int n = 0; n < 8 && match.find(); n++) {
            int end = html.indexOf("</script", match.end());
            if (end < 0 || end - match.end() > 4194304) continue;
            try {
                Object value = new JSONTokener(html.substring(match.end(), end)).nextValue();
                JSONObject root = value instanceof JSONObject ? (JSONObject) value :
                    value instanceof String ? object((String) value) : null;
                JSONObject row = child(root, "data", "post");
                if (row == null) row = child(root, "props", "pageProps", "post");
                if (row == null) row = child(root, "post");
                if (row != null) return row;
            } catch (Exception ignored) { /* No usable metadata in this script. */ }
        }
        return null;
    }

    private void add(String url, int w, int h, int rate, Object audio) throws IOException {
        URI file = PublicLink.https(url, 4096);
        String key = assetId(file);
        if (key.isEmpty()) return;
        if (!key.equals(post.link.id)) throw new IOException("9GAG media belongs to another post");
        String path = file.getRawPath();
        if (path.endsWith(".mp4")) {
            movie = true;
            String flag = String.valueOf(audio);
            boolean sound = "true".equalsIgnoreCase(flag) || "1".equals(flag);
            boolean silent = "false".equalsIgnoreCase(flag) || "0".equals(flag);
            soundDeclared |= sound;
            post.addVideo(videos, url, w, h, rate, silent, sound || silent ? "public" : CHECK_AUDIO);
        } else if (path.endsWith(".webm")) {
            movie = true;
        } else if (path.endsWith(".gif")) {
            animation = url;
        } else {
            if (w < 0 || h < 0 || w > 65535 || h > 65535) return;
            if (post.cover.isEmpty()) post.cover = url;
            long pixels = (long) w * h;
            if (pixels > (long) width * height) {
                width = w;
                height = h;
                photos.clear();
                post.cover = url;
            }
            if (pixels == (long) width * height && photos.size() < 5 && !photos.contains(url)) photos.add(url);
        }
    }

    private Result finish(PublicRequest client) throws Exception {
        // An og:image is also present on movies. Only a confirmed missing MP4
        // or explicit photo type allows choosing a still image.
        if (videos.isEmpty() && (movie || !still)) {
            String mp4 = base + "460sv.mp4";
            if (client.hasMedia(post.link, mp4, "video/mp4")) add(mp4, 0, 0, 0, null);
        }
        if (!videos.isEmpty()) {
            // If a sound track is declared, a silent rendition of the same clip is incomplete.
            if (soundDeclared) {
                videos.removeIf(c -> c.sourceSilent);
                videos.replaceAll(c -> CHECK_AUDIO.equals(c.variant) ?
                    new Candidate(c.url, c.width, c.height, c.bitrate, "public") : c);
            }
            post.video(post.link.id, videos);
        } else if (!animation.isEmpty()) {
            post.photo(post.link.id, 0, 0, animation);
        } else if (movie) {
            throw new IOException("The 9GAG video is unavailable. Its poster was not saved.");
        } else {
            if (width < 700 && !photos.contains(base + "700b.jpg")) photos.add(0, base + "700b.jpg");
            post.photo(post.link.id, width, height, photos.toArray(new String[0]));
        }
        return post.finish(1);
    }
}
