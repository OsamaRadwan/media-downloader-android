package com.codex.mediadownloader;

import android.view.accessibility.AccessibilityNodeInfo;

/** Bounded traversal shared by runtime Share lookup and Settings recalibration. */
final class VisibleNodeWalker {
    static final int MAX_NODES = 2000;

    interface Visitor { void visit(AccessibilityNodeInfo node); }

    private VisibleNodeWalker() { }

    /** Returns false if the tree is too large to inspect completely. */
    static boolean walk(AccessibilityNodeInfo root, Visitor visitor) {
        return BoundedTreeWalker.walk(root, MAX_NODES,
            new BoundedTreeWalker.Adapter<AccessibilityNodeInfo>() {
                @Override public boolean visible(AccessibilityNodeInfo node) {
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
