package com.codex.mediadownloader;

import java.net.URI;
import java.util.Locale;

/** Builds original CDN URLs from safe asset IDs supplied by the exact public post. */
final class RedNotePhotoPath {
    private static final String HOST = "https://sns-img-hw.xhscdn.com/";

    private RedNotePhotoPath() { }

    static boolean valid(String fileId) {
        if (fileId == null || fileId.length() < 20 || fileId.length() > 220) return false;
        // The exact post supplies the asset ID. Accept new CDN namespaces without
        // embedding a list of current names, but never allow URL syntax or traversal.
        return fileId.matches("[A-Za-z0-9_-]{20,100}") ||
            fileId.matches("(?:[A-Za-z0-9_-]{1,64}/){1,3}[A-Za-z0-9_-]{20,100}");
    }

    static String originalUrl(String fileId) {
        return valid(fileId) ? HOST + fileId : "";
    }

    /** Reuse a public CDN host only when it serves the same validated asset path. */
    static String originalUrl(String fileId, String observedUrl) {
        if (!valid(fileId) || !PublicMediaUrls.safeUrl(observedUrl)) return "";
        try {
            URI uri = new URI(observedUrl);
            return ("/" + fileId).equals(uri.getRawPath()) ?
                "https://" + uri.getHost().toLowerCase(Locale.ROOT) + "/" + fileId : "";
        } catch (Exception ignored) { return ""; }
    }
}
