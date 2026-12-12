package dev.roomy

import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import java.io.File
import java.util.ArrayDeque

internal object Walk {
    const val DIRECTORY = -1L
    const val SKIP = -2L
    const val UNKNOWN = -3L
    private const val CHUNK = 96
    val choices = listOf(0, 1, 2, 4, 6, 8, 12, 16)
    fun workers(setting: Int, cores: Int = Runtime.getRuntime().availableProcessors()) =
        if (setting in choices && setting != 0) setting else cores.coerceIn(2, 8)

    class Batch(val path: String, var names: Array<String>? = null, val from: Int = 0) {
        val sizes = LongArray(names?.let { minOf(CHUNK, it.size - from) } ?: 0)
        val dates = LongArray(sizes.size)
    }

    fun interface Reader {
        fun read(path: String, batch: Batch, index: Int)
    }

    /** Fixed number of consumers on the shared I/O pool. Only the caller mutates the tree. */
    suspend fun scan(base: File, workers: Int, reader: Reader, publish: (Tree) -> Unit): Tree = coroutineScope {
        require(workers in 1..16)
        val limit = workers * 2
        val jobs = Channel<Batch>(limit)
        val done = Channel<Batch>(limit)
        repeat(workers) {
            launch(Dispatchers.IO) {
                for (batch in jobs) {
                    ensureActive()
                    val dir = File(base, batch.path)
                    val names = batch.names
                    if (names == null) batch.names = dir.list()
                    else {
                        val prefix = dir.path + "/"
                        for (i in batch.sizes.indices) {
                            if (i % 16 == 0) ensureActive()
                            reader.read(prefix + names[batch.from + i], batch, i)
                        }
                    }
                    done.send(batch)
                }
            }
        }
        val queue = ArrayDeque<Batch>()
        val tree = Tree()
        queue.add(Batch(""))
        var active = 0
        while (queue.isNotEmpty() || active != 0) {
            ensureActive()
            while (active < limit && queue.isNotEmpty()) {
                val batch = queue.removeFirst()
                val next = batch.from + CHUNK
                if (next < (batch.names?.size ?: 0))
                    queue.addFirst(Batch(batch.path, batch.names, next))
                jobs.send(batch)
                active++
            }
            val batch = done.receive()
            active--
            val names = batch.names
            when {
                names == null -> {
                    check(batch.path.isNotEmpty()) { "Storage unavailable" }
                    tree.skipped++
                }
                batch.sizes.isEmpty() -> if (names.isNotEmpty()) queue.addFirst(Batch(batch.path, names))
                else -> {
                    val folder = tree.folder(batch.path)
                    for (i in batch.sizes.indices) {
                        val name = names[batch.from + i]
                        when (val size = batch.sizes[i]) {
                            DIRECTORY -> {
                                val path = if (batch.path.isEmpty()) name else batch.path + "/" + name
                                tree.folder(path)
                                queue.addLast(Batch(path))
                            }
                            UNKNOWN -> tree.skipped++
                            SKIP -> Unit
                            else -> tree.file(folder, name, size, batch.dates[i])
                        }
                    }
                    publish(tree)
                }
            }
        }
        jobs.close()
        ensureActive()
        tree.finish()
    }
}
