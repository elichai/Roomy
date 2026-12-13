package dev.roomy

import java.io.File
import java.nio.file.*
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.FileTime
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** A fixed list of approved paths. Never recursively delete whatever happens to be present later. */
internal class FolderDeletion private constructor(
    private val root: Path, val relative: String, private val entries: Map<Path, Stamp>
) {
    private data class Stamp(val directory: Boolean, val key: Any?, val modified: FileTime, val bytes: Long)
    val files = entries.values.count { !it.directory }
    val subfolders = entries.size - files - 1
    val bytes = entries.values.sumOf { it.bytes }
    val path get() = root.resolve(relative).toString()

    companion object {
        private fun stamp(attrs: BasicFileAttributes): Stamp {
            check(attrs.isRegularFile || attrs.isDirectory)
            return Stamp(attrs.isDirectory,attrs.fileKey(),attrs.lastModifiedTime(),
                if (attrs.isDirectory) 0 else attrs.size())
        }

        suspend fun inspect(base: File, relative: String): FolderDeletion {
            require(!relative.startsWith('/') && relative.split('/').none { it.isEmpty() || it == "." || it == ".." })
            val root = base.toPath().toRealPath()
            val target = root.resolve(relative)
            require(target != root && target.startsWith(root) && target.toRealPath() == target)
            val context = currentCoroutineContext()
            val entries = LinkedHashMap<Path, Stamp>()
            // Default walk does not follow symbolic links. Any failed visit aborts the whole preview.
            Files.walkFileTree(target, object : SimpleFileVisitor<Path>() {
                override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
                    context.ensureActive()
                    entries[dir] = stamp(attrs)
                    return FileVisitResult.CONTINUE
                }
                override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                    context.ensureActive()
                    entries[file] = stamp(attrs)
                    return FileVisitResult.CONTINUE
                }
            })
            check(entries[target]?.directory == true)
            return FolderDeletion(root,relative,entries)
        }
    }

    suspend fun delete(progress: (Int) -> Unit): Boolean {
        var removed = 0
        return try {
            check(inspect(root.toFile(),relative).entries == entries)
            for (item in entries.keys.toList().asReversed()) {
                currentCoroutineContext().ensureActive()
                val expected = entries.getValue(item)
                check(item.toRealPath() == item)
                val now = stamp(Files.readAttributes(item,BasicFileAttributes::class.java,LinkOption.NOFOLLOW_LINKS))
                // Removing children changes their parent directory's modification time.
                check(if (expected.directory) now.directory && now.key == expected.key else now == expected)
                Files.delete(item)
                removed++
                if (removed % 100 == 0) progress(removed)
            }
            true
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        } finally {
            progress(removed)
        }
    }
}
