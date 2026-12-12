package dev.roomy;

import java.io.File;
import java.util.ArrayDeque;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** Workers only read filesystem metadata. One coordinator owns the tree. */
final class Walk {
    interface Reader { void read(String path, Batch batch, int slot); }
    static final int DIRECTORY = -1, SKIP = -2, UNKNOWN = -3, CHUNK = 96;
    static final class Batch {
        final String path;
        String[] names;
        final int from;
        final long[] sizes, dates;
        Batch(String path, String[] names, int from) {
            this.path = path;
            this.names = names;
            this.from = from;
            int length = names == null ? 0 : Math.min(CHUNK, names.length-from);
            sizes = new long[length];
            dates = new long[length];
        }
    }

    static Tree scan(File base, int threads, Reader reader, Runnable check, Consumer<Tree> publish) {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CompletionService<Batch> done = new ExecutorCompletionService<>(pool);
        ArrayDeque<Batch> queue = new ArrayDeque<>();
        queue.add(new Batch("", null, 0));
        Tree tree = new Tree();
        int pending = 0;
        try {
            while (!queue.isEmpty() || pending != 0) {
                check.run();
                while (pending < threads*2 && !queue.isEmpty()) {
                    Batch b = queue.removeFirst();
                    int next = b.from+CHUNK;
                    if (b.names != null && next < b.names.length)
                        queue.addFirst(new Batch(b.path,b.names,next));
                    done.submit(() -> {
                        check.run();
                        File dir = new File(base,b.path);
                        if (b.names == null) b.names = dir.list();
                        else {
                            String prefix = dir.getPath()+"/";
                            for (int i=0;i<b.sizes.length;i++) {
                                if ((i & 15)==0) check.run();
                                reader.read(prefix+b.names[b.from+i],b,i);
                            }
                        }
                        return b;
                    });
                    pending++;
                }
                Batch b = done.take().get();
                pending--;
                if (b.names == null) {
                    if (b.path.isEmpty()) throw new IllegalStateException("Cannot list root");
                    tree.skipped++;
                } else if (b.sizes.length==0) {
                    if (b.names.length>0) queue.addFirst(new Batch(b.path,b.names,0));
                } else {
                    Tree.Node dir = tree.folder(b.path);
                    for (int i=0;i<b.sizes.length;i++) {
                        String name=b.names[b.from+i];
                        long size=b.sizes[i];
                        if (size==DIRECTORY) {
                            String path=b.path.isEmpty()?name:b.path+"/"+name;
                            tree.folder(path);
                            queue.addLast(new Batch(path,null,0));
                        } else if (size>=0) tree.file(dir,name,size,b.dates[i]);
                        else if (size==UNKNOWN) tree.skipped++;
                    }
                    publish.accept(tree);
                }
            }
            check.run();
            tree.finish();
            return tree;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new CancellationException();
        } catch (ExecutionException e) {
            throw new IllegalStateException(e.getCause());
        } finally { pool.shutdownNow(); }
    }
}
