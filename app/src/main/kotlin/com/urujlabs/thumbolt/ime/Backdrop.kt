package com.urujlabs.thumbolt.ime

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import com.urujlabs.thumbolt.look.Colors
import com.urujlabs.thumbolt.look.Look
import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** One soft round light, drawn once and then stretched and colored wherever light is needed. */
object Glow {
    private val sprite: Bitmap by lazy {
        val n = 128; val b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = RadialGradient(n / 2f, n / 2f, n / 2f, intArrayOf(-1, 0x9EFFFFFF.toInt(), 0x38FFFFFF, 0x0CFFFFFF, 0x00FFFFFF), floatArrayOf(0f, 0.25f, 0.55f, 0.8f, 1f), Shader.TileMode.CLAMP)
        Canvas(b).drawCircle(n / 2f, n / 2f, n / 2f, p); b
    }
    /** One set of tools per thread, because theme pictures are painted off to the side while someone types. */
    private class Pen { val filters = HashMap<Int, PorterDuffColorFilter>(); val r = RectF(); val p = Paint(Paint.FILTER_BITMAP_FLAG); val add = PorterDuffXfermode(PorterDuff.Mode.ADD) }
    private val pens = object : ThreadLocal<Pen>() { override fun initialValue() = Pen() }
    /** [plus] adds light, which suits dark boards; on light ones the color is laid over instead. */
    fun draw(c: Canvas, x: Float, y: Float, rx: Float, ry: Float, color: Int, alpha: Float, plus: Boolean) {
        val a = (alpha.coerceIn(0f, 1f) * 255).toInt(); if (a <= 1) return
        val pen = pens.get()!!; val filters = pen.filters; val p = pen.p; val r = pen.r
        if (filters.size > 80) filters.clear()
        p.colorFilter = filters.getOrPut(color or (0xFF shl 24)) { PorterDuffColorFilter(color or (0xFF shl 24), PorterDuff.Mode.SRC_IN) }
        p.alpha = a; p.xfermode = if (plus) pen.add else null
        r.set(x - rx, y - ry, x + rx, y + ry); c.drawBitmap(sprite, null, r, p)
    }
}

/**
 * What is drawn behind the keys. The still part is painted once into a picture. The moving part is only
 * drawn while [phase] is being pushed forward by typing, so a resting board costs nothing.
 */
class Backdrop {
    private var still: Bitmap? = null
    private var look: Look? = null
    private var w = 0; private var h = 0; private var d = 1f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val path = Path()
    private var photo: Bitmap? = null
    private class Track(val x: FloatArray, val y: FloatArray, val len: Float)
    private val tracks = ArrayList<Track>()
    private var pts = FloatArray(0)

    /** What the picture looks like along its bottom edge, on average. */
    fun low(): Int? { val b = still ?: return null; var r = 0; var g = 0; var u = 0; val y = b.height - 2; if (y < 0) return null; for (i in 0 until 12) { val c = b.getPixel((b.width - 1) * i / 11, y); r += c shr 16 and 255; g += c shr 8 and 255; u += c and 255 }; return 0xFF000000.toInt() or (r / 12 shl 16) or (g / 12 shl 8) or u / 12 }

    fun setup(l: Look, width: Int, height: Int, density: Float, picture: Bitmap?) {
        if (l === look && width == w && height == h && photo === picture && still != null) return
        look = l; w = width.coerceAtLeast(1); h = height.coerceAtLeast(1); d = density; photo = picture
        still = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { paintStill(Canvas(it), l) }
    }
    fun release() { still = null; look = null; photo = null }

    /** True when this look has something behind the keys that moves with typing. */
    fun moves(l: Look) = l.f("bgLive") > 0f && l.s("bgKind") in setOf("aurora", "glow", "grid", "stars", "waves", "circuit", "bubbles", "rays", "lines", "fade")

    fun draw(c: Canvas, phase: Float, energy: Float) {
        val l = look ?: return; val b = still ?: return
        c.drawBitmap(b, 0f, 0f, null)
        val f = l.f("bgForce"); val plus = l.dark; val e = energy * l.f("bgLive")
        when (l.s("bgKind")) {
            "aurora" -> aurora(c, l, phase, f, e, plus)
            "glow" -> { val k = 0.30f * f + 0.35f * e; Glow.draw(c, w * (0.22f + 0.1f * sin(phase * 0.7f)), h * 0.25f, w * 0.65f, h * 0.9f, l.c("bg2"), k * 1.6f, plus); Glow.draw(c, w * (0.8f + 0.1f * cos(phase * 0.6f)), h * 0.85f, w * 0.6f, h * 0.8f, l.c("bg3"), k, plus) }
            "fade" -> if (e > 0.01f) Glow.draw(c, w * (0.5f + 0.4f * sin(phase)), h * 0.9f, w * 0.6f, h * 0.6f, l.c("accent"), 0.25f * e, plus)
            "grid" -> grid(c, l, phase, f, e, plus)
            "stars" -> stars(c, l, phase, f, e)
            "waves" -> waves(c, l, phase, f, e, plus)
            "circuit" -> if (e > 0.01f) pulses(c, l, phase, e, plus)
            "bubbles" -> bubbles(c, l, phase, f, e)
            "rays" -> rays(c, l, phase, f, e)
            "lines" -> if (e > 0.01f) { val y = (phase * 0.35f % 1f) * h * 1.3f - h * 0.15f; Glow.draw(c, w / 2f, y, w * 0.9f, h * 0.12f, l.c("accent"), 0.30f * e, plus) }
        }
    }

    private fun aurora(c: Canvas, l: Look, t: Float, f: Float, e: Float, plus: Boolean) {
        val k = 0.42f * f + 0.45f * e
        val cols = intArrayOf(l.c("bg2"), l.c("bg3"), l.c("accent"), l.c("accent2"))
        for (i in 0 until 6) {
            val a = i * 1.047f
            val x = w * (0.5f + 0.52f * sin(t * (0.5f + i * 0.07f) + a * 2.1f)); val y = h * (0.42f + 0.40f * cos(t * (0.41f + i * 0.05f) + a * 1.3f))
            Glow.draw(c, x, y, w * (0.42f + 0.06f * (i % 3)), h * (0.40f + 0.08f * (i % 2)), cols[i % 4], k * (if (i % 4 > 1) 0.32f else 0.95f), plus)
        }
    }

    private fun grid(c: Canvas, l: Look, t: Float, f: Float, e: Float, plus: Boolean) {
        val top = h * 0.30f
        Glow.draw(c, w / 2f, top, w * 0.62f, h * 0.30f, l.c("bg3"), 0.50f * f + 0.4f * e, plus)
        p.style = Paint.Style.STROKE; p.shader = null
        val col = Colors.mix(l.c("bg3"), l.c("accent2"), 0.35f)
        for (i in -9..9) { p.color = Colors.a(col, 0.45f * f); p.strokeWidth = d; c.drawLine(w / 2f + i * w * 0.045f, top, w / 2f + i * w * 0.30f, h.toFloat(), p) }
        val move = t * 0.9f % 1f
        for (i in 0 until 9) { val z = (i + move) / 9f; val y = top + (h - top) * z * z; p.color = Colors.a(col, (0.15f + 0.55f * z) * f); p.strokeWidth = d * (0.6f + z); c.drawLine(0f, y, w.toFloat(), y, p) }
        p.style = Paint.Style.FILL
    }

    private fun stars(c: Canvas, l: Look, t: Float, f: Float, e: Float) {
        p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.shader = null
        val n = pts.size / 4
        for (i in 0 until n) {
            val depth = pts[i * 4 + 2]; val x = ((pts[i * 4] - t * 0.05f * depth) % 1f + 1f) % 1f * w; val y = pts[i * 4 + 1] * h
            val tw = 0.55f + 0.45f * sin(pts[i * 4 + 3] * 6.28f + t * 3f)
            p.color = Colors.a(if (i % 7 == 0) l.c("bg3") else l.c("text"), f * depth * tw * 0.9f); p.strokeWidth = d * (0.7f + 1.5f * depth)
            val streak = e * depth * d * 16f
            if (streak > d) c.drawLine(x, y, x + streak, y, p) else c.drawPoint(x, y, p)
        }
        p.style = Paint.Style.FILL
    }

    private fun waves(c: Canvas, l: Look, t: Float, f: Float, e: Float, plus: Boolean) {
        for (i in 0 until 3) {
            path.rewind(); val base = h * (0.42f + i * 0.2f) - e * h * 0.06f; val amp = h * (0.05f + 0.03f * i) * (1 + e)
            path.moveTo(0f, h.toFloat()); var x = 0f; val step = w / 24f
            path.lineTo(0f, base)
            while (x <= w + step) { path.lineTo(x, base + amp * sin(x / w * 6.2f * (1f + i * 0.35f) + t * (1.1f + i * 0.5f) + i * 1.7f)); x += step }
            path.lineTo(w.toFloat(), h.toFloat()); path.close()
            p.shader = null; p.color = Colors.a(if (i == 2) l.c("bg3") else Colors.mix(l.c("bg2"), l.c("bg3"), i * 0.4f), f * (0.55f - 0.08f * i)); c.drawPath(path, p)
        }
        if (e > 0.01f) Glow.draw(c, w / 2f, h * 1.02f, w * 0.8f, h * 0.55f, l.c("accent"), 0.45f * e, plus)
    }

    private fun bubbles(c: Canvas, l: Look, t: Float, f: Float, e: Float) {
        p.shader = null
        for (i in 0 until pts.size / 4) {
            val s = pts[i * 4 + 2]; val y = ((pts[i * 4 + 1] - t * (0.08f + 0.12f * s)) % 1f + 1f) % 1f * h * 1.2f - h * 0.1f
            val x = pts[i * 4] * w + sin(t * 1.3f + i) * w * 0.02f; val r = d * (5f + 26f * s * s)
            p.style = Paint.Style.FILL; p.color = Colors.a(l.c("bg3"), 0.16f * f + 0.1f * e); c.drawCircle(x, y, r, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = d; p.color = Colors.a(l.c("bg3"), 0.42f * f); c.drawCircle(x, y, r, p)
        }
        p.style = Paint.Style.FILL
    }

    private fun rays(c: Canvas, l: Look, t: Float, f: Float, e: Float) {
        val cx = w * 0.5f; val cy = h * 1.15f; val len = w * 1.3f; p.shader = null; p.style = Paint.Style.FILL
        for (i in 0 until 12) {
            val a = -PI.toFloat() + (i + 0.5f * sin(t * 0.4f + i)) * PI.toFloat() / 11f; val hw = 0.045f + 0.02f * (i % 3)
            path.rewind(); path.moveTo(cx, cy); path.lineTo(cx + len * cos(a - hw), cy + len * sin(a - hw)); path.lineTo(cx + len * cos(a + hw), cy + len * sin(a + hw)); path.close()
            p.color = Colors.a(if (i % 2 == 0) l.c("bg2") else l.c("bg3"), f * 0.34f + e * 0.22f); c.drawPath(path, p)
        }
    }

    private fun pulses(c: Canvas, l: Look, t: Float, e: Float, plus: Boolean) {
        for ((i, tr) in tracks.withIndex()) {
            if (i % 2 == 1) continue
            var s = ((t * 0.5f + i * 0.37f) % 1f) * tr.len
            for (k in 1 until tr.x.size) {
                val dx = tr.x[k] - tr.x[k - 1]; val dy = tr.y[k] - tr.y[k - 1]; val n = kotlin.math.hypot(dx, dy)
                if (s <= n) { Glow.draw(c, tr.x[k - 1] + dx * s / n, tr.y[k - 1] + dy * s / n, d * 12, d * 12, l.c("accent"), 0.9f * e, plus); break }
                s -= n
            }
        }
    }

    private fun paintStill(c: Canvas, l: Look) {
        val b1 = l.c("bg1"); val b2 = l.c("bg2"); val b3 = l.c("bg3"); val f = l.f("bgForce"); val r = Random(7)
        c.drawColor(b1 or (0xFF shl 24)); p.shader = null; p.style = Paint.Style.FILL; p.maskFilter = null; tracks.clear(); pts = FloatArray(0)
        fun fade(a: Int, b: Int) { p.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), a, b, Shader.TileMode.CLAMP); c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p); p.shader = null }
        fun scatter(n: Int) { pts = FloatArray(n * 4) { r.nextFloat() } }
        when (l.s("bgKind")) {
            "fade" -> fade(Colors.mix(b1, b2, f), b1)
            "aurora", "rays", "waves" -> fade(b1, Colors.mix(b1, b2, 0.35f * f))
            "grid" -> fade(Colors.mix(b1, b2, f), b1)
            "stars" -> { fade(b1, Colors.mix(b1, b2, f)); scatter(90) }
            "bubbles" -> { fade(Colors.mix(b1, b2, f * 0.4f), Colors.mix(b1, b2, f)); scatter(16) }
            "dots" -> { fade(b1, Colors.mix(b1, b2, f)); p.color = Colors.a(b3, 0.35f * f); val s = d * 12; var y = s / 2; var o = 0; while (y < h) { var x = if (o++ % 2 == 0) s / 2 else s; while (x < w) { c.drawCircle(x, y, d * 1.4f, p); x += s }; y += s } }
            "lines" -> { fade(Colors.mix(b1, b2, f), b1); p.color = Colors.a(b3, 0.30f * f); var y = 0f; while (y < h) { c.drawRect(0f, y, w.toFloat(), y + d * 0.8f, p); y += d * 3 } }
            "carbon" -> { val s = d * 5; var y = 0f; var j = 0; while (y < h) { var x = 0f; var i = 0; while (x < w) { val on = (i + j) % 2 == 0; p.color = Colors.mix(b1, if (on) b2 else 0xFF000000.toInt(), f * (if (on) 0.9f else 0.35f)); c.drawRect(x, y, x + s, y + s, p); if (on) { p.color = Colors.a(-1, 0.03f * f); c.drawRect(x, y, x + s, y + s / 2, p) }; x += s; i++ }; y += s; j++ } }
            "paper" -> { fade(b1, Colors.mix(b1, b2, f * 0.6f)); repeat(w * h / 260) { p.color = Colors.a(if (r.nextBoolean()) 0xFF000000.toInt() else -1, 0.055f * f * r.nextFloat()); val x = r.nextFloat() * w; val y = r.nextFloat() * h; c.drawRect(x, y, x + d * (0.5f + r.nextFloat() * 3), y + d * 0.6f, p) } }
            "hills" -> {
                fade(b1, Colors.mix(b1, b2, f)); p.color = Colors.a(b3, 0.85f * f); p.alpha = (110 * f).toInt(); c.drawCircle(w * 0.76f, h * 0.30f, h * 0.21f, p)
                Glow.draw(c, w * 0.76f, h * 0.30f, h * 0.6f, h * 0.6f, b3, 0.45f * f, l.dark)
                for (i in 0 until 4) { path.rewind(); path.moveTo(0f, h.toFloat()); val base = h * (0.34f + i * 0.17f); var x = 0f; val o = r.nextFloat() * 6; while (x <= w + 20) { path.lineTo(x, base + h * 0.07f * sin(x / w * (4f + i) + o) + h * 0.03f * sin(x / w * 11f + o * 2)); x += w / 40f }; path.lineTo(w.toFloat(), h.toFloat()); path.close(); p.color = Colors.mix(b2, b1, 0.12f + i * 0.24f); p.alpha = (255 * (0.5f + 0.5f * f)).toInt(); c.drawPath(path, p) }
            }
            "circuit" -> {
                fade(Colors.mix(b1, b2, f), b1); val g = d * 14; p.style = Paint.Style.STROKE; p.strokeWidth = d * 1.3f; p.strokeJoin = Paint.Join.ROUND
                repeat(26) {
                    var x = (r.nextInt((w / g).toInt() + 1)) * g; var y = r.nextInt((h / g).toInt() + 1) * g; val xs = arrayListOf(x); val ys = arrayListOf(y); var dir = r.nextInt(4) * 2
                    repeat(3 + r.nextInt(3)) { val n = 2 + r.nextInt(6); val vx = intArrayOf(1, 1, 0, -1, -1, -1, 0, 1)[dir]; val vy = intArrayOf(0, 1, 1, 1, 0, -1, -1, -1)[dir]; x += vx * n * g; y += vy * n * g; xs += x; ys += y; dir = (dir + if (r.nextBoolean()) 1 else 7) % 8 }
                    path.rewind(); path.moveTo(xs[0], ys[0]); var len = 0f; for (k in 1 until xs.size) { path.lineTo(xs[k], ys[k]); len += kotlin.math.hypot(xs[k] - xs[k - 1], ys[k] - ys[k - 1]) }
                    p.color = Colors.a(b3, 0.34f * f); c.drawPath(path, p); p.style = Paint.Style.FILL; p.color = Colors.a(b3, 0.6f * f); c.drawCircle(xs[0], ys[0], d * 2.6f, p); c.drawCircle(xs.last(), ys.last(), d * 2.6f, p); p.style = Paint.Style.STROKE
                    tracks += Track(xs.toFloatArray(), ys.toFloatArray(), len)
                }
                p.style = Paint.Style.FILL
            }
            "photo" -> photo?.let { b ->
                val s = maxOf(w.toFloat() / b.width, h.toFloat() / b.height); val sw = (w / s).toInt(); val sh = (h / s).toInt(); val sx = (b.width - sw) / 2; val sy = (b.height - sh) / 2
                p.isFilterBitmap = true; c.drawBitmap(b, Rect(sx, sy, sx + sw, sy + sh), Rect(0, 0, w, h), p); c.drawColor(Colors.a(b1, l.f("photoDim")))
            } ?: fade(Colors.mix(b1, b2, f), b1)
        }
    }
}
