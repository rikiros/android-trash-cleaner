package com.cleaner.root

import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.util.Log
import com.cleaner.domain.model.FileRecord
import com.cleaner.domain.model.RecordType
import java.io.File

internal data class FsStat(
    val isRegularFile: Boolean,
    val isDirectory: Boolean,
    val isSymlink: Boolean,
    val sizeBytes: Long,
    val allocatedBytes: Long,
    val mtimeSec: Long,
    val inode: Long,
    val devId: Long,
    val nlink: Long = 1L
)

internal interface FsOps {
    fun lstat(path: String): FsStat?
    fun listNames(path: String): Array<String>?
}

internal object AndroidOsFsOps : FsOps {
    private const val TAG = "AndroidOsFsOps"
    private const val BLOCK_SIZE_BYTES = 512L

    override fun lstat(path: String): FsStat? {
        return try {
            val stat = Os.lstat(path)
            FsStat(
                isRegularFile = OsConstants.S_ISREG(stat.st_mode),
                isDirectory = OsConstants.S_ISDIR(stat.st_mode),
                isSymlink = OsConstants.S_ISLNK(stat.st_mode),
                sizeBytes = stat.st_size,
                allocatedBytes = stat.st_blocks * BLOCK_SIZE_BYTES,
                mtimeSec = stat.st_mtim.tv_sec,
                inode = stat.st_ino,
                devId = stat.st_dev,
                nlink = stat.st_nlink
            )
        } catch (e: ErrnoException) {
            if (e.errno != OsConstants.ENOENT) {
                Log.w(TAG, "Os.lstat failed for $path (errno=${e.errno})")
            }
            null
        }
    }

    override fun listNames(path: String): Array<String>? {
        return File(path).list()
    }
}

class DirectFsWalker internal constructor(
    private val fsOps: FsOps
) {
    constructor() : this(AndroidOsFsOps)

    fun walk(
        roots: List<String>,
        excludePrefixes: List<String> = emptyList(),
        isCancelled: () -> Boolean,
        onRecord: (FileRecord) -> Unit
    ) {
        val normalizedExcludes = excludePrefixes
            .map { normalizePath(it) }
            .filter { it.isNotEmpty() }
        val seenHardlinks = HashSet<Pair<Long, Long>>()
        val stack = ArrayDeque<Pair<String, Long>>()

        for (rawRoot in roots) {
            if (isCancelled()) return
            val rootPath = normalizePath(rawRoot)
            if (rootPath.isEmpty() || isExcluded(rootPath, normalizedExcludes)) continue

            val rootStat = fsOps.lstat(rootPath)
            if (rootStat == null) {
                onRecord(errorRecord(rootPath, devId = 0L))
                continue
            }

            when {
                rootStat.isSymlink -> {
                    onRecord(toRecord(RecordType.SYMLINK, rootPath, rootStat, rootStat.allocatedBytes))
                }
                rootStat.isDirectory -> {
                    onRecord(toRecord(RecordType.DIR, rootPath, rootStat, rootStat.allocatedBytes))
                    stack.addLast(rootPath to rootStat.devId)
                }
                rootStat.isRegularFile -> {
                    val allocated = resolveAllocatedBytes(rootStat, seenHardlinks)
                    onRecord(toRecord(RecordType.FILE, rootPath, rootStat, allocated))
                }
            }

            while (stack.isNotEmpty()) {
                if (isCancelled()) return
                val (dirPath, rootDevId) = stack.removeLast()
                val children = fsOps.listNames(dirPath)
                if (children == null) {
                    onRecord(errorRecord(dirPath, devId = rootDevId))
                    continue
                }

                for (name in children) {
                    if (isCancelled()) return
                    if (name == "." || name == "..") continue
                    val childPath = if (dirPath == "/") "/$name" else "$dirPath/$name"
                    if (isExcluded(childPath, normalizedExcludes)) continue

                    val stat = fsOps.lstat(childPath)
                    if (stat == null) {
                        onRecord(errorRecord(childPath, devId = rootDevId))
                        continue
                    }

                    when {
                        stat.isSymlink -> {
                            // NOFOLLOW_LINKS: record symlink entry without descending.
                            onRecord(toRecord(RecordType.SYMLINK, childPath, stat, stat.allocatedBytes))
                        }
                        stat.isDirectory -> {
                            // Enforce st_dev == rootDevId to block cross-filesystem / bind-mount traversal.
                            if (stat.devId != rootDevId) continue
                            onRecord(toRecord(RecordType.DIR, childPath, stat, stat.allocatedBytes))
                            stack.addLast(childPath to rootDevId)
                        }
                        stat.isRegularFile -> {
                            val allocated = resolveAllocatedBytes(stat, seenHardlinks)
                            onRecord(toRecord(RecordType.FILE, childPath, stat, allocated))
                        }
                    }
                }
            }
        }
    }

    private fun resolveAllocatedBytes(
        stat: FsStat,
        seenHardlinks: HashSet<Pair<Long, Long>>
    ): Long {
        if (stat.nlink <= 1L) return stat.allocatedBytes
        val key = stat.devId to stat.inode
        return if (seenHardlinks.add(key)) stat.allocatedBytes else 0L
    }

    private fun toRecord(
        type: RecordType,
        path: String,
        stat: FsStat,
        allocatedBytes: Long
    ): FileRecord = FileRecord(
        type = type,
        path = path,
        sizeBytes = stat.sizeBytes,
        allocatedBytes = allocatedBytes,
        mtimeSec = stat.mtimeSec,
        inode = stat.inode,
        devId = stat.devId
    )

    private fun errorRecord(path: String, devId: Long): FileRecord = FileRecord(
        type = RecordType.ERROR,
        path = path,
        sizeBytes = 0L,
        allocatedBytes = 0L,
        mtimeSec = 0L,
        inode = 0L,
        devId = devId
    )

    private fun normalizePath(path: String): String {
        val trimmed = path.trim()
        if (trimmed.isEmpty() || trimmed == "/") return trimmed
        return trimmed.trimEnd('/')
    }

    private fun isExcluded(path: String, normalizedExcludes: List<String>): Boolean {
        for (prefix in normalizedExcludes) {
            if (prefix == "/" || path == prefix || path.startsWith("$prefix/")) {
                return true
            }
        }
        return false
    }
}
