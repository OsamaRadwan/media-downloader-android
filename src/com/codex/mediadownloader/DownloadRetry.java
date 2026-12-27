package com.codex.mediadownloader;


/** Rules shared by the Downloads screen and the background retry entry point. */
final class DownloadRetry {
    private DownloadRetry() { }

    static String url(String shareUrl, String sourceUrl) {
        if (redNoteShortLink(shareUrl)) return shareUrl;
        PublicLink original = PublicLink.parse(shareUrl);
        if (original != null && original.unresolved && original.source == PublicSource.LIKEE) return original.url;
        if (original != null && original.source == PublicSource.REDDIT) {
            PublicLink resolved = PublicLink.parse(sourceUrl);
            if (resolved != null && resolved.redditComment()) return resolved.readUrl();
            if (sourceUrl == null || sourceUrl.isEmpty() || resolved != null &&
                resolved.source == original.source && (original.needsRedirect() || original.id.equals(resolved.id)))
                return original.readUrl();
        }
        if (sourceUrl != null && !sourceUrl.isEmpty()) return sourceUrl;
        return shareUrl == null ? "" : shareUrl;
    }

    private static boolean redNoteShortLink(String link) {
        return RedNoteLinks.isShortLink(link);
    }

    /** Only replace an opaque Reddit post link after the resolver verified the
     * selected post and all download checks passed. Keep reply receipts intact. */
    static String verifiedPost(String shared, String readUrl, String id) {
        PublicLink original = PublicLink.parse(shared), post = PublicLink.parse(readUrl);
        if (original == null || original.source != PublicSource.REDDIT || !original.needsRedirect() ||
            post == null || post.source != PublicSource.REDDIT || post.redditComment() ||
            post.redditPath.isEmpty() || !post.id.equals(id)) return shared;
        return post.readUrl();
    }

    static String url(String shareUrl, String sourceUrl, String videoId) {
        String saved = url(shareUrl, sourceUrl);
        if (!saved.isEmpty()) return saved;
        return videoId != null && videoId.matches("[0-9]{15,22}") ?
            "https://www.tiktok.com/@_/video/" + videoId : "";
    }

    /** Reuse a newly resolved short link only for a recorded post on the same service.
     * DownloadService rechecks the post ID and media kind before writing files. */
    static String retryUrl(String shareUrl, String sourceUrl, String videoId, String freshLink) {
        if (redNoteShortLink(freshLink) &&
            DownloadIdentity.fromEntry(sourceUrl, shareUrl, videoId).startsWith("rednote:"))
            return freshLink;
        PublicLink fresh = PublicLink.parse(freshLink);
        if (fresh != null && fresh.source == PublicSource.REDDIT) {
            String recorded = DownloadIdentity.fromEntry(sourceUrl, shareUrl, videoId);
            PublicLink prior = PublicLink.parse(shareUrl);
            if (fresh.needsRedirect() && prior != null && !prior.redditPath.isEmpty() &&
                prior.key().equals(recorded)) return prior.readUrl();
            if (fresh.needsRedirect() && recorded.startsWith("reddit:id:") && !recorded.startsWith("reddit:id:comment_") ||
                    !fresh.redditPath.isEmpty() && fresh.key().equals(recorded))
                return fresh.readUrl();
        }
        if (fresh != null && fresh.source == PublicSource.LIKEE && fresh.needsRedirect() &&
            DownloadIdentity.fromEntry(sourceUrl, shareUrl, videoId).startsWith("likee:id:"))
            return fresh.url;
        return url(shareUrl, sourceUrl, videoId);
    }

    static boolean allowed(String state, String mediaType, int availablePhotos, int photoCount,
                           boolean videoPresent, String shareUrl, String sourceUrl, String videoId) {
        if (url(shareUrl, sourceUrl, videoId).isEmpty()) return false;
        boolean failed = "failed".equals(state) || "interrupted".equals(state);
        if ("album".equals(mediaType))
            return ((failed || "complete".equals(state)) && photoCount == 0) ||
                (failed || "partial".equals(state) || "complete".equals(state)) &&
                photoCount > 0 && availablePhotos < photoCount;
        if (failed) return !videoPresent;
        return "complete".equals(state) && !videoPresent;
    }

    // Explicit replacement is never inferred from an ordinary retry or a second Share.
    static boolean canReplace(String state, String mediaType, int items, boolean present,
                              String shareUrl, String sourceUrl, String videoId) {
        return "complete".equals(state) && "video".equals(mediaType) && items == 0 && present &&
            !DownloadIdentity.fromEntry(sourceUrl, shareUrl, videoId).isEmpty() &&
            !url(shareUrl, sourceUrl, videoId).isEmpty();
    }

    /** A replacement must preserve the previous picture and audio. Compare decoded
     * dimensions rather than byte counts since the new codec may be more efficient. */
    static String replacementIssue(int width, int height, boolean audio, int nextWidth,
                                   int nextHeight, boolean nextAudio, boolean export) {
        if (export) return "Only a TikTok export was available. It may contain a watermark.";
        if (audio && !nextAudio) return "The new video has no audio.";
        if ((long) nextWidth * nextHeight < (long) width * height)
            return "The new video is " + nextWidth + " × " + nextHeight +
                ". The saved video has a higher resolution of " + width + " × " + height + ".";
        return "";
    }

    /** A failed short link can acquire its first stable identity on a retry.
     * Never discard an existing file or a partial album as a provisional request. */
    static boolean firstResolution(boolean retry, String postId, String fileName, int itemCount) {
        return !retry || postId.isEmpty() && fileName.isEmpty() && itemCount == 0;
    }

    /** A new tap on the same post can supply the count missing from a failed
     * lookup. Never overwrite a conflicting total or an existing file set. */
    static boolean matchesAlbum(String urlKey, int requested, int recorded, int items,
                                String state, String postId, String fileName, String savedUri) {
        if (requested <= 1) return true;
        if (recorded > 1 && recorded != requested) return false;
        if (items == requested) return true;
        return urlKey.startsWith("instagram:post:") &&
            ("failed".equals(state) || "interrupted".equals(state)) &&
            savedUri.isEmpty() && firstResolution(true, postId, fileName, items);
    }

    /** An explicit retry may restore its own missing file even if another history card is complete. */
    static boolean blockedByOther(boolean otherActive, boolean otherPresent,
                                  boolean restoringRecordedFile) {
        return otherActive || otherPresent && !restoringRecordedFile;
    }
}
