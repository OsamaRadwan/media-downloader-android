package com.codex.mediadownloader;

/** Reads encoded image dimensions from a bounded prefix without decoding pixels. */
final class PhotoHeaderProbe {
    static final class Size {
        final int width, height;
        Size(int width, int height) { this.width = width; this.height = height; }
    }

    private PhotoHeaderProbe() { }

    static Size inspect(byte[] data) {
        if (data.length < 12) return null;
        if (data[0] == 'G' && data[1] == 'I' && data[2] == 'F' && data[3] == '8' &&
            (data[4] == '7' || data[4] == '9') && data[5] == 'a')
            return size((data[6] & 255) | ((data[7] & 255) << 8), (data[8] & 255) | ((data[9] & 255) << 8));
        if (data.length >= 24 && (data[0] & 255) == 0x89 && data[1] == 'P' && data[2] == 'N' && data[3] == 'G')
            return size(u32(data, 16), u32(data, 20));
        if ((data[0] & 255) == 0xff && (data[1] & 255) == 0xd8) {
            int at = 2;
            while (at + 9 < data.length) {
                if ((data[at] & 255) != 0xff) return null;
                int marker = data[at + 1] & 255;
                if (marker == 0xd9 || marker == 0xda) return null;
                int length = ((data[at + 2] & 255) << 8) | (data[at + 3] & 255);
                if (length < 2 || at + 2 + length > data.length) return null;
                if ((marker >= 0xc0 && marker <= 0xc3) || (marker >= 0xc5 && marker <= 0xc7) ||
                    (marker >= 0xc9 && marker <= 0xcb) || (marker >= 0xcd && marker <= 0xcf))
                    return size(((data[at + 7] & 255) << 8) | (data[at + 8] & 255),
                        ((data[at + 5] & 255) << 8) | (data[at + 6] & 255));
                at += 2 + length;
            }
        }
        if (data.length >= 30 && data[0] == 'R' && data[1] == 'I' && data[2] == 'F' && data[3] == 'F' &&
            data[8] == 'W' && data[9] == 'E' && data[10] == 'B' && data[11] == 'P') {
            if (data[12] == 'V' && data[13] == 'P' && data[14] == '8' && data[15] == 'X')
                return size(u24le(data, 24) + 1, u24le(data, 27) + 1);
            if (data[12] == 'V' && data[13] == 'P' && data[14] == '8' && data[15] == 'L')
                return size(1 + ((data[21] & 255) | ((data[22] & 63) << 8)),
                    1 + (((data[22] & 192) >> 6) | ((data[23] & 255) << 2) |
                    ((data[24] & 15) << 10)));
            if (data.length >= 30 && data[12] == 'V' && data[13] == 'P' &&
                data[14] == '8' && data[15] == ' ')
                return size((data[26] & 255) | ((data[27] & 63) << 8),
                    (data[28] & 255) | ((data[29] & 63) << 8));
        }
        // HEIC's primary image can be difficult to identify from a prefix alone;
        // only trust an ispe when exactly one size is present in the bounded data.
        if (data[4] == 'f' && data[5] == 't' && data[6] == 'y' && data[7] == 'p') {
            Size found = null;
            for (int at = 4; at + 16 <= data.length; at++) {
                if (data[at] != 'i' || data[at + 1] != 's' || data[at + 2] != 'p' || data[at + 3] != 'e') continue;
                Size next = size(u32(data, at + 8), u32(data, at + 12));
                if (next == null) continue;
                if (found != null && (found.width != next.width || found.height != next.height)) return null;
                found = next;
            }
            return found;
        }
        return null;
    }

    private static Size size(long width, long height) {
        return width > 0 && height > 0 && width <= 30000 && height <= 30000 ?
            new Size((int) width, (int) height) : null;
    }
    private static long u32(byte[] data, int at) {
        return ((long) (data[at] & 255) << 24) | ((long) (data[at + 1] & 255) << 16) |
            ((long) (data[at + 2] & 255) << 8) | (data[at + 3] & 255);
    }
    private static int u24le(byte[] data, int at) {
        return (data[at] & 255) | ((data[at + 1] & 255) << 8) | ((data[at + 2] & 255) << 16);
    }
}
