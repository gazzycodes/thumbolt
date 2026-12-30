package com.urujlabs.thumbolt.ime

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.BitmapFactory
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.UserManager
import android.util.Size
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InlineSuggestionsRequest
import android.view.inputmethod.InlineSuggestionsResponse
import android.view.inputmethod.InputMethodManager
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.inline.InlinePresentationSpec
import com.urujlabs.thumbolt.core.*
import com.urujlabs.thumbolt.look.Colors
import com.urujlabs.thumbolt.ui.MainActivity
import com.urujlabs.thumbolt.voice.VoiceBox
import java.io.File

/** The keyboard as Android sees it. */
class KeyboardService : InputMethodService(), Host, SharedPreferences.OnSharedPreferenceChangeListener {
    lateinit var settings: Settings; lateinit var memory: Memory
    private val model = NextLetters(); private lateinit var touch: TouchModel
    override val editor = Editor { currentInputConnection }
    var deck: Deck? = null; private set
    private val h = Handler(Looper.getMainLooper())
    private var clip: ClipboardManager? = null
    private var unlocked = false
    lateinit var voice: VoiceBox; private set

    override fun onCreate() {
        super.onCreate()
        prepare(this); settings = Settings(this); touch = TouchModel(model)
        memory = Memory(File(if (isOpen()) filesDir else createDeviceProtectedStorageContext().noBackupFilesDir, "kept")); openMemory()
        voice = VoiceBox(this, settings, { deck }) { startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("page", "mic")) }
        history = History(File(noBackupFilesDir, "history"), PhoneLock(this)); if (unlocked) history.tidy(settings.num("historyDays").toInt())
        clip = (getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)?.also { it.addPrimaryClipChangedListener(copied) }
        settings.listen(this); Pc.changed = { deck?.strip?.refresh(); deck?.openPanel?.let { if (it == "home" || it == "clipboard") deck?.panel?.refresh() } }; Pc.gone = { deck?.strip?.went(it) }; Pc.look(this)
        reach(); h.postDelayed({ missed() }, 1500)
        now = this
        record(); Recorder.begun(this)
        if (Trial.RECORDER) try { contentResolver.registerContentObserver(android.provider.Settings.Secure.getUriFor(android.provider.Settings.Secure.DEFAULT_INPUT_METHOD), false, chosen) } catch (_: Exception) { }
    }
    private fun record() { if (Trial.RECORDER) { Recorder.ready(this, settings, unlocked); deck?.strip?.refresh() } }
    /** Notes for the problem recorder: which keyboard the phone uses now, and whether one of our own keys asked for that. */
    private val chosen = object : android.database.ContentObserver(h) { override fun onChange(own: Boolean) { Trace.note("KEYBOARD", true) { "the phone now uses " + (try { android.provider.Settings.Secure.getString(contentResolver, android.provider.Settings.Secure.DEFAULT_INPUT_METHOD) } catch (_: Exception) { "?" })?.substringBefore('/') + (if (SystemClock.uptimeMillis() - askedAt < 20_000) ", after Other keyboard in our menu" else ", not through a key of ours") }; Trace.flush() } }
    private var askedAt = -60_000L
    private fun isOpen() = (getSystemService(Context.USER_SERVICE) as? UserManager)?.isUserUnlocked != false
    /** A text picked from the history. It goes into the app it was asked for from, as soon as that is back. */
    var give: Triple<String, String, Long>? = null
    private fun given() { val g = give ?: return; if (System.currentTimeMillis() - g.third > 60_000) { give = null; return }; if (editor.app == packageName || g.first != editor.app) return; give = null; h.postDelayed({ if (still() && editor.app == g.first) deck?.insert(g.second) }, 120) }
    /** Which app the keyboard was last used in, other than our own. */
    val from: String get() = if (editor.app != packageName) editor.app else ""
    /** Copies, drafts and learned touches are locked away until the phone is unlocked for the first time. */
    private fun openMemory() { if (unlocked || !isOpen()) return; unlocked = true; memory = Memory(File(filesDir, "kept")); memory.load(settings.num("draftDays"), settings.num("copyDays")); touch.load(memory.read("touch")); model.load(memory.read("next")); if (now != null) { record(); Recorder.begun(this) } }
    override fun onDestroy() { Trace.note("stop", true) { "Android took the keyboard down" }; Trace.flush(); if (Trial.RECORDER) try { contentResolver.unregisterContentObserver(chosen) } catch (_: Exception) { }; leave(); saveLearning(); memory.flush(); now = null; settings.ignore(this); Pc.changed = null; Pc.gone = null; clip?.removePrimaryClipChangedListener(copied); voice.stop(); h.removeCallbacksAndMessages(null); deck?.drop(); deck = null; super.onDestroy() }

    override fun onCreateInputView(): View {
        openMemory()
        deck?.drop()
        val k = Deck(this, settings, memory, touch, model, this); deck = k; loadPhoto()
        // Checked right before every frame. The very first time it opens, some phones say how tall their bar is only after the
        // window has its size. The keys then need one more layout, or the bottom row stays under that bar.
        val at = IntArray(2); var tries = 0; var gapTries = 0; var bandTries = 0
        val fit = ViewTreeObserver.OnPreDrawListener {
            k.rootWindowInsets?.let { k.inset = below(it) }; k.getLocationInWindow(at)
            if (at[1] < 0 || at[1] + k.height > k.rootView.height) { if (tries++ < 20) k.post { k.requestLayout() } } else tries = 0
            // The keyboard should end where its window ends. Where a phone keeps a band free below it, that band is taken, or at least painted.
            val gap = if (Build.VERSION.SDK_INT >= 30 && k.isShown && k.height > 0) k.rootView.height - at[1] - k.height else 0
            if (gap > 0 && gapTries < 6) { gapTries++; if (takeBand(k)) k.post { k.requestLayout() } } // Never more than a few times, or a phone that insists would keep it busy for good.
            if (gap != band && gap >= 0 && bandTries < 20) { bandTries++; band = gap; k.post { dress() } }
            true
        }
        k.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener { override fun onViewAttachedToWindow(v: View) { v.viewTreeObserver.addOnPreDrawListener(fit); v.requestApplyInsets() }; override fun onViewDetachedFromWindow(v: View) { v.viewTreeObserver.removeOnPreDrawListener(fit) } })
        k.setOnApplyWindowInsetsListener { _, i -> if (k.inset != below(i)) { k.inset = below(i); k.post { k.requestLayout() } }; i }
        return k
    }
    /**
     * Android draws its own hide arrow and globe into the keyboard's window. Newer versions, and phones with the gesture
     * line hidden, report less room than those icons really take, so the view that holds them is measured too.
     */
    private fun icons(): Int { if (Build.VERSION.SDK_INT < 31) return 0; val r = window?.window?.decorView as? ViewGroup ?: return 0; for (i in 0 until r.childCount) { val v = r.getChildAt(i); if (v is ViewGroup && v.childCount > 0 && v.isShown && "NavigationBarFrame" in v.javaClass.name) return v.height }; return 0 }
    /** The height of the whole screen. Asked once and after every turn, never while drawing. */
    private var tall = 0
    /** How much of the bottom belongs to the phone's own bar. */
    private fun below(i: WindowInsets): Int {
        @Suppress("DEPRECATION") if (Build.VERSION.SDK_INT < 30) {
            // Here the keys' place mostly ends above the phone's bar, which is reported all the same. Only what really lies under the bar counts.
            val r = deck?.takeIf { it.isAttachedToWindow && it.height > 0 } ?: return i.systemWindowInsetBottom; val at = IntArray(2); r.getLocationOnScreen(at)
            val all = tall.takeIf { it > 0 } ?: android.util.DisplayMetrics().also { (getSystemService(Context.WINDOW_SERVICE) as android.view.WindowManager).defaultDisplay.getRealMetrics(it) }.heightPixels.also { tall = it }
            return (i.systemWindowInsetBottom - (all - at[1] - r.height)).coerceIn(0, i.systemWindowInsetBottom)
        }
        val seen = i.getInsets(WindowInsets.Type.navigationBars() or WindowInsets.Type.displayCutout()).bottom; val icons = maxOf(icons(), i.getInsets(WindowInsets.Type.captionBar()).bottom); deck?.icons = icons > 0
        if (icons == 0 && edge()) return maxOf(seen, (8 * resources.displayMetrics.density).toInt()) // Room for the thumb that swipes home.
        // An app may hide the phone's bar, or the phone its gesture line. The icons are drawn all the same.
        val most = maxOf(seen, icons, i.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom)
        return if (most == 0 && Build.VERSION.SDK_INT >= 31 && gestures()) (40 * resources.displayMetrics.density).toInt() else most
    }
    /** How long whole frames take, counted per theme for the problem recorder. The numbers come from Android and cost next to nothing. */
    private var gauged: android.view.Window? = null
    private fun gauge() {
        if (!Trial.RECORDER || !Trace.on) return; val w = window?.window ?: return; if (gauged === w) return; gauged = w
        try { w.addOnFrameMetricsAvailableListener({ _, m, lost -> deck?.frame(m.getMetric(android.view.FrameMetrics.TOTAL_DURATION), if (Build.VERSION.SDK_INT >= 31) m.getMetric(android.view.FrameMetrics.GPU_DURATION) else 0L, lost) }, h) } catch (_: Exception) { gauged = null }
    }
    private fun gestures() = try { android.provider.Settings.Secure.getInt(contentResolver, "navigation_mode", 0) == 2 } catch (_: Exception) { false }
    /** Newer Androids let a keyboard put its own keys where the arrow and the globe are. Our menu has both. */
    private fun edge() = Build.VERSION.SDK_INT >= 35 && settings.on("edge")
    private var hiding = false
    private var band = 0
    /** Asks for a window that reaches the bottom edge of the screen, behind the hide arrow and the globe. */
    private fun reach() {
        if (Build.VERSION.SDK_INT < 30) return; val w = window?.window ?: return; w.setDecorFitsSystemWindows(false)
        // Only the bottom: with the phone sideways its bar stands at the side, and there the keys must stay clear of it.
        val a = w.attributes; val t = a.fitInsetsSides and WindowInsets.Side.BOTTOM.inv(); if (t != a.fitInsetsSides) { a.fitInsetsSides = t; w.attributes = a }
    }
    /** Takes back room that something around the keyboard keeps free below it. */
    private fun takeBand(k: View): Boolean {
        var v = k.parent; var did = false
        while (v is View) { val x = v as View; if (x.paddingBottom > 0) { x.setPadding(x.paddingLeft, x.paddingTop, x.paddingRight, 0); did = true }; val m = x.layoutParams as? ViewGroup.MarginLayoutParams; if (m != null && m.bottomMargin > 0) { m.bottomMargin = 0; x.layoutParams = m; did = true }; v = x.parent }
        return did
    }
    /** Paints only the band below the keyboard, for phones that won't let anything be placed there. */
    private class Band(private val color: Int, private val h: Int) : android.graphics.drawable.Drawable() {
        private val p = android.graphics.Paint().apply { color = this@Band.color }
        override fun draw(c: android.graphics.Canvas) { if (h > 0) c.drawRect(0f, (bounds.bottom - h).toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat(), p) }
        override fun setAlpha(a: Int) {}; override fun setColorFilter(f: android.graphics.ColorFilter?) {}
        @Deprecated("Asked for by older versions") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
    }
    override fun setInputView(v: View) { super.setInputView(v); dress(); v.requestApplyInsets(); gauge() }
    /** Lets the background run to the very bottom, behind the gesture bar. */
    private fun dress() {
        val w = window?.window ?: return; val k = deck ?: return; reach(); val low = k.lowColor; val dark = Colors.light(low) < 0.5f
        if (Build.VERSION.SDK_INT >= 30) w.setBackgroundDrawable(if (band > 0) Band(low, band) else android.graphics.drawable.ColorDrawable(0))
        if (Build.VERSION.SDK_INT >= 30) { w.insetsController?.setSystemBarsAppearance(if (dark) 0 else WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS, WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS) }
        else @Suppress("DEPRECATION") { val f = View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR; w.decorView.systemUiVisibility = if (dark) w.decorView.systemUiVisibility and f.inv() else w.decorView.systemUiVisibility or f }
        if (Build.VERSION.SDK_INT >= 30 && edge() != hiding) { hiding = edge(); w.insetsController?.let { if (hiding) it.hide(WindowInsets.Type.captionBar()) else it.show(WindowInsets.Type.captionBar()) }; k.requestApplyInsets(); k.invalidate() }
        if (Build.VERSION.SDK_INT >= 29) w.isNavigationBarContrastEnforced = false
        @Suppress("DEPRECATION") w.navigationBarColor = if (Build.VERSION.SDK_INT >= 30 && band == 0) 0 else low
    }
    fun loadPhoto() { val f = File(createDeviceProtectedStorageContext().filesDir, "photo.jpg"); deck?.photo = if (f.exists()) BitmapFactory.decodeFile(f.path) else null }

    override fun onStartInput(info: EditorInfo, restarting: Boolean) { super.onStartInput(info, restarting); Trace.note("window", true) { "${info.packageName} has the keys, type 0x${Integer.toHexString(info.inputType)}${if (restarting) ", again" else ""}" }; val p = info.packageName ?: return; if (p != visiting) { visiting = p; visit++ } }
    /** Counts up each time another app comes to the front. */
    private var visiting = ""; private var visit = 0; private var left = ""; private var leftIn = -1
    private var fieldKey = ""; private var startedAt = 0L
    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting); if (!unlocked) { openMemory(); if (unlocked && deck != null) setInputView(onCreateInputView()) }
        // Each app may have its own setup. Everything is read again only when the next app really differs.
        val pkg = info.packageName ?: ""; if (settings.scope != pkg) { val was = settings.scope; settings.scope = pkg; if (!settings.sameFor(was, pkg)) deck?.let { it.readSettings(); loadPhoto() } }
        val key = "${info.packageName}/${info.fieldId}/${info.inputType}/${info.imeOptions}"
        val k = deck ?: return
        // Some apps restart the field on every message or letter. The keys must not jump back to the start for that.
        if (restarting && key == fieldKey) { seenNow(); foreign = true; editor.start(info); k.autoCaps(); k.strip.refresh(); k.writer.moved(); if (watches) { h.removeCallbacks(look); h.postDelayed(look, 320) } }
        else {
            // Another box, or the same one asking for other keys, without a word about the end of the last one.
            if (restarting) leave()
            // Some apps start the very same box over a moment later. A menu that was just opened stays then.
            val menu = k.openPanel?.takeIf { key == fieldKey && SystemClock.uptimeMillis() - k.openedAt < 1500 }
            val again = key == fieldKey && SystemClock.uptimeMillis() - startedAt < 1500; startedAt = SystemClock.uptimeMillis()
            if (key != fieldKey && voice.running) voice.stop(); val before = fieldKey; fieldKey = key; if (!voice.running) k.strip.voice = null; editor.start(info); k.checkPower(); if (editor.tail.isEmpty() && editor.after.isEmpty() && left == "${editor.app}\t${editor.field}" && leftIn == visit) memory.vanished(editor.app, editor.field)
            // Coming back to an app: the first box there is the very place the person left, so an empty one has lost what was in it.
            memory.back = lefts.remove(editor.app)?.takeIf { it.second != visit }?.first ?: if (again) memory.back else 0L
            keeper.start(editor.app, editor.field, ""); keeper.on = drafting; tidyUp(); h.removeCallbacks(gone); shutMenu = k.openPanel?.takeIf { key == before }; shutAt = SystemClock.uptimeMillis(); k.startField(); pen.want = wanted(); pen.start(editor.app, if (pen.want > 0) editor.tail.toString() + editor.after else ""); given(); if (menu != null && k.openPanel == null) k.open(menu); carry(k); last = ""; rest = ""; typedHere = false; foreign = false }
        dress(); h.removeCallbacks(settle); h.postDelayed(settle, 450)
        Trace.hush = editor.secret; Trace.mask = editor.numeric || editor.kind == Rows.Field.RAW
        Trace.note("open", true) { if (editor.secret) "private field" else "$pkg, ${editor.kind} field ${info.fieldId}, type 0x${Integer.toHexString(info.inputType)}, options 0x${Integer.toHexString(info.imeOptions)}, ${if (restarting) "again" else "new"}, text ${editor.tail.length} before ${editor.after.length} after, ${if (editor.knows) "readable" else "not readable"}, fixes ${k.writer.level}" }
    }
    /** Coming back to a box with text in it: if that is what was left there, the app kept it itself. */
    private val settle = Runnable {
        if (settings.on("drafts") && still() && editor.remembers && !typedHere && editor.tail.isNotEmpty() && memory.drafts.any { it.app == editor.app })
            editor.whole()?.let { note(it); val id = memory.settled(editor.app, editor.field, it); keeper.see(it, false); if (id != 0L) keeper.joined(id); deck?.strip?.refresh() }
    }

    override fun onFinishInputView(finishing: Boolean) { deck?.tally(); Trace.note("close", true) { if (finishing) "for another field" else "keyboard goes away" }; Trace.flush(); val had = leave(); deck?.strip?.hidden(); if (had && !finishing) { h.postDelayed(gone, 350); h.postDelayed(gone, 1500); h.postDelayed(gone, 4000) }; voice.stop(); deck?.rest(); saveLearning(); super.onFinishInputView(finishing) }
    override fun onFinishInput() { leave(); super.onFinishInput() }
    override fun onWindowShown() { super.onWindowShown(); deck?.checkPower() }

    override fun onUpdateSelection(os: Int, oe: Int, ns: Int, ne: Int, cs: Int, ce: Int) {
        super.onUpdateSelection(os, oe, ns, ne, cs, ce)
        if (editor.foreign(ns, ne)) { seenNow(); foreign = true }
        if (editor.moved(ns, ne)) { unread = true; h.removeCallbacks(reread); h.postDelayed(reread, 16) }
    }
    private var unread = false
    private val reread = Runnable { unread = false; editor.refresh(); deck?.cursorMoved(); if (watches) { h.removeCallbacks(look); h.postDelayed(look, 300) } }

    // ---- drafts: looked at only when the thumbs rest
    private var last = ""; private var rest = ""; private var typedHere = false
    /** Something moved in the box that was not us, since the text was last looked at. */
    private var foreign = false
    /** Decides what becomes of the text in this box. */
    private val keeper = Keeper { memory }
    private val watches get() = typedHere || keeper.live
    /** What stands in the box as far as our own keys tell, kept before the app changes or empties it. Never asks the app. */
    private fun seenNow() { if (!watches || foreign) return; val t = editor.known(last, rest) ?: return; if (t.isNotBlank() && t != last) { note(t); keeper.see(t, true) } }
    /** Everything typed, for those who asked for that. */
    lateinit var history: History; private set
    private val pen by lazy { Pen({ history.add(it) }) }
    private fun wanted() = if (!unlocked || !editor.remembers || editor.numeric || settings.flag("historyPaused")) 0 else when (settings.pick("history")) { "all" -> 2; "unsent" -> 1; else -> 0 }
    override fun edited() {
        typedHere = true; if (!(drafting || pen.want > 0)) return; h.removeCallbacks(look); h.postDelayed(look, 320); h.removeCallbacks(safe); h.postDelayed(safe, 2500)
        keeper.on = drafting; if (drafting) { keeper.touched(); if (!holding) { holding = true; h.postDelayed(hold, 2500) } }
    }
    /** While someone types on and on, the text is put on the disk every few seconds all the same. One small file, and nothing at all when the thumbs rest. */
    private var holding = false
    private val hold = Runnable { holding = false; if (drafting && typedHere && still()) { val t = if (foreign) null else editor.known(last, rest); if (t != null) keeper.hold(t) else { peek(); keeper.hold() } } }
    /** During a longer pause the history gets it too. */
    private val safe = Runnable { if (typedHere && still()) pen.pause(); if (SystemClock.uptimeMillis() - learnedAt > 120_000) saveLearning() }
    private val drafting get() = editor.remembers && !editor.numeric && settings.on("drafts")
    private val look = Runnable { peek() }
    /** Is the phone still talking to the box these keys were typed into? Another window may have taken over without a word. */
    private fun still(): Boolean { val i = currentInputEditorInfo ?: return false; return i.packageName == editor.app && i.fieldId == editor.info.fieldId && i.inputType == editor.info.inputType }
    private fun note(t: String) { last = t; rest = t.drop(maxOf(editor.selStart, editor.selEnd)) }
    private fun peek() {
        if (!(drafting || pen.want > 0) || !still()) return
        val t = editor.whole() ?: editor.known(last, rest) ?: return; val own = if (t.isBlank()) editor.emptied else !foreign; foreign = false
        if (t.isBlank() && last.isNotBlank()) Trace.note("draft", true) { if (own) "deleted" else "the box was emptied, so sent" }
        pen.see(t, own); if (drafting) { keeper.see(t, own, sentLately()); if (keeper.waits) { h.removeCallbacks(stayed); h.postDelayed(stayed, 1500) } }; note(t)
    }
    private val stayed = Runnable { if (still() && isInputViewShown && editor.tail.isEmpty() && editor.after.isEmpty()) { keeper.stayed(); deck?.strip?.refresh() } }
    /** Shows and keeps what stands there this very moment, for the list of drafts. */
    override fun lookNow() { tidyUp(); if (watches) { h.removeCallbacks(look); peek(); if (typedHere) keeper.hold() } }
    private fun sentLately() = SystemClock.uptimeMillis() - editor.sentAt < 2500
    /** Many apps close the keyboard with their send button and empty the box only after that. */
    private val gone = Runnable { if (visit != leftIn || leftId == 0L && leftText.isEmpty() || !still() || left != "${editor.app}\t${editor.field}") return@Runnable; val t = editor.whole() ?: return@Runnable // Only the very box that was left. After going home another one, empty, may already be in its place.
        if (t.isBlank()) { val sure = sentLately() || sentThen; Trace.note("draft", true) { "empty after the keyboard went, " + if (sure) "so sent" else "perhaps sent" }; pen.sent(sure); if (leftId != 0L) memory.ended(leftId, editor.app, editor.field, leftText, if (sure) Memory.SENT else Memory.MAYBE); leftText = ""; if (sure) leftId = 0L }
        else if (leftHow == Memory.MAYBE && leftId != 0L && t.trim() == leftText.trim()) { leftHow = 0; Trace.note("draft", true) { "still in its box after the keyboard went, so not sent" }; memory.ended(leftId, editor.app, editor.field, leftText, 0) } }
    /** For each app, the writing that was left there last and when. */
    private val lefts = HashMap<String, Pair<Long, Int>>()
    private var leftText = ""; private var leftId = 0L; private var leftHow = 0; private var sentThen = false
    /**
     * Leaving may come right after the last letter, before anything was looked at. What our keys did since then is known, so
     * nothing is lost and the app is not asked.
     */
    private fun leave(): Boolean {
        h.removeCallbacks(look); h.removeCallbacks(safe); h.removeCallbacks(settle); h.removeCallbacks(hold); h.removeCallbacks(stayed); holding = false; if (!watches) { typedHere = false; last = ""; rest = ""; return false }
        // Some apps empty the box at the very moment it is left. Whether that was a send or only tidying up, nobody can say, unless a send key was just pressed.
        val zero = unread && editor.selStart == 0 && editor.selEnd == 0; val far = minOf(editor.selStart, editor.selEnd) > editor.tail.length; val t = if (foreign && (unread || far)) last else editor.known(last, rest) ?: last; val sure = sentLately()
        val how = if (t.isBlank()) 0 else if (zero) { if (sure) Memory.SENT else Memory.MAYBE } else if (editor.sending(t)) Memory.MAYBE else 0; // Send, and away before the app emptied the box: nobody saw it go.
        val had = t.isNotBlank() && how != Memory.SENT
        if (typedHere && pen.want > 0) { pen.see(t, editor.emptied); pen.leave(if (how == Memory.SENT) 1 else 0) }
        keeper.see(t, if (t.isBlank()) editor.emptied else !foreign, sure); val id = keeper.leave(t, how)
        if (had) { left = "${editor.app}\t${editor.field}"; leftIn = visit; leftText = t; leftId = id; leftHow = how; sentThen = sure; if (id != 0L && how == 0) lefts[editor.app] = id to visit; Trace.note("draft", true) { "kept, ${t.length} long" + if (how != 0) ", perhaps sent" else "" } }
        typedHere = false; foreign = false; last = ""; rest = ""; return had
    }
    private var tidiedAt = 0L
    /** What was to be forgotten goes on the day it is due, not only when the keyboard starts anew. */
    private fun tidyUp() { val now = System.currentTimeMillis(); if (!unlocked || now - tidiedAt < 900_000) return; tidiedAt = now; memory.tidy(settings.num("draftDays"), settings.num("copyDays")); history.tidy(settings.num("historyDays").toInt()) }
    private var learnedAt = 0L
    private var savedAt = 0L
    private var wordsAt = 0
    /** Everything that is only in memory so far goes to the disk, because someone is about to read it there. */
    fun tidyUpForMove() { saveLearning(); memory.saveWords(); memory.flush(); history.settle() }
    /** Things came over from this keyboard under its earlier name. */
    fun arrived() { memory.load(settings.num("draftDays"), settings.num("copyDays")); touch.load(memory.read("touch")); model.load(memory.read("next")); loadPhoto(); deck?.readSettings(); deck?.restyle() }
    private fun saveLearning() {
        if (!unlocked) return; learnedAt = SystemClock.uptimeMillis(); val n = memory.own.values.sum(); if (n != wordsAt) { wordsAt = n; memory.saveWords(); Files.words.learn(memory.own) }
        if (touch.seen == savedAt) return; savedAt = touch.seen; memory.write("touch", touch.save()); memory.write("next", model.save())
    }

    // ---- copies
    /** A copy made while Android had the keyboard stopped. Its time tells that it was never seen here. */
    private fun missed() {
        if (!unlocked || !settings.on("copies")) return
        try {
            val ds = clip?.primaryClipDescription ?: return; val at = ds.timestamp; val seen = memory.read("clip").toLongOrNull(); if (seen == null) { memory.write("clip", "$at"); return }
            if (at <= seen || System.currentTimeMillis() - at > settings.num("copyDays") * Memory.DAY) return; memory.write("clip", "$at")
            if (ds.extras?.getBoolean(if (Build.VERSION.SDK_INT >= 33) ClipDescription.EXTRA_IS_SENSITIVE else "android.content.extra.IS_SENSITIVE") == true) return
            val t = clip?.primaryClip?.getItemAt(0)?.text?.toString(); if (!t.isNullOrBlank() && memory.copies.none { it.text == t }) memory.keepCopy(t, "", at)
        } catch (_: Exception) { }
    }
    private val copied = ClipboardManager.OnPrimaryClipChangedListener {
        if (!unlocked) return@OnPrimaryClipChangedListener
        try {
            val c = clip?.primaryClip ?: return@OnPrimaryClipChangedListener; val ds = c.description; memory.write("clip", "${ds.timestamp}")
            val hidden = ds.extras?.getBoolean(if (Build.VERSION.SDK_INT >= 33) ClipDescription.EXTRA_IS_SENSITIVE else "android.content.extra.IS_SENSITIVE") == true
            val secret = editor.secret && isInputViewShown; val t = c.getItemAt(0)?.text?.toString()
            pass(t, ds.label?.toString(), hidden, secret)
            if (hidden || secret || t.isNullOrBlank() || !settings.on("copies")) return@OnPrimaryClipChangedListener
            memory.keepCopy(t, editor.app); deck?.strip?.fresh = t
        } catch (_: Exception) { }
    }

    /** On to the PC, if the person wants that and it is nothing private. */
    private fun pass(t: String?, label: String?, hidden: Boolean, secret: Boolean) {
        deck?.strip?.kept = null; if (!settings.on("toPc")) { Pc.drop(); return }
        when (Passing.way(t, label, hidden, secret, isInputViewShown && (editor.numeric || editor.kind == Rows.Field.RAW))) {
            Passing.Way.GO -> Pc.give(this, t!!)
            Passing.Way.ASK -> { Pc.older(); Trace.note("pc") { "a copy, ${t!!.length} long, looks private and was not sent" }; if (Pc.here) deck?.strip?.kept = t }
            Passing.Way.STAY -> Pc.older()
        }
    }
    override val pc get() = Pc.here
    override fun toPc(t: String) = Pc.give(this, t)

    // ---- passwords and codes from the phone's own autofill, shown on the strip
    override fun onCreateInlineSuggestionsRequest(ui: Bundle): InlineSuggestionsRequest? {
        if (Build.VERSION.SDK_INT < 30 || !settings.on("strip")) return null
        Trace.note("login", true) { "asked what can be shown" }
        return try {
            val d = resources.displayMetrics.density; val style = Bundle().apply { putStringArrayList("androidx.autofill.inline.ui.version:key", arrayListOf("androidx.autofill.inline.ui.version:v1")); putBundle("androidx.autofill.inline.ui.version:v1", Bundle().apply { putBoolean("style_v1", true) }) }
            val spec = InlinePresentationSpec.Builder(Size((60 * d).toInt(), (32 * d).toInt()), Size((280 * d).toInt(), (40 * d).toInt())).setStyle(style).build()
            InlineSuggestionsRequest.Builder(listOf(spec)).setMaxSuggestionCount(6).build()
        } catch (_: Throwable) { null }
    }
    /** Counts the times logins were offered, so that late ones for a box long left are not shown. */
    private var logins = 0
    /** Android itself holds on to a suggestion only weakly while another app draws it. Without this, tidying up memory at that moment loses it without a word. */
    private var held: List<Any> = emptyList()
    override fun onInlineSuggestionsResponse(r: InlineSuggestionsResponse): Boolean {
        val k = deck ?: return false; if (Build.VERSION.SDK_INT < 30) return false
        Trace.note("login", true) { "${r.inlineSuggestions.size} suggestions came" }
        if (r.inlineSuggestions.isEmpty()) { logins++; held = emptyList(); k.overlay(null); return false }
        val d = resources.displayMetrics.density; val ink = Ink(k.look); val kit = Kit(this, ink); val row = LinearLayout(this).apply { gravity = android.view.Gravity.CENTER_VERTICAL }
        val bar = LinearLayout(this).apply { gravity = android.view.Gravity.CENTER_VERTICAL; setBackgroundColor(ink.card); addView(kit.iconButton("x", "Hide", ink.accent, 40) { logins++; held = emptyList(); k.overlay(null) }); addView(HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false; addView(row) }, LinearLayout.LayoutParams(0, -1, 1f)) }
        // Another app draws each suggestion, and a busy phone can be slow or fail at that. The row above the keys gives way only once there is something to show.
        held = r.inlineSuggestions
        val mine = ++logins; val at = currentInputEditorInfo; fun here() = mine == logins && deck === k && currentInputEditorInfo.let { it != null && at != null && it.packageName == at.packageName && it.fieldId == at.fieldId }
        fun show(s: android.view.inputmethod.InlineSuggestion) { try { s.inflate(this, Size(ViewGroup.LayoutParams.WRAP_CONTENT, (38 * d).toInt()), mainExecutor) { v ->
            Trace.note("login", true) { if (v == null) "a suggestion that can't be shown" else "a suggestion, ${v.layoutParams?.width} by ${v.layoutParams?.height}" }
            if (v == null || !here()) return@inflate
            // Android has already given it the size it was drawn at. Any other size, wrapping included, would leave it with no width at all.
            row.addView(v, LinearLayout.LayoutParams(v.layoutParams?.width ?: -2, v.layoutParams?.height ?: (38 * d).toInt()).apply { marginEnd = (6 * d).toInt() }); if (bar.parent == null) k.overlay(bar) } } catch (x: Exception) { Trace.note("login", true) { "$x" } } }
        for (s in r.inlineSuggestions) show(s)
        return true
    }

    // ---- things only the service can do
    override fun act(name: String) {
        Trace.note("act") { name.substringBefore(':') }; if (name == "switch") askedAt = SystemClock.uptimeMillis()
        when {
            name == "odd" -> { val k = deck ?: return; Recorder.mark(k, window?.window?.decorView); if (k.openPanel != null) k.closePanel(); k.writer.odd() }
            name == "sendRecord" -> { requestHideSelf(0); Recorder.send(this, settings) }
            name == "hide" -> requestHideSelf(0)
            name == "switch" -> (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
            name == "voice" -> voice.toggle()
            else -> { requestHideSelf(0); startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP).putExtra("page", when { name == "settings" -> "home"; name == "editRow" -> "row:" + editor.app; name == "editLook" -> "editor"; name == "page:money" && settings.has("money") -> "money:" + editor.app; name.startsWith("page:") -> name.drop(5); else -> name })) }
        }
    }

    override fun onSharedPreferenceChanged(p: SharedPreferences?, key: String?) { if (Trial.RECORDER) { if (key != null && key.startsWith("record")) h.post { record() }; Trace.note("setting", true) { if (key in Settings.SPEC) "$key is now ${settings.value(key!!)}" else "$key changed" } }; h.removeCallbacks(reread2); h.post(reread2); if (key == "draftDays" || key == "copyDays" || key == "historyDays") h.post { tidiedAt = 0L; tidyUp() }; if (key == "forget") h.post { touch.forget(); model.forget() }; if (key == "historyPaused" || key == "history" || key == "apps") h.post { val w = wanted(); if (w != pen.want) { pen.want = w; pen.start(editor.app, editor.tail.toString() + editor.after) }; deck?.strip?.refresh() }; if (key == "photoAt") h.post { loadPhoto() }; if (key == "toPc" && !settings.on("toPc")) { Pc.drop(); h.post { deck?.strip?.kept = null } } }
    private val reread2 = Runnable { deck?.let { it.readSettings(); dress() } }
    override fun onConfigurationChanged(c: Configuration) { tall = 0; Trace.note("screen", true) { "${c.screenWidthDp} x ${c.screenHeightDp} dp, ${if (c.orientation == 2) "sideways" else "upright"}, ${if (c.uiMode and 48 == 32) "dark" else "light"}" }
        // Turning the phone builds the keyboard anew. A menu that was open is still wanted.
        (deck?.openPanel ?: shutMenu.takeIf { SystemClock.uptimeMillis() - shutAt < 2500 })?.let { carried = it; carriedFor = fieldKey; carriedAt = SystemClock.uptimeMillis() }; super.onConfigurationChanged(c); deck?.let { it.readSettings(); carry(it) } }
    private var carried: String? = null; private var carriedAt = 0L; private var carriedFor = ""
    /** On some versions the box starts over a moment before the word of the turn arrives, and that closes the menu. */
    private var shutMenu: String? = null; private var shutAt = 0L
    /** While the phone turns, Android 9 and 10 go through a moment with no box at all, so only the box the menu was opened in gets it back. */
    private fun carry(k: Deck) { val m = carried ?: return; if (SystemClock.uptimeMillis() - carriedAt > 5000 || k.closedAt > carriedAt) carried = null else if (k.openPanel == null && fieldKey == carriedFor) k.open(m) }
    override fun onEvaluateFullscreenMode() = false
    override fun onTrimMemory(level: Int) { Trace.note("memory", true) { "the phone asks for memory back, level $level" }; super.onTrimMemory(level); if (level >= TRIM_MEMORY_BACKGROUND) deck?.feel?.release() }

    companion object {
        /** The running keyboard, for the app's own pages and for tests. Same process, never handed out. */
        var now: KeyboardService? = null; private set
        private var ready = false
        /** The region the phone is set to comes first. Where it was when the keyboard was new comes second: many phones in India or Germany are set to US English. */
        fun region(s: Settings) {
            val pen = android.graphics.Paint(); Money.draws = { x -> x.codePointCount(0, x.length) > 1 || pen.hasGlyph(x) }
            val l = java.util.Locale.getDefault(); fun of(land: String?) = try { if (land.isNullOrEmpty()) null else java.util.Currency.getInstance(java.util.Locale("", land))?.currencyCode?.let { Money.sign(it, l.language) } } catch (_: Exception) { null }
            if (!s.flag("moneyHereSet")) { s.set("moneyHere", of(try { android.icu.util.TimeZone.getRegion(java.util.TimeZone.getDefault().id) } catch (_: Exception) { null }) ?: ""); s.set("moneyHereSet", true) }
            Settings.moneyAtStart = Money.start(of(l.country), s.text("moneyHere")).ifEmpty { Money.start("$") }
        }
        fun prepare(c: Context) {
            if (ready) return; ready = true; val a = c.applicationContext ?: c
            Files.words = Words { f -> try { Files.open(a, if (f == "en-names") "words/$f.txt" else "words/$f.bin").use { it.readBytes() } } catch (_: Exception) { null } }
            Langs.load(Files.open(c, "langs.txt").bufferedReader().readText())
            val s = Settings(c); region(s)
            if (s.text("languages").isEmpty()) { val tags = c.resources.configuration.locales.let { l -> List(l.size()) { l.get(it).toLanguageTag() } }; s.languages = listOf(Langs.closest(tags.firstOrNull() ?: "en")) }
        }
    }
}

/** Reads the lists that come with the app. */
object Files {
    var open: (Context, String) -> java.io.InputStream = { c, n -> c.assets.open(n) }
    /** One set of word lists for the keyboard and the app, read only when a language needs them. */
    lateinit var words: Words
}
