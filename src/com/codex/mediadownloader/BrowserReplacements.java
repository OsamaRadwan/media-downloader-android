package com.codex.mediadownloader;

import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import static com.codex.mediadownloader.StreamResolver.*;

/** Retry only genuinely new sources for the same exhausted item, with no quality downgrade. */
final class BrowserReplacements {
    private BrowserReplacements() { }

    static Result forFailedTransfer(Result original, Result browser) throws Exception {
        if (!original.platform.equals(browser.platform) || !original.videoId.equals(browser.videoId) ||
            original.albumItems.size() != browser.albumItems.size()) throw BrowserPost.invalid();
        List<Candidate> streams = original.candidates;
        List<AlbumItem> items = new ArrayList<>();
        List<PhotoCandidate> photos = new ArrayList<>();
        if (!original.isAlbum()) streams = fresh(original.candidates,browser.candidates,original.platform);
        for (int i = 0; i < original.albumItems.size(); i++) {
            AlbumItem before = original.albumItems.get(i), after = browser.albumItems.get(i);
            if (before.index != after.index || (before.video == null) != (after.video == null))
                throw BrowserPost.invalid();
            boolean exact = !before.sourceId.isEmpty() && before.sourceId.equals(after.sourceId);
            if (before.video != null) {
                if (!exact) throw BrowserPost.invalid();
                items.add(AlbumItem.video(before.index, fresh(before.video,after.video,original.platform), before.sourceId));
            } else {
                PhotoCandidate old = before.photo, next = after.photo;
                if ((long) old.width * old.height > (long) next.width * next.height ||
                    !PhotoQuality.matchesAspect(next.width, next.height, old.width, old.height))
                    throw BrowserPost.invalid();
                List<String> urls = new ArrayList<>();
                for (String url : next.urls) {
                    if (old.urls.contains(url) || !exact && !sameFile(old.urls, url)) continue;
                    urls.add(url);
                }
                if (urls.isEmpty()) throw BrowserPost.invalid();
                PhotoCandidate replacement = new PhotoCandidate(before.index, next.width, next.height,
                    urls, before.sourceId);
                items.add(AlbumItem.photo(replacement, before.sourceId));
                photos.add(replacement);
            }
        }
        return new Result(original.profileName, original.accountId, original.videoId, original.coverUrl,
            original.pageUrl, original.postText, original.publishTimeSeconds, streams,
            photos, browser.cookies, original.platform, items);
    }

    private static boolean sameFile(List<String> options, String candidate) {
        URI next = URI.create(candidate);
        if (!BlueskyBlob.identity(next).isEmpty()) return false; // The CID is in the query.
        for (String address : options) {
            URI old = PublicLink.https(address, 16384);
            if (old != null && old.getHost().equalsIgnoreCase(next.getHost()) &&
                old.getRawPath().equals(next.getRawPath())) return true;
        }
        return false;
    }

    /** One quality and freshness rule for both observation and final handoff. */
    static final class Video {
        private final Set<String> attempted = new HashSet<>();
        private final long required;
        private long listed;

        Video(List<Candidate> old,String platform) {
            required = "tiktok".equals(platform)?TikTokVideoPolicy.playbackPixels(old):PublicPost.listedPixels(old);
            for (Candidate c : old) attempted.add(c.url);
        }

        private boolean eligible(Candidate c) {
            return !attempted.contains(c.url) && (long)c.width*c.height >= required;
        }

        boolean accepts(List<Candidate> alternatives) {
            listed = Math.max(listed, PublicPost.listedPixels(alternatives));
            for (Candidate c : alternatives) if (eligible(c)) return true;
            return false;
        }

        String summary() { return " requiredPixels="+required+" listedPixels="+listed; }
    }

    private static List<Candidate> fresh(List<Candidate> old,List<Candidate> alternatives,String platform) throws IOException {
        Video rule = new Video(old,platform);
        List<Candidate> fresh = new ArrayList<>();
        for (Candidate c : alternatives) if (rule.eligible(c)) fresh.add(c);
        if (fresh.isEmpty()) throw BrowserPost.invalid();
        return fresh;
    }
}
