package com.codex.mediadownloader;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** Commit one already verified video to a seekable, non-truncating destination.
 * The backup remains available until the corresponding history commit succeeds. */
final class VideoFileSwap {
    interface Target {
        InputStream read() throws IOException;
        FileOutputStream openWithoutTruncating() throws IOException;
    }

    private VideoFileSwap() { }

    static void install(Target target, File replacement, long originalBytes, File backup) throws IOException {
        if (originalBytes <= 0 || replacement.length() <= 0 || backup.exists())
            throw new IOException("Video replacement is not ready");
        File temp = new File(backup.getPath() + ".tmp");
        try {
            try (InputStream in = target.read(); FileOutputStream out = new FileOutputStream(temp)) {
                if (copy(in, out, null) != originalBytes)
                    throw new IOException("The original video has changed");
            }
            // Only a complete and synced backup permits writes to the public file.
            Files.move(temp.toPath(), backup.toPath(), StandardCopyOption.ATOMIC_MOVE);
        } finally {
            temp.delete();
        }
        writeAndVerify(target, replacement);
    }

    static void restore(Target target, File backup, long originalBytes) throws IOException {
        if (originalBytes <= 0 || backup.length() != originalBytes)
            throw new IOException("The video backup is incomplete");
        writeAndVerify(target, backup);
    }

    private static void writeAndVerify(Target target, File source) throws IOException {
        long length = source.length();
        MessageDigest expected = digest();
        try (FileInputStream in = new FileInputStream(source);
             FileOutputStream out = target.openWithoutTruncating()) {
            if (copy(in, out, expected) != length)
                throw new IOException("The video file changed during the copy");
        }
        MessageDigest actual = digest();
        try (InputStream in = target.read()) {
            if (copy(in, null, actual) != length || !MessageDigest.isEqual(expected.digest(), actual.digest()))
                throw new IOException("Could not verify the saved video");
        }
    }

    private static long copy(InputStream in, FileOutputStream out, MessageDigest hash) throws IOException {
        byte[] buffer = new byte[65536];
        long total = 0;
        if (out != null) out.getChannel().position(0);
        for (int count; (count = in.read(buffer)) != -1; ) {
            if (out != null) out.write(buffer, 0, count);
            if (hash != null) hash.update(buffer, 0, count);
            total += count;
        }
        if (out != null) {
            // A shorter replacement must not leave part of the old MP4 at the end.
            out.getChannel().truncate(total);
            out.getFD().sync();
        }
        return total;
    }

    private static MessageDigest digest() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException unavailable) { throw new AssertionError(unavailable); }
    }
}
