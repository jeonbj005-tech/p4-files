package com.polestar4.drivefilemanager

import java.io.IOException
import java.io.EOFException
import java.io.InputStream

internal enum class ChunkProgress { NONE, ADVANCED }
internal const val MAX_TRANSFER_RETRIES = 8
internal const val MAX_STALLED_TRANSFER_RETRIES = 2
// Google Drive accepts resumable chunks in 256 KiB multiples. Smaller chunks
// checkpoint more often and limit the amount of DVR data buffered before Drive
// acknowledges progress, which makes interrupted vehicle streams recover faster.
internal const val DRIVE_UPLOAD_CHUNK_SIZE = 4 * 1024 * 1024
internal const val DRIVE_UPLOAD_ALIGNMENT = 256 * 1024
internal const val DVR_UPLOAD_SOURCE_WINDOW_SIZE = 12L * 1024 * 1024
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

internal fun shouldRetryTransfer(error:Throwable,runAttemptCount:Int)=
    error is IOException && runAttemptCount<MAX_TRANSFER_RETRIES && !hasPermanentHttpFailure(error)

private fun hasPermanentHttpFailure(error:Throwable):Boolean = generateSequence(error as Throwable?){it.cause}.any{cause->
    val message=cause.message.orEmpty()
    val code=Regex("(?:HTTP\\s+|http=)(\\d{3})",RegexOption.IGNORE_CASE).find(message)?.groupValues?.getOrNull(1)?.toIntOrNull()
    val isRetryableRateLimit=code==403&&listOf("rateLimitExceeded","userRateLimitExceeded","backendError").any{message.contains(it,true)}
    val isRecoverableDvr403=code==403&&listOf("DVR unavailable","file-list mode","파일목록 모드").any{message.contains(it,true)}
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
