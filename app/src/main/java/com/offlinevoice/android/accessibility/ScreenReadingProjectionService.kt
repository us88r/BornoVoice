package com.offlinevoice.android.accessibility

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.offlinevoice.android.BornoVoiceApplication

/**
 * Android 14+-compliant `mediaProjection` foreground service enabling on-demand, in-memory
 * screen capture for local ML Kit OCR (e.g. image-based math or alphanumeric captchas).
 *
 * Does NOT continuously record video or persist screenshots to disk. Only grabs a single frame
 * when explicitly requested by [BornoAccessibilityService] or the keyboard.
 */
class ScreenReadingProjectionService : Service() {

    companion object {
        private const val TAG = "ScreenReadingProjection"
        private const val CHANNEL_ID = "borno_screen_reading_channel"
        private const val NOTIFICATION_ID = 4107

        const val ACTION_START = "com.offlinevoice.action.START_SCREEN_READING"
        const val ACTION_STOP = "com.offlinevoice.action.STOP_SCREEN_READING"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_DATA_INTENT = "extra_data_intent"

        @Volatile
        private var activeInstance: ScreenReadingProjectionService? = null

        fun isProjectionActive(): Boolean {
            return activeInstance?.mediaProjection != null
        }

        fun start(context: Context, resultCode: Int, dataIntent: Intent) {
            val intent = Intent(context, ScreenReadingProjectionService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_DATA_INTENT, dataIntent)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, ScreenReadingProjectionService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.startService(intent) }
        }

        fun captureSingleFrameBitmap(): Bitmap? {
            return activeInstance?.captureFrameInternal()
        }
    }

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var projectionWidth: Int = 0
    private var projectionHeight: Int = 0
    private var projectionDensity: Int = 0
    private val mainHandler = Handler(Looper.getMainLooper())

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            Log.i(TAG, "MediaProjection stopped by system or user")
            cleanupProjection()
            stopSelf()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        activeInstance = this
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                cleanupProjection()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                startAsForeground()
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val dataIntent: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_DATA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_DATA_INTENT)
                }
                if (resultCode != Activity.RESULT_OK || dataIntent == null) {
                    cleanupProjection()
                    stopSelf()
                    return START_NOT_STICKY
                }
                initProjection(resultCode, dataIntent)
                return START_NOT_STICKY
            }
            else -> {
                stopSelf()
                return START_NOT_STICKY
            }
        }
    }

    override fun onDestroy() {
        cleanupProjection()
        if (activeInstance === this) {
            activeInstance = null
        }
        super.onDestroy()
    }

    private fun startAsForeground() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun initProjection(resultCode: Int, dataIntent: Intent) {
        cleanupProjection()
        try {
            val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
                ?: return
            val projection = manager.getMediaProjection(resultCode, dataIntent) ?: return
            projection.registerCallback(projectionCallback, mainHandler)

            val metrics = resolveDisplayMetrics()
            // Cap resolution slightly so OCR runs quickly and uses minimal memory
            val scale = if (metrics.widthPixels > 1080) 1080f / metrics.widthPixels else 1f
            projectionWidth = (metrics.widthPixels * scale).toInt().coerceAtLeast(320)
            projectionHeight = (metrics.heightPixels * scale).toInt().coerceAtLeast(480)
            projectionDensity = metrics.densityDpi

            val reader = ImageReader.newInstance(
                projectionWidth,
                projectionHeight,
                PixelFormat.RGBA_8888,
                2
            )
            val display = projection.createVirtualDisplay(
                "BornoVoiceCaptchaOCR",
                projectionWidth,
                projectionHeight,
                projectionDensity,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                mainHandler
            )

            mediaProjection = projection
            imageReader = reader
            virtualDisplay = display
            BornoVoiceApplication.container(this).screenCaptchaStore.setMediaProjectionActive(true)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize MediaProjection: ${e.message}")
            cleanupProjection()
            stopSelf()
        }
    }

    private fun captureFrameInternal(): Bitmap? {
        val reader = imageReader ?: return null
        val image = try {
            reader.acquireLatestImage()
        } catch (_: Exception) {
            null
        } ?: return null

        return try {
            val planes = image.planes
            if (planes.isEmpty()) return null
            val buffer = planes[0].buffer
            val pixelStride = planes[0].pixelStride
            val rowStride = planes[0].rowStride
            val rowPadding = rowStride - pixelStride * image.width
            val bitmapWidth = image.width + (rowPadding / pixelStride.coerceAtLeast(1))
            val temp = Bitmap.createBitmap(bitmapWidth, image.height, Bitmap.Config.ARGB_8888)
            temp.copyPixelsFromBuffer(buffer)
            if (bitmapWidth != image.width) {
                val cropped = Bitmap.createBitmap(temp, 0, 0, image.width, image.height)
                temp.recycle()
                cropped
            } else {
                temp
            }
        } catch (e: Exception) {
            Log.w(TAG, "Frame capture conversion failed: ${e.message}")
            null
        } finally {
            image.close()
        }
    }

    private fun cleanupProjection() {
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { imageReader?.close() }
        imageReader = null
        val projection = mediaProjection
        mediaProjection = null
        if (projection != null) {
            runCatching { projection.unregisterCallback(projectionCallback) }
            runCatching { projection.stop() }
        }
        runCatching {
            BornoVoiceApplication.container(this).screenCaptchaStore.setMediaProjectionActive(false)
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveDisplayMetrics(): DisplayMetrics {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val metrics = DisplayMetrics()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            metrics.widthPixels = bounds.width()
            metrics.heightPixels = bounds.height()
            metrics.densityDpi = resources.configuration.densityDpi
        } else {
            wm.defaultDisplay.getRealMetrics(metrics)
        }
        return metrics
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.screen_reading_service_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            setShowBadge(false)
            description = getString(R.string.screen_reading_notification_text)
        }
        nm.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_DESTINATION, MainActivity.DEST_SETTINGS)
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = Intent(this, ScreenReadingProjectionService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.screen_reading_notification_title))
            .setContentText(getString(R.string.screen_reading_notification_text))
            .setContentIntent(openPending)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, "Stop", stopPending)
            .build()
    }
}
