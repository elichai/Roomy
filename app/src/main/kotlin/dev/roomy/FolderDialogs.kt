package dev.roomy

import android.content.Context
import android.os.Environment
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*

@Composable internal fun ConfirmFolder(folder: Folder, close: () -> Unit) {
    val app = LocalContext.current.applicationContext
    var plan by remember(folder) { mutableStateOf<FolderDeletion?>(null) }
    var failed by remember(folder) { mutableStateOf(false) }
    LaunchedEffect(folder) {
        try {
            plan = withContext(Dispatchers.IO) { FolderDeletion.inspect(Scans.base, folder.path) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }
    val ready = plan
    AlertDialog(onDismissRequest=close,containerColor=Ivory,
        title={ Heading(if(failed) "Can’t delete folder" else "Delete entire folder?",sp=23) },
        text={
            Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Text(ready?.path ?: "Shared storage/${folder.path}",fontWeight=FontWeight.Bold,color=Pine)
                when {
                    failed -> Text("Couldn’t verify every entry. The folder may be inaccessible, missing or contain links. Nothing was deleted.")
                    ready == null -> {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text("Checking all contents, including hidden files…")
                    }
                    else -> {
                        Text("${size(ready.bytes)}  ·  ${ready.files} files  ·  ${ready.subfolders} subfolders")
                        if (ready.files != folder.count || ready.bytes != folder.bytes)
                            Text("These totals differ from the scan. Check the contents before continuing.",fontWeight=FontWeight.Bold)
                        Text("This permanently removes the folder and everything inside it, including hidden files. You can’t undo this.",color=Color(0xff982336))
                    }
                }
            }
        },
        dismissButton={ TextButton(onClick=close) { Text(if(failed) "Close" else "Cancel") } },
        confirmButton={
            if (ready != null) Button(onClick={
                close()
                FolderJob.start(app,ready)
            },shape=shape,colors=ButtonDefaults.buttonColors(containerColor=Color(0xff982336))) {
                Text("Delete permanently")
            }
        })
}

// Keep deletion and its blocking dialog alive across Activity recreation.
private object FolderJob {
    var progress by mutableStateOf<Int?>(null)
    var message by mutableStateOf<String?>(null)
    fun start(app: Context, plan: FolderDeletion) {
        val task = Scanning.storage
        if (progress != null || task.state.value.running != null) return
        progress = 0
        Scanning.scope.launch {
            var removed = 0
            val complete = withContext(Dispatchers.IO) {
                plan.delete { count ->
                    removed = count
                    launch(Dispatchers.Main) { progress = count }
                }
            }
            progress = null
            message = when {
                complete -> "Deleted the folder and its contents."
                removed == 0 -> "Nothing was deleted. The folder may have changed or Android blocked access."
                else -> "Removed $removed entries before deletion stopped. Some contents remain. Check the refreshed folder."
            }
            // Refresh from disk even after partial failure. MediaStore can lag behind filesystem changes.
            task.stop(reset=true)
            if (Environment.isExternalStorageManager()) task.start(app,Mode.DEEP)
        }
    }
}

@Composable internal fun DeletionStatus() {
    val count = FolderJob.progress
    val message = FolderJob.message
    if (count != null) AlertDialog(onDismissRequest={},containerColor=Ivory,
        title={ Heading("Deleting folder",sp=23) },
        text={ Column {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(if(count==0) "Verifying contents…" else "$count entries removed",Modifier.padding(top=10.dp))
        } },confirmButton={})
    else if (message != null) AlertDialog(onDismissRequest={FolderJob.message=null},containerColor=Ivory,
        title={ Heading("Folder deletion",sp=23) },text={ Text(message) },
        confirmButton={ Action("Done",true) { FolderJob.message=null } })
}
