package com.polestar4.drivefilemanager

import android.content.Context
import android.os.Build
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Small, rotating, credential-free event log for DVR and Drive transfer failures. */
object TransferDiagnostics {
    private const val TAG = "P4TransferTrace"
    private const val MAX_FILE_BYTES = 1_500_000L
    private const val ROTATED_FILES = 3
    private val lock = Any()
    private val timestamp = ThreadLocal.withInitial {
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", Locale.ROOT)
    }

    fun event(context: Context, area: String, event: String, traceId: String = "", detail: String = "") {
        val safe = sanitize(detail)
        val trace = traceId.takeIf { it.isNotBlank() }?.let { " trace=${it.take(8)}" }.orEmpty()
        val line = "${checkNotNull(timestamp.get()).format(Date())} | ${area.take(32)} | ${event.take(40)}$trace${if (safe.isBlank()) "" else " | $safe"}\n"
        synchronized(lock) {
            runCatching {
                val file = logFile(context)
                if (file.exists() && file.length() + line.toByteArray(Charsets.UTF_8).size > MAX_FILE_BYTES) rotate(file)
                FileOutputStream(file, true).use { stream ->
                    stream.write(line.toByteArray(Charsets.UTF_8))
                    // Closing flushes the stream without blocking each network event on fsync.
                }
            }.onFailure { Log.w(TAG, "could not persist transfer event", it) }
        }
        Log.i(TAG, line.trimEnd())
    }

    /** Produces a bounded snapshot; rotated logs are ordered oldest to newest. */
    fun snapshot(context: Context, device: String): File = synchronized(lock) {
        val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss-SSS", Locale.ROOT).format(Date())
        val target = File(context.cacheDir, "P4Files_${device}_${stamp}.log")
        target.bufferedWriter(Charsets.UTF_8).use { output ->
            output.appendLine("P4 Files transfer diagnostics")
            output.appendLine("device=${sanitize(device)} app=${context.packageName} version=${BuildConfig.VERSION_NAME} android=${Build.VERSION.RELEASE} sdk=${Build.VERSION.SDK_INT}")
            output.appendLine("Secrets, bearer tokens, pairing codes, and media payloads are excluded.")
            val files = (ROTATED_FILES downTo 1).map { File(logFile(context).parentFile, "transfer.log.$it") } + logFile(context)
            files.filter { it.isFile }.forEach { file ->
                output.appendLine("--- ${file.name} ---")
                file.useLines { lines -> lines.forEach(output::appendLine) }
            }
        }
        target
    }

    internal fun sanitize(value: String): String = value
        .replace(Regex("(?i)Bearer\\s+[^\\s,;]+"), "Bearer <redacted>")
        .replace(Regex("(?i)(access[_ -]?token|refresh[_ -]?token|client[_ -]?secret|authorization|device[_ -]?code|pairing[_ -]?code|verification[_ -]?code|auth[_ -]?code|secret|token)\\s*[:=]\\s*[^\\s,;]+"), "$1=<redacted>")
        .replace(Regex("https?://[^\\s]+"), "<url-redacted>")
        .replace(Regex("(?i)[^\\s\\\\/:]+\\.(mp4|m4v|mov|ts|jpg|jpeg|png|webp)\\b"), "<media-file>")
        .replace(Regex("[\\r\\n\\t]+"), " ")
        .take(900)

    private fun logFile(context: Context) = File(File(context.filesDir, "transfer-diagnostics"), "transfer.log").apply { parentFile?.mkdirs() }

    private fun rotate(file: File) {
        File(file.parentFile, "transfer.log.$ROTATED_FILES").delete()
        for (index in ROTATED_FILES - 1 downTo 1) {
            File(file.parentFile, "transfer.log.$index").let { old ->
                if (old.exists()) old.renameTo(File(file.parentFile, "transfer.log.${index + 1}"))
            }
        }
        if (file.exists()) file.renameTo(File(file.parentFile, "transfer.log.1"))
    }
}

internal fun uploadTransferDiagnostics(context: Context, device: String): String {
    val api = DriveApi(context)
    check(api.connected) { "Google Drive에 연결한 뒤 진단 로그를 올리세요." }
    val snapshot = TransferDiagnostics.snapshot(context, device)
    TransferDiagnostics.event(context, "LOG_UPLOAD", "START", detail = "device=$device bytes=${snapshot.length()}")
    return try {
        val id = api.uploadDiagnosticLog(snapshot, device)
        TransferDiagnostics.event(context, "LOG_UPLOAD", "SUCCESS", id, "bytes=${snapshot.length()}")
        snapshot.name
    } catch (error: Exception) {
        TransferDiagnostics.event(context, "LOG_UPLOAD", "FAILED", detail = "type=${error.javaClass.simpleName} message=${error.message.orEmpty()}")
        throw error
    } finally { snapshot.delete() }
}
