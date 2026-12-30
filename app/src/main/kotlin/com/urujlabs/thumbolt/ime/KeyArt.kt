package com.urujlabs.thumbolt.ime

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.urujlabs.thumbolt.core.Act
import com.urujlabs.thumbolt.core.Board
import com.urujlabs.thumbolt.core.Key
import com.urujlabs.thumbolt.core.Layer
import com.urujlabs.thumbolt.core.Shift
import com.urujlabs.thumbolt.look.Colors
import com.urujlabs.thumbolt.look.Look
import kotlin.math.min

/** Paints a whole board of keys once into a picture; single keys are then moved around from that picture. */
class KeyArt {
    class Shape(val key: Key, val box: RectF, val path: Path)
    var shapes: List<Shape> = emptyList(); private set
    private var by: Map<Key, Shape> = emptyMap()
    var picture: Bitmap? = null; private set
    lateinit var look: Look; private set
    private var d = 1f; private var hintsOn = true
    /** Rows with small symbols: every letter there sits a little lower, so they still stand in one line. */
    private var low: Set<Int> = emptySet()
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    private val t = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { textAlign = Paint.Align.CENTER }
    /** What the enter key shows, chosen by the app that is being typed in. */
    var enterIcon = "corner-down-left"; var shift = Shift.OFF; var spaceText = ""

    fun shapeOf(k: Key) = by[k]

    fun build(l: Look, b: Board, density: Float, top: Float, height: Int, sizeScale: Float = 1f, hints: Boolean = true) {
        look = l; d = density; hintsOn = hints; low = if (hints) b.keys.filter { it.hint != null }.map { it.row }.toSet() else emptySet(); this.scale = sizeScale; unit = b.unit; rowH = b.rowHeight
        shapes = b.keys.map { k ->
            val gx = l.f("gapX") * b.unit / 2; val gy = l.f("gapY") * b.rowHeight / 2
            val box = RectF(k.x + gx, top + k.y + gy, k.x + k.w - gx, top + k.y + k.h - gy)
            Shape(k, box, outline(l, box))
        }
        by = shapes.associateBy { it.key }
        t.typeface = face(l)
        val w = b.width.toInt().coerceAtLeast(1)
        val old = picture
        val bmp = if (old != null && old.width == w && old.height == height) old.apply { eraseColor(0) } else Bitmap.createBitmap(w, height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        for (s in shapes) drawKey(c, s)
        picture = bmp
    }
    private var scale = 1f; private var unit = 1f; private var rowH = 1f
    fun release() { picture = null; shapes = emptyList(); by = emptyMap() }

    private fun outline(l: Look, r: RectF): Path {
        val o = Path(); val w = r.width(); val h = r.height(); val m = min(w, h); val rad = l.f("radius") * m * 0.55f
        when (l.s("shape")) {
            "pill" -> o.addRoundRect(r, m / 2, m / 2, Path.Direction.CW)
            "circle" -> if (w < h * 1.25f) o.addCircle(r.centerX(), r.centerY(), m / 2, Path.Direction.CW)
                        else { val q = min(h, unit * 0.92f) / 2; o.addRoundRect(RectF(r.left, r.centerY() - q, r.right, r.centerY() + q), q, q, Path.Direction.CW) }
            "square", "none" -> o.addRect(r, Path.Direction.CW)
            "line" -> o.addRoundRect(RectF(r.left + w * 0.12f, r.bottom - h * 0.07f, r.right - w * 0.12f, r.bottom), h * 0.035f, h * 0.035f, Path.Direction.CW)
            "cut" -> { val k = (rad * 1.3f).coerceAtLeast(m * 0.06f); o.moveTo(r.left + k, r.top); o.lineTo(r.right, r.top); o.lineTo(r.right, r.bottom - k); o.lineTo(r.right - k, r.bottom); o.lineTo(r.left, r.bottom); o.lineTo(r.left, r.top + k); o.close() }
            "hex" -> if (w < h * 1.25f) { val q = h * 0.20f; o.moveTo(r.centerX(), r.top); o.lineTo(r.right, r.top + q); o.lineTo(r.right, r.bottom - q); o.lineTo(r.centerX(), r.bottom); o.lineTo(r.left, r.bottom - q); o.lineTo(r.left, r.top + q); o.close() }
                     else { val q = h * 0.28f; val y0 = r.top + h * 0.06f; val y1 = r.bottom - h * 0.06f; o.moveTo(r.left + q, y0); o.lineTo(r.right - q, y0); o.lineTo(r.right, r.centerY()); o.lineTo(r.right - q, y1); o.lineTo(r.left + q, y1); o.lineTo(r.left, r.centerY()); o.close() }
            "leaf" -> { val big = rad.coerceAtLeast(m * 0.2f) * 1.25f; val s = m * 0.08f; o.addRoundRect(r, floatArrayOf(big, big, s, s, big, big, s, s), Path.Direction.CW) }
            "slant" -> { val k = m * 0.09f; val q = rad * 0.6f; val sk = Path(); sk.addRoundRect(RectF(r.left + k, r.top, r.right - k, r.bottom), q, q, Path.Direction.CW); val mt = android.graphics.Matrix(); mt.setSkew(-2 * k / h, 0f, r.centerX(), r.centerY()); sk.transform(mt, o) }
            "arch" -> { val a = min(w / 2, h * 0.5f); val s = m * 0.1f; o.addRoundRect(r, floatArrayOf(a, a, a, a, s, s, s, s), Path.Direction.CW) }
            else -> o.addRoundRect(r, rad, rad, Path.Direction.CW)
        }
        return o
    }
    fun fillColor(k: Key) = when { k.act == Act.ENTER -> look.c("accent"); k.act == Act.SHIFT && shift != Shift.OFF -> look.c("accent"); k.isChar || k.act == Act.SPACE -> look.c("key"); else -> look.c("act") }
    fun fillAlpha(k: Key): Float = if (k.act == Act.ENTER || k.act == Act.SHIFT && shift != Shift.OFF) (if (look.s("shape") == "none") 0f else 1f) else if (k.isChar || k.act == Act.SPACE) look.f("keyA") else look.f("actA")
    private fun textColor(k: Key): Int { val lit = k.act == Act.ENTER || k.act == Act.SHIFT && shift != Shift.OFF; return if (lit) (if (look.s("shape") in setOf("none", "line")) look.c("accent") else if (look.s("fill") == "outline") look.c("accent") else look.c("onAccent")) else if (k.isChar) look.c("text") else look.c("actText") }

    private fun drawKey(c: Canvas, s: Shape) {
        val l = look; val k = s.key; val col = fillColor(k); val a = fillAlpha(k); val r = s.box; val dep = l.f("depth"); val shape = l.s("shape")
        p.shader = null; p.maskFilter = null; p.style = Paint.Style.FILL
        fun up(x: Int, v: Float) = Colors.mix(x, -1, v)
            fun down(x: Int, v: Float) = Colors.mix(x, 0xFF000000.toInt(), v)
        fun grad(top: Int, bottom: Int) { p.shader = LinearGradient(0f, r.top, 0f, r.bottom, top, bottom, Shader.TileMode.CLAMP) }
        var labelDy = 0f
        if (shape != "none") when (if (shape == "line") "flat" else l.s("fill")) {
            "flat" -> { p.color = Colors.a(col, a); c.drawPath(s.path, p) }
            "fade" -> { grad(Colors.a(up(col, 0.16f), a), Colors.a(down(col, 0.22f), a)); c.drawPath(s.path, p) }
            "glass" -> {
                p.color = Colors.a(col, a); c.drawPath(s.path, p)
                grad(Colors.a(-1, 0.05f + 0.20f * dep), Colors.a(-1, 0.01f)); c.drawPath(s.path, p)
                p.style = Paint.Style.STROKE; p.strokeWidth = d * 1.1f; grad(Colors.a(-1, 0.10f + 0.40f * dep), Colors.a(-1, 0.05f)); c.drawPath(s.path, p); p.style = Paint.Style.FILL
            }
            "outline" -> { p.color = Colors.a(col, if (k.act == Act.ENTER) 0.22f else a * 0.35f); c.drawPath(s.path, p); if (l.f("line") == 0f || k.act == Act.ENTER) { p.style = Paint.Style.STROKE; p.strokeWidth = d * 1.2f; p.color = Colors.a(if (k.act == Act.ENTER) col else l.c("lineC"), 0.9f); c.drawPath(s.path, p); p.style = Paint.Style.FILL } }
            "raised" -> {
                p.color = Colors.a(0xFF000000.toInt(), 0.45f * dep + 0.1f); p.maskFilter = BlurMaskFilter(d * (1.5f + 3f * dep), BlurMaskFilter.Blur.NORMAL); c.save(); c.translate(0f, d * (1f + 2.5f * dep)); c.drawPath(s.path, p); c.restore(); p.maskFilter = null
                grad(Colors.a(up(col, 0.18f * dep), a), Colors.a(down(col, 0.20f * dep), a)); c.drawPath(s.path, p)
                p.style = Paint.Style.STROKE; p.strokeWidth = d; grad(Colors.a(-1, 0.40f * dep), Colors.a(-1, 0f)); c.drawPath(s.path, p); p.style = Paint.Style.FILL
            }
            "cap" -> {
                p.color = down(col, 0.42f); c.drawPath(s.path, p); p.shader = null
                val ix = d * (2f + 2.2f * dep); val top = d * 1.2f; val bot = d * (3f + 5f * dep); val inner = RectF(r.left + ix, r.top + top, r.right - ix, r.bottom - bot); val q = l.f("radius") * min(inner.width(), inner.height()) * 0.6f + d * 2
                grad(up(col, 0.12f), down(col, 0.05f)); c.drawRoundRect(inner, q, q, p); labelDy = -(bot - top) / 2
            }
            "inset" -> {
                p.color = Colors.a(col, a); c.drawPath(s.path, p); c.save(); c.clipPath(s.path); p.style = Paint.Style.STROKE; p.strokeWidth = d * (3f + 3f * dep); p.maskFilter = BlurMaskFilter(d * (2f + 2f * dep), BlurMaskFilter.Blur.NORMAL)
                p.color = Colors.a(0xFF000000.toInt(), 0.16f + 0.30f * dep); c.translate(0f, d * 1.2f); c.drawPath(s.path, p); c.translate(0f, -d * 2.4f); p.color = Colors.a(-1, if (Colors.light(col) > 0.6f) 0.9f else 0.12f); p.strokeWidth = d * 1.4f; p.maskFilter = null; c.drawPath(s.path, p); c.restore(); p.style = Paint.Style.FILL
            }
            "neon" -> {
                p.color = Colors.a(col, a); c.drawPath(s.path, p); val lc = if (k.act == Act.ENTER) l.c("accent") else if (k.isChar || k.act == Act.SPACE) l.c("lineC") else l.c("accent2")
                p.style = Paint.Style.STROKE; p.maskFilter = BlurMaskFilter(d * (2f + 4f * dep), BlurMaskFilter.Blur.NORMAL); p.strokeWidth = d * 2.4f; p.color = Colors.a(lc, 0.75f * dep); c.drawPath(s.path, p); p.maskFilter = null; p.strokeWidth = d * 1.2f; p.color = Colors.mix(lc, -1, 0.25f); c.drawPath(s.path, p); p.style = Paint.Style.FILL
            }
        }
        p.shader = null
        if (l.f("line") > 0f && l.s("fill") != "neon" && shape !in setOf("none", "line")) { p.style = Paint.Style.STROKE; p.strokeWidth = d * 4f * l.f("line"); p.color = l.c("lineC"); c.drawPath(s.path, p); p.style = Paint.Style.FILL }
        drawLabel(c, s, textColor(k), labelDy)
    }

    /** The letter or icon of a key. [tint] lets a pressed key be written in another color. */
    fun drawLabel(c: Canvas, s: Shape, tint: Int, dy: Float = 0f) {
        val k = s.key; val l = look; val r = s.box; val cx = r.centerX(); val cy = r.centerY() + dy; val m = min(unit * 1.05f, rowH * 0.9f)
        t.color = tint
        if (l.f("textGlow") > 0f) t.setShadowLayer(d * 9 * l.f("textGlow"), 0f, 0f, tint) else t.clearShadowLayer()
        if (k.isChar) {
            val txt = shown(k.text); val hint = if (hintsOn) k.hint else null
            var sz = m * l.f("size") * 1.12f * scale; t.textSize = sz
            val room = r.width() * 0.86f; val w = t.measureText(txt); if (w > room) { sz *= room / w; t.textSize = sz }
            c.drawText(txt, cx, cy - (t.ascent() + t.descent()) / 2 + if (k.row in low && l.f("size") > 0.6f) rowH * 0.05f else 0f, t)
            t.clearShadowLayer()
            if (hint != null) { t.textSize = m * 0.52f * l.f("hintSize") * scale; t.color = l.c("hint"); val tight = l.s("shape") in setOf("circle", "hex", "arch"); val half = t.measureText(hint) / 2; c.drawText(hint, if (tight) cx else min(r.right - m * 0.17f, r.right - half - m * 0.05f), r.top + (if (tight) 0.02f * rowH else 0.02f * rowH) - t.ascent(), t) }
        } else {
            val icon = if (k.act == Act.SPACE && r.width() < rowH * 2.2f) "space" else icon(k); val lbl = label(k)
            if (icon != null) { p.color = tint; p.shader = null; p.maskFilter = null; Icons.draw(c, icon, cx, cy, m * 0.46f, p, if (l.b("bold") || l.s("font") == "black") 2.4f else 1.9f); if (k.act == Act.SHIFT && shift == Shift.LOCK) { p.style = Paint.Style.FILL; val y = cy + m * 0.29f; c.drawRoundRect(RectF(cx - m * .11f, y, cx + m * .11f, y + d * 2), d, d, p) } }
            else if (lbl != null) { t.textSize = m * (if (k.act == Act.SPACE) 0.26f else 0.32f) * scale; val w = t.measureText(lbl); if (w > r.width() * 0.9f) t.textSize *= r.width() * 0.9f / w; if (k.act == Act.SPACE) t.color = l.c("hint"); c.drawText(lbl, cx, cy - (t.ascent() + t.descent()) / 2, t) }
        }
        t.clearShadowLayer()
    }
    /** Marks that hang on another letter get a dotted circle to hang on. */
    fun shown(x: String): String {
        val u = if (look.s("case") == "upper" && x.length == 1) x.uppercase().let { if (it.length == 1) it else x } else x
        val ty = Character.getType(u.codePointAt(0))
        return when { u == "\u200c" -> "⇹"; u == "\u200d" -> "⇿"; ty == 6 || ty == 8 || ty == 7 -> "◌$u"; else -> u }
    }
    fun icon(k: Key): String? = when (k.act) { Act.SHIFT -> "arrow-big-up"; Act.BACKSPACE -> "delete"; Act.ENTER -> enterIcon; Act.LANGUAGE -> "globe"; Act.EMOJI -> "smile"; Act.VOICE -> "mic"; Act.LEFT -> "chevron-left"; Act.RIGHT -> "chevron-right"; Act.PANEL -> "layout-grid"; Act.NUMPAD -> "calculator"; else -> null }
    fun label(k: Key): String? = when (k.act) { Act.SYMBOLS -> "?123"; Act.SYMBOLS2 -> "=\\<"; Act.LETTERS -> "ABC"; Act.SPACE -> spaceText; else -> null }

    companion object {
        fun face(l: Look): Typeface = when (l.s("font")) {
            "medium" -> Typeface.create("sans-serif-medium", 0); "light" -> Typeface.create("sans-serif-light", 0); "thin" -> Typeface.create("sans-serif-thin", 0); "black" -> Typeface.create("sans-serif-black", 0)
            "condensed" -> Typeface.create("sans-serif-condensed", 0); "mono" -> Typeface.MONOSPACE; "serif" -> Typeface.SERIF; "casual" -> Typeface.create("casual", 0); "cursive" -> Typeface.create("cursive", 0); "caps" -> Typeface.create("sans-serif-smallcaps", 0)
            else -> Typeface.create("sans-serif", 0)
        }.let { if (l.b("bold")) Typeface.create(it, Typeface.BOLD) else it }
    }
}
