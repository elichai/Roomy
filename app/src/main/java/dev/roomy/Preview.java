package dev.roomy;

import java.util.*;
import dev.roomy.Tree.Node;

/** Only the coordinator reads the growing tree. Publish detached rows. */
final class Preview {
    private final PriorityQueue<Node> top = new PriorityQueue<>(Tree.SIZE.reversed());
    private int cursor;
    Tree copy(Tree source) {
        Tree out = new Tree();
        out.root.bytes = source.root.bytes;
        out.root.files = source.root.files;
        out.skipped = source.skipped;
        for (Node n : source.root.children) {
            Node row = new Node(out.root,n.name,n.children!=null);
            row.bytes=n.bytes;
            row.files=n.files;
            row.modified=n.modified;
        }
        while (cursor<source.files.size()) {
            Node n=source.files.get(cursor++);
            if (top.size()==100 && Tree.SIZE.compare(n,top.peek())>=0) continue;
            if (top.size()==100) top.poll();
            top.offer(n);
        }
        for (Node n : top) {
            Node row=new Node(null,n.name,false);
            row.pkg=n.pkg;
            row.bytes=n.bytes;
            row.files=n.files;
            row.cache=n.cache;
            row.code=n.code;
            row.data=n.data;
            row.modified=n.modified;
            if (n.parent!=null) row.previewPath=n.parent.path();
            out.files.add(row);
        }
        out.finish();
        return out;
    }
}
