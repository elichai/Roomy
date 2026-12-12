package dev.roomy;

import android.app.usage.*;
import android.content.*;
import android.content.pm.*;
import android.database.Cursor;
import android.os.*;
import android.provider.MediaStore;
import android.system.*;
import java.io.*;
import java.util.*;
import java.util.function.Consumer;
import dev.roomy.Tree.Node;

final class Scans {
    static final File BASE = Environment.getExternalStorageDirectory();

    static Tree indexed(Context context, CancellationSignal signal, Consumer<Tree> publish) {
        Tree tree = new Tree();
        String[] columns = {"relative_path", "_display_name", "_size", "date_modified"};
        try (Cursor c = context.getContentResolver().query(
                MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
                columns, "mime_type IS NOT NULL AND is_pending=0 AND is_trashed=0",
                null, null, signal)) {
            if (c == null) throw new IllegalStateException();
            String previous = null;
            Node dir = tree.root;
            while (c.moveToNext()) {
                signal.throwIfCanceled();
                String path = c.getString(0), name = c.getString(1);
                if (path == null || name == null || name.contains("/") || c.isNull(2)) {
                    tree.skipped++;
                    continue;
                }
                if (!path.equals(previous)) {
                    previous = path;
                    if (path.endsWith("/")) path = path.substring(0, path.length()-1);
                    dir = tree.folder(path);
                }
                tree.file(dir, name, c.getLong(2), c.getLong(3));
                if ((tree.files.size() & 127)==0) publish.accept(tree);
            }
        }
        tree.finish();
        return tree;
    }

    static Tree deep(CancellationSignal signal, Consumer<Tree> publish) {
        int threads = Math.min(4, Math.max(2, Runtime.getRuntime().availableProcessors()));
        return Walk.scan(BASE, threads, (path,b,i) -> {
            try {
                StructStat stat = Os.lstat(path);
                b.sizes[i] = OsConstants.S_ISDIR(stat.st_mode) ? Walk.DIRECTORY :
                        OsConstants.S_ISREG(stat.st_mode) ? stat.st_size : Walk.SKIP;
                b.dates[i] = stat.st_mtime;
            } catch (ErrnoException e) { b.sizes[i] = Walk.UNKNOWN; }
        }, signal::throwIfCanceled, publish);
    }

    static Tree apps(Context context, CancellationSignal signal, Consumer<Tree> publish) {
        PackageManager pm = context.getPackageManager();
        StorageStatsManager stats = context.getSystemService(StorageStatsManager.class);
        Tree tree = new Tree();
        Map<Integer,Node> uids = new HashMap<>();
        List<ApplicationInfo> installed = pm.getInstalledApplications(0);
        for (ApplicationInfo info : installed) {
            signal.throwIfCanceled();
            if (!tree.files.isEmpty()) publish.accept(tree);
            Node shared = uids.get(info.uid);
            if (shared != null) {
                shared.files++;
                continue;
            }
            try {
                StorageStats s = stats.queryStatsForUid(info.storageUuid, info.uid);
                if (s.getAppBytes() + s.getDataBytes() <= 0) continue;
                Node app = new Node(null, info.loadLabel(pm).toString(), false);
                app.pkg = info.packageName;
                app.code = s.getAppBytes();
                app.cache = s.getCacheBytes();
                app.data = s.getDataBytes();
                app.bytes = app.code + app.data; // Data already includes cache.
                app.files = 1;
                uids.put(info.uid, app);
                tree.files.add(app);
            } catch (IOException | RuntimeException e) { tree.skipped++; }
        }
        tree.finish();
        return tree;
    }

    static File checked(Node n) throws IOException, ErrnoException {
        File f = new File(BASE, n.path());
        if (!f.getCanonicalPath().equals(f.getAbsolutePath())
                || !f.getPath().startsWith(BASE.getPath() + "/")) throw new IOException();
        StructStat stat = Os.lstat(f.getPath());
        if (!OsConstants.S_ISREG(stat.st_mode) || stat.st_size != n.bytes ||
                stat.st_mtime != n.modified) throw new IOException();
        return f;
    }
}
