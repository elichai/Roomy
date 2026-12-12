package dev.roomy;

import java.util.*;

final class Tree {
    static final Comparator<Node> SIZE = Comparator.<Node>comparingLong(n -> n.bytes).reversed()
            .thenComparing(n -> n.name, String.CASE_INSENSITIVE_ORDER);

    static final class Node {
        final String name;
        final Node parent;
        final ArrayList<Node> children;
        long bytes, modified;
        int files;
        String pkg, previewPath;
        long cache, data, code;

        Node(Node parent, String name, boolean folder) {
            this.name = name;
            this.parent = parent;
            children = folder ? new ArrayList<>() : null;
            if (parent != null) parent.children.add(this);
        }
        String path() {
            if (previewPath != null) return previewPath.isEmpty() ? name : previewPath + "/" + name;
            if (parent == null) return "";
            return (parent.parent == null ? "" : parent.path() + "/") + name;
        }
        void add(long amount, int count) {
            for (Node n = this; n != null; n = n.parent) {
                n.bytes += amount;
                n.files += count;
            }
        }
    }

    final Node root = new Node(null, "Shared storage", true);
    final HashMap<String,Node> folders = new HashMap<>();
    final ArrayList<Node> files = new ArrayList<>();
    final ArrayList<Node> videos = new ArrayList<>(), downloads = new ArrayList<>(), old = new ArrayList<>();
    int skipped;

    Tree() { folders.put("", root); }

    Node folder(String path) {
        Node node = folders.get(path);
        if (node != null) return node;
        int split = path.lastIndexOf('/');
        node = new Node(split < 0 ? root : folder(path.substring(0, split)),
                path.substring(split + 1), true);
        folders.put(path, node);
        return node;
    }

    void file(Node dir, String name, long bytes, long modified) {
        Node node = new Node(dir, name, false);
        node.modified = modified;
        node.add(Math.max(0, bytes), 1);
        files.add(node);
    }

    void finish() {
        files.sort(SIZE);
        videos.clear();
        downloads.clear();
        old.clear();
        long cutoff = System.currentTimeMillis()/1000 - 365L*86400;
        for (Node n : files) {
            if (n.parent == null) continue;
            Node top = n.parent;
            while (top.parent != null && top.parent != root) top = top.parent;
            if (top.name.equalsIgnoreCase("Download")) downloads.add(n);
            if (n.modified > 0 && n.modified < cutoff) old.add(n);
            int i = n.name.lastIndexOf('.');
            if (i < 0 || n.name.length()-i > 5) continue;
            switch (n.name.substring(i+1).toLowerCase(Locale.ROOT)) {
                case "mp4": case "mov": case "avi": case "m4v": case "3gp":
                case "webm": case "mkv": case "mpeg": case "wmv": case "flv":
                    videos.add(n);
            }
        }
        for (Node dir : folders.values()) dir.children.sort(SIZE);
    }

    void remove(Node node) {
        files.remove(node);
        videos.remove(node);
        downloads.remove(node);
        old.remove(node);
        node.parent.children.remove(node);
        node.parent.add(-node.bytes, -1);
        for (Node dir = node.parent; dir != null; dir = dir.parent) dir.children.sort(SIZE);
    }

    // Recursively split near half the bytes along the longer side.
    static int split(List<Node> nodes, int start, int end, long total) {
        long sum = 0;
        int i = start;
        while (i < end - 1 && sum < total / 2) sum += nodes.get(i++).bytes;
        return Math.max(start + 1, i);
    }
}
