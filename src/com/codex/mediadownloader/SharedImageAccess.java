package com.codex.mediadownloader;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ProviderInfo;
import android.net.Uri;
import android.os.Process;
import android.graphics.BitmapFactory;
import java.io.File;
import java.io.InputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Collections;

/** Only URIs handed over by the chosen source as an Android item with read access. */
final class SharedImageAccess {
    static final String PLATFORM = "shared_image";
    private SharedImageAccess() { }

    static StreamResolver.Result resolve(Context context, DownloadStore.Entry entry) throws Exception {
        Uri source = Uri.parse(entry.shareUrl);
        if (!allowed(context, entry.sourcePackage, source))
            throw new IOException("Share the original image again to restore read access");
        String type = context.getContentResolver().getType(source);
        if (type == null || !type.startsWith("image/")) throw new IOException("Shared item is not an image");
        // Never put a provider URI or a possibly sensitive path in the file name.
        String id = "img" + java.util.UUID.nameUUIDFromBytes(entry.shareUrl.getBytes(
            java.nio.charset.StandardCharsets.UTF_8)).toString().replace("-", "");
        StreamResolver.PhotoCandidate photo = new StreamResolver.PhotoCandidate(1, 0, 0,
            Collections.singletonList(entry.shareUrl), id);
        return new StreamResolver.Result(entry.sourcePackage, "", id, "", "",
            PostText.from("", "", Collections.emptyList()), 0L, Collections.emptyList(),
            Collections.singletonList(photo), new java.net.CookieManager(), PLATFORM);
    }

    static AlbumTransfer.Selection read(Context context, DownloadStore.Entry entry, File destination,
                                       AlbumTransfer.Progress progress) throws Exception {
        Uri source = Uri.parse(entry.shareUrl);
        if (!allowed(context, entry.sourcePackage, source)) throw new IOException("Read access expired");
        try (InputStream input = context.getContentResolver().openInputStream(source);
             FileOutputStream output = new FileOutputStream(destination)) {
            if (input == null) throw new IOException("Image unavailable");
            byte[] buffer = new byte[65536];
            long total = 0, last = android.os.SystemClock.elapsedRealtime();
            int length;
            while ((length = input.read(buffer)) != -1) {
                total += length;
                if (total > 128L * 1024 * 1024) throw new IOException("Image exceeds transfer limit");
                output.write(buffer, 0, length);
                long now = android.os.SystemClock.elapsedRealtime();
                if (now - last >= 400) {
                    entry.speedBytesPerSecond = (total - entry.downloadedBytes) * 1000 / (now - last);
                    entry.downloadedBytes = total;
                    progress.changed(entry, 1, 1, false);
                    last = now;
                }
            }
        } catch (IOException | SecurityException error) {
            throw new IOException("Shared image could not be read. Share it again.");
        }
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(destination.getAbsolutePath(), bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0 || bounds.outMimeType == null)
            throw new IOException("Invalid image data");
        String mime = bounds.outMimeType;
        String ext = "image/png".equals(mime) ? "png" : "image/jpeg".equals(mime) ? "jpg" :
            "image/webp".equals(mime) ? "webp" : "image/heif".equals(mime) ||
            "image/heic".equals(mime) ? "heic" : "";
        if (ext.isEmpty()) throw new IOException("Unsupported image format");
        BitmapFactory.Options sample = new BitmapFactory.Options();
        sample.inSampleSize = 1;
        while (Math.max(bounds.outWidth, bounds.outHeight) / sample.inSampleSize > 1024)
            sample.inSampleSize *= 2;
        android.graphics.Bitmap test = BitmapFactory.decodeFile(destination.getAbsolutePath(), sample);
        if (test == null) throw new IOException("Invalid image");
        test.recycle();
        return new AlbumTransfer.Selection(
            new AlbumTransfer.PhotoFile(mime, ext, bounds.outWidth, bounds.outHeight), destination);
    }
    static boolean allowed(Context context, String app, Uri uri) {
        if (app == null || app.isEmpty() || uri == null ||
            MediaLinks.sharedImageKey(uri.toString()) == null) return false;
        ProviderInfo info = context.getPackageManager().resolveContentProvider(uri.getAuthority(), 0);
        return info != null && app.equals(info.packageName) && !app.equals(context.getPackageName()) &&
            context.checkUriPermission(uri, Process.myPid(), Process.myUid(),
                Intent.FLAG_GRANT_READ_URI_PERMISSION) == PackageManager.PERMISSION_GRANTED;
    }
}
