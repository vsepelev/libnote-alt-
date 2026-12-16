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

        val httpCache = okhttp3.Cache(
            directory = applicationContext.cacheDir.resolve("http_cache"),
            maxSize = 25L * 1024 * 1024 // 25 МБ бесплатного HTTP-кэша
        )

        val sharedOkHttp = okhttp3.OkHttpClient.Builder()
            .cache(httpCache)
            .connectionPool(okhttp3.ConnectionPool(10, 5, java.util.concurrent.TimeUnit.MINUTES))
            .connectTimeout(4, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(6, java.util.concurrent.TimeUnit.SECONDS)
            .build()

        val imageLoader = coil.ImageLoader.Builder(applicationContext)
            .okHttpClient(sharedOkHttp)
            .memoryCache {
                coil.memory.MemoryCache.Builder(applicationContext)
                    .maxSizePercent(0.25)
                    .build()
            }
            .diskCache {
                coil.disk.DiskCache.Builder()
                    .directory(applicationContext.cacheDir.resolve("image_cache"))
                    .maxSizeBytes(50L * 1024 * 1024) // 50 МБ кэша обложек
                    .build()
            }
            .build()
        coil.Coil.setImageLoader(imageLoader)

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
