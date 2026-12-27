package com.codex.mediadownloader;

import static com.codex.mediadownloader.ControlRequest.Step;

/** Closed, finite action sequences. Definitions cannot create loops or launch intents. */
enum ControlRoute {
    AUTO(),
    SHARE_COPY(Step.SHARE, Step.COPY),
    MORE_COPY(Step.MORE, Step.COPY),
    MORE_SHARE_COPY(Step.MORE, Step.SHARE, Step.COPY),
    SHARE_VIA_COPY(Step.SHARE, Step.VIA, Step.COPY),
    SHARE_RECEIVE(Step.SHARE, Step.RECEIVE),
    SHARE_VIA_RECEIVE(Step.SHARE, Step.VIA, Step.RECEIVE),
    MORE_SHARE_RECEIVE(Step.MORE, Step.SHARE, Step.RECEIVE);

    private final Step[] steps;
    ControlRoute(Step... steps) { this.steps = steps; }
    Step first() { return this == AUTO ? Step.SHARE : steps[0]; }
    Step next(Step previous) {
        for (int i = 1; i < steps.length; i++) if (steps[i - 1] == previous) return steps[i];
        return null;
    }
    /** Combined copy/share channels may finish asynchronously while their sheet stays open.
     * Let the source retain focus between observations. None of these timings authorizes a tap. */
    static final class CopyChannel {
        private static final long[] READ_AT = { 450, 1250, 2450, 3950, 4620 };
        private int index;

        static boolean preferSystem(boolean allowed, boolean channel, boolean oneCopy, boolean oneVia) {
            return allowed && channel && oneCopy && oneVia;
        }

        // When the player button has gone away, a failed Copy may close only
        // the separate dialog it opened. Never back out of the source window.
        static boolean ownDialog(int source, int opened, int active) {
            return source >= 0 && opened >= 0 && opened != source && opened == active;
        }

        long next(long elapsed) {
            while (index < READ_AT.length && READ_AT[index] <= elapsed) index++;
            return index == READ_AT.length ? -1 : READ_AT[index++];
        }
    }

    /** Android exposes its own Copy tile before its destination list settles.
     * On an automatic route, prefer the verified app destination. An explicit
     * Copy step remains a Copy step. A destination never falls back to Copy. */
    Step onSharesheet(Step previous) {
        Step step = next(previous);
        return step == Step.COPY ? Step.COPY : Step.RECEIVE;
    }
    /** Count only actual missing-destination probes. Source and window events can
     * arrive in bursts before Android has even populated the chooser. The six
     * delays total 2.2 seconds and cannot extend the original action deadline. */
    static long destinationDelay(Step required, String reason, int misses, long remainingMs) {
        if (required != Step.RECEIVE || !"not_visible".equals(reason) ||
            misses < 0 || misses >= 6 || remainingMs < 300) return 0;
        return Math.min(remainingMs - 200, Math.min(500L, 100L << misses));
    }

    /**
     * One optional, indexed lookup in a newly opened in-app Copy window.
     * A window event can advance an observation, never authorize an action.
     * Leave the ordinary check scheduled for missing or unstable menus.
     */
    static final class CopyWindow {
        static final long NORMAL_MS = 340;
        private final int source;
        private final long opened;
        private int candidate = -1;
        private boolean consumed;

        CopyWindow(int source, long opened) {
            this.source = source;
            this.opened = opened;
        }

        long normalAt() { return opened + NORMAL_MS; }

        long signal(int window, long time) {
            if (consumed || candidate >= 0 || window < 0 || source < 0 || window == source ||
                    time < opened || time >= normalAt()) return 0;
            candidate = window;
            // The window event often precedes the first populated frame.
            // Coalesce creation and layout into one indexed lookup.
            return Math.min(normalAt(), Math.max(opened + 144, time + 48));
        }

        boolean take(int window, long time) {
            if (consumed || candidate < 0 || time >= normalAt()) return false;
            consumed = true;
            return candidate == window;
        }
    }

    CopyWindow copyWindow(Step step, int revision, boolean story, boolean rotating,
                          int source, long time) {
        return this == SHARE_COPY && step == Step.SHARE && revision == 0 && !story && !rotating
            ? new CopyWindow(source, time) : null;
    }

    boolean contains(Step role) {
        for (Step step : steps) if (step == role) return true;
        return false;
    }
    static boolean allows(java.util.List<Step> prefix, Step next) {
        for (ControlRoute route : values()) {
            int index = prefix.size();
            if (route.steps.length <= index || route.steps[index] != next) continue;
            boolean same = true;
            for (int i = 0; i < index; i++) if (prefix.get(i) != route.steps[i]) same = false;
            if (same) return true;
        }
        return false;
    }
    boolean destination() { return steps.length > 0 && steps[steps.length - 1] == Step.RECEIVE; }
    static ControlRoute identify(java.util.List<Step> observed) {
        for (ControlRoute route : values()) {
            if (route != AUTO && observed.equals(java.util.Arrays.asList(route.steps))) return route;
        }
        return AUTO;
    }
}
