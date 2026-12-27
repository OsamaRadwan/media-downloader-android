package com.codex.mediadownloader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import static com.codex.mediadownloader.ApplicationProfile.*;
import static com.codex.mediadownloader.ApplicationProfileTest.check;
import static com.codex.mediadownloader.ControlRequest.Step;

public final class AutomaticProfileTest {
    private static String file(String relative) throws Exception {
        return new String(Files.readAllBytes(Paths.get("tests/fixtures/" + relative)), StandardCharsets.UTF_8);
    }
    private static String example(String name) throws Exception {
        return file("AutomaticProfiles/" + name + ".json");
    }
    private static JSONObject complete() throws Exception { return new JSONObject(example("complete")); }
    private static JSONObject first(JSONObject doc) throws Exception {
        return doc.getJSONArray("screens").getJSONObject(0);
    }
    private static void reject(String input) {
        try {
            parse(input);
            throw new AssertionError("Bad definition was accepted");
        } catch (JSONException wanted) { }
    }
    private static void portable() throws Exception {
        ApplicationProfile zero = parse(example("minimal"));
        check(zero.type == Type.MINIMAL && zero.flows.isEmpty() && zero.revision == 1 &&
            zero.id().equals("media.com.example.media"), "Minimal identity");
        ProfileHistory state = new ProfileHistory(zero.app);
        state.stage(zero, -1, true);
        state = ProfileHistory.load(zero.app, state.encode());
        ApplicationProfile exported = parse(state.portable().encode().toString());
        check(exported.type == Type.MINIMAL && exported.name.equals(zero.name) &&
            exported.flows.isEmpty() && state.enabled, "Minimal survives export before installation");
        JSONObject partial = new JSONObject(example("partial"));
        partial.remove("type");
        ApplicationProfile hints = parse(partial.toString());
        check(hints.type == Type.PARTIAL && hints.flows.size() == 2 &&
            hints.flows.get(0).selector(Step.SHARE).ids().size() == 2, "Inferred partial");
        state.stage(hints, 1, true);
        String frozen = state.encode();
        state = ProfileHistory.load(zero.app, frozen);
        check(state.screens.size() == 2 && state.screens.containsKey("home") &&
            state.screens.containsKey("following") && state.family("following") == Screen.FEED,
            "Separate workflows in the same family");
        check(state.type == Type.MINIMAL, "Learning or additive hints must preserve original type");
        String round = state.portable().encode().toString();
        check(parse(round).flows.size() == 2 && !round.contains("device") && !round.contains("verified") &&
            !round.contains("request") && !round.contains("coordinates"), "Incomplete export");
        JSONObject change = new JSONObject(example("partial")).put("revision", 4);
        change.getJSONArray("screens").remove(1);
        first(change).remove("controls");
        first(change).put("resolver", "NOT_INSTALLED");
        state.stage(parse(change.toString()), 1, true);
        Flow f = state.screens.get("home").candidate.flow();
        check(f.resolver == null && f.provider.equals("NOT_INSTALLED") && f.selector(Step.SHARE).ids().size() == 2 &&
            state.screens.get("following").candidate.revision == 2, "Preserve partial knowledge");
        String stable = state.encode();
        try {
            state.stage(parse(example("partial")), 1, true);
            throw new AssertionError("Stale partial update");
        } catch (JSONException expected) { }
        check(stable.equals(state.encode()), "Atomic update");
        change.put("replace", true).put("revision", 5).put("exclude", new JSONArray().put("STORY"));
        state.stage(parse(change.toString()), 1, true);
        check(state.screens.get("home").candidate.flow().controls.isEmpty() &&
            state.screens.containsKey("following") && state.excluded("another", Screen.STORY),
            "Replace only the listed workflow");
        change.put("revision", 6).put("remove", new JSONArray().put("following"));
        state.stage(parse(change.toString()), 1, true);
        check(state.screens.size() == 1, "Explicit removal");
    }

    private static void scope() throws Exception {
        ApplicationProfile full = parse(example("complete"));
        check(full.type == Type.COMPLETE && full.flows.size() == 3 &&
            full.flows.get(0).controls.get(Step.SHARE).id.isEmpty() &&
            full.flows.get(0).covers(Kind.VIDEO) && full.flows.get(0).covers(Kind.PHOTO),
            "Semantic Complete profile");
        check(parse(full.encode().toString()).scope.equals(full.scope), "Complete round trip");
        JSONObject bad = complete();
        first(bad).getJSONArray("controls").remove(1);
        try {
            parse(bad.toString());
            throw new AssertionError("Incomplete route");
        } catch (JSONException wanted) { check(ProfileSchema.INCOMPLETE.equals(wanted.getMessage()), "Clear error"); }
        reject(complete().put("scope", new JSONArray()).toString());
        reject(complete().put("exclude", new JSONArray().put("STORY")).toString());
        reject(complete().put("replace", "true").toString());
        for (String field : new String[]{"mediaTypes", "ownership", "route", "controls"}) {
            bad = complete();
            first(bad).remove(field);
            reject(bad.toString());
        }
        for (String[] pair : new String[][]{{"id", "stories"}, {"layout", "FIXED_VIEWER"},
                {"ownership", "VIEWER"}, {"id", "home|stats"}, {"route", "RUN_SCRIPT"},
                {"media", "another.app:id/picture"}, {"marker", "https://secret"}, {"password", "data"}}) {
            bad = complete();
            first(bad).put(pair[0], pair[1]);
            reject(bad.toString());
        }
        for (String[] pair : new String[][]{{"role", "REVEAL"}, {"expect", "SHARE"}, {"method", "STATIC"},
                {"method", "TAP"}, {"x", "2"}, {"parent", "other:id/test"}}) {
            bad = complete();
            first(bad).getJSONArray("controls").getJSONObject(0).put(pair[0], pair[1]);
            reject(bad.toString());
        }
        reject(example("minimal").replace("\"name\":", "\"name\":\"x\",\"name\":"));
        reject(example("minimal").replace("\"package\":", "\"script\":\"test\",\"package\":"));
        reject(example("minimal").replace("Example Media App", "https://private.example/"));
        reject(complete().put("schema", 3).toString());
        reject(complete().put("revision", 0).toString());
    }

    private static void migration() throws Exception {
        String old = file("PrismGallery/meadow-v1.json");
        String app = "org.meadow.frames";
        JSONObject row = new JSONObject().put("active", new JSONObject(old).put("revision", 3))
            .put("previous", new JSONObject(old)).put("candidate", new JSONObject(old).put("revision", 4))
            .put("verified", 995).put("sourceVersion", 9).put("device", "device-A").put("request", "R-1");
        JSONObject record = new JSONObject().put("store", 1).put("app", app).put("enabled", false)
            .put("screens", new JSONObject().put("VIEWER", row));
        ProfileHistory h = ProfileHistory.load(app, record.toString());
        check(new JSONObject(h.encode()).getInt("store") == 2, "Migration format");
        h = ProfileHistory.load(app, h.encode());
        ProfileHistory.Slot slot = h.screens.get("VIEWER");
        check(!h.enabled && h.name.equals("Meadow Frames") && slot.active.revision == 3 &&
            slot.previous.revision == 1 && slot.candidate.revision == 4 && slot.request.equals("R-1") &&
            slot.sourceVersion == 9 && slot.device.equals("device-A") && slot.active.flow().kind == Kind.PHOTO &&
            slot.active.flow().id.equals("VIEWER"), "Legacy identity, trial, verification and rollback retained");
        check(!h.portable().encode().toString().contains("device-A"), "No local scope in export");
    }
    private static void progress() throws Exception {
        WorkflowProgress knowledge = new WorkflowProgress();
        java.util.List<Step> transitions = java.util.Collections.singletonList(Step.SHARE);
        check(knowledge.observe(Kind.PHOTO, WorkflowProgress.Level.OBSERVED,
            java.util.Collections.emptyList(), null), "First observation");
        check(knowledge.transitions.isEmpty(), "No confirmed action on observation");
        check(knowledge.observe(Kind.PHOTO, WorkflowProgress.Level.ACTION, transitions, null),
            "A verified menu transition");
        check(!knowledge.observe(Kind.PHOTO, WorkflowProgress.Level.ACTION, transitions, null),
            "Idempotent callbacks");
        knowledge.observe(Kind.PHOTO, WorkflowProgress.Level.PAYLOAD, transitions, null);
        knowledge.problem("resolver_required");
        knowledge = new WorkflowProgress(knowledge.encode());
        check(knowledge.highest() == WorkflowProgress.Level.PAYLOAD &&
            knowledge.phase == WorkflowProgress.Phase.PROVIDER &&
            !knowledge.anyCurrent(10, "phone"), "Missing provider keeps the route provisional");
        knowledge.verified(Kind.PHOTO, 10, "phone", 11, MediaLinks.Resolver.SHARED_IMAGE);
        knowledge.problem("extraction_failed");
        check(knowledge.current(Kind.PHOTO, 10, "phone") && !knowledge.current(Kind.VIDEO, 10, "phone") &&
            !knowledge.current(Kind.PHOTO, 11, "phone") && !knowledge.current(Kind.PHOTO, 10, "other"),
            "Per-kind, per-device and per-version");
        knowledge.verified(Kind.VIDEO, 10, "phone", 12, MediaLinks.Resolver.INSTAGRAM);
        knowledge = new WorkflowProgress(knowledge.encode());
        check(knowledge.current(Kind.PHOTO, 10, "phone") && knowledge.current(Kind.VIDEO, 10, "phone") &&
            !knowledge.current(Kind.ALBUM, 10, "phone"), "Independent evidence");
        for (String code : new String[]{"resolver_required", "extraction_failed", "transfer_failed", "saved", "active"})
            check(!ProfileHistory.Slot.isControlFailure(code), "UI rollback after " + code);
    }
    private static void structuralIdentity() throws Exception {
        ApplicationProfile p = parse(example("complete"));
        Flow detail = p.flows.get(1);
        String media = p.app + ":id/media";
        java.util.Set<String> visible = java.util.Collections.emptySet();
        WorkflowDiscovery.Structure anonymous = new WorkflowDiscovery.Structure(Screen.VIEWER, p.app);
        WorkflowDiscovery.Structure named = new WorkflowDiscovery.Structure(Screen.VIEWER, p.app);
        WorkflowDiscovery.Structure list = new WorkflowDiscovery.Structure(Screen.VIEWER, p.app);
        anonymous.add("ImageView", "", false);
        named.add("ImageView", media, false);
        list.add("ImageView", "", false);
        anonymous.add("ViewGroup", "", false);
        named.add("ViewGroup", p.app + ":id/panel", false);
        list.add("ViewGroup", "", true);
        check(anonymous.key().equals(named.key()) && !named.key().equals(list.key()),
            "Presence of IDs is separate from path and scrolling evidence");
        WorkflowDiscovery a = new WorkflowDiscovery(Screen.VIEWER, Ownership.VIEWER, Kind.PHOTO,
            "", "", "", anonymous, visible);
        WorkflowDiscovery b = new WorkflowDiscovery(Screen.VIEWER, Ownership.VIEWER, Kind.PHOTO,
            media, "", "", named, visible);
        Flow initial = a.fill(detail);
        check(b.rank(initial) > 0 && a.rank(b.fill(detail)) > 0, "Gained or lost IDs retain scope");
        check(b.choose(java.util.Collections.singletonList(initial),
            java.util.Collections.singleton(detail.id)) == WorkflowDiscovery.EXCLUDED,
            "Gaining IDs cannot defeat exclusion");
        Definition legacy = initial.edit();
        legacy.structure = anonymous.legacy();
        check(b.rank(legacy.build()) > 0 && a.rank(legacy.build()) > 0, "Unlabelled v1 fingerprint");
        legacy.structure = list.key();
        check(b.rank(legacy.build()) == 0, "An unrelated path cannot take over the supplied profile");
        Definition duplicate = initial.edit();
        duplicate.id = "second";
        check(b.choose(java.util.Arrays.asList(initial, duplicate.build()), visible) ==
            WorkflowDiscovery.AMBIGUOUS, "Identical semantic paths still require disambiguation");
        check(b.choose(java.util.Arrays.asList(b.fill(detail), duplicate.build()), visible) == 0,
            "Matching resource evidence selects the intended owner");
        check(WorkflowDiscovery.timeline("Story 𝟙/𝟠") && WorkflowDiscovery.timeline("قصة ٢ من ٨") &&
            !WorkflowDiscovery.timeline("Story 𝟡/𝟛"), "Unicode Story positions");
    }

    private static void discovery() throws Exception {
        ApplicationProfile p = parse(example("partial"));
        String anchor = p.app + ":id/following";
        java.util.Set<String> visible = java.util.Collections.singleton(anchor);
        WorkflowDiscovery named = new WorkflowDiscovery(Screen.FEED, Ownership.ROW, Kind.PHOTO,
            "media", "card", anchor, "s1-c001c001", visible);
        check(named.choose(p.flows, java.util.Collections.emptySet()) == 1, "specific marker wins");
        check(named.choose(p.flows, java.util.Collections.singleton("following")) == WorkflowDiscovery.EXCLUDED,
            "excluded marker cannot fall through");
        check(named.choose(p.flows, java.util.Collections.singleton("FEED")) == WorkflowDiscovery.EXCLUDED,
            "whole family exclusion");
        check(named.choose(java.util.Arrays.asList(p.flows.get(1), p.flows.get(1)),
            java.util.Collections.emptySet()) == WorkflowDiscovery.AMBIGUOUS, "ambiguous matches");
        Flow learned = named.newFlow("friends");
        WorkflowDiscovery other = new WorkflowDiscovery(Screen.FEED, Ownership.ROW, Kind.PHOTO,
            "media", "card", p.app + ":id/other", "s1-c001c001", java.util.Collections.emptySet());
        check(other.rank(learned) == 0 && named.rank(learned) > 0, "distinct feeds");
        Definition live = p.flows.get(1).edit();
        live.layout = Layout.LIVE;
        Flow declared = parse(p.only(live.build()).encode().toString()).flow();
        check(named.fill(declared).layout == Layout.LIVE, "explicit live selection preserved");
        ProfileHistory h = new ProfileHistory(p.app);
        JSONObject partial = new JSONObject(example("partial")).put("minVersion", 3).put("maxVersion", 20)
            .put("exclude", new JSONArray().put("following"));
        h.stage(parse(partial.toString()), 12, true);
        ProfileHistory.Slot unchanged = h.screens.get("following");
        long previous = unchanged.editId;
        JSONObject update = new JSONObject(example("partial")).put("revision", 3).put("replace", true);
        update.getJSONArray("screens").remove(1);
        h.stage(parse(update.toString()), 12, true);
        check(h.minVersion == 3 && h.maxVersion == 20 && h.excluded("following", Screen.FEED) &&
            previous == unchanged.editId, "omitted app options and independent slot need no reset");
        update.put("revision", 4).put("exclude", new JSONArray());
        h.stage(parse(update.toString()), 12, true);
        check(!h.excluded("following", Screen.FEED) && previous != unchanged.editId, "explicit exclusion change");
    }

    private static void adaptation() throws Exception {
        ApplicationProfile profile = parse(example("complete"));
        ProfileHistory h = new ProfileHistory(profile.app);
        h.stage(profile, 10, true);
        ProfileHistory.Slot home = h.screens.get("home");
        ApplicationProfile first = home.candidate;
        java.util.Map<Step, Selector> observed = new java.util.EnumMap<>(Step.class);
        observed.put(Step.SHARE, new Selector(profile.app + ":id/share", profile.app + ":id/tools"));
        observed.put(Step.COPY, new Selector(profile.app + ":id/copy", ""));
        Flow a = first.flow().observed(ControlRoute.SHARE_COPY, MediaLinks.Resolver.SHARED_IMAGE, Kind.PHOTO,
            profile.app + ":id/photo", "", observed);
        home.bind(first.only(a), "first", 10);
        check(home.finish("first", Kind.PHOTO, true, 10, 12, "one", ""), "first active");
        check(!home.repair(a), "unchanged route does not create a draft");
        observed.put(Step.SHARE, new Selector(profile.app + ":id/new_share", profile.app + ":id/bar"));
        Flow b = a.observed(ControlRoute.SHARE_COPY, MediaLinks.Resolver.SHARED_IMAGE, Kind.PHOTO,
            a.media, a.container, observed);
        check(home.repair(b) && home.active.revision == 3 && home.candidate.revision == 4 &&
            home.candidate.flow().origin == Origin.REPAIRED &&
            home.draft.highest() == WorkflowProgress.Level.NONE, "independent repaired definition");
        home.bind(home.candidate, "trial", 10);
        h = ProfileHistory.load(profile.app, h.encode());
        home = h.screens.get("home");
        check(!home.finish("trial", Kind.PHOTO, true, 11, 13, "one", "") && home.active.revision == 3,
            "version changed during a job");
        check(home.repair(b) && home.candidate.revision == 4, "reuse same pending variant");
        home.bind(home.candidate, "late", 11);
        long generation = home.editId;
        home.invalidate();
        check(home.editId != generation && !home.finish("late", Kind.PHOTO, true, 11, 14, "one", "") &&
            home.active.revision == 3, "invalidated capture cannot apply");
        home.bind(home.candidate, "transfer", 11);
        check(!home.finish("transfer", Kind.PHOTO, false, 11, 15, "one", "transfer_failed") &&
            home.active.revision == 3 && home.consecutive == 0, "failed candidate protected");
        home.bind(home.candidate, "new", 11);
        check(home.finish("new", Kind.PHOTO, true, 11, 16, "one", "") &&
            home.previous.revision == 3 && home.active.revision == 4 &&
            !home.active.flow().needsRepair(a) && !home.verified.current(Kind.VIDEO, 11, "one"),
            "prior selector revalidated without another revision");
        check(home.restore(11) && !home.repair(a), "explicit restore takes precedence");
        check(h.screens.get("detail").candidate.revision == 3 && parse(h.portable().encode().toString())
            .type == Type.COMPLETE, "unrelated workflow and declaration intact");
    }

    private static void returningSource() throws Exception {
        for (ControlTargeting.Method requested : ControlTargeting.Method.values()) {
            boolean row = requested == ControlTargeting.Method.ANCHORED;
            JSONObject document = new JSONObject(example("complete"));
            JSONObject screen = document.getJSONArray("screens").getJSONObject(row ? 0 : 1);
            screen.put("layout", row ? "MOVING_ROW" : "FIXED_VIEWER");
            screen.getJSONArray("controls").getJSONObject(0).put("method", requested.name());
            ApplicationProfile p = parse(document.toString());
            String key = screen.getString("id"), prefix = p.app + ":id/";
            ProfileHistory history = new ProfileHistory(p.app);
            history.stage(p, 10, true);
            ProfileHistory.Slot slot = history.screens.get(key);
            java.util.Map<Step, Selector> live = new java.util.EnumMap<>(Step.class);
            live.put(Step.SHARE, new Selector(prefix + "share", prefix + "tools"));
            live.put(Step.COPY, new Selector(prefix + "copy", ""));
            Flow direct = slot.candidate.flow().observed(ControlRoute.SHARE_COPY,
                MediaLinks.Resolver.SHARED_IMAGE, Kind.PHOTO, prefix + "photo", "", live);
            slot.bind(slot.candidate.only(direct), "original", 10);
            check(slot.finish("original", Kind.PHOTO, true, 10, 13, "one", ""), "verified source");
            live.put(Step.MORE, new Selector(prefix + "more", prefix + "tools"));
            live.put(Step.SHARE, new Selector(prefix + "sheet_share", prefix + "sheet"));
            Flow sheet = direct.observed(ControlRoute.MORE_SHARE_COPY,
                MediaLinks.Resolver.SHARED_IMAGE, Kind.PHOTO, "", "", live);
            check(slot.repair(sheet) && slot.candidate.flow().targeting(Step.SHARE) ==
                ControlTargeting.Method.DYNAMIC, "secondary actions always use the current menu");
            slot.bind(slot.candidate, "sheet", 10);
            check(slot.finish("sheet", Kind.PHOTO, true, 10, 14, "one", ""), "menu verified");
            slot = ProfileHistory.load(p.app, history.encode()).screens.get(key);
            live.remove(Step.MORE);
            live.put(Step.SHARE, new Selector(prefix + "replacement", prefix + "new_bar"));
            live.put(Step.VIA, new Selector(prefix + "share_via", ""));
            Flow back = slot.active.flow().observed(ControlRoute.SHARE_VIA_COPY,
                MediaLinks.Resolver.SHARED_IMAGE, Kind.PHOTO, "", "", live);
            if (requested != ControlTargeting.Method.DYNAMIC) {
                ProfileHistory.Slot other = ProfileHistory.load(p.app, history.encode()).screens.get(key);
                Definition changed = back.edit();
                changed.layout = Layout.LIVE;
                check(other.repair(changed.build()) && other.candidate.flow().targeting(Step.SHARE) ==
                    ControlTargeting.Method.DYNAMIC, "do not transplant a preference into another layout");
            }
            check(slot.repair(back), "stage a return to the source action");
            Flow revised = slot.candidate.flow();
            check(revised.targeting(Step.SHARE) == requested,
                "Returning from a menu must preserve the previous source policy " + requested);
            check(revised.selector(Step.SHARE).id.equals(prefix + "replacement") &&
                revised.selector(Step.SHARE).parent.equals(prefix + "new_bar") &&
                revised.targeting(Step.VIA) == ControlTargeting.Method.DYNAMIC &&
                slot.draft.highest() == WorkflowProgress.Level.NONE &&
                slot.candidate.revision > slot.active.revision && slot.active.flow().route == ControlRoute.MORE_SHARE_COPY,
                "keep fresh controls and separate confirmation evidence");
        }
    }

    private static void payloads() throws Exception {
        ApplicationProfile full = parse(example("complete"));
        Flow screen = full.flows.get(0).observed(ControlRoute.SHARE_COPY, MediaLinks.Resolver.SHARED_IMAGE,
            Kind.PHOTO, "", "", java.util.Collections.emptyMap());
        String image = "content://com.example.media.pictures/album/12";
        String clip = "https://www.facebook.com/Telescope/posts/98765432/";
        check(screen.permits(Kind.PHOTO, image, "shared_image") &&
            screen.permits(Kind.VIDEO, clip, "facebook") &&
            screen.permits(Kind.ALBUM, clip, "facebook"), "Handler follows each actual payload");
        check(!screen.permits(Kind.VIDEO, image, "shared_image") &&
            !screen.permits(Kind.ALBUM, image, "shared_image") &&
            !screen.permits(Kind.PHOTO, clip, "instagram") &&
            !screen.permits(Kind.AUTO, clip, "facebook") &&
            !screen.permits(Kind.PHOTO, "https://unknown.example/media", "facebook"),
            "Fresh handler and result must agree");
        Flow photo = draft(full.app, full.name, 1, Screen.VIEWER, Kind.PHOTO, ControlRoute.SHARE_COPY).flow();
        check(!photo.permits(Kind.VIDEO, clip, "facebook"), "Preserve supplied media scope");
        check(ControlRoute.SHARE_RECEIVE.onSharesheet(Step.SHARE) == Step.RECEIVE &&
            ControlRoute.MORE_SHARE_RECEIVE.onSharesheet(Step.SHARE) == Step.RECEIVE &&
            ControlRoute.AUTO.onSharesheet(Step.SHARE) == Step.RECEIVE &&
            ControlRoute.AUTO.onSharesheet(Step.VIA) == Step.RECEIVE &&
            ControlRoute.SHARE_COPY.onSharesheet(Step.SHARE) == Step.COPY,
            "Never substitute system Copy for a destination");
    }

    private static void chooserTiming() {
        long elapsed = 0;
        for (int miss = 0; miss < 6; miss++) {
            long delay = ControlRoute.destinationDelay(Step.RECEIVE, "not_visible", miss, 4000 - elapsed);
            check(delay >= 100 && delay <= 500, "Bound missing-destination work");
            elapsed += delay;
        }
        check(elapsed == 2200 && ControlRoute.destinationDelay(Step.RECEIVE,
            "not_visible", 6, 4000) == 0, "Settle a late destination without unlimited polling");
        check(ControlRoute.destinationDelay(Step.RECEIVE, "not_visible", 3, 350) == 150 &&
            ControlRoute.destinationDelay(Step.RECEIVE, "not_visible", 0, 299) == 0,
            "Retain time for validation and manual fallback within this action");
        for (String reason : new String[]{"competing", "unverified", "incomplete", "identity_unavailable",
                "target_obscured", ""})
            check(ControlRoute.destinationDelay(Step.RECEIVE, reason, 0, 4000) == 0,
                "No retry on a collision, invalid identity or visible target");
        check(ControlRoute.destinationDelay(Step.COPY, "not_visible", 0, 4000) == 0 &&
            ControlRoute.destinationDelay(null, "not_visible", 0, 4000) == 0, "Only a receiver may wait");
    }

    public static void main(String[] args) throws Exception {
        portable();
        scope();
        migration();
        progress();
        discovery();
        structuralIdentity();
        adaptation();
        returningSource();
        payloads();
        chooserTiming();
        System.out.println("AutomaticProfileTest passed");
    }
}
