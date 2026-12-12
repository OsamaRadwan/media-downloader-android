package com.codex.mediadownloader;

import java.util.Arrays;

public final class VisiblePostSelectionTest {
    public static void main(String[] args) {
        check(VisiblePostSelection.choose(0, 0, 1080, 2400, 998, 1100,
            Arrays.asList(new int[] { 0, 0, 1080, 2217 },
                new int[] { 0, 2217, 1080, 2217 })) == 0,
            "a preloaded offscreen post cannot replace the current TikTok item");
        check(VisiblePostSelection.choose(0, 0, 1080, 2400, 998, 1100,
            Arrays.asList(new int[] { 0, -1100, 1080, 1300 },
                new int[] { 0, 850, 1080, 2400 })) == -1,
            "overlapping feed posts at the button are ambiguous");
        check(VisiblePostSelection.choose(0, 0, 1080, 2400, 998, 1100,
            Arrays.asList(new int[] { 0, 1300, 1080, 2400 })) == -1,
            "a Share action from a neighboring item cannot be selected");
        check(VisiblePostSelection.choose(0, 0, 1080, 2400, 998, 1100,
            Arrays.asList(new int[] { 0, 0, 400, 2217 })) == -1,
            "a narrow overlay or card is not the active feed post");
        System.out.println("VisiblePostSelectionTest passed");
    }

    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }
}
