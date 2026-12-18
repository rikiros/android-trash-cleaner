package com.cleaner

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.cleaner.ui.diagnostics.DiagnosticsScreen
import com.cleaner.ui.diagnostics.DiagnosticsViewModel
import com.cleaner.ui.theme.CleanerTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val rootBridgeClient = (application as CleanerApp).container.rootBridgeClient
        setContent {
            CleanerTheme {
                val diagnosticsViewModel: DiagnosticsViewModel = viewModel(
                    factory = DiagnosticsViewModel.factory(rootBridgeClient)
                )
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    DiagnosticsScreen(
                        viewModel = diagnosticsViewModel,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    )
                }
            }
        }
    }
}
