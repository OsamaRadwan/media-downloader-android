package com.codex.mediadownloader;

import java.io.IOException;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import static com.codex.mediadownloader.StreamResolver.*;

/** Builds a complete, ordered item before any attachment may be published. */
final class PublicPost {
    final PublicLink link;
    String profile = "", account = "", title = "", caption = "", cover = "";
    long published;
    private final List<AlbumItem> items = new ArrayList<>();
    private final List<PhotoCandidate> photos = new ArrayList<>();

    PublicPost(PublicLink item) throws IOException {
        if (item == null || item.unresolved) throw new IOException("Expected a public permalink");
        link = item;
        profile = item.author;
    }

    private static String filePart(String value, int max) {
        String clean = value == null ? "" : value.trim().replaceAll("[\\p{Cntrl}\\\\/:*?\"<>|]+", "_");
        return clean.codePointCount(0, clean.length()) > max ?
            clean.substring(0, clean.offsetByCodePoints(0, max)) : clean;
    }

    String asset(String url) {
        if (url == null) return "";
        if (url.startsWith("//")) url = "https:" + url;
        if (url.startsWith("http://")) url = "https://" + url.substring(7);
        return link.permitsMedia(url) ? url : "";
    }

    void addVideo(List<Candidate> output, String url, int width, int height, int bitrate, boolean silent) {
        addVideo(output, url, width, height, bitrate, silent, "public");
    }

    void addVideo(List<Candidate> output, String url, int width, int height, int bitrate,
                  boolean silent, String variant) {
        url = asset(url);
        if (url.isEmpty() || width < 0 || height < 0 || width > 32768 || height > 32768) return;
        // The same URL can recur in later page fragments with better dimensions.
        // Keep one transfer per URL and leave room for a late high-quality choice.
        Candidate next = new Candidate(url, width, height, Math.max(0, bitrate), variant, silent);
        int lowest = 0;
        for (int i = 0; i < output.size(); i++) {
            Candidate existing = output.get(i);
            if (existing.url.equals(url)) {
                if (compare(next, existing) > 0) output.set(i, next);
                return;
            }
            if (compare(existing, output.get(lowest)) < 0) lowest = i;
        }
        if (output.size() < 32) output.add(next);
        else if (compare(next, output.get(lowest)) > 0) output.set(lowest, next);
    }

    private static int compare(Candidate a, Candidate b) {
        int pixels = Long.compare((long) a.width * a.height, (long) b.width * b.height);
        return pixels == 0 ? Integer.compare(a.bitrate, b.bitrate) : pixels;
    }

    static long listedPixels(List<Candidate> options) {
        long best = 0;
        for (Candidate c : options) best = Math.max(best, (long) c.width * c.height);
        return best;
    }

    void video(String sourceId, List<Candidate> options) throws IOException {
        if (items.size() >= 100 || options.isEmpty()) throw new IOException("No public video for the selected item");
        long best = listedPixels(options);
        List<Candidate> full = new ArrayList<>();
        for (Candidate c : options) {
            if (!link.source.media(c.url) || !c.audioUrl.isEmpty() && !link.source.media(c.audioUrl))
                throw new IOException("Unknown media origin");
            long pixels = (long) c.width * c.height;
            if (pixels == best || pixels == 0) full.add(c);
        }
        Collections.sort(full, (a, b) -> compare(b, a));
        int index = items.size() + 1;
        items.add(AlbumItem.video(index, full.subList(0, Math.min(full.size(), 6)),
            stableId(sourceId, full.get(0).url)));
    }

    void photo(String sourceId, int width, int height, String... versions) throws IOException {
        Set<String> trusted = new LinkedHashSet<>();
        for (String candidate : versions) {
            String url = asset(candidate);
            if (!url.isEmpty() && trusted.size() < 6) trusted.add(url);
        }
        if (items.size() >= 100 || trusted.isEmpty() || width < 0 || height < 0 || width > 65535 || height > 65535)
            throw new IOException("No public original for photo " + (items.size() + 1));
        String identity = stableId(sourceId, trusted.iterator().next());
        PhotoCandidate photo = new PhotoCandidate(items.size() + 1, width, height,
            new ArrayList<>(trusted), identity);
        items.add(AlbumItem.photo(photo, identity));
        photos.add(photo);
    }

    private static String stableId(String id, String url) {
        String key = id == null || id.isEmpty() ? PublicLink.https(url, 16384).getRawPath() : id;
        return UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8)).toString();
    }

    Result finish(int expected) throws IOException {
        if (items.isEmpty()) throw new IOException("This post does not contain supported public media");
        if (expected > 0 && expected != items.size())
            throw new IOException("The public response omitted part of the selected post");
        boolean video = items.size() == 1 && items.get(0).video != null;
        return new Result(filePart(profile, 32), filePart(account, 64), link.id, asset(cover), link.url,
            PostText.fromTitleAndCaption(title, caption), published, video ? items.get(0).video : Collections.emptyList(),
            photos, new CookieManager(null, CookiePolicy.ACCEPT_NONE), link.source.platform,
            video ? Collections.emptyList() : items, link.readUrl());
    }
}
