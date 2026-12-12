package dev.roomy

import android.app.*
import android.content.*
import android.os.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.util.Locale

internal fun size(bytes: Long): String {
    var v = bytes.toDouble()
    var i = 0
    while (v >= 1000 && i < 4) { v /= 1000; i++ }
    val unit = listOf("B","KB","MB","GB","TB")[i]
    return String.format(Locale.US, if (i == 0 || v >= 100) "%.0f %s" else "%.1f %s", v, unit)
}
internal fun seconds(ms: Long) = String.format(Locale.US,"%.2f s", ms / 1000.0)
internal enum class Mode(val title: String) { BENCH("Benchmark"), QUICK("Quick scan"), DEEP("Deep scan"), APPS("Measuring apps") }
internal data class AppResult(val rows: List<AppSize>, val skipped: Int)
internal data class Result(val mode: Mode, val elapsed: Long, val workers: Int,
                           val tree: Tree? = null, val apps: AppResult? = null, val revision: Int = 0)
internal data class ScanState(val result: Result? = null, val running: Mode? = null,
                              val preview: Preview? = null, val error: String? = null,
                              val stage: String? = null, val report: String? = null) {
    val message get() = when {
        running == null -> error ?: "Scan stopped"
        stage != null -> stage + (preview?.let { "  ·  ${it.count} files" } ?: "")
        preview == null -> running.title + "…"
        running == Mode.APPS -> "Measuring apps  ·  ${preview.count} found"
        else -> "${running.title}  ·  ${preview.count} files  ·  ${size(preview.bytes)}"
    }
}

/** Activity-independent state. Only the main dispatcher publishes completed trees and snapshots. */
internal object Scanning {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val storage = Task()
    val apps = Task()
    var service: ScanService? = null
    fun prefs(context: Context) = context.getSharedPreferences("scans",Context.MODE_PRIVATE)
    fun workers(context: Context) = Walk.workers(prefs(context).getInt("workers",0))

    class Task {
        private val mutable = MutableStateFlow(ScanState())
        val state = mutable.asStateFlow()
        private var worker: Job? = null
        private var signal: CancellationSignal? = null
        var attempted = false
            private set

        fun dismissReport() { mutable.value = state.value.copy(report = null) }

        fun stop(reset: Boolean = false) {
            worker?.cancel()
            signal?.cancel()
            signal = null
            worker = null
            if (reset) attempted = false
            mutable.value = ScanState(if (reset) null else state.value.result)
            service?.refresh()
        }

        fun start(context: Context, mode: Mode) {
            if (state.value.running != null) return
            if (mode == Mode.APPS && storage.state.value.running == Mode.BENCH) return
            if (mode == Mode.BENCH && apps.state.value.running != null) return
            val app = context.applicationContext
            attempted = true
            val id = CancellationSignal()
            signal = id
            val n = workers(app)
            mutable.value = ScanState(result = state.value.result, running = mode)
            try {
                app.startForegroundService(Intent(app,ScanService::class.java))
            } catch (_: RuntimeException) {
                signal = null
                mutable.value = ScanState(state.value.result,error="Unable to start. Try again with Roomy open.")
                return
            }
            worker = scope.launch {
                val start = SystemClock.elapsedRealtime()
                try {
                    if (mode == Mode.BENCH) {
                        val report = withContext(Dispatchers.IO) {
                            Benchmark.run(checkNotNull(app.getSystemService(PowerManager::class.java))) { stage, preview ->
                                scope.launch {
                                    if (signal === id) {
                                        mutable.value = state.value.copy(stage = stage, preview = preview)
                                        service?.refresh()
                                    }
                                }
                            }
                        }
                        if (signal === id) {
                            prefs(app).edit().putString("benchmark", report).apply()
                            mutable.value = ScanState(state.value.result, report = report)
                        }
                        return@launch
                    }
                    val result = withContext(Dispatchers.IO) {
                        val builder = PreviewBuilder()
                        var next = 0L
                        fun update(build: () -> Preview) {
                            val now = SystemClock.elapsedRealtime()
                            if (now < next) return
                            next = now + 600
                            val snapshot = build()
                            scope.launch {
                                if (signal === id) {
                                    mutable.value = state.value.copy(preview = snapshot)
                                    service?.refresh()
                                }
                            }
                        }
                        val publish: (Tree) -> Unit = { tree -> update { builder.snapshot(tree) } }
                        val tree = when (mode) {
                            Mode.QUICK -> Scans.indexed(app,id,publish)
                            Mode.DEEP -> Scans.deep(n,publish)
                            Mode.BENCH -> error("Benchmark runs separately")
                            Mode.APPS -> null
                        }
                        val packages = if (mode == Mode.APPS) Scans.apps(app) { rows ->
                            update { Preview(rows.sortedWith(bySize).take(100),rows.size) }
                        } else null
                        Result(mode,SystemClock.elapsedRealtime()-start,n,tree,packages)
                    }
                    if (signal === id) {
                        mutable.value = ScanState(result)
                        if (mode == Mode.DEEP) {
                            val tree = checkNotNull(result.tree)
                            val record = "$n workers   ·   ${seconds(result.elapsed)}   ·   ${tree.files.size} files   ·   ${tree.skipped} skipped"
                            val prefs = prefs(app)
                            val history = listOf(record) + prefs.getString("history","").orEmpty().lines()
                            prefs.edit().putString("history",history.take(6).joinToString("\n")).apply()
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    if (signal === id) mutable.value = ScanState(state.value.result,error="Scan failed. Check access and retry.")
                } finally {
                    if (signal === id) {
                        signal = null
                        service?.refresh()
                    }
                }
            }
        }

        fun removed(file: DiskFile) {
            val current = state.value
            val result = current.result ?: return
            result.tree?.remove(file)
            mutable.value = current.copy(result = result.copy(revision = result.revision+1))
        }
    }
}

class ScanService : Service() {
    private val manager get() = getSystemService(NotificationManager::class.java)!!
    override fun onBind(intent: Intent?) = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Scanning.service = this
        manager.createNotificationChannel(NotificationChannel("scan","Storage scans",NotificationManager.IMPORTANCE_LOW))
        startForeground(7,notification())
        if (intent?.action == "stop") {
            Scanning.storage.stop()
            Scanning.apps.stop()
        }
        refresh()
        return START_NOT_STICKY
    }
    private fun notification(): Notification {
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val open = PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),flags)
        val stop = PendingIntent.getService(this,1,Intent(this,ScanService::class.java).setAction("stop"),flags)
        val files = Scanning.storage.state.value
        return Notification.Builder(this,"scan").setContentTitle("Roomy is scanning storage")
            .setContentText(if (files.running != null) files.message else Scanning.apps.state.value.message)
            .setSmallIcon(android.R.drawable.stat_notify_sync).setOnlyAlertOnce(true)
            .setContentIntent(open).setOngoing(true).setProgress(0,0,true)
            .addAction(Notification.Action.Builder(null as android.graphics.drawable.Icon?,"Stop scans",stop).build()).build()
    }
    fun refresh() {
        if (Scanning.storage.state.value.running == null && Scanning.apps.state.value.running == null) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            Scanning.service = null
        } else manager.notify(7,notification())
    }
    override fun onTimeout(startId: Int, fgsType: Int) {
        Scanning.storage.stop()
        Scanning.apps.stop()
        stopSelf()
    }
    override fun onDestroy() {
        if (Scanning.service === this) Scanning.service = null
        super.onDestroy()
    }
}
