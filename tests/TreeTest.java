package dev.roomy;

import java.util.*;
import dev.roomy.Tree.Node;

public class TreeTest {
    static void check(boolean ok) {
        if(!ok) throw new AssertionError();
    }
    static long validate(Node dir) {
        long sum=0;
        int count=0;
        Node prev=null;
        for(Node n:dir.children) {
            check(n.parent==dir);
            if(prev!=null) check(Tree.SIZE.compare(prev,n)<=0);
            if(n.children!=null) validate(n);
            sum+=n.bytes;
            count+=n.files;
            prev=n;
        }
        check(sum==dir.bytes && count==dir.files);
        return sum;
    }
    static void partition(List<Node> nodes,int first,int end,long bytes) {
        if(end-first==1) {
            check(nodes.get(first).bytes==bytes);
            return;
        }
        int i=Tree.split(nodes,first,end,bytes);
        check(i>first && i<end);
        long part=0;
        for(int j=first;j<i;j++) part+=nodes.get(j).bytes;
        partition(nodes,first,i,part);
        partition(nodes,i,end,bytes-part);
    }
    public static void main(String[] args) {
        Tree groups=new Tree();
        Node down=groups.folder("Download/subfolder");
        groups.file(down,"game.APK",900000000,1);
        groups.file(down,"clip.mov",700000000,1);
        groups.file(down,"movie.MP4",500000000,0);
        groups.file(groups.root,"backup",500000000,1);
        groups.file(groups.root,"small",499999999,1);
        groups.file(down,"recent",1,System.currentTimeMillis()/1000);
        groups.finish();
        for(Tree.Group group:groups.review.values()) check(group.items.size()==1);
        check(groups.review.get(Tree.Category.DOWNLOAD).bytes==700000000);
        check(groups.review.get(Tree.Category.VIDEO).bytes==500000000);
        Tree.Group large=groups.review.get(Tree.Category.LARGE);
        check(large.rows.size()==3 && large.items.size()==1 && large.bytes==500000000);
        check(large.rows.get(1).name.equals("small"));
        groups.remove(large.rows.get(1));
        check(large.rows.size()==2 && large.bytes==500000000);
        groups.remove(groups.files.get(0));
        check(groups.review.get(Tree.Category.APK).bytes==0);
        check(groups.review.get(Tree.Category.APK).items.isEmpty());
        Tree t=new Tree();
        Node d=t.folder("Download/2025");
        check(d==t.folder("Download/2025"));
        t.file(d,"big.MP4",5000000000L,1);
        t.file(t.root,"other",20,1);
        t.file(d,"zero",0,0);
        t.finish();
        check(validate(t.root)==5000000020L);
        check(t.files.get(0).path().equals("Download/2025/big.MP4"));
        check(t.files.get(1).path().equals("other"));
        check(t.videos.size()==1 && t.downloads.size()==2 && t.old.size()==2);
        t.remove(t.files.get(0));
        check(t.videos.isEmpty() && t.downloads.size()==1 && t.old.size()==1);
        check(validate(t.root)==20 && t.root.files==2 && d.files==1);
        check(t.root.children.get(0).name.equals("other"));
        Random rng=new Random(1234);
        t=new Tree();
        long start=System.nanoTime(),expected=0;
        for(int i=0;i<200000;i++) {
            long size=rng.nextInt(100000000);
            t.file(t.folder("Photos/"+(i/100)),"photo"+i+".jpg",size,1234);
            expected+=size;
        }
        t.finish();
        System.out.printf("Synthetic tree build + sort: %.1f ms%n",(System.nanoTime()-start)/1000000.0);
        check(validate(t.root)==expected && t.root.files==200000);
        for(int i=1;i<t.files.size();i++) check(Tree.SIZE.compare(t.files.get(i-1),t.files.get(i))<=0);
        partition(t.root.children.get(0).children,0,2000,expected);
        System.out.println("PASS");
    }
}
