package dev.roomy

import android.content.*
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import java.io.File

@Composable internal fun WorkerDialog(context: Context,close: ()->Unit,runScan: ()->Unit) {
    val prefs=Scanning.prefs(context)
    var selected by remember { mutableIntStateOf(prefs.getInt("workers",0)) }
    AlertDialog(onDismissRequest=close,containerColor=Ivory,title={ Heading("Deep scan workers",sp=23) },
        text={
            Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Text("Auto uses up to eight workers based on the CPUs Android makes available. Try different limits on the same files.")
                val choices=Walk.choices
                for (row in choices.chunked(4)) {
                    Row(horizontalArrangement=Arrangement.spacedBy(5.dp)) {
                        row.forEach { n ->
                            Surface(onClick={selected=n},modifier=Modifier.weight(1f).heightIn(min=46.dp),
                                shape=shape,color=if(n==selected) Pine else Soft) {
                                Box(contentAlignment=Alignment.Center) {
                                    Text(if(n==0) "Auto" else n.toString(),color=if(n==selected) Ivory else Ink,
                                        fontWeight=FontWeight.Bold,fontSize=14.sp)
                                }
                            }
                        }
                    }
                }
                Text("Next deep scan: ${Walk.workers(selected)} workers",color=Pine,fontWeight=FontWeight.Bold)
                val history=prefs.getString("history","").orEmpty().trim()
                if(history.isNotEmpty()) {
                    HorizontalDivider()
                    Text("Recent deep scans",fontWeight=FontWeight.Bold)
                    history.lines().forEach { Text(it,fontSize=12.sp,lineHeight=16.sp,color=Sub) }
                }
            }
        },confirmButton={
            Action("Scan now",true) { prefs.edit().putInt("workers",selected).apply();runScan() }
        },dismissButton={
            TextButton(onClick={prefs.edit().putInt("workers",selected).apply();close()}) { Text("Save") }
        })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun FileDialog(file: DiskFile,allowDelete: Boolean,close: ()->Unit,
                                    open: (DiskFile,()->Unit)->Unit,delete: (DiskFile)->Unit) {
    val context=LocalContext.current
    var confirm by remember(file) { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest=close,containerColor=Ivory,
        sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)) {
        Column(margin.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom=16.dp),
            verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text("File details",Modifier.weight(1f),color=Sub,fontWeight=FontWeight.Bold)
                IconButton(onClick=close) { Icon(Icons.Default.Close,"Close") }
            }
            Text(file.name,fontSize=21.sp,fontWeight=FontWeight.Bold)
            Text(size(file.bytes)+"  ·  Modified "+date(file),color=Sub,fontSize=14.sp)
            Text("Shared storage"+if(file.directory.isEmpty()) "" else "  ›  "+file.directory.replace("/","  ›  "),
                Modifier.fillMaxWidth().background(Paper,shape).padding(12.dp),fontSize=14.sp)
            Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                Action("Copy path",modifier=Modifier.weight(1f)) {
                    context.getSystemService(ClipboardManager::class.java)!!.setPrimaryClip(
                        ClipData.newPlainText("File",File(Scans.base,file.path).path))
                    if(Build.VERSION.SDK_INT<33) Toast.makeText(context,"File path copied",Toast.LENGTH_SHORT).show()
                }
                Action("Open",true,Modifier.weight(1f)) { open(file,close) }
            }
            if(allowDelete) TextButton(onClick={confirm=true},modifier=Modifier.fillMaxWidth()) {
                Text("Delete file…",color=Color(0xffad293a))
            }
        }
    }
    if(confirm && allowDelete) AlertDialog(onDismissRequest={confirm=false},title={ Text("Permanently delete file?") },
        text={ Text(file.path+"\n\n"+size(file.bytes)+" · This cannot be undone.",Modifier.verticalScroll(rememberScrollState())) },
        dismissButton={ TextButton(onClick={confirm=false}) { Text("Cancel") } },
        confirmButton={ TextButton(onClick={close();delete(file)}) { Text("Delete permanently",color=Color(0xffad293a)) } })
}

@Composable internal fun AppDialog(app: AppSize,close: ()->Unit,settings: ()->Unit) {
    AlertDialog(onDismissRequest=close,title={ Text(app.name) },text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Text(app.pkg)
            if(app.packages>1) Text("Totals include ${app.packages} packages sharing this UID. Settings opens this package only.")
            for ((title,amount) in listOf("Total" to app.bytes,"App" to app.code,
                "Data excluding cache" to (app.data-app.cache).coerceAtLeast(0),"Cache" to app.cache)) {
                Row { Text(title,Modifier.weight(1f));Measure(amount) }
            }
            Text("Clearing app data may remove accounts and saved work.")
        }
    },dismissButton={TextButton(onClick=close) { Text("Close") }},
        confirmButton={Action("App settings",true) {close();settings()}})
}
