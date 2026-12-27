package com.codex.mediadownloader;

import org.json.JSONException;
import static com.codex.mediadownloader.ApplicationProfile.*;
import static com.codex.mediadownloader.ApplicationProfileTest.*;

public final class ProfileHistoryTest {
    public static void main(String[] args) throws Exception {
        for (SourceControlCatalog.Source src : SourceControlCatalog.sources()) {
            boolean draft = src.packageName.equals(PublicSource.KWAI.packageName);
            ProfileHistory initial = new ProfileHistory(src.packageName);
            check(SourceControlCatalog.isDraft(src.packageName) == draft && initial.enabled != draft,
                "Only draft profiles start disabled");
            initial.enabled = !initial.enabled;
            check(ProfileHistory.load(src.packageName, initial.encode()).enabled == initial.enabled,
                "Remember an explicit selection independent of the profile default");
        }
        ProfileHistory history = new ProfileHistory(SOURCE);
        check(history.enabled, "User-added applications keep their default");
        ApplicationProfile profile = profile(SOURCE, 1, Screen.VIEWER);
        history.stage(profile, 10, false);
        ProfileHistory.Slot slot = history.screens.get("VIEWER");
        check(slot.selected(false) == null, "A candidate is not a verified active definition");
        slot.bind(profile, "A");
        check(!slot.finish("other", Kind.PHOTO, true, 10, 1, "device-a", ""), "wrong job");
        check(!slot.finish("A", Kind.PHOTO, false, 10, 1, "device-a", "saved"), "existing file");
        slot.bind(profile, "B");
        check(!slot.finish("B", Kind.VIDEO, true, 10, 1, "device-a", ""), "wrong kind");
        slot.bind(profile, "C");
        check(slot.finish("C", Kind.PHOTO, true, 10, 2, "device-a", ""), "first verified file");
        history.stage(profile(SOURCE, 2, Screen.FEED), 10, true);
        String stable = history.encode();
        check(!history.portable().encode().toString().contains("device-a"), "no device data");
        check(history.portable().flows.size() == 2, "active and incomplete definitions are portable");
        try { history.stage(profile, 10, true); throw new AssertionError("old revision"); }
        catch (JSONException expected) { }
        check(stable.equals(history.encode()), "bad input leaves previous state");
        ProfileHistory other = new ProfileHistory(SourceControlCatalog.TIKTOK);
        try {
            other.stage(profile(other.app, 1, Screen.FEED), 15, true);
            throw new AssertionError("compiled source");
        } catch (JSONException expected) { }
        ApplicationProfile update = profile(SOURCE, 3, Screen.VIEWER);
        history.stage(update, 10, true);
        slot.bind(update, "D");
        ProfileHistory interrupted = ProfileHistory.load(SOURCE, history.encode());
        slot = interrupted.screens.get("VIEWER");
        check(slot.active.revision == 1 && slot.candidate.revision == 3, "atomic update");
        check(slot.finish("D", Kind.PHOTO, true, 10, 3, "device-a", ""), "matching job");
        check(slot.active.revision == 3 && slot.previous.revision == 1, "working backup");
        slot.stage(slot.active);
        slot.bind(slot.candidate, "D-again");
        check(slot.finish("D-again", Kind.PHOTO, true, 10, 3, "device-a", ""), "retest");
        check(slot.previous.revision == 1, "retest must preserve rollback");
        check(!slot.failed(false, "missing_control", 10), "first failure");
        check(!slot.failed(false, "media_changed", 10), "changed media does not count");
        check(slot.failed(false, "missing_control", 10), "second failure");
        check(slot.selected(false).revision == 1 && slot.active.revision == 3, "provisional recovery");
        slot.bind(slot.candidate, "E");
        check(slot.finish("E", Kind.PHOTO, true, 10, 4, "device-a", ""), "real recovery");
        check(slot.active.revision == 1 && slot.previous.revision == 3, "rollback");
        check(slot.restore(10), "manual restore");
        slot.bind(slot.candidate, "F");
        check(slot.finish("F", Kind.PHOTO, true, 10, 5, "device-a", ""), "manual proof");
        check(slot.active.revision == 3 && interrupted.screens.get("FEED").candidate.revision == 2,
            "independent workflow");
        check(!slot.finish("F", Kind.PHOTO, true, 10, 6, "device-a", ""), "late callback");
        check(!slot.canRevalidate(1, Kind.PHOTO, 11, 11), "wrong revision");
        check(!slot.canRevalidate(3, Kind.VIDEO, 11, 11), "wrong kind");
        check(!slot.canRevalidate(3, Kind.PHOTO, 10, 11), "update during transfer");
        check(slot.canRevalidate(3, Kind.PHOTO, 11, 11), "active save on updated app");
        slot.revalidated(11, "device-a", 7);
        check(slot.sourceVersion == 11 && slot.previous.revision == 1 && slot.verifiedAt == 7,
            "revalidation keeps rollback history");
        slot.stage(slot.previous);
        check(!slot.canRevalidate(3, Kind.PHOTO, 11, 11), "pending change stays untested");
        check(slot.canCalibrate(3, Kind.PHOTO, 11, 11), "Active layout learns with separate draft");
        check(!slot.canCalibrate(1, Kind.PHOTO, 11, 11), "Draft cannot learn from an active job");
        slot.candidate = null;
        check(!slot.failed(false, "missing_control", 11) && slot.failed(false, "timeout", 11),
            "Begin provisional rollback");
        ProfileHistory reloaded = ProfileHistory.load(SOURCE, interrupted.encode());
        slot = reloaded.screens.get("VIEWER");
        check(slot.automatic && slot.restoring, "Automatic state persisted");
        slot.failed(true, "missing_control", 11);
        check(!slot.restoring && !slot.automatic && slot.candidate == null &&
            slot.active.revision == 3 && slot.previous.revision == 1, "Drop only failed automatic trial");
        check(!slot.failed(false, "missing_control", 11), "Never loop on failed recovery");
        slot.revalidated(11, "device-a", 8);
        check(!slot.failed(false, "timeout", 11) && slot.failed(false, "timeout", 11), "New failure streak");
        slot.bind(slot.candidate, "rollback-test");
        check(!slot.finish("rollback-test", Kind.PHOTO, false, 11, 9, "device-a", "interrupted") &&
            slot.candidate == null && slot.active.revision == 3, "Interrupted provisional save");
        check(slot.restore(11), "Manual restore still available");
        slot.failed(true, "cancelled", 11);
        check(slot.candidate != null && slot.candidate.revision == 1 && !slot.restoring,
            "Manual choice remains resumable");
        System.out.println("ProfileHistoryTest passed");
    }
}
