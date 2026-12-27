package com.codex.mediadownloader;

import android.view.accessibility.AccessibilityNodeInfo;

/** Bounded traversal shared by runtime Share lookup and Settings recalibration. */
final class VisibleNodeWalker {
    static final int MAX_NODES = 2000;

    interface Visitor { void visit(AccessibilityNodeInfo node); }

    /** Detached per-thread counters. A lookup takes a delta on its own
     * synchronous call stack. No per-node log entries or retained UI objects. */
    static final class Meter {
        long walks, visited, semanticChecks;
    }
    private static final ThreadLocal<Meter> METERS = ThreadLocal.withInitial(Meter::new);
    static Meter meter() { return METERS.get(); }

    private VisibleNodeWalker() { }

    /** Returns false if the tree is too large to inspect completely. */
    static boolean walk(AccessibilityNodeInfo root, Visitor visitor) {
        return walk(root, MAX_NODES, visitor);
    }

    static boolean walk(AccessibilityNodeInfo root, int limit, Visitor visitor) {
        Meter counts = meter();
        counts.walks++;
        return BoundedTreeWalker.walk(root, Math.min(limit, MAX_NODES),
            new BoundedTreeWalker.Adapter<AccessibilityNodeInfo>() {
                @Override public boolean visible(AccessibilityNodeInfo node) {
                    counts.visited++;
                    return node.isVisibleToUser();
                }
                @Override public int childCount(AccessibilityNodeInfo node) {
                    return node.getChildCount();
                }
                @Override public AccessibilityNodeInfo child(AccessibilityNodeInfo node, int index) {
                    return node.getChild(index);
                }
            }, visitor::visit);
    }
}
