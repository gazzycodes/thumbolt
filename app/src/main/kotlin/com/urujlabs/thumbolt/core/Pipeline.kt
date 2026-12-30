package com.urujlabs.thumbolt.core

import kotlin.math.abs

/** Runs something a little later. The real one uses the phone's clock, tests use their own. */
interface Later { fun post(delayMs: Long, run: () -> Unit): Any; fun cancel(token: Any) }

/** Everything the fingers can make happen. */
interface Outlet {
    fun type(text: String, key: Key)
    /** Takes back the last [was] and puts [text] in its place: a long press or a flick chose something else. */
    fun swap(was: String, text: String)
    fun delete()
    fun deleteWord()
    /** Puts back what the last slide on the delete key removed, one word per call. */
    fun restoreWord()
    fun space()
    fun moveCursor(steps: Int)
    fun enter(newLine: Boolean)
    fun action(act: Act)
    fun layer(layer: Layer)
    fun pressed(key: Key, x: Float, y: Float, hand: Int) {}
    fun released(key: Key) {}
    fun popup(key: Key?, grid: PopupGrid?, chosen: Int) {}
    /** The text just before the cursor, as far as it is known. */
    fun before(): CharSequence
    /** A finger went across the letters, starting on [typed], which is already written. True when a word took its place. */
    fun swiped(way: Trail, typed: String, key: Key): Boolean = false
    /** It is on its way. */
    fun swiping(way: Trail, key: Key) {}
    /** May this be learned from? False in password and private fields. */
    fun mayLearn(): Boolean
}

class TouchRules {
    /** Letters appear when the finger lands, not when it lifts. */
    var onTouch = true
    var longPressMs = 260L
    var repeatStartMs = 340L
    var repeatMs = 42L
    var flick = false
    var spaceSlide = true
    var deleteSlide = true
    var symbolsReturn = true
    var enterHoldNewLine = true
    /** A finger may also go from letter to letter without lifting. */
    var swipe = false
}

enum class Shift { OFF, ONCE, LOCK }

/**
 * Where the choices of a long press sit. The first one is always right above the thumb, so just lifting takes it;
 * near an edge the rest open towards the middle, and long lists stack a second row on top.
 */
class PopupGrid(val options: List<String>, val x: Float, width: Float, val step: Float) {
    val cols = minOf(options.size, 7, (width / step).toInt().coerceAtLeast(1))
    val rows = (options.size + cols - 1) / cols
    private val room = ((width - x) / step - 0.5f).toInt().coerceAtLeast(0)
    private val anchor = maxOf(0, cols - 1 - room).coerceAtMost(minOf(cols - 1, (x / step - 0.5f).toInt().coerceAtLeast(0)))
    /** Left edge of the first column, always on the board. */
    val left = (x - (anchor + 0.5f) * step).coerceIn(0f, maxOf(0f, width - cols * step))
    private fun colOf(i: Int): Int = if (anchor + i < cols) anchor + i else cols - 1 - i
    fun col(i: Int) = colOf(i % cols)
    fun row(i: Int) = i / cols
    fun pick(fx: Float, up: Float, rowHeight: Float): Int {
        val r = (up / rowHeight).toInt().coerceIn(0, rows - 1); val c = ((fx - left) / step).toInt().coerceIn(0, cols - 1)
        for (i in options.indices) if (row(i) == r && col(i) == c) return i
        return options.indices.filter { row(it) == r }.minByOrNull { abs(col(it) - c) } ?: 0
    }
}

/**
 * Turns finger movements into typing. Its promise: every finger that lands on a letter gives exactly one
 * letter, in the order the fingers landed, however much the two thumbs overlap.
 */
class Pipeline(val model: TouchModel, val next: NextLetters, val rules: TouchRules, private val later: Later, private val out: Outlet) {
    lateinit var board: Board
    var shift = Shift.OFF; private set
    var layer = Layer.LETTERS; private set
    private var shiftTapAt = 0L
    private var shiftAuto = false

    private class Finger(val id: Int, val key: Key, val x0: Float, val y0: Float, val t0: Long, val hand: Int, val board: Board) {
        var x = x0; var y = y0
        var typed: String? = null
        var done = false
        var timer: Any? = null
        var popup = false
        var grid: PopupGrid? = null; var chosen = 0
        var sliding = false; var slid = 0
        var repeats = 0
        var usedOthers = false
        /** Where it went, kept only where swiping is on, and whether that is a swipe by now. */
        var way: Trail? = null; var swipes = false
        var layerBefore = Layer.LETTERS; var shiftBefore = Shift.OFF
    }
    private val fingers = LinkedHashMap<Int, Finger>()
    val busy get() = fingers.isNotEmpty()

    /** Touches waiting for proof that they were right: the word goes on, or gets deleted. */
    private class Tap(val board: Board, val key: Key, val x: Float, val y: Float, val hand: Int, val before: String, val char: Char, val at: Long)
    private val waiting = ArrayDeque<Tap>()
    private var undone: Tap? = null
    /** The touches of the word being typed, kept also where nothing may be learned: they say what a slip was meant to be. */
    private val word = ArrayList<Tap>()
    /** What each touch of [w] could have meant, or null when the word was not typed letter by letter just now. */
    fun hits(w: String): List<Hit>? {
        val n = w.length; if (word.size < n) return null; val t = word.subList(word.size - n, word.size)
        for (i in 0 until n) if (!t[i].char.equals(w[i], true)) return null
        return t.map { model.read(it.board, it.key, it.x, it.y, it.hand) }
    }
    /** Before the last [n] letters a sign was typed. Did that touch land on the very edge of its key, beside the space bar, with the next letter coming right after? Then space was meant. */
    fun brushed(n: Int): Boolean {
        val t = word.getOrNull(word.size - n - 1) ?: return false; val next = word.getOrNull(word.size - n) ?: return false; val sp = t.board.find(Act.SPACE) ?: return false; if (next.at - t.at > 600 || abs(sp.y - t.key.y) > t.key.h / 2) return false
        val k = (t.x - t.key.x) / t.key.w; return if (sp.x < t.key.x) k < 0.26f else k > 0.74f
    }
    /** The cursor went elsewhere, so what was touched no longer belongs to what stands before it. */
    fun forget() { word.clear(); undone = null }
    /** The last word was a slip for [text]: learn from what was meant, not from what was hit. */
    fun meant(typed: String, text: String) {
        val n = typed.length; val from = waiting.size - n
        if (from >= 0 && typed.length == text.length) for (i in 0 until n) { val t = waiting[from + i]; if (!t.char.equals(text[i], true)) { val k = t.board.keys.firstOrNull { it.act == Act.CHAR && it.text.equals(text[i].toString(), true) }; if (k != null && near(t.board, t.key, k)) waiting[from + i] = Tap(t.board, k, t.x, t.y, t.hand, t.before, k.text[0], t.at) } }
        else repeat(minOf(n, waiting.size)) { waiting.removeLast() }
    }

    // What happened, for the speed page and for tests.
    var touches = 0L; private set
    var edgeSaves = 0L; private set
    var fixes = 0L; private set
    var deletes = 0L; private set

    fun setShift(s: Shift, auto: Boolean = false) { if (shift == s) { if (!auto) shiftAuto = false; return }; shift = s; shiftAuto = auto; refreshLayer() }
    /** Capitals at the start of a sentence, unless the person set shift themselves. */
    fun autoShift(on: Boolean) {
        if (shift == Shift.LOCK || fingers.values.any { it.key.act == Act.SHIFT }) return
        if (on && shift == Shift.OFF) setShift(Shift.ONCE, true) else if (!on && shift == Shift.ONCE && shiftAuto) setShift(Shift.OFF)
    }
    private fun refreshLayer() {
        if (layer == Layer.LETTERS || layer == Layer.SHIFTED) { val l = if (shift == Shift.OFF) Layer.LETTERS else Layer.SHIFTED; if (l != layer || shift == Shift.LOCK) { layer = l; out.layer(l) } }
    }
    fun goTo(l: Layer) { val was = layer; layer = l; if (l == Layer.LETTERS && shift != Shift.OFF) layer = Layer.SHIFTED; if (was != layer) out.layer(layer) }

    private fun handFor(x: Float): Int {
        val other = fingers.values.lastOrNull { !it.done }
        return if (other != null && abs(other.x - x) > board.unit) (if (x < other.x) 0 else 1) else if (x < board.width / 2) 0 else 1
    }

    fun down(id: Int, x: Float, y: Float, t: Long) {
        fingers.remove(id)?.let { finish(it, t) }
        // A second thumb landing settles whatever the first one was still holding, so order is never lost.
        for (f in fingers.values.toList()) settle(f, t)
        val hand = handFor(x)
        val key = model.decode(board, x, y, hand, out.before()) ?: return
        touches++
        if (model.smartEdges && model.plain(board, x, y) !== key) edgeSaves++
        val f = Finger(id, key, x, y, t, hand, board)
        for (o in fingers.values) o.usedOthers = true
        fingers[id] = f
        out.pressed(key, x, y, hand)
        when (key.act) {
            Act.CHAR -> {
                if (rules.swipe && board.layer.let { it == Layer.LETTERS || it == Layer.SHIFTED } && key.text.length == 1 && key.text[0].isLetter()) f.way = (spare.removeLastOrNull() ?: Trail()).also { it.clear(); it.add(x / board.unit, y / board.rowHeight) }
                if (rules.onTouch) typeChar(f)
                if (key.alts.isNotEmpty()) f.timer = later.post(rules.longPressMs) { openPopup(f) }
            }
            Act.BACKSPACE -> { eraseOne(t); f.timer = later.post(rules.repeatStartMs) { repeat(f) } }
            Act.SHIFT -> {
                f.shiftBefore = shift
                if (shift == Shift.OFF && t - shiftTapAt < 350) { setShift(Shift.LOCK); shiftTapAt = 0 }
                else if (shift == Shift.OFF) { setShift(Shift.ONCE); shiftTapAt = t }
                else if (shift == Shift.ONCE && t - shiftTapAt < 350) setShift(Shift.LOCK)
                else if (shift == Shift.ONCE && shiftAuto) { setShift(Shift.OFF); shiftTapAt = t }
                else { setShift(Shift.OFF); shiftTapAt = 0 }
            }
            Act.SYMBOLS, Act.SYMBOLS2, Act.LETTERS, Act.NUMPAD -> {
                f.layerBefore = layer
                goTo(when (key.act) { Act.SYMBOLS -> Layer.SYMBOLS; Act.SYMBOLS2 -> Layer.SYMBOLS2; Act.NUMPAD -> Layer.NUMPAD; else -> Layer.LETTERS })
            }
            Act.ENTER -> if (rules.enterHoldNewLine) f.timer = later.post(rules.longPressMs + 120) { f.done = true; out.enter(true) }
            Act.LEFT, Act.RIGHT -> { val d = if (key.act == Act.LEFT) -1 else 1; out.moveCursor(d); f.timer = later.post(rules.repeatStartMs) { arrow(f, d) } }
            else -> {}
        }
    }

    fun move(id: Int, x: Float, y: Float, t: Long) {
        val f = fingers[id] ?: return
        f.x = x; f.y = y
        if (f.popup) {
            // Small slips don't count; after that the choice follows the thumb.
            val g = f.grid!!
            val c = if (!f.sliding && abs(x - f.x0) < g.step * 0.35f && f.y0 - y < f.board.rowHeight * 0.6f) f.chosen else { f.sliding = true; g.pick(x, f.y0 - y - f.board.rowHeight * 0.25f, f.board.rowHeight * 0.85f) }
            if (c != f.chosen) { f.chosen = c; out.popup(f.key, g, c) }
            return
        }
        if (f.done && !f.sliding) return
        trace(f, x, y)
        if (f.swipes) { out.swiping(f.way!!, f.key); return }
        val dx = x - f.x0; val dy = y - f.y0
        when (f.key.act) {
            // Where swiping is on too, a flick is told apart only when the finger lifts.
            Act.CHAR -> if (rules.flick && f.way == null && f.key.hint != null && !f.sliding && t - f.t0 < 280 && dy > f.board.rowHeight * 0.5f && dy > abs(dx) * 1.4f) {
                f.sliding = true; f.done = true; stop(f)
                if (f.typed != null) { out.swap(f.typed!!, f.key.hint); forgetLastTap() } else out.type(f.key.hint, f.key)
            }
            Act.SPACE -> if (rules.spaceSlide && !f.usedOthers) {
                val step = f.board.unit * 0.36f
                if (!f.sliding && abs(dx) > f.board.unit * 0.62f) { f.sliding = true; f.done = true; f.slid = (dx / step).toInt() - (if (dx > 0) 1 else -1) }
                if (f.sliding) { val s = (dx / step).toInt(); if (s != f.slid) { out.moveCursor(s - f.slid); f.slid = s } }
            }
            Act.BACKSPACE -> if (rules.deleteSlide && !f.usedOthers) {
                val step = f.board.unit * 0.75f
                if (!f.sliding && dx < -f.board.unit * 0.8f) { stop(f); f.sliding = true; f.slid = 0 }
                if (f.sliding) { val s = (-dx / step).toInt().coerceAtLeast(0); while (f.slid < s) { out.deleteWord(); f.slid++ }; while (f.slid > s) { out.restoreWord(); f.slid-- } }
            }
            else -> {}
        }
    }

    /** A point between two moves: phones hand over several at once. */
    fun trace(id: Int, x: Float, y: Float) { val f = fingers[id] ?: return; if (!f.done && !f.popup) trace(f, x, y) }
    private fun trace(f: Finger, x: Float, y: Float) {
        val w = f.way ?: return; w.add(x / f.board.unit, y / f.board.rowHeight)
        // Well past the next key: no tap goes that far. Until then it stays a tap, whatever the thumb does.
        // On its way already, so it is not being held for the accents.
        if (f.timer != null && w.reach > 0.45f) stop(f)
        if (!f.swipes && w.reach > SWIPE) { f.swipes = true; stop(f); out.released(f.key) }
    }
    private val spare = ArrayList<Trail>()
    /** The letter the finger landed on is written already. It makes way only when the whole way spells a word. */
    private fun endSwipe(f: Finger, t: Long, alone: Boolean) {
        val w = f.way ?: return; f.way = null; val was = f.typed
        // Words like as and we lie on two neighbours. So short a way counts only if it was calm and no other thumb was near.
        if (!f.swipes && alone && !f.usedOthers && w.reach > NEXT && t - f.t0 in 90..700) f.swipes = true
        if (f.swipes && was != null) { if (out.swiped(w, was, f.key)) { val at = waiting.lastOrNull(); forgetLastTap(); if (at != null && at.x == f.x0) undone = null; word.clear() } }
        else if (rules.flick && was != null && !f.done && f.key.hint != null) { val dy = f.y - f.y0; if (dy > f.board.rowHeight * 0.5f && dy > abs(f.x - f.x0) * 1.4f) { out.swap(was, f.key.hint); forgetLastTap() } }
        if (spare.size < 4) spare += w
    }

    fun up(id: Int, t: Long) { val f = fingers.remove(id) ?: return; finish(f, t) }

    /** The system took the touches away. Letters already typed stay; nothing new happens. */
    fun cancel() {
        for (f in fingers.values) { stop(f); if (f.popup) out.popup(null, null, 0); out.released(f.key) }
        fingers.clear()
    }

    /** A busy phone can bring the touches late, so the clock says long press though the finger had already gone. What counts is when it really lifted. */
    private fun early(f: Finger, t: Long): Boolean { if (!f.popup || f.sliding || t - f.t0 >= rules.longPressMs) return false; f.popup = false; out.popup(null, null, 0); return true }

    private fun settle(f: Finger, t: Long) {
        early(f, t); if (f.popup) { choose(f); return }
        when (f.key.act) {
            Act.CHAR -> { stop(f); if (!f.done && f.typed == null) typeChar(f); if (!f.done) endSwipe(f, t, false); f.done = true }
            Act.SPACE -> if (!f.done) { f.done = true; doSpace(f) }
            Act.ENTER -> if (!f.done) { stop(f); f.done = true; out.enter(false) }
            Act.BACKSPACE -> { stop(f); f.done = true; f.sliding = false }
            Act.LEFT, Act.RIGHT -> stop(f)
            else -> {}
        }
    }

    private fun finish(f: Finger, t: Long) {
        stop(f)
        out.released(f.key)
        early(f, t); if (f.popup) { choose(f); return }
        when (f.key.act) {
            Act.CHAR -> { if (!f.done && f.typed == null) typeChar(f); if (!f.done) endSwipe(f, t, true) }
            Act.SPACE -> if (!f.done) doSpace(f)
            Act.ENTER -> if (!f.done) out.enter(false)
            Act.SHIFT -> if (f.usedOthers && f.shiftBefore != Shift.LOCK) setShift(Shift.OFF)
            // Held while the other thumb typed: it was only borrowed, so go back.
            Act.SYMBOLS, Act.SYMBOLS2, Act.LETTERS, Act.NUMPAD -> if (f.usedOthers) goTo(f.layerBefore)
            Act.LANGUAGE, Act.EMOJI, Act.VOICE, Act.PANEL -> if (inside(f)) out.action(f.key.act)
            else -> {}
        }
    }
    private fun inside(f: Finger) = abs(f.x - f.key.cx) < f.key.w && abs(f.y - f.key.cy) < f.key.h

    private fun stop(f: Finger) { f.timer?.let { later.cancel(it) }; f.timer = null }

    private fun typeChar(f: Finger) {
        val before = out.before().takeLast(3).toString()
        val text = f.key.text
        f.typed = text
        val letter = f.board.layer == Layer.LETTERS || f.board.layer == Layer.SHIFTED
        out.type(text, f.key)
        val u = undone; undone = null
        word += Tap(f.board, f.key, f.x0, f.y0, f.hand, "", text[0], f.t0); if (word.size > 40) word.removeAt(0)
        if (letter && out.mayLearn()) {
            // Deleted one letter and typed its neighbour: the first touch was meant for the neighbour.
            if (u != null && f.t0 - u.at < 3000 && u.key.id != f.key.id && near(f.board, u.key, f.key)) { model.learn(u.board, f.key, u.x, u.y, u.hand, 2f); fixes++ }
            waiting += Tap(f.board, f.key, f.x0, f.y0, f.hand, before, text[0], f.t0)
            if (waiting.size > 40) accept(waiting.removeFirst())
        }
        if (shift == Shift.ONCE && letter) { val held = fingers.values.any { it.key.act == Act.SHIFT }; if (!held) setShift(Shift.OFF) }
    }
    private fun near(b: Board, a: Key, c: Key) = abs(a.cx - c.cx) < b.unit * 1.6f && abs(a.cy - c.cy) < b.rowHeight * 1.2f

    private fun accept(p: Tap) { model.learn(p.board, p.key, p.x, p.y, p.hand); if (p.key.act == Act.CHAR) next.learn(p.before, p.char) }

    /** When the thumb landed for the last space. A phone that is busy hands two touches over at once, and that must not make them look like one. */
    var spaceAt = 0L; private set
    private fun doSpace(f: Finger) {
        val before = out.before().takeLast(3).toString()
        spaceAt = f.t0; out.space(); word.clear()
        undone = null
        if (out.mayLearn()) {
            while (waiting.isNotEmpty()) accept(waiting.removeFirst())
            model.learn(f.board, f.key, f.x0, f.y0, f.hand); next.learn(before, ' ')
        } else waiting.clear()
        if (rules.symbolsReturn && (layer == Layer.SYMBOLS || layer == Layer.SYMBOLS2) && fingers.values.none { it.key.act == Act.SYMBOLS && !it.done }) goTo(Layer.LETTERS)
    }

    private fun forgetLastTap() { waiting.removeLastOrNull(); word.removeLastOrNull() }

    private fun eraseOne(t: Long) {
        deletes++
        val last = waiting.removeLastOrNull(); word.removeLastOrNull()
        undone = if (last != null) Tap(last.board, last.key, last.x, last.y, last.hand, last.before, last.char, t) else null
        out.delete()
    }

    private fun repeat(f: Finger) {
        f.repeats++
        waiting.clear(); word.clear(); undone = null
        if (f.repeats > 22) { out.deleteWord(); f.timer = later.post(130) { repeat(f) } }
        else { out.delete(); f.timer = later.post(rules.repeatMs) { repeat(f) } }
    }
    private fun arrow(f: Finger, d: Int) { out.moveCursor(d); f.timer = later.post(rules.repeatMs) { arrow(f, d) } }

    private fun openPopup(f: Finger) {
        f.timer = null
        if (f.done || fingers[f.id] !== f) return
        f.popup = true; f.grid = PopupGrid(f.key.alts, f.key.cx, board.width, board.unit * POPUP_STEP); f.chosen = 0
        out.popup(f.key, f.grid, 0)
    }

    private fun choose(f: Finger) {
        f.popup = false; f.done = true; f.sliding = false
        val pick = f.grid!!.options[f.chosen]
        out.popup(null, null, 0)
        if (pick == Money.CHOOSE) { if (f.typed != null) { out.swap(f.typed!!, ""); forgetLastTap() }; out.action(Act.MONEY); return }
        if (f.typed != null) { out.swap(f.typed!!, pick); forgetLastTap() } else { out.type(pick, f.key); if (shift == Shift.ONCE) setShift(Shift.OFF) }
    }

    /** A new field: nothing from the old one may be judged by what happens here. */
    fun reset() { cancel(); waiting.clear(); word.clear(); undone = null; shift = Shift.OFF; shiftAuto = false; layer = Layer.LETTERS }

    companion object { const val POPUP_STEP = 1f; /** How far a finger has to get from where it landed before it can be a swipe, in keys. */ const val SWIPE = 1.15f; const val NEXT = 0.82f }
}
