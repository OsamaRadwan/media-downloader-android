package com.codex.mediadownloader;

/** Resolution policy for choosing among source-listed image files. */
final class PhotoQuality {
    private PhotoQuality() { }

    static boolean requiresListedSize(String platform) {
        return "instagram".equals(platform) || "facebook".equals(platform) || "rednote".equals(platform) ||
            PublicSource.platform(platform) != null;
    }

    static boolean better(int width, int height, long bytes,
                          int selectedWidth, int selectedHeight, long selectedBytes) {
        long pixels = (long) width * height;
        long selectedPixels = (long) selectedWidth * selectedHeight;
        return pixels > selectedPixels || (pixels == selectedPixels && bytes > selectedBytes);
    }

    static boolean matchesListed(int width, int height, int listedWidth, int listedHeight) {
        return listedWidth > 0 && listedHeight > 0 && width > 0 && height > 0 &&
            matchesAspect(width, height, listedWidth, listedHeight) &&
            (long) width * height >= (long) listedWidth * listedHeight;
    }

    static boolean matchesAspect(int width, int height, int listedWidth, int listedHeight) {
        if (listedWidth < 1 || listedHeight < 1) return true;
        if (width < 1 || height < 1) return false;
        double listed = (double) listedWidth / listedHeight;
        return Math.abs((double) width / height / listed - 1) <= 0.03 ||
            Math.abs((double) height / width / listed - 1) <= 0.03;
    }
}
