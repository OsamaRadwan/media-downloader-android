package com.codex.mediadownloader;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;

/** Preserve AAC priming when remuxing an existing playback track. Packet timestamps
 * alone omit the initial trim that the original MP4 expresses through an edit list. */
final class Mp4PlaybackTiming {
    private Mp4PlaybackTiming() { }

    static void preserve(File playback, File joined) throws IOException {
        byte[] source = readMovie(playback);
        Box audio = track(source, "soun");
        Box edits = find(source, audio.offset + 8, audio.end(), "edts");
        if (edits == null) return;
        Box list = child(source, edits, "elst", 28);
        int version = source[list.offset + 8];
        if (version < 0 || version > 1 || list.size < (version == 1 ? 36 : 28) ||
                readInt(source, list.offset + 12) != 1)
            throw new IOException("Unsupported playback audio timeline");
        ByteBuffer data = ByteBuffer.wrap(source);
        data.position(list.offset + 16);
        long duration = version == 1 ? data.getLong() : Integer.toUnsignedLong(data.getInt());
        long trim = version == 1 ? data.getLong() : data.getInt();
        if (data.getInt() != 0x10000 || duration <= 0 || duration > 0xffffffffL || trim < 0)
            throw new IOException("Invalid playback audio edit");
        if (trim == 0) return;
        int movieScale = timeScale(source, child(source, null, "mvhd", 28));
        int audioScale = mediaScale(source, audio);
        int packets = samples(source, audio);
        if (packets <= 0 || trim > audioScale) throw new IOException("Unsupported audio lead-in");
        changeMovie(joined, movie -> {
            Box header = child(movie, null, "mvhd", 28);
            Box sound = track(movie, "soun");
            Box visual = track(movie, "vide");
            if (mediaScale(movie, sound) != audioScale || samples(movie, sound) != packets)
                throw new IOException("Combined audio no longer matches the source packets");
            // Segment duration uses the movie clock, media start uses the AAC clock.
            long ticks = (duration * timeScale(movie, header) + movieScale / 2) / movieScale;
            if (ticks <= 0 || ticks > 0xffffffffL) throw new IOException("Unsupported audio duration");
            Box audioHeader = child(movie, sound, "tkhd", 32);
            Box videoHeader = child(movie, visual, "tkhd", 32);
            long videoTicks = duration(movie, videoHeader, true, -1);
            duration(movie, header, false, Math.max(videoTicks, ticks));
            duration(movie, audioHeader, true, ticks);
            byte[] edit = ByteBuffer.allocate(20).putInt(0).putInt(1).putInt((int) ticks)
                .putInt((int) trim).putInt(0x10000).array();
            byte[] updated = Arrays.copyOfRange(movie, sound.offset, sound.end());
            Box existing = find(updated, 8, updated.length, "edts");
            if (existing == null) existing = new Box(audioHeader.end() - sound.offset, 0);
            updated = replace(updated, existing, box("edts", box("elst", edit)));
            return replace(movie, sound, updated);
        });
    }

    private static Box track(byte[] movie, String type) throws IOException {
        Box match = null;
        for (int pos = 8; pos < movie.length; ) {
            Box next = find(movie, pos, movie.length, "trak");
            if (next == null) break;
            Box mdia = child(movie, next, "mdia", 8);
            Box handler = child(movie, mdia, "hdlr", 20);
            if (readInt(movie, handler.offset + 16) == ("soun".equals(type) ? 0x736f756e : 0x76696465)) {
                if (match != null) throw new IOException("Ambiguous playback tracks");
                match = next;
            }
            pos = next.end();
        }
        if (match == null) throw new IOException("Playback track missing");
        return match;
    }

    private static Box child(byte[] source, Box parent, String name, int min) throws IOException {
        Box box = find(source, parent == null ? 8 : parent.offset + 8,
            parent == null ? source.length : parent.end(), name);
        if (box == null || box.size < min) throw new IOException("Missing or short MP4 " + name);
        return box;
    }

    private static int samples(byte[] movie, Box track) throws IOException {
        Box media = child(movie, track, "mdia", 8);
        Box info = child(movie, media, "minf", 8);
        Box table = child(movie, info, "stbl", 8);
        return readInt(movie, child(movie, table, "stsz", 20).offset + 16);
    }

    private static int mediaScale(byte[] movie, Box track) throws IOException {
        return timeScale(movie, child(movie, child(movie, track, "mdia", 8), "mdhd", 28));
    }

    private static int timeScale(byte[] movie, Box header) throws IOException {
        int version = movie[header.offset + 8];
        if (version < 0 || version > 1 || version == 1 && header.size < 40)
            throw new IOException("Unsupported MP4 clock version");
        int scale = readInt(movie, header.offset + (version == 1 ? 28 : 20));
        if (scale <= 0) throw new IOException("Invalid MP4 timescale");
        return scale;
    }

    private static long duration(byte[] movie, Box header, boolean track, long value) throws IOException {
        int version = movie[header.offset + 8];
        int offset = header.offset + (track ? 28 : 24) + (version == 1 ? 8 : 0);
        if (version < 0 || version > 1 || offset + (version == 1 ? 8 : 4) > header.end())
            throw new IOException("Invalid MP4 duration field");
        ByteBuffer buffer = ByteBuffer.wrap(movie);
        if (value >= 0) {
            if (version == 1) buffer.putLong(offset, value);
            else if (value <= 0xffffffffL) buffer.putInt(offset, (int) value);
            else throw new IOException("MP4 duration too long");
        }
        return version == 1 ? buffer.getLong(offset) : Integer.toUnsignedLong(buffer.getInt(offset));
    }

    private static final int MAX_MOOV_BYTES = 32 * 1024 * 1024;

    private interface MovieChange { byte[] apply(byte[] moov) throws IOException; }

    // Edit only an unpublished muxer output. Never move the media samples.
    private static void changeMovie(File file, MovieChange change) throws IOException {
        byte[] updated = change.apply(readMovie(file));
        if (updated.length > MAX_MOOV_BYTES) throw new IOException("MP4 timeline too large");
        try (RandomAccessFile media = new RandomAccessFile(file, "rw")) {
            long pos = 0, length = media.length();
            for (int count = 0; pos < length && count < 256; count++) {
                TopBox top = readTopBox(media, pos, length);
                if ("moov".equals(top.type)) {
                    if (pos + top.size == length) {
                        media.seek(pos);
                        media.write(updated);
                        media.setLength(pos + updated.length);
                    } else {
                        media.seek(length);
                        media.write(updated);
                        media.seek(pos + 4);
                        media.writeInt(0x66726565); // free
                    }
                    return;
                }
                pos += top.size;
            }
            throw new IOException("Missing MP4 movie header");
        }
    }

    static byte[] readMovie(File file) throws IOException {
        try (RandomAccessFile media = new RandomAccessFile(file, "r")) {
            long position = 0;
            for (int i = 0; i < 256 && position < media.length(); i++) {
                TopBox top = readTopBox(media, position, media.length());
                if ("moov".equals(top.type)) {
                    if (top.size > MAX_MOOV_BYTES) throw new IOException("MP4 movie box too large");
                    byte[] payload = new byte[(int) top.size - top.header];
                    media.seek(position + top.header);
                    media.readFully(payload);
                    return box("moov", payload);
                }
                position += top.size;
            }
            throw new IOException("MP4 movie box missing");
        }
    }

    private static byte[] replace(byte[] parent, Box old, byte[] replacement) throws IOException {
        long length = (long) parent.length - old.size + replacement.length;
        if (length > Integer.MAX_VALUE || old.offset < 8 || old.end() > parent.length)
            throw new IOException("MP4 metadata box too large");
        byte[] result = new byte[(int) length];
        System.arraycopy(parent, 0, result, 0, old.offset);
        System.arraycopy(replacement, 0, result, old.offset, replacement.length);
        System.arraycopy(parent, old.end(), result, old.offset + replacement.length, parent.length - old.end());
        writeInt(result, 0, result.length);
        return result;
    }

    static byte[] box(String type, byte[] payload) throws IOException {
        if (payload.length > Integer.MAX_VALUE - 8) throw new IOException("MP4 metadata too large");
        byte[] result = new byte[payload.length + 8];
        writeInt(result, 0, result.length);
        System.arraycopy(typeBytes(type), 0, result, 4, 4);
        System.arraycopy(payload, 0, result, 8, payload.length);
        return result;
    }

    private static byte[] typeBytes(String type) throws IOException {
        byte[] bytes = type.getBytes(StandardCharsets.ISO_8859_1);
        if (bytes.length != 4) throw new IOException("Invalid MP4 box type");
        return bytes;
    }

    private static TopBox readTopBox(RandomAccessFile media, long position, long length)
        throws IOException {
        if (length - position < 8) throw new IOException("Incomplete MP4 box");
        media.seek(position);
        long size = Integer.toUnsignedLong(media.readInt());
        byte[] typeBytes = new byte[4];
        media.readFully(typeBytes);
        int header = 8;
        boolean openEnded = size == 0;
        if (size == 1) {
            if (length - position < 16) throw new IOException("Incomplete extended MP4 box");
            size = media.readLong();
            header = 16;
        } else if (openEnded) size = length - position;
        if (size < header || size > length - position)
            throw new IOException("Unsupported MP4 box size");
        return new TopBox(new String(typeBytes, StandardCharsets.ISO_8859_1), size,
            header, openEnded);
    }

    static Box find(byte[] source, int start, int end, String type) throws IOException {
        byte[] wanted = typeBytes(type);
        for (int position = start; position + 8 <= end;) {
            long size = Integer.toUnsignedLong(readInt(source, position));
            if (size < 8 || size > end - position) throw new IOException("Invalid MP4 metadata box");
            if (source[position + 4] == wanted[0] && source[position + 5] == wanted[1] &&
                source[position + 6] == wanted[2] && source[position + 7] == wanted[3])
                return new Box(position, (int) size);
            position += (int) size;
        }
        return null;
    }

    static int readInt(byte[] source, int offset) {
        return (source[offset] & 0xff) << 24 | (source[offset + 1] & 0xff) << 16 |
            (source[offset + 2] & 0xff) << 8 | source[offset + 3] & 0xff;
    }

    static void writeInt(byte[] target, int offset, int value) {
        target[offset] = (byte) (value >>> 24);
        target[offset + 1] = (byte) (value >>> 16);
        target[offset + 2] = (byte) (value >>> 8);
        target[offset + 3] = (byte) value;
    }

    static final class Box {
        final int offset;
        final int size;
        Box(int offset, int size) { this.offset = offset; this.size = size; }
        int end() { return offset + size; }
    }

    private static final class TopBox {
        final String type;
        final long size;
        final int header;
        final boolean openEnded;
        TopBox(String type, long size, int header, boolean openEnded) {
            this.type = type;
            this.size = size;
            this.header = header;
            this.openEnded = openEnded;
        }
    }
}
