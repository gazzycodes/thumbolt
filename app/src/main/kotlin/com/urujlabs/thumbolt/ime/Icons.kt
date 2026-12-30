package com.urujlabs.thumbolt.ime

import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** Draws the outline icons at any size and color, without image files. */
object Icons {
    private val cache = java.util.concurrent.ConcurrentHashMap<String, Path>()
    fun path(name: String): Path = cache.getOrPut(name) { parse(IconData.PATHS[name] ?: error("no icon $name")) }

    private class Pen { val m = Matrix(); val tmp = Path() }
    private val pens = object : ThreadLocal<Pen>() { override fun initialValue() = Pen() }
    fun draw(c: Canvas, name: String, cx: Float, cy: Float, size: Float, p: Paint, stroke: Float = 2f) {
        val s = size / 24f; val pen = pens.get()!!; val m = pen.m; val tmp = pen.tmp
        m.setScale(s, s); m.postTranslate(cx - size / 2, cy - size / 2)
        tmp.rewind(); path(name).transform(m, tmp)
        val st = p.style; val sw = p.strokeWidth
        p.style = Paint.Style.STROKE; p.strokeWidth = stroke * s; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
        c.drawPath(tmp, p)
        p.style = st; p.strokeWidth = sw
    }

    /** Reads SVG path text: every command Lucide uses, curves and arcs included. */
    fun parse(d: String): Path {
        val out = Path(); var i = 0
        fun skip() { while (i < d.length && (d[i] == ' ' || d[i] == ',' || d[i] == '\n')) i++ }
        fun more(): Boolean { skip(); return i < d.length && (d[i].isDigit() || d[i] == '-' || d[i] == '.' || d[i] == '+') }
        fun num(): Float {
            skip(); val s = i
            if (i < d.length && (d[i] == '-' || d[i] == '+')) i++
            var dot = false
            while (i < d.length && (d[i].isDigit() || (d[i] == '.' && !dot) || d[i] == 'e' || (d[i] == '-' && d[i - 1] == 'e'))) { if (d[i] == '.') dot = true; i++ }
            return d.substring(s, i).toFloat()
        }
        fun flag(): Boolean { skip(); return d[i++] == '1' }
        var x = 0f; var y = 0f; var sx = 0f; var sy = 0f; var px = 0f; var py = 0f; var cmd = 'M'; var last = ' '
        while (true) {
            skip(); if (i >= d.length) break
            // A bar starts the next shape of the same icon from the corner of the sheet again.
            if (d[i] == '|') { i++; x = 0f; y = 0f; last = ' '; continue }
            if (d[i].isLetter()) cmd = d[i++] else if (cmd == 'M') cmd = 'L' else if (cmd == 'm') cmd = 'l'
            val r = cmd.isLowerCase(); val ox = if (r) x else 0f; val oy = if (r) y else 0f
            when (cmd.uppercaseChar()) {
                'M' -> { x = ox + num(); y = oy + num(); sx = x; sy = y; out.moveTo(x, y) }
                'L' -> { x = ox + num(); y = oy + num(); out.lineTo(x, y) }
                'H' -> { x = ox + num(); out.lineTo(x, y) }
                'V' -> { y = oy + num(); out.lineTo(x, y) }
                'C' -> { val a = ox + num(); val b = oy + num(); px = ox + num(); py = oy + num(); x = ox + num(); y = oy + num(); out.cubicTo(a, b, px, py, x, y) }
                'S' -> { val a = if (last in "CS") 2 * x - px else x; val b = if (last in "CS") 2 * y - py else y; px = ox + num(); py = oy + num(); x = ox + num(); y = oy + num(); out.cubicTo(a, b, px, py, x, y) }
                'Q' -> { px = ox + num(); py = oy + num(); x = ox + num(); y = oy + num(); out.quadTo(px, py, x, y) }
                'T' -> { px = if (last in "QT") 2 * x - px else x; py = if (last in "QT") 2 * y - py else y; x = ox + num(); y = oy + num(); out.quadTo(px, py, x, y) }
                'A' -> { val rx = num(); val ry = num(); val rot = num(); val large = flag(); val sweep = flag(); val nx = ox + num(); val ny = oy + num(); arc(out, x, y, nx, ny, rx, ry, rot, large, sweep); x = nx; y = ny }
                'Z' -> { out.close(); x = sx; y = sy }
            }
            last = cmd.uppercaseChar()
            if (last == 'Z' && more()) cmd = 'L'
        }
        return out
    }

    private fun arc(p: Path, x0: Float, y0: Float, x1: Float, y1: Float, rx0: Float, ry0: Float, deg: Float, large: Boolean, sweep: Boolean) {
        var rx = abs(rx0).toDouble(); var ry = abs(ry0).toDouble()
        if (rx == 0.0 || ry == 0.0) { p.lineTo(x1, y1); return }
        val phi = deg * PI / 180; val cp = cos(phi); val sp = sin(phi)
        val dx = (x0 - x1) / 2.0; val dy = (y0 - y1) / 2.0
        val a = cp * dx + sp * dy; val b = -sp * dx + cp * dy
        val l = a * a / (rx * rx) + b * b / (ry * ry); if (l > 1) { rx *= sqrt(l); ry *= sqrt(l) }
        val q = ((rx * rx * ry * ry - rx * rx * b * b - ry * ry * a * a) / (rx * rx * b * b + ry * ry * a * a)).coerceAtLeast(0.0)
        val k = (if (large != sweep) 1 else -1) * sqrt(q)
        val cxp = k * rx * b / ry; val cyp = -k * ry * a / rx
        val cx = cp * cxp - sp * cyp + (x0 + x1) / 2.0; val cy = sp * cxp + cp * cyp + (y0 + y1) / 2.0
        fun ang(ux: Double, uy: Double, vx: Double, vy: Double): Double { val c = ((ux * vx + uy * vy) / sqrt((ux * ux + uy * uy) * (vx * vx + vy * vy))).coerceIn(-1.0, 1.0); return (if (ux * vy - uy * vx < 0) -1 else 1) * acos(c) }
        val t1 = ang(1.0, 0.0, (a - cxp) / rx, (b - cyp) / ry)
        var dt = ang((a - cxp) / rx, (b - cyp) / ry, (-a - cxp) / rx, (-b - cyp) / ry)
        if (!sweep && dt > 0) dt -= 2 * PI else if (sweep && dt < 0) dt += 2 * PI
        val n = ceil(abs(dt) / (PI / 2)).toInt().coerceAtLeast(1); val step = dt / n; val h = 4.0 / 3 * tan(step / 4)
        var t = t1
        repeat(n) {
            val c1 = cos(t); val s1 = sin(t); val c2 = cos(t + step); val s2 = sin(t + step)
            fun fx(u: Double, v: Double) = (cp * rx * u - sp * ry * v + cx).toFloat()
            fun fy(u: Double, v: Double) = (sp * rx * u + cp * ry * v + cy).toFloat()
            p.cubicTo(fx(c1 - h * s1, s1 + h * c1), fy(c1 - h * s1, s1 + h * c1), fx(c2 + h * s2, s2 - h * c2), fy(c2 + h * s2, s2 - h * c2), fx(c2, s2), fy(c2, s2))
            t += step
        }
    }
}
