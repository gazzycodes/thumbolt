package com.urujlabs.thumbolt.ime

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.urujlabs.thumbolt.look.Colors
import com.urujlabs.thumbolt.look.Look
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Colors and parts for every page and panel, taken from the theme in use so the whole app matches the keys. */
class Ink(l: Look) {
    val dark = l.dark
    val bg: Int = l.c("bg1") or (0xFF shl 24)
    val card: Int = Colors.mix(bg, if (dark) -1 else 0xFF000000.toInt(), if (dark) 0.075f else 0.045f).let { if (!dark) Colors.mix(bg, -1, 0.65f) else it }
    val high: Int = Colors.mix(card, if (dark) -1 else 0xFF000000.toInt(), 0.09f)
    val line: Int = Colors.mix(card, if (dark) -1 else 0xFF000000.toInt(), if (dark) 0.20f else 0.17f)
    val text: Int = pick(l.c("text"), 7.0)
    val soft: Int = Colors.mix(text, bg, 0.30f).let { if (Colors.contrast(it, card) >= 4.6) it else Colors.mix(text, bg, 0.12f) }
    val accent: Int = pick(l.c("accent"), 3.2)
    val onAccent: Int = if (Colors.contrast(accent, l.c("onAccent")) >= 4.5) l.c("onAccent") else if (Colors.contrast(accent, -1) > Colors.contrast(accent, 0xFF000000.toInt())) -1 else 0xFF000000.toInt()
    val warm: Int = if (dark) 0xFFFF8A75.toInt() else 0xFFB3261E.toInt()
    /** Pulls a color towards white or black until it can be read on a card. */
    private fun pick(c: Int, need: Double): Int { var x = c or (0xFF shl 24); var i = 0; while (Colors.contrast(x, card) < need && i++ < 20) x = Colors.mix(x, if (dark) -1 else 0xFF000000.toInt(), 0.15f); return x }
}

class Kit(val c: Context, val ink: Ink) {
    val d = c.resources.displayMetrics.density
    fun dp(v: Number) = (v.toFloat() * d).roundToInt()

    fun shape(color: Int, r: Number = 16, stroke: Int = 0, sw: Number = 1) = GradientDrawable().apply { setColor(color); cornerRadius = r.toFloat() * d; if (stroke != 0) setStroke(dp(sw), stroke) }
    fun press(color: Int, r: Number = 16, stroke: Int = 0) = RippleDrawable(ColorStateList.valueOf(Colors.a(ink.accent, 0.35f)), shape(color, r, stroke), shape(-1, r))

    fun text(s: CharSequence, size: Number = 15, color: Int = ink.text, bold: Boolean = false, lines: Int = 0) = TextView(c).apply {
        text = s; textSize = size.toFloat(); setTextColor(color); typeface = if (bold) Typeface.create("sans-serif-medium", 0) else Typeface.create("sans-serif", 0); if (lines > 0) { maxLines = lines; ellipsize = TextUtils.TruncateAt.END }; includeFontPadding = true
    }
    fun col(vararg v: View, gap: Number = 0) = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; v.forEachIndexed { i, x -> addView(x, lp(-1, -2).apply { if (i > 0) topMargin = dp(gap) }) } }
    fun row(vararg v: View, gap: Number = 0) = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; v.forEachIndexed { i, x -> addView(x, (x.layoutParams as? LinearLayout.LayoutParams ?: lp(-2, -2)).apply { if (i > 0) marginStart = dp(gap) }) } }
    fun lp(w: Int, h: Int, weight: Float = 0f) = LinearLayout.LayoutParams(w, h, weight)
    fun <T : View> T.grow(): T { layoutParams = lp(0, -2, 1f); return this }
    fun <T : View> T.pad(h: Number, v: Number = h): T { setPadding(dp(h), dp(v), dp(h), dp(v)); return this }

    /** The filled button: the one thing to do. */
    fun button(s: String, icon: String? = null, strong: Boolean = true, onClick: () -> Unit): View {
        val fg = if (strong) ink.onAccent else ink.accent
        val t = text(s, 15, fg, true).apply { gravity = Gravity.CENTER }
        val r = if (icon != null) row(Icon(c, icon, fg, 18), t, gap = 8) else row(t)
        return r.apply { gravity = Gravity.CENTER; pad(18, 11); minimumHeight = dp(46); background = if (strong) press(ink.accent, 23) else press(0, 23, ink.accent); tap(s, onClick) }
    }
    fun chip(s: String, on: Boolean = false, icon: String? = null, onClick: () -> Unit): View {
        val fg = if (on) ink.onAccent else ink.text; val t = text(s, 14, fg, on)
        val r = if (icon != null) row(Icon(c, icon, fg, 16), t, gap = 6) else row(t)
        return r.apply { gravity = Gravity.CENTER; pad(14, 8); minimumHeight = dp(38); background = if (on) press(ink.accent, 19) else press(ink.high, 19, ink.line); tap(s, onClick); isSelected = on }
    }
    fun iconButton(icon: String, what: String, tint: Int = ink.text, size: Number = 44, fill: Int = 0, onClick: () -> Unit): View = FrameLayout(c).apply {
        addView(Icon(c, icon, tint, 21), FrameLayout.LayoutParams(dp(21), dp(21), Gravity.CENTER)); background = press(fill, 22); minimumWidth = dp(size); minimumHeight = dp(size); layoutParams = lp(dp(size), dp(size)); tap(what, onClick)
    }
    fun View.tap(what: String, f: () -> Unit) { isClickable = true; isFocusable = true; contentDescription = what; setOnClickListener { performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); f() } }

    /** Lays chips out in lines, wrapping where the width ends. */
    fun wrap(items: List<View>, gap: Number = 8) = Wrap(c, dp(gap)).apply { items.forEach { addView(it) } }
}

class Icon(c: Context, var name: String, tint: Int, dp: Int) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tint }; private val px = (dp * resources.displayMetrics.density).toInt()
    var tint: Int get() = p.color; set(v) { p.color = v; invalidate() }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(px, px)
    override fun onDraw(c: Canvas) = Icons.draw(c, name, width / 2f, height / 2f, min(width, height).toFloat(), p)
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
}

class Wrap(c: Context, private val gap: Int) : ViewGroup(c) {
    override fun onMeasure(ws: Int, hs: Int) {
        val w = MeasureSpec.getSize(ws); var x = 0; var y = 0; var line = 0
        for (i in 0 until childCount) { val v = getChildAt(i); v.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)); if (x > 0 && x + v.measuredWidth > w) { x = 0; y += line + gap; line = 0 }; x += v.measuredWidth + gap; line = max(line, v.measuredHeight) }
        setMeasuredDimension(w, y + line)
    }
    override fun onLayout(ch: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = r - l; var x = 0; var y = 0; var line = 0
        for (i in 0 until childCount) { val v = getChildAt(i); if (x > 0 && x + v.measuredWidth > w) { x = 0; y += line + gap; line = 0 }; v.layout(x, y, x + v.measuredWidth, y + v.measuredHeight); x += v.measuredWidth + gap; line = max(line, v.measuredHeight) }
    }
}

class Toggle(c: Context, private val ink: Ink, on: Boolean, private val change: (Boolean) -> Unit) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val d = resources.displayMetrics.density; private val r = RectF(); private var at = if (on) 1f else 0f
    var on = on; private set
    init { isClickable = true; isFocusable = true; setOnClickListener { set(!this.on); change(this.on) } }
    fun set(v: Boolean) { if (v == on) return; on = v; android.animation.ValueAnimator.ofFloat(at, if (v) 1f else 0f).apply { duration = 140; addUpdateListener { at = it.animatedValue as Float; invalidate() } }.start() }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension((50 * d).toInt(), (30 * d).toInt())
    override fun onDraw(c: Canvas) {
        r.set(d, d, width - d, height - d); val q = r.height() / 2; p.style = Paint.Style.FILL; p.color = Colors.mix(ink.high, ink.accent, at); c.drawRoundRect(r, q, q, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.4f * d; p.color = Colors.mix(ink.soft, ink.accent, at); c.drawRoundRect(r, q, q, p); p.style = Paint.Style.FILL
        p.color = Colors.mix(ink.soft, ink.onAccent, at); c.drawCircle(r.left + q + (r.width() - 2 * q) * at, r.centerY(), q * (0.58f + 0.14f * at), p)
    }
    override fun getAccessibilityClassName(): CharSequence = "android.widget.Switch"
    override fun onInitializeAccessibilityNodeInfo(i: android.view.accessibility.AccessibilityNodeInfo) { super.onInitializeAccessibilityNodeInfo(i); i.isCheckable = true; i.isChecked = on }
}

class Slider(c: Context, private val ink: Ink, var value: Float, private val min: Float, private val max: Float, private val start: Float = Float.NaN, private val done: () -> Unit = {}, private val change: (Float) -> Unit) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val d = resources.displayMetrics.density; private val r = RectF(); private var held = false
    /** Colors along the track, for the color sliders. */
    var track: ((Float) -> Int)? = null; set(v) { field = v; invalidate() }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), (44 * d).toInt())
    private val x0 get() = 13 * d; private val x1 get() = width - 13 * d
    override fun onDraw(c: Canvas) {
        val y = height / 2f; val f = ((value - min) / (max - min)).coerceIn(0f, 1f); val x = x0 + (x1 - x0) * f; p.style = Paint.Style.FILL
        val tr = track
        if (tr != null) { val n = 48; for (i in 0 until n) { p.color = tr(i / (n - 1f)); val a = x0 + (x1 - x0) * i / n; c.drawRect(a, y - 6 * d, a + (x1 - x0) / n + 1, y + 6 * d, p) }; p.color = tr(0f); c.drawCircle(x0, y, 6 * d, p); p.color = tr(1f); c.drawCircle(x1, y, 6 * d, p) }
        else { r.set(x0 - 3 * d, y - 3 * d, x1 + 3 * d, y + 3 * d); p.color = ink.line; c.drawRoundRect(r, 3 * d, 3 * d, p); r.right = x; p.color = ink.accent; c.drawRoundRect(r, 3 * d, 3 * d, p); if (!start.isNaN()) { p.color = ink.soft; c.drawCircle(x0 + (x1 - x0) * ((start - min) / (max - min)), y, 2 * d, p) } }
        p.color = if (tr != null) tr(f) else ink.accent; c.drawCircle(x, y, (if (held) 13 else 11) * d, p); p.style = Paint.Style.STROKE; p.strokeWidth = 2.5f * d; p.color = if (tr != null) ink.text else ink.bg; c.drawCircle(x, y, (if (held) 13 else 11) * d, p)
    }
    private var dx = 0f; private var dy = 0f; private var mine = false
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { dx = e.x; dy = e.y; mine = false; held = true; invalidate(); return true }
            MotionEvent.ACTION_MOVE -> { if (!mine && kotlin.math.abs(e.x - dx) > 6 * d && kotlin.math.abs(e.x - dx) > kotlin.math.abs(e.y - dy)) { mine = true; parent?.requestDisallowInterceptTouchEvent(true) }; if (mine) put(e.x) }
            MotionEvent.ACTION_UP -> { put(e.x); held = false; invalidate(); done(); performClick() }
            MotionEvent.ACTION_CANCEL -> { held = false; invalidate(); if (mine) done() }
        }
        return true
    }
    override fun performClick(): Boolean { super.performClick(); return true }
    private fun put(x: Float) {
        var v = min + (max - min) * ((x - x0) / (x1 - x0)).coerceIn(0f, 1f)
        // Easy to find the usual value again.
        if (!start.isNaN() && kotlin.math.abs(v - start) < (max - min) * 0.02f) v = start
        if (v != value) { value = v; invalidate(); change(v) }
    }
}
