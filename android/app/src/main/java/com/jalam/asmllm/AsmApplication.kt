package com.jalam.asmllm

import android.app.Application
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

class AsmApplication : Application() {
    lateinit var settings: SettingsStore
        private set
    lateinit var modelStore: ModelStore
        private set
    lateinit var engineLog: EngineLog
        private set
    lateinit var downloads: Downloads
        private set

    val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    override fun onCreate() {
        super.onCreate()
        settings = SettingsStore(this)
        modelStore = ModelStore(File(filesDir, "models"))
        engineLog = EngineLog()
        downloads = Downloads(this)
        DownloadService.ensureChannel(this)
    }
}
