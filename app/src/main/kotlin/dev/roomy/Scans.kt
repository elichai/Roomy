package dev.roomy

import android.app.usage.StorageStatsManager
import android.content.Context
import android.os.CancellationSignal
import android.os.Environment
import android.provider.MediaStore
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import kotlinx.coroutines.*
import java.io.*

internal object Scans {
    val base: File get() = Environment.getExternalStorageDirectory()

    suspend fun indexed(context: Context, signal: CancellationSignal, publish: (Tree) -> Unit): Tree {
        val tree = Tree()
        val columns = arrayOf("relative_path", "_display_name", "_size", "date_modified")
        val uri = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val query = "mime_type IS NOT NULL AND is_pending=0 AND is_trashed=0"
        checkNotNull(context.contentResolver.query(uri,columns,query,null,null,signal)).use { cursor ->
            var previous: String? = null
            var dir = tree.root
            while (cursor.moveToNext()) {
                currentCoroutineContext().ensureActive()
                val path = cursor.getString(0)
                val name = cursor.getString(1)
                if (path == null || name.isNullOrEmpty() || '/' in name || cursor.isNull(2)) {
                    tree.skipped++
                    continue
                }
                if (path != previous) {
                    previous = path
                    dir = tree.folder(path.trimEnd('/'))
                }
                tree.file(dir, name, cursor.getLong(2), cursor.getLong(3))
                if (tree.files.size % 128 == 0) publish(tree)
            }
        }
        return tree.finish()
    }

    suspend fun deep(workers: Int, publish: (Tree) -> Unit) =
        Walk.scan(base, workers, Walk.Reader { path, batch, i ->
            try {
                val stat = Os.lstat(path)
                batch.sizes[i] = when {
                    OsConstants.S_ISDIR(stat.st_mode) -> Walk.DIRECTORY
                    OsConstants.S_ISREG(stat.st_mode) -> stat.st_size
                    else -> Walk.SKIP
                }
                batch.dates[i] = stat.st_mtime
            } catch (_: ErrnoException) { batch.sizes[i] = Walk.UNKNOWN }
        }, publish)

    suspend fun apps(context: Context, publish: (Collection<AppSize>) -> Unit): AppResult {
        val pm = context.packageManager
        val stats = context.getSystemService(StorageStatsManager::class.java)!!
        val found = HashMap<Int,AppSize>()
        var skipped = 0
        for (info in pm.getInstalledApplications(0)) {
            currentCoroutineContext().ensureActive()
            val shared = found[info.uid]
            if (shared != null) {
                found[info.uid] = shared.copy(packages = shared.packages + 1)
                continue
            }
            try {
                val s = stats.queryStatsForUid(info.storageUuid, info.uid)
                if (s.appBytes + s.dataBytes <= 0) continue
                found[info.uid] = AppSize(info.loadLabel(pm).toString(), info.packageName,
                    s.appBytes, s.dataBytes, s.cacheBytes)
            } catch (_: IOException) { skipped++ }
              catch (_: RuntimeException) { skipped++ }
            publish(found.values)
        }
        return AppResult(found.values.sortedWith(bySize), skipped)
    }

    fun delete(context: Context, file: DiskFile) {
        val target = ViewerProvider.resolve(base, ViewerProvider.uri(file.path))
        val stat = Os.lstat(target.path)
        check(OsConstants.S_ISREG(stat.st_mode) && stat.st_size == file.bytes && stat.st_mtime == file.modified)
        check(target.delete())
        runCatching { android.media.MediaScannerConnection.scanFile(context,arrayOf(target.path),null,null) }
    }
}
