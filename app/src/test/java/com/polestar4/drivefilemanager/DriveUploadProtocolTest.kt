package com.polestar4.drivefilemanager

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException

class DriveUploadProtocolTest {
    @Test fun resumesCachedPrefixAfterVehicleNginx403() {
        val error = IOException("DVR HTTP 403: <html> <title>403 Forbidden</title><center>nginx</center>")
        assertTrue(shouldRetryTransfer(error,0))
        assertFalse(shouldRetryTransfer(IOException("Drive HTTP 403: <html>403 Forbidden nginx"),0))
        val prefix = 14 * 1024 * 1024
        val data = ByteArray(prefix + DRIVE_UPLOAD_CHUNK_SIZE + 29) { (it % 251).toByte() }
        val out = java.io.ByteArrayOutputStream(data.size)
        out.write(data,0,prefix)
        var recovered = false
        copyDvrRecording(data.size.toLong(),out,{}, { recovered = true },prefix.toLong()) { offset, size ->
            if (!recovered) throw error
            data.inputStream(offset.toInt(), size.toInt())
        }
        assertTrue(recovered)
        org.junit.Assert.assertArrayEquals(data,out.toByteArray())
    }

    @Test fun resumesTruncatedRecordingThenRecovers403WithoutDuplicateBytes() {
        val data = ByteArray(5 * 1024 * 1024 + 31) { (it % 251).toByte() }
        val out = java.io.ByteArrayOutputStream()
        var recovered = 0
        val offsets = mutableListOf<Long>()
        copyDvrRecording(data.size.toLong(), out, {}, { recovered++ }) { offset, size ->
            offsets.add(offset)
            if (offsets.size == 2) throw IOException("DVR HTTP 403: DVR unavailable")
            data.inputStream(offset.toInt(), if (offset == 0L) 12345 else size.toInt())
        }
        assertEquals(listOf(0L,12345L,12345L,12345L + DRIVE_UPLOAD_CHUNK_SIZE),offsets)
        assertEquals(1,recovered)
        org.junit.Assert.assertArrayEquals(data,out.toByteArray())
    }

    @Test fun unknownSizeDoesNotStopAtWindowBoundary() {
        val data = ByteArray(DRIVE_UPLOAD_CHUNK_SIZE + 1)
        val out = java.io.ByteArrayOutputStream()
        copyDvrRecording(0,out,{}, {}) { _, size ->
            assertEquals(Long.MAX_VALUE,size)
            data.inputStream()
        }
        assertEquals(data.size,out.size())
    }

    @Test fun rejectsMismatchedDriveResume() {
        assertEquals(10L,validateDownloadRange("bytes 4-9/10",4,10))
        assertThrows(IOException::class.java) { validateDownloadRange("bytes 3-9/10",4,10) }
        assertThrows(IOException::class.java) { validateDownloadRange("bytes 4-9/11",4,10) }
        assertThrows(IOException::class.java) { validateDownloadRange(null,4,10) }
    }

    @Test fun transientIoRetriesButUserCodeFailuresDoNot() {
        assertTrue(shouldRetryTransfer(InterruptedIOException("timeout"),0))
        assertTrue(shouldRetryTransfer(IOException("unexpected end of stream"),7))
        assertTrue(shouldRetryTransfer(IOException("DVR HTTP 403: {\"message\":\"DVR unavailable\",\"error\":1}"),0))
        assertTrue(shouldRetryTransfer(IOException("DVR HTTP 403: file-list mode disabled"),0))
        assertFalse(shouldRetryTransfer(IOException("DVR HTTP 403: access denied"),0))
        assertFalse(shouldRetryTransfer(IOException("still broken"),8))
        assertFalse(shouldRetryTransfer(IllegalStateException("bad state"),0))
    }

    @Test fun knownLengthIsUsedForEveryChunkRange() {
        assertEquals("bytes 0-4194303/293601280",driveUploadContentRange(0,4_194_304,293_601_280,false))
        assertEquals("bytes 289406976-293601279/293601280",driveUploadContentRange(289_406_976,293_601_280,293_601_280,true))
    }

    @Test fun interruptedDvrChunkKeepsOnlyDriveAlignedBytesBeforeRetry() {
        assertEquals(7 * 1024 * 1024, resumableUploadPrefixLength(7 * 1024 * 1024 + 17, false))
        assertEquals(0, resumableUploadPrefixLength(64 * 1024, false))
        assertEquals(64 * 1024, resumableUploadPrefixLength(64 * 1024, true))
    }

    @Test fun partialDvrReadIsKeptWhenStreamFailsMidChunk() {
        val expected = DRIVE_UPLOAD_ALIGNMENT + 37
        val source = object : InputStream() {
            var sent = 0
            override fun read(): Int = throw IOException("unexpected end of stream")
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                if (sent >= expected) throw IOException("unexpected end of stream")
                val count = minOf(length, expected - sent)
                java.util.Arrays.fill(buffer, offset, offset + count, 0x5a.toByte())
                sent += count
                return count
            }
        }
        val buffer = ByteArray(DRIVE_UPLOAD_CHUNK_SIZE)
        val result = readDvrChunk(source, buffer, buffer.size)
        assertEquals(expected, result.bytesRead)
        assertEquals("unexpected end of stream", result.failure?.message)
        assertEquals(DRIVE_UPLOAD_ALIGNMENT, resumableUploadPrefixLength(result.bytesRead, false))
        assertEquals(0x5a.toByte(), buffer[expected - 1])
    }

    @Test fun dvrChunkReportsActualBytesReadForRateSampling() {
        val reported = mutableListOf<Int>()
        val result = readDvrChunk("dvr-data".byteInputStream(), ByteArray(32), 8, reported::add)
        assertEquals(8, result.bytesRead)
        assertEquals(listOf(8), reported)
    }

    @Test fun transferRateUsesReadableUnits() {
        assertEquals("0 B/s", transferRateLabel(0))
        assertEquals("2 KB/s", transferRateLabel(2 * 1024))
        assertEquals("1.50 MB/s", transferRateLabel(1_572_864))
    }

    @Test fun unknownLengthUsesWildcardUntilFinalChunk() {
        assertEquals("bytes 0-4194303/*",driveUploadContentRange(0,4_194_304,0,false))
        assertEquals("bytes 4194304-4194310/4194311",driveUploadContentRange(4_194_304,4_194_311,0,true))
    }

    @Test fun uploading280MiBUsesSeventy4MiBChunksWithoutGaps() {
        val total=280L*1024*1024;val chunk=DRIVE_UPLOAD_CHUNK_SIZE.toLong();var start=0L;var count=0
        while(start<total){val end=minOf(start+chunk,total);val range=driveUploadContentRange(start,end,total,end==total);assertEquals("bytes $start-${end-1}/$total",range);start=end;count++}
        assertEquals(70,count)
    }

    @Test fun missingRangeMeansNoBytesAcceptedAndCanRetrySameChunk() {
        assertEquals(0L,driveAcknowledgedOffset(null))
        assertEquals(ChunkProgress.NONE,uploadChunkProgress(0,0,4_194_304))
        assertEquals(ChunkProgress.ADVANCED,uploadChunkProgress(1_048_576,0,4_194_304))
        assertThrows(IOException::class.java){uploadChunkProgress(4_194_305,0,4_194_304)}
    }

}
