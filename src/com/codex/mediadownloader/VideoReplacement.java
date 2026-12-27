package com.codex.mediadownloader;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import android.util.Log;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;

/** Explicit refresh of one completed video. Never create a second public file. */
final class VideoReplacement {
    static final String EXPECTED_UPDATE = "replaceVideoUpdatedAt";

    static final class SaveFailure extends IOException {
        SaveFailure(String message) { super(message); }
        SaveFailure(Exception cause) { super("Could not replace the saved video", cause); }
    }

    private VideoReplacement() { }

    static boolean begin(Context context, DownloadStore.Entry entry, long expectedUpdate) {
        if (entry == null || entry.originalVideo != null || entry.updatedAt != expectedUpdate ||
            backup(context, entry).exists() ||
            !DownloadRetry.canReplace(entry.state, entry.mediaType, entry.photos.size(), true,
                entry.shareUrl, entry.sourceUrl, entry.videoId)) return false;
        try {
            Uri uri = owned(context, entry);
            if (!SavedMedia.matchesSelected(context, uri, entry.fileName, bytes(entry))) return false;
            entry.originalVideo = DownloadStore.Entry.fromJson(entry.toJson().toString());
            entry.videoRefresh = new VideoRefresh(System.currentTimeMillis(), entry.width, entry.height,
                bytes(entry), entry.videoMime);
            return true;
        } catch (Exception unavailable) {
            DiagnosticsStore.record(context, "video.replace_start", unavailable);
            return false;
        }
    }

    private static long bytes(DownloadStore.Entry entry) {
        return entry.downloadedBytes > 0 ? entry.downloadedBytes : entry.totalBytes;
    }

    // A read grant, or a name and size match elsewhere on the phone, is not write authority.
    private static Uri owned(Context context, DownloadStore.Entry saved) throws IOException {
        Uri uri = Uri.parse(saved.savedUri);
        List<String> path = uri.getPathSegments();
        if ("content".equals(uri.getScheme()) && MediaStore.AUTHORITY.equals(uri.getAuthority()) &&
                path.size() == 3 && "downloads".equals(path.get(1)) && path.get(2).matches("[0-9]+")) {
            String[] columns = {MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.OWNER_PACKAGE_NAME, MediaStore.MediaColumns.MIME_TYPE,
                MediaStore.MediaColumns.IS_PENDING};
            try (Cursor row = context.getContentResolver().query(uri, columns, null, null, null)) {
                if (row != null && row.moveToFirst() && saved.fileName.equals(row.getString(0)) &&
                    context.getPackageName().equals(row.getString(1)) && "video/mp4".equals(row.getString(2)) &&
                    row.getInt(3) == 0) return uri;
            }
        }
        throw new IOException("The saved video is no longer an app-owned download");
    }

    private static VideoFileSwap.Target target(Context context, DownloadStore.Entry saved) {
        return new VideoFileSwap.Target() {
            @Override public InputStream read() throws IOException {
                InputStream in = context.getContentResolver().openInputStream(owned(context, saved));
                if (in == null) throw new IOException("Could not read the saved video");
                return in;
            }

            @Override public FileOutputStream openWithoutTruncating() throws IOException {
                ParcelFileDescriptor fd = context.getContentResolver().openFileDescriptor(owned(context, saved), "rw");
                if (fd == null) throw new IOException("Could not open the saved video for writing");
                return new ParcelFileDescriptor.AutoCloseOutputStream(fd);
            }
        };
    }

    private static File directory(Context context) {
        return new File(context.getNoBackupFilesDir(), "video-replacements");
    }

    private static File backup(Context context, DownloadStore.Entry active) {
        return new File(directory(context), active.id + ".bak");
    }

    static Uri install(Context context, DownloadStore.Entry entry, File video, MediaMux.Tracks tracks,
                       boolean export) throws SaveFailure {
        DownloadStore.Entry saved = entry.originalVideo;
        String issue = DownloadRetry.replacementIssue(saved.width, saved.height, !saved.audioMime.isEmpty(),
            tracks.width, tracks.height, !tracks.audioMime.isEmpty(), export);
        if (!issue.isEmpty()) throw new SaveFailure(issue);
        try {
            Uri uri = owned(context, saved);
            if (!SavedMedia.matchesSelected(context, uri, saved.fileName, bytes(saved)))
                throw new IOException("The saved video changed during download");
            File folder = directory(context);
            if (!folder.isDirectory() && !folder.mkdirs() && !folder.isDirectory())
                throw new IOException("Cannot prepare the safety copy");
            VideoFileSwap.install(target(context, saved), video, bytes(saved), backup(context, entry));
            entry.thumbnailPath = DownloadThumbnail.replacement(context, entry.id, video, saved.thumbnailPath);
            return uri;
        } catch (Exception error) { throw new SaveFailure(error); }
    }

    static void finish(Context context, DownloadStore.Entry entry) throws SaveFailure {
        DownloadStore.Entry saved = entry.originalVideo;
        if (!DownloadStore.finishVideo(context, entry, entry))
            throw new SaveFailure(new IOException("Could not commit the video history"));
        backup(context, entry).delete();
        DiagnosticsStore.trace(context, "video.replaced", "job=" + entry.id +
            " previous=" + saved.width + "x" + saved.height + " previousBytes=" + bytes(saved) +
            " current=" + entry.width + "x" + entry.height + " bytes=" + bytes(entry) +
            " previewUpdated=" + !saved.thumbnailPath.equals(entry.thumbnailPath));
        Log.i("MediaDownloader", "Video replaced job=" + entry.id + " verified=true bytes=" + entry.downloadedBytes);
    }

    static boolean restore(Context context, DownloadStore.Entry active, String reason) {
        DownloadStore.Entry original = active.originalVideo;
        File backup = backup(context, active);
        try {
            if (backup.exists())
                VideoFileSwap.restore(target(context, original), backup, bytes(original));
            original.stage = "Saved video kept";
            original.error = reason;
            if (!DownloadStore.finishVideo(context, active, original))
                throw new IOException("Could not restore the video history");
            backup.delete();
            active.state = "original_kept";
            DiagnosticsStore.trace(context, "video.original_kept", "job=" + active.id);
            return true;
        } catch (Exception error) {
            // Leave the snapshot and the private copy together for the next process start.
            DiagnosticsStore.record(context, "video.restore job=" + active.id, error);
            active.state = "recovering";
            active.stage = "Could not restore video. Restart Media Downloader to retry.";
            active.speedBytesPerSecond = 0;
            DownloadStore.save(context, active, true);
            return false;
        }
    }

    static void interrupted(Context context, DownloadStore.Entry active) {
        Context app = context.getApplicationContext();
        new Thread(() -> restore(app, active, "Download again was interrupted"),
            "restore-video-" + active.id).start();
    }

    /** Only on main-process startup, before interrupted jobs are recovered. */
    static void cleanUp(Context context) {
        File[] files = directory(context).listFiles();
        if (files == null) return;
        for (File file : files) {
            String name = file.getName();
            if (name.endsWith(".tmp")) file.delete();
            else if (name.matches("-?[0-9]+\\.bak")) {
                DownloadStore.Entry row = DownloadStore.find(context,
                    Integer.parseInt(name.substring(0, name.length() - 4)));
                if (row != null && row.originalVideo == null) file.delete();
            }
        }
    }
}
