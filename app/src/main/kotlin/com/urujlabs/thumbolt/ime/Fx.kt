package com.urujlabs.thumbolt.ime

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import com.urujlabs.thumbolt.look.Colors
import com.urujlabs.thumbolt.look.Look
import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Light, rings, trails and sparks. Everything lives in fixed-size pools made once, so typing fast never makes
 * garbage, and [alive] turns false as soon as the last spark is gone: then nothing is drawn at all.
 */
class Fx {
    private class Dot { var on = false; var x = 0f; var y = 0f; var vx = 0f; var vy = 0f; var t0 = 0L; var life = 1f; var size = 1f; var col = 0; var spin = 0f }
    private class Ring { var on = false; var x = 0f; var y = 0f; var t0 = 0L; var col = 0 }
    private class Seg { var on = false; var x0 = 0f; var y0 = 0f; var x1 = 0f; var y1 = 0f; var t0 = 0L; var c0 = 0; var c1 = 0 }
    private class Fly { var on = false; var x = 0f; var y = 0f; var t0 = 0L; var s = ""; var col = 0 }
    private class Spot { var on = false; var x = 0f; var y = 0f; var t0 = 0L; var col = 0; var held = false; var id = -1 }

    private val dots = Array(140) { Dot() }; private val rings = Array(8) { Ring() }; private val segs = Array(12) { Seg() }; private val flies = Array(10) { Fly() }; private val spots = Array(12) { Spot() }
    private var di = 0; private var ri = 0; private var si = 0; private var fi = 0; private var pi = 0
    private val rnd = Random(3); private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val path = Path(); private val r = RectF()
    private var lx = 0f; private var ly = 0f; private var lt = 0L; private var lc = 0; private var hue = 0f
    var strength = 1f
    /** The line behind a finger that goes from letter to letter. */
    private val lineX = FloatArray(64); private val lineY = FloatArray(64); private val lineT = LongArray(64); private val lineC = IntArray(64); private var lineN = 0; private var lineOn = false
    fun follow(l: Look, x: Float, y: Float, w: Float, now: Long, d: Float) {
        if (!lineOn) { lineOn = true; lineN = 0 }; if (lineN > 0) { val i = (lineN - 1) and 63; val dx = x - lineX[i]; val dy = y - lineY[i]; if (dx * dx + dy * dy < 9 * d * d) return }
        val i = lineN++ and 63; lineX[i] = x; lineY[i] = y; lineT[i] = now; lineC[i] = Colors.mix(l.c("accent"), l.c("accent2"), (x / w).coerceIn(0f, 1f))
        if (strength > 0f && l.f("sparks") > 0f && lineN % 3 == 0) dots[di++ % dots.size].let { o -> val a = rnd.nextFloat() * 6.28f; o.on = true; o.x = x; o.y = y; o.t0 = now; o.spin = a; o.col = lineC[i]; o.size = d * (1.2f + rnd.nextFloat() * 1.6f); o.life = 0.35f + rnd.nextFloat() * 0.25f; o.vx = cos(a) * d * 40; o.vy = sin(a) * d * 40 }
    }
    fun ended(now: Long) { lineOn = false }
    private fun lined(now: Long) = lineN > 0 && now - lineT[(lineN - 1) and 63] < LINE
    private fun drawLine(c: Canvas, l: Look, now: Long, d: Float) {
        if (!lined(now)) { if (!lineOn) lineN = 0; return }; p.shader = null; p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND
        val from = maxOf(1, lineN - 63); for (pass in 0..1) for (n in from until lineN) { val i = n and 63; val j = (n - 1) and 63; val k = 1f - (now - lineT[i]) / LINE.toFloat(); if (k <= 0f) continue; p.color = if (pass == 0) Colors.a(lineC[i], k * 0.28f) else Colors.a(if (l.dark) Colors.mix(lineC[i], -1, 0.55f) else lineC[i], 0.35f + k * 0.6f); p.strokeWidth = d * (if (pass == 0) 4f + 13f * k else 1.2f + 4.2f * k); c.drawLine(lineX[j], lineY[j], lineX[i], lineY[i], p) }
    }

    fun clear() { for (x in dots) x.on = false; for (x in rings) x.on = false; for (x in segs) x.on = false; for (x in flies) x.on = false; for (x in spots) x.on = false; lineN = 0; lineOn = false }

    /** The color of light for a touch: by accent, by place, by speed or round the rainbow. */
    fun color(l: Look, x: Float, w: Float, energy: Float): Int = when (l.s("fxColor")) {
        "one" -> l.c("accent")
        "rainbow" -> { hue = (hue + 23f) % 360f; if (l.dark) Colors.hsv(hue, 0.62f, 1f) else Colors.hsv(hue, 0.8f, 0.85f) }
        "speed" -> if (energy < 0.5f) Colors.mix(0xFF4FA3FF.toInt(), l.c("accent"), energy * 2) else Colors.mix(l.c("accent"), l.c("accent2"), energy * 2 - 1)
        "place" -> Colors.hsv(x / w * 300f, if (l.dark) 0.6f else 0.8f, if (l.dark) 1f else 0.8f)
        else -> Colors.mix(l.c("accent"), l.c("accent2"), x / w)
    }

    fun hit(l: Look, x: Float, y: Float, w: Float, now: Long, energy: Float, d: Float, letter: String?, id: Int): Int {
        val col = color(l, x, w, energy)
        if (strength <= 0f) return col
        if (l.f("glow") > 0f) spots[pi++ % spots.size].let { it.on = true; it.x = x; it.y = y; it.t0 = now; it.col = col; it.held = true; it.id = id }
        if (l.f("ripple") > 0f || l.f("wave") > 0f) rings[ri++ % rings.size].let { it.on = true; it.x = x; it.y = y; it.t0 = now; it.col = col }
        if (l.f("trail") > 0f && now - lt < 700 && lt > 0) segs[si++ % segs.size].let { it.on = true; it.x0 = lx; it.y0 = ly; it.x1 = x; it.y1 = y; it.t0 = now; it.c0 = lc; it.c1 = col }
        lx = x; ly = y; lt = now; lc = col
        val n = (l.f("sparks") * strength * (6 + 8 * energy)).toInt()
        val kind = l.s("spark")
        repeat(n) {
            val o = dots[di++ % dots.size]; val a = rnd.nextFloat() * 2 * PI.toFloat(); val v = (0.35f + rnd.nextFloat()) * d * 95f
            o.on = true; o.x = x; o.y = y; o.t0 = now; o.spin = rnd.nextFloat() * 6.28f; o.col = if (rnd.nextInt(4) == 0) Colors.mix(col, l.c("accent2"), 0.6f) else col
            o.size = d * (1.4f + rnd.nextFloat() * 2.6f); o.life = 0.38f + rnd.nextFloat() * 0.35f
            when (kind) {
                "petals", "snow" -> { o.vx = cos(a) * v * 0.45f; o.vy = -kotlin.math.abs(sin(a)) * v * 0.55f; o.size *= 1.7f; o.life = 0.8f + rnd.nextFloat() * 0.6f }
                "bubbles" -> { o.vx = cos(a) * v * 0.3f; o.vy = -v * 0.8f; o.size *= 1.7f; o.life = 0.7f + rnd.nextFloat() * 0.5f }
                "embers" -> { o.vx = cos(a) * v * 0.5f; o.vy = -v * 0.9f; o.life = 0.5f + rnd.nextFloat() * 0.5f }
                "drops" -> { o.vx = cos(a) * v * 0.55f; o.vy = sin(a) * v * 0.55f; o.life = 0.7f }
                else -> { o.vx = cos(a) * v; o.vy = sin(a) * v }
            }
        }
        if (l.f("letters") > 0f && letter != null) flies[fi++ % flies.size].let { it.on = true; it.x = x; it.y = y - d * 26; it.t0 = now; it.s = letter; it.col = col }
        return col
    }
    fun lift(id: Int, now: Long) { for (s in spots) if (s.on && s.held && s.id == id) { s.held = false; s.t0 = now } }
    fun liftAll(now: Long) { for (s in spots) if (s.on && s.held) { s.held = false; s.t0 = now } }

    /** How far a passing ring pushes something at this place, 0 to 1. */
    fun push(x: Float, y: Float, now: Long, d: Float): Float {
        var m = 0f
        for (g in rings) if (g.on) { val a = (now - g.t0) / 420f; if (a >= 1f) continue; val rad = a * d * 190f; val dx = x - g.x; val dy = y - g.y; val q = (sqrt(dx * dx + dy * dy) - rad) / (d * 34f); if (q > -1f && q < 1f) m = maxOf(m, (1 - q * q) * (1 - a)) }
        return m
    }
    val ringing get() = rings.any { it.on }

    /** True while there is still something to draw. A finger held still needs no new frames. */
    fun alive(): Boolean = lineN > 0 || dots.any { it.on } || rings.any { it.on } || segs.any { it.on } || flies.any { it.on } || spots.any { it.on && !it.held }

    fun draw(c: Canvas, l: Look, now: Long, d: Float, face: Typeface) {
        val plus = l.dark; val st = strength
        drawLine(c, l, now, d)
        val fade = 90f + 520f * l.f("fadeMs")
        for (s in spots) if (s.on) {
            val a = if (s.held) 1f else 1f - (now - s.t0) / fade
            if (a <= 0f) { s.on = false; continue }
            val rad = d * (54f + 26f * l.f("glow")); Glow.draw(c, s.x, s.y, rad, rad, s.col, a * a * l.f("glow") * st * (if (plus) 0.85f else 0.55f), plus)
        }
        p.shader = null
        for (g in segs) if (g.on) {
            val a = (now - g.t0) / 340f; if (a >= 1f) { g.on = false; continue }
            val k = (1 - a) * (1 - a) * l.f("trail") * st; p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND
            val mx = (g.x0 + g.x1) / 2 + (g.y1 - g.y0) * 0.12f; val my = (g.y0 + g.y1) / 2 - kotlin.math.abs(g.x1 - g.x0) * 0.12f
            path.rewind(); path.moveTo(g.x0, g.y0); path.quadTo(mx, my, g.x1, g.y1)
            val col = Colors.mix(g.c0, g.c1, 0.5f)
            p.color = Colors.a(col, k * 0.22f); p.strokeWidth = d * 13; c.drawPath(path, p); p.color = Colors.a(col, k * 0.45f); p.strokeWidth = d * 5; c.drawPath(path, p); p.color = Colors.a(if (plus) Colors.mix(col, -1, 0.6f) else col, k); p.strokeWidth = d * 1.6f; c.drawPath(path, p)
        }
        for (g in rings) if (g.on) {
            val a = (now - g.t0) / 420f; if (a >= 1f) { g.on = false; continue }
            if (l.f("ripple") <= 0f) continue
            p.style = Paint.Style.STROKE; val k = (1 - a) * l.f("ripple") * st; p.color = Colors.a(g.col, k * 0.9f); p.strokeWidth = d * (1f + 3.5f * (1 - a)); c.drawCircle(g.x, g.y, d * 12 + a * d * 78, p)
        }
        val kind = l.s("spark")
        for (o in dots) if (o.on) {
            val s = (now - o.t0) / 1000f; val a = s / o.life; if (a >= 1f) { o.on = false; continue }
            val drag = (1 - Math.exp((-3.2f * s).toDouble()).toFloat()) / 3.2f
            val g = when (kind) { "petals", "snow" -> 60f; "bubbles", "embers" -> -30f; "drops" -> 0f; else -> 90f }
            val sway = if (kind == "petals" || kind == "snow" || kind == "bubbles") sin(s * 7 + o.spin) * d * 5 else 0f
            val x = o.x + o.vx * drag + sway; val y = o.y + o.vy * drag + g * d * s * s; val k = (1 - a) * st.coerceAtMost(1f)
            p.style = Paint.Style.FILL; p.color = Colors.a(o.col, if (kind == "drops") 0.55f * k else k)
            when (kind) {
                "squares" -> c.drawRect(x - o.size, y - o.size, x + o.size, y + o.size, p)
                "streaks" -> { p.style = Paint.Style.STROKE; p.strokeWidth = o.size * 0.6f; c.drawLine(x, y, x - o.vx * 0.06f * (1 - a), y - o.vy * 0.06f * (1 - a), p) }
                "stars" -> { val q = o.size * 2.1f * (1 - a * 0.5f); path.rewind(); for (i in 0 until 8) { val an = o.spin + i * PI.toFloat() / 4; val rr = if (i % 2 == 0) q else q * 0.32f; if (i == 0) path.moveTo(x + rr * cos(an), y + rr * sin(an)) else path.lineTo(x + rr * cos(an), y + rr * sin(an)) }; path.close(); c.drawPath(path, p) }
                "petals" -> { c.save(); c.rotate((o.spin + s * 2.4f) * 57f, x, y); r.set(x - o.size * 1.5f, y - o.size * 0.75f, x + o.size * 1.5f, y + o.size * 0.75f); c.drawOval(r, p); c.restore() }
                "bubbles" -> { p.style = Paint.Style.STROKE; p.strokeWidth = d; c.drawCircle(x, y, o.size * (1 + a * 0.6f), p) }
                "drops" -> c.drawCircle(x, y, o.size * (1f + 1.6f * a), p)
                "embers" -> { Glow.draw(c, x, y, o.size * 3.4f, o.size * 3.4f, o.col, k * 0.8f, plus); p.color = Colors.a(Colors.mix(o.col, -1, 0.5f), k); c.drawCircle(x, y, o.size * 0.55f * (1 - a * 0.5f), p) }
                else -> c.drawCircle(x, y, o.size * (1 - a * 0.6f), p)
            }
        }
        if (l.f("letters") > 0f) { t.typeface = face; for (f in flies) if (f.on) { val a = (now - f.t0) / 620f; if (a >= 1f) { f.on = false; continue }; t.color = Colors.a(f.col, (1 - a) * l.f("letters")); t.textSize = d * (22 + 10 * a); c.drawText(f.s, f.x, f.y - d * 46 * a * (2 - a), t) } } else for (f in flies) f.on = false
    }
    companion object { /** How long the line behind a finger stays, in ms. */ private const val LINE = 420L }
}
