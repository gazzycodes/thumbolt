package com.urujlabs.thumbolt.core

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/**
 * Works out which key a finger meant.
 *
 * Each key has a small bell-shaped target that starts at its middle and slowly moves to where this
 * person's thumbs really land. A touch well inside a key always gives that key, whatever was learned.
 * Only touches near an edge are weighed up, and there the letters this person tends to type next can
 * tip the balance. Nothing here ever looks at or changes a word that is already typed.
 */
class TouchModel(private val next: NextLetters = NextLetters()) {
    class Spot { var n = 0f; var mx = 0f; var my = 0f; var vx = VAR0; var vy = VAR0 }

    val spots = HashMap<String, Spot>()
    var learning = true
    var smartEdges = true
    /** Total touches learned from, for the "how well do I know you" page. */
    var seen = 0L

    private fun name(key: Key, hand: Int) = (if (hand == 0) "L" else "R") + key.id

    /** Offset of a touch from a key, in key widths and heights. Wide keys count as a line, not a point. */
    private fun dx(b: Board, k: Key, x: Float): Float {
        val half = b.unit / 2
        val a = k.x + half; val z = k.x + k.w - half
        val c = if (a >= z) k.cx else min(max(x, a), z)
        return (x - c) / min(b.unit, k.w)
    }
    private fun dy(k: Key, y: Float) = (y - k.cy) / k.h

    fun plain(b: Board, x: Float, y: Float): Key? {
        var best: Key? = null; var bd = Float.MAX_VALUE
        for (k in b.keys) {
            val ex = max(0f, max(k.x - x, x - (k.x + k.w))); val ey = max(0f, max(k.y - y, y - (k.y + k.h)))
            // Rows first: a touch belongs to the nearest row, then to the nearest key in it.
            val d = ey * 1000f + ex
            if (d < bd) { bd = d; best = k }
        }
        return best
    }

    /** The key for a touch. [before] is the text just typed, used only near edges. */
    fun decode(b: Board, x: Float, y: Float, hand: Int, before: CharSequence): Key? {
        val straight = plain(b, x, y) ?: return null
        if (!smartEdges) return straight
        val sdx = dx(b, straight, x); val sdy = dy(straight, y)
        if (abs(sdx) < CORE_X && abs(sdy) < CORE_Y) return straight
        // Keys that do something big are never reached by guesswork, only by touching them.
        if (straight.act != Act.CHAR && straight.act != Act.SPACE) return straight
        var best = straight; var bs = -Float.MAX_VALUE
        for (k in b.keys) {
            if (k.act != Act.CHAR && k.act != Act.SPACE) continue
            val ox = dx(b, k, x); val oy = dy(k, y)
            if (abs(ox) > REACH || abs(oy) > REACH) continue
            val s = spots[name(k, hand)]
            val w = if (s == null) 0f else s.n / (s.n + KM)
            val mx = if (s == null) 0f else s.mx * w
            val my = if (s == null) 0f else s.my * w
            val wv = if (s == null) 0f else s.n / (s.n + KV)
            val vx = VAR0 * (1 - wv) + (s?.vx ?: 0f) * wv
            val vy = VAR0 * (1 - wv) + (s?.vy ?: 0f) * wv
            val ex = ox - mx; val ey = oy - my
            var score = -ex * ex / (2 * vx) - ey * ey / (2 * vy) - 0.5f * ln(vx * vy)
            if (b.layer == Layer.LETTERS || b.layer == Layer.SHIFTED) score += next.score(before, if (k.act == Act.SPACE) ' ' else k.text[0])
            if (score > bs) { bs = score; best = k }
        }
        return best
    }

    /** What a touch on [key] could have meant instead: the share of each nearby letter, and of space. Used once the word is done. */
    fun read(b: Board, key: Key, x: Float, y: Float, hand: Int): Hit {
        val near = HashMap<Char, Float>(); var space = 0f; var sum = 0f
        for (k in b.keys) {
            if (k.act != Act.CHAR && k.act != Act.SPACE || k.act == Act.CHAR && !k.text[0].isLetter()) continue
            val ox = dx(b, k, x); val oy = dy(k, y); if (abs(ox) > REACH || abs(oy) > REACH) continue
            val s = spots[name(k, hand)]; val w = if (s == null) 0f else s.n / (s.n + KM); val ex = ox - (s?.mx ?: 0f) * w; val ey = oy - (s?.my ?: 0f) * w
            // Wider than the live target: by now a slip is a real possibility.
            val v = kotlin.math.exp(-(ex * ex + ey * ey) / (2 * WIDE)); sum += v; if (k.act == Act.SPACE) space = v else near[k.text.lowercase()[0]] = v
        }
        if (sum <= 0f) return Hit(key.text.lowercase()[0], emptyMap(), 0f)
        for (e in near) e.setValue(e.value / sum); return Hit(key.text.lowercase()[0], near, space / sum)
    }

    /** Takes in one touch that is now known to have meant [key]. */
    fun learn(b: Board, key: Key, x: Float, y: Float, hand: Int, weight: Float = 1f) {
        if (!learning || (key.act != Act.CHAR && key.act != Act.SPACE)) return
        val ox = dx(b, key, x); val oy = dy(key, y)
        if (abs(ox) > REACH || abs(oy) > REACH) return
        val s = spots.getOrPut(name(key, hand)) { Spot() }
        s.n = min(s.n + weight, MEMORY)
        val r = weight / s.n
        val ex = ox - s.mx; val ey = oy - s.my
        s.mx = (s.mx + ex * r).coerceIn(-MAX_SHIFT, MAX_SHIFT)
        s.my = (s.my + ey * r).coerceIn(-MAX_SHIFT, MAX_SHIFT)
        s.vx = (s.vx + (ex * ex - s.vx) * r).coerceIn(VMIN, VMAX)
        s.vy = (s.vy + (ey * ey - s.vy) * r).coerceIn(VMIN, VMAX)
        seen++
    }

    /** Where the target of [key] now sits, as an offset in key widths and heights. */
    fun shift(key: Key, hand: Int): Pair<Float, Float> {
        val s = spots[name(key, hand)] ?: return 0f to 0f
        val w = s.n / (s.n + KM)
        return s.mx * w to s.my * w
    }

    fun forget() { spots.clear(); seen = 0 }

    fun save(): String = buildString {
        append("1 ").append(seen).append('\n')
        for ((k, s) in spots) append(k.replace(" ", "_")).append(' ').append(s.n).append(' ').append(s.mx).append(' ').append(s.my).append(' ').append(s.vx).append(' ').append(s.vy).append('\n')
    }

    fun load(text: String) {
        forget()
        val lines = text.lineSequence().iterator()
        if (!lines.hasNext()) return
        seen = lines.next().substringAfter(' ').toLongOrNull() ?: 0
        while (lines.hasNext()) {
            val p = lines.next().split(' ')
            if (p.size != 6) continue
            val f = p.drop(1).map { it.toFloatOrNull() ?: Float.NaN }
            if (f.any { !it.isFinite() }) continue
            spots[p[0]] = Spot().apply { n = f[0].coerceIn(0f, MEMORY); mx = f[1].coerceIn(-MAX_SHIFT, MAX_SHIFT); my = f[2].coerceIn(-MAX_SHIFT, MAX_SHIFT); vx = f[3].coerceIn(VMIN, VMAX); vy = f[4].coerceIn(VMIN, VMAX) }
        }
    }

    companion object {
        const val CORE_X = 0.27f; const val CORE_Y = 0.30f
        const val REACH = 1.25f; const val WIDE = 0.11f
        const val VAR0 = 0.075f; const val VMIN = 0.02f; const val VMAX = 0.16f
        const val KM = 6f; const val KV = 25f; const val MEMORY = 150f
        const val MAX_SHIFT = 0.45f
    }
}

/**
 * Which letter tends to follow the last two, counted from this person's own typing only. It starts empty,
 * so it has no opinion about anyone's language, and works the same for any language or mix of them.
 * It holds counts of letter groups, never words or sentences.
 */
class NextLetters {
    private val counts = HashMap<String, Int>()
    var total = 0; private set
    private val letters = HashSet<Char>()

    private fun norm(c: Char): Char = when { c.isLetter() -> c.lowercaseChar(); c.isWhitespace() -> ' '; Character.getType(c) == Character.NON_SPACING_MARK.toInt() || Character.getType(c) == Character.COMBINING_SPACING_MARK.toInt() -> c; c == '\'' -> c; else -> ' ' }

    fun learn(before: CharSequence, c: Char) {
        val n = before.length
        val x = norm(c)
        val b = if (n > 0) norm(before[n - 1]) else ' '
        val a = if (n > 1) norm(before[n - 2]) else ' '
        bump("$x"); bump("$b$x"); bump("$a$b$x"); bump("$b>"); bump("$a$b>")
        letters += x; total++
        if (counts.size > 24000) fade()
    }
    private fun bump(k: String) { counts[k] = (counts[k] ?: 0) + 1 }
    private fun fade() { total /= 2; val it = counts.entries.iterator(); while (it.hasNext()) { val e = it.next(); val v = e.value / 2; if (v == 0) it.remove() else e.setValue(v) } }

    /** A small push for or against a letter, in the same units as the touch score. Zero until there is enough to go on. */
    fun score(before: CharSequence, c: Char): Float {
        if (total < 300) return 0f
        val x = norm(c)
        val n = before.length
        val b = if (n > 0) norm(before[n - 1]) else ' '
        val a = if (n > 1) norm(before[n - 2]) else ' '
        val size = max(letters.size, 20).toFloat()
        val p0 = ((counts["$x"] ?: 0) + 1f) / (total + size)
        val nb = counts["$b>"] ?: 0
        val p1 = ((counts["$b$x"] ?: 0) + 6f * p0) / (nb + 6f)
        val nab = counts["$a$b>"] ?: 0
        val p2 = ((counts["$a$b$x"] ?: 0) + 5f * p1) / (nab + 5f)
        val trust = min(1f, total / 3000f)
        return trust * WEIGHT * max(ln(p2 * size), FLOOR)
    }

    fun forget() { counts.clear(); letters.clear(); total = 0 }
    fun save(): String = buildString { append(total).append('\n'); for ((k, v) in counts) append(k).append('\t').append(v).append('\n') }
    fun load(text: String) {
        forget()
        val it = text.split('\n').iterator()
        if (!it.hasNext()) return
        total = it.next().toIntOrNull() ?: return
        for (l in it) { val i = l.lastIndexOf('\t'); if (i <= 0) continue; val k = l.substring(0, i); counts[k] = l.substring(i + 1).toIntOrNull() ?: continue; if (k.length == 1) letters += k[0] }
    }

    companion object { const val WEIGHT = 0.8f; const val FLOOR = -4f }
}
