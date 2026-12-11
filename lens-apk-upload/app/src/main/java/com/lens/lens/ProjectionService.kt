package com.lens.lens

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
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
import android.os.SystemClock
import android.util.Log

/**
 * MediaProjection 采集：不需要无障碍、不需要 root。
 *
 * 采集 → ImageReader（半分辨率）→ Detector（纯 Kotlin）→ Hub → 小窗。
 */
class ProjectionService : Service() {

    companion object {
        private const val TAG = "Lens"
        private const val CH = "proj"
        private const val ID = 1002
        private const val EXTRA_CODE = "code"
        private const val EXTRA_DATA = "data"

        @Volatile var running = false
            private set

        fun start(ctx: Context, code: Int, data: Intent) {
            val i = Intent(ctx, ProjectionService::class.java)
                .putExtra(EXTRA_CODE, code)
                .putExtra(EXTRA_DATA, data)
            ctx.startForegroundService(i)
        }

        fun stop(ctx: Context) = ctx.stopService(Intent(ctx, ProjectionService::class.java))
    }

    private var projection: MediaProjection? = null
    private var vd: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var detector: Detector? = null
    private var lastAt = 0L
    private var closing = false

    override fun onCreate() {
        super.onCreate()
        notifyForeground()
        thread = HandlerThread("Lens-Capture").also { it.start() }
        handler = Handler(thread!!.looper)
        detector = Detector()
    }

    private fun notifyForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH, "采集", NotificationManager.IMPORTANCE_MIN)
        )
        val n: Notification = Notification.Builder(this, CH)
            .setContentTitle("采集运行中（本地处理，不联网）")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setOngoing(true)
            .build()
        startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val code = intent?.getIntExtra(EXTRA_CODE, 0) ?: 0
        @Suppress("DEPRECATION")
        val data = intent?.getParcelableExtra<Intent>(EXTRA_DATA)
        if (data == null) { stopSelf(); return START_NOT_STICKY }

        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val mp = runCatching { mpm.getMediaProjection(code, data) }.getOrNull()
        if (mp == null) { stopSelf(); return START_NOT_STICKY }
        projection = mp

        // Android 14：必须先注册回调，再 createVirtualDisplay
        mp.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { shutdown() }
        }, handler)

        val dm = resources.displayMetrics
        val w = (dm.widthPixels / 2).coerceAtLeast(240)
        val h = (dm.heightPixels / 2).coerceAtLeast(240)

        reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
        reader!!.setOnImageAvailableListener({ r -> onImage(r) }, handler)

        vd = mp.createVirtualDisplay(
            "lens", w, h, dm.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader!!.surface, null, handler
        )
        running = true
        Log.i(TAG, "capture started ${w}x$h")
        return START_NOT_STICKY
    }

    private fun onImage(r: ImageReader) {
        val img = runCatching { r.acquireLatestImage() }.getOrNull() ?: return
        try {
            val now = SystemClock.elapsedRealtime()
            val gap = 1000L / Cfg.projFps.coerceIn(1, 30)
            if (now - lastAt < gap) return
            lastAt = now

            val bmp = toBitmap(img) ?: return
            val det = detector ?: return
            val (thumb, boxes) = det.detect(bmp)
            bmp.recycle()
            Hub.publish(Frame(thumb, boxes, det.fps, SystemClock.elapsedRealtime()))
        } catch (t: Throwable) {
            Log.w(TAG, "frame error", t)
        } finally {
            img.close()
        }
    }

    private fun toBitmap(image: Image): Bitmap? {
        val plane = image.planes.firstOrNull() ?: return null
        val buf = plane.buffer
        val ps = plane.pixelStride
        val rs = plane.rowStride
        val pad = rs - ps * image.width
        val w = image.width + pad / ps
        if (w <= 0 || image.height <= 0) return null
        val raw = Bitmap.createBitmap(w, image.height, Bitmap.Config.ARGB_8888)
        raw.copyPixelsFromBuffer(buf)
        if (w == image.width) return raw
        val out = Bitmap.createBitmap(raw, 0, 0, image.width, image.height)
        raw.recycle()
        return out
    }

    private fun shutdown() {
        if (closing) return
        closing = true
        running = false
        runCatching { vd?.release() }
        runCatching { reader?.close() }
        runCatching { projection?.stop() }
        vd = null; reader = null; projection = null
        handler?.removeCallbacksAndMessages(null)
        thread?.quitSafely()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        shutdown()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
