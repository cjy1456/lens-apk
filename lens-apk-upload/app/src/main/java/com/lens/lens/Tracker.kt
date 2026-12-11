package com.lens.lens

import android.graphics.RectF
import kotlin.math.max
import kotlin.math.min

/** 纯几何跟踪：IOU 关联 + 连续帧确认 + 距离估算 */
class Track(var box: RectF) {
    var hits = 1
    var miss = 0
    var confirmed = false
}

class Tracker(
    private val iouThr: Float = 0.25f,
    private val maxMiss: Int = 3,
    private val confirmHits: Int = 2
) {
    private val tracks = ArrayList<Track>(32)

    companion object {
        /** dist ≈ K / 归一化框高。按自己 FOV 校准（默认 2.6） */
        const val K = 2.6f
    }

    private fun iou(a: RectF, b: RectF): Float {
        val l = max(a.left, b.left)
        val t = max(a.top, b.top)
        val r = min(a.right, b.right)
        val btm = min(a.bottom, b.bottom)
        val iw = r - l
        val ih = btm - t
        if (iw <= 0f || ih <= 0f) return 0f
        val inter = iw * ih
        val uni = a.width() * a.height() + b.width() * b.height() - inter
        return if (uni <= 0f) 0f else inter / uni
    }

    fun update(dets: List<RectF>, frameW: Int, frameH: Int): List<Box> {
        val used = BooleanArray(dets.size)
        for (t in tracks) {
            var best = -1
            var bestV = iouThr
            for (i in dets.indices) {
                if (used[i]) continue
                val v = iou(t.box, dets[i])
                if (v > bestV) { bestV = v; best = i }
            }
            if (best >= 0) {
                used[best] = true
                t.box = dets[best]
                t.hits++
                t.miss = 0
            } else {
                t.miss++
            }
        }
        tracks.removeAll { it.miss > maxMiss }
        for (i in dets.indices) if (!used[i]) tracks.add(Track(dets[i]))
        for (t in tracks) if (t.hits >= confirmHits) t.confirmed = true

        val fw = frameW.toFloat().coerceAtLeast(1f)
        val fh = frameH.toFloat().coerceAtLeast(1f)
        return tracks.filter { it.confirmed }.map { t ->
            val nw = t.box.width() / fw
            val nh = t.box.height() / fh
            Box(
                x = t.box.left / fw,
                y = t.box.top / fh,
                w = nw,
                h = nh,
                score = t.hits.toFloat(),
                dist = (K / nh.coerceAtLeast(0.01f)).coerceIn(1f, 500f)
            )
        }
    }
}
