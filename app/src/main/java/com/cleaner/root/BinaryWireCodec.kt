package com.cleaner.root

import com.cleaner.domain.model.FileRecord
import com.cleaner.domain.model.RecordType
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException

object BinaryWireCodec {
    const val MAX_PATH_BYTES = 65536

    @Throws(IOException::class)
    fun writeRecord(out: DataOutputStream, record: FileRecord) {
        require(record.type != RecordType.EOF) {
            "Use writeEof() to emit EOF sentinel frames"
        }
        val pathBytes = record.path.toByteArray(Charsets.UTF_8)
        if (pathBytes.size > MAX_PATH_BYTES) {
            throw IOException(
                "Encoded path length ${pathBytes.size} exceeds MAX_PATH_BYTES ($MAX_PATH_BYTES)"
            )
        }
        out.writeByte(record.type.code.toInt())
        out.writeInt(pathBytes.size)
        out.write(pathBytes)
        out.writeLong(record.sizeBytes)
        out.writeLong(record.allocatedBytes)
        out.writeLong(record.mtimeSec)
        out.writeLong(record.inode)
        out.writeLong(record.devId)
    }

    @Throws(IOException::class)
    fun writeEof(out: DataOutputStream) {
        out.writeByte(RecordType.EOF.code.toInt())
    }

    @Throws(IOException::class)
    fun readRecord(input: DataInputStream): FileRecord? {
        val rawType = input.read()
        if (rawType == -1) {
            throw EOFException("Unexpected end of stream before RecordType.EOF sentinel")
        }
        val type = RecordType.fromCode(rawType.toByte())
            ?: throw IOException("Unknown wire record type code: $rawType")
        if (type == RecordType.EOF) {
            return null
        }

        return try {
            val pathLen = input.readInt()
            if (pathLen < 0 || pathLen > MAX_PATH_BYTES) {
                throw IOException(
                    "Malformed wire path length: $pathLen (allowed 0..$MAX_PATH_BYTES)"
                )
            }
            val pathBytes = ByteArray(pathLen)
            input.readFully(pathBytes)
            val sizeBytes = input.readLong()
            val allocatedBytes = input.readLong()
            val mtimeSec = input.readLong()
            val inode = input.readLong()
            val devId = input.readLong()
            FileRecord(
                type = type,
                path = String(pathBytes, Charsets.UTF_8),
                sizeBytes = sizeBytes,
                allocatedBytes = allocatedBytes,
                mtimeSec = mtimeSec,
                inode = inode,
                devId = devId
            )
        } catch (e: EOFException) {
            throw IOException("Truncated wire frame while reading $type record", e)
        }
    }
}
