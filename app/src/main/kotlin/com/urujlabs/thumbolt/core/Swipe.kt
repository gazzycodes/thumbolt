package com.urujlabs.thumbolt.core

import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** The way one finger went, in key widths across and rows down. */
class Trail {
    var x = FloatArray(128); var y = FloatArray(128); var n = 0; private set; var length = 0f; private set
    /** How far it got from where it started, at most. */
    var reach = 0f; private set
    fun clear() { n = 0; length = 0f; reach = 0f }
    fun add(px: Float, py: Float) {
        if (n > 0) { val d = dist(px - x[n - 1], py - y[n - 1]); if (d < 0.02f) return; length += d; reach = max(reach, dist(px - x[0], py - y[0])) }
        if (n == x.size) { if (n >= 4096) return; x = x.copyOf(n * 2); y = y.copyOf(n * 2) }; x[n] = px; y[n++] = py
    }
    /** The same way in [m] steps of equal length. */
    fun even(m: Int): Pair<FloatArray, FloatArray> {
        val ox = FloatArray(m); val oy = FloatArray(m); if (n == 0) return ox to oy; val step = length / (m - 1); var i = 1; var gone = 0f; ox[0] = x[0]; oy[0] = y[0]
        for (k in 1 until m) { val want = step * k; while (i < n) { val d = dist(x[i] - x[i - 1], y[i] - y[i - 1]); if (gone + d >= want || i == n - 1) { val f = if (d > 0f) ((want - gone) / d).coerceIn(0f, 1f) else 1f; ox[k] = x[i - 1] + (x[i] - x[i - 1]) * f; oy[k] = y[i - 1] + (y[i] - y[i - 1]) * f; break }; gone += d; i++ }; if (i >= n) { ox[k] = x[n - 1]; oy[k] = y[n - 1] } }
        return ox to oy
    }
    companion object { fun dist(a: Float, b: Float) = sqrt(a * a + b * b) }
}

/**
 * Reads the word out of the way a finger went.
 *
 * It walks the word lists letter by letter. For each word begun it keeps, for every point of the way, the least trouble
 * it takes to have come this far: how far the finger passed from the letters, how much it strayed from the straight line
 * between them, and any way it went for nothing. Words that need too much trouble are left, with everything that goes
 * on from them, so only a small part of a list is ever looked at. How common a word is, and how often this person uses
 * it, then settles what is close. Nothing in it knows any language.
 */
class Swiper(private val words: Words) {
    class Guess(val text: String, val score: Float, /** Trouble alone, for each letter: how well the way fits. */ val fit: Float)
    var own: Map<String, Int> = emptyMap()
    /** How far the last search went, and how long it took, for tests. */
    var steps = 0; private set

    private val spotX = FloatArray(MAXKEYS); private val spotY = FloatArray(MAXKEYS); private val spots = HashMap<Char, Int>(); private var keys = 0
    private val plainCache = HashMap<Char, Char>()
    private fun plain(c: Char): Char = if (c.code < 128) c else plainCache.getOrPut(c) { Normalizer.normalize(c.toString(), Normalizer.Form.NFD)[0] }
    /** Where the letters are for this person: the middle of each key, moved to where their thumbs really land. */
    fun board(b: Board, model: TouchModel) {
        spots.clear(); keys = 0; val top = b.keys.filter { it.isChar && it.text.length == 1 && it.text[0].isLetter() }.minOfOrNull { it.y } ?: 0f; originY = top; unit = b.unit; row = b.rowHeight
        for (k in b.keys) if (k.isChar && k.text.length == 1 && Character.getType(k.text[0]).let { it in 1..8 } && keys < MAXKEYS) { val l = model.shift(k, 0); val r = model.shift(k, 1); val s = if (k.cx < b.width / 2) l else r; spotX[keys] = (k.cx + s.first * 0.6f * k.w) / unit; spotY[keys] = (k.cy - top + s.second * 0.6f * k.h) / row; spots[k.text[0].lowercaseChar()] = keys++ }
        own0.clear(); own0 += spots.keys
        for (k in b.keys) if (k.isChar) for (a in k.alts) if (a.length == 1 && a[0].isLetter()) { val c = a[0].lowercaseChar(); if (c !in spots) spots[k.text[0].lowercaseChar()]?.let { spots[c] = it } }
    }
    /** The same letters on the way as the board's own touch code counts it. */
    fun lift() = originY / row
    /** Letters that have a key of their own. From languages that were not chosen, only words made of these come up. */
    private val own0 = HashSet<Char>()
    private var originY = 0f; var unit = 1f; private set; private var row = 1f
    fun toX(x: Float) = x / unit
    fun toY(y: Float) = (y - originY) / row
    /** Which key a letter is written with; -1 for marks that need none, -2 when the board can't write it. */
    private fun spot(c: Char): Int = spots[c] ?: if (c == '\'' || c == '-' || c == '’' || c == '\u200c') -1 else spots[plain(c)] ?: -2

    private var m = 0; private lateinit var px: FloatArray; private lateinit var py: FloatArray; private var gap = 0f
    /** Trouble of the way up to each point if it went straight from key a to key b. */
    private val lines = HashMap<Int, FloatArray>()
    private fun line(a: Int, b: Int): FloatArray = lines.getOrPut(a * MAXKEYS + b) {
        val o = FloatArray(m); val ax = spotX[a]; val ay = spotY[a]; val vx = spotX[b] - ax; val vy = spotY[b] - ay; val l2 = vx * vx + vy * vy; val straight = sqrt(l2); var s = 0f
        for (i in 0 until m) { val wx = px[i] - ax; val wy = py[i] - ay; val f = if (l2 > 0f) ((wx * vx + wy * vy) / l2).coerceIn(0f, 1f) else 0f; val ex = wx - f * vx; val ey = wy - f * vy; val back = if (i > 0 && l2 > 0f) (-((px[i] - px[i - 1]) * vx + (py[i] - py[i - 1]) * vy) / straight).coerceAtLeast(0f) else 0f; s += ((ex * ex + ey * ey) * STRAY + EXTRA) * (if (i == 0) 0f else gap) + back * BACK; o[i] = s }; o[0] = -straight * EXTRA; o }
    private fun near(k: Int, i: Int, end: Boolean): Float { val dx = px[i] - spotX[k]; val dy = py[i] - spotY[k]; return (dx * dx + dy * dy * DOWN) * (if (end) ENDS else CORNER) }

    private var costs = Array(40) { FloatArray(0) }
    /** The likeliest words, best first. [head] are letters that were tapped right before, [after] what tends to follow the last word. */
    fun read(t: Trail, n: Int = 4, head: String = "", after: Map<String, Int> = emptyMap(), other: Float = 0.02f, /** Heights counted from the top of the board, not of the letters. */ raw: Boolean = false): List<Guess> {
        steps = 0; if (t.n < 2 || keys == 0 || !words.ready && words.mine == null) return emptyList()
        val up = lift(); m = (t.length / 0.22f).toInt().coerceIn(8, 72); val e = t.even(m); px = e.first; py = e.second; if (raw) for (i in 0 until m) py[i] -= up; gap = t.length / (m - 1); lines.clear(); if (costs[0].size < m) costs = Array(40) { FloatArray(72) }
        val found = HashMap<String, Guess>(); bar = Float.MAX_VALUE; best.clear(); want = n
        val all = words.lists.map { it.second }
        for (l in listOfNotNull(words.mine) + all) walk(l, head, 0f, false, found, after)
        words.world?.let { walk(it, head, ln(other), true, found, after) }
        val l = found.values.sortedByDescending { it.score }.take(n); return l.filter { it.score > l[0].score - CLOSE }
    }
    private var bar = 0f; private var want = 4; private val best = ArrayList<Float>()
    private fun offer(score: Float) { best += score; best.sortDescending(); while (best.size > want) best.removeAt(best.size - 1); if (best.size == want) bar = -best.last() }
    private fun common(f: Int) = (f / 30f - 9f) * LN10 * TRUST
    private fun walk(l: WordList, head: String, less: Float, far: Boolean, found: HashMap<String, Guess>, after: Map<String, Int>) {
        val w = StringBuilder(head); var root = 0; for (c in head) { root = l.child(root, c.lowercaseChar()); if (root < 0) return }
        val last = m - 1
        fun done(node: Int, depth: Int, k: Int) {
            val f = l.freq(node); if (f == 0) return; val c = costs[depth]; val trouble = c[last] + near(k, last, true) - near(k, last, false); val s = w.toString(); val o = own[s] ?: 0
            val score = -trouble + common(f) + less * TRUST + (if (o > 1) min(2.5f, 0.6f * ln(o.toFloat() + 1)) else 0f) + (after[s]?.let { min(3f, 1f + 0.5f * ln(it.toFloat())) } ?: 0f)
            val was = found[s]; if (was == null || score > was.score) { found[s] = Guess(s, score, trouble / (s.length - head.length).coerceAtLeast(1)); if (was == null) offer(score) }
        }
        fun go(node: Int, depth: Int, k0: Int) {
            if (steps > MOST || depth > 34) return
            val mine = costs[depth]; val next = costs[depth + 1]
            for (ch in l.from(node) until l.to(node)) {
                val c = l.letter(ch); if (far && c !in own0 && c != '\'') continue; val k = spot(c); if (k == -2) continue; steps++
                w.append(c)
                if (k == -1 || k == k0) { // The same key again, or a mark that has none.
                    if (k0 >= 0) { System.arraycopy(mine, 0, next, 0, m); done(ch, depth + 1, k0); go(ch, depth + 1, k0) }
                } else {
                    var low = Float.MAX_VALUE
                    if (k0 < 0) { var s = 0f; for (i in 0 until m) { s += near(k, i, true) * 0f; next[i] = if (i * gap < 0.7f) near(k, i, true) + i * gap * (EXTRA + 1f) else BIG; if (next[i] < low) low = next[i] } }
                    else { val p = line(k0, k); var b = BIG; val first = p[0]
                        for (i in 0 until m) { val at = if (i == 0) 0f else p[i]; val x = mine[i] - at; if (x < b) b = x; val v = b + at + first + near(k, i, false); next[i] = v; if (v < low) low = v } }
                    if (low - common(l.peak(ch)) - less * TRUST - ROOM < bar && low < LIMIT) { done(ch, depth + 1, k); go(ch, depth + 1, k) }
                }
                w.setLength(w.length - 1)
            }
        }
        go(root, 0, -1)
    }

    companion object {
        const val MAXKEYS = 64; const val MOST = 60_000; private const val BIG = 1e6f; private const val LN10 = 2.302585f
        /** How much each kind of trouble weighs. Set with thousands of made-up swipes, see SwipeTest. */
        var STRAY = 2.2f; var EXTRA = 0.5f; var BACK = 3f; var DOWN = 1.6f; var ENDS = 2.6f; var CORNER = 1.5f; var TRUST = 0.5f; var ROOM = 2f; var LIMIT = 26f; /** Anything further behind the best is not worth showing. */ private const val CLOSE = 9f
    }
}
