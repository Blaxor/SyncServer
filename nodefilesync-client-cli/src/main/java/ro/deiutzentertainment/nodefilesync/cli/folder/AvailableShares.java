package ro.deiutzentertainment.nodefilesync.cli.folder;

import ro.deiutzentertainment.nodefilesync.cli.sync.SyncRunner;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Lays out the shares a server offers, grouped by the upper parts of their names, with sizes. */
final class AvailableShares {

    /** A share as the server lists it. */
    record Share(String name, long size) {
    }

    private static final class Node {
        final Map<String, Node> children = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        long size;
    }

    private AvailableShares() {
    }

    /**
     * One line per group and per share, in name order ignoring case; a group's size is the total
     * of the shares under it and each level is indented two spaces.
     */
    static List<String> format(List<Share> shares) {
        Node root = new Node();
        for (Share share : shares) {
            Node node = root;
            for (String part : share.name().split("/")) {
                node = node.children.computeIfAbsent(part, p -> new Node());
                node.size += share.size();
            }
        }
        List<String> lines = new ArrayList<>();
        append(root, 0, lines);
        return lines;
    }

    private static void append(Node parent, int depth, List<String> lines) {
        for (Map.Entry<String, Node> e : parent.children.entrySet()) {
            Node node = e.getValue();
            String label = node.children.isEmpty() ? e.getKey() : e.getKey() + "/";
            lines.add("  ".repeat(depth) + label + "  " + SyncRunner.size(node.size));
            append(node, depth + 1, lines);
        }
    }
}
