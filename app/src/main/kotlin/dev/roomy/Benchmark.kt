package dev.roomy

import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal object Benchmark {
    // After warm-up, each limit appears once in each position within a round.
    val order = listOf(8, 4,8,16, 8,16,4, 16,4,8)
    data class Counts(val files: Int, val folders: Int, val bytes: Long, val skipped: Int)
    data class Sample(val workers: Int, val ms: Long, val cpu: Long, val counts: Counts, val thermal: Int)

    suspend fun run(power: PowerManager, progress: (String, Preview?) -> Unit): String {
        val samples = mutableListOf<Sample>()
        for ((index, workers) in order.withIndex()) {
            currentCoroutineContext().ensureActive()
            val stage = if (index == 0) "Warm-up" else "Run $index of 9"
            val label = "$stage  ·  $workers workers"
            progress(label,null)
            samples.add(measure(workers,power) { progress(label,it) })
        }
        return report("Roomy 2.1 · ${Build.MODEL} · Android ${Build.VERSION.RELEASE} · " +
            "${Runtime.getRuntime().availableProcessors()} CPUs",samples)
    }

    // Only aggregates survive a pass, so previous benchmark trees can be collected.
    private suspend fun measure(workers: Int, power: PowerManager, publish: (Preview) -> Unit): Sample {
        val builder = PreviewBuilder()
        var next = 0L
        val cpu = Process.getElapsedCpuTime()
        val start = SystemClock.elapsedRealtime()
        val tree = Scans.deep(workers) {
            val now = SystemClock.elapsedRealtime()
            if (now >= next) {
                next = now + 600
                publish(builder.snapshot(it))
            }
        }
        val elapsed = SystemClock.elapsedRealtime() - start
        return Sample(workers, elapsed, Process.getElapsedCpuTime()-cpu,
            Counts(tree.files.size,tree.folders.size,tree.root.bytes,tree.skipped),power.currentThermalStatus)
    }

    fun report(header: String, samples: List<Sample>) = buildString {
        require(samples.map { it.workers } == order)
        val measured = samples.drop(1)
        appendLine(header)
        appendLine("Deep scan · median of 3")
        if (measured.any { it.counts != measured.first().counts })
            appendLine("Counts changed. Repeat with files unchanged.")
        if (measured.any { it.counts.files == 0 }) appendLine("Empty scan. Check storage access.")
        if (samples.any { it.thermal >= 3 }) appendLine("High thermal status. Retry when cool.")
        for ((workers,runs) in measured.groupBy { it.workers }) {
            val median = runs.map { it.ms }.sorted()[1]
            appendLine("$workers workers · $median ms")
        }
        appendLine()
        appendLine("Run 0 is warm-up. Thermal is Android status.")
        appendLine("run,workers,ms,cpu_ms,files,folders,bytes,skipped,thermal")
        samples.forEachIndexed { i,s ->
            with(s.counts) {
                appendLine("$i,${s.workers},${s.ms},${s.cpu},$files,$folders,$bytes,$skipped,${s.thermal}")
            }
        }
    }
}
