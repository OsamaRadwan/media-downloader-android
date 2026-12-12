package com.codex.mediadownloader;

import java.io.IOException;
import java.net.URI;

/** Accepts one copied Story link only for the account visible when Share was opened. */
final class InstagramStoryCurrent {
    private InstagramStoryCurrent() { }

    static String canonical(String visibleAccount, String copiedLink) throws IOException {
        if (visibleAccount == null || !visibleAccount.matches("[A-Za-z0-9._]{1,40}"))
            throw new IOException("Visible Instagram Story account is unavailable");
        String clean = SourcePostUrl.forMetadata(copiedLink);
        String[] parts = URI.create(clean).getPath().split("/");
        if (parts.length != 4 || !"stories".equals(parts[1]) ||
            !visibleAccount.equalsIgnoreCase(parts[2]) ||
            !parts[3].matches("[0-9]{15,22}"))
            throw new IOException("Copied link is not the visible account's Story");
        return clean;
    }

    static boolean sameStory(String first, String second) {
        try {
            String[] one = URI.create(first).getPath().split("/");
            String[] two = URI.create(second).getPath().split("/");
            return one.length == 4 && two.length == 4 &&
                "stories".equals(one[1]) && "stories".equals(two[1]) &&
                one[2].equalsIgnoreCase(two[2]) && one[3].equals(two[3]);
        } catch (Exception ignored) { return false; }
    }
}
