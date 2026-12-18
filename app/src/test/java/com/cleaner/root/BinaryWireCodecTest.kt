package com.cleaner.root

import com.cleaner.domain.model.FileRecord
import com.cleaner.domain.model.RecordType
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class BinaryWireCodecTest {

    @Test
    fun roundTripAllRecordTypesAndEofTermination() {
        val expected = listOf(
            FileRecord(
                type = RecordType.FILE,
                path = "/data/media/0/DCIM/IMG_0001.jpg",
                sizeBytes = 123_456L,
                allocatedBytes = 126_976L,
                mtimeSec = 1_760_000_000L,
                inode = 101L,
                devId = 42L
            ),
            FileRecord(
                type = RecordType.DIR,
                path = "/data/data/com.example.app/cache",
                sizeBytes = 4_096L,
                allocatedBytes = 4_096L,
                mtimeSec = 1_760_000_123L,
                inode = 202L,
                devId = 42L
            ),
            FileRecord(
                type = RecordType.SYMLINK,
                path = "/data/media/0/link_to_root",
                sizeBytes = 1L,
                allocatedBytes = 0L,
                mtimeSec = 1_760_000_456L,
                inode = 303L,
                devId = 42L
            ),
            FileRecord(
                type = RecordType.ERROR,
                path = "/data/data/unreadable",
                sizeBytes = 0L,
                allocatedBytes = 0L,
                mtimeSec = 0L,
                inode = 0L,
                devId = 42L
            )
        )

        val bytes = ByteArrayOutputStream().use { baos ->
            DataOutputStream(baos).use { out ->
                expected.forEach { BinaryWireCodec.writeRecord(out, it) }
                BinaryWireCodec.writeEof(out)
                out.flush()
            }
            baos.toByteArray()
        }

        val decoded = mutableListOf<FileRecord>()
        DataInputStream(ByteArrayInputStream(bytes)).use { input ->
            while (true) {
                val record = BinaryWireCodec.readRecord(input) ?: break
                decoded.add(record)
            }
        }

        assertEquals(expected, decoded)
    }

    @Test
    fun roundTripSpacesNewlinesEmojiAndVietnameseUtf8() {
        val trickyPath = "/data/media/0/Ảnh kỳ nghỉ 2026/folder with spaces/line1\nline2\t🔥_tiếng_Việt.mp4"
        val record = FileRecord(
            type = RecordType.FILE,
            path = trickyPath,
            sizeBytes = 9_876_543_210L,
            allocatedBytes = 9_876_545_536L,
            mtimeSec = 1_797_600_000L,
            inode = 999_999L,
            devId = 7L
        )

        val bytes = ByteArrayOutputStream().use { baos ->
            DataOutputStream(baos).use { out ->
                BinaryWireCodec.writeRecord(out, record)
                BinaryWireCodec.writeEof(out)
            }
            baos.toByteArray()
        }

        DataInputStream(ByteArrayInputStream(bytes)).use { input ->
            val decoded = BinaryWireCodec.readRecord(input)
            assertEquals(record, decoded)
            assertNull(BinaryWireCodec.readRecord(input))
        }
    }

    @Test
    fun prematureStreamEndWithoutEofSentinelThrowsIoException() {
        DataInputStream(ByteArrayInputStream(ByteArray(0))).use { emptyInput ->
            try {
                BinaryWireCodec.readRecord(emptyInput)
                fail("Expected IOException on empty stream without RecordType.EOF sentinel")
            } catch (e: IOException) {
                assertTrue(e.message.orEmpty().contains("EOF", ignoreCase = true))
            }
        }

        val withoutEof = ByteArrayOutputStream().use { baos ->
            DataOutputStream(baos).use { out ->
                BinaryWireCodec.writeRecord(
                    out,
                    FileRecord(
                        type = RecordType.FILE,
                        path = "/data/media/0/no_eof.bin",
                        sizeBytes = 64L,
                        allocatedBytes = 4096L,
                        mtimeSec = 100L,
                        inode = 2L,
                        devId = 1L
                    )
                )
            }
            baos.toByteArray()
        }
        DataInputStream(ByteArrayInputStream(withoutEof)).use { input ->
            val first = BinaryWireCodec.readRecord(input)
            assertEquals("/data/media/0/no_eof.bin", first?.path)
            try {
                BinaryWireCodec.readRecord(input)
                fail("Expected IOException when stream closes without RecordType.EOF sentinel")
            } catch (e: IOException) {
                assertTrue(e.message.orEmpty().contains("EOF", ignoreCase = true))
            }
        }
    }

    @Test
    fun midFrameTruncationThrowsIoException() {
        val full = ByteArrayOutputStream().use { baos ->
            DataOutputStream(baos).use { out ->
                BinaryWireCodec.writeRecord(
                    out,
                    FileRecord(
                        type = RecordType.FILE,
                        path = "/data/media/0/truncated.bin",
                        sizeBytes = 512L,
                        allocatedBytes = 4096L,
                        mtimeSec = 100L,
                        inode = 1L,
                        devId = 1L
                    )
                )
            }
            baos.toByteArray()
        }

        val truncated = full.copyOf(full.size - 12)
        DataInputStream(ByteArrayInputStream(truncated)).use { input ->
            try {
                BinaryWireCodec.readRecord(input)
                fail("Expected IOException on truncated mid-frame stream")
            } catch (e: IOException) {
                assertTrue(e.message.orEmpty().contains("Truncated", ignoreCase = true))
            }
        }
    }

    @Test
    fun rejectsNegativeAndOversizedPathLengths() {
        val negativeLenFrame = ByteArrayOutputStream().use { baos ->
            DataOutputStream(baos).use { out ->
                out.writeByte(RecordType.FILE.code.toInt())
                out.writeInt(-1)
            }
            baos.toByteArray()
        }
        DataInputStream(ByteArrayInputStream(negativeLenFrame)).use { input ->
            try {
                BinaryWireCodec.readRecord(input)
                fail("Expected IOException for negative path length")
            } catch (_: IOException) {
                // Expected
            }
        }

        val oversizedLenFrame = ByteArrayOutputStream().use { baos ->
            DataOutputStream(baos).use { out ->
                out.writeByte(RecordType.FILE.code.toInt())
                out.writeInt(BinaryWireCodec.MAX_PATH_BYTES + 1)
            }
            baos.toByteArray()
        }
        DataInputStream(ByteArrayInputStream(oversizedLenFrame)).use { input ->
            try {
                BinaryWireCodec.readRecord(input)
                fail("Expected IOException for oversized path length")
            } catch (_: IOException) {
                // Expected
            }
        }

        val oversizedWrite = FileRecord(
            type = RecordType.FILE,
            path = "/" + "a".repeat(BinaryWireCodec.MAX_PATH_BYTES),
            sizeBytes = 0L,
            allocatedBytes = 0L,
            mtimeSec = 0L,
            inode = 1L,
            devId = 1L
        )
        try {
            BinaryWireCodec.writeRecord(DataOutputStream(ByteArrayOutputStream()), oversizedWrite)
            fail("Expected IOException when writing oversized path")
        } catch (_: IOException) {
            // Expected
        }
    }

    @Test
    fun streamingThroughputForTenThousandRecords() {
        val count = 10_000
        val baos = ByteArrayOutputStream(count * 80)
        DataOutputStream(baos).use { out ->
            for (i in 0 until count) {
                BinaryWireCodec.writeRecord(
                    out,
                    FileRecord(
                        type = RecordType.FILE,
                        path = "/data/media/0/cache/item_$i.dat",
                        sizeBytes = i.toLong(),
                        allocatedBytes = ((i / 4096) + 1) * 4096L,
                        mtimeSec = 1_797_600_000L + i,
                        inode = 10_000L + i,
                        devId = 25L
                    )
                )
            }
            BinaryWireCodec.writeEof(out)
            out.flush()
        }

        var decodedCount = 0
        var lastInode = -1L
        DataInputStream(ByteArrayInputStream(baos.toByteArray())).use { input ->
            while (true) {
                val record = BinaryWireCodec.readRecord(input) ?: break
                decodedCount++
                lastInode = record.inode
            }
        }

        assertEquals(count, decodedCount)
        assertEquals(10_000L + count - 1, lastInode)
    }
}
