package com.codex.mediadownloader;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ContentValues;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.Uri;
import android.net.http.HttpEngine;
import android.os.Build;
import android.os.IBinder;
import android.os.Looper;
import android.os.Handler;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.util.Log;
import android.widget.Toast;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.HttpCookie;
import java.net.URL;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class DownloadService extends Service {
    private static final String CHANNEL = "tiktok_stream_download_silent_v2";
    private static final String RESULTS_CHANNEL = "tiktok_stream_results_silent_v2";
    private static final int NOTIFICATION_ID = 2101;
    private static final int FIRST_JOB_ID = 3000;
    private NotificationManager notifications;
    private TransferPool transfers;
    private final Object serviceLock = new Object();
    private int pendingDownloads;
    private boolean foregroundStarted;
    private final Set<Integer> activeJobIds = new HashSet<>();

    static final class Duplicate {
        final DownloadStore.Entry entry;
        final boolean active;
        final boolean present;
        Duplicate(DownloadStore.Entry entry, boolean active, boolean present) {
            this.entry = entry; this.active = active; this.present = present;
        }
    }

    private static final class RetryBaseline {
        final String fileName, savedUri;
        final long bytes, finishedAt;
        RetryBaseline(DownloadStore.Entry entry) {
            boolean completeVideo = entry != null && entry.photos.isEmpty() &&
                "complete".equals(entry.state);
            fileName = completeVideo ? entry.fileName : "";
            savedUri = completeVideo ? entry.savedUri : "";
            bytes = completeVideo ? Math.max(entry.downloadedBytes, entry.totalBytes) : 0;
            finishedAt = completeVideo ? entry.finishedAt : 0;
        }
    }

    @Override public void onCreate() {
        super.onCreate();
        notifications = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        NotificationChannel progress = new NotificationChannel(CHANNEL, "Media downloads", NotificationManager.IMPORTANCE_LOW);
        progress.setSound(null, null);
        progress.enableVibration(false);
        notifications.createNotificationChannel(progress);
        NotificationChannel results = new NotificationChannel(RESULTS_CHANNEL, "Download results", NotificationManager.IMPORTANCE_LOW);
        results.setSound(null, null);
        results.enableVibration(false);
        notifications.createNotificationChannel(results);
        transfers = new TransferPool();
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String requestId = DownloadIntake.request(intent);
        int acceptedId = DownloadStore.acceptedJob(this, requestId);
        if (acceptedId > 0) {
            DownloadIntake.reply(intent, DownloadIntake.REPLAY, acceptedId);
            finishIgnoredStart(startId);
            return START_NOT_STICKY;
        }
        String requested = intent == null ? null : intent.getStringExtra("shareUrl");
        // A receipt is durable even when the user subsequently removed the
        // profile. A first delivery must still belong to its exact revision.
        if (intent != null && intent.getBooleanExtra(DownloadIntake.GUARDED, false) &&
            !ApplicationRegistry.get(this).allowsIntake(requestId, intent.getStringExtra(DownloadIntake.SOURCE),
                intent.getStringExtra(DownloadIntake.SCREEN), intent.getIntExtra(DownloadIntake.REVISION, 0),
                requested)) {
            DownloadIntake.reply(intent, DownloadIntake.FAILED, 0);
            finishIgnoredStart(startId);
            return START_NOT_STICKY;
        }
        if (YouTubeLinks.accepts(requested)) requested = YouTubeLinks.clean(requested);
        PublicLink publicPost = PublicLink.parse(requested);
        if (publicPost != null) requested = publicPost.readUrl();
        if (FacebookLinks.accepts(requested)) requested = FacebookLinks.clean(requested);
        int requestedMediaCount = intent == null ? 0 :
            Math.max(0, Math.min(100, intent.getIntExtra("expectedMediaCount", 0)));
        boolean requestedStory = intent != null && intent.getBooleanExtra("story", false);
        int retryJobId = intent == null ? 0 : intent.getIntExtra("retryJobId", 0);
        DownloadStore.Entry retry = retryJobId != 0 ? DownloadStore.find(this, retryJobId) : null;
        boolean replaceVideo = intent != null && intent.hasExtra(VideoReplacement.EXPECTED_UPDATE);
        if (replaceVideo && (requested != null || !VideoReplacement.begin(this, retry,
                intent.getLongExtra(VideoReplacement.EXPECTED_UPDATE, -1)))) {
            feedback("Check the saved video and try again");
            DownloadIntake.reply(intent, DownloadIntake.FAILED, 0);
            finishIgnoredStart(startId);
            return START_NOT_STICKY;
        }
        if (retryJobId == 0) {
            Duplicate duplicate = findDuplicate(requested, "", 0, requestedMediaCount);
            if (duplicate != null) {
                if (duplicate.active || duplicate.present) {
                    feedback(duplicate.active ? "Already downloading" : "Already downloaded");
                    DownloadIntake.reply(intent, duplicate.active ? DownloadIntake.ACTIVE :
                        DownloadIntake.PRESENT, duplicate.entry.id);
                    finishIgnoredStart(startId);
                    return START_NOT_STICKY;
                }
                retry = duplicate.entry;
                retryJobId = retry.id;
            }
        }
        if (retryJobId != 0) {
            if (retry == null || !replaceVideo && !canRetry(retry)) {
                DownloadIntake.reply(intent, DownloadIntake.FAILED, 0);
                finishIgnoredStart(startId);
                return START_NOT_STICKY;
            }
            Duplicate other = findDuplicate(DownloadRetry.url(retry.shareUrl, retry.sourceUrl, retry.videoId),
                DownloadIdentity.fromEntry(retry.sourceUrl, retry.shareUrl, retry.videoId), retry.id,
                retry.expectedMediaCount);
            if (other != null && DownloadRetry.blockedByOther(other.active, other.present,
                replaceVideo || restoringRecordedFile(retry))) {
                feedback(other.active ? "Already downloading" : "Already downloaded");
                DownloadIntake.reply(intent, other.active ? DownloadIntake.ACTIVE :
                    DownloadIntake.PRESENT, other.entry.id);
                finishIgnoredStart(startId);
                return START_NOT_STICKY;
            }
        }
        String shareUrl = retry == null ? requested : DownloadRetry.retryUrl(
            retry.shareUrl, retry.sourceUrl, retry.videoId, requested);
        MediaLinks.Resolver resolver = MediaLinks.resolver(shareUrl);
        if (resolver == null || (resolver == MediaLinks.Resolver.SHARED_IMAGE &&
                !SharedImageAccess.allowed(this, intent != null && intent.hasExtra(DownloadIntake.SOURCE) ?
                    intent.getStringExtra(DownloadIntake.SOURCE) : retry == null ? "" : retry.sourcePackage,
                    Uri.parse(shareUrl)))) {
            DownloadIntake.reply(intent, DownloadIntake.FAILED, 0);
            finishIgnoredStart(startId);
            return START_NOT_STICKY;
        }
        int jobId;
        synchronized (serviceLock) {
            if (retry != null) jobId = retryJobId;
            else {
                SharedPreferences jobs = getSharedPreferences("download_jobs", MODE_PRIVATE);
                jobId = jobs.getInt("next_id", FIRST_JOB_ID);
                while (DownloadStore.find(this, jobId) != null)
                    jobId = jobId == Integer.MAX_VALUE ? FIRST_JOB_ID : jobId + 1;
                jobs.edit().putInt("next_id", jobId == Integer.MAX_VALUE ? FIRST_JOB_ID : jobId + 1).apply();
            }

            if (!foregroundStarted) {
                startForeground(NOTIFICATION_ID, summaryNotice(pendingDownloads + 1), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
                foregroundStarted = true;
            } else {
                notifications.notify(NOTIFICATION_ID, summaryNotice(pendingDownloads + 1));
            }
        }
        DownloadStore.Entry entry = retry == null ? new DownloadStore.Entry(jobId) : retry;
        // Capture this preference once. In-flight jobs never switch implementation.
        entry.fullResolutionTikTok = resolver == MediaLinks.Resolver.TIKTOK &&
            TikTokDownloadMode.read(this) == TikTokDownloadMode.FULL_RESOLUTION;
        if (resolver == MediaLinks.Resolver.TIKTOK)
            Log.i("MediaDownloader", "TikTok transfer mode=" +
                (entry.fullResolutionTikTok ? "full" : "original") + " job=" + jobId);
        boolean isRetry = retry != null;
        RetryBaseline baseline = new RetryBaseline(retry);
        if (!shareUrl.equals(entry.shareUrl)) entry.redditSelection = "";
        entry.shareUrl = shareUrl;
        entry.requestId = requestId;
        entry.profileRevision = 0;
        if (intent != null && intent.hasExtra(DownloadIntake.SOURCE)) {
            entry.sourcePackage = intent.getStringExtra(DownloadIntake.SOURCE);
            entry.captureScreen = intent.getStringExtra(DownloadIntake.SCREEN);
            entry.profileRevision = intent.getIntExtra(DownloadIntake.REVISION, 0);
            if (resolver == MediaLinks.Resolver.REDDIT && intent.getBooleanExtra(DownloadIntake.GUARDED, false) &&
                PublicSource.REDDIT.packageName.equals(entry.sourcePackage)) {
                RedditSelection selection = RedditSelection.decode(intent.getStringExtra(DownloadIntake.REDDIT_SELECTION));
                if (selection != null && selection.applies(PublicLink.parse(shareUrl)))
                    entry.redditSelection = selection.encode();
            }
        }
        if (requestedMediaCount > 1) entry.expectedMediaCount = requestedMediaCount;
        if (resolver == MediaLinks.Resolver.INSTAGRAM && entry.expectedMediaCount > 1 &&
                entry.videoId.isEmpty() && entry.photos.isEmpty())
            entry.mediaType = "album";
        entry.story = entry.story || requestedStory || shareUrl.contains("/stories/") || FacebookLinks.isStory(shareUrl);
        if (retry != null && !retry.photos.isEmpty()) {
            long retainedBytes = 0;
            for (DownloadStore.Entry.Photo photo : retry.photos) {
                String resolved = SavedMedia.resolve(this, photo.savedUri, photo.fileName, photo.bytes);
                if (resolved.isEmpty()) {
                    photo.savedUri = "";
                } else {
                    photo.savedUri = resolved;
                    retainedBytes += photo.bytes;
                }
            }
            entry.downloadedBytes = retainedBytes;
            entry.speedBytesPerSecond = 0;
        }
        if (retry != null && retry.photos.isEmpty()) {
            if (!replaceVideo) entry.videoRefresh = null;
            entry.downloadedBytes = 0;
            entry.totalBytes = -1;
            entry.speedBytesPerSecond = 0;
            entry.streamOption = 0;
            entry.savedUri = "";
            entry.width = 0;
            entry.height = 0;
            entry.videoMime = "";
            entry.audioMime = "";
            entry.durationMs = 0;
        }
        entry.state = "queued";
        entry.stage = replaceVideo ? "Downloading again" : retry == null ? "Waiting to start" :
            retry.photos.isEmpty() ? "Retrying download" : "Retrying missing album items";
        entry.error = "";
        entry.finishedAt = 0;
        final int transferJob = jobId;
        int receipt;
        synchronized (serviceLock) {
            receipt = DownloadStore.accept(this, entry);
            if (receipt == DownloadStore.ACCEPTED_NEW) {
                pendingDownloads++;
                activeJobIds.add(jobId);
            }
        }
        if (receipt != DownloadStore.ACCEPTED_NEW) {
            DownloadIntake.reply(intent, receipt > 0 ? DownloadIntake.REPLAY : DownloadIntake.FAILED, receipt);
            finishIgnoredStart(startId);
            return START_NOT_STICKY;
        }
        DiagnosticsStore.trace(this, "download.queued", "job=" + jobId + " retry=" + (retry != null) +
            " replaceVideo=" + replaceVideo +
            " resolver=" + resolver + " expectedItems=" + entry.expectedMediaCount);
        if (retry != null) notifications.cancel(-jobId);
        notifications.notify(jobId, notice(jobId, "Download " + jobId, "Waiting to start", 0, true, true));
        transfers.execute(resolver == MediaLinks.Resolver.SHARED_IMAGE,
            () -> runDownload(shareUrl, transferJob, startId, entry, isRetry, baseline));
        DownloadIntake.reply(intent, DownloadIntake.ACCEPTED, transferJob);
        return START_NOT_STICKY;
    }

    // Return a replacement only after an unsuccessful first attempt, before publishing a failure.
    private StreamResolver.Result runAttempt(String shareUrl, int jobId, DownloadStore.Entry entry,
            boolean retry, RetryBaseline baseline, StreamResolver.Result replacement) {
        StreamResolver.Result original = null;
        boolean replacementCommitted = false;
        String title = "Download " + jobId;
        String fileName = null;
        try {
            entry.state = "resolving";
            entry.stage = "Finding post details";
            DownloadStore.save(this, entry, false);
            DiagnosticsStore.trace(this, "download.resolve", "job=" + jobId + " stage=" + entry.stage);
            notifications.notify(jobId, notice(jobId, title, "Finding post media", 0, true, true));
            StreamResolver.Trace trace = (component, detail) -> {
                if ("public.http".equals(component)) Log.d("MediaDownloader", "Public HTTP " + detail);
                if ("instagram.page".equals(component) || "instagram.embed".equals(component) ||
                    "instagram.resolved".equals(component) || "instagram.redirect".equals(component) ||
                    "instagram.album_unavailable".equals(component))
                    Log.d("MediaDownloader", "Job " + jobId + " " + component + " " + detail);
                DiagnosticsStore.trace(this, component, "job=" + jobId + " " + detail);
            };
            InstagramPostPages pages = new InstagramPostPages(trace);
            StreamResolver.Result result = replacement != null ? replacement :
                PageRecovery.lookup(this, shareUrl, entry, trace,
                    () -> resolveWhenConnected(shareUrl, jobId, entry, trace, pages));
            original = result;
            String selectedKey = MediaLinks.key(shareUrl);
            String resolvedKeyForCheck = DownloadIdentity.fromResolved(result.platform, result.videoId);
            if ((selectedKey.startsWith("facebook:id:") &&
                 FacebookLinks.parse(shareUrl).kind != FacebookLinks.Kind.POST ||
                 selectedKey.startsWith("youtube:id:") ||
                 selectedKey.startsWith("rednote:id:") || selectedKey.startsWith("tiktok:id:")) &&
                !selectedKey.equals(resolvedKeyForCheck))
                throw new Exception("Resolved media does not match the shared post");
            if (PublicSource.platform(result.platform) != null) {
                PublicLink selected = PublicLink.parse(shareUrl);
                PublicResolver.validate(selected, result, entry.expectedMediaCount);
                PublicSource source = PublicSource.fromPackage(entry.sourcePackage);
                if (source != null && source != selected.source)
                    throw new Exception("The shared link belongs to another app");
            }
            if ("youtube".equals(result.platform)) {
                if (SourceControlCatalog.YOUTUBE.equals(entry.sourcePackage) &&
                    YouTubeControls.clean(entry.captureScreen, result.pageUrl).isEmpty())
                    throw new Exception("The YouTube item does not match the selected view");
                if (entry.expectedMediaCount > 1 && entry.expectedMediaCount != result.albumItems.size())
                    throw new Exception("YouTube did not expose every visible album item");
            }
            if ("facebook".equals(result.platform)) {
                if (SourceControlCatalog.FACEBOOK.equals(entry.sourcePackage) &&
                    !FacebookControls.acceptsResult(entry.captureScreen, result))
                    throw new Exception("This Facebook link belongs to a different view");
                if (entry.expectedMediaCount > 1 && entry.expectedMediaCount != result.albumItems.size())
                    throw new Exception("Facebook did not expose every visible album item");
            }
            if (!ApplicationRegistry.permits(this, entry, result))
                throw new Exception("This media type needs a separate verified setup");
            if ("instagram".equals(result.platform) &&
                !InstagramVisibleAlbum.matchesResolved(entry.expectedMediaCount,
                    result.albumItems.size())) {
                DiagnosticsStore.trace(this, "instagram.visible_album_mismatch", "job=" + jobId +
                    " visible=" + entry.expectedMediaCount + " public=" + result.albumItems.size());
                throw new Exception("Instagram shows " + entry.expectedMediaCount +
                    " items, but its public link returned " + result.albumItems.size() +
                    "; no file was saved");
            }
            if (retry && !entry.videoId.isEmpty() &&
                (!result.videoId.equals(entry.videoId) ||
                 result.isAlbum() != "album".equals(entry.mediaType)))
                throw new Exception("The source post no longer matches this download");
            DownloadStore.Entry previous = entry.originalVideo;
            if (previous != null && !resolvedKeyForCheck.equals(DownloadIdentity.fromEntry(
                    previous.sourceUrl, previous.shareUrl, previous.videoId)))
                throw new Exception("The replacement belongs to another source");
            Duplicate duplicate = claimResolved(entry, result, retry);
            if (duplicate != null) {
                ApplicationRegistry.finished(this, entry, duplicate.active ? "active" : "saved");
                DownloadStore.delete(this, jobId);
                // The provisional row is gone. Its durable request receipt
                // stays valid, and the timing reflects why transfer stopped.
                entry.state = duplicate.active ? "active_duplicate" :
                    duplicate.present ? "saved_duplicate" : "redirected_retry";
                if (!duplicate.active && !duplicate.present) {
                    try {
                        startForegroundService(new Intent(this, DownloadService.class)
                            .putExtra("retryJobId", duplicate.entry.id)
                            .putExtra("shareUrl", shareUrl)
                            .putExtra("story", entry.story));
                    } catch (RuntimeException startError) {
                        DiagnosticsStore.record(this, "download.redownload_start", startError);
                        feedback("Could not start redownload");
                    }
                } else feedback(duplicate.active ? "Already downloading" : "Already downloaded");
                DiagnosticsStore.trace(this, "download.duplicate", "job=" + jobId +
                    " existing=" + duplicate.entry.id + " active=" + duplicate.active +
                    " present=" + duplicate.present);
                return null;
            }
            for (HttpCookie cookie : result.cookies.getCookieStore().getCookies())
                Log.d("MediaDownloader", "Page cookie " + cookie.getName() + " domain=" + cookie.getDomain());
            if ("facebook".equals(result.platform)) entry.story |= FacebookLinks.isStory(result.pageUrl);
            title = result.profileName.isEmpty() ? "Post " + result.videoId :
                result.profileName + " • " + result.videoId;
            fileName = previous == null ? fileName(result, entry) : previous.fileName;
            entry.profileName = result.profileName;
            entry.accountId = result.accountId;
            entry.videoId = result.videoId;
            entry.publishTimeSeconds = result.publishTimeSeconds;
            if ("reddit".equals(result.platform)) {
                entry.shareUrl = DownloadRetry.verifiedPost(entry.shareUrl, result.readUrl, result.videoId);
                entry.redditSelection = "";
            }
            if (SharedImageAccess.PLATFORM.equals(result.platform)) entry.sourceUrl = "";
            else if (!retry || entry.sourceUrl.isEmpty())
                entry.sourceUrl = SourcePostUrl.forResolved(result.platform,
                    result.profileName, result.videoId, result.pageUrl);
            else entry.sourceUrl = SourcePostUrl.forMetadata(entry.sourceUrl);
            entry.postTitle = result.postText.title;
            entry.caption = result.postText.description;
            entry.hashtags = result.postText.hashtags;
            DiagnosticsStore.trace(this, "download.resolved", "job=" + jobId +
                " kind=" + (result.isAlbum() ? "album" : "video") +
                " streams=" + result.candidates.size() + " photos=" + result.photos.size() +
                " items=" + result.albumItems.size() +
                " visitorCookies=" + result.cookies.getCookieStore().getCookies().size());
            if (result.isAlbum()) {
                final String albumTitle = title;
                entry.mediaType = "album";
                fileName = DownloadFileNames.albumLabel(result.albumItems.size(), result.hasAlbumVideos(), result.videoId);
                entry.state = "selecting";
                entry.stage = result.albumItems.size() == 1 ?
                    (result.albumItems.get(0).video == null ? "Preparing photo" : "Preparing video") :
                    "Preparing " + result.albumItems.size() + (result.hasAlbumVideos() ? " items" : " photos");
                DownloadStore.save(this, entry, true);
                AlbumTransfer.Summary summary = AlbumTransfer.download(this, result, entry, (changed, current, total, durable) -> {
                    DownloadStore.save(this, changed, durable);
                    notifications.notify(jobId, albumNotice(jobId, albumTitle, changed, current, total));
                }, (item, name, savedBytes) -> {
                    SavedVideo saved = transfer(result, item.video, jobId, albumTitle, name,
                        entry, savedBytes, item.index);
                    return new AlbumTransfer.VideoFile(saved.uri, saved.name,
                        DownloadThumbnail.fromAlbumVideo(this, jobId, item.index, saved.uri),
                        saved.bytes, saved.tracks);
                });
                if (replacement == null && summary.complete == 0 && summary.failed > 0) {
                    StreamResolver.Result next = BrowserFallback.failedAlbum(this, shareUrl, entry, result);
                    if (next != null) return next;
                }
                entry.state = summary.failed == 0 ? "complete" : summary.complete == 0 ? "failed" : "partial";
                String unit = result.hasAlbumVideos() ? "items" : "photos";
                entry.stage = result.albumItems.size() == 1 && summary.complete == 1 ?
                    (result.albumItems.get(0).video == null ? "Photo saved" : "Video saved") :
                    summary.complete + " of " + result.albumItems.size() + " " + unit + " saved";
                entry.error = summary.failed == 0 ? "" : summary.failed + " " +
                    (result.hasAlbumVideos() ? "item" : "photo") + (summary.failed == 1 ? "" : "s") + " failed";
                entry.speedBytesPerSecond = 0;
                entry.finishedAt = System.currentTimeMillis();
                boolean persisted = DownloadStore.save(this, entry, true);
                ApplicationRegistry.finished(this, entry, !persisted ? "queue_failed" :
                    summary.failed == 0 ? "" : "transfer_failed");
                String resultTitle = result.albumItems.size() == 1 ?
                    (result.albumItems.get(0).video == null ? "Photo" : "Video") +
                        (summary.failed == 0 ? " complete" : " failed") :
                    summary.failed == 0 ? "Album complete" : "Album incomplete";
                notifications.notify(-jobId, resultNotice(resultTitle, entry.stage,
                    (result.pageUrl.isEmpty() ? "" : "Post: " + result.pageUrl + "\n") + entry.stage +
                        "\nSize: " + DownloadSize.format(entry.downloadedBytes), jobId));
                DiagnosticsStore.trace(this, "download.album_result", "job=" + jobId +
                    " saved=" + summary.complete + " failed=" + summary.failed +
                    " bytes=" + entry.downloadedBytes);
                return null;
            }
            entry.fileName = fileName;
            entry.state = "selecting";
            entry.stage = "Selecting stream";
            DownloadStore.save(this, entry, true);
            if (previous == null) DownloadThumbnail.fetchAsync(this, jobId, result.coverUrl);
            notifications.notify(jobId, detailNotice(jobId, title, fileName, "Selecting stream", 0, 0, -1, -1, null));
            SavedVideo saved;
            try {
                saved = downloadSingle(result, jobId, title, fileName, entry);
            } catch (Exception firstStreamError) {
                String reason = String.valueOf(firstStreamError.getMessage()).toLowerCase(java.util.Locale.ROOT);
                if (firstStreamError instanceof VideoReplacement.SaveFailure ||
                    replacement != null || !"instagram".equals(result.platform) || !pages.canRead() ||
                    !(reason.contains("stream") || reason.contains("audio") || reason.contains("http 403")))
                    throw firstStreamError;
                DiagnosticsStore.trace(this, "instagram.browser_retry", "job=" + jobId +
                    " first=" + firstStreamError.getClass().getSimpleName());
                StreamResolver.Result browser;
                try {
                    browser = instagramBrowserFallback(shareUrl, trace);
                } catch (Exception browserError) {
                    DiagnosticsStore.record(this, "instagram.browser_retry job=" + jobId, browserError);
                    Log.w("MediaDownloader", "Exact Instagram browser retry unavailable: " +
                        browserError.getMessage());
                    throw firstStreamError;
                }
                if (!browser.videoId.equals(result.videoId))
                    throw new Exception("Instagram browser resolved a different post");
                StreamResolver.Result exactBrowser = new StreamResolver.Result(result.profileName,
                    result.accountId, result.videoId, result.coverUrl, result.pageUrl,
                    result.postText, result.publishTimeSeconds, browser.candidates,
                    java.util.Collections.emptyList(), browser.cookies, "instagram");
                saved = downloadSingle(exactBrowser, jobId, title, fileName, entry);
            }
            entry.state = "complete";
            entry.stage = previous == null ? "Complete" : "Video replaced";
            entry.fileName = saved.name;
            entry.savedUri = saved.uri.toString();
            entry.downloadedBytes = saved.bytes;
            entry.totalBytes = saved.bytes;
            entry.speedBytesPerSecond = 0;
            entry.width = saved.tracks.width;
            entry.height = saved.tracks.height;
            entry.videoMime = saved.tracks.videoMime;
            entry.audioMime = saved.tracks.audioMime;
            entry.durationMs = saved.tracks.durationMs;
            entry.finishedAt = System.currentTimeMillis();
            boolean persisted;
            if (previous != null) {
                VideoReplacement.finish(this, entry);
                replacementCommitted = true;
                persisted = true;
            } else persisted = DownloadStore.save(this, entry, true);
            ApplicationRegistry.finished(this, entry, persisted ? "" : "queue_failed");
            String details = "File: " + saved.name + "\nResolution: " + saved.tracks.width + " × " + saved.tracks.height +
                "\nSize: " + DownloadSize.format(saved.bytes) + "\nVideo: " + codecName(saved.tracks.videoMime) +
                "\nAudio: " + codecName(saved.tracks.audioMime) + "\nSaved to Downloads";
            notifications.notify(-jobId, resultNotice(previous == null ? "Download complete" : "Video replaced",
                saved.name, details, jobId));
            DiagnosticsStore.trace(this, "download.complete", "job=" + jobId +
                " bytes=" + saved.bytes + " resolution=" + saved.tracks.width + "x" + saved.tracks.height +
                " video=" + saved.tracks.videoMime + " audio=" + saved.tracks.audioMime);
        } catch (Exception error) {
            // A notification or reporting error after the durable swap cannot be
            // treated as a transfer failure or trigger a second public download.
            if (replacementCommitted) {
                DiagnosticsStore.record(this, "video.replace_notice job=" + jobId, error);
                return null;
            }
            if (PageEvidence.current() != null && PageEvidence.current().cancelled) {
                DownloadStore.interrupt(this, entry);
                return null;
            }
            if (replacement == null && !(error instanceof VideoReplacement.SaveFailure)) {
                StreamResolver.Result next = BrowserFallback.afterFailure(this, shareUrl, entry, original, error);
                if (next != null) return next;
            }
            // Android omits throwable text when an UnknownHostException is in
            // the chain. Keep a non-identifying cause even in that case.
            String category = HttpDeadline.nameLookupFailed(error) ? "dns" : error.getClass().getSimpleName();
            Log.e("MediaDownloader", "Download " + jobId + " failed cause=" + category, error);
            DiagnosticsStore.record(this, "download.failed job=" + jobId + " stage=" + entry.stage, error);
            DiagnosticsStore.trace(this, "download.failed", "job=" + jobId + " state=" + entry.state +
                " stage=" + entry.stage + " received=" + entry.downloadedBytes +
                " total=" + entry.totalBytes + " option=" + entry.streamOption);
            String reason = BrowserFallback.failureMessage(error, entry.expectedMediaCount);
            String failureStage = "resolving".equals(entry.state) ? "extraction_failed" : "transfer_failed";
            if (entry.originalVideo != null) {
                boolean kept = VideoReplacement.restore(this, entry, "Download again failed. " + reason);
                ApplicationRegistry.finished(this, entry, failureStage);
                notifications.notify(-jobId, resultNotice("Download again failed",
                    kept ? "Saved video kept" : entry.stage, reason, jobId));
                return null;
            }
            entry.state = "failed";
            entry.stage = "Failed";
            entry.error = reason;
            entry.speedBytesPerSecond = 0;
            entry.finishedAt = System.currentTimeMillis();
            boolean restored = retry && reconcileSavedFilesAfterFailure(entry, baseline);
            DownloadStore.save(this, entry, true);
            ApplicationRegistry.finished(this, entry, failureStage);
            String details = (fileName == null ? "" : "File: " + fileName + "\n") + "Reason: " + reason;
            notifications.notify(-jobId, restored ?
                resultNotice("Saved file available", entry.fileName, details, jobId) :
                resultNotice("Download failed", reason, details, jobId));
        }
        return null;
    }

    private void runDownload(String shareUrl, int jobId, int startId, DownloadStore.Entry entry,
                             boolean retry, RetryBaseline baseline) {
        long transferStart = android.os.SystemClock.elapsedRealtime();
        try (PageEvidence scope = new PageEvidence(shareUrl)) {
            StreamResolver.Result next = runAttempt(shareUrl, jobId, entry, retry, baseline, null);
            if (next != null) runAttempt(shareUrl, jobId, entry, retry, baseline, next);
        } finally {
            String timing = "job=" + jobId + " state=" + entry.state + " elapsedMs=" +
                (android.os.SystemClock.elapsedRealtime() - transferStart) + " bytes=" + entry.downloadedBytes;
            Log.i("MediaDownloader", "Transfer " + timing);
            DiagnosticsStore.trace(this, "download.timing", timing);
            notifications.cancel(jobId);
            synchronized (serviceLock) {
                pendingDownloads--;
                activeJobIds.remove(jobId);
                if (pendingDownloads == 0) {
                    stopForeground(STOP_FOREGROUND_REMOVE);
                    foregroundStarted = false;
                    stopSelfResult(startId);
                } else {
                    notifications.notify(NOTIFICATION_ID, summaryNotice(pendingDownloads));
                }
            }
        }
    }

    private boolean reconcileSavedFilesAfterFailure(DownloadStore.Entry entry, RetryBaseline baseline) {
        if (!entry.photos.isEmpty()) {
            int present = 0;
            long bytes = 0;
            boolean hasVideo = false;
            for (DownloadStore.Entry.Photo photo : entry.photos) {
                String uri = SavedMedia.resolve(this, photo.savedUri, photo.fileName, photo.bytes);
                if (!uri.isEmpty()) {
                    photo.savedUri = uri;
                    photo.error = "";
                    present++;
                    bytes += photo.bytes;
                }
                if ("video".equals(photo.kind)) hasVideo = true;
            }
            entry.downloadedBytes = bytes;
            if (present == entry.photos.size()) {
                String unit = hasVideo ? "items" : "photos";
                entry.totalBytes = bytes;
                entry.state = "complete";
                entry.stage = present == 1 ? (hasVideo ? "Video saved" : "Photo saved") :
                    present + " of " + present + " " + unit + " saved";
                entry.error = "";
                return true;
            }
            if (present > 0) {
                entry.state = "partial";
                entry.stage = present + " of " + entry.photos.size() +
                    (hasVideo ? " items saved" : " photos saved");
            }
            return false;
        }
        if (baseline.bytes <= 0 || baseline.fileName.isEmpty()) return false;
        entry.fileName = baseline.fileName;
        entry.savedUri = baseline.savedUri;
        entry.downloadedBytes = baseline.bytes;
        entry.totalBytes = baseline.bytes;
        String uri = SavedMedia.resolve(this, baseline.savedUri, baseline.fileName, baseline.bytes);
        if (uri.isEmpty()) return false;
        entry.savedUri = uri;
        entry.state = "complete";
        entry.stage = "Complete";
        entry.error = "";
        entry.finishedAt = baseline.finishedAt;
        return true;
    }

    private StreamResolver.Result resolveWhenConnected(String shareUrl, int jobId,
                                                       DownloadStore.Entry entry,
                                                       StreamResolver.Trace trace, InstagramPostPages pages) throws Exception {
        MediaLinks.Resolver resolver = MediaLinks.resolver(shareUrl);
        if (resolver == MediaLinks.Resolver.SHARED_IMAGE)
            return SharedImageAccess.resolve(this, entry);
        while (true) {
            waitForPostNetwork(jobId, entry);
            try {
                if (resolver == MediaLinks.Resolver.INSTAGRAM) {
                    // A Story always goes to its exact-ID resolver first.
                    if (InstagramResolver.isStory(shareUrl))
                        return InstagramResolver.resolve(shareUrl, trace);
                    try {
                        // The resolver has already compared the available direct renditions.
                        // Only a failed resolution or transfer is eligible for browser recovery.
                        return InstagramResolver.resolve(shareUrl, trace, pages, entry.expectedMediaCount);
                    } catch (Exception unavailable) {
                        String reason = String.valueOf(unavailable.getMessage()).toLowerCase(java.util.Locale.ROOT);
                        if (!pages.canRead() || unavailable instanceof InterruptedException ||
                            unavailable instanceof InstagramResolver.AgeRestrictedException || reason.contains("invalid"))
                            throw unavailable;
                        if (entry.expectedMediaCount > 1) {
                            trace.event("instagram.album_unavailable", "expectedItems=" +
                                entry.expectedMediaCount + " reason=" + unavailable.getClass().getSimpleName());
                            if (unavailable instanceof InstagramResolver.AlbumUnavailable) throw unavailable;
                            throw new java.io.IOException("Instagram did not make all " +
                                entry.expectedMediaCount + " album items available through the public link.", unavailable);
                        }
                        trace.event("instagram.static_unavailable",
                            "reason=" + unavailable.getClass().getSimpleName());
                        throw unavailable; // The shared fallback reads HTML before opening one isolated viewport.
                    }
                }
                if (PublicSource.fromResolver(resolver) != null)
                    return PublicResolver.resolve(shareUrl, trace, resolver != MediaLinks.Resolver.REDDIT || NetworkRouteStore.usesProxy() ? null :
                        item -> RedditPublicBrowser.load(getApplicationContext(), item, trace),
                        resolver == MediaLinks.Resolver.REDDIT ? RedditSelection.decode(entry.redditSelection) : null,
                        resolver == MediaLinks.Resolver.REDDIT && !entry.redditSelection.isEmpty() ?
                            new RedditPostIndex(getCacheDir(),
                                (selected, now) -> DownloadStore.redditPosts(this, selected, now)) : null);
                if (resolver == MediaLinks.Resolver.YOUTUBE)
                    return YouTubeResolver.resolve(shareUrl, trace);
                if (resolver == MediaLinks.Resolver.FACEBOOK)
                    return FacebookResolver.resolve(shareUrl, trace);
                if (resolver == MediaLinks.Resolver.REDNOTE)
                    return RedNoteResolver.resolve(shareUrl, trace, entry.videoId, NetworkRouteStore::open);
                if (resolver == MediaLinks.Resolver.TIKTOK)
                    return StreamResolver.resolve(shareUrl, trace);
                throw new Exception("No media resolver is available for this link");
            } catch (Exception error) {
                if (!waitForPostNetwork(jobId, entry)) throw error;
            }
        }
    }

    private StreamResolver.Result instagramBrowserFallback(String shareUrl,
            StreamResolver.Trace trace) throws Exception {
        return InstagramPublicBrowser.resolve(this, shareUrl, trace);
    }

    private boolean waitForPostNetwork(int jobId, DownloadStore.Entry entry) throws java.io.IOException {
        boolean waited = NetworkWait.awaitIfOffline(this, () -> {
            entry.state = "waiting";
            entry.stage = "Waiting for connection";
            entry.speedBytesPerSecond = 0;
            DownloadStore.save(this, entry, true);
            notifications.notify(jobId, notice(jobId, "Download " + jobId,
                entry.stage, 0, true, true));
            DiagnosticsStore.trace(this, "download.waiting", "job=" + jobId + " stage=resolve");
        });
        if (waited) {
            entry.state = "resolving";
            entry.stage = "Finding post details";
            DownloadStore.save(this, entry, false);
            DiagnosticsStore.trace(this, "download.network_restored", "job=" + jobId +
                " stage=resolve");
        }
        return waited;
    }

    private boolean canRetry(DownloadStore.Entry entry) {
        int photos = "album".equals(entry.mediaType) ? SavedMedia.availablePhotos(this, entry) : 0;
        boolean videoPresent = !"album".equals(entry.mediaType) && SavedMedia.matches(this,
            entry.savedUri, entry.fileName,
            entry.downloadedBytes > 0 ? entry.downloadedBytes : entry.totalBytes);
        return DownloadRetry.allowed(entry.state, entry.mediaType, photos, entry.photos.size(),
            videoPresent, entry.shareUrl, entry.sourceUrl, entry.videoId);
    }

    private boolean restoringRecordedFile(DownloadStore.Entry entry) {
        if ("album".equals(entry.mediaType)) {
            for (DownloadStore.Entry.Photo photo : entry.photos)
                if (!photo.fileName.isEmpty() && photo.bytes > 0 &&
                    !SavedMedia.matches(this, photo.savedUri, photo.fileName, photo.bytes)) return true;
            return false;
        }
        long bytes = entry.downloadedBytes > 0 ? entry.downloadedBytes : entry.totalBytes;
        return !entry.fileName.isEmpty() && bytes > 0 &&
            !SavedMedia.matches(this, entry.savedUri, entry.fileName, bytes);
    }

    // Alias and permalink requests can converge only after resolution. Claim the
    // identity under the same lock used to register active jobs, including a
    // previously failed request that has never had a media ID or file.
    Duplicate claimResolved(DownloadStore.Entry entry, StreamResolver.Result result, boolean retry)
            throws java.io.IOException {
        if (!DownloadRetry.firstResolution(retry, entry.videoId, entry.fileName, entry.photos.size()))
            return null;
        String resolvedKey = DownloadIdentity.fromResolved(result.platform, result.videoId);
        synchronized (serviceLock) {
            Duplicate other = findDuplicate(entry.shareUrl, resolvedKey, entry.id, entry.expectedMediaCount);
            if (other != null) return other;
            entry.videoId = result.videoId;
            entry.mediaType = result.isAlbum() ? "album" : "video";
            entry.sourceUrl = SharedImageAccess.PLATFORM.equals(result.platform) ? "" :
                SourcePostUrl.forResolved(result.platform, result.profileName, result.videoId, result.pageUrl);
            if (!DownloadStore.save(this, entry, true))
                throw new java.io.IOException("Could not record resolved media");
            return null;
        }
    }

    private Duplicate findDuplicate(String link, String resolvedKey, int excludedId,
                                    int expectedMediaCount) {
        String urlKey = DownloadIdentity.fromUrl(link);
        if (urlKey.isEmpty() && (resolvedKey == null || resolvedKey.isEmpty())) return null;
        Set<Integer> activeJobs;
        synchronized (serviceLock) {
            activeJobs = new HashSet<>(activeJobIds);
        }
        Duplicate complete = null;
        Duplicate retryable = null;
        for (DownloadStore.Entry existing : DownloadStore.list(this)) {
            if (existing.id == excludedId || !DownloadIdentity.matches(urlKey,
                resolvedKey == null ? "" : resolvedKey, existing.sourceUrl, existing.shareUrl,
                existing.videoId)) continue;
            if (activeJobs.contains(existing.id) || existing.originalVideo != null)
                return new Duplicate(existing, true, false);
            if (!DownloadRetry.matchesAlbum(urlKey, expectedMediaCount, existing.expectedMediaCount,
                    existing.photos.size(), existing.state, existing.videoId,
                    existing.fileName, existing.savedUri)) continue;
            boolean present = SavedMedia.complete(this, existing);
            if (present && complete == null) complete = new Duplicate(existing, false, true);
            else if (!present && retryable == null && canRetry(existing))
                retryable = new Duplicate(existing, false, false);
        }
        return complete != null ? complete : retryable;
    }

    private void finishIgnoredStart(int startId) {
        synchronized (serviceLock) {
            if (pendingDownloads == 0) {
                if (!foregroundStarted) {
                    startForeground(NOTIFICATION_ID, summaryNotice(0),
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
                    stopForeground(STOP_FOREGROUND_REMOVE);
                }
                stopSelfResult(startId);
            }
        }
    }

    private void feedback(String message) {
        new Handler(Looper.getMainLooper()).post(() -> Toast.makeText(this, message, Toast.LENGTH_SHORT).show());
    }

    private SavedVideo downloadSingle(StreamResolver.Result result, int jobId, String title,
                                      String fileName, DownloadStore.Entry entry) throws Exception {
        if (entry.originalVideo != null || entry.fullResolutionTikTok && "tiktok".equals(result.platform))
            return new VideoTransferCopy(this, notifications).transfer(result, result.candidates,
                jobId, title, fileName, entry);
        return transfer(result, result.candidates, jobId, title, fileName, entry, 0, 0);
    }

    private SavedVideo transfer(StreamResolver.Result result, List<StreamResolver.Candidate> candidates,
                                int jobId, String title, String fileName, DownloadStore.Entry entry,
                                long savedBytes, int albumIndex) throws Exception {
        String videoId = result.videoId;
        File firstFile = new File(getCacheDir(), "video-" + videoId + "-" + jobId + "-" + albumIndex + "-a.mp4");
        File secondFile = new File(getCacheDir(), "video-" + videoId + "-" + jobId + "-" + albumIndex + "-b.mp4");
        File video = null;
        Uri pending = null;
        try {
            MediaMux.Tracks tracks = null;
            StreamResolver.Candidate selectedCandidate = null;
            int selectedOption = 0;
            entry.state = "checking";
            entry.stage = "Checking stream options";
            entry.downloadedBytes = savedBytes;
            entry.totalBytes = -1;
            entry.speedBytesPerSecond = 0;
            DownloadStore.save(this, entry, false);
            notifications.notify(jobId, detailNotice(jobId, title, fileName,
                entry.stage, 0, 0, -1, -1, null));
            if ("youtube".equals(result.platform)) {
                NetworkWait.awaitIfOffline(this, () -> {
                    entry.state = "waiting";
                    entry.stage = "Waiting for connection";
                    DownloadStore.save(this, entry, true);
                });
                StreamResolver.Candidate selected = YouTubeTransfer.select(candidates, NetworkRouteStore::open);
                DiagnosticsStore.trace(this, "youtube.preflight", "job=" + jobId + " formats=" + candidates.size() +
                    " selected=" + (candidates.indexOf(selected) + 1) + " listed=" + selected.width + "x" + selected.height);
                candidates = java.util.Collections.singletonList(selected);
            }
            boolean publicVideo = PublicSource.platform(result.platform) != null;
            long requiredPixels = publicVideo ? PublicPost.listedPixels(candidates) : 0L;
            VideoStreamProbe.Plan plan = VideoStreamProbe.plan(candidates, result.platform,
                result.pageUrl, result.cookies);
            DiagnosticsStore.trace(this, "video.preflight", "job=" + jobId + " item=" + albumIndex +
                " options=" + plan.choices.size() + " skippedNoAudio=" + plan.skippedNoAudio +
                " requests=" + plan.rangedRequests + " bytes=" + plan.probeBytes);
            Log.i("MediaDownloader", "Stream preflight options=" + plan.choices.size() +
                " skippedNoAudio=" + plan.skippedNoAudio + " rangeRequests=" +
                plan.rangedRequests + " rangeBytes=" + plan.probeBytes);
            int option = 0;
            int accessDenied = 0;
            int noAudio = plan.skippedNoAudio;
            String lastError = null;
            for (int choiceIndex = 0; choiceIndex < plan.choices.size(); choiceIndex++) {
                // A full transfer is needed only for the best probed option, or a fallback.
                StreamResolver.Candidate candidate = plan.choices.get(choiceIndex).candidate;
                option++;
                File attempt = video == firstFile ? secondFile : firstFile;
                attempt.delete();
                try {
                    entry.streamOption = option;
                    if (albumIndex == 0) {
                        entry.width = candidate.width;
                        entry.height = candidate.height;
                    }
                    entry.downloadedBytes = savedBytes;
                    entry.totalBytes = -1;
                    entry.speedBytesPerSecond = 0;
                    entry.state = "connecting";
                    entry.stage = "Connecting to stream " + option;
                    DownloadStore.save(this, entry, false);
                    Log.i("MediaDownloader", "Trying stream option " + option + " " + candidate.width +
                        "x" + candidate.height + " " + (candidate.variant.equals("default") ? "default" : "bitrate"));
                    if ("youtube".equals(result.platform)) {
                        long videoBytes = YouTubeTransfer.length(candidate.url);
                        long soundBytes = candidate.audioUrl.isEmpty() ? 0 : YouTubeTransfer.length(candidate.audioUrl);
                        entry.totalBytes = videoBytes > 0 && soundBytes >= 0 ? videoBytes + soundBytes : -1;
                    }
                    if (!candidate.audioUrl.isEmpty()) {
                        fetchDashCandidate(result, candidate, attempt, jobId, title, fileName,
                            entry, savedBytes, albumIndex, option);
                    } else {
                        Exception accessError = null;
                        try {
                            int publicProfile = "rednote".equals(result.platform) &&
                                "origin".equals(candidate.variant) ? 2 : 0;
                            fetch(candidate.url, result.pageUrl, result.cookies, publicProfile, false, attempt,
                                "Downloading stream • option " + option, jobId, title, fileName,
                                candidate.width, candidate.height, entry, savedBytes, albumIndex);
                            Log.i("MediaDownloader", "Stream option " + option + " downloaded without visitor cookies");
                        } catch (Exception publicError) {
                            accessError = publicError;
                            DiagnosticsStore.record(this, "stream.public job=" + jobId + " item=" + albumIndex +
                                " option=" + option, publicError);
                            attempt.delete();
                            if (!"tiktok".equals(result.platform) ||
                                !MediaRequestCookies.retryWithVisitorCookies(publicError)) throw publicError;
                            for (int profile = 0; profile < (Build.VERSION.SDK_INT >= 34 ? 6 : 5); profile++) {
                                try {
                                    fetch(candidate.url, result.pageUrl, result.cookies, profile, true, attempt,
                                        "Downloading stream • option " + option, jobId, title, fileName,
                                        candidate.width, candidate.height, entry, savedBytes, albumIndex);
                                    accessError = null;
                                    break;
                                } catch (Exception error) {
                                    accessError = error;
                                    DiagnosticsStore.record(this, "stream.visitor job=" + jobId + " item=" + albumIndex +
                                        " option=" + option + " profile=" + profile, error);
                                    Log.w("MediaDownloader", "Stream option " + option + " visitor profile " + profile +
                                        " failed: " + error.getMessage());
                                    attempt.delete();
                                    if (!MediaRequestCookies.retryWithVisitorCookies(error)) break;
                                }
                            }
                        }
                        if (accessError != null) throw accessError;
                    }
                    entry.state = "checking";
                    String checkStage = candidate.sourceSilent ?
                        "Checking source-silent video" : "Checking video and audio";
                    entry.stage = checkStage;
                    entry.speedBytesPerSecond = 0;
                    DownloadStore.save(this, entry, false);
                    notifications.notify(jobId, detailNotice(jobId, title, fileName, checkStage, candidate.width,
                        candidate.height, attempt.length(), attempt.length(), null));
                    if (XResolver.ANIMATION.equals(candidate.variant) &&
                        Mp4SourceMetadata.normalizeAnimationTiming(attempt))
                        DiagnosticsStore.trace(this, "x.animation_timing", "job=" + jobId + " corrected=true");
                    boolean original = "bluesky".equals(result.platform);
                    if (original) BlueskyBlob.verify(candidate.url, attempt);
                    MediaMux.Tracks inspected = original ? MediaMux.inspectVerifiedOriginal(attempt) :
                        inspectCandidate(attempt, candidate, candidate.sourceSilent);
                    if (publicVideo && (long) inspected.width * inspected.height < requiredPixels)
                        throw new Exception("The saved video is below its listed resolution");
                    if ("youtube".equals(result.platform) && (candidate.width != inspected.width ||
                        candidate.height != inspected.height))
                        throw new Exception("The saved YouTube video does not match the selected resolution");
                    if ("youtube".equals(result.platform) && YouTubeTransfer.durationMs(candidate.url) > 0 &&
                        Math.abs(YouTubeTransfer.durationMs(candidate.url) - inspected.durationMs) > 1500)
                        throw new Exception("The saved YouTube video has an incomplete duration");
                    Log.i("MediaDownloader", "Verified muxed stream option=" + option +
                        " listed=" + candidate.width + "x" + candidate.height +
                        " actual=" + inspected.width + "x" + inspected.height +
                        " video=" + inspected.videoMime + " audio=" + inspected.audioMime);
                    DiagnosticsStore.trace(this, "video.candidate", "job=" + jobId + " item=" + albumIndex +
                        " option=" + option +
                        " host=" + new URL(candidate.url).getHost() +
                        " listed=" + candidate.width + "x" + candidate.height +
                        " actual=" + inspected.width + "x" + inspected.height +
                        " video=" + inspected.videoMime + " audio=" + inspected.audioMime);
                    if (tracks == null || VideoQuality.better(result.platform, candidate.variant,
                        inspected.width, inspected.height, attempt.length(), selectedCandidate.variant,
                        tracks.width, tracks.height, video.length())) {
                        if (video != null) video.delete();
                        video = attempt;
                        tracks = inspected;
                        selectedCandidate = candidate;
                        selectedOption = option;
                    } else attempt.delete();
                    if (!plan.betterAfter(choiceIndex, selectedCandidate.variant,
                        tracks.width, tracks.height, video.length())) break;
                } catch (Exception candidateError) {
                    DiagnosticsStore.record(this, "stream.candidate job=" + jobId + " item=" + albumIndex +
                        " option=" + option, candidateError);
                    lastError = candidateError.getMessage();
                    if (lastError != null && lastError.contains("HTTP 403")) accessDenied++;
                    if (lastError != null && lastError.contains("audio")) noAudio++;
                    Log.w("MediaDownloader", "Skipping stream option " + option + " " +
                        candidate.width + "x" + candidate.height + ": " + candidateError.getMessage());
                    attempt.delete();
                    if (video == null && (publicVideo || "youtube".equals(result.platform)) &&
                        choiceIndex + 1 == plan.choices.size())
                        throw candidateError;
                    entry.state = "retrying";
                    entry.stage = "Trying another stream";
                    entry.downloadedBytes = savedBytes;
                    entry.totalBytes = -1;
                    entry.speedBytesPerSecond = 0;
                    DownloadStore.save(this, entry, false);
                    notifications.notify(jobId, detailNotice(jobId, title, fileName, "Trying another stream", 0, 0, -1, -1, null));
                }
            }
            if (tracks == null) {
                if (accessDenied > 0 && accessDenied + noAudio == option + plan.skippedNoAudio)
                    throw new Exception("Source refused " + accessDenied + " playback stream" +
                        (accessDenied == 1 ? "" : "s") + " (HTTP 403); please retry");
                if (noAudio > 0 && noAudio == option + plan.skippedNoAudio)
                    throw new Exception("The listed streams did not include complete audio");
                throw new Exception((!candidates.isEmpty() && candidates.get(0).sourceSilent ?
                    "No usable source-silent video stream: " : "No usable stream with video and audio: ") +
                    (lastError == null ? "unknown response" : lastError));
            }
            entry.streamOption = selectedOption;
            entry.downloadedBytes = savedBytes + video.length();
            entry.totalBytes = albumIndex == 0 ? video.length() : -1;
            if (albumIndex == 0) {
                entry.width = tracks.width;
                entry.height = tracks.height;
            }
            DiagnosticsStore.trace(this, "video.selected", "job=" + jobId + " item=" + albumIndex +
                " option=" + selectedOption + " host=" + new URL(selectedCandidate.url).getHost() +
                " listed=" + selectedCandidate.width + "x" +
                selectedCandidate.height + " actual=" + tracks.width + "x" + tracks.height +
                " bytes=" + video.length() + " video=" + tracks.videoMime +
                " audio=" + tracks.audioMime);
            entry.state = "tagging";
            entry.stage = "Adding source link";
            DownloadStore.save(this, entry, false);
            notifications.notify(jobId, detailNotice(jobId, title, fileName, entry.stage, tracks.width,
                tracks.height, video.length(), video.length(), tracks));
            Mp4SourceMetadata.write(video, entry.sourceUrl, result.profileName, result.postText,
                result.publishTimeSeconds);
            MediaMux.Tracks taggedTracks = inspectCandidate(video, selectedCandidate, tracks.audioMime.isEmpty());
            if (taggedTracks.width != tracks.width || taggedTracks.height != tracks.height ||
                !taggedTracks.videoMime.equals(tracks.videoMime) || !taggedTracks.audioMime.equals(tracks.audioMime))
                throw new Exception("MP4 source metadata changed video or audio tracks");
            tracks = taggedTracks;
            entry.state = "saving";
            entry.stage = "Saving to Downloads";
            if (albumIndex == 0) {
                entry.width = tracks.width;
                entry.height = tracks.height;
                entry.videoMime = tracks.videoMime;
                entry.audioMime = tracks.audioMime;
                entry.durationMs = tracks.durationMs;
            }
            entry.downloadedBytes = savedBytes + video.length();
            entry.totalBytes = albumIndex == 0 ? video.length() : -1;
            DownloadStore.save(this, entry, false);
            if (albumIndex == 0 || albumIndex == 1) DownloadThumbnail.fromVideo(this, jobId, video);
            notifications.notify(jobId, detailNotice(jobId, title, fileName, "Saving to Downloads", tracks.width, tracks.height,
                video.length(), video.length(), tracks));
            pending = SavedMedia.reserve(this, fileName, "video/mp4");
            try (InputStream input = new FileInputStream(video); OutputStream output = getContentResolver().openOutputStream(pending)) {
                if (output == null) throw new Exception("Could not write the download file");
                byte[] buffer = new byte[65536];
                int count;
                while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
                output.flush();
            }
            ContentValues done = new ContentValues();
            done.put(MediaStore.MediaColumns.IS_PENDING, 0);
            getContentResolver().update(pending, done, null, null);
            String actualName = fileName;
            try (Cursor names = getContentResolver().query(pending, new String[]{MediaStore.MediaColumns.DISPLAY_NAME}, null, null, null)) {
                if (names != null && names.moveToFirst()) actualName = names.getString(0);
            }
            Uri savedFile = pending;
            pending = null;
            Log.i("MediaDownloader", "Saved " + actualName + " bytes=" + video.length() +
                " resolution=" + tracks.width + "x" + tracks.height + " audio=" + tracks.audioMime);
            return new SavedVideo(actualName, savedFile, video.length(), tracks);
        } catch (Exception error) {
            if (pending != null) getContentResolver().delete(pending, null, null);
            throw error;
        } finally {
            firstFile.delete();
            secondFile.delete();
        }
    }

    static MediaMux.Tracks inspectCandidate(File file, StreamResolver.Candidate candidate,
            boolean silent) throws Exception {
        if (YouTubeVideo.WEBM_VP9.equals(candidate.variant) && !candidate.audioUrl.isEmpty())
            return MediaMux.inspectJoinedVp9(file);
        // 9GAG serves both sound-on videos and silent loops as one MP4. If no
        // audio flag was published, inspect the file and validate any track through its end.
        if (NineGagResolver.CHECK_AUDIO.equals(candidate.variant))
            return MediaMux.inspectVerifiedOriginal(file);
        return MediaMux.inspectMuxedCompleteAudio(file, silent, candidate.shortSourceAudioMs);
    }

    private static String fileName(StreamResolver.Result result, DownloadStore.Entry entry) {
        return DownloadFileNames.video(result.profileName, result.accountId,
            result.videoId, entry.isStory(), result.publishTimeSeconds);
    }

    void fetchDashCandidate(StreamResolver.Result result, StreamResolver.Candidate candidate,
            File combined, int jobId, String title, String fileName, DownloadStore.Entry entry,
            long savedBytes, int albumIndex, int option) throws Exception {
        if (!"instagram".equals(result.platform) && !"facebook".equals(result.platform) &&
            !"youtube".equals(result.platform) && !PublicSource.supportsPairedTracks(result.platform))
            throw new Exception("Unsupported DASH source");
        boolean webmVp9 = "youtube".equals(result.platform) && YouTubeVideo.WEBM_VP9.equals(candidate.variant);
        File videoPart = new File(getCacheDir(), "dash-" + jobId + "-" + albumIndex +
            (webmVp9 ? "-video.webm" : "-video.mp4"));
        File audioPart = new File(getCacheDir(), "dash-" + jobId + "-" + albumIndex + "-audio.m4a");
        videoPart.delete();
        audioPart.delete();
        try {
            String videoStage = "Downloading video • option " + option;
            if (webmVp9) {
                receiveYouTube(candidate.url, videoPart, videoStage, jobId, title, fileName,
                    candidate.width, candidate.height, entry, savedBytes, true);
            } else {
                fetch(candidate.url, result.pageUrl, result.cookies, 0, false, videoPart,
                    videoStage, jobId, title, fileName, candidate.width, candidate.height,
                    entry, savedBytes, albumIndex);
            }
            fetch(candidate.audioUrl, result.pageUrl, result.cookies, 0, false, audioPart,
                "Downloading audio • option " + option, jobId, title, fileName,
                candidate.width, candidate.height, entry, savedBytes + videoPart.length(), albumIndex);
            entry.state = "joining";
            entry.stage = "Combining video and audio";
            entry.speedBytesPerSecond = 0;
            DownloadStore.save(this, entry, false);
            notifications.notify(jobId, detailNotice(jobId, title, fileName, entry.stage,
                candidate.width, candidate.height, videoPart.length() + audioPart.length(),
                videoPart.length() + audioPart.length(), null));
            DashMp4Mux.join(videoPart, audioPart, combined, webmVp9);
        } finally {
            videoPart.delete();
            audioPart.delete();
        }
    }

    private void receiveYouTube(String url, File target, String stage, int jobId, String title,
            String fileName, int width, int height, DownloadStore.Entry entry, long previous,
            boolean webmVp9) throws Exception {
        long started = SystemClock.elapsedRealtime();
        DiagnosticsStore.trace(this, "youtube.transfer", "job=" + jobId + " listed=" + width + "x" + height +
            " trackBytes=" + YouTubeTransfer.length(url));
        YouTubeTransfer.receive(url, target, new YouTubeTransfer.Progress() {
            long updated;
            long lastBytes;

            @Override public void waitForNetwork() throws java.io.IOException {
                NetworkWait.awaitIfOffline(DownloadService.this, () -> {
                    entry.state = "waiting";
                    entry.stage = "Waiting for connection";
                    entry.speedBytesPerSecond = 0;
                    DownloadStore.save(DownloadService.this, entry, true);
                    updated = 0;
                });
            }

            @Override public void update(long written, long total) {
                long now = SystemClock.elapsedRealtime();
                if (updated != 0 && now - updated < 800 && written < total) return;
                entry.state = "downloading";
                entry.stage = stage;
                entry.downloadedBytes = previous + written;
                entry.totalBytes = Math.max(entry.totalBytes, previous + total);
                entry.speedBytesPerSecond = updated == 0 || written == total ? 0 :
                    Math.max(0, written - lastBytes) * 1000 / Math.max(1, now - updated);
                DownloadStore.save(DownloadService.this, entry, false);
                notifications.notify(jobId, detailNotice(jobId, title, fileName, stage, width, height,
                    entry.downloadedBytes, entry.totalBytes, null));
                updated = now;
                lastBytes = written;
            }
        }, webmVp9);
        DiagnosticsStore.trace(this, "youtube.received", "job=" + jobId + " trackBytes=" + target.length() +
            " elapsedMs=" + (SystemClock.elapsedRealtime() - started));
    }

    void fetch(String url, String referer, java.net.CookieManager cookies, int profile,
                       boolean visitorCookies,
                       File file, String label, int jobId, String title, String fileName,
                       int width, int height, DownloadStore.Entry entry, long savedBytes,
                       int albumIndex) throws Exception {
        if (YouTubeLinks.accepts(referer)) {
            receiveYouTube(url, file, label, jobId, title, fileName, width, height, entry, savedBytes, false);
            return;
        }
        long expectedTotal = -1;
        String validator = null;
        for (int retry = 0; retry <= 2; retry++) {
            long retained = file.length();
            long totalAtStart = expectedTotal;
            NetworkWait.awaitIfOffline(this, () -> {
                entry.state = "waiting";
                entry.stage = "Waiting for connection";
                entry.downloadedBytes = savedBytes + retained;
                entry.speedBytesPerSecond = 0;
                DownloadStore.save(this, entry, true);
                notifications.notify(jobId, detailNotice(jobId, title, fileName,
                    entry.stage, width, height, retained, totalAtStart, null));
            });
            long resumeAt = retry == 0 ? 0 :
                MediaResponseLength.safeResumeOffset(file.length(), expectedTotal, validator);
            HttpEngine engine = profile == 5 && !NetworkRouteStore.usesProxy() ?
                new HttpEngine.Builder(this).build() : null;
            HttpURLConnection connection = engine == null ? NetworkRouteStore.open(new URL(url)) :
                (HttpURLConnection) engine.openConnection(new URL(url));
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(30000);
            connection.setInstanceFollowRedirects(PublicLink.parse(referer) == null);
            String userAgent = profile >= 3 ?
                "Mozilla/5.0 (Linux; Android 15; Mobile) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36" :
                StreamResolver.USER_AGENT;
            connection.setRequestProperty("User-Agent", userAgent);
            if (profile == 0 || profile == 3 || profile == 5) connection.setRequestProperty("Referer", referer);
            else if (profile == 1) connection.setRequestProperty("Referer",
                FacebookLinks.accepts(referer) ? FacebookLinks.ROOT + "/" : "https://www.tiktok.com/");
            connection.setRequestProperty("Accept", "video/mp4,video/*;q=0.9,*/*;q=0.8");
            if (resumeAt > 0) {
                connection.setRequestProperty("Range", "bytes=" + resumeAt + "-");
                if (validator != null) connection.setRequestProperty("If-Range", validator);
            } else if (profile == 4) connection.setRequestProperty("Range", "bytes=0-");
            MediaRequestCookies.attach(connection, cookies, visitorCookies);
            long requestStarted = SystemClock.elapsedRealtime();
            DiagnosticsStore.trace(this, "video.request", "job=" + jobId + " item=" + albumIndex +
                " host=" + connection.getURL().getHost() + " mode=" + (visitorCookies ? "visitor" : "public") +
                " profile=" + profile + " listed=" + width + "x" + height +
                " resumeAt=" + resumeAt + " retry=" + retry);
            boolean continuationReady = false;
            try {
                connection = PublicMediaRedirects.open(connection, referer, NetworkRouteStore::open);
                int code = connection.getResponseCode();
                DiagnosticsStore.trace(this, "video.response", "job=" + jobId + " item=" + albumIndex +
                    " host=" + connection.getURL().getHost() + " http=" + code +
                    " type=" + connection.getContentType() + " bytes=" + connection.getContentLengthLong() +
                    " elapsedMs=" + (SystemClock.elapsedRealtime() - requestStarted));
                Log.d("MediaDownloader", "Media response profile=" + profile + " host=" + connection.getURL().getHost() +
                    " status=" + code + " type=" + connection.getContentType() + " resumed=" + (resumeAt > 0));
                if (code != 200 && code != 206) throw new Exception(label + ": HTTP " + code);
                if (resumeAt > 0 && code == 200) {
                    // If-Range can return a new full representation; never append it to old bytes.
                    resumeAt = 0;
                    expectedTotal = -1;
                }
                long responseLength = connection.getContentLengthLong();
                if (resumeAt > 0) {
                    MediaResponseLength.verifyContinuationHeader(code, responseLength,
                        connection.getHeaderField("Content-Range"), resumeAt, expectedTotal);
                    MediaResponseLength.verifyValidator(validator,
                        connection.getHeaderField("ETag"),
                        connection.getHeaderField("Last-Modified"));
                    continuationReady = true;
                }
                if (resumeAt == 0) {
                    expectedTotal = MediaResponseLength.total(code, responseLength,
                        connection.getHeaderField("Content-Range"));
                    String etag = connection.getHeaderField("ETag");
                    validator = etag != null && !etag.startsWith("W/") ? etag :
                        connection.getHeaderField("Last-Modified");
                }
                entry.state = "downloading";
                entry.stage = retry == 0 ? label : "Resuming stream • option " + entry.streamOption;
                entry.totalBytes = albumIndex > 0 ? -1 : expectedTotal;
                DownloadStore.save(this, entry, false);
                notifications.notify(jobId, detailNotice(jobId, title, fileName, entry.stage,
                    width, height, resumeAt, expectedTotal, null));
                try (InputStream input = connection.getInputStream();
                     OutputStream output = new FileOutputStream(file, resumeAt > 0)) {
                    long received = 0;
                    if (resumeAt == 0) {
                        byte[] first = new byte[64];
                        int head = 0;
                        while (head < first.length) {
                            int count = input.read(first, head, first.length - head);
                            if (count < 0) break;
                            head += count;
                        }
                        if (head < 8 || first[4] != 'f' || first[5] != 't' ||
                            first[6] != 'y' || first[7] != 'p')
                            throw new Exception("Video server returned a page instead of MP4");
                        output.write(first, 0, head);
                        received = head;
                    }
                    long lastUpdate = SystemClock.elapsedRealtime();
                    long lastBytes = 0;
                    byte[] buffer = new byte[65536];
                    int count;
                    while ((count = input.read(buffer)) != -1) {
                        output.write(buffer, 0, count);
                        received += count;
                        long now = SystemClock.elapsedRealtime();
                        if (now - lastUpdate >= 800) {
                            long written = resumeAt + received;
                            entry.downloadedBytes = savedBytes + written;
                            entry.speedBytesPerSecond = Math.max(0,
                                (received - lastBytes) * 1000 / (now - lastUpdate));
                            DownloadStore.save(this, entry, false);
                            notifications.notify(jobId, detailNotice(jobId, title, fileName,
                                entry.stage, width, height, written, expectedTotal, null));
                            lastUpdate = now;
                            lastBytes = received;
                        }
                    }
                    output.flush();
                    if (resumeAt > 0) MediaResponseLength.verifyContinuation(code, responseLength,
                        connection.getHeaderField("Content-Range"), resumeAt, expectedTotal, received);
                    else MediaResponseLength.verify(code, responseLength,
                        connection.getHeaderField("Content-Range"), received);
                    long written = resumeAt + received;
                    if (written < 1024 || expectedTotal > 0 && written != expectedTotal)
                        throw new Exception(label + " was unexpectedly short");
                    entry.downloadedBytes = savedBytes + written;
                    entry.totalBytes = albumIndex > 0 ? -1 : written;
                    entry.speedBytesPerSecond = 0;
                    DownloadStore.save(this, entry, false);
                    DiagnosticsStore.trace(this, "video.received", "job=" + jobId + " item=" + albumIndex +
                        " bytes=" + written + " retries=" + retry +
                        " elapsedMs=" + (SystemClock.elapsedRealtime() - requestStarted));
                    notifications.notify(jobId, detailNotice(jobId, title, fileName,
                        "Stream received", width, height, written, written, null));
                    return;
                }
            } catch (java.io.IOException error) {
                long partial = file.length();
                long totalAtWait = expectedTotal;
                connection.disconnect();
                if (NetworkWait.awaitIfOffline(this, () -> {
                    entry.state = "waiting";
                    entry.stage = "Waiting for connection";
                    entry.downloadedBytes = savedBytes + partial;
                    entry.speedBytesPerSecond = 0;
                    DownloadStore.save(this, entry, true);
                    notifications.notify(jobId, detailNotice(jobId, title, fileName,
                        entry.stage, width, height, partial, totalAtWait, null));
                })) {
                    DiagnosticsStore.trace(this, "video.network_restored", "job=" + jobId +
                        " item=" + albumIndex + " retained=" + partial);
                    retry--;
                    continue;
                }
                if (resumeAt > 0 && expectedTotal > 0 &&
                    (!continuationReady || partial >= expectedTotal) && retry < 2) {
                    // A changed or malformed continuation must not be appended to old bytes.
                    file.delete();
                    expectedTotal = -1;
                    validator = null;
                    DiagnosticsStore.trace(this, "video.restart", "job=" + jobId +
                        " item=" + albumIndex + " cause=" + error.getClass().getSimpleName());
                    continue;
                }
                if (retry == 2 || expectedTotal <= 0 || partial >= expectedTotal) throw error;
                DiagnosticsStore.trace(this, "video.resume", "job=" + jobId +
                    " item=" + albumIndex + " received=" + partial +
                    " total=" + expectedTotal + " retry=" + (retry + 1) +
                    " cause=" + error.getClass().getSimpleName());
                Log.w("MediaDownloader", "Retrying interrupted stream at " + partial +
                    " of " + expectedTotal + " bytes", error);
            } finally {
                connection.disconnect();
                if (engine != null) {
                    try { engine.shutdown(); }
                    catch (Exception error) { Log.d("MediaDownloader", "HTTP engine shutdown deferred", error); }
                }
            }
        }
    }

    private Notification summaryNotice(int count) {
        return new Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Media Downloader")
            .setContentText(count + (count == 1 ? " download active or queued" : " downloads active or queued"))
            .setContentIntent(openDownloads(0))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build();
    }

    private Notification notice(int jobId, String title, String message, int progress, boolean indeterminate, boolean ongoing) {
        return new Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(message)
            .setContentIntent(openDownloads(jobId))
            .setOngoing(ongoing)
            .setOnlyAlertOnce(true)
            .setProgress(100, progress, indeterminate)
            .build();
    }

    Notification detailNotice(int jobId, String title, String fileName, String status, int width, int height,
                                      long received, long total, MediaMux.Tracks tracks) {
        String resolution = width > 0 && height > 0 ? width + " × " + height : "Unknown";
        String size = received < 0 ? "Waiting for stream" : DownloadSize.format(received) +
            (total > 0 ? " / " + DownloadSize.format(total) : " downloaded");
        int percent = total > 0 && received >= 0 ? (int) Math.min(100, received * 100 / total) : 0;
        StringBuilder details = new StringBuilder("File: ").append(fileName)
            .append("\nStatus: ").append(status)
            .append("\nResolution: ").append(resolution);
        if (tracks == null && width > 0 && height > 0) details.append(" (reported)");
        details.append("\nSize: ").append(size);
        if (total > 0 && received >= 0) details.append(" (").append(percent).append("%)");
        if (tracks == null) {
            details.append("\nAudio: checking after transfer");
        } else {
            details.append("\nVideo: ").append(codecName(tracks.videoMime));
            details.append("\nAudio: ").append(codecName(tracks.audioMime));
        }
        return new Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(status + " • " + resolution + " • " + size)
            .setContentIntent(openDownloads(jobId))
            .setStyle(new Notification.BigTextStyle().bigText(details.toString()))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, percent, total <= 0)
            .build();
    }

    private static String codecName(String mime) {
        if ("video/avc".equals(mime)) return "H.264";
        if ("video/hevc".equals(mime)) return "H.265";
        if ("video/av01".equals(mime)) return "AV1";
        if ("video/x-vnd.on2.vp9".equals(mime)) return "VP9";
        if ("audio/mp4a-latm".equals(mime)) return "AAC";
        return mime;
    }

    private Notification resultNotice(String title, String message, String details, int jobId) {
        Notification.Builder builder = new Notification.Builder(this, RESULTS_CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(new Notification.BigTextStyle().bigText(details))
            .setContentIntent(openDownloads(jobId))
            .setAutoCancel(true);
        return builder.build();
    }

    private Notification albumNotice(int jobId, String title, DownloadStore.Entry entry,
                                     int current, int total) {
        int saved = 0;
        for (DownloadStore.Entry.Photo photo : entry.photos) if (!photo.savedUri.isEmpty()) saved++;
        String kind = current > 0 && current <= entry.photos.size() ?
            entry.photos.get(current - 1).kind : "item";
        String detail = current < 1 ? "Preparing album • " + saved + " of " + total + " saved" :
            Character.toUpperCase(kind.charAt(0)) + kind.substring(1) + " " +
                Math.min(current, total) + " of " + total +
                " • " + saved + " saved • " + DownloadSize.format(entry.downloadedBytes);
        if ("waiting".equals(entry.state))
            detail = "Waiting for connection • " + saved + " of " + total + " saved";
        return new Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(detail)
            .setContentIntent(openDownloads(jobId))
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setProgress(Math.max(1, total), saved, false)
            .build();
    }

    private PendingIntent openDownloads(int jobId) {
        Intent open = new Intent(this, MainActivity.class)
            .putExtra(MainActivity.EXTRA_PAGE, MainActivity.DOWNLOADS_PAGE)
            .putExtra(MainActivity.EXTRA_JOB_ID, jobId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(this, jobId, open,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static final class SavedVideo {
        final String name;
        final Uri uri;
        final long bytes;
        final MediaMux.Tracks tracks;
        SavedVideo(String name, Uri uri, long bytes, MediaMux.Tracks tracks) {
            this.name = name; this.uri = uri; this.bytes = bytes; this.tracks = tracks;
        }
    }

    @Override public void onDestroy() {
        transfers.shutdownNow();
        super.onDestroy();
    }

    @Override public void onTimeout(int startId, int foregroundServiceType) { stopSelf(); }
    @Override public IBinder onBind(Intent intent) { return null; }
}
