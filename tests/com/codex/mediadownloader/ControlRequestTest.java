package com.codex.mediadownloader;

import static com.codex.mediadownloader.ControlRequest.*;
import static com.codex.mediadownloader.ControlTargeting.*;

/** In-memory app unknown to every compiled targeting rule. Item identity is set
 * independently of the Share result and dispatch counts are observed externally. */
public final class ControlRequestTest {
    private static final String APP = "org.example.colorboard";
    private static final Definition PROFILE = new Definition(APP, "photo",
        MediaLinks.Resolver.SHARED_IMAGE, false);
    private static final String SELECTED = "image:org.example.colorboard.media/images/17";
    private static final String LINK = "content://org.example.colorboard.media/images/17";
    private static final String OTHER = "content://org.example.colorboard.media/images/26";
    private static int submissions;

    private static ControlRequest open(String selected) { return open(selected, false); }

    private static ControlRequest open(String selected, boolean reveal) {
        ControlRequest r = new ControlRequest(PROFILE, selected, 41, 0);
        if (reveal) check(r.arm(Step.REVEAL, 0, 4000, 0) && r.dispatchOnce(r.generation(), 0),
            "one reveal");
        check(r.arm(Step.SHARE, 1, 4000, 901), "arm Share");
        int dispatch = r.generation();
        check(r.dispatchOnce(dispatch, 2) && !r.dispatchOnce(dispatch, 3), "one click");
        check(r.allowsWindow(APP, false, false, false), "source transition");
        check(r.allowsWindow("chooser", true, false, false), "expected chooser");
        check(!r.allowsWindow("other", false, false, false), "unrelated app");
        check(r.arm(Step.COPY, 10, 5000, 1000), "expected menu");
        check(!r.isCurrent(dispatch) && r.dispatchOnce(r.generation(), 11), "old callbacks expire");
        return r;
    }

    public static void main(String[] args) throws Exception {
        check(!SourceControlCatalog.supports(APP), "fixture must be unregistered");
        ControlTargeting policy = new ControlTargeting();
        ControlTargetingTest.Screen ui = new ControlTargetingTest.Screen(true);
        ControlRequest request = open(SELECTED);
        Decision selected = policy.locate(ui.frame(), ui);
        check(ui.dispatch(selected) && request.fresh(1001), "first share");
        check(!request.submit(OTHER, 1001, 12), "fresh B must not replace A");
        check(request.failure().equals("media_changed"), "identity error");
        policy.outcome(selected, request.id, request.payloadKey(), false, 40, 200);
        check(policy.size() == 0 && submissions == 0, "mismatch cannot teach");
        ui.identified = false;
        Decision ambiguous = policy.locate(ui.frame(), ui);
        check(!ui.dispatch(ambiguous) && ui.clicks == 1, "ambiguous actions never tapped");
        String two = MediaLinks.selectedKey(LINK + " " + OTHER);
        ControlRequest unknown = new ControlRequest(PROFILE, two, 41, 0);
        check(!unknown.arm(Step.SHARE, 1, 1000, 1), "two visible identifiers");
        check(policy.size() == 0 && submissions == 0, "ambiguous item cannot teach");
        ui.identified = true;
        ControlRequest valid = open(SELECTED);
        Decision live = policy.locate(ui.frame(), ui);
        check(ui.dispatch(live) && !valid.submit(LINK, 999, 12), "stale clipboard");
        if (valid.submit(LINK, 1004, 14)) submissions++;
        if (valid.submit(LINK, 1005, 15)) submissions++;
        check(!valid.accepted(request.id, 24) && valid.accepted(valid.id, 25), "correlated acceptance");
        check(submissions == 1 && valid.acceptedJob() == 25, "exactly once");
        policy.outcome(live, valid.id, valid.payloadKey(), true, 100, 100);
        check(policy.size() == 1, "confirmed rule");
        check(!valid.restoreOnce(41, 17), "restore only after reveal");
        for (String result : new String[]{"accepted", "active", "saved", "queue_failed", "cancelled"}) {
            ControlRequest zoom = open(SELECTED, true);
            check(!zoom.restoreOnce(41, 13) && zoom.submit(LINK, 1004, 14), "no early return");
            if ("accepted".equals(result)) check(zoom.accepted(zoom.id, 32), "zoom received");
            else zoom.stop(result);
            int token = zoom.generation();
            boolean complete = !result.equals("queue_failed") && !result.equals("cancelled");
            check(!zoom.restoreOnce(81, 16) && zoom.restoreOnce(41, 16) == complete &&
                !zoom.restoreOnce(41, 17) && !zoom.active() && zoom.generation() == token &&
                !zoom.submit(LINK, 1006, 18), "one return in original window only after confirmed copy");
        }
        ControlRequest expiredZoom = open(SELECTED, true);
        check(expiredZoom.submit(LINK, 1004, 14) && expiredZoom.accepted(expiredZoom.id, 33) &&
            !expiredZoom.restoreOnce(41, 8200), "no late restore");
        ControlRequest later = open(SELECTED);
        check(!valid.id.equals(later.id), "intentional new request");
        later.stop("cancelled");
        check(!later.submit(LINK, 1100, 110) && !later.active(), "cancelled");
        check(!open(SELECTED).submit(LINK, 1100, 6000), "late clipboard");
        check(!open(SELECTED).submit("https://unknown.example/a", 1100, 150), "unsupported");
        check(MediaLinks.resolver("content://authority/../documents/abc") == null, "path traversal");
        check(MediaLinks.resolver("content://authority/images/1?secret=yes") == null, "private query");
        ControlRequest client = new ControlRequest(new Definition(APP, "post", null, true),
            "instagram:post:AbCdE1234", 1, 1);
        check(client.arm(Step.MORE, 1, 3000, 1) && !client.arm(Step.SHARE, 1, 3000, 1)
            && client.dispatchOnce(client.generation(), 1) && client.arm(Step.SHARE, 2, 3000, 2)
            && client.dispatchOnce(client.generation(), 2)
            && client.arm(Step.RECEIVE, 3, 3000, 3) && client.dispatchOnce(client.generation(), 5),
            "overflow and chooser route");
        check(client.submit("https://www.instagram.com/p/AbCdE1234/", 0, 10),
            "a different client can reuse an installed resolver");
        System.out.println("ControlRequestTest passed");
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
