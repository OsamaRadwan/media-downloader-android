package com.codex.mediadownloader;

import java.io.IOException;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import static com.codex.mediadownloader.StreamResolver.*;

/** Only original photos and direct playback sources belonging to a verified document. */
final class BrowserMedia {
    private final BrowserPost page;
    private final Set<String> seen = new HashSet<>();
    private final List<AlbumItem> items = new ArrayList<>();
    private final List<PhotoCandidate> photos = new ArrayList<>();
    String title = "", caption = "";
    long date;

    BrowserMedia(BrowserPost page) { this.page = page; }

    static int dimension(String raw) {
        return raw != null && raw.matches("[1-9][0-9]{0,4}") && Integer.parseInt(raw) <= 32768 ?
            Integer.parseInt(raw) : 0;
    }

    static final class Video {
        private final List<Candidate> versions = new ArrayList<>();

        void add(BrowserPost page, String url, String type, int width, int height) {
            add(page,url,type,width,height,false);
        }

        void add(BrowserPost page, String url, String type, int width, int height, boolean marked) {
            if (versions.size() >= 32 || !page.permits(url, true)) return;
            String path = URI.create(url).getPath().toLowerCase(Locale.ROOT);
            String mime = type.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
            if (!mime.isEmpty() && !mime.equals("video/mp4") && !mime.equals("video/webm") &&
                !mime.equals("video/quicktime")) return;
            if (path.matches(".*\\.(?:jpe?g|png|gif|webp|avif|heic|m4a|aac|mp3)$")) return;
            if (mime.isEmpty() && !path.endsWith(".mp4") && !path.endsWith(".webm") &&
                !path.endsWith(".mov") && !path.endsWith("/videoplayback")) return;
            for (int i = 0; i < versions.size(); i++) {
                Candidate old = versions.get(i);
                if (!old.url.equals(url)) continue;
                if ((long) old.width * old.height >= (long) width * height) {
                    if (marked) versions.set(i,TikTokVideoPolicy.tag(old,TikTokVideoPolicy.MARKED));
                    return;
                }
                marked |= TikTokVideoPolicy.MARKED.equals(old.variant);
                versions.remove(i);
                break;
            }
            // A muted HTML player says nothing about the actual audio track.
            versions.add(new Candidate(url, width, height, 0, marked?TikTokVideoPolicy.MARKED:"browser", false));
        }
    }

    private String identity(String url) throws IOException {
        URI uri = URI.create(url);
        String path = "bluesky".equals(page.platform) ? BlueskyBlob.identity(uri) : uri.getRawPath();
        if (items.size() >= 100 || !seen.add(path)) throw BrowserPost.invalid();
        return UUID.nameUUIDFromBytes(path.getBytes(StandardCharsets.UTF_8)).toString();
    }

    void video(Video input) throws IOException {
        if (input.versions.isEmpty()) throw BrowserPost.invalid();
        if ("tiktok".equals(page.platform)) {
            // A larger branded export must not discard a clean playback stream
            // before the normal TikTok selector gets to verify it.
            TikTokVideoPolicy.Options options=new TikTokVideoPolicy.Options(input.versions);
            if (!options.playback.isEmpty() && !options.fallback.isEmpty()) {
                List<Candidate> ordered=new ArrayList<>(options.playback);
                ordered.addAll(options.fallback);
                items.add(AlbumItem.video(items.size()+1,ordered,identity(ordered.get(0).url)));
                return;
            }
        }
        long best = PublicPost.listedPixels(input.versions);
        List<Candidate> full = new ArrayList<>();
        for (Candidate c : input.versions)
            if ((long) c.width * c.height == best && full.size() < 6) full.add(c);
        items.add(AlbumItem.video(items.size() + 1, full, identity(full.get(0).url)));
    }

    void photo(String url, int width, int height) throws IOException {
        if (!page.permits(url, false) || width <= 0 || height <= 0 ||
            URI.create(url).getPath().toLowerCase(Locale.ROOT).matches(".*\\.(?:mp4|mov|webm|m4a)$"))
            throw BrowserPost.invalid();
        PhotoCandidate image = new PhotoCandidate(items.size() + 1, width, height,
            Collections.singletonList(url), identity(url));
        photos.add(image);
        items.add(AlbumItem.photo(image, image.sourceId));
    }

    int count() { return items.size(); }

    Result finish(int expected) throws Exception {
        if (page.alias() || items.isEmpty() || expected > 1 && expected != items.size()) throw BrowserPost.invalid();
        boolean single = items.size() == 1 && items.get(0).video != null;
        if ("tiktok".equals(page.platform) && single != page.url.contains("/video/")) throw BrowserPost.invalid();
        String user = page.link == null ? "" : page.link.author;
        if ("tiktok".equals(page.platform)) user = page.url.split("/")[3].substring(1);
        if (!user.matches("[\\p{L}\\p{N}_.-]{1,64}")) user = "";
        return new Result(user, "", page.mediaId(), "", page.link == null ? page.url : page.link.url,
            PostText.fromTitleAndCaption(title, caption), date,
            single ? items.get(0).video : Collections.emptyList(), photos,
            new CookieManager(null, CookiePolicy.ACCEPT_NONE), page.platform,
            single ? Collections.emptyList() : items);
    }
}
