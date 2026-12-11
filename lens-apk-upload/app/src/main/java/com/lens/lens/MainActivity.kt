package com.lens.lens

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView

/**
 * 设置页（不用 androidx，纯系统 API，编起来最省事）
 *
 * 三步：① 悬浮窗权限 ② 屏幕采集授权 ③ 显示小窗
 * 不用无障碍、不用 root、不联网。
 */
class MainActivity : Activity() {

    companion object {
        private const val REQ_PROJ = 100
    }

    private lateinit var status: TextView
    private lateinit var overlaySwitch: Switch

    private val onFrame: (Frame) -> Unit = { f ->
        runOnUiThread {
            if (OverlayService.running) {
                status.text = "运行中：${f.boxes.size} 目标  fps ${"%.1f".format(f.fps)}"
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(24))
        }

        status = TextView(this).apply {
            textSize = 13f
            setTextColor(0xFF333333.toInt())
        }

        root.addView(TextView(this).apply {
            text = "镜头"
            textSize = 22f
            setPadding(0, 0, 0, dp(8))
        })
        root.addView(TextView(this).apply {
            text = "本地画面分析：不联网、不读游戏进程、不用无障碍、不用 root。\n" +
                   "采集走系统投屏授权，识别在小窗里显示。"
            textSize = 12f
            setTextColor(0xFF666666.toInt())
            setPadding(0, 0, 0, dp(16))
        })

        root.addView(Button(this).apply {
            text = "① 授予悬浮窗权限"
            setOnClickListener {
                startActivity(
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
                )
            }
        })

        root.addView(Button(this).apply {
            text = "② 开始屏幕采集（系统会弹授权）"
            setOnClickListener { requestCapture() }
        })

        overlaySwitch = Switch(this).apply {
            text = "③ 显示小窗"
            setOnCheckedChangeListener { _, on ->
                if (on) {
                    if (!Settings.canDrawOverlays(this@MainActivity)) {
                        status.text = "先给悬浮窗权限"
                        isChecked = false
                    } else {
                        OverlayService.start(this@MainActivity)
                    }
                } else {
                    OverlayService.stop(this@MainActivity)
                }
            }
        }
        root.addView(overlaySwitch)

        root.addView(Switch(this).apply {
            text = "预览模式（关掉=条状方向指示，更不显眼）"
            isChecked = Cfg.previewMode
            setOnCheckedChangeListener { _, on -> Cfg.previewMode = on }
        })

        root.addView(slider("检测分辨率宽度", 240, 640, Cfg.detWidth) {
            Cfg.detWidth = it
            status.text = "detWidth=$it"
        })
        root.addView(slider("灵敏度（帧差阈值，小=灵敏）", 5, 40, Cfg.motionThr) {
            Cfg.motionThr = it
            status.text = "motionThr=$it"
        })
        root.addView(slider("采集帧率上限", 5, 20, Cfg.projFps) {
            Cfg.projFps = it
            status.text = "projFps=$it"
        })
        root.addView(slider("小窗宽度 dp", 100, 220, Cfg.windowWidthDp) {
            Cfg.windowWidthDp = it
            status.text = "windowWidth=$it（重开小窗生效）"
        })
        root.addView(slider("自动停机（秒，0=不停）", 0, 300, Cfg.autoStopSec) {
            Cfg.autoStopSec = it
            status.text = if (it == 0) "不会自动停 —— 不推荐" else "到 ${it}s 自动停"
        })

        root.addView(Button(this).apply {
            text = "一键停（关采集 + 关小窗）"
            setTextColor(0xFFB00020.toInt())
            setOnClickListener {
                Cfg.running = false
                ProjectionService.stop(this@MainActivity)
                OverlayService.stop(this@MainActivity)
                overlaySwitch.isChecked = false
                status.text = "已停止"
            }
        })

        root.addView(status)
        setContentView(ScrollView(this).apply { addView(root) })

        Hub.add(onFrame)
    }

    private fun requestCapture() {
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        runCatching {
            @Suppress("DEPRECATION")
            startActivityForResult(mpm.createScreenCaptureIntent(), REQ_PROJ)
        }.onFailure { status.text = "无法发起采集：${it.message}" }
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_PROJ) {
            if (resultCode == RESULT_OK && data != null) {
                ProjectionService.start(this, resultCode, data)
                status.text = "采集已开始"
            } else {
                status.text = "采集授权被取消"
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val ov = if (Settings.canDrawOverlays(this)) "有" else "无"
        val proj = if (ProjectionService.running) "运行中" else "未开始"
        status.text = "悬浮窗权限：$ov　采集：$proj　小窗：" +
                (if (OverlayService.running) "开" else "关")
    }

    override fun onDestroy() {
        Hub.remove(onFrame)
        super.onDestroy()
    }

    private fun slider(label: String, min: Int, max: Int, value: Int, onChange: (Int) -> Unit): LinearLayout {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(10), 0, 0)
        }
        val tv = TextView(this).apply {
            text = "$label：$value"
            textSize = 13f
        }
        val sb = SeekBar(this).apply {
            this.max = (max - min).coerceAtLeast(1)
            progress = (value - min).coerceIn(0, max - min)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    val v = min + p
                    tv.text = "$label：$v"
                    onChange(v)
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        box.addView(tv)
        box.addView(sb, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(36)))
        return box
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
