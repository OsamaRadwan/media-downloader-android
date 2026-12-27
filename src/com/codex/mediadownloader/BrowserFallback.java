package com.codex.mediadownloader;

import android.content.Context;
import java.io.IOException;
import java.util.Locale;
import java.util.concurrent.CancellationException;
import java.util.regex.Pattern;
import static com.codex.mediadownloader.StreamResolver.*;

/** Last resort for a missing document or exhausted playback options. One attempt, same job. */
final class BrowserFallback {
    private static final Pattern STOP = Pattern.compile(
        "\\b(?:401|407|451|captcha|challenge|private|restricted|subscriber|subscription|drm|" +
        "forbidden|denied|blocked|password|unpublished|deleted|removed|encrypted|protected|" +
        "mismatch|ambiguous|cancelled|canceled|stopped)\\b|not public|not available in|log[ -]?in|" +
        "sign[ -]?in|age limit|(?:different|another) (?:post|account|item)|does not match|rate limit|" +
        "no space|disk full|permission|read.only|unverified|not authorized|too many requests");
    private BrowserFallback() { }

    static Result failedAlbum(Context context, String url, DownloadStore.Entry entry, Result previous) {
        if (entry.photos.isEmpty() || entry.photos.size() != previous.albumItems.size()) return null;
        for (DownloadStore.Entry.Photo photo : entry.photos) {
            if (!photo.savedUri.isEmpty() || photo.bytes > 0 || photo.error.isEmpty() ||
                !permitted(new IOException(photo.error), true, 0)) return null;
        }
        return afterFailure(context, url, entry, previous, new IOException("No album item transferred"));
    }

    static Result afterFailure(Context context, String shareUrl, DownloadStore.Entry entry,
            Result previous, Exception original) {
        PageEvidence job = PageEvidence.current();
        if (job != null && (job.attempted || job.rendered || job.stopped || job.cancelled)) return null;
        try {
            return PageRecovery.transfer(context, shareUrl, entry, previous, (component, detail) -> {
                // Only stage names, source family, counts, delays and failure categories reach logcat.
                String message = "job=" + entry.id + " " + detail;
                DiagnosticsStore.trace(context, component, message);
                android.util.Log.d("MediaDownloader", component + " " + DiagnosticsFormat.operation(component, message));
            }, original);
        } catch (Exception | LinkageError unavailable) {
            if (unavailable instanceof InterruptedException) Thread.currentThread().interrupt();
            return null;
        }
    }

    interface Reader { BrowserPageRequest load(BrowserPost post) throws Exception; }

    static Result recover(String url, DownloadStore.Entry entry, Result previous, Trace trace,
                          Exception original, Reader reader) throws Exception {
        if (!eligible(entry, previous, original) ||
            previous == null && !entry.shareUrl.isEmpty() && !url.equals(entry.shareUrl)) throw original;
        try {
            BrowserPost selected = BrowserPost.from(previous == null ? url : previous.pageUrl);
            if (previous != null && !selected.mediaId().equals(previous.videoId)) throw BrowserPost.invalid();
            trace.event("browser.fallback", "stage=" + (previous == null ? "resolve" : "stream") +
                " source=" + selected.platform);
            long wait = BrowserReadWindow.delay(original);
            if (wait > 0) trace.event("browser.fallback", "waitMs=" + wait);
            BrowserPageRequest page = BrowserReadWindow.forPlatform(selected.platform).read(selected, reader, wait);
            if (page == null || !selected.platform.equals(page.post.platform) || page.post.alias() ||
                !selected.alias() && !selected.matches(page.post.url)) throw BrowserPost.invalid();
            Result result = page.media(entry.expectedMediaCount);
            if (page.post.link != null) PublicResolver.validate(page.post.link, result, entry.expectedMediaCount);
            if (!entry.videoId.isEmpty() && !entry.videoId.equals(result.videoId))
                throw BrowserPost.invalid();
            if (previous != null) result = BrowserReplacements.forFailedTransfer(previous, result);
            trace.event("browser.fallback", "result=matched streams=" + result.candidates.size() +
                " items=" + result.albumItems.size());
            return result;
        } catch (InterruptedException cancelled) {
            Thread.currentThread().interrupt();
            throw cancelled;
        } catch (Exception unavailable) {
            // Preserve the original useful failure. Never log raw HTML, CDN URLs or response text.
            if (unavailable instanceof BrowserPageRequest.InstagramSignIn) {
                trace.event("browser.fallback", "result=unavailable reason=instagram_sign_in http=" +
                    ((BrowserPageRequest.InstagramSignIn) unavailable).status);
                original.addSuppressed(unavailable);
            } else {
                trace.event("browser.fallback", "result=unavailable reason=" +
                    (unavailable instanceof PublicRequest.Status ? "http_" + ((PublicRequest.Status) unavailable).code :
                        unavailable.getClass().getSimpleName()));
            }
            throw original;
        }
    }

    static String failureMessage(Exception error, int expectedItems) {
        if (error instanceof InstagramResolver.AlbumUnavailable && expectedItems > 1)
            for (Throwable why : error.getSuppressed())
                if (why instanceof BrowserPageRequest.InstagramSignIn)
                    return "Instagram redirected the public link to sign-in. None of the " +
                        expectedItems + " album items were available to download.";
        return error.getMessage() == null ? "Unknown error" : error.getMessage();
    }

    static boolean eligible(DownloadStore.Entry entry, Result previous, Exception error) {
        if (entry.isStory() || !entry.savedUri.isEmpty() ||
            Thread.currentThread().isInterrupted() || HttpDeadline.nameLookupFailed(error)) return false;
        for (DownloadStore.Entry.Photo photo : entry.photos)
            if (!photo.savedUri.isEmpty() || photo.bytes > 0 || photo.error.isEmpty()) return false;
        if (previous == null) {
            if (!"resolving".equals(entry.state)) return false;
        } else {
            if (previous.isAlbum() ? entry.photos.size() != previous.albumItems.size() :
                previous.candidates.isEmpty()) return false;
            switch (entry.state) {
                case "checking": case "connecting": case "downloading": case "retrying": break;
                default: return false;
            }
        }
        return permitted(error, previous != null, 0);
    }

    static boolean permitted(Throwable error, boolean stream, int depth) {
        if (depth >= 6 || error instanceof InterruptedException || error instanceof CancellationException ||
            error instanceof RuntimeException || error instanceof javax.net.ssl.SSLException ||
            error instanceof InstagramResolver.AgeRestrictedException)
            return false;
        String reason = String.valueOf(error.getMessage()).toLowerCase(Locale.ROOT);
        if (reason.contains("429")) {
            long delay = BrowserReadWindow.delay(error);
            if (delay <= 0 || delay > PublicRequest.Status.MAX_WAIT_MS) return false;
        }
        if (STOP.matcher(reason).find() || !stream && reason.contains("403")) return false;
        if (error.getCause() != null && !permitted(error.getCause(), stream, depth + 1)) return false;
        Throwable[] other = error.getSuppressed();
        if (other.length > 4) return false;
        for (Throwable suppressed : other)
            if (BrowserReadWindow.delay(suppressed) > BrowserReadWindow.delay(error) ||
                !permitted(suppressed, stream, depth + 1)) return false;
        return true;
    }
}
