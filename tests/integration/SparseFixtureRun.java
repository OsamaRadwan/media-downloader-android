package com.codex.mediadownloader;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;

public final class SparseFixtureRun {
    public static void main(String[] args) throws Exception {
        Path folder = Paths.get(args[0]);
        for (String platform : new String[]{"instagram", "rednote"}) {
            for (String mode : new String[]{"partial", "absent", "none"}) {
                String html = new String(Files.readAllBytes(folder.resolve(platform + "-" + mode + ".html")), "UTF-8");
                String canonical = platform.equals("instagram") ?
                    "https://www.instagram.com/p/DfkkknjD6vm/" :
                    "https://www.rednote.com/discovery/item/6a411804000000000e031400";
                try {
                    StreamResolver.Result result = platform.equals("instagram") ?
                        InstagramResolver.parse(html, canonical, "DfkkknjD6vm") :
                        RedNoteResolver.parse(html, canonical, null);
                    if (mode.equals("none")) throw new AssertionError("No-media fixture resolved");
                    if (result.photos.isEmpty()) throw new AssertionError("No photos resolved");
                    if (!result.accountId.isEmpty() ||
                        (platform.equals("rednote") && result.publishTimeSeconds != 0) ||
                        (mode.equals("partial") && result.profileName.isEmpty()) ||
                        (mode.equals("absent") && !result.profileName.isEmpty()))
                        throw new AssertionError("Unknown fields were invented");
                    Path file = folder.resolve(platform + "-" + mode + ".media");
                    MessageDigest digest = MessageDigest.getInstance("SHA-256");
                    long size = 0;
                    String contentType = "";
                    for (String url : result.photos.get(0).urls) {
                        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
                        try {
                            connection.setConnectTimeout(15000);
                            connection.setReadTimeout(20000);
                            connection.setRequestProperty("User-Agent", platform.equals("instagram") ?
                                "Mozilla/5.0" :
                                "Mozilla/5.0 (Linux; Android 15; Pixel 9 Pro) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36");
                            connection.setRequestProperty("Referer", canonical);
                            int status = connection.getResponseCode();
                            if (status != 200 && status != 206) continue;
                            digest.reset();
                            size = 0;
                            contentType = connection.getContentType();
                            try (InputStream input = connection.getInputStream();
                                 OutputStream output = Files.newOutputStream(file)) {
                                byte[] chunk = new byte[65536];
                                int count;
                                while ((count = input.read(chunk)) >= 0) {
                                    digest.update(chunk, 0, count);
                                    output.write(chunk, 0, count);
                                    size += count;
                                    if (size > 20_000_000) throw new AssertionError("Media too large for fixture");
                                }
                            }
                            break;
                        } finally { connection.disconnect(); }
                        }
                    if (size < 1000) throw new AssertionError("Media too small");
                    StringBuilder hash = new StringBuilder();
                    for (byte b : digest.digest()) hash.append(String.format("%02x", b & 255));
                    BufferedImage image = ImageIO.read(file.toFile());
                    if (image == null) throw new AssertionError("Photo did not decode: " + contentType);
                    System.out.println(platform + " " + mode + " size=" + size + " pixels=" +
                        image.getWidth() + "x" + image.getHeight() + " sha256=" + hash);
                } catch (Exception error) {
                    if (!mode.equals("none")) throw error;
                    String reason = error.getMessage().toLowerCase(java.util.Locale.ROOT);
                    if (!reason.contains("media") && !reason.contains("photos")) throw error;
                    System.out.println(platform + " none: " + error.getMessage());
                }
            }
        }
    }
}
