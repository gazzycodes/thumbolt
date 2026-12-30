package com.urujlabs.thumbolt.ime

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.PowerManager
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import com.urujlabs.thumbolt.core.Settings
import com.urujlabs.thumbolt.look.Colors
import com.urujlabs.thumbolt.look.Look
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/**
 * The little show a switch gives when it is flipped: each one acts out what it does, in the theme's own colors.
 * Switching off plays it as a power-down. It lies over everything, takes no touches, asks for frames only for about a
 * second and is gone from the screen after that.
 */
class Flair(context: Context) : View(context) {
    enum class Kind { SHAKE, WAVES, BURST, FLY, MORPH, PAIR, ROW, SLIDE, SPIN, GATHER, SKY, SQUEEZE }
    class Show(val kind: Kind, val a: String = "", val b: String = "")
    private class Run(val show: Show, val at: RectF, val on: Boolean, val ink: Ink, val look: Look, val amp: Float, val t0: Long, val seed: Long)

    private val runs = ArrayList<Run>(); private val fx = Fx(); private val d = resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val t = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.create("sans-serif-medium", 0) }
    private val r = RectF(); private val spot = IntArray(2); private val mine = IntArray(2)
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    var clock: () -> Long = SystemClock::uptimeMillis
    /** For tests: how often this drew, and whether something is still moving. */
    var frames = 0; private set
    val alive get() = runs.isNotEmpty()

    init { visibility = GONE; isClickable = false; isFocusable = false; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    /** Where [v] stands inside this view, taken before anything is built anew. */
    fun place(v: View): RectF { v.getLocationInWindow(spot); getPlace(); val x = (spot[0] - mine[0]).toFloat(); val y = (spot[1] - mine[1]).toFloat(); return RectF(x, y, x + v.width, y + v.height) }
    private fun getPlace() { if (visibility == GONE) (parent as? View)?.getLocationInWindow(mine) else getLocationInWindow(mine) }

    fun play(key: String, at: RectF, on: Boolean, ink: Ink, look: Look, amp: Float) {
        if (amp <= 0f || at.isEmpty) return
        while (runs.size >= 4) runs.removeAt(0)
        val now = clock(); val s = SHOWS[key] ?: Show(Kind.BURST); runs += Run(s, RectF(at), on, ink, look, amp.coerceAtMost(1.5f), now, key.hashCode() + now)
        fx.strength = amp; if (on) { fx.hit(look, at.centerX(), at.centerY(), width.coerceAtLeast(1).toFloat(), now, 1f, d, null, 0); fx.liftAll(now) }
        visibility = VISIBLE; bringToFront(); postInvalidateOnAnimation()
    }
    fun stop() { runs.clear(); fx.clear(); visibility = GONE }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); stop() }

    override fun onDraw(c: Canvas) {
        val now = clock(); frames++; val it = runs.iterator()
        while (it.hasNext()) { val x = it.next(); val u = (now - x.t0) / MS; if (u >= 1f) it.remove() else draw(c, x, u.coerceAtLeast(0f)) }
        runs.lastOrNull()?.let { x -> fx.draw(c, x.look, now, d, Typeface.DEFAULT) }
        if (runs.isEmpty()) main.post { if (runs.isEmpty()) stop() } else postInvalidateOnAnimation()
    }

    private fun draw(c: Canvas, x: Run, u: Float) {
        val at = x.at; val cx = at.centerX(); val cy = at.centerY(); val on = x.on; val a = x.ink.accent; val b = x.look.c("accent2") or (0xFF shl 24); val rnd = Random(x.seed); val out = if (u > 0.7f) (1 - u) / 0.3f else 1f
        edge(c, x, u, a, b)
        when (x.show.kind) {
            Kind.SHAKE -> for (side in intArrayOf(-1, 1)) for (i in 0..4) { // The buzz leaves the tile on both sides, in arcs that get weaker.
                val k = ((u * 1.6f - i * 0.12f)).coerceIn(0f, 1f); if (k <= 0f || k >= 1f) continue; val g = if (on) k else 1 - k
                line(if (i == 1) b else a, (1 - k) * 0.95f, 5f * (1 - k) + 1.5f); val w = at.width() / 2 + d * (8 + 70 * g); val q = at.height() * (0.34f + 0.75f * g); r.set(cx - w, cy - q, cx + w, cy + q); c.drawArc(r, if (side > 0) -38f else 142f, 76f, false, p)
            }
            Kind.WAVES -> { // Sound runs out over the whole keyboard, or back in when it goes silent.
                for (i in 0..4) { val k = (u * 1.45f - i * 0.11f).coerceIn(0f, 1f); if (k <= 0f || k >= 1f) continue; val g = if (on) soft(k) else 1 - soft(k); line(Colors.mix(a, b, i / 4f), (1 - k) * 0.85f * x.amp.coerceAtMost(1f), 4f * (1 - k) + 1f); c.drawCircle(cx, cy, d * (18 + 210 * g), p) }
                val n = 21; for (i in 0 until n) { val q = (i - n / 2) / (n / 2f); val h = abs(sin(u * 22 + i * 1.7f)) * (1 - q * q) * out * (if (on) 1f else 1 - u) * d * 26; fill(if (i % 2 == 0) a else b, 0.8f * out); r.set(cx + q * d * 92 - d * 1.6f, at.top - d * 12 - h, cx + q * d * 92 + d * 1.6f, at.top - d * 10); c.drawRoundRect(r, d * 2, d * 2, p) }
            }
            Kind.BURST -> { val n = (96 * x.amp).toInt(); if (on) Glow.draw(c, cx, cy, d * (60 + 190 * soft(u)), d * (50 + 150 * soft(u)), if (x.ink.dark) b else a, (1 - u) * (if (x.ink.dark) 0.55f else 0.35f) * x.amp.coerceAtMost(1f), x.ink.dark); for (i in 0 until n) { // Sparks everywhere, or ash that sinks when the light goes out.
                val an = rnd.nextFloat() * 2 * PI.toFloat(); val v = 0.25f + rnd.nextFloat(); val s = 1 + rnd.nextFloat() * 2.6f; val col = Colors.mix(a, b, rnd.nextFloat()); val k = soft(u)
                if (on) { val px = cx + cos(an) * v * d * 235 * k; val py = cy + sin(an) * v * d * 180 * k + d * 70 * u * u; fill(if (x.ink.dark && i % 4 == 0) -1 else col, (1 - u * u) * (0.75f + 0.25f * sin(u * 30 + i))); star(c, px, py, d * s * 3.6f * (1 - u * 0.5f), an + u * 5) }
                else { val px = at.left + rnd.nextFloat() * at.width() + sin(u * 6 + i) * d * 7; val py = at.top + rnd.nextFloat() * at.height() + d * 95 * u * u * v; fill(Colors.mix(col, x.ink.soft, u), (1 - u) * 0.75f); c.drawCircle(px, py, d * s * 1.5f * (1 - u * 0.6f), p) }
            } }
            Kind.FLY -> { val w = x.show.a.split(' '); val n = maxOf(w.size, (11 * x.amp).toInt()); for (i in 0 until n) { // Out of the tile and up, each on its own way.
                val k = (u * 1.35f - i * 0.028f).coerceIn(0f, 1f); if (k <= 0f || k >= 1f) continue; val q = rnd.nextFloat() * 2 - 1; val v = 0.6f + rnd.nextFloat() * 0.7f; val e = soft(k)
                val px = cx + q * d * 125 * e + sin(k * 7 + i) * d * 6; val py = if (on) cy - d * 165 * v * e + d * 40 * k * k else cy + d * 100 * v * k * k; glyph(c, w[i % w.size], px, py, 17f + 8 * v, if (i % 3 == 1) b else a, (1 - k * k) * (if (on) 1f else 0.7f), q * 26 * k, x)
            } }
            Kind.MORPH -> bubble(c, x, u, x.show.a, x.show.b)
            Kind.PAIR -> { val e = if (on) spring(u) else 1 - soft((u * 1.6f).coerceAtMost(1f)); val gap = at.width() / 2 * 0.2f + e * (at.width().coerceAtMost(d * 130) / 2 + d * 10); glyph(c, x.show.a, cx - gap, cy, 40f, a, out, -8 * (1 - e), x); glyph(c, x.show.b, cx + gap, cy, 40f, b, out, 8 * (1 - e), x) }
            Kind.ROW -> { val w = x.show.a.split(' '); val n = w.size; for ((i, g) in w.withIndex()) { // One after the other, like a row of keys rising into place.
                val k = (u * 1.9f - i * 0.055f).coerceIn(0f, 1f); if (k <= 0f) continue; val px = width * (i + 0.5f) / n; val y1 = (at.top - d * 26).coerceAtLeast(d * 24); val e = spring(k); val py = if (on) y1 + (1 - e) * d * 74 else y1 + soft(k) * k * d * 130; val al = if (on) out * k.coerceAtMost(0.5f) * 2 else 1 - k
                r.set(px - width / n * 0.42f, py - d * 19, px + width / n * 0.42f, py + d * 19); fill(x.ink.high, al * 0.96f); c.drawRoundRect(r, d * 8, d * 8, p); line(Colors.mix(a, b, i / n.toFloat()), al, 1.6f); c.drawRoundRect(r, d * 8, d * 8, p); glyph(c, g, px, py, 19f, x.ink.text, al, if (on) 0f else (rnd.nextFloat() - 0.5f) * 90 * k, x)
            } }
            Kind.SLIDE -> { val dir = if (x.show.b == "left") -1 else 1; val w = x.show.a.split(' '); for (i in 0 until 7) { val k = (u * 1.7f - i * 0.1f).coerceIn(0f, 1f); if (k <= 0f || k >= 1f) continue; val e = if (on) k else 1 - k; glyph(c, w[i % w.size], width * (0.5f + dir * (e - 0.5f) * 0.9f), cy + (i % 3 - 1) * d * 24, 34f, Colors.mix(a, b, i / 6f), sin(k * PI.toFloat()), 0f, x) } }
            Kind.SPIN -> { // Its picture jumps out of the switch, turns once and has lights running round it. Off draws it back in.
                val e = if (on) spring((u * 1.5f).coerceAtMost(1f)) else 1 - soft((u * 1.5f).coerceAtMost(1f)); val up = at.top - d * 38; val gy = if (up < d * 34) at.bottom + d * 38 else up; val py = cy + (gy - cy) * e; val q = d * 50 * (0.25f + 0.75f * e)
                Glow.draw(c, cx, py, q * 1.7f, q * 1.7f, a, 0.5f * out * e.coerceIn(0f, 1f), x.ink.dark); fill(x.ink.high, out * e.coerceIn(0f, 1f)); c.drawCircle(cx, py, q * 0.78f, p); line(a, out * e.coerceIn(0f, 1f), 2f); c.drawCircle(cx, py, q * 0.78f, p)
                c.save(); c.rotate((if (on) -360 else 200) * soft(u), cx, py); p.style = Paint.Style.FILL; p.color = Colors.a(a, out * e.coerceIn(0f, 1f)); Icons.draw(c, x.show.a, cx, py, q * 0.86f, p); c.restore()
                for (i in 0 until 9) { val an = i * 0.7f + u * 9; val w = q * (1.05f + 0.75f * soft(u)); fill(if (i % 2 == 0) b else a, out * (1 - u * 0.5f) * e.coerceIn(0f, 1f)); c.drawCircle(cx + cos(an) * w, py + sin(an) * w, d * (3.4f - i * 0.25f), p) }
            }
            Kind.GATHER -> { val n = (44 * x.amp).toInt(); for (i in 0 until n) { // Scattered touches find their place, or come apart again.
                val an = rnd.nextFloat() * 2 * PI.toFloat(); val far = d * (50 + 120 * rnd.nextFloat()); val k = (u * 1.4f - rnd.nextFloat() * 0.3f).coerceIn(0f, 1f); val e = if (on) 1 - soft(k) else soft(k); fill(Colors.mix(a, b, i / n.toFloat()), if (on) out * (0.35f + 0.65f * k) else 1 - k); c.drawCircle(cx + cos(an + e) * far * e, cy + sin(an + e) * far * 0.7f * e, d * (6f - 2.5f * e), p) }
                if (x.show.a.isNotEmpty()) glyph(c, x.show.a, cx, at.top - d * 22, 30f, a, sin(u * PI.toFloat()), 0f, x) }
            Kind.SKY -> { // The sun goes over and the moon comes after it. Off sends the moon away.
                val e = soft(u); val rad = d * 74; fun body(q: Float, icon: String, col: Int) { if (q !in 0f..1f) return; val an = PI.toFloat() * (1 + q); p.style = Paint.Style.FILL; val px = cx + cos(an) * d * 105; val py = at.top + d * 24 + sin(an) * rad; Glow.draw(c, px, py, d * 40, d * 40, col, 0.5f * sin(q * PI.toFloat()), x.ink.dark); p.color = Colors.a(col, sin(q * PI.toFloat())); Icons.draw(c, icon, px, py, d * 34, p) }
                body(if (on) e * 1.6f else e * 1.6f - 0.6f, "sun", 0xFFF6A81C.toInt()); body(if (on) e * 1.6f - 0.6f else e * 1.6f, "moon", a)
                for (i in 0 until 16) { val px = rnd.nextFloat() * width; val py = at.top - d * 90 + rnd.nextFloat() * d * 110; val k = if (on) u else 1 - u; fill(b, (k * sin(u * 12 + i)).coerceIn(0f, 1f) * out); star(c, px, py, d * (2 + rnd.nextFloat() * 3), i.toFloat()) }
            }
            Kind.SQUEEZE -> { val e = if (on) spring(u) else 1 - soft(u); val w = width * (1 - 0.24f * e); val left = if (x.show.a == "left") 0f else width - w; for (i in 0..3) { r.set(left + d * 6, d * 52 + i * (height - d * 100) / 4, left + w - d * 6, d * 52 + (i + 0.86f) * (height - d * 100) / 4); line(Colors.mix(a, b, i / 3f), out * 0.75f, 2.4f); c.drawRoundRect(r, d * 9, d * 9, p) } }
        }
    }
    /** A light that runs once around what was tapped. */
    private fun edge(c: Canvas, x: Run, u: Float, a: Int, b: Int) {
        val k = (u * 1.7f).coerceAtMost(1f); val g = d * (2 + 9 * soft(k)); r.set(x.at.left - g, x.at.top - g, x.at.right + g, x.at.bottom + g); val q = (d * 18 + g).coerceAtMost(r.height() / 2)
        if (x.on) { line(Colors.mix(a, b, k), (1 - k) * 0.95f, 3.5f * (1 - k) + 0.8f); c.drawRoundRect(r, q, q, p) } else { val s = d * 9 * (1 - k); r.set(x.at.left - s, x.at.top - s, x.at.right + s, x.at.bottom + s); line(x.ink.soft, (1 - k) * 0.6f, 1.6f); c.drawRoundRect(r, q, q, p) }
    }
    /** What was typed turns into what it becomes, in a bubble over the switch. Off turns it back. */
    private fun bubble(c: Canvas, x: Run, u: Float, from: String, to: String) {
        val e = spring((u * 2.2f).coerceAtMost(1f)); val out = if (u > 0.82f) (1 - u) / 0.18f else 1f; val f = if (x.on) from else to; val g = if (x.on) to else from; val turn = ((u - 0.3f) / 0.22f).coerceIn(0f, 1f)
        t.textSize = d * 25; val w = (t.measureText(f) * (1 - turn) + t.measureText(g) * turn) / 2 + d * 20; val h = d * 25; val cx = x.at.centerX().coerceIn(w + d * 8, (width - w - d * 8).coerceAtLeast(w + d * 8)); val cy = (x.at.top - d * 30).let { if (it < h + d * 4) x.at.bottom + d * 30 else it }
        c.save(); val s = (0.4f + 0.6f * e) * (1f + 0.16f * sin(turn * PI.toFloat())); c.scale(s, s, cx, x.at.centerY()); r.set(cx - w, cy - h, cx + w, cy + h)
        Glow.draw(c, cx, cy, w * 1.7f, h * 2.6f, x.ink.accent, 0.35f * out * x.amp.coerceAtMost(1f), x.ink.dark); fill(if (x.on) x.ink.accent else x.ink.high, out); c.drawRoundRect(r, h, h, p); val ink = if (x.on) x.ink.onAccent else x.ink.text
        if (turn < 1f) glyph(c, f, cx, cy - turn * d * 15, 25f, ink, (1 - turn) * out, 0f, x); if (turn > 0f) glyph(c, g, cx, cy + (1 - turn) * d * 15, 25f, ink, turn * out, 0f, x); c.restore()
    }
    private fun glyph(c: Canvas, s: String, x: Float, y: Float, size: Float, col: Int, al: Float, turn: Float, run: Run) { val k = al.coerceIn(0f, 1f); if (k <= 0.01f) return; t.textSize = d * size; t.color = Colors.a(col, k); if (turn != 0f) { c.save(); c.rotate(turn, x, y) }; c.drawText(s, x, y - (t.ascent() + t.descent()) / 2, t); if (turn != 0f) c.restore() }
    private fun line(col: Int, al: Float, w: Float) { p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = d * w; p.color = Colors.a(col, al.coerceIn(0f, 1f)) }
    private fun fill(col: Int, al: Float) { p.style = Paint.Style.FILL; p.color = Colors.a(col, al.coerceIn(0f, 1f)) }
    private val path = android.graphics.Path()
    private fun star(c: Canvas, x: Float, y: Float, q: Float, spin: Float) { path.rewind(); for (i in 0 until 8) { val an = spin + i * PI.toFloat() / 4; val rr = if (i % 2 == 0) q else q * 0.34f; if (i == 0) path.moveTo(x + rr * cos(an), y + rr * sin(an)) else path.lineTo(x + rr * cos(an), y + rr * sin(an)) }; path.close(); c.drawPath(path, p) }
    private fun soft(k: Float) = 1 - (1 - k) * (1 - k) * (1 - k)
    private fun spring(k: Float) = 1 - exp(-6f * k) * cos(k * 13f)

    companion object {
        const val MS = 1050f
        /** How much show is right now: none when the person turned effects or Android's animations off, or in battery saver. */
        fun amount(c: Context, s: Settings): Float {
            if (!ValueAnimator.areAnimatorsEnabled()) return 0f
            if (s.on("calmSaver") && (c.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isPowerSaveMode == true) return 0f
            return s.num("effects")
        }
        /** The thing that was tapped moves too: it shivers, jumps or sinks. */
        fun move(v: View, key: String, on: Boolean, amp: Float) {
            if (amp <= 0f) return; val shake = SHOWS[key]?.kind == Kind.SHAKE; val w = v.resources.displayMetrics.density
            ValueAnimator.ofFloat(0f, 1f).apply { duration = if (shake && on) 620 else 380; interpolator = android.view.animation.LinearInterpolator(); addUpdateListener { val k = it.animatedValue as Float; val e = (1 - k) * (1 - k); if (shake) { v.translationX = sin(k * (if (on) 62f else 24f)) * 6 * w * e; v.rotation = sin(k * (if (on) 55f else 20f)) * 2.4f * e } else { val s = 1 + (if (on) 0.13f else -0.09f) * sin(k * PI.toFloat() * 2.5f) * e; v.scaleX = s; v.scaleY = s } }
                addListener(object : android.animation.AnimatorListenerAdapter() { override fun onAnimationEnd(a: android.animation.Animator) { v.translationX = 0f; v.rotation = 0f; v.scaleX = 1f; v.scaleY = 1f } }) }.start()
        }
        private fun m(a: String, b: String) = Show(Kind.MORPH, a, b)
        /** What each switch acts out. */
        val SHOWS: Map<String, Show> = mapOf(
            "haptic" to Show(Kind.SHAKE), "sound" to Show(Kind.WAVES), "effects" to Show(Kind.BURST), "offers" to Show(Kind.FLY, "hello thanks 😂 see you 🎉 okay"), "oneHand" to Show(Kind.SQUEEZE, "right"), "oneHandLeft" to Show(Kind.SQUEEZE, "left"),
            "suggest" to m("tomo", "tomorrow"), "nextWord" to Show(Kind.ROW, "see you soon"), "emojiIdeas" to Show(Kind.FLY, "🍕 🎉 😂 ❤️ 🔥 😍 👍"), "numberIdeas" to Show(Kind.FLY, "12 × 45 = 540 7:30 100"), "suggestAll" to Show(Kind.ROW, "always with you"), "tapWord" to m("teh", "the"), "allSplit" to m("alsomake", "also make"), "fitApp" to Show(Kind.SPIN, "app-window"), "undoFix" to Show(Kind.SPIN, "undo-2"), "learnWords" to Show(Kind.GATHER, "Aa"),
            "autoCaps" to m("hello", "Hello"), "capWords" to m("monday", "Monday"), "twoCaps" to m("THis", "This"), "doubleSpace" to m("ok␣␣", "ok."), "spaceAfter" to m("yes,I", "yes, I"), "spaceBefore" to m("yes ,", "yes,"), "pairs" to Show(Kind.PAIR, "(", ")"), "curly" to Show(Kind.PAIR, "“", "”"), "dots" to m("...", "…"), "dash" to m("--", "—"),
            "allCaps" to m("hello", "Hello"), "allNames" to m("monday", "Monday"), "allTwo" to m("THis", "This"), "allAfter" to m("yes,I", "yes, I"), "allBefore" to m("yes ,", "yes,"), "allGaps" to m("so   good", "so good"), "allQuotes" to Show(Kind.PAIR, "“", "”"), "allDots" to m("...", "…"), "allDash" to m("--", "—"), "allStop" to m("okay", "okay."), "edge" to Show(Kind.SLIDE, "• • •"),
            "onTouch" to Show(Kind.SPIN, "zap"), "learn" to Show(Kind.GATHER), "smartEdges" to Show(Kind.GATHER, "k"), "symbolsReturn" to m("#1", "abc"), "appLanguage" to Show(Kind.FLY, "a अ ñ ب あ ж 한"), "swipe" to Show(Kind.SLIDE, "s w i p e"), "swipeLine" to Show(Kind.SLIDE, "~ ~ ~"), "swipeSpace" to m("ab", "a b"), "flick" to Show(Kind.FLY, "@ # & % ! ?"), "spaceSlide" to Show(Kind.SLIDE, "› ›"), "deleteSlide" to Show(Kind.SLIDE, "‹ word", "left"), "enterHold" to Show(Kind.SPIN, "corner-down-left"),
            "numberRow" to Show(Kind.ROW, "1 2 3 4 5 6 7 8 9 0"), "hints" to Show(Kind.ROW, "@ # \$ _ & - + ( )"), "strip" to Show(Kind.SLIDE, "• • •"), "nativeDigits" to m("123", "१२३"),
            "calmSaver" to Show(Kind.GATHER, "zzz"), "dayNight" to Show(Kind.SKY), "drafts" to Show(Kind.SPIN, "file-pen-line"), "saving" to Show(Kind.GATHER, "Aa"), "draftOffer" to Show(Kind.SPIN, "undo-2"), "copies" to Show(Kind.SPIN, "clipboard"), "copyOffer" to Show(Kind.SLIDE, "copy ›"), "toPc" to Show(Kind.FLY, "copy › › › PC"),
            "speedMarks" to Show(Kind.FLY, ". , ? ! ; :"), "speedCaps" to m("hello", "Hello"), "speedDigits" to Show(Kind.ROW, "1 2 3 4 5 6 7 8 9 0"), "speedHelp" to m("teh", "the"),
            "voiceLatin" to m("नमस्ते", "namaste"), "voiceFillers" to m("um, yes", "yes"), "voiceCommands" to Show(Kind.WAVES),
        )
    }
}

/** A list that comes back to the same place when its page is made anew, before anything is drawn. */
class KeepScroll(c: Context, private val spots: HashMap<String, Int>, private val tag: String) : android.widget.ScrollView(c) {
    private var first = true
    init { isVerticalScrollBarEnabled = false; clipToPadding = false }
    override fun onLayout(ch: Boolean, l: Int, t: Int, r: Int, b: Int) { super.onLayout(ch, l, t, r, b); if (first && height > 0) { val y = spots[tag] ?: 0; if (y > 0) scrollTo(0, y); first = false } }
    override fun onScrollChanged(l: Int, t: Int, ol: Int, ot: Int) { super.onScrollChanged(l, t, ol, ot); if (!first) spots[tag] = t }
}
class KeepSide(c: Context, private val spots: HashMap<String, Int>, private val tag: String) : android.widget.HorizontalScrollView(c) {
    private var first = true
    init { isHorizontalScrollBarEnabled = false }
    override fun onLayout(ch: Boolean, l: Int, t: Int, r: Int, b: Int) { super.onLayout(ch, l, t, r, b); if (first && width > 0) { val x = spots[tag] ?: 0; if (x > 0) scrollTo(x, 0); first = false } }
    override fun onScrollChanged(l: Int, t: Int, ol: Int, ot: Int) { super.onScrollChanged(l, t, ol, ot); if (!first) spots[tag] = l }
}
