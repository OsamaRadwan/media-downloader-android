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

    private static void copyWindowTiming() {
        ControlRoute route = ControlRoute.SHARE_COPY;
        for (ControlRoute path : ControlRoute.values()) {
            if (path != route)
                check(path.copyWindow(Step.SHARE, 0, false, false, 11, 100) == null,
                    "no speculative action on a different route");
        }
        check(route.copyWindow(Step.MORE, 0, false, false, 11, 100) == null &&
            route.copyWindow(Step.SHARE, 1, false, false, 11, 100) == null &&
            route.copyWindow(Step.SHARE, 0, true, false, 11, 100) == null &&
            route.copyWindow(Step.SHARE, 0, false, true, 11, 100) == null,
            "respect the profile, Story and rotation paths");
        ControlRoute.CopyWindow sheet = route.copyWindow(Step.SHARE, 0, false, false, 11, 100);
        check(sheet.normalAt() == 440 && !sheet.take(12, 120), "no event retains normal timing");
        check(sheet.signal(11, 101) == 0 && sheet.signal(-1, 102) == 0 &&
            sheet.signal(12, 99) == 0, "ignore source, unknown and stale signals");
        check(sheet.signal(12, 104) == 244 && sheet.signal(12, 119) == 0, "debounce event bursts");
        check(sheet.take(12, 244) && !sheet.take(12, 250) && sheet.signal(14, 270) == 0,
            "inspect one matching sheet once");
        sheet = route.copyWindow(Step.SHARE, 0, false, false, 11, 100);
        check(sheet.signal(12, 235) == 283 && !sheet.take(13, 283) && !sheet.take(12, 289),
            "a superseded window cannot redirect or repeat the early check");
        sheet = route.copyWindow(Step.SHARE, 0, false, false, 11, 100);
        check(sheet.signal(12, 435) == 440 && !sheet.take(12, 440),
            "a late notification cannot postpone the ordinary lookup");
    }

    private static void combinedCopy() {
        check(ControlRoute.CopyChannel.ownDialog(11, 12, 12), "The same separate Copy dialog");
        for (int[] changed : new int[][]{{11, 12, 11}, {11, 12, 13}, {11, 11, 11}, {-1, 12, 12}, {11, -1, -1}})
            check(!ControlRoute.CopyChannel.ownDialog(changed[0], changed[1], changed[2]),
                "Do not go back from a player, an unknown window or a replacement dialog");
        for (int mask = 0; mask < 16; mask++) {
            boolean via = ControlRoute.CopyChannel.preferSystem((mask & 1) != 0, (mask & 2) != 0,
                (mask & 4) != 0, (mask & 8) != 0);
            check(via == (mask == 15), "Only one live channel and one allowed system action can change route");
        }
        String link = "https://www.kwai.com/@sample/video/5217007328706437238";
        Definition viewer = new Definition("com.kwai.video", "KWAI_VIDEO", MediaLinks.Resolver.KWAI, false);
        for (boolean via : new boolean[]{true, false}) {
            ControlRequest r = new ControlRequest(viewer, MediaLinks.key(link), 17, 0);
            check(r.arm(Step.SHARE, 1, 4000, 1) && r.dispatchOnce(r.generation(), 1), "Kwai Share");
            if (via) check(r.arm(Step.VIA, 345, 4000, 345) && r.dispatchOnce(r.generation(), 346) &&
                r.allowsWindow("android", true, false, false), "Android sharesheet via one menu action");
            check(r.arm(Step.COPY, 760, 5000, 9000) && r.dispatchOnce(r.generation(), 761) &&
                !r.dispatchOnce(r.generation(), 762), "One Copy invocation per request");
            check(!r.submit(link, 8999, 770), "A stale matching link is never evidence");
            if (!via) {
                ControlRoute.CopyChannel schedule = new ControlRoute.CopyChannel();
                long first = schedule.next(0);
                check(first >= 300 && first < 900 && !r.fresh(8999), "Keep source focus briefly");
                long next = schedule.next(first + 60);
                check(next > first && next < 2000 && !r.expired(760 + next), "Another read without a click");
                check(schedule.next(3000) > 3000 && schedule.next(4900) < 0,
                    "Skip missed observations within the original timeout");
            }
            check(r.submit(link, 10130, 2100) && !r.submit(link, 10130, 2101) && r.accepted(r.id, 41),
                "One delayed link creates only one accepted request");
        }
        ControlRoute.CopyChannel never = new ControlRoute.CopyChannel();
        long elapsed = 0;
        int reads = 0;
        while ((elapsed = never.next(elapsed)) > 0) {
            check(++reads <= 5 && elapsed < 5000, "No indefinite clipboard polling");
        }
        check(reads > 1 && never.next(0) < 0, "A spent schedule cannot restart");
    }

    public static void main(String[] args) throws Exception {
        copyWindowTiming();
        combinedCopy();
        for (SourceControlCatalog.Source builtIn : SourceControlCatalog.sources()) {
            for (String id : SourceControlCatalog.workflows(builtIn.packageName)) {
                SourceControlCatalog.Workflow workflow = SourceControlCatalog.workflow(builtIn.packageName, id);
                check(workflow.flow.id.equals(id) && workflow.flow.resolver != null,
                    "defined workflow " + id);
                ControlRequest scoped = new ControlRequest(new Definition(builtIn.packageName,
                    id, workflow.flow.resolver, false, workflow.identity), "", 17, 0);
                check(scoped.arm(Step.SHARE, 1, 4000, 0) &&
                    scoped.dispatchOnce(scoped.generation(), 2) &&
                    scoped.arm(Step.COPY, 3, 4000, 2000) &&
                    scoped.needsLiveInstagramSelection() == SourceControlCatalog.INSTAGRAM.equals(builtIn.packageName) &&
                    scoped.dispatchOnce(scoped.generation(), 4) &&
                    !scoped.needsLiveInstagramSelection() &&
                    !scoped.fresh(1999) && scoped.fresh(2001) && !scoped.arm(Step.SHARE, 5, 4000, 0),
                    "one Share and a fresh Copy with no return to the source " + id);
            }
        }
        check(SourceControlCatalog.adapter(APP) == SourceControlCatalog.Adapter.PROFILE &&
            SourceControlCatalog.workflow(APP, "TIKTOK_STORY") == null, "ordinary apps cannot opt out");
        SourceControlCatalog.Workflow fresh = SourceControlCatalog.workflow(SourceControlCatalog.TIKTOK, "TIKTOK_STORY");
        ControlRequest tick = new ControlRequest(new Definition(SourceControlCatalog.TIKTOK,
            fresh.flow.id, fresh.flow.resolver, false, fresh.identity), MediaLinks.AMBIGUOUS, 1, 0);
        check(tick.expectedKey.isEmpty() && tick.arm(Step.SHARE, 1, 4000, 0) &&
            tick.dispatchOnce(tick.generation(), 2) && tick.arm(Step.COPY, 10, 4000, 2000) &&
            tick.dispatchOnce(tick.generation(), 11) && !tick.arm(Step.SHARE, 12, 4000, 0) &&
            tick.submit("https://www.tiktok.com/@example/video/7123456789123456789", 2050, 30),
            "one fresh Story link is sufficient");
        SourceControlCatalog.Workflow story = SourceControlCatalog.workflow(SourceControlCatalog.INSTAGRAM,
            "INSTAGRAM_STORY");
        ControlRequest once = new ControlRequest(new Definition(SourceControlCatalog.INSTAGRAM,
            story.flow.id, story.flow.resolver, false, story.identity), "", 2, 0);
        String first = InstagramStoryCurrent.canonical("creator",
            "https://www.instagram.com/stories/creator/4039520695896226266/?igsh=private");
        check(story.identity == SourceControlCatalog.Identity.ACCOUNT_STORY &&
            once.arm(Step.SHARE, 1, 4000, 0) && once.dispatchOnce(once.generation(), 2) &&
            once.arm(Step.COPY, 3, 4000, 2000) && once.dispatchOnce(once.generation(), 4) &&
            !once.arm(Step.SHARE, 5, 4000, 0) && once.submit(first, 2001, 6) &&
            !once.submit("https://www.instagram.com/stories/creator/4039520695896226267/", 2002, 7) &&
            MediaLinks.key(first).equals(once.payloadKey()), "one account-validated link survives Story advance");
        check(WorkflowDiscovery.timeline("Story 2 of 4") && WorkflowDiscovery.timeline("القصة ٢ من ٤") &&
            !WorkflowDiscovery.timeline("Story 6 of 4") && !WorkflowDiscovery.timeline("Story time"),
            "bounded local Story counter");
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
        String idOnly = MediaLinks.observedKey("Photo ID: 724");
        check(!idOnly.isEmpty() && MediaLinks.agrees(idOnly, "image:authority/images/724") &&
            !MediaLinks.agrees(idOnly, "image:authority/images/1724"), "explicit selected media ID");
        check(MediaLinks.AMBIGUOUS.equals(MediaLinks.observedKey("Post ID: 123 Photo ID: 234")) &&
            MediaLinks.AMBIGUOUS.equals(MediaLinks.observedKey("Photo ID: 725 content://authority/images/724")) &&
            MediaLinks.observedKey("Photo ID: 724 content://authority/images/724").equals("image:authority/images/724"),
            "compare independent identifier with URL");
        String selectedWeb = MediaLinks.observedKey("Picture https://unknown.example/item/10");
        check(selectedWeb.startsWith("web:") && !selectedWeb.contains("unknown"), "transient identity");
        ControlRequest noProvider = open(selectedWeb);
        check(!noProvider.submit("https://unknown.example/item/10", 1100, 150) &&
            "resolver_required".equals(noProvider.failure()), "matching UI evidence without provider");
        ControlRequest wrongWeb = open(selectedWeb);
        check(!wrongWeb.submit("https://unknown.example/item/11", 1100, 150) &&
            "media_changed".equals(wrongWeb.failure()), "wrong item without provider");
        check(MediaLinks.AMBIGUOUS.equals(MediaLinks.observedKey(
            "https://unknown.example/a https://unknown.example/b")), "competing unknown origins");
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
