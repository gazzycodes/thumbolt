package com.urujlabs.thumbolt.ime

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.text.Selection
import android.text.SpannableStringBuilder
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.widget.ImageView
import com.urujlabs.thumbolt.core.*
import com.urujlabs.thumbolt.look.Colors
import com.urujlabs.thumbolt.look.Look

/** A text field that lives only in memory, so a preview can really be typed on without touching any app. */
class Pretend(view: View, private val changed: (CharSequence) -> Unit) : BaseInputConnection(view, true) {
    val text = SpannableStringBuilder().also { Selection.setSelection(it, 0) }
    override fun getEditable() = text
    override fun commitText(t: CharSequence?, n: Int) = super.commitText(t, n).also { changed(text) }
    override fun deleteSurroundingText(b: Int, a: Int) = super.deleteSurroundingText(b, a).also { changed(text) }
    override fun performEditorAction(a: Int): Boolean { text.clear(); changed(text); return true }
    override fun sendKeyEvent(e: KeyEvent): Boolean {
        if (e.action != KeyEvent.ACTION_DOWN) return true
        val s = Selection.getSelectionStart(text)
        when (e.keyCode) { KeyEvent.KEYCODE_DPAD_LEFT -> Selection.setSelection(text, (s - 1).coerceAtLeast(0)); KeyEvent.KEYCODE_DPAD_RIGHT -> Selection.setSelection(text, (s + 1).coerceAtMost(text.length)); KeyEvent.KEYCODE_DEL -> if (s > 0) text.delete(s - 1, s) }
        changed(text); return true
    }
    fun wipe() { text.clear(); Selection.setSelection(text, 0); changed(text) }
    companion object { fun info() = EditorInfo().apply { packageName = "preview"; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE; imeOptions = EditorInfo.IME_ACTION_SEND } }
}

/** A real keyboard for previews: same keys, same effects, typing into a [Pretend] field. */
class Preview(context: Context, settings: Settings, memory: Memory, private val doing: (String) -> Unit = {}, private val fixing: Boolean = false, changed: (CharSequence, Int) -> Unit) : FrameLayout(context) {
    lateinit var field: Pretend
    val deck: Deck
    init {
        val box = object : Host { override val editor = Editor { field }; override val preview = true; override val writes get() = fixing; override fun act(name: String) = doing(name) }
        deck = Deck(context, settings, memory, TouchModel(), NextLetters(), box)
        field = Pretend(this) { changed(it, Selection.getSelectionStart(it)) }
        box.editor.start(Pretend.info()); deck.startField(); addView(deck, LayoutParams(-1, -2))
    }
    fun wipe() { field.wipe(); deck.editor.refresh(); deck.pipe.reset(); deck.startField() }
}

/** One finger movement in a demonstration. Times are in ms from the one before. */
class Step(val wait: Long, val what: Char, val key: String, val dx: Float = 0f, val dy: Float = 0f, val id: Int = 0)

/**
 * Shows a gesture by really doing it: a small keyboard, moving thumbs, and the text that comes out. It plays
 * twice when it comes into view and then rests; tapping it plays it again.
 */
class Demo(context: Context, settings: Settings, memory: Memory, private val steps: List<Step>, private val start: String, private val scale: Float, fixing: Boolean = false, private val show: (CharSequence, Int) -> Unit) : FrameLayout(context) {
    private val p = Preview(context, settings, if (fixing) Memory(java.io.File(context.cacheDir, "none")) else memory, fixing = fixing) { t, s -> show(t, s) }
    private val h = Handler(Looper.getMainLooper()); private var left = 0
    private class Finger(var x: Float, var y: Float, var down: Boolean)
    private val fingers = HashMap<Int, Finger>(); private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    var playing = false; private set
    init { p.deck.swipesHere = steps.any { it.what == 'g' }; addView(p); p.pivotX = 0f; p.pivotY = 0f; p.scaleX = scale; p.scaleY = scale; setWillNotDraw(false); clipToOutline = true; contentDescription = "Demonstration, tap to play again"; isClickable = true; setOnClickListener { play(1) } }
    override fun onInterceptTouchEvent(e: MotionEvent) = true
    override fun onMeasure(ws: Int, hs: Int) { val w = MeasureSpec.getSize(ws); p.measure(MeasureSpec.makeMeasureSpec((w / scale).toInt(), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)); setMeasuredDimension(w, (p.measuredHeight * scale).toInt()) }
    override fun onLayout(c: Boolean, l: Int, t: Int, r: Int, b: Int) = p.layout(0, 0, p.measuredWidth, p.measuredHeight)
    override fun onAttachedToWindow() { super.onAttachedToWindow(); h.postDelayed({ play(2) }, 500) }
    override fun onDetachedFromWindow() { h.removeCallbacksAndMessages(null); p.deck.drop(); super.onDetachedFromWindow() }

    fun play(times: Int) { h.removeCallbacksAndMessages(null); left = times; playing = true; once() }
    private fun once() {
        fingers.clear(); p.wipe(); if (start.isNotEmpty()) p.deck.insert(start)
        var at = 500L
        for (s in steps) { at += s.wait; h.postDelayed({ act(s) }, at) }
        h.postDelayed({ fingers.clear(); invalidate(); if (--left > 0) once() else playing = false }, at + 1300)
    }
    private fun find(k: String): Key? { val b = p.deck.board; return when (k) { "space" -> b.find(Act.SPACE); "delete" -> b.find(Act.BACKSPACE); "shift" -> b.find(Act.SHIFT); "enter" -> b.find(Act.ENTER); "sym" -> b.find(Act.SYMBOLS) ?: b.find(Act.LETTERS); else -> if (k.startsWith("#")) { val (r, i) = k.drop(1).split('.').map { it.toInt() }; b.rows.getOrNull(r)?.filter { it.isChar }?.getOrNull(i) } else b.find(k) ?: b.find(k.uppercase()) } }
    private var last = 0f to 0f
    private fun act(s: Step) {
        val now = SystemClock.uptimeMillis(); val dk = p.deck; val u = dk.board.unit
        when (s.what) {
            'd' -> { val k = find(s.key) ?: return; val x = k.cx + s.dx * u; val y = k.cy + s.dy * dk.board.rowHeight; dk.pipe.down(s.id, x, y, now); fingers[s.id] = Finger(x, y + dk.keysTop, true); last = x to y }
            'm' -> { val f = fingers[s.id] ?: return; f.x += s.dx * u; f.y += s.dy * dk.board.rowHeight; dk.pipe.move(s.id, f.x, f.y - dk.keysTop, now) }
            // On towards another key: a share of the way that is left.
            'g' -> { val f = fingers[s.id] ?: return; val k = find(s.key) ?: return; f.x += (k.cx - f.x) * s.dx; f.y += (k.cy + dk.keysTop - f.y) * s.dx; dk.pipe.move(s.id, f.x, f.y - dk.keysTop, now) }
            // A tap on something the strip offers.
            's' -> { val at = dk.strip.placeOf(s.key); fingers[s.id] = Finger(at?.first ?: 0f, at?.second ?: 0f, true); if (at != null) { dk.strip.itemAt(s.key)?.run?.invoke(); h.postDelayed({ fingers[s.id]?.down = false; invalidate() }, 160) } else fingers.remove(s.id) }
            'u' -> { dk.pipe.up(s.id, now); fingers[s.id]?.down = false; dk.invalidate() }
        }
        invalidate()
    }
    override fun dispatchDraw(c: Canvas) {
        super.dispatchDraw(c); val d = resources.displayMetrics.density; val ac = p.deck.look.c("accent")
        for (f in fingers.values) { val x = f.x * scale; val y = f.y * scale; val r = (if (f.down) 15 else 19) * d; paint.style = Paint.Style.FILL; paint.color = Colors.a(-1, if (f.down) 0.45f else 0.16f); c.drawCircle(x, y, r, paint); paint.style = Paint.Style.STROKE; paint.strokeWidth = 2 * d; paint.color = Colors.a(if (p.deck.look.dark) -1 else ac, if (f.down) 0.95f else 0.4f); c.drawCircle(x, y, r, paint) }
    }

    companion object {
        fun type(s: String, gap: Long = 170): List<Step> = s.flatMapIndexed { i, c -> val k = if (c == ' ') "space" else c.toString(); listOf(Step(gap, 'd', k, id = i % 2), Step(70, 'u', k, id = i % 2)) }
        fun slide(key: String, dx: Float, n: Int = 14, hold: Long = 200): List<Step> = listOf(Step(300, 'd', key)) + List(n) { Step(if (it == 0) hold else 35, 'm', key, dx / n) } + Step(200, 'u', key)
        /** From letter to letter without lifting. */
        fun swipe(w: String, wait: Long = 500, id: Int = 0): List<Step> = listOf(Step(wait, 'd', w.take(1), id = id)) + w.drop(1).flatMap { c -> List(9) { i -> Step(if (i == 0) 45 else 24, 'g', c.toString(), 1f / (9 - i), id = id) } } + Step(60, 'u', "", id = id)
        fun drag(dx: Float, n: Int = 12, wait: Long = 200): List<Step> = List(n) { Step(if (it == 0) wait else 35, 'm', "", dx / n) }
    }
}

/** Small pictures of themes, painted off to the side and kept. */
object Thumbs {
    private val kept = object : android.util.LruCache<String, Bitmap>(24 * 1024 * 1024) { override fun sizeOf(k: String, v: Bitmap) = v.byteCount }
    private val worker by lazy { Handler(HandlerThread("thumbs", android.os.Process.THREAD_PRIORITY_BACKGROUND).apply { start() }.looper) }
    private val main = Handler(Looper.getMainLooper())

    fun paint(l: Look, w: Int, h: Int, d: Float, photo: Bitmap? = null): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(b)
        val top = h * 0.10f; val rh = (h * 0.98f - top) / 4; val board = BoardMaker.make(Langs.get("en"), Layer.LETTERS, BoardShape(w.toFloat(), rh, hints = false)); val dd = d * w / (360 * d) * 1.15f
        val back = Backdrop(); back.setup(l, w, h, dd, photo); back.draw(c, 3.4f, 0.55f)
        val art = KeyArt(); art.build(l, board, dd, top, h, 1.12f, false); c.drawBitmap(art.picture!!, 0f, 0f, null)
        val fx = Fx(); var t = 1000L
        for ((i, k) in listOf("s", "u", "h").withIndex()) { val key = board.find(k)!!; fx.hit(l, key.cx, top + key.cy, w.toFloat(), t, 0.7f, dd, k, i); t += 90 }
        fx.liftAll(t); fx.draw(c, l, t + 40, dd, KeyArt.face(l)); back.release(); art.release(); return b
    }
    fun into(v: ImageView, l: Look, w: Int, h: Int, photo: Bitmap? = null) {
        val key = l.json().toString().hashCode().toString() + "/$w/$h"; v.tag = key; val hit = kept.get(key); if (hit != null) { v.setImageBitmap(hit); return }
        v.setImageBitmap(null); val d = v.resources.displayMetrics.density
        worker.post { if (v.tag == key) { val b = kept.get(key) ?: paint(l, w, h, d, photo).also { kept.put(key, it) }; main.post { if (v.tag == key) v.setImageBitmap(b) } } }
    }
}
