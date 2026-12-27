package com.codex.mediadownloader;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Chooses a lookup before discovery, then checks fresh evidence before dispatch.
 * Each instance belongs to one package, workflow, screen and control. */
final class ControlTargeting {
    enum Method { DYNAMIC, ANCHORED, STATIC }
    static final int MAX_VARIANTS = 6;
    static final int DEFAULT_CONFIRMATIONS = 2;
    private static final int MAX_PROBES = 2;

    /** A build fingerprint alone can describe many devices. A missing
     * installation identity leaves live targeting available, never portable geometry. */
    static String scope(String fingerprint, String androidId) {
        if (androidId == null || androidId.trim().isEmpty()) return "";
        return java.util.UUID.nameUUIDFromBytes((fingerprint + "/" + androidId)
            .getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
    }

    static final class Box {
        final int x, y, w, h;
        Box(int left, int top, int width, int height) {
            x = left;
            y = top;
            w = width;
            h = height;
        }
        boolean contains(Box inner) {
            return inner != null && inner.w > 0 && inner.h > 0 && inner.x >= x &&
                inner.y >= y && inner.x + inner.w <= x + w && inner.y + inner.h <= y + h;
        }
        boolean intersects(Box other) {
            return other != null && w > 0 && h > 0 && other.w > 0 && other.h > 0 &&
                x < other.x + other.w && other.x < x + w &&
                y < other.y + other.h && other.y < y + h;
        }
        /** A directly actionable button drawn on top of a larger clickable
         * surface is reachable. Unknown order and overlapping peers fail closed. */
        boolean aboveBackground(Box surface, int order, int surfaceOrder, boolean direct) {
            return direct && surfaceOrder > 0 && order > surfaceOrder && surface != null &&
                surface.contains(this) && (surface.w > w || surface.h > h);
        }
        Box relativeTo(Box origin) { return new Box(x - origin.x, y - origin.y, w, h); }
        Box in(Box origin) { return new Box(x + origin.x, y + origin.y, w, h); }
        boolean same(Box other) {
            return other != null && x == other.x && y == other.y && w == other.w && h == other.h;
        }
        int centerX() { return x + w / 2; }
        int centerY() { return y + h / 2; }
        JSONArray encode() { return new JSONArray().put(x).put(y).put(w).put(h); }
        static Box read(JSONArray a) throws JSONException {
            return a == null ? null : new Box(a.getInt(0), a.getInt(1), a.getInt(2), a.getInt(3));
        }
    }

    static final class Frame {
        final String configuration;
        final long version;
        final Box window;
        final boolean fixedAllowed, anchorAllowed, learnable;
        Frame(String configuration, long version, Box window,
              boolean fixedAllowed, boolean anchorAllowed) {
            this(configuration, version, window, fixedAllowed, anchorAllowed, true);
        }
        Frame(String configuration, long version, Box window, boolean fixedAllowed,
              boolean anchorAllowed, boolean learnable) {
            this.learnable = learnable;
            this.configuration = configuration;
            this.version = version;
            this.window = window;
            this.fixedAllowed = fixedAllowed;
            this.anchorAllowed = anchorAllowed;
        }
        boolean usable() {
            return learnable && version >= 0 && !configuration.isEmpty() && window != null &&
                window.w > 0 && window.h > 0;
        }
        boolean matches(Frame other) {
            return other != null && version == other.version && window.same(other.window)
                && configuration.equals(other.configuration);
        }
    }

    static final class Live {
        final Frame frame;
        final String structure, selector, anchorId;
        final Box target, anchor;
        final boolean identified, sameItem, clear, completeAnchor;
        Live(Frame frame, String structure, String selector, Box target, String anchorId,
             Box anchor, boolean completeAnchor, boolean identified, boolean sameItem,
             boolean clear) {
            this.frame = frame;
            this.structure = structure;
            this.selector = selector;
            this.target = target;
            this.anchorId = anchorId;
            this.anchor = anchor;
            this.identified = identified;
            this.sameItem = sameItem;
            this.clear = clear;
            this.completeAnchor = completeAnchor && frame.anchorAllowed && anchor != null &&
                !anchorId.isEmpty() && frame.window.contains(anchor) && anchor.contains(target);
        }
        String rejection() {
            if (!identified) return "ambiguous_target";
            if (!sameItem) return "media_changed";
            if (!clear || !frame.window.contains(target)) return "target_obscured";
            return "";
        }
    }

    /** Probe the named control or anchor only. Return null if the rule no longer
     * matches. An explicit unsafe observation stops the request, even on fallback. */
    interface Lookup {
        Live narrow(Probe probe);
        Live discover();
    }

    static final class Probe {
        final Method method;
        final String selector, anchorId;
        final Box expected, offset, savedAnchor;
        Probe(Variant variant, Method method, Frame frame) {
            this.method = method;
            selector = variant.selector;
            anchorId = variant.anchorId;
            expected = variant.target.in(frame.window);
            offset = variant.offset;
            savedAnchor = variant.anchor;
        }
        Box position(Box anchor) {
            if (method == Method.STATIC) return expected;
            return anchor != null && savedAnchor != null && anchor.w == savedAnchor.w &&
                anchor.h == savedAnchor.h && offset != null ? offset.in(anchor) : null;
        }
    }

    static final class Decision {
        final Method method;
        final String reason;
        final Live live;
        final int probes;
        final boolean recovered;
        final long lookupMicros;
        final Method attempted;
        private final Variant missed;
        private boolean recorded;
        Decision(Method method, Live live, String reason, int probes, boolean recovered,
                 long started, Method attempted, Variant missed) {
            this.live = live;
            this.method = method;
            this.reason = reason;
            this.probes = probes;
            this.recovered = recovered;
            this.attempted = attempted;
            this.missed = missed;
            lookupMicros = (System.nanoTime() - started) / 1000;
        }
        boolean allowed() { return method != null; }
        boolean stillValid(Live current) {
            if (!allowed() || current == null || !current.rejection().isEmpty() ||
                !live.target.same(current.target) || !live.structure.equals(current.structure) ||
                !live.selector.equals(current.selector) || !live.frame.matches(current.frame))
                return false;
            if (method == Method.ANCHORED)
                return current.completeAnchor && live.anchor.same(current.anchor)
                    && live.anchorId.equals(current.anchorId);
            return method != Method.STATIC || current.frame.fixedAllowed;
        }
    }

    static final class Cost {
        int verified, failures, streak, micros, recoveries;
        void record(boolean ok, long elapsedMicros, boolean recovered) {
            int sample = (int) Math.max(1, Math.min(5_000_000L, elapsedMicros));
            micros = micros == 0 ? sample : (micros * 3 + sample) / 4;
            if (ok) {
                verified = Math.min(255, verified + 1);
                streak = 0;
                if (verified % 4 == 0 && failures > 0) failures--;
                if (recovered) recoveries = Math.min(255, recoveries + 1);
            } else {
                failures = Math.min(255, failures + 1);
                streak = Math.min(3, streak + 1);
            }
        }
        int penalty() { return (failures * 100 + recoveries * 10) / (verified + failures + 1); }
        JSONArray encode() {
            return new JSONArray().put(verified).put(failures).put(streak).put(micros).put(recoveries);
        }
        void read(JSONArray array) {
            if (array == null) return;
            verified = array.optInt(0);
            failures = array.optInt(1);
            streak = array.optInt(2);
            micros = array.optInt(3);
            recoveries = array.optInt(4);
        }
    }

    private static final class Variant {
        final String structure, configuration, selector, anchorId;
        final Box window, target, offset, anchor;
        long version, verifiedAt, changedAt;
        int confirmations;
        boolean movedAnchor;
        private Box firstAnchor;
        Method preferred = Method.DYNAMIC;
        final Cost[] costs = {new Cost(), new Cost(), new Cost()};
        // Only outstanding evidence is kept in memory. Completed calibration
        // survives restarts, but these opaque request and item tokens never leave RAM.
        final Set<String> requests = new HashSet<>(), items = new HashSet<>();

        Variant(Live live) {
            structure = live.structure;
            configuration = live.frame.configuration;
            selector = live.selector;
            window = live.frame.window;
            version = live.frame.version;
            target = live.target.relativeTo(window);
            anchor = live.completeAnchor ? live.anchor : null;
            offset = anchor == null ? null : live.target.relativeTo(anchor);
            anchorId = anchor == null ? "" : live.anchorId;
        }
        boolean compatible(Frame frame) {
            return frame.usable() && configuration.equals(frame.configuration)
                && window.same(frame.window);
        }
        boolean sameLayout(Live live) {
            if (!compatible(live.frame) || !structure.equals(live.structure) ||
                !selector.equals(live.selector)) return false;
            if (live.frame.fixedAllowed) return target.in(window).same(live.target);
            if (offset == null) return !live.completeAnchor;
            return live.completeAnchor && live.anchorId.equals(anchorId)
                && live.anchor.w == anchor.w && live.anchor.h == anchor.h
                && offset.in(live.anchor).same(live.target);
        }
        void clearEvidence() {
            items.clear();
            requests.clear();
            firstAnchor = null;
        }
        void confirm(Live live, String request, String item, int threshold) {
            if (!live.frame.fixedAllowed && !(live.frame.anchorAllowed && live.completeAnchor)) return;
            Cost position = costs[(live.frame.fixedAllowed ? Method.STATIC : Method.ANCHORED).ordinal()];
            // Two unsuccessful uses suspend this geometry. Only independent
            // successful live lookups in this exact layout can make it eligible again.
            if ((confirmations >= threshold && position.streak < 2) || request.isEmpty() ||
                item.isEmpty() || selector.isEmpty() || requests.contains(request) ||
                items.contains(item)) return;
            if (items.isEmpty()) firstAnchor = live.anchor;
            boolean moved = firstAnchor != null && live.completeAnchor && !firstAnchor.same(live.anchor);
            if (!live.frame.fixedAllowed && !moved && !items.isEmpty()) return;
            requests.add(request);
            items.add(item);
            movedAnchor |= moved;
            if (items.size() >= threshold) {
                confirmations = threshold;
                position.streak = 0;
                clearEvidence();
            }
        }
        Method best(Frame frame, int threshold) {
            if (version != frame.version || confirmations < threshold || selector.isEmpty())
                return Method.DYNAMIC;
            Method candidate;
            if (frame.fixedAllowed) candidate = Method.STATIC;
            else if (frame.anchorAllowed && offset != null && movedAnchor) candidate = Method.ANCHORED;
            else return Method.DYNAMIC;
            Cost position = costs[candidate.ordinal()];
            Cost selectorCost = costs[Method.DYNAMIC.ordinal()];
            if (position.streak >= 2) return Method.DYNAMIC;
            if (selectorCost.streak >= 2 || position.verified < 2) return candidate;
            int gap = position.penalty() - selectorCost.penalty();
            if (Math.abs(gap) > 4) return gap < 0 ? candidate : Method.DYNAMIC;
            if (selectorCost.verified >= 2) {
                if (selectorCost.micros * 10 < position.micros * 9) return Method.DYNAMIC;
                if (position.micros * 10 < selectorCost.micros * 9) return candidate;
            }
            return preferred == candidate ? candidate : Method.DYNAMIC;
        }
        JSONObject geometry() throws JSONException {
            JSONObject value = new JSONObject().put("structure", structure).put("config", configuration)
                .put("version", version).put("window", window.encode()).put("target", target.encode())
                .put("selector", selector).put("anchorId", anchorId)
                .put("confirmed", confirmations).put("moved", movedAnchor);
            if (anchor != null) value.put("anchor", anchor.encode()).put("offset", offset.encode());
            return value;
        }
        JSONObject metrics() throws JSONException {
            JSONArray counts = new JSONArray();
            for (Cost cost : costs) counts.put(cost.encode());
            return new JSONObject().put("preferred", preferred.name()).put("costs", counts)
                .put("verifiedAt", verifiedAt).put("changedAt", changedAt);
        }
        Variant(JSONObject geometry, JSONObject stats) throws JSONException {
            structure = geometry.getString("structure");
            configuration = geometry.getString("config");
            selector = geometry.getString("selector");
            anchorId = geometry.getString("anchorId");
            version = geometry.getLong("version");
            window = Box.read(geometry.getJSONArray("window"));
            target = Box.read(geometry.getJSONArray("target"));
            anchor = Box.read(geometry.optJSONArray("anchor"));
            offset = Box.read(geometry.optJSONArray("offset"));
            if ((anchor == null) != (offset == null)) throw new JSONException("Incomplete anchor");
            confirmations = geometry.getInt("confirmed");
            movedAnchor = geometry.optBoolean("moved");
            if (stats == null) return;
            preferred = Method.valueOf(stats.getString("preferred"));
            JSONArray counts = stats.getJSONArray("costs");
            for (int i = 0; i < costs.length; i++) costs[i].read(counts.optJSONArray(i));
            verifiedAt = stats.optLong("verifiedAt");
            changedAt = stats.optLong("changedAt");
        }
    }

    private final List<Variant> variants = new ArrayList<>();
    private final int threshold;

    ControlTargeting() { this(DEFAULT_CONFIRMATIONS, "", ""); }
    ControlTargeting(int threshold, String geometry, String metrics) {
        if (threshold < 2 || threshold > 16) throw new IllegalArgumentException("Invalid threshold");
        this.threshold = threshold;
        if (geometry.isEmpty()) return;
        try {
            JSONObject record = new JSONObject(geometry);
            if (record.optInt("schema") != 1) return;
            JSONArray data = record.getJSONArray("variants");
            JSONArray stats = metrics.isEmpty() ? new JSONArray() : new JSONArray(metrics);
            for (int i = 0; i < Math.min(MAX_VARIANTS, data.length()); i++)
                variants.add(new Variant(data.getJSONObject(i), stats.optJSONObject(i)));
        } catch (JSONException | IllegalArgumentException invalid) {
            variants.clear();
        }
    }
    String geometry() throws JSONException {
        JSONArray data = new JSONArray();
        for (Variant variant : variants) data.put(variant.geometry());
        return new JSONObject().put("schema", 1).put("variants", data).toString();
    }
    String metrics() throws JSONException {
        JSONArray data = new JSONArray();
        for (Variant variant : variants) data.put(variant.metrics());
        return data.toString();
    }
    int size() { return variants.size(); }

    boolean hasConfirmedLayout(long version) {
        for (Variant v : variants)
            if (v.version == version && v.confirmations >= threshold && !v.selector.isEmpty()) return true;
        return false;
    }
    private Variant match(Live live) {
        for (Variant variant : variants) if (variant.sameLayout(live)) return variant;
        return null;
    }

    Decision locate(Frame frame, Lookup lookup) {
        long started = System.nanoTime();
        int probes = 0;
        Variant missed = null;
        Method attempted = Method.DYNAMIC;
        for (Variant variant : variants) {
            if (!variant.compatible(frame)) continue;
            Method method = variant.best(frame, threshold);
            if (method == Method.DYNAMIC) continue;
            Probe probe = new Probe(variant, method, frame);
            Live live = lookup.narrow(probe);
            probes++;
            if (live != null) {
                if (!live.rejection().isEmpty())
                    return new Decision(null, live, live.rejection(), probes, false, started, method, null);
                Box position = probe.position(live.anchor);
                if (position != null && position.same(live.target) && frame.matches(live.frame) &&
                    variant.sameLayout(live))
                    return new Decision(method, live, "compatible", probes, probes > 1, started, method, null);
            }
            attempted = method;
            missed = variant;
            if (probes >= MAX_PROBES) break;
        }
        Live live = lookup.discover();
        String rejection = live == null ? "missing_control" :
            !frame.matches(live.frame) ? "window_changed" : live.rejection();
        if (!rejection.isEmpty())
            return new Decision(null, live, rejection, probes, false, started, attempted, missed);
        Variant saved = match(live);
        boolean changed = !variants.isEmpty() && (saved == null || saved.version != live.frame.version);
        return new Decision(Method.DYNAMIC, live, changed ? "layout_changed" :
            probes > 0 ? "invalid_position" : "live_selector", probes, changed || probes > 0,
            started, attempted, missed);
    }

    /** Only a completed transition and its validated payload promote geometry. */
    void outcome(Decision decision, String request, String item, boolean verified,
                 long elapsedMicros, long now) {
        if (decision.recorded) return;
        decision.recorded = true;
        Live live = decision.live;
        if (live != null && !live.frame.learnable) return;
        if (decision.missed != null && (live == null || decision.missed.sameLayout(live))) {
            decision.missed.clearEvidence();
            decision.missed.costs[decision.attempted.ordinal()].record(false, elapsedMicros, false);
        }
        if (!decision.allowed() || !live.frame.usable() || live.structure.isEmpty()) return;
        Variant saved = match(live);
        if (!verified) {
            if (saved != null && saved.version == live.frame.version) {
                saved.clearEvidence();
                saved.costs[decision.method.ordinal()].record(false, elapsedMicros, false);
            }
            return;
        }
        if (saved == null) {
            saved = new Variant(live);
            if (!variants.isEmpty()) saved.changedAt = now;
        } else {
            variants.remove(saved);
            if (live.frame.version != saved.version) {
                saved.clearEvidence();
                saved.version = live.frame.version;
                saved.changedAt = now;
                for (Cost cost : saved.costs) cost.streak = 0;
            }
        }
        saved.confirm(live, request, item, threshold);
        saved.verifiedAt = now;
        saved.costs[decision.method.ordinal()].record(true, elapsedMicros, decision.recovered);
        saved.preferred = decision.method;
        variants.add(0, saved);
        if (variants.size() > MAX_VARIANTS) variants.remove(MAX_VARIANTS);
    }
}
