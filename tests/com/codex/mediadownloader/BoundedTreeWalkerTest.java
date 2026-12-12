package com.codex.mediadownloader;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class BoundedTreeWalkerTest {
    private static final class Node {
        final String name;
        final boolean visible;
        final List<Node> children = new ArrayList<>();
        Node(String name, boolean visible) { this.name = name; this.visible = visible; }
    }

    private static final BoundedTreeWalker.Adapter<Node> ADAPTER =
        new BoundedTreeWalker.Adapter<Node>() {
            @Override public boolean visible(Node node) { return node.visible; }
            @Override public int childCount(Node node) { return node.children.size(); }
            @Override public Node child(Node node, int index) { return node.children.get(index); }
        };

    public static void main(String[] args) {
        Node root = new Node("root", true);
        Node current = root;
        for (int i = 0; i < 80; i++) {
            Node child = new Node("level-" + i, true);
            current.children.add(child);
            current = child;
        }
        current.children.add(new Node("share", true));
        ArrayList<String> found = new ArrayList<>();
        check(BoundedTreeWalker.walk(root, 100, ADAPTER, node -> found.add(node.name)),
            "deep visible tree should complete");
        check(found.contains("share"), "deep Share control must be reached");
        found.clear();
        check(!BoundedTreeWalker.walk(root, 50, ADAPTER, node -> found.add(node.name)),
            "node budget must report an incomplete tree");
        check(!found.contains("share"), "incomplete scan cannot claim deep Share");

        Node ordered = new Node("ordered", true);
        Node hidden = new Node("hidden", false);
        hidden.children.add(new Node("hidden-share", true));
        ordered.children.addAll(Arrays.asList(new Node("first", true), hidden,
            new Node("last", true)));
        found.clear();
        check(BoundedTreeWalker.walk(ordered, 10, ADAPTER, node -> found.add(node.name)),
            "small visible tree should complete");
        check(found.equals(Arrays.asList("ordered", "first", "last")),
            "scan must keep screen order and skip hidden subtrees");
        System.out.println("BoundedTreeWalkerTest passed");
    }

    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }
}
