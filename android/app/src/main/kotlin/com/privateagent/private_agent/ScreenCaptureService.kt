package com.privateagent.private_agent

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.content.pm.ServiceInfo
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean

/** User-consented MediaProjection session; frames are processed only on request. */
class ScreenCaptureService : Service() {
    private var projection: MediaProjection? = null
    private var reader: ImageReader? = null
    private var display: VirtualDisplay? = null
    private var worker: HandlerThread? = null
    private var captureHandler: Handler? = null
    private val capturePending = AtomicBoolean(false)

    override fun onCreate() {
        super.onCreate()
        worker = HandlerThread("abuzar-screen-capture").also { it.start() }
        captureHandler = Handler(worker!!.looper)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startProjection(intent)
            ACTION_CAPTURE -> requestSingleFrame()
            ACTION_STOP -> stopSharing(stopProjection = true)
        }
        return START_NOT_STICKY
    }

    private fun startProjection(intent: Intent) {
        if (projection != null) return
        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
        val data = if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(EXTRA_RESULT_DATA)
        }
        if (data == null || resultCode != android.app.Activity.RESULT_OK) {
            stopSelf()
            return
        }

        try {
            val notification = buildNotification()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }

            val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val activeProjection = manager.getMediaProjection(resultCode, data)
                ?: throw IllegalStateException("MediaProjection не была создана системой")
            projection = activeProjection
            activeProjection.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    stopSharing(stopProjection = false)
                }
            }, captureHandler)
            createCaptureDisplay(activeProjection)
        } catch (error: Exception) {
            android.util.Log.e(TAG, "Unable to start MediaProjection", error)
            stopSharing(stopProjection = true)
            showCaptureFailure("Не удалось начать запись экрана")
        }
    }

    /** Create exactly one VirtualDisplay per MediaProjection session (Android 14+ rule). */
    private fun createCaptureDisplay(activeProjection: MediaProjection) {
        val windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getRealMetrics(metrics)
        val width = metrics.widthPixels.coerceAtLeast(1)
        val height = metrics.heightPixels.coerceAtLeast(1)
        val imageReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 3)
        reader = imageReader
        imageReader.setOnImageAvailableListener({ source ->
            val image = source.acquireLatestImage() ?: return@setOnImageAvailableListener
            if (!capturePending.get()) {
                image.close()
                return@setOnImageAvailableListener
            }
            handleFrame(image, width, height)
        }, captureHandler)

        display = activeProjection.createVirtualDisplay(
            "AbuZarScreenCapture",
            width,
            height,
            metrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader.surface,
            null,
            captureHandler,
        )
    }

    private fun requestSingleFrame() {
        if (projection == null || display == null || reader == null) {
            showCaptureFailure("Трансляция экрана не активна")
            return
        }
        if (!capturePending.compareAndSet(false, true)) return
        updateNotification("Готовлю снимок экрана…")
        captureHandler?.postDelayed({
            if (capturePending.compareAndSet(true, false)) {
                showCaptureFailure("Не удалось получить кадр. Нажми «Снимок» ещё раз")
            }
        }, CAPTURE_TIMEOUT_MS)
    }

    private fun handleFrame(image: Image, width: Int, height: Int) {
        var bitmap: Bitmap? = null
        try {
            image.use { frame ->
                val plane = frame.planes[0]
                val pixelStride = plane.pixelStride
                val rowStride = plane.rowStride
                val rowPadding = rowStride - pixelStride * width
                val paddedWidth = width + rowPadding / pixelStride
                val padded = Bitmap.createBitmap(paddedWidth, height, Bitmap.Config.ARGB_8888)
                padded.copyPixelsFromBuffer(plane.buffer)
                bitmap = Bitmap.createBitmap(padded, 0, 0, width, height)
                padded.recycle()
            }

            val file = File(cacheDir, "abuzar-screen-${System.currentTimeMillis()}.png")
            FileOutputStream(file).use { output ->
                checkNotNull(bitmap).compress(Bitmap.CompressFormat.PNG, 100, output)
            }
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            sendBroadcast(
                Intent(ACTION_FRAME_READY)
                    .setPackage(packageName)
                    .putExtra(EXTRA_FRAME_URI, uri.toString()),
            )
            Handler(mainLooper).postDelayed({ file.delete() }, FILE_RETENTION_MS)
            updateNotification("Снимок готов. Поделись им в ChatGPT.")
        } catch (error: Exception) {
            android.util.Log.e(TAG, "Unable to process captured frame", error)
            showCaptureFailure("Не удалось подготовить снимок")
        } finally {
            bitmap?.recycle()
            capturePending.set(false)
        }
    }

    private fun buildNotification(message: String = ACTIVE_MESSAGE): Notification {
        val captureIntent = Intent(this, ScreenCaptureShareActivity::class.java).apply {
            action = ACTION_CAPTURE
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val capturePendingIntent = PendingIntent.getActivity(
            this,
            REQUEST_CAPTURE,
            captureIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopPendingIntent = PendingIntent.getService(
            this,
            REQUEST_STOP,
            Intent(this, ScreenCaptureService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("AbuZar — помощь по экрану")
            .setContentText(message)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .addAction(
                Notification.Action.Builder(
                    android.graphics.drawable.Icon.createWithResource(this, android.R.drawable.ic_menu_camera),
                    "Снимок",
                    capturePendingIntent,
                ).build(),
            )
            .addAction(
                Notification.Action.Builder(
                    android.graphics.drawable.Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
                    "Остановить",
                    stopPendingIntent,
                ).build(),
            )
            .build()
    }

    private fun updateNotification(message: String) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification(message))
    }

    private fun showCaptureFailure(message: String) {
        if (projection != null) updateNotification(message)
        else android.util.Log.w(TAG, message)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Помощь по экрану",
                NotificationManager.IMPORTANCE_LOW,
            ).apply { description = "Управление разрешённой записью экрана" }
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                .createNotificationChannel(channel)
        }
    }

    private fun stopSharing(stopProjection: Boolean) {
        capturePending.set(false)
        display?.release()
        display = null
        reader?.setOnImageAvailableListener(null, null)
        reader?.close()
        reader = null
        val activeProjection = projection
        projection = null
        if (stopProjection) activeProjection?.stop()
        stopForeground(STOP_FOREGROUND_REMOVE)
        (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(NOTIFICATION_ID)
        stopSelf()
    }

    override fun onDestroy() {
        capturePending.set(false)
        display?.release()
        reader?.close()
        projection?.stop()
        projection = null
        worker?.quitSafely()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "com.privateagent.screen.START"
        const val ACTION_CAPTURE = "com.privateagent.screen.CAPTURE"
        const val ACTION_STOP = "com.privateagent.screen.STOP"
        const val ACTION_FRAME_READY = "com.privateagent.screen.FRAME_READY"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"
        const val EXTRA_FRAME_URI = "frame_uri"
        private const val TAG = "AbuZarScreenCapture"
        private const val CHANNEL_ID = "abuzar_screen_capture"
        private const val NOTIFICATION_ID = 7314
        private const val REQUEST_CAPTURE = 7315
        private const val REQUEST_STOP = 7316
        private const val CAPTURE_TIMEOUT_MS = 7000L
        private const val FILE_RETENTION_MS = 30 * 60 * 1000L
        private const val ACTIVE_MESSAGE = "Запись разрешена. Снимок делается только по нажатию."
    }
}
