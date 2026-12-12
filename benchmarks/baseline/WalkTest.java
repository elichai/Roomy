package dev.roomy;

import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

public final class WalkTest {
    static void check(boolean ok) { if(!ok) throw new AssertionError(); }
    static void read(String path, Walk.Batch b, int i) {
        try {
            BasicFileAttributes s=Files.readAttributes(Paths.get(path),BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS);
            b.sizes[i]=s.isDirectory()?Walk.DIRECTORY:s.isRegularFile()?s.size():Walk.SKIP;
            b.dates[i]=s.lastModifiedTime().toMillis()/1000;
        } catch(Exception e) { throw new AssertionError(e); }
    }
    public static void main(String[] args) throws Exception {
        Path base=Files.createTempDirectory("roomy-walk");
        try {
            Files.createDirectories(base.resolve("empty"));
            Path big=Files.createDirectories(base.resolve("DCIM/Camera"));
            Files.createSymbolicLink(big.resolve("loop"),base);
            long bytes=0;
            for(int i=0;i<6000;i++) {
                Path d=i<4800?big:Files.createDirectories(base.resolve("folder"+(i%30)));
                Files.write(d.resolve("file"+i),new byte[i%300]);
                bytes+=i%300;
            }
            for(int n:new int[]{1,4,4,1,1,4,4,1}) {
                Preview p=new Preview();
                Set<Thread> threads=ConcurrentHashMap.newKeySet();
                AtomicInteger count=new AtomicInteger();
                long start=System.nanoTime();
                Tree result=Walk.scan(base.toFile(),n,(path,b,i)->{
                    threads.add(Thread.currentThread());
                    read(path,b,i);
                },()->{},t->{
                    if(count.getAndIncrement()%30==0){
                        Tree snapshot=p.copy(t);
                        check(snapshot.root.files==t.files.size());
                        check(snapshot.files.size()==Math.min(100,t.files.size()));
                        check(snapshot.root.bytes==t.root.bytes);
                    }
                });
                double ms=(System.nanoTime()-start)/1000000.0;
                check(threads.size()==n && result.root.bytes==bytes && result.files.size()==6000);
                check(result.folders.get("DCIM/Camera").files==4800 && result.folders.containsKey("empty"));
                check(result.skipped==0 && result.files.get(0).bytes==299);
                System.out.printf("%d workers: %.2f ms%n",n,ms);
            }
            AtomicInteger visits=new AtomicInteger();
            try {
                Walk.scan(base.toFile(),4,WalkTest::read,()->{
                    if(visits.get()>0) throw new CancellationException();
                },t->visits.incrementAndGet());
                throw new AssertionError("not canceled");
            } catch(CancellationException expected) { check(visits.get()==1); }
            System.out.println("PASS");
        } finally {
            try(java.util.stream.Stream<Path> paths=Files.walk(base)) {
                paths.sorted(Comparator.reverseOrder()).forEach(path->path.toFile().delete());
            }
        }
    }
}
