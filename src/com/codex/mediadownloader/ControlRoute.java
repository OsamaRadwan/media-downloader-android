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
    boolean destination() { return steps.length > 0 && steps[steps.length - 1] == Step.RECEIVE; }
    static ControlRoute identify(java.util.List<Step> observed) {
        for (ControlRoute route : values()) {
            if (route != AUTO && observed.equals(java.util.Arrays.asList(route.steps))) return route;
        }
        return AUTO;
    }
}
