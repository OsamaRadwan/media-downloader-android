package com.codex.mediadownloader;

import java.util.Arrays;

public final class VisiblePostSelectionTest {
    public static void main(String[] args) {
        java.util.List<int[]> shares = Arrays.asList(new int[] {376, 379}, new int[] {376, 1128});
        check(!VisiblePostSelection.largeEnough(720, 1184, 720, 387) &&
            !VisiblePostSelection.ownsOneAction(0, 48, 720, 1184, shares) &&
            VisiblePostSelection.ownsOneAction(0, 435, 720, 1184, shares) &&
            !VisiblePostSelection.ownsOneAction(0, 435, 720, 1000, shares),
            "A clipped post and a full post share a scroll container, only the full card owns the second Share");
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
        check(!VisiblePostSelection.largeEnough(1080, 2400, 1080, 125) &&
            VisiblePostSelection.largeEnough(1080, 2400, 1080, 1180),
            "skip the Share footer while locating the surrounding image post");
        check(VisiblePostSelection.choose(0, 0, 1080, 2400, 81, 1200,
            Arrays.asList(new int[] {0, 336, 1080, 558}, new int[] {0, 561, 1080, 1741},
                new int[] {0, 1744, 1080, 2220})) == 1, "single photo between two partial posts");
        java.util.List<int[]> compact = Arrays.asList(new int[] {0, 90, 1080, 714},
            new int[] {0, 717, 1080, 1486}, new int[] {0, 1489, 1080, 2400});
        check(VisiblePostSelection.choose(0, 0, 1080, 2400, 81, 1248, compact) == -1 &&
            VisiblePostSelection.choose(0, 0, 1080, 2400, 81, 1248, compact, i -> i == 1) == 1,
            "short photo under arrow only with a live image and its own valid footer");
        check(VisiblePostSelection.choose(0, 0, 1080, 2400, 81, 1248, compact, i -> false) == -1 &&
            VisiblePostSelection.choose(0, 800, 1080, 3300, 81, 1248, compact, i -> true) == -1,
            "absent photo evidence or a clipped short row cannot claim the tap");
        check(VisiblePostSelection.choose(0, 0, 1080, 2400, 81, 1248,
            Arrays.asList(compact.get(1), new int[] {0, 1000, 1080, 2100}), i -> true) == -1 &&
            VisiblePostSelection.choose(0, 0, 1080, 2400, 81, 1248,
            Arrays.asList(new int[] {0, 717, 412, 1486}), i -> true) == -1,
            "neither overlapping rows nor a narrow panel can use photo evidence");
        ControlTargeting.Box window = new ControlTargeting.Box(50, 70, 1000, 2000);
        ControlTargeting.Box page = new ControlTargeting.Box(50, 180, 1000, 1800);
        check(VisiblePostSelection.fillsPager(window, page, page), "settled vertical viewer");
        check(!VisiblePostSelection.fillsPager(window, page,
            new ControlTargeting.Box(50, 181, 1000, 1800)), "one pixel into a scroll");
        ControlTargeting.Box row = new ControlTargeting.Box(50, 180, 1000, 800);
        check(!VisiblePostSelection.fillsPager(window, row, row), "inline pager");
        check(!VisiblePostSelection.fillsPager(window, null, page), "no viewport");
        System.out.println("VisiblePostSelectionTest passed");
    }

    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }
}
