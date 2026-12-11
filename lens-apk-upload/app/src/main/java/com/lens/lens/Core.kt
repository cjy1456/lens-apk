package com.lens.lens

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import java.util.concurrent.CopyOnWriteArrayList

/** 一个检测结果框，坐标归一化到 [0,1] */
data class Box(
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float,
    val score: Float,
    val dist: Float
)

/** 一帧结果 */
data class Frame(
    val thumb: Bitmap?,
    val boxes: List<Box>,
    val fps: Float,
    val ts: Long
)

/** 运行参数（设置页改，服务读） */
object Cfg {
    @Volatile var running = true

    /** 检测分辨率宽度：360~480 够用；越高越慢 */
    @Volatile var detWidth = 400

    /** 帧差阈值：越小越灵敏（10~25） */
    @Volatile var motionThr = 14

    /** 人体宽高比区间 */
    @Volatile var minAspect = 1.6f
    @Volatile var maxAspect = 4.8f

    /** 采集帧率上限 */
    @Volatile var projFps = 12

    /** 小窗形态：true=预览画框；false=条状方向 */
    @Volatile var previewMode = true

    /** 小窗宽度 dp */
    @Volatile var windowWidthDp = 150

    /** 自动停机秒数（0=不停） */
    @Volatile var autoStopSec = 90
}

/** 服务 → UI 的单向广播（主线程） */
object Hub {
    private val listeners = CopyOnWriteArrayList<(Frame) -> Unit>()
    private val main = Handler(Looper.getMainLooper())

    fun add(l: (Frame) -> Unit) = listeners.add(l)
    fun remove(l: (Frame) -> Unit) = listeners.remove(l)

    fun publish(f: Frame) {
        main.post { for (l in listeners) runCatching { l.invoke(f) } }
    }
}
