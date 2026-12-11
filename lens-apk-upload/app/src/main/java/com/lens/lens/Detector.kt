package com.lens.lens

import android.graphics.Bitmap
import android.graphics.RectF
import android.os.SystemClock
import kotlin.math.abs
import kotlin.math.max

/**
 * 纯 Kotlin 经典 CV 检测器 —— 不依赖 OpenCV、不依赖 NDK、没有模型文件。
 *
 * 管线：
 *   缩放到 detWidth → 灰度 → 3x3 盒式模糊 → 帧差 → 阈值
 *   → 膨胀(2)/腐蚀(1) → 连通域 → 面积/宽高比/填充率/边缘密度过滤
 *   → IOU 跟踪确认 → 归一化输出
 *
 * 已知限制：**只对"动"的目标有效**。站着不动的敌人帧差抓不到（这是算法本身的物理上限）。
 */
class Detector {

    private var prev: IntArray? = null
    private var prevW = 0
    private var prevH = 0
    private val tracker = Tracker()

    private var lastTs = 0L
    private var fpsEma = 0f
    private var costMs = 0

    val fps: Float get() = fpsEma
    val lastCost: Int get() = costMs

    fun detect(src: Bitmap): Pair<Bitmap?, List<Box>> {
        val t0 = SystemClock.elapsedRealtime()

        val dw = Cfg.detWidth.coerceIn(240, 720)
        val dh = max(2, src.height * dw / src.width)
        val small = Bitmap.createScaledBitmap(src, dw, dh, true)

        val px = IntArray(dw * dh)
        small.getPixels(px, 0, dw, 0, 0, dw, dh)

        val gray = IntArray(dw * dh)
        for (i in px.indices) {
            val c = px[i]
            gray[i] = ((((c shr 16) and 0xFF) * 77 +
                        ((c shr 8) and 0xFF) * 151 +
                        (c and 0xFF) * 28) shr 8)
        }
        val blur = blur3(gray, dw, dh)

        val mask = BooleanArray(dw * dh)
        val p = prev
        if (p != null && prevW == dw && prevH == dh) {
            val thr = Cfg.motionThr
            for (i in mask.indices) mask[i] = abs(blur[i] - p[i]) > thr
        }
        prev = blur
        prevW = dw
        prevH = dh

        val mask2 = erode(dilate(mask, dw, dh, 2), dw, dh, 1)

        val scale2 = (dw / 480f) * (dw / 480f)
        val minArea = max(40, (90 * scale2).toInt())
        val maxArea = (dw * dh * 0.35f).toInt()

        val dets = ArrayList<RectF>(16)
        for (r in components(mask2, dw, dh)) {
            val bw = r[2]
            val bh = r[3]
            if (bw < 5 || bh < 8) continue
            val area = bw * bh
            if (area < minArea || area > maxArea) continue
            val aspect = bh.toFloat() / bw
            if (aspect < Cfg.minAspect || aspect > Cfg.maxAspect) continue
            if (r[4].toFloat() / area < 0.18f) continue
            if (edgeDensity(blur, dw, dh, r[0], r[1], bw, bh) < 6f) continue
            dets.add(RectF(r[0].toFloat(), r[1].toFloat(), bw.toFloat(), bh.toFloat()))
        }

        val boxes = tracker.update(dets, dw, dh)

        val thumbW = 220
        val thumbH = max(2, dh * thumbW / dw)
        val thumb = Bitmap.createScaledBitmap(small, thumbW, thumbH, true)
        small.recycle()

        val now = SystemClock.elapsedRealtime()
        if (lastTs != 0L) {
            val inst = 1000f / (now - lastTs).coerceAtLeast(1)
            fpsEma = if (fpsEma == 0f) inst else fpsEma * 0.85f + inst * 0.15f
        }
        lastTs = now
        costMs = (now - t0).toInt()
        return thumb to boxes
    }

    // ───────── 基础算子 ─────────

    private fun blur3(src: IntArray, w: Int, h: Int): IntArray {
        val tmp = IntArray(w * h)
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val xm = if (x > 0) x - 1 else 0
                val xp = if (x < w - 1) x + 1 else w - 1
                tmp[row + x] = (src[row + xm] + src[row + x] + src[row + xp]) / 3
            }
        }
        val out = IntArray(w * h)
        for (y in 0 until h) {
            val ym = if (y > 0) y - 1 else 0
            val yp = if (y < h - 1) y + 1 else h - 1
            for (x in 0 until w) {
                out[y * w + x] = (tmp[ym * w + x] + tmp[y * w + x] + tmp[yp * w + x]) / 3
            }
        }
        return out
    }

    private fun dilate(m: BooleanArray, w: Int, h: Int, r: Int): BooleanArray {
        val tmp = BooleanArray(w * h)
        val out = BooleanArray(w * h)
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                var v = false
                var k = -r
                while (k <= r) {
                    val xx = x + k
                    if (xx in 0 until w && m[row + xx]) { v = true; break }
                    k++
                }
                tmp[row + x] = v
            }
        }
        for (y in 0 until h) {
            for (x in 0 until w) {
                var v = false
                var k = -r
                while (k <= r) {
                    val yy = y + k
                    if (yy in 0 until h && tmp[yy * w + x]) { v = true; break }
                    k++
                }
                out[y * w + x] = v
            }
        }
        return out
    }

    private fun erode(m: BooleanArray, w: Int, h: Int, r: Int): BooleanArray {
        val inv = BooleanArray(m.size)
        for (i in m.indices) inv[i] = !m[i]
        val d = dilate(inv, w, h, r)
        val out = BooleanArray(d.size)
        for (i in d.indices) out[i] = !d[i]
        return out
    }

    /** 连通域：BFS，返回 [x, y, w, h, area] */
    private fun components(m: BooleanArray, w: Int, h: Int): List<IntArray> {
        val seen = BooleanArray(m.size)
        val stack = IntArray(m.size)
        val out = ArrayList<IntArray>(8)

        for (start in m.indices) {
            if (!m[start] || seen[start]) continue
            var sp = 0
            stack[sp++] = start
            seen[start] = true
            var minX = start % w; var maxX = minX
            var minY = start / w; var maxY = minY
            var area = 0

            while (sp > 0) {
                val p = stack[--sp]
                area++
                val x = p % w
                val y = p / w
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
                if (x > 0) { val q = p - 1; if (m[q] && !seen[q]) { seen[q] = true; stack[sp++] = q } }
                if (x < w - 1) { val q = p + 1; if (m[q] && !seen[q]) { seen[q] = true; stack[sp++] = q } }
                if (y > 0) { val q = p - w; if (m[q] && !seen[q]) { seen[q] = true; stack[sp++] = q } }
                if (y < h - 1) { val q = p + w; if (m[q] && !seen[q]) { seen[q] = true; stack[sp++] = q } }
            }
            out.add(intArrayOf(minX, minY, maxX - minX + 1, maxY - minY + 1, area))
        }
        return out
    }

    private fun edgeDensity(g: IntArray, w: Int, h: Int, x0: Int, y0: Int, bw: Int, bh: Int): Float {
        var sum = 0L
        var n = 0
        var y = y0 + 1
        val yEnd = minOf(y0 + bh - 1, h - 1)
        while (y < yEnd) {
            var x = x0 + 1
            val xEnd = minOf(x0 + bw - 1, w - 1)
            while (x < xEnd) {
                val i = y * w + x
                sum += abs(g[i + 1] - g[i - 1]) + abs(g[i + w] - g[i - w])
                n++
                x += 2
            }
            y += 2
        }
        return if (n == 0) 0f else sum.toFloat() / n
    }
}
