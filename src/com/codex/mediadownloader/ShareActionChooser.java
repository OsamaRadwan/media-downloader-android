package com.codex.mediadownloader;

/** A learned selector cannot choose between different live Share actions. */
final class ShareActionChooser {
    private Object actionKey;
    private boolean competing;

    void reset() {
        actionKey = null;
        competing = false;
    }

    void offer(Object key) {
        if (key == null || key instanceof String && ((String) key).isEmpty()) return;
        if (actionKey == null) actionKey = key;
        else if (!actionKey.equals(key)) competing = true;
    }

    boolean usable() { return actionKey != null && !competing; }
    boolean competing() { return competing; }
}
