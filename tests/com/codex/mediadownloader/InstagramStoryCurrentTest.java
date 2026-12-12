package com.codex.mediadownloader;

import java.io.IOException;

public final class InstagramStoryCurrentTest {
    public static void main(String[] args) throws Exception {
        String clean = InstagramStoryCurrent.canonical("Creator.Name",
            "https://www.instagram.com/stories/creator.name/4039520695896226266/?igsh=private_token");
        check(clean.equals("https://www.instagram.com/stories/creator.name/4039520695896226266/"),
            "one exact Story link is sanitized");
        check(InstagramStoryCurrent.sameStory(clean,
            "https://www.instagram.com/stories/Creator.Name/4039520695896226266/"),
            "the same Story ID survives account-case differences");
        check(!InstagramStoryCurrent.sameStory(clean,
            "https://www.instagram.com/stories/creator.name/4039520695896226267/"),
            "another tab from the same account is rejected");
        reject("Creator.Name", "https://www.instagram.com/stories/other/4039520695896226266/",
            "another account is rejected");
        reject("Creator.Name", "https://www.instagram.com/reel/Dd4vv7AxlzN/",
            "a linked Reel is rejected");
        reject("", "https://www.instagram.com/stories/creator.name/4039520695896226266/",
            "unknown visible account is rejected");
        System.out.println("InstagramStoryCurrentTest passed");
    }

    private static void reject(String account, String link, String reason) throws Exception {
        try { InstagramStoryCurrent.canonical(account, link); }
        catch (IOException expected) { return; }
        throw new AssertionError(reason);
    }

    private static void check(boolean value, String reason) {
        if (!value) throw new AssertionError(reason);
    }
}
