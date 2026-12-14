package com.college.libnote.util

import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

object NetworkClientProvider {
    @Volatile
    private var sharedClient: OkHttpClient? = null

    fun init(client: OkHttpClient) {
        sharedClient = client
    }

    val baseClient: OkHttpClient
        get() = sharedClient ?: OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
            .also { sharedClient = it }

    fun clientWithTimeouts(connectSec: Long, readSec: Long): OkHttpClient =
        baseClient.newBuilder()
            .connectTimeout(connectSec, TimeUnit.SECONDS)
            .readTimeout(readSec, TimeUnit.SECONDS)
            .build()

    fun clientWithTimeoutsMs(connectMs: Long, readMs: Long): OkHttpClient =
        baseClient.newBuilder()
            .connectTimeout(connectMs, TimeUnit.MILLISECONDS)
            .readTimeout(readMs, TimeUnit.MILLISECONDS)
            .build()
}
