package com.codex.mediadownloader;

import static com.codex.mediadownloader.ControlTargeting.*;

public final class ControlTargetingTest {
    private static final Box WINDOW = new Box(0, 0, 1080, 2400);
    private static int sequence;

    static class Screen implements Lookup {
        int top = 100, x = 900, version = 4, scans, narrow, clicks;
        boolean fixed, complete = true, identified = true, same = true, clear = true;
        boolean missing, narrowMiss;
        String config = "phone1-en-420", structure = "toolbar-share", id = "share";
        Screen(boolean fixed) { this.fixed = fixed; }
        Frame frame() { return new Frame(config, version, WINDOW, fixed, !fixed); }
        Live read() {
            return new Live(frame(), structure, id, new Box(x, top + 10, 72, 72),
                "actions", new Box(10, top, 1040, 110), complete, identified, same, clear);
        }
        @Override public Live narrow(Probe probe) {
            narrow++;
            return narrowMiss || missing || !id.equals(probe.selector) ? null : read();
        }
        @Override public Live discover() {
            scans++;
            return missing ? null : read();
        }
        boolean dispatch(Decision selected) {
            if (!selected.stillValid(read())) return false;
            clicks++;
            return true;
        }
    }

    public static void main(String[] args) throws Exception {
        Box button = new Box(824, 215, 162, 84);
        Box partial = new Box(800, 253, 100, 100);
        check(button.intersects(partial) && partial.intersects(button), "Partial cover from either side");
        check(button.intersects(WINDOW) && button.intersects(button), "Full cover or overlapping tiles");
        check(!button.intersects(new Box(986, 215, 80, 84)), "Adjacent tiles only touch");
        check(!button.intersects(new Box(824, 299, 162, 84)), "Adjacent rows only touch");
        check(!button.intersects(null) && !button.intersects(new Box(828, 220, 0, 12)), "Empty surface");
        check(button.aboveBackground(WINDOW, 3, 2, true), "Direct tool above photo");
        check(!button.aboveBackground(WINDOW, 2, 3, true), "Tool behind cover");
        check(!button.aboveBackground(WINDOW, 3, 3, true), "Equal order");
        check(!button.aboveBackground(WINDOW, 3, 0, true), "Unknown order");
        check(!button.aboveBackground(button, 3, 1, true), "Stacked peer buttons");
        check(!button.aboveBackground(WINDOW, 3, 1, false), "Never relax gesture checks");
        independence();
        missingScope();
        mixed();
        layout();
        failures();
        verifiedReentry();
        rememberedFallback();
        System.out.println("ControlTargetingTest passed");
    }

    private static Decision locate(ControlTargeting engine, Screen screen) {
        return engine.locate(screen.frame(), screen);
    }
    private static void verify(ControlTargeting engine, Screen screen, String item, Method method) {
        Decision d = locate(engine, screen);
        check(d.method == method && screen.dispatch(d), "Expected " + method + " got " + d.method);
        engine.outcome(d, "req" + ++sequence, item, true, 200, sequence);
    }
    private static void missingScope() throws Exception {
        check(scope("build", null).isEmpty() && scope("build", " ").isEmpty(),
            "Build fingerprint alone cannot identify a phone");
        check(!scope("build", "one").isEmpty() && !scope("build", "one").equals(scope("build", "two")),
            "Identical builds on different devices keep separate scope");
        ControlTargeting policy = new ControlTargeting();
        Screen known = new Screen(true);
        verify(policy, known, "one", Method.DYNAMIC);
        verify(policy, known, "two", Method.DYNAMIC);
        verify(policy, known, "three", Method.STATIC);
        String saved = policy.geometry();
        Screen unknown = new Screen(true) {
            @Override Frame frame() {
                // Even an otherwise identical runtime configuration cannot opt
                // into saved geometry while the device identity is unavailable.
                return new Frame(config, version, WINDOW, true, true, false);
            }
        };
        verify(policy, unknown, "live", Method.DYNAMIC);
        check(unknown.narrow == 0 && saved.equals(policy.geometry()), "Unknown device kept live-only");
        verify(policy, known, "back", Method.STATIC);
    }

    private static void independence() throws Exception {
        ControlTargeting engine = new ControlTargeting();
        Screen screen = new Screen(true);
        for (int i = 0; i < 6; i++) verify(engine, screen, "private-item-A", Method.DYNAMIC);
        Decision second = locate(engine, screen);
        engine.outcome(second, "req1", "item-B", true, 10, 0);
        engine.outcome(second, "new-delivery", "item-C", true, 10, 0);
        check(locate(engine, screen).method == Method.DYNAMIC, "Replays cannot promote");
        verify(engine, screen, "item-B", Method.DYNAMIC);
        int scans = screen.scans;
        verify(engine, screen, "item-C", Method.STATIC);
        check(screen.narrow == 1 && screen.scans == scans, "Static cannot run broad discovery first");
        check(!engine.geometry().contains("item-A") && !engine.metrics().contains("req1"),
            "Item and request evidence is transient");
        ControlTargeting restored = new ControlTargeting(2, engine.geometry(), engine.metrics());
        verify(restored, screen, "D", Method.STATIC);
        Frame keyboard = new Frame("keyboard", 4, WINDOW, false, false, false);
        Screen popover = new Screen(false) {
            @Override Frame frame() { return keyboard; }
        };
        verify(restored, popover, "IME", Method.DYNAMIC);
        check(restored.size() == 1, "Transient windows never evict verified layouts");
        ControlTargeting strict = new ControlTargeting(3, "", "");
        for (String item : new String[]{"first", "second", "third"})
            verify(strict, screen, item, Method.DYNAMIC);
        verify(strict, screen, "fourth", Method.STATIC);
        check(new ControlTargeting(2, "{bad", "").size() == 0, "Incomplete storage");
        Screen sameAnchor = new Screen(false);
        ControlTargeting row = new ControlTargeting();
        verify(row, sameAnchor, "A", Method.DYNAMIC);
        verify(row, sameAnchor, "B", Method.DYNAMIC);
        check(locate(row, sameAnchor).method == Method.DYNAMIC, "A row must actually move");
    }

    private static void mixed() {
        ControlTargeting toolbar = new ControlTargeting(), row = new ControlTargeting();
        Screen pinned = new Screen(true), feed = new Screen(false);
        for (String item : new String[]{"A", "B"}) {
            feed.top += 140;
            verify(toolbar, pinned, item, Method.DYNAMIC);
            verify(row, feed, item, Method.DYNAMIC);
        }
        int scans = feed.scans;
        feed.top += 120;
        verify(row, feed, "C", Method.ANCHORED);
        check(feed.scans == scans && feed.narrow == 1, "Anchored action must use narrow lookup");
        verify(toolbar, pinned, "C", Method.STATIC);
        Decision selected = locate(row, feed);
        feed.top += 12;
        check(!feed.dispatch(selected), "Anchor moved after lookup");
        feed.complete = false;
        check(locate(row, feed).method == Method.DYNAMIC, "Clipped or incomplete anchor");
        feed.complete = true;
        feed.x -= 240;
        check(locate(row, feed).method == Method.DYNAMIC, "Control moved inside row");
        Screen menu = new Screen(false);
        menu.complete = false;
        menu.x = 30;
        ControlTargeting copy = new ControlTargeting();
        verify(copy, menu, "A", Method.DYNAMIC);
        menu.x = 820;
        verify(copy, menu, "B", Method.DYNAMIC);
        check(locate(copy, menu).method == Method.DYNAMIC, "Changing menu stays live");
    }

    private static void layout() throws Exception {
        ControlTargeting engine = new ControlTargeting();
        Screen screen = new Screen(true);
        verify(engine, screen, "1", Method.DYNAMIC);
        verify(engine, screen, "2", Method.DYNAMIC);
        screen.structure = "new-order";
        screen.id = "share_new";
        screen.x -= 100;
        Decision changed = locate(engine, screen);
        check(changed.method == Method.DYNAMIC && changed.recovered && changed.probes == 1,
            "Same version relocation");
        engine.outcome(changed, "bad", "bad", false, 100, 1);
        check(engine.size() == 1, "Failure cannot train");
        verify(engine, screen, "3", Method.DYNAMIC);
        verify(engine, screen, "4", Method.DYNAMIC);
        verify(engine, screen, "5", Method.STATIC);
        screen = new Screen(true);
        Decision back = locate(engine, screen);
        check(back.method == Method.STATIC && back.probes == 2 && screen.scans == 0, "A B A");
        screen.version++;
        verify(engine, screen, "6", Method.DYNAMIC);
        verify(engine, screen, "7", Method.STATIC);
        for (String variant : new String[]{"rtl", "font", "split", "rotation", "ime", "cutout",
                "new-device", "density", "resized"}) {
            screen.config = variant;
            verify(engine, screen, variant, Method.DYNAMIC);
        }
        check(engine.size() == MAX_VARIANTS, "Bounded history");
        check(!engine.geometry().isEmpty(), "Serializable");
    }

    private static void rememberedFallback() throws Exception {
        ControlTargeting policy = new ControlTargeting();
        Screen button = new Screen(true);
        verify(policy, button, "first", Method.DYNAMIC);
        verify(policy, button, "second", Method.DYNAMIC);
        for (int change = 0; change < 3; change++) {
            if (change != 1) button.id = "new" + change;
            if (change != 0) button.x -= 92;
            String original = policy.geometry();
            Decision first = locate(policy, button);
            check(first.allowed() && first.recovered && first.method == Method.DYNAMIC,
                "A changed ID or position must trigger a live fallback");
            policy.outcome(first, "wrong", "wrong", false, 100, 1);
            check(policy.geometry().equals(original), "Rejected payload cannot replace a known target");
            verify(policy, button, "A" + change, Method.DYNAMIC);
            check(policy.geometry().contains(button.id), "First success saves the new selector");
            check(locate(policy, button).method == Method.DYNAMIC, "One success cannot activate coordinates");
            verify(policy, button, "B" + change, Method.DYNAMIC);
            policy = new ControlTargeting(2, policy.geometry(), policy.metrics());
            int scans = button.scans;
            Decision restored = locate(policy, button);
            check(restored.method == Method.STATIC && restored.probes == 1 && button.scans == scans &&
                button.dispatch(restored), "Restored selector and verified bounds used first");
        }
    }

    private static void failures() {
        ControlTargeting engine = new ControlTargeting();
        Screen screen = new Screen(true);
        verify(engine, screen, "1", Method.DYNAMIC);
        verify(engine, screen, "2", Method.DYNAMIC);
        int before = screen.clicks;
        Decision stable = locate(engine, screen);
        screen.identified = false;
        check(!screen.dispatch(stable) && !locate(engine, screen).allowed(), "Replaced by Delete");
        screen.identified = true;
        screen.same = false;
        check(!screen.dispatch(stable) && !locate(engine, screen).allowed(), "Recycled item");
        screen.same = true;
        screen.clear = false;
        check(!screen.dispatch(stable) && !locate(engine, screen).allowed(), "Dialog");
        screen.clear = true;
        screen.missing = true;
        check(!locate(engine, screen).allowed() && screen.clicks == before, "Zero speculative taps");
        screen.missing = false;
        for (int i = 0; i < 2; i++) {
            Decision failed = locate(engine, screen);
            engine.outcome(failed, "failed" + i, "bad", false, 200, i);
        }
        check(locate(engine, screen).method == Method.DYNAMIC, "Suppress repeated failures");
        screen.version++;
        verify(engine, screen, "3", Method.DYNAMIC);
        check(locate(engine, screen).method == Method.STATIC, "Eligible after revalidation");
        ControlTargeting slow = new ControlTargeting();
        verify(slow, screen, "A", Method.DYNAMIC);
        verify(slow, screen, "B", Method.DYNAMIC);
        for (int i = 0; i < 2; i++)
            slow.outcome(locate(slow, screen), "slow" + i, "C", true, 9000, i);
        check(locate(slow, screen).method == Method.DYNAMIC, "Prefer faster validated selector");
    }
    private static void verifiedReentry() {
        Screen viewer = new Screen(true);
        ControlTargeting engine = new ControlTargeting();
        verify(engine, viewer, "A", Method.DYNAMIC);
        verify(engine, viewer, "B", Method.DYNAMIC);
        for (int i = 0; i < 2; ++i)
            engine.outcome(locate(engine, viewer), "bad-" + i, "", false, 400, i);
        for (int i = 0; i < 4; ++i) verify(engine, viewer, "same", Method.DYNAMIC);
        check(locate(engine, viewer).method == Method.DYNAMIC, "Repeated content cannot end suppression");
        verify(engine, viewer, "independent", Method.DYNAMIC);
        check(locate(engine, viewer).method == Method.STATIC, "Independent live proof permits re-entry");

        ControlTargeting offset = new ControlTargeting();
        Screen row = new Screen(false);
        verify(offset, row, "1", Method.DYNAMIC);
        row.top += 180;
        verify(offset, row, "2", Method.DYNAMIC);
        for (int i = 0; i < 2; ++i)
            offset.outcome(locate(offset, row), "lost-" + i, "", false, 100, i);
        verify(offset, row, "3", Method.DYNAMIC);
        verify(offset, row, "4", Method.DYNAMIC);
        check(locate(offset, row).method == Method.DYNAMIC, "Row must move again after suppression");
        row.top += 220;
        verify(offset, row, "5", Method.DYNAMIC);
        check(locate(offset, row).method == Method.ANCHORED, "Verified relationship eligible again");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
