package com.codex.mediadownloader;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.regex.Pattern;

/** Original AT Protocol blobs use a raw CIDv1 with a SHA-256 digest. */
final class BlueskyBlob {
    private static final String ENDPOINT = "/xrpc/com.atproto.sync.getBlob";
    private static final String ALPHABET = "abcdefghijklmnopqrstuvwxyz234567";
    private static final Pattern CID = Pattern.compile("bafkrei[a-z2-7]{52}");
    private static final Pattern STORAGE = Pattern.compile(
        "[a-z0-9-]{1,46}-bsky-network-public\\.[a-f0-9]{32}\\.r2\\.cloudflarestorage\\.com");

    private BlueskyBlob() { }

    static String url(String did, String cid) throws IOException {
        if (!PublicLink.blueskyDid(did) || !CID.matcher(cid).matches())
            throw new IOException("Missing or unsupported original Bluesky media reference");
        return "https://bsky.social" + ENDPOINT + "?did=" + did.replace(":", "%3A") + "&cid=" + cid;
    }

    /** A signed storage redirect must still point to the exact same account and CID. */
    static String identity(URI uri) {
        if (uri == null || uri.getRawFragment() != null) return "";
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        String did = "", cid = "";
        if (STORAGE.matcher(host).matches()) {
            String[] parts = uri.getPath().split("/", -1);
            if (parts.length != 4 || !"blocks".equals(parts[1])) return "";
            did = parts[2];
            cid = parts[3];
        } else if (host.equals("bsky.social") || host.endsWith(".host.bsky.network")) {
            if (!ENDPOINT.equals(uri.getRawPath()) || uri.getQuery() == null) return "";
            String[] args = uri.getQuery().split("&", 3);
            if (args.length != 2) return "";
            for (String arg : args) {
                if (arg.startsWith("did=")) did = arg.substring(4);
                if (arg.startsWith("cid=")) cid = arg.substring(4);
            }
        }
        return PublicLink.blueskyDid(did) && CID.matcher(cid).matches() ? did + "/" + cid : "";
    }

    static void verify(String source, File file) throws Exception {
        String key = identity(PublicLink.https(source, 4096));
        if (key.isEmpty()) throw new IOException("Invalid Bluesky media reference");
        MessageDigest hash = MessageDigest.getInstance("SHA-256");
        try (InputStream input = new FileInputStream(file)) {
            byte[] buffer = new byte[65536];
            int n;
            while ((n = input.read(buffer)) != -1) hash.update(buffer, 0, n);
        }
        if (!key.endsWith("/" + contentId(hash.digest())))
            throw new IOException("The file did not match the selected Bluesky post's content identifier");
    }

    static String contentId(byte[] hash) {
        if (hash.length != 32) throw new IllegalArgumentException("Expected SHA-256");
        byte[] cid = new byte[36];
        cid[0] = 1;
        cid[1] = 0x55;
        cid[2] = 0x12;
        cid[3] = 0x20;
        System.arraycopy(hash, 0, cid, 4, hash.length);
        StringBuilder result = new StringBuilder("b");
        int bits = 0, value = 0;
        for (byte octet : cid) {
            value = (value << 8) | (octet & 255);
            bits += 8;
            while (bits >= 5) {
                bits -= 5;
                result.append(ALPHABET.charAt((value >>> bits) & 31));
            }
        }
        if (bits != 0) result.append(ALPHABET.charAt((value << (5 - bits)) & 31));
        return result.toString();
    }
}
