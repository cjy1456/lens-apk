package com.lens.lens

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager

class OverlayService : Service() {

    companion object {
        const val CH = "overlay"
        const val ID = 1001
        @Volatile var running = false
            private set

        fun start(ctx: Context) {
            val i = Intent(ctx, OverlayService::class.java)
            ctx.startForegroundService(i)
        }

        fun stop(ctx: Context) = ctx.stopService(Intent(ctx, OverlayService::class.java))
    }

    private lateinit var wm: WindowManager
    private lateinit var lp: WindowManager.LayoutParams
    private var view: OverlayView? = null
    private val handler = Handler(Looper.getMainLooper())
    private val onFrame: (Frame) -> Unit = { f -> view?.onFrame(f) }

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        notifyForeground()
        addWindow()
        running = true
        Hub.add(onFrame)
        armAutoStop()
    }

    private fun notifyForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH, "小窗", NotificationManager.IMPORTANCE_MIN)
        )
        val n: Notification = Notification.Builder(this, CH)
            .setContentTitle("小窗运行中")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setOngoing(true)
            .build()
        startForeground(
            ID, n,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        )
    }

    private fun addWindow() {
        val dm = resources.displayMetrics
        val w = (Cfg.windowWidthDp * dm.density).toInt()
        val h = if (Cfg.previewMode) (w * dm.heightPixels / dm.widthPixels).toInt()
                else (90 * dm.density).toInt()

        lp = WindowManager.LayoutParams(
            w, h,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dm.widthPixels - w - (4 * dm.density).toInt()
            y = (110 * dm.density).toInt()
        }

        val v = OverlayView(this)
        v.setOnTouchListener(Dragger())
        wm.addView(v, lp)
        view = v
    }

    private fun armAutoStop() {
        val sec = Cfg.autoStopSec
        if (sec <= 0) return
        handler.postDelayed(autoStop, sec * 1000L)
    }

    private val autoStop = Runnable {
        runCatching { ProjectionService.stop(this) }
        stopSelf()
    }

    private inner class Dragger : View.OnTouchListener {
        private var dx = 0f
        private var dy = 0f
        private var downAt = 0L
        private var moved = false

        override fun onTouch(v: View, e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dx = e.rawX - lp.x
                    dy = e.rawY - lp.y
                    downAt = System.currentTimeMillis()
                    moved = false
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (kotlin.math.abs(e.rawX - dx - lp.x) > 6 ||
                        kotlin.math.abs(e.rawY - dy - lp.y) > 6) moved = true
                    lp.x = (e.rawX - dx).toInt()
                    lp.y = (e.rawY - dy).toInt()
                    wm.updateViewLayout(v, lp)
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved && System.currentTimeMillis() - downAt < 250) {
                        Cfg.previewMode = !Cfg.previewMode
                        v.performClick()
                    }
                    return true
                }
            }
            return false
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(autoStop)
        running = false
        Hub.remove(onFrame)
        view?.let { runCatching { wm.removeView(it) } }
        view = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
