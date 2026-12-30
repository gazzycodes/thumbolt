package com.urujlabs.thumbolt.ime

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Rect
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.Choreographer
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import com.urujlabs.thumbolt.core.*
import com.urujlabs.thumbolt.look.Colors
import com.urujlabs.thumbolt.look.Look
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** What the keyboard needs from whoever shows it: the real service, or the preview inside the app. */
interface Host {
    val editor: Editor
    fun act(name: String) {}
    /** Called after each change to the text, when it is cheap to look at it. */
    fun edited() {}
    /** Brings what is kept up to this very moment. */
    fun lookNow() {}
    val preview: Boolean get() = false
    /** Are words fixed and suggested here? Not in the pictures of the keyboard, except where that is what they show. */
    val writes: Boolean get() = !preview
    /** Can copies go to a PC from here? */
    val pc: Boolean get() = false
    fun toPc(t: String) {}
}

/** The whole keyboard on screen: background, keys, light, and the strip and panels on top. */
class Deck(context: Context, val settings: Settings, val memory: Memory, val model: TouchModel, val next: NextLetters, val host: Host, words: Words = Files.words) : ViewGroup(context), Outlet {
    val d = resources.displayMetrics.density
    private val hand = Handler(Looper.getMainLooper())
    private val later = object : Later {
        override fun post(delayMs: Long, run: () -> Unit): Any { val r = Runnable(run); hand.postDelayed(r, delayMs); return r }
        override fun cancel(token: Any) = hand.removeCallbacks(token as Runnable)
    }
    val rules = TouchRules()
    val pipe = Pipeline(model, next, rules, later, this)
    val editor get() = host.editor
    val feel = Feel(context, settings)
    val pace = Pace()
    val writer by lazy { Writer(this, words) }
    fun soon(r: Runnable, ms: Long) { hand.removeCallbacks(r); hand.postDelayed(r, ms) }
    fun hold(r: Runnable) = hand.removeCallbacks(r)
    private val back = Backdrop(); private val fx = Fx()
    /** Painted boards, kept so that shift and symbols switch at once instead of being painted again. */
    private class Painted(val board: Board, val art: KeyArt)
    private val painted = LinkedHashMap<String, Painted>()
    private var art = KeyArt(); private var enterIcon = "corner-down-left"
    lateinit var strip: Strip; private set
    val flair = Flair(context)
    /** What was tapped and the light around it act out the change. */
    fun show(key: String, v: View, at: RectF, on: Boolean, amp: Float) {
        if (amp > 0f) { val x = if (key == "oneHand" && settings.pick("oneHand") == "left") "oneHandLeft" else key; flair.play(x, at, on, Ink(shown()), shown(), amp); Flair.move(v, key, on, amp); if (key == "haptic" && on) panel?.let { Flair.move(it, key, true, amp) } }
        if (key == "haptic" && on) feel.hello(); if (key == "sound" && on) for (i in 0..2) hand.postDelayed({ feel.sound(shown().s("sound"), 0.2f + 0.3f * i, if (i == 2) 1 else 0) }, 60L + 130L * i)
    }
    var panel: Panel? = null; private set
    private var panelName: String? = null

    var look: Look = settings.shaped(settings.currentLook(night())); private set
    /** A look being tried out in the editor, shown instead of the saved one. */
    var trying: Look? = null; set(v) { field = v; restyle() }
    var lang: Lang = Langs.get("en"); private set
    var board: Board = BoardMaker.make(lang, Layer.LETTERS, BoardShape(1000f, 100f)); private set
    private var rowH = 0f; private var stripH = 0f; private var boardH = 0f; private var bottomGap = 0f
    var inset = 0; set(v) { if (field != v) { field = v; requestLayout() } }
    /** Android's own arrow and globe stand below the keys. Their room is gap enough. */
    var icons = false; set(v) { if (field != v) { field = v; requestLayout() } }
    var photo: Bitmap? = null; set(v) { field = v; restyle() }

    // Movement
    private var phase = 3f; private var frameAt = 0L; private var running = false
    private var calm = false
    private class Press(var v0: Float = 0f, var at: Long = 0, var held: Boolean = false, var side: Float = 0f, var col: Int = 0)
    private val presses = HashMap<Key, Press>()
    private var bubble: Key? = null; private var bubbleOff = 0L
    private var popGrid: PopupGrid? = null; private var popKey: Key? = null; private var popPick = 0
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val t = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val src = Rect(); private val dst = RectF(); private val pic = Paint(Paint.FILTER_BITMAP_FLAG)
    /** Counted so tests can prove that a resting keyboard draws nothing. */
    var frames = 0; private set
    /** From the moment the screen felt the thumb to the letter being handed to the app, in ms. */
    val delays = LongArray(256); var delayCount = 0; private set
    /** Of that, only our own part, and what drawing a frame costs, both in microseconds. */
    val works = LongArray(256); val draws = LongArray(256); private var workAt = 0L; private var cpuAt = 0L
    /** The same without the time the phone gave to others meanwhile. */
    val cpus = LongArray(256); private var drawAt = 0L
    var clock: () -> Long = SystemClock::uptimeMillis

    init { setWillNotDraw(false); isMotionEventSplittingEnabled = true; clipChildren = false; strip = Strip(this); addView(strip); addView(flair); readSettings() }

    fun night() = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    private val wide get() = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    // ---- setting up

    fun readSettings() {
        rules.onTouch = settings.on("onTouch"); rules.longPressMs = settings.num("longPress").toLong(); rules.flick = settings.on("flick"); rules.swipe = writer.swipes; swipeLine = settings.on("swipeLine") || swipesHere; rules.spaceSlide = settings.on("spaceSlide")
        rules.deleteSlide = settings.on("deleteSlide"); rules.symbolsReturn = settings.on("symbolsReturn"); rules.enterHoldNewLine = settings.on("enterHold")
        model.learning = settings.on("learn"); model.smartEdges = settings.on("smartEdges")
        lang = Langs.get(settings.language, settings.pick("arrangement"), settings.ownLayout)
        look = settings.shaped(settings.currentLook(night()))
        checkPower(); if (::strip.isInitialized && host.writes) writer.ready(); restyle()
    }
    fun checkPower() { val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager; calm = settings.on("calmSaver") && pm?.isPowerSaveMode == true; fx.strength = if (calm) 0f else settings.num("effects") }
    private fun shown() = trying ?: look
    private val still get() = fx.strength <= 0f

    fun restyle() { strip.refresh(); panel?.refresh(); requestLayout(); rebuild(); invalidate() }

    /** The field changed: keys, enter button and strip follow it. */
    fun startField() {
        pipe.reset(); presses.clear(); bubble = null; popKey = null; fx.clear(); if (catcher != null) catcher = null; if (over != null) overlay(null); val c = closedAt; closePanel(); closedAt = c
        enterIcon = enterIconFor(); if (editor.numeric) pipe.goTo(Layer.NUMPAD)
        writer.start(); rules.swipe = writer.swipes; autoCaps(); strip.refresh(); rebuild(); requestLayout(); invalidate()
    }
    private fun enterIconFor() = when (editor.action) { EditorInfo.IME_ACTION_SEND -> "send-horizontal"; EditorInfo.IME_ACTION_SEARCH -> "search"; EditorInfo.IME_ACTION_GO -> "arrow-right"; EditorInfo.IME_ACTION_NEXT -> "arrow-right-to-line"; EditorInfo.IME_ACTION_DONE -> "check"; EditorInfo.IME_ACTION_PREVIOUS -> "arrow-left-to-line"; else -> "corner-down-left" }

    private fun shape(w: Float): BoardShape {
        val one = settings.pick("oneHand"); val give = if (one == "off" || wide) 0f else w * (1 - settings.num("oneHandWidth"))
        val url = editor.kind == Rows.Field.URL; val mail = editor.kind == Rows.Field.EMAIL
        return BoardShape(w, rowH, settings.on("numberRow"), if (one == "right") give else 0f, if (one == "left") give else 0f, if (wide) w * settings.num("splitWide") else 0f, settings.bottom, settings.languages.size > 1, settings.on("hints"),
            if (url) "/" else if (mail) "@" else if (lang.script == "ARABIC") "،" else ",", ".", if (settings.on("nativeDigits")) NativeDigits.of(lang) else null, settings.extraRow, pipeRows(), settings.money)
    }
    private fun rebuild(all: Boolean = true) {
        if (width <= 0) return
        if (all) { painted.values.forEach { it.art.release() }; painted.clear(); val h = (stripH + (if (faceH > 0f) faceH else boardH) + bottomGap + inset).toInt(); back.setup(shown(), width, h, d, photo); if (settings.on("sound")) feel.prepare(shown().s("sound")) }
        val x = paint(pipe.layer, pipe.shift); board = x.board; art = x.art; pipe.board = board; presses.clear()
        // The other case is painted ahead, a moment later, so the first capital is as quick as any letter.
        if (all && lang.hasShift) { hand.removeCallbacks(ahead); hand.postDelayed(ahead, 120) }
    }
    private val ahead = Runnable { if (width > 0 && painted.size < 2 && pipe.layer in setOf(Layer.LETTERS, Layer.SHIFTED)) { if (pipe.layer == Layer.LETTERS) paint(Layer.SHIFTED, Shift.ONCE) else paint(Layer.LETTERS, Shift.OFF) } }
    private fun paint(layer: Layer, shift: Shift): Painted {
        val key = "$layer/${if (layer == Layer.LETTERS || layer == Layer.SHIFTED) shift else Shift.OFF}"
        painted[key]?.let { return it }
        if (painted.size >= 5) painted.entries.first { it.value.art !== art }.let { it.value.art.release(); painted.remove(it.key) }
        val b = BoardMaker.make(lang, layer, shape(width.toFloat())); val a = KeyArt()
        a.shift = shift; a.enterIcon = enterIcon; a.spaceText = if (settings.languages.size > 1) lang.name else ""
        a.build(shown(), b, d, stripH, (stripH + b.height).toInt() + 1, settings.num("letterScale"), settings.on("hints"))
        return Painted(b, a).also { painted[key] = it }
    }

    override fun onMeasure(ws: Int, hs: Int) {
        val w = MeasureSpec.getSize(ws)
        val rows = pipeRows()
        rowH = if (wide) 41f * d * settings.num("heightWide") else (if (rows > 4) 52f else 59f) * d * settings.num("height")
        val most = resources.displayMetrics.heightPixels * (if (wide) 0.62f else 0.55f)
        stripH = if (settings.on("strip")) 44f * d else 6f * d
        if (rowH * rows + stripH > most) rowH = (most - stripH) / rows
        boardH = rowH * rows; faceH = if (held > 0f && panel != null && heldW == w) held else boardH; bottomGap = settings.num("lift") * d + (if (icons) 1f else 5f) * d
        strip.visibility = if (settings.on("strip")) VISIBLE else GONE
        strip.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(stripH.toInt(), MeasureSpec.EXACTLY))
        panel?.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec((faceH + bottomGap).toInt(), MeasureSpec.EXACTLY))
        over?.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(max(stripH, 44 * d).toInt(), MeasureSpec.EXACTLY))
        val h = (stripH + faceH + bottomGap).toInt() + inset; flair.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY)); setMeasuredDimension(w, h)
    }
    private fun pipeRows() = lang.rows.size + 1 + (if (settings.on("numberRow")) 1 else 0) + (if (settings.extraRow.isNotEmpty()) 1 else 0)
    override fun onLayout(ch: Boolean, l: Int, tp: Int, r: Int, b: Int) { strip.layout(0, 0, r - l, stripH.toInt()); panel?.layout(0, stripH.toInt(), r - l, (stripH + faceH + bottomGap).toInt()); panel?.let { it.clipBounds = Rect(0, 0, it.width, it.height) }; over?.layout(0, 0, r - l, max(stripH, 44 * d).toInt()); flair.layout(0, 0, r - l, b - tp); if (ch || painted.isEmpty() || stale) { stale = false; rebuild() } }
    /** While a panel is open the keyboard keeps its height, so a tile never jumps away from the thumb that taps it. */
    private var held = 0f; private var heldW = 0; private var faceH = 0f; private var stale = false

    // ---- panels

    fun open(name: String) {
        if (panelName == name) { closePanel(); return }
        panel?.let { it.closed(); removeView(it) }
        Trace.note("panel") { name }
        openedAt = SystemClock.uptimeMillis(); panelName = name; panel = Panels.make(name, this)?.also { addView(it) }; if (panel == null) panelName = null
        if (panel == null || name == "size") held = 0f else if (held == 0f) { held = boardH; heldW = width }
        pipe.cancel(); popKey = null; bubble = null; strip.refresh(); requestLayout(); invalidate()
    }
    fun closePanel() { val was = panel ?: return; Trace.note("panel") { "closed" }; closedAt = SystemClock.uptimeMillis(); was.closed(); removeView(was); panel = null; panelName = null; held = 0f; stale = true; strip.refresh(); requestLayout(); invalidate() }
    val openPanel get() = panelName
    /** When the menu that is open was opened. */
    var openedAt = 0L; private set
    /** When the person closed one. A box that starts over closes it too, and that does not count. */
    var closedAt = 0L; private set
    /** Emoji search borrows the keys: while it does, typing goes to it and not to the app. */
    var catcher: ((String?) -> Unit)? = null; set(v) { field = v; pipe.reset(); rebuild(); strip.refresh(); invalidate() }

    /** Something that sits on top of the strip for a moment: emoji search, skin tones. */
    private var over: View? = null
    fun overlay(v: View?) { over?.let { removeView(it) }; over = v; if (v != null) addView(v); requestLayout(); invalidate() }

    // ---- touch

    override fun onInterceptTouchEvent(e: MotionEvent) = false
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (panel != null && catcher == null) return true
        val i = e.actionIndex; val now = e.eventTime
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> { downAt = now; workAt = System.nanoTime(); touching = workAt; cpuAt = android.os.Debug.threadCpuTimeNanos(); landed?.invoke(e, i); pipe.down(e.getPointerId(i), e.getX(i), e.getY(i) - stripH, now) }
            MotionEvent.ACTION_MOVE -> { if (rules.swipe) for (q in 0 until e.historySize) for (k in 0 until e.pointerCount) pipe.trace(e.getPointerId(k), e.getHistoricalX(k, q), e.getHistoricalY(k, q) - stripH); for (k in 0 until e.pointerCount) pipe.move(e.getPointerId(k), e.getX(k), e.getY(k) - stripH, now) }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> { val id = e.getPointerId(i); pipe.up(id, now); if (e.actionMasked == MotionEvent.ACTION_UP) fx.liftAll(clock()); wake() }
            MotionEvent.ACTION_CANCEL -> { pipe.cancel(); fx.liftAll(clock()); for (x in presses.values) x.held = false; wake() }
        }
        return true
    }
    private var downAt = 0L
    /** Since when a touch is being worked on, 0 when none is. For tests, which look what holds a slow one up. */
    @Volatile var touching = 0L; private set
    /** Lets a test see where each touch really arrived. */
    var landed: ((MotionEvent, Int) -> Unit)? = null
    private fun timed() { touching = 0; if (downAt > 0) { works[delayCount % works.size] = (System.nanoTime() - workAt) / 1000; cpus[delayCount % works.size] = (android.os.Debug.threadCpuTimeNanos() - cpuAt) / 1000; delays[delayCount++ % delays.size] = SystemClock.uptimeMillis() - downAt; if (delays[(delayCount - 1) % delays.size] > 24) Trace.note("SLOW") { "letter took ${delays[(delayCount - 1) % delays.size]} ms to reach the app, ${works[(delayCount - 1) % works.size]} µs of it ours" }; downAt = 0 } }

    // ---- for the problem recorder
    private class Tally { var frames = 0; var draw = 0L; var worst = 0L; var whole = 0L; var gpu = 0L; var worstWhole = 0L; var late = 0; var keys = 0 }
    private val tallies = LinkedHashMap<String, Tally>()
    private fun tallied() = tallies.getOrPut(shown().let { if (it.id.startsWith("my")) "own theme" else it.id }) { Tally() }
    /** One whole frame, as Android measured it. */
    fun frame(all: Long, gpu: Long, lost: Int) { if (!Trace.on) return; val t = tallied(); t.whole += all; t.gpu += gpu.coerceAtLeast(0); if (all > t.worstWhole) t.worstWhole = all; if (all > 17_000_000L) t.late++; t.late += lost }
    /** What each theme cost to draw since the last time, written down when the keyboard goes away. */
    fun tally() { for ((n, t) in tallies) if (t.frames > 0) Trace.note("drawing", true) { "$n: ${t.keys} keys, ${t.frames} frames, ours ${t.draw / 1_000_000} ms, worst ${t.worst / 1000} µs, whole frames ${t.whole / 1_000_000} ms, graphics chip ${t.gpu / 1_000_000} ms, worst ${t.worstWhole / 1000} µs, ${t.late} late" }; tallies.clear() }
    /** For measuring: frames, our drawing, whole frames and the graphics chip, in ms. */
    fun cost(): DoubleArray { val t = tallies.values; return doubleArrayOf(t.sumOf { it.frames }.toDouble(), t.sumOf { it.draw } / 1e6, t.sumOf { it.whole } / 1e6, t.sumOf { it.gpu } / 1e6).also { tallies.clear() } }
    /** How everything stands right now, without anything typed. */
    fun state(): String { val at = IntArray(2); getLocationInWindow(at); return "keyboard ${width}x$height at ${at[0]},${at[1]} in a window of ${rootView.width}x${rootView.height}; row $rowH, strip $stripH, keys $boardH, free below $bottomGap, kept for the phone $inset${if (icons) " with its icons" else ""}; ${pipe.layer}, ${pipe.shift}, panel ${panelName ?: "none"}, strip shows ${strip.kinds()}; ${editor.kind} in ${editor.app}, cursor ${editor.selStart}..${editor.selEnd}, ${editor.tail.length} before, ${editor.after.length} after; theme ${shown().id}, language ${lang.code}, fixes ${writer.level}, words ${if (Files.words.ready) "loaded" else "loading"}, ${if (calm) "calm, " else ""}voice ${if (strip.voice != null) "on" else "off"}" }


    // ---- what the fingers did

    override fun before(): CharSequence = if (catcher != null) "" else editor.tail
    override fun mayLearn() = !host.preview && catcher == null && editor.remembers && settings.on("learn")

    override fun type(text: String, key: Key) {
        catcher?.let { it(text); return }
        if (!writer.type(text)) editor.type(text); timed(); pace.hit(clock()); after(text)
    }
    override fun swap(was: String, text: String) { catcher?.let { it(null); it(text); return }; editor.replace(was.length, text); after(text) }
    override fun delete() { catcher?.let { it(null); return }; if (!writer.delete()) editor.delete(); after("") }
    override fun swiped(way: Trail, typed: String, key: Key): Boolean { fx.ended(clock()); wake(); if (catcher != null) return false; val done = writer.swiped(way, typed, key); if (done) { timed(); pace.hit(clock()); feel.touch(); after(typed) }; return done }
    override fun swiping(way: Trail, key: Key) {
        val now = clock(); if (swipeLine && way.n > 0) { fx.follow(shown(), way.x[way.n - 1] * board.unit, stripH + way.y[way.n - 1] * board.rowHeight, width.toFloat(), now, d); wake() }
        writer.swiping(way, now)
    }
    /** The demonstration shows it also where the person has it off. */
    var swipesHere = false; set(v) { field = v; if (v) { rules.swipe = writer.swipes; swipeLine = true } }
    private var swipeLine = true
    override fun deleteWord() { catcher?.let { it(null); return }; Trace.note("slide") { "one word deleted" }; editor.deleteWord(); feel.touch(); after("") }
    override fun restoreWord() { if (catcher != null) return; editor.restoreWord(); feel.touch(); after("") }
    private var spaceAt = 0L
    override fun space() {
        catcher?.let { it(" "); return }
        val now = pipe.spaceAt; val tl = editor.tail
        // Both thumbs on the bar at once, or one that bounced: that is one space, and no full stop.
        if (now - spaceAt < 60 && tl.endsWith(" ") && !editor.timed) return
        // A shortcut set to turn by itself does so only for exactly its own letters, standing alone.
        if (tl.isNotEmpty()) { val w = TextTools.wordBefore(tl); val s = if (editor.timed) null else settings.shortcuts.firstOrNull { it.auto && it.trigger == w }; if (s != null && !editor.secret) { editor.replace(w.length, s.fill(copied())); editor.type(" "); after(" "); return } }
        val dbl = settings.on("doubleSpace") && !(editor.timed && editor.noHelp) && now - spaceAt < 420 && tl.length > 1 && tl.last() == ' ' && (tl[tl.length - 2].isLetterOrDigit() || tl[tl.length - 2] in ")\"'”’" || Character.getType(tl[tl.length - 2]) in 6..8) && editor.kind == Rows.Field.TEXT
        if (dbl) { writer.clear(); editor.replace(1, (if (lang.script in setOf("DEVANAGARI", "BENGALI", "ORIYA", "GURMUKHI")) "।" else if (lang.code.startsWith("ur")) "۔" else ".") + " "); spaceAt = 0 } else { if (!writer.space()) editor.type(" "); spaceAt = now }
        timed(); pace.hit(clock()); after(" ")
    }
    private fun copied() = memory.copies.firstOrNull()?.text ?: ""
    override fun moveCursor(steps: Int) { if (catcher != null) return; Trace.note("slide") { "cursor by $steps" }; editor.move(steps); feel.touch() }
    override fun enter(newLine: Boolean) {
        catcher?.let { it("\n"); return }
        // A new line ends a word like a space does. Sending does not, because nobody would see the change.
        if (newLine || editor.breaks) writer.end("")
        editor.enter(newLine); after("\n")
    }
    override fun action(act: Act) { when (act) { Act.LANGUAGE -> nextLanguage(); Act.EMOJI -> open("emoji"); Act.VOICE -> host.act("voice"); Act.PANEL -> open("home"); Act.MONEY -> if (host.preview) host.act("money") else open("money"); else -> {} } }
    override fun layer(layer: Layer) { Trace.note("keys") { "$layer" }; rebuild(false); if (!settings.flag("moneyTold") && !host.preview) strip.refresh(); invalidate() }
    private fun after(what: String) { autoCaps(); strip.typed(); writer.typed(); host.edited() }
    fun autoCaps() { if (settings.on("autoCaps") && lang.hasCase && catcher == null) pipe.autoShift(editor.wantsCapital()) }
    fun cursorMoved() { autoCaps(); strip.typed(); writer.moved() }

    fun nextLanguage() { val l = settings.languages; if (l.size < 2) { open("languages"); return }; useLanguage(l[(l.indexOf(settings.language) + 1) % l.size]) }
    fun useLanguage(code: String) { if (settings.on("appLanguage") && !host.preview && editor.app.isNotEmpty()) settings.keepFor(editor.app, "language", code) else settings.language = code; lang = Langs.get(code, settings.pick("arrangement"), settings.ownLayout); pipe.reset(); autoCaps(); requestLayout(); rebuild(); invalidate() }

    /** Does something from the strip, a panel or an app row. */
    fun run(code: String) {
        Trace.note("run") { if (code.startsWith("!")) code else if (code.startsWith("^")) "an emoji" else Trace.key(code.drop(1)) }
        feel.touch()
        when {
            code.startsWith("=") -> { editor.type(code.drop(1)); after(code) }
            code.startsWith("^") -> { if (editor.remembers) memory.usedEmoji(code.drop(1)); writer.usedEmoji(code.drop(1)); editor.type(code.drop(1)); after(code) }
            else -> when (code.removePrefix("!")) {
                "left" -> editor.key(android.view.KeyEvent.KEYCODE_DPAD_LEFT); "right" -> editor.key(android.view.KeyEvent.KEYCODE_DPAD_RIGHT); "up" -> editor.key(android.view.KeyEvent.KEYCODE_DPAD_UP); "down" -> editor.key(android.view.KeyEvent.KEYCODE_DPAD_DOWN)
                "start" -> editor.key(android.view.KeyEvent.KEYCODE_MOVE_HOME); "end" -> editor.key(android.view.KeyEvent.KEYCODE_MOVE_END); "esc" -> editor.key(android.view.KeyEvent.KEYCODE_ESCAPE); "tab" -> editor.key(android.view.KeyEvent.KEYCODE_TAB)
                "ctrl" -> { editor.ctrl = !editor.ctrl; strip.refresh() }; "alt" -> { editor.alt = !editor.alt; strip.refresh() }
                "selectAll" -> editor.menu(android.R.id.selectAll); "cut" -> editor.menu(android.R.id.cut); "copy" -> editor.menu(android.R.id.copy); "paste" -> editor.menu(android.R.id.paste)
                "undo" -> editor.menu(android.R.id.undo); "redo" -> editor.menu(android.R.id.redo)
                "numbers" -> { closePanel(); pipe.goTo(if (pipe.layer == Layer.NUMPAD) Layer.LETTERS else Layer.NUMPAD) }
                "language" -> nextLanguage()
                "fixAll" -> writer.fixAll()
                "history" -> host.act("page:history"); "pause" -> settings.set("historyPaused", !settings.flag("historyPaused"))
                "clipboard", "drafts", "shortcuts", "emoji", "edit", "looks", "home", "size", "guide", "languages", "correct", "money" -> open(code.removePrefix("!"))
                "keys" -> closePanel()
                else -> host.act(code.removePrefix("!"))
            }
        }
    }
    fun insert(text: String) { editor.type(text); after(text) }

    // ---- drawing

    override fun pressed(key: Key, x: Float, y: Float, hand: Int) {
        if (Trace.on) { tallied().keys++; Trace.note("tap") { "${if (key.isChar) Trace.key(key.text) else key.act.toString().lowercase()}, ${((x - key.cx) / d).toInt()},${((y - key.cy) / d).toInt()} from the middle of ${(key.w / d).toInt()}x${(key.h / d).toInt()}" } }
        val now = clock(); val l = shown(); val e = pace.energy(now)
        feel.touch(); feel.sound(l.s("sound"), x / max(1, width), if (key.isChar) 0 else 1)
        val col = fx.hit(l, key.cx * 0.5f + x * 0.5f, stripH + key.cy * 0.5f + y * 0.5f, width.toFloat(), now, e, d, if (key.isChar) key.text else null, System.identityHashCode(key))
        presses.getOrPut(key) { Press() }.let { it.v0 = value(it, now); it.at = now; it.held = true; it.side = ((x - key.cx) / key.w).coerceIn(-0.5f, 0.5f); it.col = col }
        if (l.b("bubble") && key.isChar && editor.kind != Rows.Field.PASSWORD) { bubble = key; bubbleOff = Long.MAX_VALUE }
        wake()
    }
    override fun released(key: Key) { val now = clock(); presses[key]?.let { it.v0 = value(it, now); it.at = now; it.held = false }; fx.lift(System.identityHashCode(key), now); if (bubble === key) bubbleOff = now + 40; wake() }
    override fun popup(key: Key?, grid: PopupGrid?, chosen: Int) { popKey = key; popGrid = grid; if (key != null) { bubble = null; if (chosen != popPick || grid != null) feel.touch() }; popPick = chosen; wake() }

    private fun fadeMs() = if (still) 1f else 50f + 330f * shown().f("fadeMs")
    private fun value(x: Press, now: Long): Float { val a = now - x.at; return if (x.held) min(1f, x.v0 + a / 28f) else (x.v0 * (1 - a / fadeMs())).coerceAtLeast(0f) }
    private fun settling(now: Long) = presses.values.any { val v = value(it, now); if (it.held) v < 1f else v > 0f } || (bubble != null && bubbleOff != Long.MAX_VALUE)

    /** Asks for frames only while something is still changing. */
    private fun wake() { invalidate(); if (!running) { running = true; frameAt = clock(); Choreographer.getInstance().postFrameCallback(frame) } }
    private var shownAt = 0L
    private val frame = Choreographer.FrameCallback { ns ->
        val now = clock()
        if (!busy(now) || !isAttachedToWindow) { running = false; invalidate() }
        else { if (ns - shownAt >= 10_500_000L) { shownAt = ns; invalidate() }; again() }
    }
    private fun again() { Choreographer.getInstance().postFrameCallback(frame) }
    fun busy(now: Long = clock()): Boolean = settling(now) || fx.alive() || (!still && pace.energy(now) > 0f && (back.moves(shown()) || shown().f("edge") > 0f))

    override fun onDraw(c: Canvas) {
        frames++; drawAt = System.nanoTime()
        val now = clock(); val l = shown(); val e = if (still) 0f else pace.energy(now)
        phase += ((now - frameAt).coerceIn(0, 50) / 1000f) * e * 2.2f; frameAt = now
        if (rehearsed !== l && !still && !host.preview && art.picture != null) { rehearsed = l; rehearse(c, l, now) }
        back.draw(c, phase, e)
        if (panel == null || catcher != null || panel?.clear == true) drawKeys(c, l, now) else { p.shader = null; p.style = Paint.Style.FILL; p.color = Colors.a(l.c("bg1"), 0.55f); c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), p) }
        if (l.f("edge") > 0f && e > 0.02f) drawEdge(c, l, e)
    }

    private var rehearsed: Look? = null
    /**
     * Graphics chips prepare each kind of drawing the first time they meet it, which can hold up everything for a moment.
     * So every effect of a theme is drawn once while the keyboard opens, and the background then covers it. The first key
     * pressed is as quick as the hundredth.
     */
    private fun rehearse(c: Canvas, l: Look, now: Long) {
        back.draw(c, phase, 1f); val f = Fx(); f.strength = fx.strength; val w = width.toFloat(); val y = stripH + boardH * 0.4f
        f.hit(l, w * 0.3f, y, w, now - 90, 1f, d, "a", 1); f.hit(l, w * 0.7f, y, w, now - 60, 1f, d, "b", 2); f.lift(1, now - 40)
        val b = art.picture!!; c.drawBitmap(b, 0f, 0f, null)
        art.shapes.firstOrNull { it.key.isChar }?.let { drawMoving(c, l, it, 0.6f, null, now, b, false); drawBubble(c, l, it) }
        f.draw(c, l, now, d, KeyArt.face(l)); drawEdge(c, l, 1f)
    }

    private fun drawKeys(c: Canvas, l: Look, now: Long) {
        val b = art.picture ?: return
        val waving = !still && l.f("wave") > 0f && fx.ringing
        c.save()
        var any = false
        if (waving) any = true
        else { val it = presses.entries.iterator(); while (it.hasNext()) { val x = it.next(); if (!x.value.held && value(x.value, now) <= 0f) it.remove() else { tile(x.key); c.clipOutRect(dst); any = true } } }
        if (!waving) c.drawBitmap(b, 0f, 0f, null)
        c.restore()
        if (any) for (s in art.shapes) { val x = presses[s.key]; if (x == null && !waving) continue; drawMoving(c, l, s, x?.let { value(it, now) } ?: 0f, x, now, b, waving) }
    }
    private fun tile(k: Key) { dst.set(kotlin.math.floor(k.x), kotlin.math.floor(stripH + k.y), kotlin.math.ceil(k.x + k.w), kotlin.math.ceil(stripH + k.y + k.h)) }

    private fun drawMoving(c: Canvas, l: Look, s: KeyArt.Shape, v: Float, x: Press?, now: Long, b: Bitmap, waving: Boolean) {
        tile(s.key); dst.round(src); val cx = s.box.centerX(); val cy = s.box.centerY()
        val push = if (waving) fx.push(cx, cy, now, d) * l.f("wave") else 0f
        c.save()
        if (!still) {
            when (l.s("press")) {
                "sink" -> { c.translate(0f, 2.6f * d * v); c.scale(1 - 0.035f * v, 1 - 0.035f * v, cx, cy) }
                "lift" -> { c.translate(0f, -4.5f * d * v); c.scale(1 + 0.05f * v, 1 + 0.05f * v, cx, cy) }
                "shrink" -> c.scale(1 - 0.15f * v, 1 - 0.15f * v, cx, cy)
                "grow" -> c.scale(1 + 0.14f * v, 1 + 0.14f * v, cx, cy)
                "tilt" -> c.rotate(9f * v * (if ((x?.side ?: 0f) >= 0) 1 else -1), cx, cy)
                "wobble" -> { val a = (now - (x?.at ?: now)) / 1000f; val w = v * (if (x?.held == true) 1f else sin(a * 38f)); c.scale(1 + 0.10f * w, 1 - 0.10f * w, cx, cy) }
            }
            if (push > 0f) { c.translate(0f, -5f * d * push); c.scale(1 + 0.05f * push, 1 + 0.05f * push, cx, cy) }
        }
        c.drawBitmap(b, src, dst, pic)
        if (v > 0f) {
            val none = l.s("shape") == "none" || l.s("shape") == "line"; p.shader = null; p.style = Paint.Style.FILL; val col = x?.col ?: l.c("accent")
            if (l.s("press") == "invert") { if (v > 0.35f) { p.color = l.c("text"); c.drawPath(s.path, p); art.drawLabel(c, s, l.c("bg1")) } }
            else if (l.s("press") == "flash") { p.color = Colors.a(col, 0.80f * v); c.drawPath(s.path, p); if (!none) art.drawLabel(c, s, if (v > 0.5f) (if (Colors.contrast(col, l.c("onAccent")) > 3) l.c("onAccent") else l.c("text")) else l.c("text")) }
            else if (!none) { p.color = Colors.a(if (l.dark) Colors.mix(col, -1, 0.35f) else col, (if (still) 0.30f else 0.26f) * v); c.drawPath(s.path, p) }
            else if (l.s("shape") == "line") { p.color = Colors.a(col, v); c.drawPath(s.path, p) }
        }
        c.restore()
    }

    private fun drawEdge(c: Canvas, l: Look, e: Float) {
        val k = e * l.f("edge") * fx.strength.coerceAtMost(1f); val w = width.toFloat(); val h = height.toFloat(); val plus = l.dark
        val a = l.c("accent"); val b = l.c("accent2"); val m = (phase * 0.21f % 1f)
        Glow.draw(c, w * m, 0f, w * 0.45f, 26 * d, a, k, plus); Glow.draw(c, w * (1 - m), 0f, w * 0.35f, 20 * d, b, k * 0.8f, plus)
        Glow.draw(c, 0f, h * 0.55f, 18 * d, h * 0.55f, a, k * 0.9f, plus); Glow.draw(c, w, h * 0.55f, 18 * d, h * 0.55f, b, k * 0.9f, plus)
        p.shader = null; p.style = Paint.Style.FILL; p.color = Colors.a(Colors.mix(a, b, m), k); c.drawRect(0f, 0f, w, 1.4f * d, p)
    }

    override fun dispatchDraw(c: Canvas) {
        super.dispatchDraw(c)
        val now = clock(); val l = shown()
        if (panel == null || catcher != null) { if (!still) fx.draw(c, l, now, d, KeyArt.face(l)) else fx.clear() }
        val k = bubble; if (k != null) { if (now > bubbleOff) bubble = null else art.shapeOf(k)?.let { drawBubble(c, l, it) } }
        val g = popGrid; val pk = popKey; if (g != null && pk != null) drawPopup(c, l, pk, g)
        val took = System.nanoTime() - drawAt; draws[frames and 255] = took / 1000
        if (Trace.on) { val t2 = tallied(); t2.frames++; t2.draw += took; if (took > t2.worst) t2.worst = took }
    }

    private fun drawBubble(c: Canvas, l: Look, s: KeyArt.Shape) {
        val u = board.unit; val w = u * 1.12f; val h = rowH * 0.92f; val x = s.box.centerX().coerceIn(w / 2 + d, width - w / 2 - d); var y = s.box.top - h - d * 3; if (y < d) y = d
        dst.set(x - w / 2, y, x + w / 2, y + h); val r = min(w, h) * 0.3f
        card(c, l, r); t.typeface = KeyArt.face(l); t.color = readable(l); t.textSize = h * 0.62f; val tx = art.shown(s.key.text); val m = t.measureText(tx); if (m > w * 0.9f) t.textSize *= w * 0.9f / m
        c.drawText(tx, x, dst.centerY() - (t.ascent() + t.descent()) / 2, t)
    }
    /** Floating cards are always solid, so a letter shown there is easy to read over any background. */
    private fun card(c: Canvas, l: Look, r: Float) {
        p.shader = null; p.style = Paint.Style.FILL; p.color = 0x55000000; c.save(); c.translate(0f, 2 * d); c.drawRoundRect(dst, r, r, p); c.restore()
        p.color = Colors.over(Colors.a(l.c("key"), 1f), l.c("bg1"), if (l.f("keyA") < 0.5f) 0.22f else 1f); c.drawRoundRect(dst, r, r, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.2f * d; p.color = Colors.a(l.c("accent"), 0.9f); c.drawRoundRect(dst, r, r, p); p.style = Paint.Style.FILL
    }
    private fun readable(l: Look): Int { val bg = Colors.over(Colors.a(l.c("key"), 1f), l.c("bg1"), if (l.f("keyA") < 0.5f) 0.22f else 1f); return if (Colors.contrast(l.c("text"), bg) >= 4) l.c("text") else if (Colors.light(bg) > 0.5f) 0xFF000000.toInt() else -1 }

    private fun drawPopup(c: Canvas, l: Look, k: Key, g: PopupGrid) {
        val h = rowH * 0.85f; val total = h * g.rows; var bottom = stripH + k.y - d * 4; if (bottom - total < d) bottom = total + d
        dst.set(g.left - d * 2, bottom - total - d * 2, g.left + g.cols * g.step + d * 2, bottom + d * 2); if (dst.left < 0) dst.left = d / 2; if (dst.right > width) dst.right = width - d / 2
        val r = min(g.step, h) * 0.28f; card(c, l, r); t.typeface = KeyArt.face(l)
        for (i in g.options.indices) {
            val x0 = g.left + g.col(i) * g.step; val y0 = bottom - (g.row(i) + 1) * h; val on = i == popPick
            if (on) { dst.set(x0 + d * 2, y0 + d * 2, x0 + g.step - d * 2, y0 + h - d * 2); p.color = l.c("accent"); c.drawRoundRect(dst, r, r, p) }
            t.color = if (on) (if (Colors.contrast(l.c("accent"), l.c("onAccent")) > 3) l.c("onAccent") else if (Colors.light(l.c("accent")) > 0.5f) 0xFF000000.toInt() else -1) else readable(l); t.textSize = h * 0.52f; val s = art.shown(g.options[i]).let { if (k.text.length == 1 && k.text[0].isUpperCase()) it else it }; val m = t.measureText(s); if (m > g.step * 0.88f) t.textSize *= g.step * 0.88f / m
            if (s == com.urujlabs.thumbolt.core.Money.CHOOSE) { p.color = t.color; Icons.draw(c, "settings", x0 + g.step / 2, y0 + h / 2, h * 0.44f, p); p.style = Paint.Style.FILL } else c.drawText(s, x0 + g.step / 2, y0 + h / 2 - (t.ascent() + t.descent()) / 2, t)
        }
    }

    fun drop() { pipe.cancel(); running = false; Choreographer.getInstance().removeFrameCallback(frame); hand.removeCallbacksAndMessages(null); back.release(); painted.values.forEach { it.art.release() }; painted.clear(); feel.release(); fx.clear() }
    fun rest() { pipe.cancel(); presses.clear(); fx.clear(); bubble = null; popKey = null; feel.release() }
    /** For tests: the board as numbers. */
    fun keyPlace(k: Key) = floatArrayOf(k.cx, stripH + k.cy)
    val keysTop get() = stripH
    /** The color at the very bottom of the keyboard, for whatever the phone draws there. */
    val lowColor: Int get() = back.low() ?: shown().c("bg1")
}

object NativeDigits {
    fun of(l: Lang): String? {
        val z = when (l.script) { "DEVANAGARI" -> 0x966; "BENGALI" -> 0x9E6; "GURMUKHI" -> 0xA66; "GUJARATI" -> 0xAE6; "ORIYA" -> 0xB66; "TAMIL" -> 0xBE6; "TELUGU" -> 0xC66; "KANNADA" -> 0xCE6; "MALAYALAM" -> 0xD66; "THAI" -> 0xE50
            "ARABIC" -> if (l.code.take(2) in setOf("fa", "ur", "ps", "ks") || l.code.startsWith("pa")) 0x6F0 else 0x660; else -> return null }
        return String(CharArray(10) { (z + it).toChar() })
    }
}
