package com.codex.mediadownloader;

/** Reads only MP4 container metadata used to rank a stream before its full transfer. */
final class Mp4HeaderProbe {
    static final class Result {
        final int width;
        final int height;
        final boolean audio;

        Result(int width, int height, boolean audio) {
            this.width = width;
            this.height = height;
            this.audio = audio;
        }
    }

    private Mp4HeaderProbe() { }

    static Result inspectMoov(byte[] box) {
        if (box == null || box.length < 8 || type(box, 4) != fourcc("moov")) return null;
        long size = boxSize(box, 0, box.length);
        return size == box.length ? moov(box, headerSize(box, 0), box.length) : null;
    }

    static Result inspect(byte[] first, byte[] last) {
        if (first == null || first.length < 16 || type(first, 4) != fourcc("ftyp")) return null;
        Result front = topLevel(first);
        if (front != null) return front;
        if (last == null) return null;
        for (int i = 4; i + 8 <= last.length; i++) {
            if (type(last, i) != fourcc("moov")) continue;
            int start = i - 4;
            long size = boxSize(last, start, last.length);
            if (size < 8 || size > last.length - start) continue;
            Result found = moov(last, start + headerSize(last, start), (int) (start + size));
            if (found != null) return found;
        }
        return null;
    }

    private static Result topLevel(byte[] data) {
        for (int at = 0; at + 8 <= data.length;) {
            long size = boxSize(data, at, data.length);
            if (size < 8 || size > data.length - at) return null;
            if (type(data, at + 4) == fourcc("moov"))
                return moov(data, at + headerSize(data, at), (int) (at + size));
            at += (int) size;
        }
        return null;
    }

    private static Result moov(byte[] data, int start, int end) {
        int width = 0, height = 0;
        boolean video = false, audio = false;
        for (int at = start; at + 8 <= end;) {
            long size = boxSize(data, at, end);
            if (size < 8 || size > end - at) return null;
            if (type(data, at + 4) == fourcc("trak")) {
                Track track = track(data, at + headerSize(data, at), (int) (at + size));
                if (track == null) return null;
                if (track.handler == fourcc("vide")) {
                    video = true;
                    width = Math.max(width, track.width);
                    height = Math.max(height, track.height);
                } else if (track.handler == fourcc("soun")) audio = true;
            }
            at += (int) size;
        }
        return video && width > 0 && height > 0 ? new Result(width, height, audio) : null;
    }

    private static Track track(byte[] data, int start, int end) {
        Track result = new Track();
        for (int at = start; at + 8 <= end;) {
            long size = boxSize(data, at, end);
            if (size < 8 || size > end - at) return null;
            int body = at + headerSize(data, at);
            int limit = (int) (at + size);
            int kind = type(data, at + 4);
            if (kind == fourcc("tkhd") && limit - body >= 8) {
                result.width = (int) (uint(data, limit - 8) >>> 16);
                result.height = (int) (uint(data, limit - 4) >>> 16);
            } else if (kind == fourcc("mdia")) {
                for (int child = body; child + 8 <= limit;) {
                    long childSize = boxSize(data, child, limit);
                    if (childSize < 8 || childSize > limit - child) return null;
                    int childBody = child + headerSize(data, child);
                    if (type(data, child + 4) == fourcc("hdlr") &&
                        childSize >= headerSize(data, child) + 12)
                        result.handler = type(data, childBody + 8);
                    child += (int) childSize;
                }
            }
            at += (int) size;
        }
        return result;
    }

    private static final class Track {
        int handler, width, height;
    }

    private static int headerSize(byte[] data, int at) { return uint(data, at) == 1 ? 16 : 8; }

    private static long boxSize(byte[] data, int at, int end) {
        if (at + 8 > end) return -1;
        long size = uint(data, at);
        if (size == 1) {
            if (at + 16 > end) return -1;
            long high = uint(data, at + 8), low = uint(data, at + 12);
            if (high != 0) return -1;
            size = low;
        } else if (size == 0) size = end - at;
        return size >= headerSize(data, at) ? size : -1;
    }

    private static long uint(byte[] data, int at) {
        return ((long) (data[at] & 255) << 24) | ((long) (data[at + 1] & 255) << 16) |
            ((long) (data[at + 2] & 255) << 8) | (data[at + 3] & 255);
    }

    private static int type(byte[] data, int at) { return (int) uint(data, at); }

    private static int fourcc(String value) {
        return value.charAt(0) << 24 | value.charAt(1) << 16 |
            value.charAt(2) << 8 | value.charAt(3);
    }
}
