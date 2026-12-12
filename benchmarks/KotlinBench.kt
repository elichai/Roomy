package dev.roomy.current

import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Paths
import java.nio.file.attribute.BasicFileAttributes
import java.util.function.IntConsumer

fun interface Stat {
    fun read(path: String, dates: LongArray, i: Int): Long
}

private val nio = Walk.Reader { path, batch, i ->
    val a = Files.readAttributes(Paths.get(path), BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
    batch.sizes[i] = when {
        a.isDirectory -> Walk.DIRECTORY
        a.isRegularFile -> a.size()
        else -> Walk.SKIP
    }
    batch.dates[i] = a.lastModifiedTime().toMillis() / 1000
}

internal fun scan(root: File, workers: Int, stat: Stat?, progress: IntConsumer): Tree = runBlocking {
    val reader = if (stat == null) nio else Walk.Reader { path, batch, i ->
        batch.sizes[i] = stat.read(path, batch.dates, i)
    }
    Walk.scan(root, workers, reader) { progress.accept(it.files.size) }
}
