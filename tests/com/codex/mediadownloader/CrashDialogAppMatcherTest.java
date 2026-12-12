package com.codex.mediadownloader;

import java.util.Arrays;

public final class CrashDialogAppMatcherTest {
    public static void main(String[] args) {
        CrashDialogAppMatcher.AppLabel red = app("com.xingin.xhs", "RED");
        CrashDialogAppMatcher.AppLabel reddit = app("com.reddit.frontpage", "Reddit");
        check("com.reddit.frontpage".equals(CrashDialogAppMatcher.find(
            "Reddit keeps stopping", Arrays.asList(red, reddit))),
            "Reddit must not be confused with the RED label inside its name");
        check("com.xingin.xhs".equals(CrashDialogAppMatcher.find(
            "RED keeps stopping", Arrays.asList(red, reddit))),
            "RED's own crash dialog remains identifiable");
        check("com.example.lite".equals(CrashDialogAppMatcher.find(
            "TikTok Lite keeps stopping", Arrays.asList(
                app("com.zhiliaoapp.musically", "TikTok"),
                app("com.example.lite", "TikTok Lite")))),
            "the longest complete app label identifies a nested product name");
        check("com.zhiliaoapp.musically".equals(CrashDialogAppMatcher.find(
            "TikTok isn't responding", Arrays.asList(
                app("com.zhiliaoapp.musically", "TikTok")))),
            "ANR titles use the same prefix rule");
        check(CrashDialogAppMatcher.find("An app named RED keeps stopping",
            Arrays.asList(red)).isEmpty(), "a label later in the title is not a match");
        check(CrashDialogAppMatcher.find("RED keeps stopping", Arrays.asList(
            red, app("com.example.other", "RED"))).isEmpty(),
            "two packages with the same label remain ambiguous");
        check(CrashDialogAppMatcher.find("X keeps stopping", Arrays.asList(
            app("com.twitter.android", "X"))).isEmpty(),
            "short labels must not be guessed");
        System.out.println("CrashDialogAppMatcherTest passed");
    }

    private static CrashDialogAppMatcher.AppLabel app(String pkg, String label) {
        return new CrashDialogAppMatcher.AppLabel(pkg, label);
    }

    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }
}
