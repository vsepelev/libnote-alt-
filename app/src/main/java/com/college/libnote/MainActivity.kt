package com.college.libnote

import android.content.Context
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
import androidx.room.Room
import com.college.libnote.data.local.LibnoteDatabase
import com.college.libnote.data.remote.GoogleBooksApi
import com.college.libnote.data.repository.BookRepository
import com.college.libnote.ui.LibnoteApp
import com.college.libnote.ui.theme.LibnoteTheme
import com.college.libnote.util.NetworkMonitor
import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import retrofit2.Retrofit

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val json = Json { ignoreUnknownKeys = true }
        val hostName = listOf("www", "googleapis", "com").joinToString(".")
        val baseUrl = okhttp3.HttpUrl.Builder()
            .scheme("https")
            .host(hostName)
            .addPathSegments("books/v1/")
            .build()

        val retrofit = Retrofit.Builder()
            .baseUrl(baseUrl)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()

        val api = retrofit.create(GoogleBooksApi::class.java)
        val db = Room.databaseBuilder(applicationContext, LibnoteDatabase::class.java, "libnote.db")
            .addMigrations(LibnoteDatabase.MIGRATION_1_2, LibnoteDatabase.MIGRATION_4_5)
            .fallbackToDestructiveMigration(false)
            .build()
        val networkMonitor = NetworkMonitor(applicationContext)
        val repository = BookRepository(api, db.libnoteDao(), networkMonitor)
        val prefs = getSharedPreferences("libnote_prefs", Context.MODE_PRIVATE)

        setContent {
            val vm: LibnoteViewModel = viewModel(
                factory = LibnoteViewModel.Factory(repository, networkMonitor, prefs)
            )
            val isDarkTheme by vm.isDarkTheme.collectAsState()
            var waveOrigin by remember { mutableStateOf<Offset?>(null) }
            var waveTrigger by remember { mutableIntStateOf(0) }

            LibnoteTheme(
                darkTheme = isDarkTheme,
                waveOrigin = waveOrigin,
                waveTrigger = waveTrigger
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
