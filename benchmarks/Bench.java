package dev.roomy;

import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.lang.management.ManagementFactory;
import java.util.*;
import static java.nio.charset.StandardCharsets.UTF_8;

public class Bench {
    static { System.loadLibrary("bench"); }
    native void rust(byte[] base,int workers);
    static native long stat(String path,long[] dates,int i);
    static final com.sun.management.OperatingSystemMXBean OS =
        (com.sun.management.OperatingSystemMXBean)ManagementFactory.getOperatingSystemMXBean();
    static final Walk.Reader NIO=(path,b,i)->{
        try {
            BasicFileAttributes a=Files.readAttributes(Paths.get(path),BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS);
            b.sizes[i]=a.isDirectory()?Walk.DIRECTORY:a.isRegularFile()?a.size():Walk.SKIP;
            b.dates[i]=a.lastModifiedTime().toMillis()/1000;
        } catch(IOException e) {throw new UncheckedIOException(e);}
    };
    static final Walk.Reader LSTAT=(path,b,i)->b.sizes[i]=stat(path,b.dates,i);
    Tree tree;
    long first,last;
    void progress(Tree t) {
        progress(t.files.size());
    }
    void progress(int count) {
        last=System.nanoTime();
        if(first==0 && count>0) first=last;
    }
    String name(ByteBuffer b) {
        int n=b.getInt();
        String s=new String(b.array(),b.position(),n,UTF_8);
        b.position(b.position()+n);
        return s;
    }
    void accept(byte[] bytes) {
        ByteBuffer b=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        String parent=name(b);
        Tree.Node dir=tree.folder(parent);
        while(b.hasRemaining()) {
            long size=b.getLong(), date=b.getLong();
            String file=name(b);
            if(size<0) tree.folder(parent.isEmpty()?file:parent+"/"+file);
            else tree.file(dir,file,size,date);
        }
        progress(tree);
    }

    record Case(String shape,String engine,int workers) {}
    void run(Path base,Case c,int round,Tree reference) {
        File root=base.resolve(c.shape).toFile();
        long cpu=OS.getProcessCpuTime(),start=System.nanoTime();
        dev.roomy.current.Tree current=null;
        if(c.engine.startsWith("Kotlin")) {
            current=dev.roomy.current.KotlinBenchKt.scan(root,c.workers,
                c.engine.equals("Kotlin")?null:Bench::stat,this::progress);
        } else if(c.engine.equals("Rust")) {
            tree=new Tree();
            rust(root.toString().getBytes(UTF_8),c.workers);
            tree.finish();
        } else tree=Walk.scan(root,c.workers,c.engine.equals("Java")?NIO:LSTAT,()->{},this::progress);
        long end=System.nanoTime();
        cpu=OS.getProcessCpuTime()-cpu;
        if(current!=null) {
            if(current.getSkipped()!=0 || current.getFiles().size()!=24000
                    || current.getRoot().getBytes()!=reference.root.bytes
                    || !current.getFolders().keySet().equals(reference.folders.keySet())) throw new AssertionError(c);
            for(int i=0;i<current.getFiles().size();i++) {
                var a=current.getFiles().get(i);
                var b=reference.files.get(i);
                if(a.getBytes()!=b.bytes || a.getModified()!=b.modified || !a.getPath().equals(b.path()))
                    throw new AssertionError(a.getPath());
            }
        } else {
            if(tree.skipped!=0 || tree.files.size()!=24000 || tree.root.bytes!=reference.root.bytes
                    || !tree.folders.keySet().equals(reference.folders.keySet())) throw new AssertionError(c);
            for(int i=0;i<tree.files.size();i++) {
                Tree.Node a=tree.files.get(i), b=reference.files.get(i);
                if(a.bytes!=b.bytes || a.modified!=b.modified || !a.path().equals(b.path())) throw new AssertionError(a.path());
            }
        }
        if(round>0) System.out.printf(Locale.ROOT,"%d,%s,%s,%d,%.3f,%.3f,%.3f,%.3f%n",
            round,c.shape,c.engine,c.workers,(first-start)/1e6,(last-start)/1e6,(end-start)/1e6,cpu/1e6);
    }
    public static void main(String[] args) {
        Path base=Paths.get(args[0]);
        Map<String,Tree> references=new HashMap<>();
        List<Case> cases=new ArrayList<>();
        for(String shape:List.of("flat","nested")) {
            references.put(shape, Walk.scan(base.resolve(shape).toFile(),2,NIO,()->{},t->{}));
            for(String engine:List.of("Java","Java-lstat","Kotlin","Kotlin-lstat","Rust"))
                for(int n:new int[]{1,2,4,6,8,12,16}) cases.add(new Case(shape,engine,n));
        }
        System.out.println("round,layout,engine,workers,first_ms,last_batch_ms,total_ms,cpu_ms");
        Random random=new Random(229);
        for(int round=-1;round<=9;round++) {
            Collections.shuffle(cases,random);
            for(Case c:cases) new Bench().run(base,c,round,references.get(c.shape));
            System.err.println("Completed round "+round);
        }
    }
}
