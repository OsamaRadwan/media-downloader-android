package com.codex.mediadownloader;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.util.Arrays;
import static com.codex.mediadownloader.Mp4PlaybackTiming.*;

public final class Mp4PlaybackTimingTest {
    private static byte[] concat(byte[]... parts) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        for (byte[] part : parts) output.write(part);
        return output.toByteArray();
    }

    private static byte[] movie(int edit, int scale, int samples, int version) throws IOException {
        byte[] header = box("mvhd", new byte[100]);
        writeInt(header, 20, scale);
        writeInt(header, 24, 1952802);
        byte[] handler = box("hdlr", new byte[24]);
        writeInt(handler, 16, 0x76696465);
        byte[] track = box("tkhd", new byte[84]);
        writeInt(track, 28, 1951000);
        byte[] video = box("trak", concat(track, box("mdia", handler)));
        writeInt(handler, 16, 0x736f756e);
        byte[] media = box("mdhd", new byte[24]);
        writeInt(media, 20, 44100);
        byte[] sizes = box("stsz", new byte[12]);
        writeInt(sizes, 16, samples);
        ByteBuffer entries = ByteBuffer.allocate(version == 0 ? 20 : 28).putInt(version << 24).putInt(1);
        if (version == 0) entries.putInt(195117).putInt(edit);
        else entries.putLong(195117).putLong(edit);
        entries.putInt(0x10000);
        byte[] edts = edit == 0 ? new byte[0] : box("edts", box("elst", entries.array()));
        byte[] sound = box("trak", concat(track, edts, box("mdia", concat(media, handler,
            box("minf", box("stbl", sizes))))));
        return concat(box("mdat", new byte[]{11, 12, 13}), box("moov", concat(header, video, sound)));
    }

    public static void main(String[] args) throws Exception {
        File playback = File.createTempFile("verified", ".mp4");
        File output = File.createTempFile("remuxed", ".mp4");
        try {
            byte[] before = movie(0, 10000, 4205, 0);
            for (int version : new int[]{0, 1}) {
                Files.write(playback.toPath(), movie(7106, 1000, 4205, version));
                Files.write(output.toPath(), before);
                Mp4PlaybackTiming.preserve(playback, output);
                byte[] after = readMovie(output);
                Box header = find(after, 8, after.length, "mvhd");
                Box picture = find(after, 8, after.length, "trak");
                Box audio = find(after, picture.end(), after.length, "trak");
                Box audioHeader = find(after, audio.offset + 8, audio.end(), "tkhd");
                Box edits = find(after, audio.offset + 8, audio.end(), "edts");
                Box list = find(after, edits.offset + 8, edits.end(), "elst");
                if (readInt(after, list.offset + 20) != 7106 ||
                    readInt(after, list.offset + 16) != 1951170 ||
                    readInt(after, header.offset + 24) != 1951170 ||
                    readInt(after, audioHeader.offset + 28) != 1951170)
                    throw new AssertionError("changed audio lead-in or duration");
                if (!Arrays.equals(Arrays.copyOf(before, 11), Arrays.copyOf(Files.readAllBytes(output.toPath()), 11)))
                    throw new AssertionError("changed encoded payload");
            }
            Files.write(output.toPath(), before);
            Files.write(playback.toPath(), movie(7106, 1000, 4204, 0));
            try {
                Mp4PlaybackTiming.preserve(playback, output);
                throw new AssertionError("mismatched packet count was accepted");
            } catch (IOException expected) { }
            Files.write(playback.toPath(), movie(0, 1000, 4205, 0));
            Mp4PlaybackTiming.preserve(playback, output);
            if (!Arrays.equals(before, Files.readAllBytes(output.toPath())))
                throw new AssertionError("untimed source changed the muxed output");
            System.out.println("Mp4PlaybackTimingTest passed");
        } finally {
            Files.deleteIfExists(playback.toPath());
            Files.deleteIfExists(output.toPath());
        }
    }
}
