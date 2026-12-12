package com.codex.mediadownloader;

import java.util.ArrayDeque;

/** Traverses visible nodes without assuming a maximum view nesting depth. */
final class BoundedTreeWalker {
    interface Adapter<T> {
        boolean visible(T node);
        int childCount(T node);
        T child(T node, int index);
    }

    interface Visitor<T> { void visit(T node); }

    private BoundedTreeWalker() { }

    /** Returns false if the complete visible tree cannot fit within maxNodes. */
    static <T> boolean walk(T root, int maxNodes, Adapter<T> adapter, Visitor<T> visitor) {
        if (root == null) return true;
        if (maxNodes < 1) return false;
        ArrayDeque<T> pending = new ArrayDeque<>();
        pending.add(root);
        int examined = 0;
        while (!pending.isEmpty()) {
            T node = pending.removeLast();
            examined++;
            if (!adapter.visible(node)) continue;
            visitor.visit(node);
            for (int i = adapter.childCount(node) - 1; i >= 0; i--) {
                T child = adapter.child(node, i);
                if (child == null) continue;
                if (examined + pending.size() >= maxNodes) return false;
                pending.add(child);
            }
        }
        return true;
    }
}
