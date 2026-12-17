package com.polestar4.drivefilemanager

import java.io.IOException
import java.io.EOFException
import java.io.InputStream

// Only retry source errors. A failed destination write can have partially succeeded.
internal fun copyDvrRecording(
    length: Long, out: java.io.OutputStream, progress: (Long) -> Unit,
    recover: () -> Unit, initialOffset: Long = 0, open: (Long, Long) -> InputStream
) {
    require(initialOffset >= 0 && (length <= 0 || initialOffset <= length))
    var offset = initialOffset
    var failures = 0
    val buffer = ByteArray(256 * 1024)
    while (length <= 0 || offset < length) {
        var remaining = dvrWindow(length, offset)
        var failure: IOException? = null
        val input = try { open(offset, remaining) } catch (e: IOException) { failure = e; null }
        if (input != null) {
            try {
                while (remaining > 0) {
                    val wanted = minOf(remaining, buffer.size.toLong()).toInt()
                    val part = readDvrChunk(input, buffer, wanted)
                    if (part.bytesRead > 0) {
                        out.write(buffer, 0, part.bytesRead)
                        offset += part.bytesRead
                        remaining -= part.bytesRead
                        failures = 0
                        progress(offset)
                    }
                    if (part.reachedEof && length <= 0 && offset > 0) return
                    failure = part.failure ?: knownLengthReadFailure(part.bytesRead, wanted)
                    if (failure != null) break
                }
            } finally { runCatching { input.close() } }
        }
        val error = failure ?: continue
        if (++failures > 4 || !shouldRetryTransfer(error, 0) || Thread.currentThread().isInterrupted) throw error
        Thread.sleep(DVR_RECONNECT_DELAY_MS)
        if (isDvrModeError(error.message.orEmpty())) recover()
    }
}

internal fun validateDownloadRange(header: String?, offset: Long, expected: Long): Long {
    val match = Regex("bytes ([0-9]+)-([0-9]+)/([0-9]+)", RegexOption.IGNORE_CASE).matchEntire(header.orEmpty().trim())
    val start = match?.groupValues?.get(1)?.toLongOrNull()
    val end = match?.groupValues?.get(2)?.toLongOrNull()
    val total = match?.groupValues?.get(3)?.toLongOrNull()
    if (start != offset || end == null || total == null || end < offset || end >= total ||
        (expected > 0 && expected != total)) throw IOException("Drive 이어받기 범위 불일치")
    return total
}

internal enum class ChunkProgress { NONE, ADVANCED }
internal const val MAX_TRANSFER_RETRIES = 8
internal const val MAX_STALLED_TRANSFER_RETRIES = 2
// Google Drive accepts resumable chunks in 256 KiB multiples. Smaller chunks
// checkpoint more often and limit the amount of DVR data buffered before Drive
// acknowledges progress, which makes interrupted vehicle streams recover faster.
internal const val DRIVE_UPLOAD_CHUNK_SIZE = 4 * 1024 * 1024
internal const val DRIVE_UPLOAD_ALIGNMENT = 256 * 1024
internal const val DVR_UPLOAD_SOURCE_WINDOW_SIZE = DRIVE_UPLOAD_CHUNK_SIZE.toLong()
internal const val DVR_RECONNECT_DELAY_MS = 1_000L

internal fun knownLengthReadFailure(actual: Int, expected: Int): EOFException? =
    if (actual < expected) EOFException("DVR 원본 스트림이 예상 길이보다 일찍 끝났습니다. 현재 청크 $actual/$expected bytes") else null

internal fun resumableUploadPrefixLength(readBytes: Int, finalChunk: Boolean): Int {
    require(readBytes >= 0)
    return if (finalChunk) readBytes else readBytes / DRIVE_UPLOAD_ALIGNMENT * DRIVE_UPLOAD_ALIGNMENT
}

internal data class DvrChunkRead(val bytesRead: Int, val reachedEof: Boolean, val failure: IOException?)

internal fun readDvrChunk(input: InputStream, buffer: ByteArray, wanted: Int, onBytesRead: (Int) -> Unit = {}): DvrChunkRead {
    require(wanted in 1..buffer.size)
    var count = 0
    var eof = false
    var failure: IOException? = null
    while (count < wanted) {
        val read = try {
            input.read(buffer, count, wanted - count)
        } catch (error: IOException) {
            failure = error
            break
        }
        if (read < 0) {
            eof = true
            break
        }
        if (read == 0) {
            val value = try {
                input.read()
            } catch (error: IOException) {
                failure = error
                break
            }
            if (value < 0) {
                eof = true
                break
            }
            buffer[count++] = value.toByte()
            onBytesRead(1)
        } else {
            count += read
            onBytesRead(read)
        }
    }
    return DvrChunkRead(count, eof, failure)
}

internal fun isDvrModeError(message: String) =
    message.contains("DVR HTTP 403", true) && (
        listOf("DVR unavailable", "file-list mode", "NO_FILE_LIST_MODE", "파일목록 모드").any { message.contains(it, true) } ||
        (message.contains("<html", true) && message.contains("403 Forbidden", true) && message.contains("nginx", true))
    )

internal fun dvrWindow(length: Long, offset: Long): Long =
    if (length > 0) minOf(DVR_UPLOAD_SOURCE_WINDOW_SIZE, length - offset) else Long.MAX_VALUE

internal fun shouldRetryTransfer(error:Throwable,runAttemptCount:Int)=
    error is IOException && runAttemptCount<MAX_TRANSFER_RETRIES && !hasPermanentHttpFailure(error)

private fun hasPermanentHttpFailure(error:Throwable):Boolean = generateSequence(error as Throwable?){it.cause}.any{cause->
    val message=cause.message.orEmpty()
    val code=Regex("(?:HTTP\\s+|http=)(\\d{3})",RegexOption.IGNORE_CASE).find(message)?.groupValues?.getOrNull(1)?.toIntOrNull()
    val isRetryableRateLimit=code==403&&listOf("rateLimitExceeded","userRateLimitExceeded","backendError").any{message.contains(it,true)}
    val isRecoverableDvr403=isDvrModeError(message)
    code in 400..499 && code !in setOf(408,429) && !isRetryableRateLimit && !isRecoverableDvr403
}

internal fun driveUploadContentRange(start:Long,endExclusive:Long,totalLength:Long,last:Boolean):String {
    require(start>=0&&endExclusive>start)
    val total=if(totalLength>0)totalLength.toString() else if(last)endExclusive.toString() else "*"
    require(total=="*"||endExclusive<=total.toLong())
    return "bytes $start-${endExclusive-1}/$total"
}

internal fun driveAcknowledgedOffset(range:String?):Long =
    range?.substringAfterLast('-')?.toLongOrNull()?.plus(1)?:0L

internal fun uploadChunkProgress(next:Long,start:Long,endExclusive:Long):ChunkProgress {
    if(next<start||next>endExclusive)throw IOException("Drive 업로드 응답 위치가 청크 범위를 벗어났습니다.")
    return if(next==start)ChunkProgress.NONE else ChunkProgress.ADVANCED
}
