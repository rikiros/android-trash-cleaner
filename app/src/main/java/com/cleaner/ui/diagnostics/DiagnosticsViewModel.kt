package com.cleaner.ui.diagnostics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.cleaner.domain.model.RootHealthState
import com.cleaner.root.RootBridgeClient
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class DiagnosticsViewModel(
    private val rootBridgeClient: RootBridgeClient
) : ViewModel() {

    private val _rootHealth = MutableStateFlow<RootHealthState>(RootHealthState.Checking)
    val rootHealth: StateFlow<RootHealthState> = _rootHealth.asStateFlow()

    private var activeCheckJob: Job? = null

    init {
        refreshRootHealth()
    }

    fun refreshRootHealth() {
        launchHealthCheck(forceRebind = false)
    }

    fun retryRootBind() {
        launchHealthCheck(forceRebind = true)
    }

    private fun launchHealthCheck(forceRebind: Boolean) {
        activeCheckJob?.cancel()
        activeCheckJob = viewModelScope.launch {
            _rootHealth.value = RootHealthState.Checking
            if (forceRebind) {
                rootBridgeClient.unbind()
            }
            _rootHealth.value = rootBridgeClient.checkRootHealth()
        }
    }

    companion object {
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
