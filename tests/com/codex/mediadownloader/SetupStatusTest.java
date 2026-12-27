package com.codex.mediadownloader;

import static com.codex.mediadownloader.SetupStatus.*;

public final class SetupStatusTest {
    static void check(String expected, SetupStatus status) {
        if (!expected.equals(status.title) || status.action.length() < 10) throw new AssertionError(expected);
    }
    static SetupStatus failure(String reason) {
        return assess(true, true, true, true, false, true, false, false, reason);
    }
    public static void main(String[] args) {
        check(DISABLED, assess(true, false, true, true, true, false, false, true, ""));
        check(UNAVAILABLE, assess(false, true, true, true, true, false, false, true, ""));
        check(UNAVAILABLE, assess(true, true, true, false, true, false, false, true, ""));
        check(UNAVAILABLE, assess(true, true, false, true, true, false, false, true, ""));
        check(VERIFY, assess(true, true, true, true, true, false, false, false, ""));
        check(VERIFY, assess(true, true, true, true, true, false, true, true, ""));
        check(READY, assess(true, true, true, true, true, false, false, true, ""));
        check(PARTIAL, assess(true, true, true, true, true, true, false, true, ""));
        check(PARTIAL, assess(true, true, true, true, true, false, false, true, "")
            .coverage(true, WorkflowProgress.Level.VERIFIED, false));
        check(DISCOVERING, assess(true, true, true, true, false, true, false, false, "")
            .coverage(false, WorkflowProgress.Level.OBSERVED, false));
        check(SETUP, assess(true, true, true, true, false, false, false, false, ""));
        check(VERIFY, failure("saved"));
        check(VERIFY, failure("active"));
        for (String duplicate : new String[]{"saved", "active"}) {
            check(VERIFY, assess(true, true, true, true, true, false, false, false, duplicate));
            check(READY, assess(true, true, true, true, true, false, false, true, duplicate));
        }
        check(RESOLVER, failure("resolver_required"));
        check(REPAIR, failure("missing_menu_control"));
        check(UNSUPPORTED, failure("unsupported_workflow"));
        check(UNAVAILABLE, failure("extraction_failed"));
        check(UNAVAILABLE, failure("transfer_failed"));
        System.out.println("SetupStatusTest passed");
    }
}
