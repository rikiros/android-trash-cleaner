package com.cleaner.domain.model

sealed interface ScanBenchmarkState {
    val elapsedMs: Long
    val fileCount: Long
    val dirCount: Long
    val symlinkCount: Long
    val errorCount: Long
    val totalAllocatedBytes: Long
    val lastSamplePath: String
    val errorMessage: String?

    data object Idle : ScanBenchmarkState {
        override val elapsedMs: Long = 0L
        override val fileCount: Long = 0L
        override val dirCount: Long = 0L
        override val symlinkCount: Long = 0L
        override val errorCount: Long = 0L
        override val totalAllocatedBytes: Long = 0L
        override val lastSamplePath: String = ""
        override val errorMessage: String? = null
    }

    data class Running(
        override val elapsedMs: Long,
        override val fileCount: Long,
        override val dirCount: Long,
        override val symlinkCount: Long,
        override val errorCount: Long,
        override val totalAllocatedBytes: Long,
        override val lastSamplePath: String
    ) : ScanBenchmarkState {
        override val errorMessage: String? = null
    }

    data class Completed(
        override val elapsedMs: Long,
        override val fileCount: Long,
        override val dirCount: Long,
        override val symlinkCount: Long,
        override val errorCount: Long,
        override val totalAllocatedBytes: Long,
        override val lastSamplePath: String
    ) : ScanBenchmarkState {
        override val errorMessage: String? = null
        val metSubTenSecondTarget: Boolean get() = elapsedMs < TARGET_MS
    }

    data class Cancelled(
        override val elapsedMs: Long,
        override val fileCount: Long,
        override val dirCount: Long,
        override val symlinkCount: Long,
        override val errorCount: Long,
        override val totalAllocatedBytes: Long,
        override val lastSamplePath: String
    ) : ScanBenchmarkState {
        override val errorMessage: String? = null
    }

    data class Failed(
        override val elapsedMs: Long,
        override val fileCount: Long,
        override val dirCount: Long,
        override val symlinkCount: Long,
        override val errorCount: Long,
        override val totalAllocatedBytes: Long,
        override val lastSamplePath: String,
        override val errorMessage: String
    ) : ScanBenchmarkState

    companion object {
        const val TARGET_MS = 10_000L
    }
}
