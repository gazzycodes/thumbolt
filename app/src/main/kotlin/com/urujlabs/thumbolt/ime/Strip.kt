package com.urujlabs.thumbolt.ime

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.widget.OverScroller
import com.urujlabs.thumbolt.core.Rows
import com.urujlabs.thumbolt.core.TextTools
import com.urujlabs.thumbolt.core.Trace
import com.urujlabs.thumbolt.look.Colors
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** The strip above the keys: offers when there are any, then the row for this app, with the menu and voice at the ends. */
class Strip(private val deck: Deck) : View(deck.context) {
    class Item(val code: String, val label: String?, val icon: String?, val strong: Boolean = false, val on: Boolean = false, val say: String = label ?: code, val close: (() -> Unit)? = null, val run: () -> Unit) { var x = 0f; var w = 0f }
    private val d = deck.d
    private var items: List<Item> = emptyList()
    private var ink = Ink(deck.look)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val t = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = android.graphics.Typeface.create("sans-serif-medium", 0) }
    private val r = RectF(); private val scroll = OverScroller(context); private var off = 0f; private var total = 0f
    private val slop = ViewConfiguration.get(context).scaledTouchSlop

    /** A copy made in the last minute, offered until it is used or dismissed. */
    var fresh: String? = null; set(v) { field = v; freshAt = System.currentTimeMillis(); refresh() }
    private var freshAt = 0L
    /** A copy that looked private, so it was not sent to the PC. For a minute the person can still say so. */
    var kept: String? = null; set(v) { if (v == null && field == null) return; field = v; removeCallbacks(unkeep); if (v != null) postDelayed(unkeep, 60_000); refresh() }
    private val unkeep = Runnable { kept = null }
    /** The copy that is on the PC as well. Its own offer to paste says so; where there is none, a few words do for a moment. */
    private var onPc: String? = null; private var over = false; private val unsay = Runnable { over = false; refresh() }
    fun went(t: String) { onPc = t; if (isShown) { over = true; removeCallbacks(unsay); postDelayed(unsay, 4000) }; refresh() }
    private var goneDraft: Any? = null
    private var lastWord = ""; private var wasEmpty = true

    // Voice
    class Voice(val state: String, val text: String, val level: Float)
    var voice: Voice? = null; set(v) { val was = field; field = v; if ((was == null) != (v == null)) refresh() else invalidate() }
    private val levels = FloatArray(29); private var li = 0; private var heardAt = 0L; private var gap = 80f; private var last = 0f
    /** A new session: nothing from the one before may still be standing there. */
    fun fresh() { levels.fill(0f); last = 0f; heardAt = 0; gone = null; removeCallbacks(rest) }
    /** One more moment of sound. The line slides over by one bar in the time until the next, so it moves evenly however often the phone reports. */
    fun level(x: Float) {
        val n = SystemClock.uptimeMillis(); if (heardAt > 0) gap = (gap * 0.8f + (n - heardAt).coerceIn(30, 140) * 0.2f); push(x, n); removeCallbacks(rest); postDelayed(rest, 240)
    }
    private fun push(x: Float, n: Long) { last = if (x > last) last * 0.35f + x * 0.65f else last * 0.6f + x * 0.4f; levels[li++ % levels.size] = last; heardAt = n; if (voice != null) invalidate() }
    /** Between two sentences the service goes quiet for a moment. The line then sinks to rest instead of freezing as it was. */
    private val rest: Runnable = object : Runnable { override fun run() { if (voice == null) { levels.fill(0f); return }; gap = 50f; for (i in levels.indices) levels[i] *= 0.8f; push(0f, SystemClock.uptimeMillis()); if (levels.any { it > 0.004f }) postDelayed(this, gap.toLong()) else { levels.fill(0f); invalidate() } } }
    /** Listening stopped: the line fades while the row comes back. */
    fun hush() { val v = voice; voice = null; removeCallbacks(rest); if (v != null && levels.any { it > 0.02f }) { gone = v; goneAt = SystemClock.uptimeMillis(); postInvalidateOnAnimation() } else levels.fill(0f) }
    private var gone: Voice? = null; private var goneAt = 0L
    /** For tests. */
    var drawn = 0; private set
    val loud: Float get() = levels.max()

    /** What there is to offer about words right now, and why: suggestions, a fix just made, a word tapped on. */
    var bar: List<Item> = emptyList(); private set
    var barKind = ""; private set
    private var offers = false
    fun offer(kind: String, l: List<Item>) { if (l.isEmpty() && bar.isEmpty()) return; bar = l; barKind = kind; refresh() }

    /** What kinds of things stand on the strip, without their words. */
    fun kinds() = items.take(14).joinToString(" ", "[", "]") { it.code.let { c -> if (c.startsWith("^")) "emoji" else c } } + (if (bar.isNotEmpty()) " for $barKind" else "")
    val shown: List<String> get() = (if (fixes && deck.writer.found > 0) listOf("Fix it all") else emptyList()) + items.map { it.say }
    /** Fix it all has one steady place beside the menu: a quiet outline while there is nothing to do, lit with a number when there is. */
    var fixes = false; private set
    private var litAt = 0L; private var lit = 0
    /** The middle of an item, for showing a tap on it. */
    fun placeOf(say: String): Pair<Float, Float>? = if (say == "Fix it all" && fixes) 66 * d to height / 2f else itemAt(say)?.let { leftX() + 4 * d - off + it.x + it.w / 2 to height / 2f }
    fun itemAt(say: String) = if (say == "Fix it all" && fixes) Item("!fixAll", null, "wand-sparkles", say = say) { deck.run("!fixAll") } else items.firstOrNull { it.say == say }

    /** After each letter: only the parts that depend on the text are looked at again. */
    fun typed() {
        val e = deck.editor; val empty = e.tail.isEmpty() && e.selStart == 0; val w = if (deck.settings.shortcuts.isNotEmpty()) TextTools.wordBefore(e.tail) else ""
        if (empty != wasEmpty || w != lastWord) { if (empty != wasEmpty || needsWord(w) || needsWord(lastWord)) { wasEmpty = empty; lastWord = w; refresh() } else lastWord = w }
    }
    private fun needsWord(w: String) = w.isNotEmpty() && deck.settings.shortcuts.any { it.trigger == w }

    /** Nothing old is ever put in by itself. It is offered for a few seconds, goes when typing starts, and is not offered again. */
    /** Some phones close and open the keyboard again in a blink. An offer nobody could have seen was none. */
    private var offeredAt = 0L
    private var offered: com.urujlabs.thumbolt.core.Memory.Draft? = null
    private fun pass(d: com.urujlabs.thumbolt.core.Memory.Draft) { goneDraft = d; deck.memory.asked(d); offered = null; removeCallbacks(tired); refresh() }
    /** A dot on Drafts: something unsent waits there. */
    var waiting = false; private set
    private val tired = Runnable { offered?.let { pass(it) } }
    fun hidden() { offered?.let { if (SystemClock.uptimeMillis() - offeredAt > 1200 && (isShown || items.any { it.code == "draft" })) { goneDraft = it; deck.memory.asked(it) } }; offered = null; removeCallbacks(tired) }
    fun refresh() {
        flagged = !deck.host.preview && Recorder.button(deck.settings)
        ink = Ink(deck.trying ?: deck.look); val s = deck.settings; val m = deck.memory; val e = deck.editor; val out = ArrayList<Item>()
        wasEmpty = e.tail.isEmpty() && e.selStart == 0; offers = false
        fixes = deck.host.writes && deck.openPanel == null && voice == null && deck.writer.canFix; val n = if (fixes) deck.writer.found else 0; if (n > 0 && lit == 0) litAt = SystemClock.uptimeMillis(); lit = n
        if (deck.openPanel != null) {
            for ((n, i, say) in Panels.TABS) out += Item(n, null, i, on = deck.openPanel == n, say = say) { if (deck.openPanel != n) deck.open(n) }
        } else if (voice == null) {
            if (e.kind == Rows.Field.PASSWORD || e.secret && !e.timed) out += Item("private", "Private field, nothing is kept", "shield", say = "Private field") {}
            else if (!deck.host.preview) {
                if (s.flag("historyPaused") && s.pick("history") in setOf("all", "unsent")) out += Item("paused", "Not saving", "eye-off", strong = true, say = "Not saving, tap to save again") { s.set("historyPaused", false); refresh() }
                val dr = if (s.on("draftOffer") && s.on("drafts") && wasEmpty) m.draftFor(e.app, e.field)?.takeIf { it !== goneDraft } else null
                if (dr != null) out += Item("draft", if (Rows.kind(e.app, e.kind == Rows.Field.RAW).let { it == Rows.Kind.CHAT || it == Rows.Kind.SOCIAL }) "“${short(dr.text)}” from an earlier chat" else "Put back “${short(dr.text)}”", "file-pen-line", say = "Put back draft", close = { pass(dr) }) { m.asked(dr); goneDraft = dr; offered = null; removeCallbacks(tired); m.writing = dr.id; deck.insert(dr.text); refresh() }
                if (dr !== offered) { val o = offered; if (o != null && !wasEmpty) m.asked(o); offered = dr; offeredAt = SystemClock.uptimeMillis(); removeCallbacks(tired); if (dr != null) postDelayed(tired, 8000) }
                val f = fresh; if (f != null && bar.isEmpty() && System.currentTimeMillis() - freshAt < 60_000 && s.on("copyOffer")) { val code = TextTools.code(f); val too = f == onPc; out += Item("fresh", (if (code != null) "Code $code" else "Paste “${short(f, if (too) 12 else if (kept != null) 8 else 22)}”") + if (too) ", on PC too" else "", if (too) "monitor-check" else "clipboard-paste", strong = true, say = "Paste new copy", close = { fresh = null }) { deck.insert(code ?: f); fresh = null } }
                if (bar.isEmpty()) {
                    val k = kept; if (k != null) out += Item("kept", "Send to PC?", "monitor-off", say = "Looks private, not sent to the PC. Send it") { kept = null; deck.host.toPc(k) }
                    else if (over && out.none { it.code == "fresh" }) out += Item("went", if (Pc.name.isNotEmpty()) "On ${short(Pc.name)}" else "On your PC", "monitor-check", say = "Copied to the PC") { over = false; removeCallbacks(unsay); refresh() }
                }
                val w = lastWord; if (w.isNotEmpty()) {
                    s.shortcuts.firstOrNull { it.trigger == w }?.let { sc -> out += Item("shortcut", short(sc.text), "zap", strong = true, say = "Shortcut ${sc.trigger}") { deck.editor.replace(w.length, sc.fill(m.copies.firstOrNull()?.text ?: "")); deck.host.edited(); lastWord = ""; refresh() } }
                }
                // Behind what is only there for a moment, so a new install doesn't hide a fresh copy or the question about it.
                if (!s.flag("toured")) out += Item("tour", "New here? Take a tour", "graduation-cap", strong = true, close = { s.set("toured", true); refresh() }) { deck.open("guide") }
            }
            // One clear order: a shortcut that was just spelled out, else what there is to say about the word, then the tools.
            offers = bar.isNotEmpty() && out.isEmpty(); if (offers || barKind != "words" && barKind != "next") out += bar
            // On the symbols page, until someone has seen it once: where the money symbols are chosen.
            if (!deck.host.preview && !s.flag("moneyTold") && (deck.pipe.layer == com.urujlabs.thumbolt.core.Layer.SYMBOLS || deck.pipe.layer == com.urujlabs.thumbolt.core.Layer.SYMBOLS2)) out += Item("money", s.money.take(2).joinToString(" ") + "  Choose yours", "coins", say = "Choose your money symbols", close = { s.set("moneyTold", true); refresh() }) { s.set("moneyTold", true); deck.open("money") }
            // The tools stay in the same line, right behind what is offered.
            if (!e.numeric) for (code in Rows.forField(e.app, e.kind, s::row)) {
                if (code == "*emoji") { for (x in (m.recentEmoji.ifEmpty { listOf("😂", "❤️", "👍", "🔥", "🙏") }).take(5)) out += Item("^$x", x, null, say = "Emoji $x") { deck.run("^$x") }; continue }
                if (code == "!fixAll" && deck.host.writes) continue // It has its own place.
                val doing = if (code.startsWith("!")) Rows.DOING[code.drop(1)] else null
                if (code.startsWith("!") && doing == null) continue
                val on = code == "!ctrl" && e.ctrl || code == "!alt" && e.alt
                out += Item(code, if (doing != null) doing.label else code.drop(1).trim().ifEmpty { "␣" }, doing?.icon, on = on, say = doing?.title ?: "Type ${code.drop(1)}") { deck.run(code) }
            }
        }
        waiting = !deck.host.preview && s.on("drafts") && m.drafts.any { it.how == 0 && !it.asked && it.id != m.writing && System.currentTimeMillis() - it.at < com.urujlabs.thumbolt.core.Memory.DAY }
        val same = out.map { it.code } == items.map { it.code }; if (!same || bar.isNotEmpty()) changedAt = SystemClock.uptimeMillis()
        items = out; layoutItems(); if (!same) { off = 0f; scroll.forceFinished(true) }
        invalidate()
    }
    private fun short(s: String, most: Int = 22) = s.trim().replace('\n', ' ').let { if (it.length > most) it.take(most - 1).trimEnd() + "…" else it }

    private fun layoutItems() {
        var x = 0f; val gap = 6 * d
        for (i in items) { i.x = x; i.w = width(i); x += i.w + gap }
        total = max(0f, x - gap)
        // Words get three equal places, always the same ones, and emoji sit at the end of them. The tools wait just outside.
        if (barKind == "words" && offers && voice == null && deck.openPanel == null && width > 0) {
            val n = bar.size; val em = bar.count { it.code.startsWith("^") }; val room = rightX() - leftX() - 8 * d; val each = 44 * d; val w = (room - em * (each + gap) - 2 * gap) / 3; var px = 0f
            if (n > em) { for (k in 0 until n) { val i = items[k]; if (i.code.startsWith("^")) { if (px < 3 * (w + gap)) px = 3 * (w + gap); i.w = each } else i.w = w; i.x = px; px += i.w + gap } ; px = max(px, room + gap); for (k in n until items.size) { items[k].x = px; px += items[k].w + gap }; total = px - gap; return }
        }
        // A short row spreads out over the space there is instead of huddling on one side.
        val room = rightX() - leftX() - 8 * d
        if (items.isNotEmpty() && total < room && items.none { it.strong } && width > 0) { val add = min((room - total) / items.size, 34 * d); var nx = 0f; for (i in items) { i.x = nx; i.w += add; nx += i.w + gap }; total = nx - gap; val lead = (room - total) / 2; if (lead > 0) { for (i in items) i.x += lead; } }
    }
    private fun width(i: Item): Float { t.textSize = size(i); var w = if (i.icon != null) 20 * d else 0f; if (i.label != null) w += t.measureText(i.label) + if (i.icon != null) 6 * d else 0f; if (i.close != null) w += 26 * d; return max(w + 20 * d, 38 * d) }
    private fun size(i: Item) = if (i.code.startsWith("^")) 19 * d else if (i.label != null && i.label.length <= 2) 17 * d else 14 * d
    private fun leftX() = (if (fixes) 88 else 48) * d
    private fun rightX() = width - (if (flagged) 88 else 48) * d
    /** While we develop: a flag that marks the moment something was odd. */
    private var flagged = false
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { layoutItems() }

    override fun onDraw(c: Canvas) {
        drawn++; val h = height.toFloat(); val v = voice
        end(c, if (deck.openPanel != null) "keyboard" else "layout-grid", 24 * d, pressed == -1, deck.openPanel != null)
        end(c, if (v != null) "x" else "mic", width - 24 * d, pressed == -2, v != null)
        if (fixes) wand(c)
        if (flagged) end(c, "flag", width - 66 * d, pressed == -3, false)
        if (v != null && deck.openPanel == null) { drawVoice(c, v); return }
        val g = gone; var seen = 255
        if (g != null) { val k = (SystemClock.uptimeMillis() - goneAt) / 260f; if (k >= 1f || deck.openPanel != null) { gone = null; levels.fill(0f) } else { bars(c, 1 - k); seen = (255 * k).toInt(); postInvalidateOnAnimation() } }
        if (seen < 255) c.saveLayerAlpha(leftX(), 0f, rightX(), h, seen) else c.save(); c.clipRect(leftX(), 0f, rightX(), h); c.translate(leftX() + 4 * d - off, 0f)
        for ((k, i) in items.withIndex()) {
            if (i.x + i.w < off - 9 * d || i.x > off + rightX() - leftX()) continue
            r.set(i.x, 6 * d, i.x + i.w, h - 6 * d); val q = r.height() / 2; val strong = i.strong || i.on
            p.style = Paint.Style.FILL; p.color = if (strong) ink.accent else Colors.a(ink.high, 0.82f); if (pressed == k) p.color = Colors.mix(ink.high, ink.accent, 0.55f); c.drawRoundRect(r, q, q, p)
            if (!strong) { p.style = Paint.Style.STROKE; p.strokeWidth = d; p.color = Colors.a(ink.line, 0.9f); c.drawRoundRect(r, q, q, p); p.style = Paint.Style.FILL }
            val fg = if (strong) ink.onAccent else ink.text; var x0 = i.x + 10 * d; val x1 = i.x + i.w - 10 * d - if (i.close != null) 26 * d else 0f
            if (i.code == "!drafts" && waiting) { p.color = ink.accent; c.drawCircle(i.x + i.w - 9 * d, 11 * d, 3.6f * d, p) }
            t.textSize = size(i); t.color = fg; p.color = fg
            val lw = if (i.label != null) t.measureText(i.label) else 0f; val content = lw + (if (i.icon != null) 20 * d + (if (i.label != null) 6 * d else 0f) else 0f); x0 = max(x0, (x0 + x1 - content) / 2)
            if (i.icon != null) { Icons.draw(c, i.icon, x0 + 10 * d, h / 2, 19 * d, p); x0 += 20 * d + 6 * d }
            if (i.label != null) { val most = x1 - x0; if (lw > most) t.textSize *= most / lw; c.drawText(i.label, x0 + min(lw, most) / 2, h / 2 - (t.ascent() + t.descent()) / 2, t) }
            if (i.close != null) { p.color = Colors.a(fg, 0.35f); c.drawRect(i.x + i.w - 31 * d, 14 * d, i.x + i.w - 30 * d, h - 14 * d, p); p.color = fg; Icons.draw(c, "x", i.x + i.w - 16 * d, h / 2, 15 * d, p, 2.4f) }
        }
        c.restore()
    }
    private fun wand(c: Canvas) {
        val x = 66 * d; val y = height / 2f; val on = lit > 0; val age = (SystemClock.uptimeMillis() - litAt) / 320f; val pop = if (on && age < 1f && deck.settings.num("effects") > 0f) { postInvalidateOnAnimation(); 1f + 0.16f * kotlin.math.sin(age * Math.PI).toFloat() } else 1f
        val q = 17 * d * pop; p.style = Paint.Style.FILL; p.color = if (pressed == -4) Colors.mix(ink.high, ink.accent, 0.55f) else if (on) ink.accent else Colors.a(ink.high, 0.45f); c.drawCircle(x, y, q, p)
        if (!on) { p.style = Paint.Style.STROKE; p.strokeWidth = d; p.color = Colors.a(ink.line, 0.9f); c.drawCircle(x, y, q, p); p.style = Paint.Style.FILL }
        p.color = if (on) ink.onAccent else ink.soft; Icons.draw(c, "wand-sparkles", x, y, 18 * d * pop, p)
        if (on) { // The number sits on the rim, as a badge does.
            val s = if (lit > 99) "99" else lit.toString(); t.textSize = 11 * d; val w = max(15 * d, t.measureText(s) + 7 * d); r.set(x + 13 * d - w / 2, 3 * d, x + 13 * d + w / 2, 18 * d); p.color = ink.text; c.drawRoundRect(r, 7.5f * d, 7.5f * d, p); t.color = if (Colors.light(ink.text) > 0.5f) 0xFF101014.toInt() else 0xFFFFFFFF.toInt(); c.drawText(s, r.centerX(), r.centerY() - (t.ascent() + t.descent()) / 2, t)
        }
    }
    private fun end(c: Canvas, icon: String, x: Float, down: Boolean, lit: Boolean) {
        val y = height / 2f; p.style = Paint.Style.FILL; p.color = if (lit) ink.accent else if (down) Colors.mix(ink.high, ink.accent, 0.55f) else Colors.a(ink.high, 0.82f); c.drawCircle(x, y, 17 * d, p)
        if (!lit) { p.style = Paint.Style.STROKE; p.strokeWidth = d; p.color = Colors.a(ink.line, 0.9f); c.drawCircle(x, y, 17 * d, p) }
        p.color = if (lit) ink.onAccent else ink.accent; Icons.draw(c, icon, x, y, 19 * d, p)
    }
    private fun bars(c: Canvas, k: Float) {
        val h = height.toFloat(); val x0 = leftX() + 4 * d; val bw = 3 * d; val step = bw + 1.6f * d; val n = levels.size - 1; val f = ((SystemClock.uptimeMillis() - heardAt) / gap).coerceIn(0f, 1f)
        c.save(); c.clipRect(x0, 0f, x0 + n * step, h); p.style = Paint.Style.FILL
        for (i in 0..n) { val a = levels[(li + i) % levels.size]; val x = x0 + (i - f) * step; val edge = (if (i == 0) 1 - f else 1f) * (if (i == n) f else 1f); val hh = (3 + 26 * a * (if (i == n) f else 1f)) * d / 2 * (0.4f + 0.6f * k); p.color = Colors.a(Colors.mix(ink.accent, deck.look.c("accent2"), i / n.toFloat()), k * edge); r.set(x, h / 2 - hh, x + bw, h / 2 + hh); c.drawRoundRect(r, bw / 2, bw / 2, p) }
        c.restore()
    }
    /** A live line of sound. It moves only when the microphone reports something new. */
    private fun drawVoice(c: Canvas, v: Voice) {
        val h = height.toFloat(); val x0 = leftX() + 4 * d; val bw = 3 * d; val n = levels.size - 1
        val live = v.text.isNotEmpty() || v.state.startsWith("Listening") // Anything else is a message, and gets the whole width.
        if (live) { bars(c, 1f); if (SystemClock.uptimeMillis() - heardAt < gap && levels.any { it > 0.004f }) postInvalidateOnAnimation() }
        val tx = if (live) x0 + n * (bw + 1.6f * d) + 8 * d else x0 + 8 * d; val room = rightX() - tx - 4 * d; t.textAlign = Paint.Align.LEFT; t.textSize = 14 * d; t.color = if (live && v.text.isEmpty()) ink.soft else ink.text
        var s = v.text.ifEmpty { v.state }; if (t.measureText(s) > room && v.text.isEmpty()) while (s.length > 3 && t.measureText("$s…") > room) s = s.dropLast(1)
        while (s.length > 1 && t.measureText(s) > room) s = s.drop(1)
        c.drawText(s, tx, h / 2 - (t.ascent() + t.descent()) / 2, t); t.textAlign = Paint.Align.CENTER
    }

    // ---- touch
    /** What is offered changed right before the thumb came down, so this tap was meant for something else. It does nothing. */
    private var early = false; private var changedAt = 0L
    private var pressed = -9; private var x0 = 0f; private var o0 = 0f; private var dragging = false; private var vt: VelocityTracker? = null
    private val long = Runnable { if (pressed == -4 && !dragging) { pressed = -9; deck.feel.touch(true); invalidate(); deck.host.act("page:fixall") } else if (pressed >= 0 && !dragging) { val i = items.getOrNull(pressed) ?: return@Runnable; if (!i.strong && deck.openPanel == null) { pressed = -9; deck.feel.touch(true); invalidate(); deck.host.act("editRow") } } }
    private fun hit(x: Float): Int = if (x < 46 * d) -1 else if (fixes && x < 87 * d) -4 else if (x > width - 46 * d) -2 else if (flagged && x > width - 88 * d) -3 else items.indexOfFirst { val a = leftX() + 4 * d - off + it.x; x >= a - 3 * d && x <= a + it.w + 3 * d }.let { if (it < 0) -9 else it }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { early = e.eventTime - changedAt < 160 && (bar.isNotEmpty() ); scroll.forceFinished(true); pressed = hit(e.x); x0 = e.x; o0 = off; dragging = false; vt = VelocityTracker.obtain().also { it.addMovement(e) }; if (pressed >= 0 || pressed == -4) postDelayed(long, 450); invalidate() }
            MotionEvent.ACTION_MOVE -> { vt?.addMovement(e); if (!dragging && abs(e.x - x0) > slop && maxOff() > 0) { dragging = true; pressed = -9; removeCallbacks(long) }; if (dragging) { off = (o0 + x0 - e.x).coerceIn(0f, maxOff()); invalidate() } }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(long)
                if (dragging) { vt?.let { it.computeCurrentVelocity(1000); scroll.fling(off.toInt(), 0, -it.xVelocity.toInt(), 0, 0, maxOff().toInt(), 0, 0); postInvalidateOnAnimation() } }
                else { val k = pressed; if (k != -9 && k == hit(e.x) && !(early && k >= 0)) tap(k, e.x) }
                pressed = -9; vt?.recycle(); vt = null; invalidate()
            }
            MotionEvent.ACTION_CANCEL -> { removeCallbacks(long); pressed = -9; vt?.recycle(); vt = null; invalidate() }
        }
        return true
    }
    private fun tap(k: Int, x: Float) {
        performClick(); deck.feel.touch(); Trace.note("strip") { when (k) { -1 -> "menu"; -2 -> "voice"; -3 -> "flag"; -4 -> "fix all, $lit"; else -> items.getOrNull(k)?.code?.let { if (it.startsWith("^")) "emoji" else if (it.startsWith("=")) "sign" else it } ?: "empty" } + " at ${(x / d).toInt()}" }
        when (k) {
            -3 -> deck.host.act("odd")
            -4 -> deck.run("!fixAll")
            -1 -> if (deck.openPanel != null) deck.closePanel() else deck.open("home")
            -2 -> { if (deck.openPanel != null) deck.closePanel(); deck.host.act("voice") }
            else -> { val i = items.getOrNull(k) ?: return; val right = leftX() + 4 * d - off + i.x + i.w; if (i.close != null && x > right - 32 * d) i.close.invoke() else i.run() }
        }
    }
    override fun performClick(): Boolean { super.performClick(); return true }
    private fun maxOff() = max(0f, total + 8 * d - (rightX() - leftX()))
    override fun computeScroll() { if (scroll.computeScrollOffset()) { off = scroll.currX.toFloat(); postInvalidateOnAnimation() } }
}
