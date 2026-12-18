package com.cleaner.root

import com.cleaner.domain.model.FileRecord
import com.cleaner.domain.model.RecordType
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DirectFsWalkerTest {

    private class FakeFsOps(
        private val stats: Map<String, FsStat>,
        private val children: Map<String, Array<String>>
    ) : FsOps {
        val listedPaths = mutableListOf<String>()

        override fun lstat(path: String): FsStat? = stats[path]

        override fun listNames(path: String): Array<String>? {
            listedPaths.add(path)
            return children[path]
        }
    }

    private fun dirStat(devId: Long, inode: Long): FsStat = FsStat(
        isRegularFile = false,
        isDirectory = true,
        isSymlink = false,
        sizeBytes = 4096L,
        allocatedBytes = 4096L,
        mtimeSec = 1000L,
        inode = inode,
        devId = devId
    )

    private fun fileStat(
        devId: Long,
        inode: Long,
        sizeBytes: Long,
        stBlocks: Long,
        nlink: Long = 1L
    ): FsStat = FsStat(
        isRegularFile = true,
        isDirectory = false,
        isSymlink = false,
        sizeBytes = sizeBytes,
        allocatedBytes = stBlocks * 512L,
        mtimeSec = 2000L,
        inode = inode,
        devId = devId,
        nlink = nlink
    )

    private fun symlinkStat(devId: Long, inode: Long): FsStat = FsStat(
        isRegularFile = false,
        isDirectory = false,
        isSymlink = true,
        sizeBytes = 16L,
        allocatedBytes = 0L,
        mtimeSec = 3000L,
        inode = inode,
        devId = devId
    )

    @Test
    fun neverDescendsIntoSymlinksOrSymlinkCycles() {
        val fs = FakeFsOps(
            stats = mapOf(
                "/root" to dirStat(devId = 10L, inode = 1L),
                "/root/loop" to symlinkStat(devId = 10L, inode = 2L),
                "/root/file.txt" to fileStat(devId = 10L, inode = 3L, sizeBytes = 100L, stBlocks = 8L)
            ),
            children = mapOf(
                "/root" to arrayOf("loop", "file.txt"),
                // If walker mistakenly followed symlinks, this cycle would cause infinite traversal.
                "/root/loop" to arrayOf("loop", "nested.txt")
            )
        )

        val records = mutableListOf<FileRecord>()
        DirectFsWalker(fs).walk(
            roots = listOf("/root"),
            isCancelled = { false },
            onRecord = records::add
        )

        assertEquals(listOf("/root"), fs.listedPaths)
        assertTrue(records.any { it.type == RecordType.SYMLINK && it.path == "/root/loop" })
        assertTrue(records.any { it.type == RecordType.FILE && it.path == "/root/file.txt" })
        assertFalse(records.any { it.path.startsWith("/root/loop/") })
    }

    @Test
    fun skipsDirectoriesOnDifferentFilesystemDevId() {
        val fs = FakeFsOps(
            stats = mapOf(
                "/data/data" to dirStat(devId = 100L, inode = 1L),
                "/data/data/app1" to dirStat(devId = 100L, inode = 2L),
                "/data/data/app1/cache.bin" to fileStat(devId = 100L, inode = 3L, sizeBytes = 10L, stBlocks = 8L),
                "/data/data/bind_mount" to dirStat(devId = 999L, inode = 4L),
                "/data/data/bind_mount/secret.db" to fileStat(devId = 999L, inode = 5L, sizeBytes = 50L, stBlocks = 8L)
            ),
            children = mapOf(
                "/data/data" to arrayOf("app1", "bind_mount"),
                "/data/data/app1" to arrayOf("cache.bin"),
                "/data/data/bind_mount" to arrayOf("secret.db")
            )
        )

        val records = mutableListOf<FileRecord>()
        DirectFsWalker(fs).walk(
            roots = listOf("/data/data"),
            isCancelled = { false },
            onRecord = records::add
        )

        assertFalse(fs.listedPaths.contains("/data/data/bind_mount"))
        assertFalse(records.any { it.path.startsWith("/data/data/bind_mount") })
        assertTrue(records.any { it.path == "/data/data/app1/cache.bin" })
    }

    @Test
    fun honorsExcludePrefixes() {
        val fs = FakeFsOps(
            stats = mapOf(
                "/data/media/0" to dirStat(devId = 50L, inode = 1L),
                "/data/media/0/Keep" to dirStat(devId = 50L, inode = 2L),
                "/data/media/0/Keep/photo.jpg" to fileStat(devId = 50L, inode = 3L, sizeBytes = 500L, stBlocks = 8L),
                "/data/media/0/Android" to dirStat(devId = 50L, inode = 4L),
                "/data/media/0/Android/data" to dirStat(devId = 50L, inode = 5L)
            ),
            children = mapOf(
                "/data/media/0" to arrayOf("Keep", "Android"),
                "/data/media/0/Keep" to arrayOf("photo.jpg"),
                "/data/media/0/Android" to arrayOf("data")
            )
        )

        val records = mutableListOf<FileRecord>()
        DirectFsWalker(fs).walk(
            roots = listOf("/data/media/0"),
            excludePrefixes = listOf("/data/media/0/Keep"),
            isCancelled = { false },
            onRecord = records::add
        )

        assertFalse(fs.listedPaths.contains("/data/media/0/Keep"))
        assertFalse(records.any { it.path.startsWith("/data/media/0/Keep") })
        assertTrue(records.any { it.path == "/data/media/0/Android/data" })
    }

    @Test
    fun sparseFileAllocatedBytesAndHardlinkDeduplication() {
        val fs = FakeFsOps(
            stats = mapOf(
                "/root" to dirStat(devId = 77L, inode = 1L),
                // Sparse file: logical 10 MB, only 8 blocks (4096 bytes) allocated on disk
                "/root/sparse.img" to fileStat(
                    devId = 77L,
                    inode = 10L,
                    sizeBytes = 10_485_760L,
                    stBlocks = 8L,
                    nlink = 1L
                ),
                // Hardlinked pair sharing (devId=77, inode=20) with nlink=2
                "/root/hardlink_a" to fileStat(
                    devId = 77L,
                    inode = 20L,
                    sizeBytes = 16_384L,
                    stBlocks = 32L,
                    nlink = 2L
                ),
                "/root/hardlink_b" to fileStat(
                    devId = 77L,
                    inode = 20L,
                    sizeBytes = 16_384L,
                    stBlocks = 32L,
                    nlink = 2L
                )
            ),
            children = mapOf(
                "/root" to arrayOf("sparse.img", "hardlink_a", "hardlink_b")
            )
        )

        val records = mutableListOf<FileRecord>()
        DirectFsWalker(fs).walk(
            roots = listOf("/root"),
            isCancelled = { false },
            onRecord = records::add
        )

        val sparse = records.first { it.path == "/root/sparse.img" }
        assertEquals(10_485_760L, sparse.sizeBytes)
        assertEquals(4_096L, sparse.allocatedBytes)

        val linkA = records.first { it.path == "/root/hardlink_a" }
        val linkB = records.first { it.path == "/root/hardlink_b" }
        assertEquals(16_384L, linkA.allocatedBytes)
        assertEquals(0L, linkB.allocatedBytes)
    }

    @Test
    fun cancellationHaltsTraversalImmediately() {
        val names = Array(100) { i -> "f_$i.dat" }
        val stats = buildMap<String, FsStat> {
            put("/root", dirStat(devId = 1L, inode = 1L))
            for (i in 0 until 100) {
                put(
                    "/root/f_$i.dat",
                    fileStat(devId = 1L, inode = 100L + i, sizeBytes = 64L, stBlocks = 8L)
                )
            }
        }
        val fs = FakeFsOps(stats = stats, children = mapOf("/root" to names))

        val cancelled = AtomicBoolean(false)
        val records = mutableListOf<FileRecord>()
        DirectFsWalker(fs).walk(
            roots = listOf("/root"),
            isCancelled = { cancelled.get() },
            onRecord = { record ->
                records.add(record)
                if (records.size >= 5) {
                    cancelled.set(true)
                }
            }
        )

        assertEquals(5, records.size)
    }
}
