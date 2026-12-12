package com.codex.mediadownloader;

public final class ShareControlProfileValueTest {
    public static void main(String[] args) {
        String id = "com.instagram.android:id/direct_share_button";
        String value = ShareControlProfileValue.encode(123L, "device-a", id);
        check(id.equals(ShareControlProfileValue.eligibleId(value, 123L, "device-a")),
            "same app version and device retain a successful Share hint");
        check(ShareControlProfileValue.eligibleId(value, 124L, "device-a").isEmpty(),
            "a source app update invalidates its old Share hint");
        check(ShareControlProfileValue.eligibleId(value, 123L, "device-b").isEmpty(),
            "a different device invalidates the saved Share hint");
        check(ShareControlProfileValue.eligibleId("1|" + id, 123L,
            "device-a").isEmpty(), "legacy unscoped hints require a fresh capture");
        check(ShareControlProfileValue.eligibleId("2|broken|device-a|" + id,
            123L, "device-a").isEmpty(), "malformed app version is ignored");
        check(ShareControlProfileValue.encode(123L, "device-a", "bad|id").isEmpty(),
            "a Share ID cannot corrupt the value fields");
        check(ShareControlProfileValue.encode(-1L, "device-a", id).isEmpty(),
            "an unknown app version cannot create a reusable hint");
        System.out.println("ShareControlProfileValueTest passed");
    }

    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }
}
