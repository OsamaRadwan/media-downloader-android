package com.codex.mediadownloader;

import java.util.Arrays;

public final class ShareScanTargetsTest {
    public static void main(String[] args) {
        check("id:app:id/first".equals(
            ShareScanTargets.key("app:id/first", "Share")),
            "resource ID takes priority over a label");
        check("label:Share".equals(ShareScanTargets.key("", "Share")),
            "a labeled control without ID is still identifiable");
        check(ShareScanTargets.same(Arrays.asList("left", "right"),
            Arrays.asList("id:app:id/share_a", "id:app:id/share_b"),
            Arrays.asList("right", "left"),
            Arrays.asList("id:app:id/share_b", "id:app:id/share_a")),
            "mixed selectors remain the same actions after traversal reordering");
        check(!ShareScanTargets.same(Arrays.asList("left", "right"),
            Arrays.asList("id:app:id/share_a", "id:app:id/share_b"),
            Arrays.asList("left", "right"),
            Arrays.asList("id:app:id/share_b", "id:app:id/share_a")),
            "different actions at the same bounds must be rejected");
        check(!ShareScanTargets.same(Arrays.asList("left", "right"),
            Arrays.asList("id:app:id/share_a", "label:Share"),
            Arrays.asList("left", "right"),
            Arrays.asList("id:app:id/share_a", "")),
            "an unlabeled replacement cannot pass return validation");
        check(ShareScanTargets.completePostKeys(
            Arrays.asList("creator A\u001fcaption A", "creator B\u001fcaption B"), 2),
            "every moving-feed action has a post clue");
        check(!ShareScanTargets.completePostKeys(Arrays.asList(""), 1),
            "a missing post clue cannot verify a moving-feed action");
        check(!ShareScanTargets.completePostKeys(Arrays.asList("creator A"), 2),
            "partial post coverage cannot verify a moving feed");
        check(ShareScanTargets.singleRedNoteVideoToolbar(1,
            "com.xingin.xhs:id/navBarShareBtn", "分享"),
            "one labeled full-screen video toolbar Share can be verified");
        check(!ShareScanTargets.singleRedNoteVideoToolbar(2,
            "com.xingin.xhs:id/navBarShareBtn", "分享"),
            "multiple visible Share actions still need post identities");
        check(!ShareScanTargets.singleRedNoteVideoToolbar(1,
            "com.xingin.xhs:id/navBarShareBtn", ""),
            "an unlabeled toolbar cannot be verified");
        check(!ShareScanTargets.singleRedNoteVideoToolbar(1,
            "com.xingin.xhs:id/moreOperateIV", "分享"),
            "a moving post Share cannot use the toolbar exception");
        ShareScanTargets.Box before = box(565, 1608, 716, 1729);
        ShareScanTargets.Box reflowed = box(565, 1608, 716, 1718);
        check(ShareScanTargets.samePostActions(
            Arrays.asList(before), Arrays.asList("id:feed_post_ufi_share_button"),
            Arrays.asList("account_a posted|4h"), Arrays.asList(reflowed),
            Arrays.asList("id:feed_post_ufi_share_button"),
            Arrays.asList("account_a posted|4h")),
            "a small Threads reflow preserves the same post Share action");
        check(!ShareScanTargets.samePostActions(
            Arrays.asList(before), Arrays.asList("id:feed_post_ufi_share_button"),
            Arrays.asList("account_a posted|4h"), Arrays.asList(reflowed),
            Arrays.asList("id:feed_post_ufi_share_button"),
            Arrays.asList("account_b posted|4h")),
            "a different Threads post cannot be verified at nearby bounds");
        check(!ShareScanTargets.samePostActions(
            Arrays.asList(before), Arrays.asList("id:feed_post_ufi_share_button"),
            Arrays.asList("account_a posted|4h"),
            Arrays.asList(box(565, 1550, 716, 1660)),
            Arrays.asList("id:feed_post_ufi_share_button"),
            Arrays.asList("account_a posted|4h")),
            "a large feed shift still requires a new scan");
        check(!ShareScanTargets.samePostActions(
            Arrays.asList(before, box(565, 1900, 716, 2010)),
            Arrays.asList("id:feed_post_ufi_share_button",
                "id:feed_post_ufi_share_button"),
            Arrays.asList("account_a posted|4h", "account_a posted|4h"),
            Arrays.asList(reflowed, box(565, 1900, 716, 2010)),
            Arrays.asList("id:feed_post_ufi_share_button",
                "id:feed_post_ufi_share_button"),
            Arrays.asList("account_a posted|4h", "account_a posted|4h")),
            "duplicate post identities remain ambiguous");
        check(ShareScanTargets.hasDuplicatePostAction(Arrays.asList("A", "B", "A"),
            Arrays.asList("share", "share", "share")), "non-adjacent duplicates stop early");
        check(!ShareScanTargets.hasDuplicatePostAction(Arrays.asList("A", "B"),
            Arrays.asList("share", "share")), "distinct post identities can settle");
        check(!ShareScanTargets.hasDuplicatePostAction(Arrays.asList("A", "A"),
            Arrays.asList("share", "share-via")), "selectors are part of the identity");
        check(!ShareScanTargets.hasDuplicatePostAction(Arrays.asList("", ""),
            Arrays.asList("share", "share")), "missing clues still use the reveal flow");
        check(ShareScanTargets.samePostActions(
            Arrays.asList(before),
            Arrays.asList("footer_slot:post_footer:last"),
            Arrays.asList("reddit post A"), Arrays.asList(reflowed),
            Arrays.asList("footer_slot:post_footer:last"),
            Arrays.asList("reddit post A")),
            "an unlabeled Reddit footer slot settles with its stable post key");
        check(!ShareScanTargets.samePostActions(
            Arrays.asList(before),
            Arrays.asList("footer_slot:post_footer:last"),
            Arrays.asList("reddit post A"), Arrays.asList(reflowed),
            Arrays.asList("footer_slot:post_footer:last"),
            Arrays.asList("reddit post B")),
            "a nearby Reddit slot for another post cannot be verified");
        System.out.println("ShareScanTargetsTest passed");
    }

    private static ShareScanTargets.Box box(int left, int top, int right, int bottom) {
        return new ShareScanTargets.Box(left, top, right, bottom);
    }

    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }
}
