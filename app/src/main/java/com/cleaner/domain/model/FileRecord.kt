package com.cleaner.domain.model

enum class RecordType(val code: Byte) {
    EOF(0),
    FILE(1),
    DIR(2),
    SYMLINK(3),
    ERROR(4);

    companion object {
        fun fromCode(code: Byte): RecordType? = when (code) {
            EOF.code -> EOF
            FILE.code -> FILE
            DIR.code -> DIR
            SYMLINK.code -> SYMLINK
            ERROR.code -> ERROR
            else -> null
        }
    }
}

data class FileRecord(
    val type: RecordType,
    val path: String,
    val sizeBytes: Long,
    val allocatedBytes: Long,
    val mtimeSec: Long,
    val inode: Long,
    val devId: Long
)
