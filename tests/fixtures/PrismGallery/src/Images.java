package org.example.prismgallery;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.util.Log;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;

/** Offline media with independently checkable dimensions and two color regions per item. */
public final class Images extends ContentProvider {
    static volatile int pauseItem;
    static Uri uri(int item) { return Uri.parse("content://org.example.prismgallery.images/images/" + item); }
    static File file(Context context, int item) {
        return new File(context.getFilesDir(), "art-" + item + ".png");
    }

    static Bitmap create(Context context, int item) {
        if (item <= 0 || item > 60000) throw new IllegalArgumentException("Item out of range");
        int w = 640 + item % 149, h = 704 + item % 109;
        Bitmap art = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(art);
        int rgb = (item * 0x438a1d + 0x24547b) & 0xffffff;
        canvas.drawColor(0xff000000 | rgb);
        Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        ink.setColor(0xff000000 | (rgb ^ 0xffffff));
        canvas.drawCircle(w / 2, h / 2, w / 3, ink);
        ink.setColor(Color.WHITE);
        ink.setTextSize(45);
        ink.setTextAlign(Paint.Align.CENTER);
        canvas.drawText("Prism " + item, w / 2, h - 34, ink);
        try (FileOutputStream out = new FileOutputStream(file(context, item))) {
            if (!art.compress(Bitmap.CompressFormat.PNG, 100, out)) throw new FileNotFoundException();
        } catch (Exception failed) { throw new IllegalStateException(failed); }
        return art;
    }

    @Override public boolean onCreate() { return true; }
    @Override public String getType(Uri uri) { return "image/png"; }
    @Override public ParcelFileDescriptor openFile(Uri source, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new FileNotFoundException();
        int item;
        try { item = Integer.parseInt(source.getLastPathSegment()); }
        catch (Exception invalid) { throw new FileNotFoundException(); }
        if (item < 1 || item > 60000 || !uri(item).equals(source)) throw new FileNotFoundException();
        Log.i("Prism", "open item=" + item + " uid=" + android.os.Binder.getCallingUid());
        if (item == pauseItem) return pauseMidway(item);
        return ParcelFileDescriptor.open(file(getContext(), item), ParcelFileDescriptor.MODE_READ_ONLY);
    }
    /** Deliberate break point for the process-death test on an isolated emulator. */
    private ParcelFileDescriptor pauseMidway(int item) throws FileNotFoundException {
        try {
            ParcelFileDescriptor[] pipe = ParcelFileDescriptor.createPipe();
            new Thread(() -> {
                try (java.io.InputStream in = new java.io.FileInputStream(file(getContext(), item));
                     java.io.OutputStream out = new ParcelFileDescriptor.AutoCloseOutputStream(pipe[1])) {
                    byte[] data = new byte[4096];
                    int length = in.read(data);
                    out.write(data, 0, length);
                    out.flush();
                    Log.i("Prism", "midstream item=" + item + " bytes=" + length);
                    for (int i = 0; i < 150 && item == pauseItem; ++i) Thread.sleep(100);
                    while ((length = in.read(data)) != -1) out.write(data, 0, length);
                } catch (Exception stopped) {
                    Log.i("Prism", "pipe closed item=" + item);
                }
            }, "fixture-transfer").start();
            return pipe[0];
        } catch (java.io.IOException failure) { throw new FileNotFoundException(); }
    }

    @Override public Cursor query(Uri uri, String[] columns, String where, String[] args, String sort) { return null; }
    @Override public Uri insert(Uri uri, ContentValues value) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String s, String[] args) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues v, String s, String[] a) { throw new UnsupportedOperationException(); }
}
