package com.codex.mediadownloader;

import java.io.File;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import org.json.JSONObject;

/** Controlled metadata check against a previously verified TikTok MP4. */
public final class TikTokSparseFileRun {
    public static void main(String[] args) throws Exception {
        Path source = Paths.get(args[0]);
        Path output = Paths.get(args[1]);
        String postId = args[2];
        if (!postId.matches("[0-9]{15,22}")) throw new AssertionError("Invalid post ID");
        Files.createDirectories(output);
        String anonymous = "https://www.tiktok.com/@_/video/" + postId;
        byte[] sourceBytes = Files.readAllBytes(source);
        if (sourceBytes.length < 100_000) throw new AssertionError("Source MP4 is too small");
        byte[] originalMedia = mdatPayload(sourceBytes);
        if (!track(sourceBytes, "vide") || !track(sourceBytes, "soun"))
            throw new AssertionError("Source MP4 lacks video or audio handler");
        for (String mode : new String[]{"partial", "absent"}) {
            JSONObject item = new JSONObject().put("id", postId)
                .put("video", new JSONObject().put("playAddr", "https://media.example.test/" + postId + ".mp4"));
            if (mode.equals("partial")) item.put("author", new JSONObject().put("uniqueId", "verified_creator"));
            StreamResolver.Result result = StreamResolver.fromItem(item, postId, false,
                anonymous, anonymous, new CookieManager(null, CookiePolicy.ACCEPT_NONE), null);
            if (!result.accountId.isEmpty() || result.publishTimeSeconds != 0 ||
                (mode.equals("absent") && !result.profileName.isEmpty()) ||
                (mode.equals("partial") && !result.profileName.equals("verified_creator")))
                throw new AssertionError("Sparse post details were invented or discarded");
            if (result.candidates.size() != 1) throw new AssertionError("Exact media candidate was lost");
            String fileName = DownloadFileNames.video(result.profileName, result.accountId,
                result.videoId, false, result.publishTimeSeconds);
            File saved = output.resolve(fileName).toFile();
            Files.copy(source, saved.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            String link = SourcePostUrl.forResolved(result.platform, result.profileName,
                result.videoId, result.pageUrl);
            Mp4SourceMetadata.write(saved, link, result.postText, result.publishTimeSeconds);
            if (!Mp4SourceMetadata.contains(saved, link) ||
                !Mp4SourceMetadata.containsTag(saved, "\u00a9day", "", false))
                throw new AssertionError("Sparse source metadata is wrong");
            byte[] written = Files.readAllBytes(saved.toPath());
            if (!MessageDigest.isEqual(originalMedia, mdatPayload(written)) ||
                !track(written, "vide") || !track(written, "soun"))
                throw new AssertionError("Video or audio data changed");
            System.out.println(mode + " name=" + fileName + " bytes=" + written.length +
                " sha256=" + sha256(written));
        }
    }

    private static byte[] mdatPayload(byte[] file) {
        int offset = 0;
        while (offset + 8 <= file.length) {
            long size = unsignedInt(file, offset);
            String type = new String(file, offset + 4, 4, StandardCharsets.US_ASCII);
            int header = 8;
            if (size == 1) {
                if (offset + 16 > file.length) break;
                size = (unsignedInt(file, offset + 8) << 32) | unsignedInt(file, offset + 12);
                header = 16;
            } else if (size == 0) size = file.length - offset;
            if (size < header || size > file.length - offset) break;
            if (type.equals("mdat")) return java.util.Arrays.copyOfRange(file,
                offset + header, offset + (int) size);
            offset += (int) size;
        }
        throw new AssertionError("No complete MP4 media-data box");
    }

    private static long unsignedInt(byte[] bytes, int offset) {
        return ((long) (bytes[offset] & 255) << 24) |
            ((long) (bytes[offset + 1] & 255) << 16) |
            ((long) (bytes[offset + 2] & 255) << 8) | (bytes[offset + 3] & 255);
    }

    private static boolean track(byte[] bytes, String handler) {
        byte[] marker = "hdlr".getBytes(StandardCharsets.US_ASCII);
        for (int i = 4; i + 16 < bytes.length; i++) {
            if (bytes[i] != marker[0] || bytes[i + 1] != marker[1] ||
                bytes[i + 2] != marker[2] || bytes[i + 3] != marker[3]) continue;
            int boxSize = (int) unsignedInt(bytes, i - 4);
            if (boxSize < 20 || boxSize > bytes.length - i + 4) continue;
            if (handler.equals(new String(bytes, i + 12, 4, StandardCharsets.US_ASCII))) return true;
        }
        return false;
    }

    private static String sha256(byte[] bytes) throws Exception {
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(bytes);
        StringBuilder text = new StringBuilder();
        for (byte b : hash) text.append(String.format("%02X", b & 255));
        return text.toString();
    }
}
