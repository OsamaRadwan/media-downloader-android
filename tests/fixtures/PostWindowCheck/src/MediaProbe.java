package com.codex.mediadownloader;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.CookieManager;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Android storage and extractor check. Only the network and resolved album listing are fixtures. */
public final class MediaProbe extends Instrumentation {
    private Context context;
    private final List<Uri> created = new ArrayList<>();
    private final List<Integer> attempts = new ArrayList<>();
    private final DownloadStore.Entry entry = new DownloadStore.Entry(6979);

    @Override public void onCreate(Bundle args) { super.onCreate(args); start(); }

    @Override public void onStart() {
        Bundle report = new Bundle();
        int result = Activity.RESULT_CANCELED;
        context = getTargetContext();
        try {
            require("com.codex.postcheck".equals(context.getPackageName()), "Only the standalone test app");
            runProbe(report);
            result = Activity.RESULT_OK;
        } catch (Throwable t) {
            report.putString("error", android.util.Log.getStackTraceString(t));
        } finally {
            // Only delete exact MediaStore URIs allocated by this test run.
            for (Uri uri : created) context.getContentResolver().delete(uri, null, null);
            finish(result, report);
        }
    }

    private void runProbe(Bundle report) throws Exception {
        Uri photo = reserve("TestSource" + System.nanoTime() + ".png", "image/png");
        try (OutputStream output = context.getContentResolver().openOutputStream(photo)) {
            Bitmap sample = Bitmap.createBitmap(327, 245, Bitmap.Config.ARGB_8888);
            sample.eraseColor(0xff7a3561);
            require(sample.compress(Bitmap.CompressFormat.PNG, 100, output), "Write PNG");
            sample.recycle();
        }
        publish(photo);
        entry.shareUrl = photo.toString();
        entry.sourcePackage = context.getPackageManager().resolveContentProvider(photo.getAuthority(), 0).packageName;
        context.grantUriPermission(context.getPackageName(), photo, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        require(SharedImageAccess.allowed(context, entry.sourcePackage, photo), "Image grant");
        require(!SharedImageAccess.allowed(context, "invalid.owner", photo), "Owner guard");
        StreamResolver.PhotoCandidate image = SharedImageAccess.resolve(context, entry).photos.get(0);
        StreamResolver.Result album = new StreamResolver.Result("TestAlbum", "", "p" + System.nanoTime(),
            "", "", PostText.from("", "", Collections.emptyList()), 0L, Collections.emptyList(),
            Collections.singletonList(image), new CookieManager(), SharedImageAccess.PLATFORM,
            Arrays.asList(StreamResolver.AlbumItem.photo(image, "first"), video(2, false), video(3, true)));
        AlbumTransfer.Progress progress = (state, index, count, durable) -> { };
        AlbumTransfer.Summary first = AlbumTransfer.download(context, album, entry, progress, this::copyMovie);
        DownloadStore.Entry.Photo firstImage = entry.photos.get(0);
        if (!firstImage.savedUri.isEmpty()) created.add(Uri.parse(firstImage.savedUri));
        require(first.complete == 2 && first.failed == 1 &&
            entry.photos.get(1).savedUri.isEmpty() && !entry.photos.get(2).savedUri.isEmpty(),
            "Only the injected interruption should fail: " + firstImage.error + " / " +
                entry.photos.get(1).error + " / " + entry.photos.get(2).error);
        require(!SavedMedia.complete(context, entry), "Partial album must not be marked complete");
        String still = firstImage.savedUri;
        String quiet = entry.photos.get(2).savedUri;
        AlbumTransfer.Summary retry = AlbumTransfer.download(context, album, entry, progress, this::copyMovie);
        require(retry.complete == 3 && retry.failed == 0 && attempts.equals(Arrays.asList(2, 3, 2)),
            "Retry only the interrupted item");
        require(still.equals(firstImage.savedUri) && quiet.equals(entry.photos.get(2).savedUri),
            "Retain successful items");
        require(SavedMedia.complete(context, entry), "All three filenames and lengths must match");
        try (InputStream in = context.getContentResolver().openInputStream(Uri.parse(still))) {
            Bitmap saved = BitmapFactory.decodeStream(in);
            require(saved.getWidth() == 327 && saved.getHeight() == 245 &&
                saved.getPixel(4, 4) == 0xff7a3561, "Wrong image");
            saved.recycle();
        }
        require(firstImage.fileName.endsWith("_photo_001-of-003.png"), "Photo position");
        for (int i = 2; i <= 3; i++) {
            DownloadStore.Entry.Photo movie = entry.photos.get(i - 1);
            require(movie.fileName.endsWith("_video_00" + i + "-of-003.mp4"), "Movie position");
            File saved = new File(context.getCacheDir(), "verify" + i + ".mp4");
            try {
                try (InputStream in = context.getContentResolver().openInputStream(Uri.parse(movie.savedUri));
                     OutputStream out = new FileOutputStream(saved)) { copy(in, out); }
                MediaMux.Tracks tracks = MediaMux.inspectMuxedCompleteAudio(saved, i == 3);
                require(tracks.width == (i == 2 ? 128 : 192) && tracks.durationMs > 0, "Wrong movie");
                require(tracks.audioMime.isEmpty() == (i == 3), "Wrong audio");
                if (i == 3) {
                    boolean missing = false;
                    try { MediaMux.inspectMuxedCompleteAudio(saved, false); }
                    catch (Exception rejected) { missing = rejected.getMessage().contains("no audio"); }
                    require(missing, "No silent movie unless the source declares silence");
                }
                report.putString("movie" + i, tracks.width + "x" + tracks.height +
                    " " + tracks.videoMime + " " + (i == 3 ? "source-silent" : tracks.audioMime));
            } finally { saved.delete(); }
        }
        album.albumItems.set(1, video(2, true));
        boolean changed = false;
        try { AlbumTransfer.download(context, album, entry, progress, this::copyMovie); }
        catch (Exception mismatch) { changed = mismatch.getMessage().contains("changed"); }
        require(changed && attempts.size() == 3, "Replaced album child");
        report.putString("result", "passed PNG + muxed + source-silent, retry=2, changed child rejected");
    }

    private static StreamResolver.AlbumItem video(int index, boolean silent) {
        return StreamResolver.AlbumItem.video(index, Collections.singletonList(
            new StreamResolver.Candidate("https://fixture.invalid/" + index, silent ? 192 : 128,
                silent ? 144 : 96, 0, "fixture", silent)), silent ? "quiet" : "music");
    }

    private AlbumTransfer.VideoFile copyMovie(StreamResolver.AlbumItem item, String name, long savedBytes)
            throws Exception {
        attempts.add(item.index);
        if (attempts.size() == 1) throw new java.io.IOException("Injected interruption");
        boolean silent = item.video.get(0).sourceSilent;
        int resource = context.getResources().getIdentifier(silent ? "probe_192_silent" : "probe_128_audio",
            "raw", context.getPackageName());
        File temporary = new File(context.getCacheDir(), "probeMovie.mp4");
        try {
            try (InputStream in = context.getResources().openRawResource(resource);
                 OutputStream out = new FileOutputStream(temporary)) { copy(in, out); }
            MediaMux.Tracks tracks = MediaMux.inspectMuxedCompleteAudio(temporary, silent);
            Uri uri = reserve(name, "video/mp4");
            try (InputStream in = new java.io.FileInputStream(temporary);
                 OutputStream out = context.getContentResolver().openOutputStream(uri)) { copy(in, out); }
            publish(uri);
            return new AlbumTransfer.VideoFile(uri, name, "", temporary.length(), tracks);
        } finally { temporary.delete(); }
    }

    private Uri reserve(String name, String mime) throws Exception {
        Uri uri = SavedMedia.reserve(context, name, mime);
        created.add(uri);
        return uri;
    }

    private void publish(Uri uri) {
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.IS_PENDING, 0);
        require(context.getContentResolver().update(uri, values, null, null) == 1, "Publish");
    }

    private static void copy(InputStream in, OutputStream out) throws Exception {
        byte[] data = new byte[8192];
        int size;
        while ((size = in.read(data)) != -1) out.write(data, 0, size);
    }

    private static void require(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }
}
