package dev.roomy

import android.Manifest
import android.app.AppOpsManager
import android.content.*
import android.content.pm.PackageManager
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.*
import java.io.File

internal data class Access(val files: Boolean, val apps: Boolean, val free: Long, val capacity: Long)
internal enum class Tab(val title: String) { MAP("Map"), REVIEW("Review"), FILES("Large files"), APPS("Apps") }

class MainActivity : ComponentActivity() {
    private var access by mutableStateOf(Access(false,false,0,0))
    private var reloadApps = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val files by Scanning.storage.state.collectAsStateWithLifecycle()
            val apps by Scanning.apps.state.collectAsStateWithLifecycle()
            LaunchedEffect(files.result) { space() }
            Roomy(access,files,apps,::start,::settings,::openFile,::deleteFile)
        }
    }

    override fun onResume() {
        super.onResume()
        val files = runCatching { Environment.isExternalStorageManager() }.getOrDefault(false)
        val apps = getSystemService(AppOpsManager::class.java)!!.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,android.os.Process.myUid(),packageName) == AppOpsManager.MODE_ALLOWED
        access = access.copy(files=files,apps=apps)
        space()
        if (!files) Scanning.storage.stop(true)
        else if (!Scanning.storage.attempted) start(Mode.QUICK)
        if (!apps) Scanning.apps.stop(true)
        else if (reloadApps) start(Mode.APPS)
        reloadApps = false
    }

    private fun space() {
        val fs = StatFs(Environment.getDataDirectory().path)
        access = access.copy(free=fs.availableBytes,capacity=fs.totalBytes)
    }

    private fun start(mode: Mode) {
        val task = if (mode == Mode.APPS) Scanning.apps else Scanning.storage
        task.start(this,mode)
        val prefs = Scanning.prefs(this)
        if ((mode == Mode.DEEP || mode == Mode.BENCH) && Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            !prefs.getBoolean("asked",false)) {
            prefs.edit().putBoolean("asked",true).apply()
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS),42)
        }
    }

    private fun settings(apps: Boolean, pkg: String?) {
        reloadApps = pkg != null
        val action = when {
            pkg != null -> Settings.ACTION_APPLICATION_DETAILS_SETTINGS
            apps -> Settings.ACTION_USAGE_ACCESS_SETTINGS
            else -> Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION
        }
        val fallback = when {
            pkg != null -> Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS
            apps -> Settings.ACTION_USAGE_ACCESS_SETTINGS
            else -> Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION
        }
        try { startActivity(Intent(action, Uri.parse("package:" + (pkg ?: packageName)))) }
        catch (_: RuntimeException) {
            runCatching { startActivity(Intent(fallback)) }.onFailure { toast("Open Android Settings to continue.") }
        }
    }

    private fun toast(message: String) = Toast.makeText(this,message,Toast.LENGTH_LONG).show()

    private fun openFile(file: DiskFile, close: () -> Unit) {
        Scanning.scope.launch {
            val intent = ViewerProvider.intent(file)
            val readable = withContext(Dispatchers.IO) {
                runCatching { ViewerProvider.resolve(Scans.base,checkNotNull(intent.data)) }.isSuccess
            }
            if (isFinishing || isDestroyed) return@launch
            if (!readable) toast("File missing or inaccessible. Refresh the scan.")
            else try {
                startActivity(intent)
                close()
            } catch (_: ActivityNotFoundException) { toast("No installed app can open this file type.") }
              catch (_: SecurityException) { toast("Android blocked access to this file.") }
        }
    }

    private fun deleteFile(file: DiskFile) {
        val app = applicationContext
        val task = Scanning.storage
        val original = task.state.value.result
        Scanning.scope.launch {
            val deleted = withContext(Dispatchers.IO) { runCatching { Scans.delete(app,file) }.isSuccess }
            if (deleted) {
                if (task.state.value.result === original) task.removed(file)
                else if (access.files && task.state.value.running == null) start(original?.mode ?: Mode.QUICK)
                toast("File deleted")
            } else toast("Could not delete. Check file access and refresh the scan.")
        }
    }
}
