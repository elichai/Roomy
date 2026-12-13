package dev.roomy

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files

class FolderDeletionTest {
    @Test fun filesAddedDuringDeletionSurvive() = runBlocking {
        val root = Files.createTempDirectory("roomy").toFile()
        try {
            val folder = root.resolve("batch").apply { mkdir() }
            repeat(100) { folder.resolve("item$it").createNewFile() }
            val late = folder.resolve("late")
            val plan = FolderDeletion.inspect(root,"batch")
            var removed = 0
            assertFalse(plan.delete {
                if (it == 100 && !late.exists()) late.writeText("keep")
                removed = it
            })
            assertEquals(100, removed)
            assertEquals("keep",late.readText())
        } finally { root.deleteRecursively() }
        Unit
    }

    @Test fun checkedRemoval() = runBlocking {
        val root = Files.createTempDirectory("roomy").toFile()
        try {
            val target = root.resolve("A B").apply { mkdir() }
            val sibling = root.resolve("keep").apply { writeText("safe") }
            target.resolve("sub/empty").mkdirs()
            target.resolve("sub/.hidden").writeText("foo")
            val file = target.resolve("file").apply { writeText("bar") }
            suspend fun inspect() = FolderDeletion.inspect(root,"A B")
            val plan = inspect()
            assertEquals(6L,plan.bytes)
            assertEquals(2,plan.files)
            assertEquals(2,plan.subfolders)
            file.appendText("changed")
            assertFalse(plan.delete {})
            assertTrue(file.exists())
            val before = inspect()
            target.resolve("new").createNewFile()
            assertFalse(before.delete {})
            assertTrue(target.resolve("new").exists())
            val link = target.resolve("link").toPath()
            Files.createSymbolicLink(link,sibling.toPath())
            assertTrue(runCatching { inspect() }.isFailure)
            Files.delete(link)
            for (path in listOf("",".","..","/","../A B","A B/..","keep"))
                assertTrue(runCatching { FolderDeletion.inspect(root,path) }.isFailure)
            var removed = 0
            assertTrue(inspect().delete { removed=it })
            assertEquals(6,removed)
            assertFalse(target.exists())
            assertEquals("safe",sibling.readText())
            target.mkdir()
            assertTrue(inspect().delete {})
        } finally { root.deleteRecursively() }
        Unit
    }
}
