package com.college.libnote

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.room.Room
import com.college.libnote.data.local.LibnoteDatabase
import com.college.libnote.data.remote.GoogleBooksApi
import com.college.libnote.data.repository.BookRepository
import com.college.libnote.util.NetworkClientProvider
import com.college.libnote.util.NetworkMonitor
import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import java.util.concurrent.TimeUnit

class LibnoteApplication : Application() {

    lateinit var okHttpClient: OkHttpClient
        private set

    lateinit var database: LibnoteDatabase
        private set

    lateinit var networkMonitor: NetworkMonitor
        private set

    lateinit var repository: BookRepository
        private set

    lateinit var prefs: SharedPreferences
        private set

    override fun onCreate() {
        super.onCreate()

        okHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()

        NetworkClientProvider.init(okHttpClient)

        val json = Json { ignoreUnknownKeys = true }
        val hostName = listOf("www", "googleapis", "com").joinToString(".")
        val baseUrl = HttpUrl.Builder()
            .scheme("https")
            .host(hostName)
            .addPathSegments("books/v1/")
            .build()

        val retrofit = Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(okHttpClient)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()

        val api = retrofit.create(GoogleBooksApi::class.java)

        database = Room.databaseBuilder(applicationContext, LibnoteDatabase::class.java, "libnote.db")
            .addMigrations(
                LibnoteDatabase.MIGRATION_1_2,
                LibnoteDatabase.MIGRATION_2_3,
                LibnoteDatabase.MIGRATION_3_4,
                LibnoteDatabase.MIGRATION_4_5
            )
            .fallbackToDestructiveMigration(false)
            .build()

        networkMonitor = NetworkMonitor(applicationContext)
        repository = BookRepository(api, database.libnoteDao(), networkMonitor)
        prefs = getSharedPreferences("libnote_prefs", Context.MODE_PRIVATE)
    }
}
