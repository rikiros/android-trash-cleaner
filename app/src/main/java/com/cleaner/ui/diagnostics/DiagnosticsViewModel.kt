package com.cleaner.ui.diagnostics

import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.cleaner.domain.model.RecordType
import com.cleaner.domain.model.RootHealthState
import com.cleaner.domain.model.ScanBenchmarkState
import com.cleaner.root.RootBridgeClient
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class DiagnosticsViewModel(
    private val rootBridgeClient: RootBridgeClient
) : ViewModel() {

    private val _rootHealth = MutableStateFlow<RootHealthState>(RootHealthState.Checking)
    val rootHealth: StateFlow<RootHealthState> = _rootHealth.asStateFlow()

    private val _scanBenchmark = MutableStateFlow<ScanBenchmarkState>(ScanBenchmarkState.Idle)
    val scanBenchmark: StateFlow<ScanBenchmarkState> = _scanBenchmark.asStateFlow()

    private var activeCheckJob: Job? = null
    private var activeScanJob: Job? = null

    init {
        refreshRootHealth()
    }

    fun refreshRootHealth() {
        launchHealthCheck(forceRebind = false)
    }

    fun retryRootBind() {
        launchHealthCheck(forceRebind = true)
    }

    fun runBenchmarkScan() {
        val previousJob = activeScanJob
        activeScanJob = viewModelScope.launch(Dispatchers.Default) {
            // Guarantee single-active-scan concurrency safety: cancel and join any prior scan first.
            previousJob?.cancelAndJoin()

            val startMs = SystemClock.elapsedRealtime()
            var lastEmitMs = startMs
            var fileCount = 0L
            var dirCount = 0L
            var symlinkCount = 0L
            var errorCount = 0L
            var totalAllocatedBytes = 0L
            var lastSamplePath = ""

            _scanBenchmark.value = ScanBenchmarkState.Running(
                elapsedMs = 0L,
                fileCount = 0L,
                dirCount = 0L,
                symlinkCount = 0L,
                errorCount = 0L,
                totalAllocatedBytes = 0L,
                lastSamplePath = ""
            )

            try {
                rootBridgeClient.streamWalk(roots = BENCHMARK_ROOTS).collect { record ->
                    when (record.type) {
                        RecordType.FILE -> {
                            fileCount++
                            totalAllocatedBytes += record.allocatedBytes
                        }
                        RecordType.DIR -> {
                            dirCount++
                            totalAllocatedBytes += record.allocatedBytes
                        }
                        RecordType.SYMLINK -> {
                            symlinkCount++
                        }
                        RecordType.ERROR -> {
                            errorCount++
                        }
                        RecordType.EOF -> Unit
                    }
                    lastSamplePath = record.path

                    val nowMs = SystemClock.elapsedRealtime()
                    if (nowMs - lastEmitMs >= PROGRESS_THROTTLE_MS) {
                        lastEmitMs = nowMs
                        _scanBenchmark.value = ScanBenchmarkState.Running(
                            elapsedMs = nowMs - startMs,
                            fileCount = fileCount,
                            dirCount = dirCount,
                            symlinkCount = symlinkCount,
                            errorCount = errorCount,
                            totalAllocatedBytes = totalAllocatedBytes,
                            lastSamplePath = lastSamplePath
                        )
                    }
                }

                val totalMs = SystemClock.elapsedRealtime() - startMs
                _scanBenchmark.value = ScanBenchmarkState.Completed(
                    elapsedMs = totalMs,
                    fileCount = fileCount,
                    dirCount = dirCount,
                    symlinkCount = symlinkCount,
                    errorCount = errorCount,
                    totalAllocatedBytes = totalAllocatedBytes,
                    lastSamplePath = lastSamplePath
                )
            } catch (e: CancellationException) {
                val elapsedMs = SystemClock.elapsedRealtime() - startMs
                _scanBenchmark.value = ScanBenchmarkState.Cancelled(
                    elapsedMs = elapsedMs,
                    fileCount = fileCount,
                    dirCount = dirCount,
                    symlinkCount = symlinkCount,
                    errorCount = errorCount,
                    totalAllocatedBytes = totalAllocatedBytes,
                    lastSamplePath = lastSamplePath
                )
                throw e
            } catch (e: IOException) {
                Log.w(TAG, "Benchmark scan I/O failure", e)
                val elapsedMs = SystemClock.elapsedRealtime() - startMs
                _scanBenchmark.value = ScanBenchmarkState.Failed(
                    elapsedMs = elapsedMs,
                    fileCount = fileCount,
                    dirCount = dirCount,
                    symlinkCount = symlinkCount,
                    errorCount = errorCount,
                    totalAllocatedBytes = totalAllocatedBytes,
                    lastSamplePath = lastSamplePath,
                    errorMessage = e.message ?: "Pipe I/O error during storage scan"
                )
            } catch (e: RuntimeException) {
                Log.e(TAG, "Unexpected benchmark scan failure", e)
                val elapsedMs = SystemClock.elapsedRealtime() - startMs
                _scanBenchmark.value = ScanBenchmarkState.Failed(
                    elapsedMs = elapsedMs,
                    fileCount = fileCount,
                    dirCount = dirCount,
                    symlinkCount = symlinkCount,
                    errorCount = errorCount,
                    totalAllocatedBytes = totalAllocatedBytes,
                    lastSamplePath = lastSamplePath,
                    errorMessage = e.message ?: "Unexpected error during storage scan"
                )
            }
        }
    }

    fun cancelBenchmarkScan() {
        activeScanJob?.cancel()
    }

    private fun launchHealthCheck(forceRebind: Boolean) {
        val previousJob = activeCheckJob
        activeCheckJob = viewModelScope.launch {
            previousJob?.cancelAndJoin()
            _rootHealth.value = RootHealthState.Checking
            if (forceRebind) {
                activeScanJob?.cancelAndJoin()
                rootBridgeClient.unbind()
            }
            _rootHealth.value = rootBridgeClient.checkRootHealth()
        }
    }

    companion object {
        private const val TAG = "DiagnosticsViewModel"
        private const val PROGRESS_THROTTLE_MS = 150L
        val BENCHMARK_ROOTS = listOf("/data/media/0", "/data/data")

        fun factory(rootBridgeClient: RootBridgeClient): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    if (modelClass.isAssignableFrom(DiagnosticsViewModel::class.java)) {
                        return DiagnosticsViewModel(rootBridgeClient) as T
                    }
                    throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
                }
            }
    }
}
