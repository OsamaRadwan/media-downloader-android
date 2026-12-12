package com.codex.mediadownloader;

public final class ShareActionHierarchyPolicyTest {
    public static void main(String[] args) {
        check(ShareActionHierarchyPolicy.useParent(929, 2009, 1080, 2062,
            920, 1914, 1080, 2064, 40), "TikTok nested Share label joins its button");
        check(!ShareActionHierarchyPolicy.useParent(929, 2009, 1080, 2062,
            920, 1914, 1080, 2064, 0), "unlabeled parent cannot merge actions");
        check(!ShareActionHierarchyPolicy.useParent(929, 2009, 1080, 2062,
            0, 1274, 1080, 2217, 40), "whole post cannot absorb Share label");
        check(!ShareActionHierarchyPolicy.useParent(929, 2009, 1080, 2062,
            920, 1600, 1080, 1750, 40), "another post action stays separate");
        System.out.println("ShareActionHierarchyPolicyTest passed");
    }

    private static void check(boolean value, String reason) {
        if (!value) throw new AssertionError(reason);
    }
}
