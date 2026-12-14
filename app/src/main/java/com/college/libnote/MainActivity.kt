package com.college.libnote

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.lifecycle.viewmodel.compose.viewModel
import com.college.libnote.ui.LibnoteApp
import com.college.libnote.ui.theme.LibnoteTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val app = application as LibnoteApplication

        setContent {
            val vm: LibnoteViewModel = viewModel(
                factory = LibnoteViewModel.Factory(
                    repository = app.repository,
                    networkMonitor = app.networkMonitor,
                    prefs = app.prefs
                )
            )
            val isDarkTheme by vm.isDarkTheme.collectAsState()
            var waveOrigin by remember { mutableStateOf<Offset?>(null) }
            var waveTrigger by remember { mutableIntStateOf(0) }

            LibnoteTheme(
                darkTheme = isDarkTheme,
                waveOrigin = waveOrigin,
                waveTrigger = waveTrigger,
                onAnimationFinished = { vm.onThemeAnimationFinished() }
            ) {
                LibnoteApp(
                    viewModel = vm,
                    onThemeToggleWithOrigin = { origin ->
                        waveOrigin = origin
                        waveTrigger++
                        vm.toggleTheme()
                    }
                )
            }
        }
    }
}
