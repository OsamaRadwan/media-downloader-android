package com.codex.mediadownloader;

import android.app.NotificationManager;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.util.Log;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.util.List;
import com.codex.mediadownloader.DownloadService.SavedVideo;

/** A separate copy of the single-video transfer for the two new actions.
 * Regular downloads and ordinary retries stay in DownloadService.transfer.
 * Only an explicitly enabled TikTok request may combine playback tracks.
 * Download again also uses this copy to avoid publishing a second public file. */
final class VideoTransferCopy {
    private final DownloadService service;
    private final NotificationManager notifications;

    VideoTransferCopy(DownloadService service, NotificationManager notifications) {
        this.service = service;
        this.notifications = notifications;
    }

    SavedVideo transfer(StreamResolver.Result result, List<StreamResolver.Candidate> candidates,
                        int jobId, String title, String fileName, DownloadStore.Entry entry) throws Exception {
        // Shared progress callbacks use item 0 for a standalone video.
        final long savedBytes = 0;
        final int albumIndex = 0;
        if (entry.originalVideo == null && (!entry.fullResolutionTikTok || !"tiktok".equals(result.platform)))
            throw new IllegalStateException("This request must use the original download path");
        String videoId = result.videoId;
        File firstFile = new File(service.getCacheDir(), "video-" + videoId + "-" + jobId + "-" + albumIndex + "-a.mp4");
        File secondFile = new File(service.getCacheDir(), "video-" + videoId + "-" + jobId + "-" + albumIndex + "-b.mp4");
        File joined = null;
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
            DownloadStore.save(service, entry, false);
            notifications.notify(jobId, service.detailNotice(jobId, title, fileName,
                entry.stage, 0, 0, -1, -1, null));
            if ("youtube".equals(result.platform)) {
                NetworkWait.awaitIfOffline(service, () -> {
                    entry.state = "waiting";
                    entry.stage = "Waiting for connection";
                    DownloadStore.save(service, entry, true);
                });
                StreamResolver.Candidate selected = YouTubeTransfer.select(candidates, NetworkRouteStore::open);
                DiagnosticsStore.trace(service, "youtube.preflight", "job=" + jobId + " formats=" + candidates.size() +
                    " selected=" + (candidates.indexOf(selected) + 1) + " listed=" + selected.width + "x" + selected.height);
                candidates = java.util.Collections.singletonList(selected);
            }
            boolean publicVideo = PublicSource.platform(result.platform) != null;
            long requiredPixels = publicVideo ? PublicPost.listedPixels(candidates) : 0L;
            TikTokFullResolutionPlan upgrade = entry.fullResolutionTikTok && "tiktok".equals(result.platform)
                ? TikTokFullResolutionPlan.scan(candidates, result.pageUrl, result.cookies, NetworkRouteStore::open)
                : null;
            VideoStreamProbe.Plan plan = upgrade != null ? upgrade.playback :
                VideoStreamProbe.plan(candidates, result.platform, result.pageUrl, result.cookies);
            String playback = upgrade == null ? "" : upgrade.summary();
            DiagnosticsStore.trace(service, "video.preflight", "job=" + jobId + " item=" + albumIndex +
                " options=" + plan.choices.size() + " skippedNoAudio=" + plan.skippedNoAudio +
                " requests=" + plan.rangedRequests + " bytes=" + plan.probeBytes + playback);
            Log.i("MediaDownloader", "Stream preflight options=" + plan.choices.size() +
                " skippedNoAudio=" + plan.skippedNoAudio + " rangeRequests=" +
                plan.rangedRequests + " rangeBytes=" + plan.probeBytes + playback);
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
                    entry.width = candidate.width;
                    entry.height = candidate.height;
                    entry.downloadedBytes = savedBytes;
                    entry.totalBytes = -1;
                    entry.speedBytesPerSecond = 0;
                    entry.state = "connecting";
                    entry.stage = "Connecting to stream " + option;
                    DownloadStore.save(service, entry, false);
                    Log.i("MediaDownloader", "Trying stream option " + option + " " + candidate.width +
                        "x" + candidate.height + " " + (candidate.variant.equals("default") ? "default" : "bitrate"));
                    if ("youtube".equals(result.platform)) {
                        long videoBytes = YouTubeTransfer.length(candidate.url);
                        long soundBytes = candidate.audioUrl.isEmpty() ? 0 : YouTubeTransfer.length(candidate.audioUrl);
                        entry.totalBytes = videoBytes > 0 && soundBytes >= 0 ? videoBytes + soundBytes : -1;
                    }
                    if (!candidate.audioUrl.isEmpty()) {
                        service.fetchDashCandidate(result, candidate, attempt, jobId, title, fileName,
                            entry, savedBytes, albumIndex, option);
                    } else {
                        fetchPlayback(result, candidate, attempt, jobId, title, fileName, entry,
                            savedBytes, albumIndex, option, "Downloading stream • option " + option);
                    }
                    entry.state = "checking";
                    String checkStage = candidate.sourceSilent ?
                        "Checking source-silent video" : "Checking video and audio";
                    entry.stage = checkStage;
                    entry.speedBytesPerSecond = 0;
                    DownloadStore.save(service, entry, false);
                    notifications.notify(jobId, service.detailNotice(jobId, title, fileName, checkStage, candidate.width,
                        candidate.height, attempt.length(), attempt.length(), null));
                    if (XResolver.ANIMATION.equals(candidate.variant) &&
                        Mp4SourceMetadata.normalizeAnimationTiming(attempt))
                        DiagnosticsStore.trace(service, "x.animation_timing", "job=" + jobId + " corrected=true");
                    boolean original = "bluesky".equals(result.platform);
                    if (original) BlueskyBlob.verify(candidate.url, attempt);
                    MediaMux.Tracks inspected = original ? MediaMux.inspectVerifiedOriginal(attempt) :
                        DownloadService.inspectCandidate(attempt, candidate, candidate.sourceSilent);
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
                        " video=" + inspected.videoMime + " audio=" + inspected.audioMime +
                        ("tiktok".equals(result.platform) ? " role=" +
                            (TikTokVideoPolicy.reserve(candidate.variant) ? "fallback" : "playback") : ""));
                    DiagnosticsStore.trace(service, "video.candidate", "job=" + jobId + " item=" + albumIndex +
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
                    if (upgrade != null) upgrade.retireExports(selectedCandidate);
                    if (!plan.betterAfter(choiceIndex, selectedCandidate.variant,
                        tracks.width, tracks.height, video.length())) break;
                } catch (Exception candidateError) {
                    DiagnosticsStore.record(service, "stream.candidate job=" + jobId + " item=" + albumIndex +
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
                    DownloadStore.save(service, entry, false);
                    notifications.notify(jobId, service.detailNotice(jobId, title, fileName, "Trying another stream", 0, 0, -1, -1, null));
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
            if (upgrade != null && !tracks.audioMime.isEmpty() &&
                    result.videoId.equals(entry.videoId)) {
                // The verified playback file is both the sound source and the safe
                // fallback. It is never published while a better picture is pending.
                List<VideoStreamProbe.Choice> higher = upgrade.pictureUpgrades(selectedCandidate, tracks.width, tracks.height);
                File picture = video == firstFile ? secondFile : firstFile;
                for (int i = 0; i < Math.min(2, higher.size()); i++) {
                    VideoStreamProbe.Choice choice = higher.get(i);
                    picture.delete();
                    try {
                        entry.state = "connecting";
                        entry.stage = "Getting full-resolution video";
                        entry.width = choice.width();
                        entry.height = choice.height();
                        entry.downloadedBytes = 0;
                        entry.totalBytes = choice.bytes;
                        entry.streamOption = ++option;
                        DownloadStore.save(service, entry, false);
                        fetchPlayback(result, choice.candidate, picture, jobId, title, fileName, entry,
                            0, 0, option, entry.stage);
                        entry.state = "joining";
                        entry.stage = "Combining full-resolution video and audio";
                        entry.speedBytesPerSecond = 0;
                        DownloadStore.save(service, entry, false);
                        notifications.notify(jobId, service.detailNotice(jobId, title, fileName, entry.stage,
                            choice.width(), choice.height(), picture.length(), picture.length(), null));
                        joined = new File(service.getCacheDir(), "playback-" + jobId + "-joined.mp4");
                        MediaMux.Tracks combined = joinPlayback(choice, picture, video, tracks, joined);
                        String evidence = "job=" + jobId + " playback=" + tracks.width + "x" + tracks.height +
                            " picture=" + combined.width + "x" + combined.height + " audio=" + combined.audioMime +
                            " durationMs=" + combined.durationMs;
                        Log.i("MediaDownloader", "TikTok playback joined " + evidence);
                        DiagnosticsStore.trace(service, "video.playback_join", evidence);
                        selectedCandidate = choice.candidate;
                        selectedOption = option;
                        tracks = combined;
                        video = joined;
                        break;
                    } catch (Exception unavailable) {
                        if (unavailable instanceof InterruptedException || Thread.currentThread().isInterrupted() ||
                            PageEvidence.current() != null && PageEvidence.current().cancelled) throw unavailable;
                        DiagnosticsStore.record(service, "video.playback_join job=" + jobId, unavailable);
                        Log.w("MediaDownloader", "TikTok higher picture unavailable job=" + jobId +
                            " reason=" + DiagnosticsFormat.clean(DiagnosticsFormat.describe(unavailable)));
                    }
                }
            }
            entry.streamOption = selectedOption;
            entry.downloadedBytes = entry.totalBytes = video.length();
            entry.width = tracks.width;
            entry.height = tracks.height;
            DiagnosticsStore.trace(service, "video.selected", "job=" + jobId + " item=" + albumIndex +
                " option=" + selectedOption + " host=" + new URL(selectedCandidate.url).getHost() +
                " listed=" + selectedCandidate.width + "x" +
                selectedCandidate.height + " actual=" + tracks.width + "x" + tracks.height +
                " bytes=" + video.length() + " video=" + tracks.videoMime +
                " audio=" + tracks.audioMime);
            entry.state = "tagging";
            entry.stage = "Adding source link";
            DownloadStore.save(service, entry, false);
            notifications.notify(jobId, service.detailNotice(jobId, title, fileName, entry.stage, tracks.width,
                tracks.height, video.length(), video.length(), tracks));
            Mp4SourceMetadata.write(video, entry.sourceUrl, result.profileName, result.postText,
                result.publishTimeSeconds);
            MediaMux.Tracks taggedTracks = DownloadService.inspectCandidate(video, selectedCandidate, tracks.audioMime.isEmpty());
            if (taggedTracks.width != tracks.width || taggedTracks.height != tracks.height ||
                !taggedTracks.videoMime.equals(tracks.videoMime) || !taggedTracks.audioMime.equals(tracks.audioMime))
                throw new Exception("MP4 source metadata changed video or audio tracks");
            tracks = taggedTracks;
            entry.state = "saving";
            entry.stage = "Saving to Downloads";
            entry.videoMime = tracks.videoMime;
            entry.audioMime = tracks.audioMime;
            entry.durationMs = tracks.durationMs;
            entry.downloadedBytes = entry.totalBytes = video.length();
            DownloadStore.save(service, entry, false);
            if (entry.originalVideo == null)
                DownloadThumbnail.fromVideo(service, jobId, video);
            notifications.notify(jobId, service.detailNotice(jobId, title, fileName, "Saving to Downloads", tracks.width, tracks.height,
                video.length(), video.length(), tracks));
            if (entry.originalVideo != null) {
                Uri saved = VideoReplacement.install(service, entry, video, tracks,
                    "tiktok".equals(result.platform) && TikTokVideoPolicy.reserve(selectedCandidate.variant));
                return new SavedVideo(fileName, saved, video.length(), tracks);
            }
            pending = SavedMedia.reserve(service, fileName, "video/mp4");
            try (InputStream input = new FileInputStream(video); OutputStream output = service.getContentResolver().openOutputStream(pending)) {
                if (output == null) throw new Exception("Could not write the download file");
                byte[] buffer = new byte[65536];
                int count;
                while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
                output.flush();
            }
            ContentValues done = new ContentValues();
            done.put(MediaStore.MediaColumns.IS_PENDING, 0);
            if (service.getContentResolver().update(pending, done, null, null) != 1)
                throw new java.io.IOException("Could not publish the completed video");
            String actualName = fileName;
            try (Cursor names = service.getContentResolver().query(pending, new String[]{MediaStore.MediaColumns.DISPLAY_NAME}, null, null, null)) {
                if (names != null && names.moveToFirst()) actualName = names.getString(0);
            }
            Uri savedFile = pending;
            pending = null;
            Log.i("MediaDownloader", "Saved " + actualName + " bytes=" + video.length() +
                " resolution=" + tracks.width + "x" + tracks.height + " audio=" + tracks.audioMime);
            return new SavedVideo(actualName, savedFile, video.length(), tracks);
        } catch (Exception error) {
            if (pending != null) service.getContentResolver().delete(pending, null, null);
            throw error;
        } finally {
            firstFile.delete();
            secondFile.delete();
            if (joined != null) joined.delete();
        }
    }

    private static MediaMux.Tracks joinPlayback(VideoStreamProbe.Choice choice, File picture,
            File playback, MediaMux.Tracks source, File output) throws Exception {
        MediaMux.Tracks high = MediaMux.inspectMuxed(picture, true);
        Log.d("MediaDownloader", "TikTok picture " + high.width + "x" + high.height +
            " durationMs=" + high.durationMs + " sourceMs=" + source.durationMs +
            " bytes=" + picture.length() + " video=" + high.videoMime + " audio=" + high.audioMime);
        if (!high.audioMime.isEmpty() || high.width != choice.width() || high.height != choice.height() ||
            !TikTokFullResolutionPlan.largerPicture(source.width, source.height, high.width, high.height) ||
            !TikTokFullResolutionPlan.sameTimeline(source.durationMs, high.durationMs))
            throw new java.io.IOException("Full-resolution track does not match playback");
        TikTokPlaybackMux.joinPlayback(picture, playback, output);
        Mp4PlaybackTiming.preserve(playback, output);
        MediaMux.Tracks checked = DownloadService.inspectCandidate(output, choice.candidate, false);
        Log.d("MediaDownloader", "TikTok combined " + checked.width + "x" + checked.height +
            " durationMs=" + checked.durationMs + " video=" + checked.videoMime + " audio=" + checked.audioMime);
        if (checked.width != high.width || checked.height != high.height ||
            !checked.videoMime.equals(high.videoMime) || !checked.audioMime.equals(source.audioMime) ||
            !TikTokFullResolutionPlan.sameTimeline(high.durationMs, checked.durationMs))
            throw new java.io.IOException("Combined playback changed track properties");
        return checked;
    }

    private void fetchPlayback(StreamResolver.Result result, StreamResolver.Candidate candidate,
            File attempt, int jobId, String title, String fileName, DownloadStore.Entry entry,
            long savedBytes, int albumIndex, int option, String stage) throws Exception {
        Exception accessError = null;
        try {
            int publicProfile = "rednote".equals(result.platform) &&
                "origin".equals(candidate.variant) ? 2 : 0;
            service.fetch(candidate.url, result.pageUrl, result.cookies, publicProfile, false, attempt,
                stage, jobId, title, fileName,
                candidate.width, candidate.height, entry, savedBytes, albumIndex);
            Log.i("MediaDownloader", "Stream option " + option + " downloaded without visitor cookies");
        } catch (Exception publicError) {
            accessError = publicError;
            DiagnosticsStore.record(service, "stream.public job=" + jobId + " item=" + albumIndex +
                " option=" + option, publicError);
            attempt.delete();
            if (!"tiktok".equals(result.platform) ||
                !MediaRequestCookies.retryWithVisitorCookies(publicError)) throw publicError;
            for (int profile = 0; profile < (Build.VERSION.SDK_INT >= 34 ? 6 : 5); profile++) {
                try {
                    service.fetch(candidate.url, result.pageUrl, result.cookies, profile, true, attempt,
                        stage, jobId, title, fileName,
                        candidate.width, candidate.height, entry, savedBytes, albumIndex);
                    accessError = null;
                    break;
                } catch (Exception error) {
                    accessError = error;
                    DiagnosticsStore.record(service, "stream.visitor job=" + jobId + " item=" + albumIndex +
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

}
