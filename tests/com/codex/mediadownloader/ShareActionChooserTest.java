package com.codex.mediadownloader;

public final class ShareActionChooserTest {
    public static void main(String[] args) {
        ShareActionChooser chooser = new ShareActionChooser();
        check(!chooser.usable(), "no live action cannot be selected");
        chooser.offer("[920,1914][1080,2064]");
        chooser.offer("[920,1914][1080,2064]");
        check(chooser.usable(), "icon and label of one action remain usable");
        chooser.offer("[920,1500][1080,1650]");
        check(!chooser.usable() && chooser.competing(),
            "another post Share action cannot be chosen by a learned hint");
        chooser.reset();
        check(!chooser.usable() && !chooser.competing(),
            "a new live screen cannot reuse the previous action");
        chooser.offer("[920,1500][1080,1650]");
        check(chooser.usable(), "a new single action is usable");
        chooser.reset();
        Object firstAction = new Object();
        Object secondActionAtSameBounds = new Object();
        chooser.offer(firstAction);
        chooser.offer(firstAction);
        check(chooser.usable(), "two labels resolving to one clickable action are usable");
        chooser.offer(secondActionAtSameBounds);
        check(chooser.competing() && !chooser.usable(),
            "distinct clickable actions remain ambiguous even at identical bounds");
        System.out.println("ShareActionChooserTest passed");
    }

    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }
}
