package com.codex.mediadownloader;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Random;

public final class VideoFileSwapTest {
    private static final class DeviceFile implements VideoFileSwap.Target {
        final File file;
        boolean interruptWrite, corruptWrite;
        int writes;
        DeviceFile(File file) { this.file = file; }

        @Override public InputStream read() throws IOException {
            return new FileInputStream(file);
        }

        @Override public FileOutputStream openWithoutTruncating() throws IOException {
            writes++;
            RandomAccessFile opened = new RandomAccessFile(file, "rw");
            return new FileOutputStream(opened.getFD()) {
                @Override public void write(byte[] buffer, int offset, int size) throws IOException {
                    if (interruptWrite) {
                        super.write(buffer, offset, size / 2);
                        throw new IOException("simulated write interruption");
                    }
                    if (corruptWrite) buffer[offset] ^= 1;
                    super.write(buffer, offset, size);
                    if (corruptWrite) buffer[offset] ^= 1;
                }
                @Override public void close() throws IOException {
                    try { super.close(); } finally { opened.close(); }
                }
            };
        }
    }

    private interface Operation { void run() throws IOException; }

    private static void mustFail(Operation operation) throws IOException {
        try { operation.run(); }
        catch (IOException expected) { return; }
        throw new AssertionError("expected replacement to stop");
    }

    private static void same(File file, byte[] bytes) throws IOException {
        if (!Arrays.equals(Files.readAllBytes(file.toPath()), bytes))
            throw new AssertionError("wrong saved bytes for " + file.getName());
    }

    public static void main(String[] args) throws Exception {
        File dir = Files.createTempDirectory("video-replacement").toFile();
        File original = new File(dir, "saved.mp4");
        File download = new File(dir, "candidate.mp4");
        File backup = new File(dir, "original.bak");
        Random random = new Random(20261227L);
        try {
            byte[] old = new byte[180113];
            random.nextBytes(old);
            Files.write(original.toPath(), old);
            for (int size : new int[]{77117, old.length, 235179}) {
                byte[] fresh = new byte[size];
                random.nextBytes(fresh);
                Files.write(download.toPath(), fresh);
                DeviceFile device = new DeviceFile(original);
                VideoFileSwap.install(device, download, old.length, backup);
                same(original, fresh);
                same(backup, old);
                // A new instance simulates restart after replacement but before the history commit.
                VideoFileSwap.restore(new DeviceFile(original), backup, old.length);
                same(original, old);
                Files.delete(backup.toPath());
            }
            DeviceFile device = new DeviceFile(original);
            mustFail(() -> VideoFileSwap.install(device, download, old.length + 1, backup));
            if (device.writes != 0 || backup.exists()) throw new AssertionError("changed target was overwritten");
            same(original, old);
            for (boolean corrupt : new boolean[]{false, true}) {
                DeviceFile broken = new DeviceFile(original);
                broken.interruptWrite = !corrupt;
                broken.corruptWrite = corrupt;
                mustFail(() -> VideoFileSwap.install(broken, download, old.length, backup));
                same(backup, old);
                mustFail(() -> VideoFileSwap.install(device, download, old.length, backup));
                VideoFileSwap.restore(new DeviceFile(original), backup, old.length);
                same(original, old);
                Files.delete(backup.toPath());
            }
            Files.write(download.toPath(), new byte[0]);
            mustFail(() -> VideoFileSwap.install(device, download, old.length, backup));
            same(original, old);
            if (dir.list().length != 2) throw new AssertionError("unexpected temporary files");
            System.out.println("VideoFileSwapTest passed");
        } finally {
            for (File file : dir.listFiles()) Files.delete(file.toPath());
            Files.delete(dir.toPath());
        }
    }
}
