package dev.roomy

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import android.graphics.Canvas
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*
import java.io.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],qualifiers="w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Screenshots {
    @get:Rule val ui=createAndroidComposeRule<ComponentActivity>()
    @Test fun folderLongPress() {
        val dir=java.nio.file.Files.createTempDirectory(Scans.base.apply { mkdirs() }.toPath(),"Clips").toFile()
        try {
            dir.resolve("sample").writeText("hello")
            val tree=Tree()
            tree.file(tree.folder(dir.name),"sample",5,1)
            val files=ScanState(Result(Mode.DEEP,55,4,tree.finish()))
            ui.setContent { Roomy(Access(true,true,100,200),files,ScanState(),{}, {_,_->},{_,_->},{}) }
            for (i in 0..1) {
                ui.onAllNodesWithText(dir.name)[i].performTouchInput { longClick() }
                ui.waitUntil(5000) { ui.onAllNodesWithText("Delete permanently").fetchSemanticsNodes().isNotEmpty() }
                ui.onNodeWithText("Delete entire folder?").assertExists()
                if (i==0) capture("folder-delete",true)
                ui.onNodeWithText("Cancel").performClick()
                assertTrue(dir.resolve("sample").exists())
            }
            ui.onAllNodesWithText(dir.name)[0].performClick()
            ui.onAllNodesWithText("sample").assertCountEquals(2)
        } finally { dir.deleteRecursively() }
    }

    @Test fun benchmarkReport() {
        val file=File.createTempFile("private-file", ".txt",Scans.base.apply { mkdirs() })
        try {
            file.writeText("test")
            val stages=mutableListOf<String>()
            val power=checkNotNull(ui.activity.getSystemService(android.os.PowerManager::class.java))
            val report=kotlinx.coroutines.runBlocking {
                Benchmark.run(power) { stage,preview -> if(preview==null) stages.add(stage) }
            }
            assertEquals(10,stages.size)
            assertFalse(report.contains(file.name))
            assertFalse(report.contains(file.parent!!))
            ui.setContent { BenchmarkDialog(ui.activity,report,{},null) }
            ui.onNodeWithText("Copy full report").performScrollTo().performClick()
            ui.waitForIdle()
            val clipboard=ui.activity.getSystemService(android.content.ClipboardManager::class.java)!!
            assertEquals(report,clipboard.primaryClip!!.getItemAt(0).text.toString())
        } finally { file.delete() }
    }


    private fun capture(name: String, dialog: Boolean = false) {
        ui.waitForIdle()
        val bitmap=ui.runOnIdle {
            val view=if(dialog) org.robolectric.shadows.ShadowDialog.getLatestDialog().window!!.decorView
                else ui.activity.findViewById<android.view.View>(android.R.id.content)
            Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888).also {
                view.draw(Canvas(it))
            }
        }
        File("screenshots").mkdirs()
        File("screenshots/$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
    }

    @Test fun browse() {
        val tree=Tree()
        val names=listOf("DCIM","Download","Movies","Pictures","Music","Documents","Podcasts")
        listOf(218,127,85,61,45,24,13).forEachIndexed { i,count ->
            val folder=tree.folder(names[i])
            val ext=listOf("jpg","zip","mp4","png","flac","pdf","mp3")[i]
            repeat(count) { tree.file(folder,"Item_${1000+it}.$ext",75500000L+it*123456L,1750000000L) }
        }
        tree.file(tree.folder("Movies"),"Sunrise.mp4",1800000000,1750000000L)
        tree.file(tree.folder("Download"),"Project archive.zip",1350000000,1750000000L)
        tree.file(tree.folder("Download"),"Player.apk",400000000,1750000000L)
        tree.file(tree.folder("Documents"),"Archive.bin",500000000,1750000000L)
        tree.finish()
        val packages=listOf("Video editor","Music","Photos","Messenger","Maps","Files","Calendar","Recorder")
            .mapIndexed { i,name -> AppSize(name,name,1200000000L/(i+1),5000000000L/(i+1),1000000000L/(i+1)) }
        val apps=ScanState(Result(Mode.APPS,740,8,apps=AppResult(packages,0)))
        val files=ScanState(Result(Mode.DEEP,1280,8,tree))
        var requested: Mode?=null
        ui.setContent { Roomy(Access(true,true,34500000000,128000000000),files,apps,{requested=it}, {_,_->},{_,_->},{}) }
        capture("map")
        ui.onNodeWithText("Review").performClick()
        capture("review")
        ui.onNodeWithTag("LARGE").performClick()
        capture("review-large")
        ui.onNodeWithText("Under 500 MB",substring=true).assertExists()
        ui.onNode(hasScrollToIndexAction()).performScrollToIndex(120)
        ui.onNodeWithTag("nav-REVIEW").performClick()
        ui.onNodeWithTag("nav-FILES").performClick()
        capture("files")
        ui.onNodeWithText("Sunrise.mp4").performClick()
        ui.onNodeWithText("Open").assertExists()
        capture("file-details",true)
        ui.onNodeWithText("Delete file…").performClick()
        ui.onNodeWithText("Permanently delete file?").assertExists()
        ui.onNodeWithText("Cancel").performClick()
        ui.onNodeWithContentDescription("Close").performClick()
        ui.onNodeWithContentDescription("Scan workers").performClick()
        ui.onNodeWithText("8").performClick()
        ui.onNodeWithText("Next deep scan: 8 workers").assertExists()
        capture("workers",true)
        ui.onNodeWithText("Save").performClick()
        assertEquals(8,Scanning.workers(ui.activity))
        ui.onNodeWithContentDescription("Scan workers").performClick()
        ui.onNodeWithText("4").performClick()
        ui.onNodeWithText("Scan now").performClick()
        ui.waitForIdle()
        assertEquals(Mode.DEEP,requested)
        assertEquals(4,Scanning.workers(ui.activity))
        ui.onNodeWithContentDescription("Scan workers").performClick()
        ui.onNodeWithText("Benchmark workers").performClick()
        capture("benchmark",true)
        ui.onNodeWithText("Start benchmark").performClick()
        ui.waitForIdle()
        assertEquals(Mode.BENCH,requested)
        assertEquals(4,Scanning.workers(ui.activity))
        ui.onNodeWithText("Apps").performClick()
        capture("apps")
    }

    @Test fun provider() {
        val file=File.createTempFile("Roomy #", ".txt",Scans.base.apply { mkdirs() })
        try {
            file.writeText("test")
            val uri=ViewerProvider.uri(file.name)
            assertEquals(file.canonicalFile,ViewerProvider.resolve(Scans.base,uri))
            assertThrows(FileNotFoundException::class.java) { ViewerProvider().openFile(uri,"rw") }
            assertThrows(FileNotFoundException::class.java) {
                ViewerProvider.resolve(Scans.base,ViewerProvider.uri("../outside"))
            }
            val intent=ViewerProvider.intent(DiskFile(file.name,"",4,1))
            assertEquals(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,intent.flags)
        } finally { file.delete() }
    }
}
