package com.jalam.asmllm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.jalam.asmllm.protocol.ModelChecks
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

sealed class DownloadState {
    data object Idle : DownloadState()
    data class Running(val read: Long, val total: Long, val detail: String) : DownloadState()
    data class Failed(val message: String, val saved: Long) : DownloadState()
    data object Succeeded : DownloadState()
}

class Downloads(private val app: Context) {
    private val _state = MutableStateFlow<DownloadState>(DownloadState.Idle)
    val state: StateFlow<DownloadState> = _state.asStateFlow()
    private val cancel = AtomicBoolean(false)
    @Volatile var activeId: String? = null
        private set

    fun start(spec: ModelSpec) {
        if (_state.value is DownloadState.Running) return
        cancel.set(false)
        activeId = spec.id
        _state.value = DownloadState.Running(0L, spec.approxBytes, "Starting the download…")
        val intent = Intent(app, DownloadService::class.java).putExtra(DownloadService.EXTRA_ID, spec.id)
        ContextCompat.startForegroundService(app, intent)
    }

    fun requestCancel() {
        cancel.set(true)
    }

    internal fun isCancelled(): Boolean = cancel.get()

    internal fun publish(next: DownloadState) {
        _state.value = next
        if (next !is DownloadState.Running) activeId = null
    }
}

class DownloadService : Service() {
    private var wake: PowerManager.WakeLock? = null
    private var worker: Thread? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val id = intent?.getStringExtra(EXTRA_ID)
        val spec = id?.let { Models.byId(it) }
        if (spec == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground(NOTIF_ID, notification("Starting the download", 0, 0), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        val power = getSystemService(POWER_SERVICE) as PowerManager
        wake = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "asmchat:download").apply {
            setReferenceCounted(false)
            acquire(6 * 60 * 60 * 1000L)
        }
        val app = application as AsmApplication
        worker = Thread {
            val downloads = app.downloads
            val downloader = ModelDownloader(app.http, app.modelStore)
            try {
                downloader.download(
                    spec,
                    onProgress = { read, total ->
                        val detail = "Downloaded ${ModelChecks.formatMegabytes(read)} of ${ModelChecks.formatMegabytes(total)}."
                        downloads.publish(DownloadState.Running(read, total, detail))
                        val percent = if (total > 0) ((read * 100) / total).toInt().coerceIn(0, 100) else 0
                        notify(detail, percent, 100)
                    },
                    onStatus = { message ->
                        val current = downloads.state.value
                        val read = (current as? DownloadState.Running)?.read ?: 0L
                        val total = (current as? DownloadState.Running)?.total ?: spec.approxBytes
                        downloads.publish(DownloadState.Running(read, total, message))
                        notify(message, 0, 0)
                    },
                    cancelled = { downloads.isCancelled() },
                )
                downloads.publish(DownloadState.Succeeded)
            } catch (_: DownloadCancelled) {
                val saved = app.modelStore.partial(spec).let { if (it.isFile) it.length() else 0L }
                downloads.publish(
                    DownloadState.Failed(
                        "Download stopped. Saved so far: ${ModelChecks.formatMegabytes(saved)}. Tap Try again to continue.",
                        saved,
                    ),
                )
            } catch (e: Exception) {
                val saved = app.modelStore.partial(spec).let { if (it.isFile) it.length() else 0L }
                downloads.publish(
                    DownloadState.Failed(
                        e.message ?: "Could not finish the download. Tap Try again.",
                        saved,
                    ),
                )
            } finally {
                wake?.let { if (it.isHeld) it.release() }
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }.apply {
            name = "asm-download"
            start()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        (application as? AsmApplication)?.downloads?.requestCancel()
        super.onDestroy()
    }

    private fun notify(text: String, progress: Int, max: Int) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIF_ID, notification(text, progress, max))
    }

    private fun notification(text: String, progress: Int, max: Int): Notification {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val builder = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("Downloading the model")
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
        if (max > 0) builder.setProgress(max, progress, false) else builder.setProgress(0, 0, true)
        return builder.build()
    }

    companion object {
        const val EXTRA_ID = "modelId"
        const val CHANNEL = "asm_download"
        private const val NOTIF_ID = 7

        fun ensureChannel(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL,
                "Model download",
                NotificationManager.IMPORTANCE_LOW,
            )
            channel.description = "Progress while the chat model is downloaded onto this phone."
            manager.createNotificationChannel(channel)
        }
    }
}
