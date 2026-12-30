package com.urujlabs.thumbolt.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.os.SystemClock
import android.text.Editable
import android.text.InputType
import android.text.Layout
import android.text.SpannableString
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.urujlabs.thumbolt.core.*
import com.urujlabs.thumbolt.ime.*
import com.urujlabs.thumbolt.look.Colors
import org.json.JSONArray
import org.json.JSONObject
import java.text.BreakIterator

/** The line to type, colored as it is typed: still to come, right, wrong, left out, and where something was too much. */
class RaceView(c: Context, private val ink: Ink) : View(c) {
    private val d = resources.displayMetrics.density; private val tp = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { textSize = 20 * resources.displayMetrics.scaledDensity; color = ink.soft }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val r = RectF(); private var lay: StaticLayout? = null; private var text = SpannableString(""); private var race: Race? = null
    /** Letters that are drawn as one, so a sign and its vowel get one color. */
    private var groups = IntArray(0)
    /** Of a long text only a few lines show, and they move up as it is typed. At the end all of it shows. */
    private var top = 0f; private var roll: ValueAnimator? = null; private val shown get() = lay.let { if (it == null) 0 else if (over || it.lineCount <= LINES) it.height else it.getLineTop(LINES) }
    private var cx = 0f; private var cy = 0f; private var glide: ValueAnimator? = null; private var over = false
    private val ahead = Colors.mix(ink.text, ink.card, 0.5f).let { if (Colors.contrast(it, ink.card) >= 3.6) it else ink.soft }
    fun start(x: Race) { race = x; over = false; val b = BreakIterator.getCharacterInstance(); b.setText(x.line); val g = ArrayList<Int>(); var i = b.first(); while (i != BreakIterator.DONE) { g += i; i = b.next() }; groups = g.toIntArray(); glide?.cancel(); roll?.cancel(); top = 0f; lay = null; cx = -1f; paint(); requestLayout() }
    fun finish() { over = true; roll?.cancel(); top = 0f; paint(); requestLayout() }
    fun paint() {
        val x = race ?: return; val s = SpannableString(x.line); var from = 0; var was = 0; var any = false
        fun put(a: Int, b: Int, c: Int) { if (b > a && c != 0) s.setSpan(ForegroundColorSpan(c), a, b, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
        for (k in 0 until groups.size - 1) { val a = groups[k]; val m = (a until groups[k + 1]).map { x.marks[it] }; val c = if (m.all { it == Race.Mark.RIGHT }) ink.text else if (m.any { it == Race.Mark.WRONG || it == Race.Mark.MISSED }) ink.warm else ahead; if (!any) { was = c; from = a; any = true } else if (c != was) { put(from, a, was); from = a; was = c } }
        put(from, x.line.length, was); text = s; val l = lay; if (l != null) { lay = make(l.width); move() }; invalidate()
    }
    private fun make(w: Int) = StaticLayout.Builder.obtain(text, 0, text.length, tp, w).setLineSpacing(0f, 1.32f).setIncludePad(true).setAlignment(Layout.Alignment.ALIGN_NORMAL).build()
    override fun onMeasure(ws: Int, hs: Int) { val w = MeasureSpec.getSize(ws); val inner = (w - paddingLeft - paddingRight).coerceAtLeast(1); if (lay?.width != inner) { lay = make(inner); post { move() } }; setMeasuredDimension(w, shown + paddingTop + paddingBottom) }
    /** Where the next letter goes. It slides there, and rests when the thumbs do. */
    private fun move() {
        val l = lay ?: return; val x = race ?: return; val at = x.reached; val line = l.getLineForOffset(at); val nx = l.getPrimaryHorizontal(at); val ny = l.getLineTop(line).toFloat(); glide?.cancel()
        if (cx < 0 || ny != cy) { cx = nx; cy = ny; invalidate() } else glide = ValueAnimator.ofFloat(cx, nx).apply { duration = 70; addUpdateListener { cx = it.animatedValue as Float; invalidate() }; start() }
        if (over) return; val want = l.getLineTop((line - 1).coerceIn(0, (l.lineCount - LINES).coerceAtLeast(0))).toFloat(); if (want != goal || top != want && roll?.isRunning != true) { goal = want; roll?.cancel(); if (cx < 0 || !isAttachedToWindow) top = want else roll = ValueAnimator.ofFloat(top, want).apply { duration = 170; addUpdateListener { top = it.animatedValue as Float; invalidate() }; start() } }
        if (isAttachedToWindow) requestRectangleOnScreen(Rect(0, (l.getLineTop(line) - want).toInt(), width, (l.getLineBottom(line) - want).toInt() + paddingTop + paddingBottom), false)
    }
    override fun onDraw(c: Canvas) {
        val l = lay ?: return; val x = race ?: return; c.save(); c.clipRect(0f, paddingTop - 2 * d, width.toFloat(), height - paddingBottom + 2 * d); c.translate(paddingLeft.toFloat(), paddingTop - top)
        // A soft ground behind what went wrong, so it is seen without telling colors apart. A space has nothing else to show.
        var i = 0; while (i < x.line.length) { val m = x.marks[i]; if (m != Race.Mark.WRONG && m != Race.Mark.MISSED) { i++; continue }; var e = i; val n = l.getLineForOffset(i); while (e < x.line.length && x.marks[e] == m && l.getLineForOffset(e) == n) e++
            val a = l.getPrimaryHorizontal(i); val b = if (e < x.line.length && l.getLineForOffset(e) == n) l.getPrimaryHorizontal(e) else if (l.getParagraphDirection(n) > 0) l.getLineRight(n).coerceAtLeast(a + 5 * d) else l.getLineLeft(n)
            r.set(minOf(a, b), l.getLineBaseline(n) + tp.ascent() * 0.98f, maxOf(a, b), l.getLineBaseline(n) + 5.5f * d); p.style = Paint.Style.FILL; p.color = Colors.a(ink.warm, if (m == Race.Mark.WRONG) 0.24f else 0.12f); c.drawRoundRect(r, 4 * d, 4 * d, p)
            p.color = ink.warm; val y = r.bottom - d; if (m == Race.Mark.WRONG) c.drawRect(r.left, y - d, r.right, y + d * 0.6f, p) else { var q = r.left; while (q < r.right) { c.drawRect(q, y - d, minOf(q + 3 * d, r.right), y + d * 0.6f, p); q += 5 * d } }; i = e }
        l.draw(c)
        // Something too much: a small mark between the letters where it went in.
        for (k in 0..x.line.length) if (x.extra[k] != null) { val n = l.getLineForOffset(k); val a = l.getPrimaryHorizontal(k); val y = l.getLineBaseline(n) + 1.5f * d; p.color = ink.warm; p.style = Paint.Style.FILL; val w = android.graphics.Path(); w.moveTo(a, y); w.lineTo(a - 4 * d, y + 6 * d); w.lineTo(a + 4 * d, y + 6 * d); w.close(); c.drawPath(w, p) }
        if (!over && cx >= 0) { val n = l.getLineForVertical(cy.toInt() + 1); p.color = ink.accent; r.set(cx - 1.2f * d, l.getLineBaseline(n) + tp.ascent() * 0.95f, cx + 1.2f * d, l.getLineBaseline(n) + tp.descent()); c.drawRoundRect(r, d, d, p) }
        c.restore()
    }
    private var goal = 0f
    override fun onDetachedFromWindow() { glide?.cancel(); roll?.cancel(); super.onDetachedFromWindow() }
}

private const val LINES = 5

/** A field whose cursor always stands at the end, because a race only goes forward. */
private class RaceBox(c: Context) : EditText(c) {
    var racing = true
    override fun onSelectionChanged(a: Int, b: Int) { super.onSelectionChanged(a, b); val n = text?.length ?: 0; if (racing && (a != n || b != n)) post { val m = text.length; if (racing && (selectionStart != m || selectionEnd != m)) setSelection(m) } }
    override fun onTextContextMenuItem(id: Int) = if (racing) true else super.onTextContextMenuItem(id)
    /** Android takes the done key away from any box with more than one line. Here enter ends a line and brings the next one. */
    override fun onCreateInputConnection(o: EditorInfo): android.view.inputmethod.InputConnection? = super.onCreateInputConnection(o)?.also { if (racing) o.imeOptions = o.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION.inv() }
}

/**
 * Times typing with whichever keyboard is on. It shows every mistake while it happens, always comes to an end, and
 * then says which words went wrong and how. What counts is the person's own choice, and only like is compared with like.
 */
class SpeedPage(a: MainActivity) : Page(a) {
    override val title = "Speed test"; override val card = "speed"
    override fun actions() = listOf(kit.iconButton("keyboard", "Switch keyboard", ink.accent, 44, ink.card) { app.pickKeyboard() })

    private class R(val kb: String, val wpm: Float, val exact: Float, val kind: String?)
    private fun results(): List<R> = try { JSONArray(s.text("speed", "[]")).let { a -> List(a.length()) { val o = a.getJSONObject(it); R(o.getString("k"), o.getDouble("w").toFloat(), o.optDouble("a", -1.0).toFloat(), o.optString("c").ifEmpty { null }) } } } catch (_: Exception) { emptyList() }
    private val free get() = s.pick("speedText") == "free"; private val byWord get() = s.pick("speedText") == "words"
    /** Languages of this person that words can be had in. */
    private val langs: List<String> by lazy { s.languages.map { it.substringBefore('-') }.distinct().filter { it == "en" || Emoji.names(app, it).isNotEmpty() }.ifEmpty { listOf("en") } }
    private var lang = ""
    private var open = false
    private fun kind() = if (free) "free" + (if (s.on("speedHelp")) "+help" else "") else listOf(s.pick("speedText"), s.pick("speedLevel"), if (byWord) lang else "en").joinToString("/") + listOf("speedMarks" to "marks", "speedCaps" to "caps", "speedDigits" to "digits", "speedHelp" to "help").filter { s.on(it.first) }.joinToString("") { "+" + it.second }
    private fun told(): String = if (free) "Typing freely" else ((if (byWord) "Words, " else "Sentences, ") + s.pick("speedLevel") + ", " + listOf("speedMarks" to "punctuation", "speedCaps" to "capitals", "speedDigits" to "numbers").let { l -> val on = l.filter { s.on(it.first) }.map { it.second }; if (on.isEmpty()) "small letters only" else "with " + (if (on.size > 1) on.dropLast(1).joinToString(", ") + " and " else "") + on.last() }) + if (s.on("speedHelp")) ", autocorrect on" else ""

    private var race = Race("a b"); private var t0 = 0L; private var last = 0L; private var done = false; private var made = 0; private var quiet = false; private var doneAt = 0L
    private lateinit var view: RaceView; private lateinit var pad: RaceBox; private lateinit var card0: FrameLayout; private lateinit var picks: LinearLayout; private lateinit var under: LinearLayout; private lateinit var table: LinearLayout
    private lateinit var big: TextView; private lateinit var small: TextView; private lateinit var say: TextView; private lateinit var next: FrameLayout

    override fun body(): View {
        if (lang !in langs) lang = langs[0]
        view = RaceView(app, ink).apply { setPadding(kit.dp(18), kit.dp(14), kit.dp(18), kit.dp(14)); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        pad = RaceBox(app).apply { background = ColorDrawable(0); setPadding(kit.dp(18), kit.dp(14), kit.dp(18), kit.dp(14)); gravity = Gravity.TOP; privateImeOptions = Editor.TIMED; textSize = 17f; setHintTextColor(ink.soft)
            addTextChangedListener(object : TextWatcher { private var gone = 0
                override fun beforeTextChanged(x: CharSequence?, st: Int, c: Int, n: Int) { gone = (c - n).coerceAtLeast(0) }
                override fun onTextChanged(x: CharSequence?, st: Int, b: Int, c: Int) { if (!quiet && !done && c > b) made += c - b }
                override fun afterTextChanged(e: Editable) { if (!quiet) typed(e) } })
            setOnEditorActionListener { _, _, _ -> enter(); true } }
        card0 = FrameLayout(app).apply { addView(view, FrameLayout.LayoutParams(-1, -2)); addView(pad, FrameLayout.LayoutParams(-1, -1)) }
        big = kit.text("0", 40, ink.accent, true); small = kit.text("words a minute", 14, ink.soft); say = kit.text("", 15, ink.soft).apply { minHeight = kit.dp(22); accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }; next = FrameLayout(app)
        picks = column(); under = column(); table = column(); fresh(false); choices(); averages()
        pad.post { if (pad.isAttachedToWindow) { pad.requestFocus(); app.keys(pad) } }
        return col(picks, card0, say, kit.row(big, small.grow(), next, gap = 12), under, table, gap = 12)
    }
    /** Ends a line that is as good as done, and after that brings the next one. */
    private fun enter() { if (done) { if (SystemClock.uptimeMillis() - doneAt > 700) { open = false; choices(); fresh() } } else if (free || race.nearEnd) finish() }
    private fun column() = LinearLayout(app).apply { orientation = LinearLayout.VERTICAL }
    private fun LinearLayout.fill(vararg v: View, gap: Int = 10) { removeAllViews(); v.forEachIndexed { i, x -> addView(x, LinearLayout.LayoutParams(-1, -2).apply { if (i > 0) topMargin = kit.dp(gap) }) } }

    /** What counts. Changed right here, with the keyboard staying where it is. */
    private fun choices() {
        fun pick(k: String) = Settings.SPEC[k]!!.options.map { (v, n) -> kit.chip(n, s.pick(k) == v) { s.set(k, v); renew() } }
        fun flip(k: String, n: String) = kit.chip(n, s.on(k), if (s.on(k)) "check" else "plus") { s.set(k, !s.on(k)); renew() }
        val rows = ArrayList<View>(); rows += kit.wrap(pick("speedText") + if (byWord && langs.size > 1) langs.map { l -> kit.chip(Langs.get(l).name, lang == l, "languages") { lang = l; renew() } } else emptyList())
        if (!free) { rows += kit.wrap(listOf(flip("speedMarks", "Punctuation"), flip("speedCaps", "Capitals"), flip("speedDigits", "Numbers"))); rows += kit.wrap(pick("speedLevel") + pick("speedLength")) }
        rows += kit.wrap(listOf(flip("speedHelp", "Autocorrect helps")))
        // One line that says what counts, and opens to change it. The text and the keys then fit on one screen.
        val row = kit.row(Icon(app, "sliders-horizontal", ink.accent, 20), kit.col(kit.text(told(), 15, bold = true), kit.text(if (open) "Tap to close" else "Tap to choose what counts", 13, ink.soft), gap = 0).grow(), Icon(app, if (open) "chevron-down" else "chevron-right", ink.soft, 20), gap = 12).apply { setPadding(kit.dp(14), kit.dp(9), kit.dp(12), kit.dp(9)); background = kit.press(ink.card, 18, ink.line); tap("What counts. " + told()) { open = !open; choices() } }
        picks.fill(row, *(if (open) rows.toTypedArray() else emptyArray()), gap = 8)
    }
    private fun renew() { fresh(); choices(); averages() }

    /** A new line, or the same one again. */
    private fun fresh(show: Boolean = true, again: Boolean = false) {
        val was = race.line; quiet = true; pad.setText(""); quiet = false; t0 = 0; last = 0; made = 0; done = false; pad.removeCallbacks(rest); val help = s.on("speedHelp")
        race = Race(if (again) was else if (free) "a b" else RaceText.make(RaceText.Want(byWord, s.on("speedMarks"), s.on("speedCaps"), s.on("speedDigits"), s.pick("speedLevel"), s.pick("speedLength"), if (byWord) lang else "en"), if (byWord && lang != "en") pool(lang) else emptyList()))
        view.visibility = if (free) View.GONE else View.VISIBLE; val turned = pad.racing == free; pad.racing = !free; pad.isCursorVisible = free; pad.isLongClickable = free; card0.background = kit.shape(if (free) ink.high else ink.card, 20, ink.line); pad.minLines = if (free) 4 else 1
        pad.setTextColor(if (free) ink.text else Color.TRANSPARENT); pad.setHintTextColor(if (free) ink.soft else Color.TRANSPARENT); pad.hint = if (free) "Type anything, in any language" else "Type the line above"; pad.contentDescription = if (free) null else "Type this: ${race.line}"
        val t = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or (if (help) InputType.TYPE_TEXT_FLAG_AUTO_CORRECT else InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) or (if (free || s.on("speedCaps")) InputType.TYPE_TEXT_FLAG_CAP_SENTENCES else 0)
        if (pad.inputType != t || pad.imeOptions == 0 || turned) { pad.setRawInputType(t); pad.imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or EditorInfo.IME_FLAG_NO_FULLSCREEN or EditorInfo.IME_FLAG_NO_EXTRACT_UI; if (show) (app.getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).restartInput(pad) }
        say.visibility = View.VISIBLE; if (!free) view.start(race); under.removeAllViews(); picks.animate().cancel(); picks.alpha = 1f; score(); button(); if (show) pad.requestFocus()
    }
    /** Common words of a language nobody wrote sentences in: taken from the names of emoji, so there is nothing rude among them. */
    private fun pool(l: String): List<String> {
        val list = Files.words.lists.firstOrNull { it.first == l }?.second; Emoji.load(app); val names = Emoji.names(app, l); fun parts(x: String) = x.lowercase().split(' ').map { it.trim(',', ':', '.', '(', ')', '-') }
        // Nobody wants the names of these in a line to type.
        val shy = Emoji.groups.flatMap { it.list }.filter { it.e in SHY }.flatMap { parts(names.getOrNull(it.index) ?: "") }.toSet()
        val all = names.flatMap { it.split(' ') }.map { it.trim(',', ':', '.', '(', ')', '-').lowercase() }.filter { w -> w.length > 1 && w !in shy && w.all { it.isLetter() || Character.getType(it) in 6..8 } }.let { x -> val own = x.count { w -> w.any { it.code > 0x24F } } > x.size / 2; x.filter { w -> if (own) w.none { it.code < 0x250 } else w.length > 2 } }.groupingBy { it }.eachCount()
        val sorted = all.entries.filter { it.value in 1..60 }.map { it.key to ((list?.freqOf(it.key) ?: 0) * 4 - it.key.length * 6) }.sortedByDescending { it.second }.map { it.first }.take(1500); val n = sorted.size / 4
        return when (s.pick("speedLevel")) { "easy" -> sorted.take(n); "hard" -> sorted.drop(n * 2).filter { it.length > 5 }; else -> sorted.drop(n / 3).take(n * 2) }.ifEmpty { sorted }.ifEmpty { RaceText.WORDS["normal"]!! }
    }

    private fun typed(e: Editable) {
        if (done) { val nl = '\n' in e; quiet = true; e.clear(); quiet = false; if (nl) enter(); return } // Some keyboards type a line break whatever the box asks for.
        val now = SystemClock.uptimeMillis(); pad.removeCallbacks(rest); val t = e.toString(); if (t0 == 0L && t.isNotEmpty()) { t0 = now; picks.animate().alpha(0.35f).setDuration(260).start(); button(); if (open) toCard() }
        if (free) { last = now; score(); return }
        if (race.closes(t)) { finish(); return }
        last = now; race.look(t); view.paint(); if (race.over()) { finish(); return }; score(); if (race.nearEnd) pad.postDelayed(rest, 3000)
    }
    /** Everything but the very end is there and nothing more comes: then that was it. */
    private val rest = Runnable { if (!done && race.nearEnd && pad.isAttachedToWindow) finish() }
    private fun ms() = last - t0
    private fun speed() = if (free) { if (ms() < 1500 || pad.text.length < 6) 0f else (pad.text.length - 1) * 12000f / ms() } else if (race.reached < 4) 0f else race.speed(ms())
    private fun score() {
        big.text = "%.0f".format(speed()); small.text = if (free || race.presses < 1) "words a minute" else "words a minute\n%.0f%% right".format(race.accuracy)
        val wrong = if (free) "" else race.now(); val left = if (free || wrong.isNotEmpty() || !race.nearEnd) "" else race.left(); say.setTextColor(if (wrong.isNotEmpty()) ink.warm else ink.soft)
        say.text = if (wrong.isNotEmpty()) wrong + (if (race.nearEnd) ". Mend it, or press space to end" else "") else if (left.isNotEmpty()) "$left. Or press space to end" else if (t0 == 0L) (if (free) "The clock starts with your first letter" else "Just start typing. The clock starts with your first letter") else ""
    }
    private fun button() { next.removeAllViews(); next.addView(if (free) kit.button("Stop and keep", null, t0 != 0L) { if (!done) finish() } else kit.button(if (t0 == 0L) "Another" else "Start over", if (t0 == 0L) "arrow-right" else "rotate-ccw", false) { fresh(again = t0 != 0L) }) }

    private fun finish() {
        if (done) return; if (speed() < 1f) { if (free) app.say("Type a little more first"); return }; done = true; doneAt = SystemClock.uptimeMillis(); pad.removeCallbacks(rest); val wpm = speed(); val kb = app.keyboardName(); val slips = if (free) emptyList() else race.slips(); val mended = if (free) emptyList() else race.mended()
        val a = JSONArray(s.text("speed", "[]")); a.put(JSONObject().put("k", kb).put("w", wpm.toDouble()).put("c", kind()).apply { if (!free) put("a", race.accuracy.toDouble()).put("e", slips.size) }); while (a.length() > 200) a.remove(0); s.set("speed", a.toString())
        race.close(); view.finish(); say.visibility = View.GONE; big.text = "%.0f".format(wpm); small.text = "words a minute"; say.text = ""; next.removeAllViews(); picks.animate().alpha(1f).setDuration(200).start(); val sheet = ArrayList<View>()
        fun fact(n: String, t: String) = kit.col(kit.text(n, 24, ink.accent, true), kit.text(t, 13, ink.soft), gap = 1).grow()
        if (free) sheet += kit.text("Kept. Freely typed text has nothing to compare with, so there is no count of mistakes.", 14, ink.soft)
        else {
            sheet += kit.row(fact("%.0f%%".format(race.accuracy), "of keys right at once"), fact("${race.words - slips.size} of ${race.words}", "words right at the end"), fact(race.deleted.toString(), "letters deleted on the way"), gap = 12).apply { gravity = Gravity.TOP }
            if (slips.isEmpty()) sheet += kit.row(Icon(app, "check", ink.accent, 20), kit.text(if (race.accuracy > 99.9f) "Not one mistake" else "Nothing left wrong", 16, bold = true), gap = 8)
            else { sheet += kit.text("Wrong at the end", 15, ink.warm, true)
                for (x in slips.take(14)) sheet += kit.row(kit.text(x.want, 16, bold = true).grow(), kit.col(kit.text(if (x.got.isEmpty()) "nothing" else x.got.replace(' ', '\u00a0').let { if (it.isBlank()) "a space" else it }, 16, ink.warm), kit.text(if (x.why.getOrNull(1) == ' ') x.why else x.why.replaceFirstChar { it.uppercase() }, 13, ink.soft), gap = 0).apply { layoutParams = kit.lp(0, -2, 1.35f) }, gap = 12).apply { gravity = Gravity.TOP }
                if (slips.size > 14) sheet += kit.text("And ${slips.size - 14} more, marked in the text above.", 13, ink.soft) }
            if (mended.isNotEmpty()) sheet += kit.text("Wrong at first, then mended: " + mended.take(12).joinToString(", ") + if (mended.size > 12) " and ${mended.size - 12} more" else "", 14, ink.soft)
            if (s.on("speedHelp")) sheet += kit.text("Autocorrect was helping, so this result is kept apart from those without it.", 13, ink.soft)
        }
        sheet += kit.row(kit.button("Next", "arrow-right") { open = false; choices(); fresh() }, *(if (free) emptyArray() else arrayOf(kit.button("Same again", "rotate-ccw", false) { open = false; choices(); fresh(again = true) })), gap = 10)
        under.fill(kit.col(*sheet.toTypedArray(), gap = 10).apply { setPadding(kit.dp(18), kit.dp(16), kit.dp(18), kit.dp(16)); background = kit.shape(ink.card, 20, if (slips.isEmpty()) ink.accent else ink.line); contentDescription = null }); averages(); under.alpha = 0f; under.translationY = kit.dp(12).toFloat(); under.animate().alpha(1f).translationY(0f).setDuration(220).start()
        // The text with its marks, and below it what they mean.
        toCard()
    }
    private fun toCard() { card0.post { if (card0.isAttachedToWindow) { var v: View? = card0; var y = 0; while (v != null && v !is android.widget.ScrollView) { y += v.top; v = v.parent as? View }; (v as? android.widget.ScrollView)?.smoothScrollTo(0, (y - kit.dp(8)).coerceAtLeast(0)) } }
    }

    private fun averages() {
        val all = results(); val k = kind(); val by = all.filter { it.kind == k }.groupBy { it.kb }; val now = app.keyboardName(); val old = all.filter { it.kind == null }.groupBy { it.kb }; val out = ArrayList<View>()
        if (by.isEmpty()) out += note("No results with these choices yet. Do a few, switch with the key up here, and do a few with another keyboard. They then stand side by side.")
        else { out += head("Your last 20 with these choices"); out += note(told() + ".")
            out += box(*by.entries.sortedByDescending { it.value.size }.map { (n, l) -> val b = l.takeLast(20); val e = b.filter { it.exact >= 0 }; kit.row(kit.col(kit.text(n, 16, bold = n == now), kit.text("${l.size} ${if (l.size == 1) "try" else "tries"}, best ${"%.0f".format(l.maxOf { it.wpm })}" + (if (e.isNotEmpty()) ", ${"%.0f".format(e.map { it.exact }.average())}% right" else ""), 13, ink.soft)).grow(), kit.text("%.0f".format(b.map { it.wpm }.average()), 22, ink.accent, true), gap = 12).apply { setPadding(0, kit.dp(10), 0, kit.dp(10)) } }.toTypedArray()) }
        if (old.isNotEmpty()) out += note("From before this test was made stricter, and not to be compared: " + old.entries.joinToString(", ") { (n, l) -> "$n ${"%.0f".format(l.takeLast(20).map { it.wpm }.average())} in ${l.size} ${if (l.size == 1) "try" else "tries"}" } + ".")
        if (all.isNotEmpty()) out += kit.row(kit.chip("Clear all results", false, "trash-2") { app.sure("Clear all speed test results?", "Clear") { s.set("speed", "[]"); averages() } }); table.fill(*out.toTypedArray())
    }
    private companion object { val SHY = setOf("🤱", "🤰", "🔞", "🖕", "👙", "🩲", "💩", "🍆", "🍑", "🔫", "🔪", "🗡️", "💣", "🪦", "⚰️", "🚬", "🍺", "🍻", "🥃", "💉", "🩸") }
    override fun gone() { if (::pad.isInitialized) pad.removeCallbacks(rest) }
}
