package com.cleaner.ui.diagnostics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cleaner.domain.model.RootHealthState
import com.cleaner.domain.model.ScanBenchmarkState
import java.util.Locale

@Composable
fun DiagnosticsScreen(
    viewModel: DiagnosticsViewModel,
    modifier: Modifier = Modifier
) {
    val state by viewModel.rootHealth.collectAsStateWithLifecycle()
    val benchmarkState by viewModel.scanBenchmark.collectAsStateWithLifecycle()
    DiagnosticsContent(
        state = state,
        benchmarkState = benchmarkState,
        onRetryRootBind = viewModel::retryRootBind,
        onRunBenchmarkScan = viewModel::runBenchmarkScan,
        onCancelBenchmarkScan = viewModel::cancelBenchmarkScan,
        modifier = modifier
    )
}

@Composable
fun DiagnosticsContent(
    state: RootHealthState,
    benchmarkState: ScanBenchmarkState,
    onRetryRootBind: () -> Unit,
    onRunBenchmarkScan: () -> Unit,
    onCancelBenchmarkScan: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Android Trash Cleaner",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Root IPC & Mount-Namespace Diagnostics",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            when (state) {
                is RootHealthState.Checking -> CheckingCard()
                is RootHealthState.Healthy -> HealthyCard(state)
                is RootHealthState.RootDenied -> RootDeniedCard(state)
                is RootHealthState.MountNamespaceMismatch -> MountNamespaceMismatchCard(state)
                is RootHealthState.BindTimeout -> BindTimeoutCard(state)
                is RootHealthState.ServiceCrashed -> ServiceCrashedCard(state)
            }

            StorageScanBenchmarkCard(
                enabled = state is RootHealthState.Healthy,
                benchmarkState = benchmarkState,
                onRunBenchmarkScan = onRunBenchmarkScan,
                onCancelBenchmarkScan = onCancelBenchmarkScan
            )

            if (state !is RootHealthState.Checking) {
                FilledTonalButton(
                    onClick = onRetryRootBind,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(text = "Retry Root Bind")
                }
            }
        }
    }
}

@Composable
private fun StorageScanBenchmarkCard(
    enabled: Boolean,
    benchmarkState: ScanBenchmarkState,
    onRunBenchmarkScan: () -> Unit,
    onCancelBenchmarkScan: () -> Unit
) {
    val isRunning = benchmarkState is ScanBenchmarkState.Running
    val (badgeLabel, badgeBg, badgeFg) = when (benchmarkState) {
        is ScanBenchmarkState.Idle -> Triple(
            "READY",
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer
        )
        is ScanBenchmarkState.Running -> Triple(
            "SCANNING",
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer
        )
        is ScanBenchmarkState.Completed -> if (benchmarkState.metSubTenSecondTarget) {
            Triple(
                "< 10s TARGET MET",
                MaterialTheme.colorScheme.primaryContainer,
                MaterialTheme.colorScheme.onPrimaryContainer
            )
        } else {
            Triple(
                "COMPLETED (> 10s)",
                MaterialTheme.colorScheme.secondaryContainer,
                MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
        is ScanBenchmarkState.Cancelled -> Triple(
            "CANCELLED",
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant
        )
        is ScanBenchmarkState.Failed -> Triple(
            "FAILED",
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer
        )
    }

    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            StatusBadge(
                label = badgeLabel,
                containerColor = badgeBg,
                contentColor = badgeFg
            )
            Text(
                text = "Storage Scan Benchmark",
                style = MaterialTheme.typography.titleLarge
            )
            Text(
                text = "Read-only uid=0 PFD pipe traversal over /data/media/0 and /data/data with Os.lstat() and zero su -c subshells.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (isRunning) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            if (benchmarkState !is ScanBenchmarkState.Idle) {
                DiagnosticRow(
                    label = "Elapsed Time",
                    value = formatDuration(benchmarkState.elapsedMs),
                    monospace = true
                )
                DiagnosticRow(
                    label = "Files",
                    value = String.format(Locale.US, "%,d", benchmarkState.fileCount),
                    monospace = true
                )
                DiagnosticRow(
                    label = "Directories",
                    value = String.format(Locale.US, "%,d", benchmarkState.dirCount),
                    monospace = true
                )
                DiagnosticRow(
                    label = "Symlinks (skipped)",
                    value = String.format(Locale.US, "%,d", benchmarkState.symlinkCount),
                    monospace = true
                )
                if (benchmarkState.errorCount > 0L) {
                    DiagnosticRow(
                        label = "Unreadable Entries",
                        value = String.format(Locale.US, "%,d", benchmarkState.errorCount),
                        monospace = true
                    )
                }
                DiagnosticRow(
                    label = "Allocated Storage",
                    value = formatBytes(benchmarkState.totalAllocatedBytes),
                    monospace = true
                )
                if (benchmarkState.lastSamplePath.isNotBlank()) {
                    Text(
                        text = benchmarkState.lastSamplePath,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (benchmarkState is ScanBenchmarkState.Completed) {
                val targetNote = if (benchmarkState.metSubTenSecondTarget) {
                    "< 10s target met (${formatDuration(benchmarkState.elapsedMs)})"
                } else {
                    "Completed in ${formatDuration(benchmarkState.elapsedMs)} (exceeded 10s target)"
                }
                Text(
                    text = targetNote,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (benchmarkState.metSubTenSecondTarget) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }

            if (benchmarkState is ScanBenchmarkState.Failed) {
                Text(
                    text = benchmarkState.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            if (isRunning) {
                OutlinedButton(
                    onClick = onCancelBenchmarkScan,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(text = "Cancel Scan")
                }
            } else {
                Button(
                    onClick = onRunBenchmarkScan,
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(text = "Run Benchmark Scan")
                }
            }
        }
    }
}

private fun formatDuration(elapsedMs: Long): String {
    return if (elapsedMs < 1_000L) {
        "$elapsedMs ms"
    } else {
        String.format(Locale.US, "%.2f s (%d ms)", elapsedMs / 1000.0, elapsedMs)
    }
}

private fun formatBytes(bytes: Long): String {
    val kb = 1_024.0
    val mb = kb * 1_024.0
    val gb = mb * 1_024.0
    return when {
        bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
        bytes >= mb -> String.format(Locale.US, "%.2f MB", bytes / mb)
        bytes >= kb -> String.format(Locale.US, "%.1f KB", bytes / kb)
        else -> "$bytes B"
    }
}

@Composable
private fun CheckingCard() {
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            StatusBadge(
                label = "CHECKING",
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
            )
            Text(
                text = "Verifying Root & IPC Service",
                style = MaterialTheme.typography.titleLarge
            )
            Text(
                text = "Checking root shell (FLAG_MOUNT_MASTER), binding uid=0 CleanerRootService, and verifying global mount namespace visibility.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun HealthyCard(state: RootHealthState.Healthy) {
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            StatusBadge(
                label = "HEALTHY",
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Text(
                text = "${state.manager.displayName} Root Active",
                style = MaterialTheme.typography.titleLarge
            )
            Text(
                text = "Persistent uid=0 RootService is bound in the global mount namespace with direct access to /data/media/0 and /data/data.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(4.dp))
            DiagnosticRow(label = "Root Manager", value = state.manager.displayName)
            DiagnosticRow(label = "su Version", value = state.suVersion)
            DiagnosticRow(label = "Process Identity", value = "uid=${state.uid} / pid=${state.pid}", monospace = true)
            DiagnosticRow(
                label = "Mount Namespace",
                value = if (state.mountNsMatched && state.mountMasterActive) "Matched (FLAG_MOUNT_MASTER)" else "Degraded"
            )
            DiagnosticRow(label = "/data/media/0", value = "Readable")
            DiagnosticRow(label = "/data/data", value = "Readable")
            DiagnosticRow(
                label = "RootService IPC",
                value = if (state.serviceBound) "Bound (CleanerRootService)" else "Unbound"
            )
        }
    }
}

@Composable
private fun RootDeniedCard(state: RootHealthState.RootDenied) {
    ErrorDiagnosticCard(
        badge = "ROOT DENIED",
        title = "Superuser Access Unavailable",
        summary = state.reason,
        details = listOf(
            "RootService IPC" to "Not bound"
        ),
        remediationSteps = state.remediationSteps
    )
}

@Composable
private fun MountNamespaceMismatchCard(state: RootHealthState.MountNamespaceMismatch) {
    val details = buildList {
        add("Root Manager" to state.manager.displayName)
        add("FLAG_MOUNT_MASTER" to if (state.mountMasterFallbackUsed) "Rejected (fallback shell only)" else "Requested")
        if (state.selfNs.isNotBlank()) {
            add("Service mnt ns" to state.selfNs)
        }
        if (state.initNs.isNotBlank()) {
            add("PID 1 mnt ns" to state.initNs)
        }
        add("/data/media/0" to if (state.canReadDataMedia) "Readable" else "Unreadable")
        add("/data/data" to if (state.canReadDataData) "Readable" else "Unreadable")
        add("RootService IPC" to if (state.mountMasterFallbackUsed) "Skipped (mount-master required)" else "Bound (degraded)")
    }
    ErrorDiagnosticCard(
        badge = "NAMESPACE MISMATCH",
        title = "Global Mount Namespace Required",
        summary = "Root access is present, but deep storage visibility is isolated or restricted.",
        details = details,
        remediationSteps = state.remediationSteps
    )
}

@Composable
private fun BindTimeoutCard(state: RootHealthState.BindTimeout) {
    ErrorDiagnosticCard(
        badge = "BIND TIMEOUT",
        title = "RootService Bind Timed Out",
        summary = "CleanerRootService did not finish binding within ${state.timeoutMs / 1000L}s and was unbound cleanly.",
        details = listOf(
            "Timeout" to "${state.timeoutMs} ms",
            "RootService IPC" to "Unbound after timeout"
        ),
        remediationSteps = state.remediationSteps
    )
}

@Composable
private fun ServiceCrashedCard(state: RootHealthState.ServiceCrashed) {
    ErrorDiagnosticCard(
        badge = "SERVICE CRASHED",
        title = "RootService Disconnected",
        summary = state.detail,
        details = listOf(
            "RootService IPC" to "Disconnected"
        ),
        remediationSteps = state.remediationSteps
    )
}

@Composable
private fun ErrorDiagnosticCard(
    badge: String,
    title: String,
    summary: String,
    details: List<Pair<String, String>>,
    remediationSteps: List<String>
) {
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            StatusBadge(
                label = badge,
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            details.forEach { (label, value) ->
                DiagnosticRow(label = label, value = value, monospace = label.contains("ns"))
            }
            if (remediationSteps.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "How to fix",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                remediationSteps.forEachIndexed { index, step ->
                    Text(
                        text = "${index + 1}. $step",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusBadge(
    label: String,
    containerColor: Color,
    contentColor: Color
) {
    Surface(
        color = containerColor,
        contentColor = contentColor,
        shape = RoundedCornerShape(8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun DiagnosticRow(
    label: String,
    value: String,
    monospace: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
