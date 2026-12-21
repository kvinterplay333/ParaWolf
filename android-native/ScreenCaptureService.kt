package com.parawolf.app

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.*
import android.util.Base64
import android.view.WindowManager
import java.io.ByteArrayOutputStream

class ScreenCaptureService : Service() {
    companion object {
        const val ACTION_START = "com.parawolf.app.START_CAPTURE"
        const val ACTION_STOP = "com.parawolf.app.STOP_CAPTURE"
        const val EXTRA_RESULT_CODE = "resultCode"
        const val EXTRA_DATA = "resultData"
        private const val CHANNEL = "parawolf_screen_capture"
        @Volatile var active = false
            private set
        @Volatile var error = ""
            private set
        private var instance: ScreenCaptureService? = null
        @Volatile private var pendingImage: String? = null
        @Volatile private var snapshotError = ""
        fun takeSnapshot(): String? = pendingImage.also { pendingImage = null }
        fun requestRegion(rect: Rect, screenWidth: Int, screenHeight: Int, done: (Bitmap?, String?) -> Unit) {
            val service = instance
            if (service == null || !active) { done(null, "Захват не активен"); return }
            service.regionFrame(rect, screenWidth, screenHeight, done)
        }
        fun takeSnapshotError(): String = snapshotError.also { snapshotError = "" }
        fun clearSnapshot() { pendingImage = null; snapshotError = "" }
        // Called only by an explicit tap on the visible floating control.
        fun requestSnapshot(done: () -> Unit) {
            val service = instance
            if (service == null || !active) { snapshotError = "Захват не активен"; done(); return }
            service.requestFrame(done)
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var density = 0
    private var frameRequest: (() -> Unit)? = null
    private var regionRequest: ((Image?) -> Unit)? = null
    private var latest: Image? = null
    private val capture = Runnable {
        regionRequest?.let { request ->
            regionRequest = null
            handler.removeCallbacks(timeout)
            request(latest)
            return@Runnable
        }
        if (frameRequest != null) {
            val image = latest
            if (image != null) {
                try { pendingImage = encode(image) }
                catch (e: Exception) { snapshotError = e.message ?: "Ошибка кадра" }
                finishRequest()
            }
        }
    }
    private val timeout = Runnable {
        regionRequest?.let { request -> regionRequest = null; request(null) }
        if (frameRequest != null) {
            snapshotError = "Не удалось получить кадр. Проверь выбранный экран и повтори."
            finishRequest()
        }
    }
    private val callback = object : MediaProjection.Callback() {
        override fun onStop() { stopSelf() }
        override fun onCapturedContentResize(width: Int, height: Int) {
            val vd = display ?: return
            if (width <= 0 || height <= 0 || (reader?.width == width && reader?.height == height)) return
            try {
                val previous = reader
                latest?.close(); latest = null
                val next = makeReader(width, height)
                vd.resize(width, height, density)
                vd.surface = next.surface
                reader = next
                previous?.close()
            } catch (e: Exception) { error = e.message ?: "Ошибка размера кадра"; stopSelf() }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action != ACTION_START) { stopSelf(); return START_NOT_STICKY }
        if (projection != null) return START_NOT_STICKY
        error = ""
        clearSnapshot()
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                getSystemService(NotificationManager::class.java).createNotificationChannel(
                    NotificationChannel(CHANNEL, "Демонстрация экрана", NotificationManager.IMPORTANCE_LOW))
            }
            val stop = PendingIntent.getService(this, 1, Intent(this, ScreenCaptureService::class.java).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL) else Notification.Builder(this)
            val notification = builder.setContentTitle("ParaWolf")
                .setContentText("Захват включён. Нажми лупу и выдели поле.")
                .setSmallIcon(android.R.drawable.ic_menu_view).setOngoing(true)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Остановить", stop).build()
            if (Build.VERSION.SDK_INT >= 29) startForeground(42, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
            else startForeground(42, notification)
            val code = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
            val data = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(EXTRA_DATA, Intent::class.java)
                else @Suppress("DEPRECATION") (intent.getParcelableExtra(EXTRA_DATA) as? Intent)
            requireNotNull(data) { "Android не передал разрешение" }
            val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val mp = requireNotNull(manager.getMediaProjection(code, data))
            projection = mp
            mp.registerCallback(callback, handler)
            val metrics = android.util.DisplayMetrics()
            @Suppress("DEPRECATION")
            (getSystemService(WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(metrics)
            density = metrics.densityDpi
            val imageReader = makeReader(metrics.widthPixels, metrics.heightPixels)
            reader = imageReader
            display = requireNotNull(mp.createVirtualDisplay("ParaWolf", metrics.widthPixels, metrics.heightPixels,
                density, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, imageReader.surface, null, handler))
            instance = this
            active = true
        } catch (e: Exception) {
            error = e.message ?: "Не удалось запустить захват"
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun makeReader(width: Int, height: Int): ImageReader =
        ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 3).apply {
            setOnImageAvailableListener({ source ->
                try {
                    source.acquireLatestImage()?.let { image ->
                        latest?.close()
                        latest = image
                    }
                } catch (e: Exception) {
                    if (frameRequest != null) {
                        snapshotError = e.message ?: "Ошибка кадра"
                        finishRequest()
                    }
                }
            }, handler)
        }

    private fun encode(image: Image): String {
        val plane = image.planes[0]
        val paddedWidth = plane.rowStride / plane.pixelStride
        val padded = Bitmap.createBitmap(paddedWidth, image.height, Bitmap.Config.ARGB_8888)
        try {
            padded.copyPixelsFromBuffer(plane.buffer)
            val cropped = Bitmap.createBitmap(padded, 0, 0, image.width, image.height)
            try {
                val output = ByteArrayOutputStream()
                cropped.compress(Bitmap.CompressFormat.JPEG, 92, output)
                return "data:image/jpeg;base64," + Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
            } finally { if (cropped !== padded) cropped.recycle() }
        } finally { padded.recycle() }
    }

    private fun regionFrame(rect: Rect, screenWidth: Int, screenHeight: Int, done: (Bitmap?, String?) -> Unit) {
        if (frameRequest != null || regionRequest != null) { done(null, "Подожди завершения захвата"); return }
        regionRequest = { image ->
            if (image == null) done(null, "Кадр недоступен. Повтори попытку.")
            else {
                var result: Bitmap? = null
                var message: String? = null
                try {
                    // Full-display MediaProjection is required for exact screen-coordinate mapping.
                    require(image.width == screenWidth && image.height == screenHeight) {
                        "Размер захвата изменился. Выбери весь экран и выдели поле заново."
                    }
                    val r = Rect(rect)
                    require(r.intersect(0, 0, image.width, image.height) && r.width() >= 24 && r.height() >= 24) { "Область слишком маленькая" }
                    val plane = image.planes[0]
                    val padded = Bitmap.createBitmap(plane.rowStride / plane.pixelStride, image.height, Bitmap.Config.ARGB_8888)
                    try {
                        plane.buffer.rewind()
                        padded.copyPixelsFromBuffer(plane.buffer)
                        result = Bitmap.createBitmap(padded, r.left, r.top, r.width(), r.height())
                        if (result === padded) result = padded.copy(Bitmap.Config.ARGB_8888, false)
                    } finally { padded.recycle() }
                } catch (e: Exception) { message = e.message ?: "Не удалось получить область" }
                done(result, message)
            }
        }
        // Wait until selector and all highlight windows have been removed from the capture.
        handler.postDelayed(capture, 500)
        handler.postDelayed(timeout, 2500)
    }

    private fun requestFrame(done: () -> Unit) {
        if (frameRequest != null || regionRequest != null) return
        clearSnapshot()
        frameRequest = done
        handler.postDelayed(capture, 350)
        handler.postDelayed(timeout, 2500)
    }
    private fun finishRequest() {
        handler.removeCallbacks(timeout)
        handler.removeCallbacks(capture)
        val done = frameRequest
        frameRequest = null
        done?.invoke()
    }

    override fun onDestroy() {
        active = false; instance = null
        handler.removeCallbacks(capture); handler.removeCallbacks(timeout)
        val pendingRegion = regionRequest; regionRequest = null; pendingRegion?.invoke(null)
        clearSnapshot()
        if (frameRequest != null) {
            snapshotError = "Демонстрация остановлена"
            finishRequest()
        }
        display?.release(); display = null
        latest?.close(); latest = null
        reader?.close(); reader = null
        projection?.unregisterCallback(callback)
        projection?.stop(); projection = null
        stopForeground(true)
        stopService(Intent(this, OverlayService::class.java))
        super.onDestroy()
    }
}
