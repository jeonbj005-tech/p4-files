package com.polestar4.drivefilemanager

import java.io.Closeable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.max

enum class TransferRateStage { DVR_READ, DRIVE_WRITE }

/** Samples bytes consumed from the vehicle DVR and written to Drive once per second. */
internal class TransferRateMonitor(
    private val onSample: (dvrReadBytesPerSecond: Long, driveWriteBytesPerSecond: Long, sampledAt: Long) -> Unit
) : Closeable {
    private val lock = Any()
    private val totals = longArrayOf(0L, 0L)
    private val previous = longArrayOf(0L, 0L)
    private var previousAt = System.nanoTime()
    @Volatile private var closed = false
    private val scheduler = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "p4-transfer-rate").apply { isDaemon = true }
    }

    init {
        scheduler.scheduleAtFixedRate(::sample, 1, 1, TimeUnit.SECONDS)
    }

    fun record(stage: TransferRateStage, bytes: Long) {
        if (bytes <= 0 || closed) return
        synchronized(lock) {
            totals[if (stage == TransferRateStage.DVR_READ) 0 else 1] += bytes
        }
    }

    private fun sample() {
        if (closed) return
        val nowNanos = System.nanoTime()
        val (readRate, writeRate) = synchronized(lock) {
            val elapsedNanos = max(1L, nowNanos - previousAt)
            val read = (totals[0] - previous[0]) * 1_000_000_000L / elapsedNanos
            val write = (totals[1] - previous[1]) * 1_000_000_000L / elapsedNanos
            previous[0] = totals[0]
            previous[1] = totals[1]
            previousAt = nowNanos
            read to write
        }
        try { onSample(readRate, writeRate, System.currentTimeMillis()) } catch (_: Exception) { }
    }

    override fun close() {
        closed = true
        scheduler.shutdownNow()
    }
}

internal fun transferRateLabel(bytesPerSecond: Long): String = when {
    bytesPerSecond < 1024 -> "$bytesPerSecond B/s"
    bytesPerSecond < 1024 * 1024 -> String.format(java.util.Locale.ROOT, "%.0f KB/s", bytesPerSecond / 1024.0)
    else -> String.format(java.util.Locale.ROOT, "%.2f MB/s", bytesPerSecond / (1024.0 * 1024.0))
}
