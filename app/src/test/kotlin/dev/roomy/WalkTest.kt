package dev.roomy

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.*
import java.nio.file.attribute.BasicFileAttributes

class WalkTest {
    private val reader=Walk.Reader { path,b,i ->
        val a=Files.readAttributes(Paths.get(path),BasicFileAttributes::class.java,LinkOption.NOFOLLOW_LINKS)
        b.sizes[i]=when {
            a.isDirectory -> Walk.DIRECTORY
            a.isRegularFile -> a.size()
            else -> Walk.SKIP
        }
        b.dates[i]=a.lastModifiedTime().toMillis()/1000
    }

    @Test fun countsAndCancellation() = runBlocking {
        assertEquals(8,Walk.workers(0,8))
        assertEquals(4,Walk.workers(4,8))
        val root=Files.createTempDirectory("walk")
        try {
            val dir=Files.createDirectories(root.resolve("DCIM/Camera"))
            Files.createDirectory(root.resolve("empty"))
            Files.createSymbolicLink(dir.resolve("loop"),root)
            val expected=HashMap<String,Long>()
            repeat(6000) { i ->
                val parent=if(i<4800) dir else Files.createDirectories(root.resolve("folder${i%30}"))
                val path=parent.resolve("file$i")
                Files.write(path,ByteArray(i%300))
                expected[root.relativize(path).toString()]=(i%300).toLong()
            }
            for(n in Walk.choices.drop(1)) {
                val builder=PreviewBuilder()
                var count=0
                val start=System.nanoTime()
                val result=Walk.scan(root.toFile(),n,reader) {
                    if(count++%30==0) {
                        val snapshot=builder.snapshot(it)
                        assertEquals(it.root.bytes,snapshot.bytes)
                        assertEquals(minOf(100,it.files.size),snapshot.rows.size)
                    }
                }
                println("$n workers: ${(System.nanoTime()-start)/1e6} ms")
                assertEquals(6000,result.root.count)
                assertEquals(expected.values.sum(),result.root.bytes)
                assertEquals(expected,result.files.associate { it.path to it.bytes })
                assertEquals(4800,result.folders.getValue("DCIM/Camera").count)
                assertTrue("empty" in result.folders)
                assertEquals(0,result.skipped)
            }
            var visits=0
            val job=launch { Walk.scan(root.toFile(),8,reader) { visits++; cancel() } }
            job.join()
            assertTrue(job.isCancelled)
            assertEquals(1,visits)
        } finally {
            Files.walk(root).use { paths -> paths.sorted(Comparator.reverseOrder()).forEach { Files.delete(it) } }
        }
    }

    @Test fun reviewTotalsAndPaths() {
        val t=Tree()
        val folder=t.folder("Download/nested")
        t.file(folder,"one.APK",5000000000L,1)
        t.file(folder,"two.mov",800000000,1)
        t.file(folder,"three.MP4",700000000,0)
        t.file(t.root,"backup",500000000,1)
        t.file(t.root,"smaller",499999999,1)
        t.finish()
        t.groups.values.forEach { assertEquals(1,it.matches.size) }
        assertEquals(1,t.groups.getValue(Category.LARGE).smaller.size)
        assertEquals("Download/nested/one.APK",(PreviewBuilder().snapshot(t).rows.first() as DiskFile).path)
        assertEquals(6500000000L,folder.bytes)
        t.remove(t.files.first())
        assertEquals(1500000000L,folder.bytes)
        assertEquals(0L,t.groups.getValue(Category.APK).bytes)
        assertEquals(4,t.root.count)
        assertEquals(t.root.bytes,tilesFor(t.root.children,t.root.bytes).sumOf { it.bytes })
    }
}
