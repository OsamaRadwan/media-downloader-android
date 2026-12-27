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
        String id = "fixture:id/post_share_sheet_copy_link_button";
        check(ShareActionHierarchyPolicy.canRecheckCopyIcon(id, id, 1, false),
            "A passive single-child wrapper can repeat its Copy tile's ID");
        check(!ShareActionHierarchyPolicy.canRecheckCopyIcon(id, id, 1, true) &&
            !ShareActionHierarchyPolicy.canRecheckCopyIcon(id, id, 2, false),
            "Separate or interactive actions stay ambiguous");
        check(!ShareActionHierarchyPolicy.canRecheckCopyIcon(id, "fixture:id/copy_link", 1, false) &&
            !ShareActionHierarchyPolicy.canRecheckCopyIcon("other", "other", 1, false) &&
            !ShareActionHierarchyPolicy.canRecheckCopyIcon("", "", 1, false),
            "Require identical, recognized Copy IDs");
        System.out.println("ShareActionHierarchyPolicyTest passed");
    }

    private static void check(boolean value, String reason) {
        if (!value) throw new AssertionError(reason);
    }
}
