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

    enum Category {
        VIDEO("Large videos","500 MB+"), DOWNLOAD("Old downloads","90+ days old"),
        LARGE("Other large files","500 MB+"), APK("Installers","APK");
        final String title, reason;
        Category(String title,String reason) { this.title=title; this.reason=reason; }
    }
    static class Group {
        final Category category;
        final List<Node> items=new ArrayList<>();
        // Keep the review total limited to matches while allowing continuous browsing.
        final List<Node> smaller=new ArrayList<>();
        final List<Node> rows=new AbstractList<Node>() {
            public int size() { return items.size()+smaller.size(); }
            public Node get(int i) {
                return i<items.size()?items.get(i):smaller.get(i-items.size());
            }
        };
        long bytes;
        Group(Category category) { this.category=category; }
        void add(Node n) { items.add(n); bytes+=n.bytes; }
    }
    final EnumMap<Category,Group> review=new EnumMap<>(Category.class);

    void finish() {
        for(Category c:Category.values()) review.put(c,new Group(c));
        files.sort(SIZE);
        videos.clear();
        downloads.clear();
        old.clear();
        long now = System.currentTimeMillis()/1000;
        long cutoff = now - 365L*86400;
        for (Node n : files) {
            if (n.parent == null) continue;
            Node top = n.parent;
            while (top.parent != null && top.parent != root) top = top.parent;
            boolean download = top.name.equalsIgnoreCase("Download");
            if (download) downloads.add(n);
            if (n.modified > 0 && n.modified < cutoff) old.add(n);
            int i = n.name.lastIndexOf('.');
            String extension = i < 0 || n.name.length()-i > 5 ? "" :
                    n.name.substring(i+1).toLowerCase(Locale.ROOT);
            boolean video = false;
            switch (extension) {
                case "mp4": case "mov": case "avi": case "m4v": case "3gp":
                case "webm": case "mkv": case "mpeg": case "wmv": case "flv":
                    videos.add(n);
                    video = true;
            }
            if (n.bytes==0) continue;
            if (extension.equals("apk")) review.get(Category.APK).add(n);
            else if (download && n.modified>0 && n.modified<=now-90L*86400)
                review.get(Category.DOWNLOAD).add(n);
            else {
                Group group=review.get(video ? Category.VIDEO : Category.LARGE);
                if (n.bytes>=500_000_000L) group.add(n);
                else group.smaller.add(n);
            }
        }
        for (Node dir : folders.values()) dir.children.sort(SIZE);
    }

    void remove(Node node) {
        for(Group group:review.values()) {
            if(group.items.remove(node)) group.bytes-=node.bytes;
            else group.smaller.remove(node);
        }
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
