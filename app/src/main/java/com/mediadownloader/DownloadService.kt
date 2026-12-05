package com.mediadownloader

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.ContentValues
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import java.io.FileInputStream
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

class DownloadService : Service() {
    companion object {
        const val ACTION_START = "com.mediadownloader.action.START"
        const val ACTION_CANCEL = "com.mediadownloader.action.CANCEL"
        const val EXTRA_URL = "url"
        const val EXTRA_MAX_HEIGHT = "max_height"
        private const val CHANNEL_ID = "downloads"
        private const val NOTIFICATION_ID = 4101
    }

    private val executor = Executors.newSingleThreadExecutor()
    private var monitor: ScheduledExecutorService? = null
    @Volatile private var running = false
    private lateinit var progressFile: File
    private lateinit var cancelFile: File

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                if (::cancelFile.isInitialized) cancelFile.writeText("cancel")
                updateNotification("جارٍ إيقاف التنزيل...", 0, false)
                return START_NOT_STICKY
            }
            ACTION_START -> {
                if (running) return START_NOT_STICKY
                val url = intent.getStringExtra(EXTRA_URL)?.trim().orEmpty()
                if (url.isBlank()) {
                    stopSelf(startId)
                    return START_NOT_STICKY
                }
                val maxHeight = intent.getIntExtra(EXTRA_MAX_HEIGHT, 0).takeIf { it > 0 }
                startForeground(NOTIFICATION_ID, buildNotification("جارٍ تجهيز التنزيل...", 0, true))
                running = true
                startDownload(url, maxHeight, startId)
            }
        }
        return START_NOT_STICKY
    }

    private fun startDownload(url: String, maxHeight: Int?, startId: Int) {
        val base = File(filesDir, "download_jobs").apply { mkdirs() }
        val jobId = System.currentTimeMillis().toString()
        progressFile = File(base, "$jobId.progress.json")
        cancelFile = File(base, "$jobId.cancel")
        progressFile.delete()
        cancelFile.delete()

        monitor = Executors.newSingleThreadScheduledExecutor()
        monitor?.scheduleAtFixedRate({
            try {
                if (progressFile.isFile) {
                    val data = JSONObject(progressFile.readText())
                    val downloaded = data.optLong("downloaded_bytes", 0L)
                    val total = data.optLong("total_bytes", data.optLong("total_bytes_estimate", 0L))
                    val percent = if (total > 0) ((downloaded * 100L) / total).toInt().coerceIn(0, 100) else 0
                    val speed = data.optString("speed_text", "")
                    updateNotification(
                        if (speed.isNotBlank()) "جارٍ التنزيل: $percent% • $speed" else "جارٍ التنزيل: $percent%",
                        percent,
                        true
                    )
                }
            } catch (_: Exception) { }
        }, 0, 1, TimeUnit.SECONDS)

        executor.execute {
            var message = "اكتمل التنزيل"
            var failed = false
            try {
                if (!Python.isStarted()) Python.start(AndroidPlatform(applicationContext))
                val module = Python.getInstance().getModule("engine")
                val result = module.callAttr(
                    "download_video",
                    url,
                    (getExternalFilesDir("Downloads") ?: filesDir).absolutePath,
                    maxHeight,
                    progressFile.absolutePath,
                    cancelFile.absolutePath
                ).toString()
                val resultJson = JSONObject(result)
                val downloadedPath = resultJson.optString("file")
                val publicUri = publishToDownloads(File(downloadedPath))
                getSharedPreferences("downloads", MODE_PRIVATE)
                    .edit()
                    .putString("last_result", result)
                    .putString("last_public_uri", publicUri?.toString())
                    .apply()
                message = if (publicUri != null) "اكتمل التنزيل وحُفظ في Downloads" else "اكتمل التنزيل داخل مساحة التطبيق"
            } catch (error: Exception) {
                failed = true
                message = if (cancelFile.exists()) "تم إلغاء التنزيل" else "فشل التنزيل: ${error.message ?: "خطأ غير معروف"}"
            } finally {
                monitor?.shutdownNow()
                monitor = null
                running = false
                progressFile.delete()
                cancelFile.delete()
                updateNotification(message, if (failed) 0 else 100, false)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf(startId)
            }
        }
    }


    private fun publishToDownloads(source: File): android.net.Uri? {
        if (!source.isFile) return null
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null

        val extension = source.extension.lowercase()
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
            ?: "application/octet-stream"
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, source.name)
            put(MediaStore.Downloads.MIME_TYPE, mime)
            put(MediaStore.Downloads.RELATIVE_PATH, "Download/MediaDownloader")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }

        val resolver = contentResolver
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
        try {
            resolver.openOutputStream(uri)?.use { output ->
                FileInputStream(source).use { input -> input.copyTo(output) }
            } ?: throw IllegalStateException("تعذر فتح ملف الوجهة")
            val publish = ContentValues().apply {
                put(MediaStore.Downloads.IS_PENDING, 0)
            }
            resolver.update(uri, publish, null, null)
            return uri
        } catch (error: Exception) {
            resolver.delete(uri, null, null)
            throw error
        }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "تنزيلات الوسائط", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(message: String, progress: Int, ongoing: Boolean): Notification {
        val cancelIntent = Intent(this, DownloadService::class.java).apply { action = ACTION_CANCEL }
        val pendingCancel = PendingIntent.getService(
            this, 41, cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Media Downloader")
            .setContentText(message)
            .setOnlyAlertOnce(true)
            .setOngoing(ongoing)
            .setProgress(100, progress, progress == 0 && ongoing)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "إلغاء", pendingCancel)
            .build()
    }

    private fun updateNotification(message: String, progress: Int, ongoing: Boolean) {
        getSystemService(NotificationManager::class.java)
            .notify(NOTIFICATION_ID, buildNotification(message, progress, ongoing))
    }

    override fun onDestroy() {
        monitor?.shutdownNow()
        executor.shutdown()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
