package dev.roomy

import java.util.PriorityQueue

internal sealed interface Entry {
    val name: String
    val bytes: Long
}

internal class Folder(val path: String, val parent: Folder? = null) : Entry {
    override val name = if (path.isEmpty()) "Shared storage" else path.substringAfterLast('/')
    override var bytes = 0L
    var count = 0
    val children = ArrayList<Entry>()

    fun adjust(size: Long, delta: Int) {
        var folder: Folder? = this
        while (folder != null) {
            folder.bytes += size
            folder.count += delta
            folder = folder.parent
        }
    }

    fun snapshot() = Folder(path).also { it.bytes = bytes; it.count = count }
}

internal class DiskFile(
    override val name: String, val directory: String,
    override val bytes: Long, val modified: Long
) : Entry {
    val path get() = if (directory.isEmpty()) name else "$directory/$name"
}

internal data class AppSize(
    override val name: String, val pkg: String, val code: Long,
    val data: Long, val cache: Long, val packages: Int = 1
) : Entry {
    override val bytes get() = code + data // Android includes cache in the data total.
}

internal enum class Category(val title: String, val reason: String) {
    VIDEO("Large videos", "500 MB+"), DOWNLOAD("Old downloads", "90+ days old"),
    LARGE("Other large files", "500 MB+"), APK("Installers", "APK")
}

internal class Group(val category: Category) {
    val matches = ArrayList<DiskFile>()
    val smaller = ArrayList<DiskFile>()
    var bytes = 0L
    fun add(file: DiskFile, included: Boolean) {
        if (included) {
            matches.add(file)
            bytes += file.bytes
        } else smaller.add(file)
    }
}

internal val bySize = Comparator<Entry> { a, b ->
    val sizeOrder = b.bytes.compareTo(a.bytes)
    if (sizeOrder != 0) sizeOrder else a.name.compareTo(b.name,ignoreCase = true)
}
private val videoExtensions = setOf("mp4","mov","avi","m4v","3gp","webm","mkv","mpeg","wmv","flv")

internal class Tree {
    val root = Folder("")
    val folders = hashMapOf("" to root)
    val files = ArrayList<DiskFile>()
    val videos = ArrayList<DiskFile>()
    val downloads = ArrayList<DiskFile>()
    val old = ArrayList<DiskFile>()
    val groups = Category.entries.associateWith(::Group)
    var skipped = 0

    fun folder(path: String): Folder {
        folders[path]?.let { return it }
        val parent = folder(path.substringBeforeLast('/', ""))
        return Folder(path, parent).also {
            folders[path] = it
            parent.children.add(it)
        }
    }

    fun file(dir: Folder, name: String, size: Long, modified: Long) {
        val entry = DiskFile(name, dir.path, size.coerceAtLeast(0), modified)
        dir.children.add(entry)
        dir.adjust(entry.bytes, 1)
        files.add(entry)
    }

    /** Called once by the coordinator, after the final snapshot. */
    fun finish(now: Long = System.currentTimeMillis()/1000): Tree {
        files.sortWith(bySize)
        for (file in files) {
            val download = file.directory.equals("Download",true) || file.directory.startsWith("Download/",true)
            val ext = file.name.substringAfterLast('.', "").lowercase()
            val video = ext in videoExtensions
            if (video) videos.add(file)
            if (download) downloads.add(file)
            if (file.modified in 1 until now-365L*86400) old.add(file)
            if (file.bytes == 0L) continue
            val category = when {
                ext == "apk" -> Category.APK
                download && file.modified in 1..now-90L*86400 -> Category.DOWNLOAD
                video -> Category.VIDEO
                else -> Category.LARGE
            }
            groups.getValue(category).add(file,
                category == Category.APK || category == Category.DOWNLOAD || file.bytes >= 500_000_000L)
        }
        folders.values.forEach { it.children.sortWith(bySize) }
        return this
    }

    fun remove(file: DiskFile) {
        if (!files.remove(file)) return
        videos.remove(file)
        downloads.remove(file)
        old.remove(file)
        for (group in groups.values) {
            if (group.matches.remove(file)) group.bytes -= file.bytes
            else group.smaller.remove(file)
        }
        val parent = folders.getValue(file.directory)
        parent.children.remove(file)
        parent.adjust(-file.bytes, -1)
        generateSequence(parent) { it.parent }.forEach { it.children.sortWith(bySize) }
    }
}

internal data class Preview(
    val rows: List<Entry>, val count: Int, val bytes: Long = 0,
    val topLevel: List<Entry> = emptyList()
)

internal class PreviewBuilder {
    private val largest = PriorityQueue<DiskFile>(bySize.reversed())
    private var cursor = 0
    fun snapshot(tree: Tree): Preview {
        while (cursor < tree.files.size) {
            val file = tree.files[cursor++]
            if (largest.size == 100) {
                if (bySize.compare(file, largest.peek()) >= 0) continue
                largest.poll()
            }
            largest.add(file)
        }
        // Files are immutable. Only folders need copying before publication.
        val top = tree.root.children.map { if (it is Folder) it.snapshot() else it }.sortedWith(bySize)
        return Preview(largest.sortedWith(bySize), cursor, tree.root.bytes, top)
    }
}
