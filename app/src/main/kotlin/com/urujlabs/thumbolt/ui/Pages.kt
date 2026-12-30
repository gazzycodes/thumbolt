package com.urujlabs.thumbolt.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.Settings.ACTION_INPUT_METHOD_SETTINGS
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.urujlabs.thumbolt.core.*
import com.urujlabs.thumbolt.ime.*
import com.urujlabs.thumbolt.look.*
import com.urujlabs.thumbolt.voice.Speech
import org.json.JSONObject
import java.io.File
import java.util.Locale

/** One page of the app. Pages are kept alive while others are on top, so going back lands on the same spot. */
abstract class Page(val app: MainActivity, val only: String? = null) {
    /** The main setup, or with [only] the setup of that one app. */
    val s: Settings = if (only == null) app.settings else Settings(app, only); val kit get() = app.kit; val ink get() = app.ink
    abstract val title: String
    open val card: String? = null
    /** Things to do on this page, always at the top right where no list can push them away. */
    open fun actions(): List<View> = emptyList()
    abstract fun body(): View
    /** Something that stays at the bottom, like the live keyboard in the editor. */
    open fun foot(): View? = null
    open fun gone() {}
    /** The keyboard went away: anything that would move the keys under someone's thumbs is done now and not while they type. */
    open fun rested() {}
    protected fun col(vararg v: View, gap: Number = 12) = kit.col(*v, gap = gap)
    protected fun <T : View> T.grow(): T { layoutParams = kit.lp(0, -2, 1f); return this }
    protected fun View.tap(what: String, f: () -> Unit) { with(kit) { this@tap.tap(what, f) } }
    protected fun head(t: String) = kit.text(t, 13, ink.accent, true).apply { setPadding(kit.dp(4), kit.dp(10), 0, 0); if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true }
    protected fun box(vararg v: View, gap: Number = 0) = kit.col(*v, gap = gap).apply { background = kit.shape(ink.card, 20, ink.line); setPadding(kit.dp(16), kit.dp(8), kit.dp(16), kit.dp(8)) }
    /** On an app's own pages: whose they are, and what happens to everything left alone. */
    protected fun whose(): Array<View> = if (only == null) emptyArray() else arrayOf(kit.row(Icon(app, "app-window", ink.accent, 22), kit.text("Only in ${Panels.appName(app, only)}. What you leave alone follows your main setup.", 14).grow(), gap = 12).apply { setPadding(kit.dp(16), kit.dp(12), kit.dp(16), kit.dp(12)); background = kit.shape(Colors.a(ink.accent, 0.14f), 16, ink.accent) })
    protected fun note(t: String) = kit.text(t, 14, ink.soft).apply { setLineSpacing(0f, 1.1f) }

    /** One setting with its explanation right under its name. */
    protected fun line(x: Setting, changed: () -> Unit = {}): View {
        if (only == null) return part(x, changed)
        val hold = LinearLayout(app).apply { orientation = LinearLayout.VERTICAL }
        fun back() { while (hold.childCount > 1) hold.removeViewAt(1); if (s.has(x.key)) hold.addView(kit.row(kit.chip("Follow the main setup", false, "undo-2") { s.follow(x.key); hold.removeAllViews(); hold.addView(part(x) { changed(); back() }); changed() }).apply { setPadding(0, 0, 0, kit.dp(10)) }) }
        hold.addView(part(x) { changed(); back() }); back(); return hold
    }
    private fun part(x: Setting, changed: () -> Unit): View {
        val name = kit.text(x.title, 16, bold = false); val info = if (x.info.isNotEmpty()) kit.text(x.info, 13, ink.soft) else null
        val words = kit.col(*listOfNotNull(name, info).toTypedArray(), gap = 2).grow()
        return when (x.kind) {
            Setting.Kind.SWITCH -> { lateinit var whole: View; lateinit var t: Toggle; t = Toggle(app, ink, s.on(x.key)) { val n = Flair.amount(app, s); s.set(x.key, it); app.act(x.key, whole, it, maxOf(n, Flair.amount(app, s)), t); changed() }; t.contentDescription = x.title; kit.row(words, t, gap = 14).apply { whole = this; setPadding(0, kit.dp(10), 0, kit.dp(10)); isClickable = true; setOnClickListener { t.performClick() } } }
            Setting.Kind.RANGE -> {
                val v = kit.text("", 14, ink.accent, true); fun show() { val n = s.num(x.key); v.text = (if (x.unit == "ms" || x.unit == "dp" || x.unit == "days" || x.unit == "s") n.toInt().toString() + " " + x.unit else if (x.unit == "own") (if (kotlin.math.abs(n) < 0.01f) "As in the theme" else "%+d%%".format((n * 100).toInt())) else if (x.unit == "×") "%.2f×".format(n) else "${(n * 100).toInt()}%") }; show()
                kit.col(kit.row(words, v, gap = 12), Slider(app, ink, s.num(x.key), x.min, x.max, x.default as Float, { changed() }) { s.set(x.key, it); show() }.apply { contentDescription = x.title }, gap = 2).apply { setPadding(0, kit.dp(10), 0, kit.dp(2)) }
            }
            Setting.Kind.CHOICE -> { val hold = FrameLayout(app); fun fill() { hold.removeAllViews(); hold.addView(kit.wrap(x.options.map { (k, n) -> kit.chip(n, s.pick(x.key) == k) { s.set(x.key, k); fill(); changed() } })) }; fill(); kit.col(words.apply { layoutParams = kit.lp(-1, -2) }, hold, gap = 8).apply { setPadding(0, kit.dp(10), 0, kit.dp(12)) } }
        }
    }
    protected fun lines(page: String, those: (Setting) -> Boolean = { true }, changed: () -> Unit = {}): List<View> = Settings.ALL.filter { it.page == page && it.key !in Settings.away && those(it) && !(only != null && it.key in Settings.SHARED) }.groupBy { it.head }.flatMap { (h, l) -> listOf(head(h), box(*l.map { line(it, changed) }.toTypedArray())) }
    /** A row that opens something. The arrow says so. */
    protected fun go(icon: String, t: String, sub: String, badge: String? = null, f: () -> Unit): View = kit.row(FrameLayout(app).apply { background = kit.shape(Colors.a(ink.accent, 0.16f), 14); addView(Icon(app, icon, ink.accent, 22), FrameLayout.LayoutParams(kit.dp(22), kit.dp(22), Gravity.CENTER)); layoutParams = kit.lp(kit.dp(44), kit.dp(44)) }, kit.col(kit.text(t, 16, bold = true), kit.text(sub, 13, ink.soft), gap = 1).grow(), *(if (badge != null) arrayOf<View>(kit.text(badge, 13, ink.accent, true)) else emptyArray()), Icon(app, "chevron-right", ink.soft, 20), gap = 14).apply { setPadding(kit.dp(14), kit.dp(12), kit.dp(12), kit.dp(12)); background = kit.press(ink.card, 20, ink.line); tap("$t. $sub", f) }
    protected fun resetChip(page: String) = kit.chip("Reset", false, "rotate-ccw") { app.sure(if (only == null) "Put this page back to how it came?" else "Let this whole page follow your main setup again?", "Reset") { s.reset(page); app.again() } }
    protected fun field(hint: String, value: String = "", many: Boolean = false, change: (String) -> Unit = {}): EditText = EditText(app).apply {
        setText(value); this.hint = hint; setTextColor(ink.text); setHintTextColor(ink.soft); textSize = 16f; background = kit.shape(ink.high, 16, ink.line); setPadding(kit.dp(16), kit.dp(13), kit.dp(16), kit.dp(13)); inputType = InputType.TYPE_CLASS_TEXT or (if (many) InputType.TYPE_TEXT_FLAG_MULTI_LINE else 0); if (many) { minLines = 3; gravity = Gravity.TOP }
        addTextChangedListener(object : TextWatcher { override fun beforeTextChanged(a: CharSequence?, b: Int, c: Int, d: Int) {}; override fun onTextChanged(a: CharSequence?, b: Int, c: Int, d: Int) {}; override fun afterTextChanged(e: Editable?) = change(e.toString()) })
    }
}

class HomePage(a: MainActivity) : Page(a) {
    override val title = app.applicationInfo.loadLabel(app.packageManager).toString()
    override fun actions() = listOf(kit.iconButton("search", "Search settings", ink.accent, 44, ink.card) { app.open(SearchPage(app)) }, kit.iconButton("circle-help", "Guide", ink.accent, 44, ink.card) { app.open(GuidePage(app)) })
    override fun body(): View {
        val out = ArrayList<View>(); val st = app.status()
        if (st < 2) out += box(kit.text(if (st == 0) "Two steps and you can type" else "One step left", 19, bold = true), note(if (st == 0) "Android asks you to allow every new keyboard. It warns that a keyboard can read what you type, which is true of all of them. This one has no internet permission, so it can't send what you type anywhere." else "Pick ${title} as the keyboard your phone uses."), kit.row(kit.button(if (st == 0) "1. Allow it" else "Allowed", if (st == 0) null else "check", st == 0) { app.startActivity(Intent(ACTION_INPUT_METHOD_SETTINGS)) }, kit.button("2. Switch to it", null, st == 1) { app.pickKeyboard() }, gap = 10), gap = 12).apply { setPadding(kit.dp(18), kit.dp(18), kit.dp(18), kit.dp(18)); background = kit.shape(ink.card, 24, ink.accent, 2) }
        else if (!s.flag("chosen")) out += choices()
        val before = Fetch.earlier(app)
        if (before != null && !s.flag("moved") && !s.flag("moveNot")) out += box(kit.text("Bring everything over", 19, bold = true), note("You had this keyboard as ${Fetch.called(app, before)}. Your settings, themes and what it learned can come along, so you don't start from nothing."), kit.row(kit.button("Bring it over", "download") { app.open(MovePage(app, before)) }, kit.button("Not now", null, false) { s.set("moveNot", true); app.again() }, gap = 10), gap = 10).apply { setPadding(kit.dp(18), kit.dp(16), kit.dp(18), kit.dp(16)) }
        // Everything is here and this one is in use, so two keyboards of the same maker only get in each other's way.
        if (before != null && st == 2 && s.flag("moved") && !s.flag("oldStays")) { val old = Fetch.called(app, before); out += box(kit.text("$old can go now", 19, bold = true), note("Your things are here, and this is the keyboard your phone uses. Android's page for $old has Uninstall."), kit.wrap(listOf(kit.button("Remove $old", "trash-2") { app.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:$before"))) }, kit.button("Keep it", null, false) { s.set("oldStays", true); app.again() })), gap = 10).apply { setPadding(kit.dp(18), kit.dp(16), kit.dp(18), kit.dp(16)) } }
        out += field("Type here to try it", many = false).apply { inputType = inputType or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE; app.tryField = this }
        val look = s.currentLook(app.night)
        out += head("Yours"); out += kit.col(
            go("spell-check", "Autocorrect and punctuation", "Fixes, suggestions, capitals, spaces, your own words", Settings.SPEC["fix"]!!.options.first { it.first == s.pick("fix") }.second) { app.open(CorrectPage(app)) },
            go("palette", "Themes", "Pick one, change any detail, or make your own", look.name) { app.open(LooksPage(app)) },
            go("keyboard", "Keys and size", "Rows, height, one hand, money symbols, your own letters") { app.open(BoardPage(app)) },
            go("brain", "What it learned", "Your thumbs, words and habits, to look at or take back") { app.open(LearnedPage(app)) },
            go("app-window", "Per app", "Its own theme, size, sound, voice or correction in any app", s.ownApps.size.takeIf { it > 0 }?.toString()) { app.open(AppsPage(app)) },
            go("languages", "Languages", "Any of ${Langs.codes.size}, mixed as you like", s.languages.size.toString()) { app.open(LanguagesPage(app)) },
            go("hand", "Typing", "Speed, learning, gestures") { app.open(SettingsPage(app, "typing", "Typing", "fast")) },
            go("vibrate", "Feel", "Vibration, sound, effects, day and night") { app.open(SettingsPage(app, "feel", "Feel", "looks")) }, gap = 8)
        out += head("Helpers"); out += kit.col(
            go("sliders-horizontal", "App rows", "What the strip shows in each app") { app.open(RowsPage(app)) },
            go("zap", "Shortcuts", "Optional. A few letters you pick that stand for a longer text", s.shortcuts.size.takeIf { it > 0 }?.toString()) { app.open(ShortcutsPage(app)) },
            go("history", "Drafts and history", if (s.pick("history") == "all") "Everything you typed, to search and use again" else "Unsent text, and everything you typed if you like") { app.open(HistoryPage(app)) },
            go("clipboard", "What is kept", "Drafts, history and copies: how much and how long") { app.open(SettingsPage(app, "memory", "What is kept", "drafts")) },
            go("mic", "Voice", "Talk and type in the same message") { app.open(VoicePage(app)) }, gap = 8)
        out += head("More"); out += kit.col(
            go("gauge", "Speed test", "How fast, how exact, and which words went wrong") { app.open(SpeedPage(app)) },
            go("circle-help", "Guide", "A one-minute start, or everything by topic") { app.open(GuidePage(app)) },
            go("shield", "Privacy", "What is kept on this phone, and how to erase it") { app.open(PrivacyPage(app)) },
            *(if (Trial.RECORDER) arrayOf<View>(go("flag", "Problem recorder", "Only while this app is being built. Mark what was odd and send it", if (s.flagOr("recorder", true)) "On" else "Off") { app.open(RecordPage(app)) }) else emptyArray()),
            go("download", "Backup", "Save or bring back all your settings and themes") { app.open(BackupPage(app)) },
            *(if (before != null) arrayOf<View>(go("history", "Bring everything over", "From ${Fetch.called(app, before)}, its earlier name") { app.open(MovePage(app, before)) }) else emptyArray()),
            go("info", "About", "The open data inside, and who made it") { app.open(AboutPage(app)) }, gap = 8)
        return col(*out.toTypedArray())
    }
    /** The few choices that change how typing feels, once, with everything else left for later. */
    private fun choices(): View {
        val hold = FrameLayout(app)
        fun fill() {
            fun pick(t: String, info: String, vararg o: Pair<String, Boolean>, set: (Int) -> Unit) = kit.col(kit.text(t, 16, bold = true), kit.text(info, 13, ink.soft), kit.wrap(o.mapIndexed { i, x -> kit.chip(x.first, x.second) { set(i); fill() } }), gap = 7)
            val f = s.pick("fix"); val h = s.num("height"); hold.removeAllViews()
            hold.addView(box(kit.text("Make it feel right", 19, bold = true), note("Three choices. Try them in the box below, and change them any time."),
                pick("Autocorrect", when (f) { "off" -> "Your words stay exactly as you type them."; "gentle" -> "Fixes clear slips. Delete takes a fix back."; else -> "Fixes more, also when it is less sure. Delete takes a fix back." }, "Off" to (f == "off"), "Gentle" to (f == "gentle"), "Full" to (f == "full")) { s.set("fix", listOf("off", "gentle", "full")[it]) },
                pick("Letters appear", if (s.on("onTouch")) "The moment your thumb lands. Fastest, and a little new at first." else "When your thumb lifts, as on most keyboards.", "On touch" to s.on("onTouch"), "On lifting" to !s.on("onTouch")) { s.set("onTouch", it == 0) },
                pick("Key size", "Usual is as tall as most keyboards.", "Low" to (h < 0.95f), "Usual" to (h in 0.95f..1.05f), "Tall" to (h > 1.05f)) { s.set("height", listOf(0.9f, 1f, 1.12f)[it]) },
                kit.row(kit.button("Done", "check") { s.set("chosen", true); s.set("welcomed", true); app.again() }, kit.button("Show me around", "play", false) { s.set("chosen", true); s.set("welcomed", true); app.open(GuidePage(app)) }, gap = 10), gap = 16).apply { setPadding(kit.dp(18), kit.dp(18), kit.dp(18), kit.dp(18)); background = kit.shape(ink.card, 24, ink.accent, 2) })
        }
        fill(); return hold
    }
}

open class SettingsPage(a: MainActivity, val page: String, override val title: String, override val card: String?, only: String? = null) : Page(a, only) {
    override fun actions() = listOf(resetChip(page))
    private var p: Preview? = null
    override fun body(): View = col(*whose(), *lines(page) { if (page == "feel") p?.deck?.readSettings() }.toTypedArray(), gap = 10)
    /** Where effects are set, there are keys to try them on. */
    override fun foot(): View? { if (page != "feel") return null; p?.deck?.drop(); return Preview(app, s, app.memory) { _, _ -> }.also { p = it; it.deck.photo = app.photo(); it.deck.inset = app.barBelow } }
    override fun gone() { p?.deck?.drop(); p = null }
}

class SearchPage(a: MainActivity) : Page(a) {
    private class Place(val page: String, val icon: String, val title: String, val sub: String, val also: String)
    private val PLACES = listOf(
        Place("correct", "spell-check", "Autocorrect and punctuation", "Fixes, suggestions, capitals and spaces", "auto correct autocorrection spelling spell check grammar typo capital punctuation suggestion prediction formatting words"),
        Place("fixall", "wand-sparkles", "Fix it all", "Pick what one tap changes in a whole message", "button format proofread whole message grammar"), Place("correct", "space", "Missed spaces", "Put in the spaces your thumb missed, and how sure it has to be", "space spacing between words joined together run glued split separate gap autocorrect"), Place("fixes", "history", "Recent corrections", "What was changed lately, to undo or keep", "autocorrect undo history"), Place("words", "book-open", "Your words", "Words it learned, never changes, or always changes", "dictionary words saved personal autocorrect rule"),
        Place("learned", "brain", "What it learned", "Your thumbs, words and habits", "learn learned learning memory forget personal adapt smart ai"), Place("apps", "app-window", "Per app", "Its own setup in any app", "each app different whatsapp per-app"), Place("looks", "palette", "Themes", "Pick one or make your own", "theme color colour background wallpaper dark light"), Place("board", "keyboard", "Keys and size", "Rows, height, one hand", "resize bigger smaller number row layout"), Place("money", "coins", "Money symbols", "Which ones are on the keys, and where", "money currency currencies symbol symbols sign signs dollar rupee euro pound yen won cent bitcoin peso coin cash price \$ ₹ € £ ¥ " + Money.ALL.joinToString(" ") { it.sign + " " + it.name + " " + it.also + " " + it.codes.joinToString(" ") }),
        Place("languages", "languages", "Languages", "Add or remove languages", "language layout qwerty azerty"), Place("shortcuts", "zap", "Shortcuts", "Letters that stand for a longer text", "text expansion snippets saved"), Place("history", "history", "Drafts and history", "Find what you typed, sent, deleted or left unsent", "history typed deleted sent search old text recover lost log"), Place("memory", "clipboard", "What is kept", "Drafts, history and copies", "clipboard history saved words unsent"),
        Place("voice", "mic", "Voice", "Talking in place of typing", "speech dictation microphone"), Place("speed", "gauge", "Speed test", "How fast, how exact, and what went wrong", "wpm words a minute typing test race monkeytype practice accuracy mistakes errors strict difficulty"), Place("privacy", "shield", "Privacy", "What is kept, and how to erase it", "delete data erase forget"), Place("backup", "download", "Backup", "Save or bring back your setup", "export import restore"))
    override val title = "Search"
    private val pages = mapOf("correct" to "Autocorrect and punctuation", "fixall" to "Fix it all", "typing" to "Typing", "board" to "Keys and size", "feel" to "Feel", "memory" to "What is kept", "voice" to "Voice", "speed" to "Speed test")
    override fun body(): View {
        val out = LinearLayout(app).apply { orientation = LinearLayout.VERTICAL }
        fun show(q: String) {
            out.removeAllViews(); val w = q.trim().lowercase(); if (w.length < 2 && w.all { it.isLetterOrDigit() }) { out.addView(note("Try \"autocorrect\", \"capital\", \"height\", \"glow\" or \"copy\".")); return }
            fun hit(vararg t: String) = t.any { it.lowercase().contains(w) }
            val found = Settings.ALL.filter { it.key !in Settings.away && (hit(it.title, it.info, it.head, it.also) || it.options.any { o -> hit(o.second) }) }.groupBy { it.page }
            val places = PLACES.filter { hit(it.title, it.sub, it.also) }; if (places.isNotEmpty()) { out.addView(head("Pages")); for (x in places) out.addView(go(x.icon, x.title, x.sub) { app.go(x.page) }, kit.lp(-1, -2).apply { topMargin = kit.dp(8) }) }
            for ((p, l) in found) { out.addView(head(pages[p] ?: p)); out.addView(box(*l.map { line(it) }.toTypedArray()), kit.lp(-1, -2).apply { topMargin = kit.dp(8) }) }
            val looks = Look.FIELDS.filter { hit(it.title, it.info, it.group) || it.options.any { o -> hit(o.second) } }
            if (looks.isNotEmpty()) { out.addView(head("In the theme editor")); for (g in looks.map { it.group }.distinct()) out.addView(go("brush", g, looks.filter { it.group == g }.joinToString(", ") { it.title }) { app.open(EditorPage(app, s.currentLook(app.night), g)) }, kit.lp(-1, -2).apply { topMargin = kit.dp(8) }) }
            val cards = Guide.ALL.filter { hit(it.title, it.text) }; if (cards.isNotEmpty()) { out.addView(head("In the guide")); for (c in cards) out.addView(go(c.icon, c.title, c.text.substringBefore('.') + ".") { app.open(GuidePage(app, c.id)) }, kit.lp(-1, -2).apply { topMargin = kit.dp(8) }) }
            if (out.childCount == 0) out.addView(note("Nothing by that name."))
        }
        val f = field("What are you looking for?") { show(it) }; show(""); f.post { f.requestFocus(); app.keys(f) }
        return col(f, out)
    }
}

class LooksPage(a: MainActivity, only: String? = null) : Page(a, only) {
    override val title = "Themes"; override val card = "looks"
    private var family = "All"; private var night = false
    override fun actions() = listOf(kit.chip("Surprise me", true, "dices") { val l = Looks.surprise(System.nanoTime()); s.keep(l); put(l.id); app.open(EditorPage(app, l, only = only)) })
    private fun put(id: String) { if (night) s.nightLookId = id else s.lookId = id; app.restyle() }
    override fun body(): View {
        val out = LinearLayout(app).apply { orientation = LinearLayout.VERTICAL }; val grid = LinearLayout(app).apply { orientation = LinearLayout.VERTICAL }; val chips = FrameLayout(app)
        fun fill() {
            val mine = s.mine; val fams = listOf("All") + (if (mine.isNotEmpty()) listOf("Mine") else emptyList()) + Looks.FAMILIES
            chips.removeAllViews(); chips.addView(kit.wrap(fams.map { f -> kit.chip(f, f == family) { family = f; fill() } }))
            grid.removeAllViews(); val all = when (family) { "All" -> mine + Looks.ALL; "Mine" -> mine; else -> Looks.ALL.filter { it.family == family } }; val cols = if (app.wide) 4 else 2; val now = if (night) s.nightLookId else s.lookId
            val w = (app.resources.displayMetrics.widthPixels - kit.dp(16 * 2 + 10 * (cols - 1) + 16 * cols)) / cols; val h = w * 64 / 100
            for (r in all.chunked(cols)) grid.addView(LinearLayout(app).apply {
                for (l in r) { val on = l.id == now
                    addView(LinearLayout(app).apply {
                        orientation = LinearLayout.VERTICAL; setPadding(kit.dp(8), kit.dp(8), kit.dp(8), kit.dp(6)); background = kit.press(ink.card, 20, if (on) ink.accent else ink.line).also { if (on) (it.getDrawable(0) as android.graphics.drawable.GradientDrawable).setStroke(kit.dp(3), ink.accent) }
                        addView(ImageView(app).apply { clipToOutline = true; outlineProvider = object : android.view.ViewOutlineProvider() { override fun getOutline(v: View, o: android.graphics.Outline) = o.setRoundRect(0, 0, v.width, v.height, kit.dp(13).toFloat()) }; Thumbs.into(this, l, w, h, if (l.s("bgKind") == "photo") app.photo() else null) }, LinearLayout.LayoutParams(w, h))
                        addView(kit.row(kit.text(l.name, 14, bold = true, lines = 1).grow(), *(if (on) arrayOf<View>(Icon(app, "check", ink.accent, 18)) else emptyArray()), kit.iconButton("brush", "Change ${l.name}", ink.accent, 36, ink.high) { app.open(EditorPage(app, l, only = only)) }, gap = 4).apply { setPadding(kit.dp(4), kit.dp(6), 0, 0) })
                        if (l.about.isNotEmpty()) addView(kit.text(l.about, 12, ink.soft, lines = 2).apply { setPadding(kit.dp(4), 0, kit.dp(4), kit.dp(2)); minLines = 2 })
                        tap("Use ${l.name}" + if (on) ", in use" else "") { put(l.id); fill() }
                    }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = if (l !== r.last()) kit.dp(10) else 0 }) }
                repeat(cols - r.size) { addView(View(app), LinearLayout.LayoutParams(0, 1, 1f).apply { marginStart = kit.dp(10) }) }
            }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = kit.dp(10) })
        }
        fill(); for (w in whose()) out.addView(w, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = kit.dp(12) })
        if (only != null && s.has("look")) out.addView(kit.row(kit.chip("Follow the main theme", false, "undo-2") { s.follow("look"); s.follow("nightLook"); app.again() }), LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = kit.dp(12) })
        if (s.on("dayNight")) out.addView(kit.wrap(listOf(kit.chip("Day theme", !night, "sun") { night = false; app.again() }, kit.chip("Night theme", night, "moon") { night = true; app.again() })), LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = kit.dp(12) })
        out.addView(kit.row(kit.button("Change this theme", "brush") { app.open(EditorPage(app, s.look(if (night) s.nightLookId else s.lookId), only = only)) }, kit.button("Bring one in", "download", false) { bring() }, gap = 10)); out.addView(chips, LinearLayout.LayoutParams(-1, -2).apply { topMargin = kit.dp(14); bottomMargin = kit.dp(14) }); out.addView(grid)
        return out
    }
    private fun bring() = app.askText("Paste a theme someone shared", "", true) { t ->
        val l = try { Look.from(JSONObject(t.substring(t.indexOf('{'), t.lastIndexOf('}') + 1))) } catch (_: Exception) { null }
        if (l == null) app.say("That text is not a theme") else { val n = l.named("shared-" + System.currentTimeMillis(), l.name); s.keep(n); put(n.id); app.say("${n.name} is on"); app.again() }
    }
}

/** Every detail of a theme, with the real keyboard underneath changing as you go. */
class EditorPage(a: MainActivity, start: Look, private var group: String = Look.GROUPS.first(), only: String? = null) : Page(a, only) {
    override val title = "Editor"; override val card = "looks"
    private val origin = start; private var look = start; private val undo = ArrayDeque<Look>(); private val redo = ArrayDeque<Look>()
    private var preview: Preview? = null; private val hold = LinearLayout(app).apply { orientation = LinearLayout.VERTICAL }; private val tools = LinearLayout(app); private var lastKey = ""
    init { app.editing = true }
    override fun gone() { app.editing = false; preview?.deck?.drop(); preview = null }
    val changed get() = look != origin

    override fun actions(): List<View> { fillTools(); (tools.parent as? ViewGroup)?.removeView(tools); return listOf(tools) }
    private fun fillTools() { tools.removeAllViews(); tools.addView(kit.iconButton("undo-2", "Undo", if (undo.isEmpty()) ink.line else ink.accent, 42) { if (undo.isNotEmpty()) { redo.addLast(look); show(undo.removeLast()) } }); tools.addView(kit.iconButton("redo-2", "Redo", if (redo.isEmpty()) ink.line else ink.accent, 42) { if (redo.isNotEmpty()) { undo.addLast(look); show(redo.removeLast()) } }); tools.addView(kit.chip("Save", true, "check") { save() }) }
    private fun show(l: Look) { look = l; lastKey = ""; preview?.deck?.trying = l; fill(); fillTools() }
    private fun set(k: String, v: Any) { if (look[k] == v) return; if (k != lastKey) { undo.addLast(look); if (undo.size > 80) undo.removeFirst(); redo.clear(); lastKey = k; }; look = look.with(k, v); preview?.deck?.trying = look; fillTools() }
    fun save(then: () -> Unit = {}) {
        val own = Looks.byId(look.id) == null
        if (own) { s.keep(look); use(look.id); app.say("Saved"); then(); app.back(true) }
        else app.askText("Name your theme", origin.name + " mine") { n -> val l = look.named("mine-" + System.currentTimeMillis(), n.ifBlank { origin.name + " mine" }.take(40)); s.keep(l); use(l.id); app.say("${l.name} is on"); then(); app.back(true) }
    }
    private fun use(id: String) { if (s.on("dayNight") && app.night) s.nightLookId = id else s.lookId = id; app.restyle() }

    override fun body(): View { fill(); (hold.parent as? ViewGroup)?.removeView(hold); return hold }
    private fun fill() {
        hold.removeAllViews()
        hold.addView(HorizontalScrollView(app).apply { isHorizontalScrollBarEnabled = false; addView(kit.row(*Look.GROUPS.map { g -> kit.chip(g, g == group) { group = g; fill() } }.toTypedArray(), gap = 7)) })
        val warn = Looks.readable(look); if (warn < 4.5) hold.addView(kit.row(Icon(app, "triangle-alert", ink.warm, 20), kit.text("Letters are hard to read on these keys", 14).grow(), kit.chip("Fix", true) { fix() }, gap = 10).apply { setPadding(kit.dp(14), kit.dp(10), kit.dp(10), kit.dp(10)); background = kit.shape(ink.card, 16, ink.warm) }, kit.lp(-1, -2).apply { topMargin = kit.dp(12) })
        val rows = Look.FIELDS.filter { it.group == group && (it.only == null || it.only.invoke(look)) }.map { f -> row(f) }
        hold.addView(box(*rows.toTypedArray()), kit.lp(-1, -2).apply { topMargin = kit.dp(12) })
        hold.addView(kit.wrap(listOfNotNull(kit.chip("Reset this part", false, "rotate-ccw") { undo.addLast(look); var l = look; for (f in Look.FIELDS) if (f.group == group) l = l.with(f.key, origin[f.key]); show(l) }, kit.chip("Shuffle this part", false, "dices") { undo.addLast(look); val r = Looks.surprise(System.nanoTime()); var l = look; for (f in Look.FIELDS) if (f.group == group) l = l.with(f.key, r[f.key]); show(l) }, kit.chip("Share", false, "share-2") { app.share(look.json().toString()) }, if (Looks.byId(origin.id) == null) kit.chip("Delete theme", false, "trash-2") { app.sure("Delete ${origin.name}?", "Delete") { s.drop(origin.id); if (s.lookId == origin.id) s.lookId = Looks.DEFAULT; if (s.nightLookId == origin.id) s.nightLookId = Looks.DEFAULT; app.restyle(); app.back(true) } } else null)), kit.lp(-1, -2).apply { topMargin = kit.dp(12) })
    }
    private fun fix() { undo.addLast(look); var l = look; val t = if (Looks.readable(l.with("text", -1)) > Looks.readable(l.with("text", 0xFF000000.toInt()))) -1 else 0xFF000000.toInt(); var i = 0; while (Looks.readable(l) < 4.6 && i++ < 12) { l = l.with("text", Colors.mix(l.c("text"), t, 0.3f)); if (i > 6) l = l.with("keyA", (l.f("keyA") + 0.12f).coerceAtMost(1f)) }; show(l) }

    private fun row(f: Field): View {
        val name = kit.text(f.title, 16); val info = if (f.info.isNotEmpty()) kit.text(f.info, 13, ink.soft) else null; val words = kit.col(*listOfNotNull(name, info).toTypedArray(), gap = 1).grow(); val again = Look.FIELDS.any { it.only != null && f.key in setOf("shape", "fill", "bgKind", "sparks") }
        return when (f.kind) {
            Field.Kind.SWITCH -> kit.row(words, Toggle(app, ink, look.b(f.key)) { set(f.key, it) }.apply { contentDescription = f.title }, gap = 14).apply { setPadding(0, kit.dp(10), 0, kit.dp(10)) }
            Field.Kind.RANGE -> { val v = kit.text("", 14, ink.accent, true); fun sh() { v.text = "${((look.f(f.key) - f.min) / (f.max - f.min) * 100).toInt()}%" }; sh(); kit.col(kit.row(words, v, gap = 10), Slider(app, ink, look.f(f.key), f.min, f.max, origin.f(f.key), { lastKey = ""; if (f.key == "keyA") fill() }) { set(f.key, it); sh() }.apply { contentDescription = f.title }).apply { setPadding(0, kit.dp(9), 0, 0) } }
            Field.Kind.CHOICE -> { val h = FrameLayout(app); fun fl() { h.removeAllViews(); h.addView(kit.wrap(f.options.map { (k, n) -> kit.chip(n, look.s(f.key) == k) { if (k == "photo") app.pickPhoto { preview?.deck?.photo = app.photo(); set(f.key, k); fill() } else { set(f.key, k); if (f.key == "sound") preview?.deck?.feel?.let { it.prepare(k); it.sound(k, 0.5f, 0) }; if (again) fill() else fl() } } })) }; fl(); kit.col(words.apply { layoutParams = kit.lp(-1, -2) }, h, gap = 8).apply { setPadding(0, kit.dp(10), 0, kit.dp(12)) } }
            Field.Kind.COLOR -> { val dot = View(app); val code = kit.text(Colors.hex(look.c(f.key)), 13, ink.soft); fun sh() { dot.background = kit.shape(look.c(f.key), 14, ink.text, 2); code.text = Colors.hex(look.c(f.key)) }; sh(); val h = FrameLayout(app); var open = false; lateinit var r: View
                r = kit.row(words, code, dot.apply { layoutParams = kit.lp(kit.dp(44), kit.dp(32)) }, gap = 12).apply { setPadding(0, kit.dp(10), 0, kit.dp(10)); tap("${f.title}, change color") { open = !open; h.removeAllViews(); if (open) h.addView(picker(look.c(f.key)) { set(f.key, it); sh() }) } }; kit.col(r, h) }
        }
    }
    private fun picker(c0: Int, change: (Int) -> Unit): View {
        val hsv = Colors.toHsv(c0); val sl = arrayOfNulls<Slider>(3); val hex = field("#RRGGBB", Colors.hex(c0)); var mine = false
        fun out() { val c = Colors.hsv(hsv[0], hsv[1], hsv[2]); mine = true; hex.setText(Colors.hex(c)); mine = false; sl.forEach { it?.invalidate() }; change(c) }
        sl[0] = Slider(app, ink, hsv[0] / 360f, 0f, 1f, done = { lastKey = "" }) { hsv[0] = it * 359.9f; out() }.apply { track = { Colors.hsv(it * 359.9f, 0.85f, 1f) }; contentDescription = "Hue" }
        sl[1] = Slider(app, ink, hsv[1], 0f, 1f, done = { lastKey = "" }) { hsv[1] = it; out() }.apply { track = { Colors.hsv(hsv[0], it, hsv[2].coerceAtLeast(0.35f)) }; contentDescription = "Strength" }
        sl[2] = Slider(app, ink, hsv[2], 0f, 1f, done = { lastKey = "" }) { hsv[2] = it; out() }.apply { track = { Colors.hsv(hsv[0], hsv[1], it) }; contentDescription = "Brightness" }
        fun put(c: Int) { val n = Colors.toHsv(c); n.copyInto(hsv); sl[0]!!.value = n[0] / 360f; sl[1]!!.value = n[1]; sl[2]!!.value = n[2]; sl.forEach { it?.invalidate() }; change(c) }
        hex.addTextChangedListener(object : TextWatcher { override fun beforeTextChanged(a: CharSequence?, b: Int, c: Int, d: Int) {}; override fun onTextChanged(a: CharSequence?, b: Int, c: Int, d: Int) {}; override fun afterTextChanged(e: Editable?) { if (!mine) Colors.parse(e.toString())?.let { put(it) } } })
        // Colors already in this theme come first, so parts can be matched with one tap.
        val used = Look.FIELDS.filter { it.kind == Field.Kind.COLOR }.map { look.c(it.key) }.distinct().take(12)
        val sw = kit.wrap(used.map { c -> View(app).apply { background = kit.press(c, 12, ink.text); layoutParams = ViewGroup.LayoutParams(kit.dp(38), kit.dp(38)); minimumWidth = kit.dp(38); minimumHeight = kit.dp(38); tap("Use ${Colors.hex(c)}") { put(c); mine = true; hex.setText(Colors.hex(c)); mine = false } } })
        return kit.col(sl[0]!!, sl[1]!!, sl[2]!!, sw, hex, gap = 6).apply { setPadding(0, 0, 0, kit.dp(14)) }
    }
    override fun foot(): View {
        preview?.deck?.drop()
        val out = kit.text("Tap the keys to try it", 14, ink.soft, lines = 1).apply { gravity = Gravity.CENTER; setPadding(kit.dp(14), kit.dp(7), kit.dp(14), kit.dp(7)) }
        val p = Preview(app, s, app.memory) { t, _ -> out.text = if (t.isEmpty()) "Tap the keys to try it" else t.takeLast(48); out.setTextColor(if (t.isEmpty()) ink.soft else ink.text) }; preview = p; p.deck.photo = app.photo(); p.deck.trying = look; p.deck.inset = app.barBelow
        return LinearLayout(app).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(ink.card); addView(View(app).apply { setBackgroundColor(ink.line) }, LinearLayout.LayoutParams(-1, kit.dp(1))); addView(out, LinearLayout.LayoutParams(-1, -2)); addView(p, LinearLayout.LayoutParams(-1, -2)) }
    }
}
