package com.urujlabs.thumbolt.ime

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.text.format.DateUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView
import com.urujlabs.thumbolt.core.*
import com.urujlabs.thumbolt.look.Colors
import com.urujlabs.thumbolt.look.Look
import com.urujlabs.thumbolt.look.Looks
import kotlin.math.abs
import kotlin.math.max

/** A page that takes the place of the keys for a moment. */
abstract class Panel(val deck: Deck) : FrameLayout(deck.context) {
    var ink = Ink(deck.trying ?: deck.look); var kit = Kit(context, ink)
    val d = deck.d
    abstract fun build(): View
    /** The keys stay visible behind this one. */
    open val clear get() = false
    /** Where each list of this panel stands, so that a change never throws anyone back to the top. */
    val spots = HashMap<String, Int>()
    fun start(): Panel { removeAllViews(); addView(build(), LayoutParams(-1, -1)); return this }
    open fun refresh() { ink = Ink(deck.trying ?: deck.look); kit = Kit(context, ink); start() }
    open fun closed() {}
    override fun onTouchEvent(e: MotionEvent) = true
    fun Kit.space(h: Number) = View(context).apply { layoutParams = lp(-1, dp(h)) }
    /** Actions stay on top; only the list below them scrolls. */
    fun page(title: String, vararg actions: View, sub: String = "", body: View): View = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        addView(kit.row(kit.text(title, 16, bold = true).let { with(kit) { it.grow() } }, *actions, gap = 8).apply { setPadding(kit.dp(16), kit.dp(6), kit.dp(12), kit.dp(6)); minimumHeight = kit.dp(46) })
        if (sub.isNotEmpty()) addView(kit.text(sub, 13, ink.soft).apply { setPadding(kit.dp(16), 0, kit.dp(16), kit.dp(8)) })
        addView(body, LinearLayout.LayoutParams(-1, 0, 1f))
    }
    fun scroll(v: View, tag: String = "") = KeepScroll(context, spots, tag).apply { addView(v); isVerticalFadingEdgeEnabled = true; setFadingEdgeLength(kit.dp(16)) }
    /** Flips something and lets it show itself. [v] is what was tapped. */
    fun flip(key: String, v: View, on: Boolean, change: () -> Unit) { val at = deck.flair.place(v); val before = Flair.amount(context, deck.settings); change(); deck.show(key, v, at, on, maxOf(before, Flair.amount(context, deck.settings))) }
    fun empty(icon: String, a: String, b: String): View = kit.col(Icon(context, icon, ink.accent, 30).apply { layoutParams = kit.lp(-2, -2) }, kit.text(a, 16, bold = true).apply { gravity = Gravity.CENTER }, kit.text(b, 14, ink.soft).apply { gravity = Gravity.CENTER }, gap = 8).apply { gravity = Gravity.CENTER; setPadding(kit.dp(28), 0, kit.dp(28), kit.dp(12)); (getChildAt(0).layoutParams as LinearLayout.LayoutParams).apply { width = -2; gravity = Gravity.CENTER_HORIZONTAL } }
}

object Panels {
    val TABS = listOf(Triple("home", "layout-grid", "Menu"), Triple("emoji", "smile", "Emoji"), Triple("clipboard", "clipboard", "Copies"), Triple("drafts", "file-pen-line", "Drafts"), Triple("shortcuts", "zap", "Shortcuts"), Triple("edit", "move", "Editing pad"), Triple("looks", "palette", "Themes"), Triple("size", "maximize-2", "Size"), Triple("guide", "circle-help", "Guide"))
    fun make(name: String, k: Deck): Panel? = when (name) {
        "home" -> HomePanel(k); "emoji" -> EmojiPanel(k); "clipboard" -> CopiesPanel(k); "drafts" -> DraftsPanel(k); "shortcuts" -> ShortcutsPanel(k); "edit" -> EditPanel(k); "looks" -> LooksPanel(k); "size" -> SizePanel(k); "sliders" -> SizePanel(k, true); "guide" -> GuidePanel(k); "correct" -> CorrectPanel(k); "languages" -> LanguagesPanel(k); "money" -> MoneyPanel(k); else -> null
    }?.start()
    fun ago(at: Long): CharSequence = if (System.currentTimeMillis() - at < 60_000) "just now" else DateUtils.getRelativeTimeSpanString(at, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE)
    fun appName(c: Context, pkg: String): String = try { c.packageManager.getApplicationLabel(c.packageManager.getApplicationInfo(pkg, 0)).toString() } catch (_: Exception) { pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() } }
}

private val OFFERS = listOf("suggest", "nextWord", "emojiIdeas")
private class HomePanel(k: Deck) : Panel(k) {
    /** [key] is set for the tiles that switch something. */
    private class Tile(val name: String, val icon: String, val key: String? = null, val on: () -> Boolean = { false }, val run: () -> Unit)
    private class Face(val tile: Tile, val box: LinearLayout, val icon: Icon, val text: TextView, var on: Boolean)
    init { Pc.look(k.context) }
    private val faces = ArrayList<Face>(); private var madeFor: Look? = null
    private fun back(on: Boolean) = if (on) kit.press(ink.accent, 16) else kit.press(Colors.a(ink.high, 0.9f), 16, ink.line)
    private fun paint(f: Face, on: Boolean) {
        f.on = on; f.box.background = back(on); f.text.setTextColor(if (on) ink.onAccent else ink.text); f.icon.tint = if (on) ink.onAccent else ink.accent
        if (f.tile.key == "oneHand") { f.icon.name = if (deck.settings.pick("oneHand") == "left") "panel-left" else "panel-right"; f.icon.invalidate() }
        f.box.contentDescription = f.tile.name + (if (f.tile.key != null) (if (on) ", on" else ", off") else "")
    }
    /** Only the tiles that changed are painted again. The list itself stays where it is. */
    private var madePc = false
    override fun refresh() { if (madeFor === (deck.trying ?: deck.look) && faces.isNotEmpty() && madePc == deck.host.pc) { for (f in faces) if (f.tile.key != null) { val on = f.tile.on(); if (on != f.on || f.tile.key == "oneHand") paint(f, on) } } else super.refresh() }
    override fun build(): View {
        val s = deck.settings; madeFor = deck.trying ?: deck.look; madePc = deck.host.pc; faces.clear()
        fun sw(name: String, icon: String, key: String) = Tile(name, icon, key, { s.on(key) }) { s.set(key, !s.on(key)); deck.readSettings() }
        val tiles = listOfNotNull(
            Tile("Emoji", "smile") { deck.open("emoji") }, Tile("Copies", "clipboard") { deck.open("clipboard") }, if (deck.host.pc) sw("Copies to PC", "monitor-smartphone", "toPc") else null, Tile("Drafts", "file-pen-line") { deck.open("drafts") }, Tile("History", "history") { deck.host.act("page:history") }, Tile("Shortcuts", "zap") { deck.open("shortcuts") },
            Tile("Fix it all", "wand-sparkles") { deck.closePanel(); deck.run("!fixAll") }, Tile("Autocorrect", "spell-check") { deck.open("correct") }, Tile("This app", "app-window") { deck.host.act("page:app:" + deck.editor.app) }, Tile("Themes", "palette") { deck.open("looks") },
            Tile("Size", "maximize-2") { deck.open("size") }, Tile("Languages", "languages") { deck.open("languages") }, Tile("Editing pad", "move") { deck.open("edit") }, Tile("Money signs", "coins") { deck.open("money") }, Tile("Suggestions", "whole-word", "offers", { OFFERS.any { s.on(it) } }) { val on = OFFERS.none { s.on(it) }; for (x in OFFERS) s.set(x, on); deck.readSettings() },
            sw("Swipe to type", "spline", "swipe"), Tile("Number pad", "calculator") { deck.run("!numbers") }, sw("Number row", "hash", "numberRow"), Tile("One hand", "panel-right", "oneHand", { s.pick("oneHand") != "off" }) { s.set("oneHand", when (s.pick("oneHand")) { "off" -> "right"; "right" -> "left"; else -> "off" }); deck.readSettings() }, sw("Vibration", "vibrate", "haptic"),
            sw("Sounds", "volume-2", "sound"), Tile("Effects", "sparkles", "effects", { s.num("effects") > 0f }) { s.set("effects", if (s.num("effects") > 0f) 0f else 1f); deck.readSettings() }, Tile("Edit this row", "sliders-horizontal") { deck.host.act("editRow") }, Tile("Speed test", "gauge") { deck.host.act("speed") },
            Tile("Save typing", "save", "saving", { !s.flag("historyPaused") && s.pick("history") in setOf("all", "unsent") }) { if (s.pick("history") in setOf("all", "unsent")) s.set("historyPaused", !s.flag("historyPaused")) else deck.host.act("page:history") },
            Tile("What it learned", "brain") { deck.host.act("page:learned") }, Tile("Voice", "mic") { deck.host.act("page:voice") }, Tile("Guide", "circle-help") { deck.open("guide") }, Tile("All settings", "settings") { deck.host.act("settings") }, Tile("Other keyboard", "keyboard") { deck.host.act("switch") }, Tile("Hide", "chevron-down") { deck.host.act("hide") },
        )
        val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(kit.dp(10), kit.dp(6), kit.dp(10), kit.dp(10)); clipChildren = false }
        for (row in tiles.chunked(4)) col.addView(LinearLayout(context).apply {
            clipChildren = false
            for (t in row) addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; val icon = Icon(context, t.icon, ink.accent, 22); val text = kit.text(t.name, 12.5, ink.text, lines = 1).apply { gravity = Gravity.CENTER; setPadding(0, kit.dp(5), 0, 0) }
                addView(icon); addView(text); val f = Face(t, this, icon, text, false); faces += f
                with(kit) { tap(t.name) { deck.feel.touch(); if (t.key == null) t.run() else flip(t.key, f.box, !t.on()) { t.run() } } }; paint(f, t.on())
            }, LinearLayout.LayoutParams(0, kit.dp(68), 1f).apply { setMargins(kit.dp(4), kit.dp(4), kit.dp(4), kit.dp(4)) })
        })
        return scroll(col)
    }
}

/** The list of all emoji and what each is called, read once and only when first needed. */
object Emoji {
    class One(val e: String, val skins: List<String>, val index: Int)
    class Group(val name: String, val list: List<One>)
    var groups: List<Group> = emptyList(); private set
    private val names = HashMap<String, List<String>>()
    val ICONS = mapOf("Smileys" to "smile", "People" to "user", "Animals" to "cat", "Food" to "pizza", "Places" to "plane", "Play" to "trophy", "Things" to "lightbulb", "Symbols" to "heart", "Flags" to "flag")
    @Synchronized fun load(c: Context) {
        if (groups.isNotEmpty()) return
        val p = Paint(); val out = ArrayList<Group>(); var name = ""; var list = ArrayList<One>(); var i = 0
        for (l in Files.open(c, "emoji.txt").bufferedReader().lineSequence()) {
            if (l.startsWith("@@")) { if (list.isNotEmpty()) out += Group(name, list); name = l.drop(2); list = ArrayList(); continue }
            if (l.isEmpty()) continue
            val e = l.substringBefore('\t'); if (p.hasGlyph(e)) list.add(One(e, l.substringAfter('\t', "").split(' ').filter { it.isNotEmpty() }, i)); i++
        }
        out += Group(name, list); groups = out
    }
    fun names(c: Context, lang: String) = namesIn(c, lang)
    @Synchronized private fun namesIn(c: Context, lang: String): List<String> = names.getOrPut(lang) { try { Files.open(c, "emoji/$lang.txt").bufferedReader().readLines() } catch (_: Exception) { emptyList() } }
    /** Looks in the names of every language the person types in, and in English. */
    fun find(c: Context, q: String, langs: List<String>): List<One> {
        load(c); val w = q.trim().lowercase().split(' ').filter { it.isNotEmpty() }; if (w.isEmpty()) return emptyList()
        val tables = (langs.map { it.substringBefore('-') } + "en").distinct().map { namesIn(c, it) }.filter { it.isNotEmpty() }
        val all = groups.flatMap { it.list }; val score = HashMap<One, Int>()
        for (o in all) for (t in tables) { val n = t.getOrNull(o.index) ?: continue; val parts = n.split(' '); var s = 0; for (x in w) { val b = parts.indexOfFirst { it == x }; val h = parts.indexOfFirst { it.startsWith(x) }; if (b >= 0) s += 100 - b.coerceAtMost(40) else if (h >= 0) s += 50 - h.coerceAtMost(40) else { s = -1; break } }; if (s > 0) score[o] = maxOf(score[o] ?: 0, s) }
        return score.entries.sortedWith(compareBy({ -it.value }, { it.key.index })).take(60).map { it.key }
    }
}

/** Which emoji belongs to a word. Built once off to the side from the emoji's names in the languages in use. */
object EmojiIdeas {
    @Volatile private var map: Map<String, List<String>> = emptyMap(); @Volatile private var of = ""
    private val worker by lazy { java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "ideas").apply { isDaemon = true; priority = Thread.MIN_PRIORITY } } }
    // For the words said most, the one most people mean. Everything else comes from the names.
    private const val COMMON = "love ❤️ 😍|lol 😂|haha 😂 🤣|hahaha 😂 🤣|lmao 🤣|happy 😊 😄|sad 😢 😔|cry 😭|crying 😭|angry 😡|ok 👍|okay 👍|thanks 🙏 😊|thank 🙏|please 🙏|sorry 😔 🙏|yes ✅ 👍|no ❌|fire 🔥|hot 🔥 🥵|cold 🥶|party 🎉 🥳|birthday 🎂 🎉|congrats 🎉 👏|congratulations 🎉 👏|night 🌙 😴|goodnight 🌙 😴|morning ☀️|sleep 😴|sleepy 😴|tired 😩|coffee ☕|tea ☕ 🍵|beer 🍺|food 🍽️ 😋|hungry 😋 🍽️|dinner 🍽️|lunch 🍽️|cake 🎂 🍰|music 🎵 🎧|money 💰 💸|phone 📱|call 📞|home 🏠|work 💼|car 🚗|bus 🚌|train 🚆|flight ✈️|travel ✈️|rain 🌧️ ☔|sun ☀️|sunny ☀️|snow ❄️|beach 🏖️|game 🎮|football ⚽|cricket 🏏|gym 💪 🏋️|strong 💪|run 🏃|win 🏆|winner 🏆|cool 😎|wow 😮 🤩|omg 😱|think 🤔|idea 💡|secret 🤫|time ⏰|late ⏰|kiss 😘|hug 🤗|miss 🥺|cute 🥰|beautiful 😍|dog 🐶|cat 🐱|flower 🌸|gift 🎁|book 📚|study 📚|exam 📝|photo 📸|movie 🎬|shopping 🛍️|doctor 👨‍⚕️|sick 🤒|crazy 🤪|shit 💩|perfect 👌 💯|great 👍 🎉|good 👍|best 🏆|clap 👏|pray 🙏|wave 👋|hello 👋|hey 👋|hi 👋|bye 👋|star ⭐|king 👑|queen 👑|ghost 👻|robot 🤖|rocket 🚀|bug 🐛|broken 💔|heartbreak 💔|check ✅|done ✅|warning ⚠️|stop 🛑|world 🌍|holiday 🏖️ 🎄|christmas 🎄 🎅|pizza 🍕"
    private val DULL = "face with the and of in on at to for hand hands person people man woman men women sign button symbol medium light dark skin tone big small open closed eyes eye mouth new old up down left right back front top soon end free can not non one two three black white red blue green orange purple brown yellow large square circle triangle day way thing things body type get have like make take see look".split(' ').toSet()
    fun want(c: Context, langs: List<String>) { val k = (langs.map { it.substringBefore('-') } + "en").distinct(); val id = k.joinToString(); if (id == of) return; of = id; worker.execute { try { build(c, k) } catch (_: Throwable) { } } }
    private fun build(c: Context, langs: List<String>) {
        Emoji.load(c); val best = HashMap<String, ArrayList<Pair<Int, String>>>()
        for (l in langs) { val t = Emoji.names(c, l); for (g in Emoji.groups) if (g.name != "Symbols" && g.name != "Flags") for (o in g.list) { val n = t.getOrNull(o.index)?.split(' ') ?: continue; for ((i, w) in n.withIndex()) if (w.length > 2 && w !in DULL && i < 14) best.getOrPut(w) { ArrayList() } += ((if (n.size == 1 || i == 0) 0 else 20 + i) + (if (g.name == "People") 6 else 0) to o.e) } }
        val out = HashMap<String, List<String>>(); for ((w, x) in best) out[w] = x.sortedBy { it.first }.map { it.second }.distinct().take(2)
        for (x in COMMON.split('|')) { val p = x.split(' '); out[p[0]] = p.drop(1) }
        map = out
    }
    /** The person's own habit first, then what the word means. */
    fun of(w: String, habit: List<Pair<String, Int>>): List<String> { val k = w.lowercase(); val own = habit.filter { it.second > 1 && isEmoji(it.first) }.map { it.first }; val m = map; return (own + (m[k] ?: (if (k.length > 4 && k.endsWith("s")) m[k.dropLast(1)] else null) ?: emptyList())).distinct().take(2) }
    fun isEmoji(s: String) = s.isNotEmpty() && s.codePointAt(0).let { it >= 0x2190 && !Character.isLetter(it) }
    /** For tests. */
    fun settle() { worker.submit { }.get() }
}

private class EmojiPanel(k: Deck) : Panel(k) {
    private var searching = false; private var query = StringBuilder(); private lateinit var body: FrameLayout; private lateinit var field: TextView; private var at = 0; private var top = 0; private var topAt = 0
    private val cols get() = (deck.width / (44 * d)).toInt().coerceIn(6, 18)
    override fun build(): View {
        Emoji.load(context)
        body = FrameLayout(context)
        if (searching) { layoutSearch(); return body }
        val recent = deck.memory.recentEmoji
        val names = (if (recent.isNotEmpty()) listOf("Recent") else emptyList()) + Emoji.groups.map { it.name }
        // Rows of one long list, with a heading before each group.
        class Line(val head: String?, val es: List<Emoji.One>)
        val lines = ArrayList<Line>(); val starts = ArrayList<Int>()
        if (recent.isNotEmpty()) { starts += 0; lines += Line("Recent", emptyList()); recent.map { Emoji.One(it, emptyList(), -1) }.chunked(cols).forEach { lines += Line(null, it) } }
        for (g in Emoji.groups) { starts += lines.size; lines += Line(g.name, emptyList()); g.list.chunked(cols).forEach { lines += Line(null, it) } }
        val list = ListView(context).apply {
            divider = null; selector = android.graphics.drawable.ColorDrawable(0); isVerticalScrollBarEnabled = false
            adapter = object : BaseAdapter() {
                override fun getCount() = lines.size; override fun getItem(p: Int) = lines[p]; override fun getItemId(p: Int) = p.toLong(); override fun getViewTypeCount() = 2; override fun getItemViewType(p: Int) = if (lines[p].head != null) 0 else 1
                override fun getView(p: Int, v: View?, g: ViewGroup): View { val l = lines[p]; return if (l.head != null) ((v as? TextView) ?: kit.text("", 13, ink.soft, true).apply { setPadding(kit.dp(14), kit.dp(8), 0, kit.dp(2)) }).apply { text = l.head } else ((v as? EmojiRow) ?: EmojiRow(deck, cols) { e -> deck.run("^$e") }).apply { set(l.es) } }
            }
        }
        val bar = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(kit.dp(6), kit.dp(4), kit.dp(6), kit.dp(4)) }
        fun tabs() {
            bar.removeAllViews()
            bar.addView(kit.iconButton("search", "Search emoji", ink.onAccent, 38, ink.accent) { searching = true; query.setLength(0); refresh() })
            names.forEachIndexed { i, n -> bar.addView(kit.iconButton(if (n == "Recent") "clock" else Emoji.ICONS[n]!!, n, if (i == at) ink.accent else ink.soft, 38, if (i == at) ink.high else 0) { at = i; tabs(); list.setSelection(starts[i]) }, LinearLayout.LayoutParams(0, kit.dp(38), 1f)) }
        }
        tabs()
        list.setOnScrollListener(object : android.widget.AbsListView.OnScrollListener { override fun onScrollStateChanged(v: android.widget.AbsListView, s: Int) {}; override fun onScroll(v: android.widget.AbsListView, f: Int, n: Int, t: Int) { if (n > 0 && v.isLaidOut) { top = f; topAt = v.getChildAt(0)?.top ?: 0 }; val i = starts.indexOfLast { it <= f }.coerceAtLeast(0); if (i != at) { at = i; tabs() } } })
        if (top > 0 || topAt != 0) list.setSelectionFromTop(top, topAt)
        return LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; addView(bar); addView(list, LinearLayout.LayoutParams(-1, 0, 1f)) }
    }
    /** Searching shows the keys again; what is typed goes to the search and the results sit where the strip was. */
    private fun layoutSearch() { searching = false; deck.closePanel(); EmojiSearch.open(deck) }
}

/** Results of an emoji search, in place of the strip while the keys type into it. */
object EmojiSearch {
    fun open(deck: Deck) {
        val q = StringBuilder(); val ink = Ink(deck.look); val kit = Kit(deck.context, ink)
        val label = kit.text("Type to find an emoji", 14, ink.soft, lines = 1); val out = LinearLayout(deck.context).apply { gravity = Gravity.CENTER_VERTICAL }
        val bar = LinearLayout(deck.context).apply { gravity = Gravity.CENTER_VERTICAL; setBackgroundColor(ink.card); setPadding(kit.dp(4), 0, kit.dp(4), 0); isClickable = true }
        lateinit var close: () -> Unit
        bar.addView(kit.iconButton("x", "Close search", ink.accent, 40) { close() }); bar.addView(label, kit.lp(-2, -2)); bar.addView(HorizontalScrollView(deck.context).apply { isHorizontalScrollBarEnabled = false; addView(out) }, LinearLayout.LayoutParams(0, -1, 1f).apply { marginStart = kit.dp(8) })
        fun show() { label.text = if (q.isEmpty()) "Type to find an emoji" else q.toString(); label.setTextColor(if (q.isEmpty()) ink.soft else ink.text); out.removeAllViews(); val r = Emoji.find(deck.context, q.toString(), deck.settings.languages); for (o in r) out.addView(kit.text(o.e, 24).apply { gravity = Gravity.CENTER; background = kit.press(0, 12); with(kit) { tap("Emoji ${o.e}") { deck.run("^" + o.e) } } }, LinearLayout.LayoutParams(kit.dp(44), kit.dp(44))); if (r.isEmpty() && q.isNotEmpty()) out.addView(kit.text("Nothing by that name", 14, ink.soft)) }
        close = { deck.catcher = null; deck.overlay(null) }
        deck.overlay(bar); deck.catcher = { s -> when (s) { null -> if (q.isNotEmpty()) q.setLength(q.length - 1); "\n" -> { Emoji.find(deck.context, q.toString(), deck.settings.languages).firstOrNull()?.let { deck.run("^" + it.e) }; close() }; else -> q.append(s) }; if (deck.catcher != null) show() }
        show()
    }
}

/** One line of emoji, drawn by itself so that thousands of them scroll smoothly. */
private class EmojiRow(private val deck: Deck, private val cols: Int, private val pick: (String) -> Unit) : View(deck.context) {
    private var es: List<Emoji.One> = emptyList(); private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; textSize = 26 * deck.d }; private var down = -1; private var x0 = 0f; private var y0 = 0f; private var held = false
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val hold = Runnable { val o = es.getOrNull(down) ?: return@Runnable; if (o.skins.isNotEmpty()) { held = true; deck.feel.touch(true); parent.requestDisallowInterceptTouchEvent(true); skins(o) } }
    fun set(l: List<Emoji.One>) { es = l; contentDescription = l.joinToString(" ") { it.e }; invalidate() }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), (44 * deck.d).toInt())
    override fun onDraw(c: Canvas) { val w = width / cols.toFloat(); for ((i, o) in es.withIndex()) { if (i == down) { p.color = Colors.a(deck.look.c("accent"), 0.35f); c.drawCircle(w * (i + 0.5f), height / 2f, 21 * deck.d, p) }; p.color = 0xFF000000.toInt(); c.drawText(o.e, w * (i + 0.5f), height / 2f - (p.ascent() + p.descent()) / 2, p); if (o.skins.isNotEmpty()) { p.color = Colors.a(deck.look.c("hint"), 0.8f); c.drawCircle(w * (i + 0.5f) + 17 * deck.d, height - 7 * deck.d, 1.6f * deck.d, p) } } }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { down = (e.x / width * cols).toInt(); x0 = e.x; y0 = e.y; held = false; postDelayed(hold, 380); invalidate() }
            MotionEvent.ACTION_MOVE -> if (abs(e.y - y0) > slop || abs(e.x - x0) > slop * 2) { removeCallbacks(hold); down = -1; invalidate() }
            MotionEvent.ACTION_UP -> { removeCallbacks(hold); if (!held) es.getOrNull(down)?.let { performClick(); pick(it.e) }; down = -1; invalidate() }
            MotionEvent.ACTION_CANCEL -> { removeCallbacks(hold); down = -1; invalidate() }
        }
        return true
    }
    override fun performClick(): Boolean { super.performClick(); return true }
    private fun skins(o: Emoji.One) { val ink = Ink(deck.look); val kit = Kit(context, ink); val row = LinearLayout(context).apply { gravity = Gravity.CENTER; setBackgroundColor(ink.card) }; for (s in listOf(o.e) + o.skins) row.addView(kit.text(s, 26).apply { gravity = Gravity.CENTER; background = kit.press(0, 14); with(kit) { tap("Emoji $s") { deck.overlay(null); pick(s) } } }, LinearLayout.LayoutParams(0, -1, 1f)); row.addView(kit.iconButton("x", "Close", ink.accent, 40) { deck.overlay(null) }); deck.overlay(row) }
}

private class CopiesPanel(k: Deck) : Panel(k) {
    private var sure = false
    init { if (k.host.pc && k.settings.on("toPc")) Pc.look(k.context, true) }
    override fun build(): View {
        val m = deck.memory; val s = deck.settings; val list = m.copies.sortedByDescending { it.pinned }
        // Whether copies go to the PC, in plain words, with its switch right there.
        val on = s.on("toPc"); val pc = if (!deck.host.pc) emptyArray() else arrayOf<View>(kit.chip(if (on) "To PC: on" else "To PC: off", on, if (on) "monitor-check" else "monitor-off") { s.set("toPc", !on); refresh() })
        val said = if (!deck.host.pc) "" else if (!on) "Copies stay on this phone." else if (Pc.shut) "${Pc.called}'s own switch for this is off, so copies stay here." else if (Pc.held) "The last copy stayed here. Sending to the PC is off or paused in ${Pc.called}." else if (Pc.there == true) "New copies also go to ${Pc.name.ifEmpty { "your PC" }}." else if (Pc.there == false) "No PC is connected right now, so copies stay here." else "New copies also go to your PC."
        if (!s.on("copies")) return page("Copies", *pc, sub = said, body = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; addView(empty("clipboard", "Copies are off", "Turn them on to keep recent copies on this phone.")); addView(kit.button("Turn on") { s.set("copies", true); refresh() }, LinearLayout.LayoutParams(-2, -2)) })
        if (list.isEmpty()) return page("Copies", *pc, sub = said, body = empty("clipboard", "Nothing copied yet", "This fills by itself with text you copy in any app."))
        val clear = if (list.any { !it.pinned }) arrayOf(kit.chip(if (sure) "Tap again to clear" else "Clear", sure, "trash-2") { if (sure) { m.clearCopies(); sure = false } else sure = true; refresh() }) else emptyArray()
        val rows = list.map { c -> kit.row(with(kit) { kit.col(kit.text(c.text.trim().take(300), 15, lines = 2), kit.text((if (c.from.isNotEmpty()) Panels.appName(context, c.from) + ", " else "") + Panels.ago(c.at), 12, ink.soft)).grow() }, kit.iconButton(if (c.pinned) "pin-off" else "pin", if (c.pinned) "Unpin" else "Pin", if (c.pinned) ink.accent else ink.soft, 40) { m.pin(c, !c.pinned); refresh() }, kit.iconButton("x", "Remove", ink.soft, 40) { m.dropCopy(c); refresh() }).apply { setPadding(kit.dp(14), kit.dp(8), kit.dp(4), kit.dp(8)); background = kit.press(Colors.a(ink.high, 0.92f), 14, if (c.pinned) ink.accent else ink.line); with(kit) { tap("Paste ${c.text.take(60)}") { deck.insert(c.text) } } } }
        return page("Copies", *pc, *clear, sub = if (said.isNotEmpty()) "$said Tap one below to put it in." else "What you copied lately, kept by itself. Tap one to put it in.", body = scroll(kit.col(*rows.toTypedArray(), gap = 6).apply { setPadding(kit.dp(12), 0, kit.dp(12), kit.dp(12)) }))
    }
}

internal class DraftsPanel(k: Deck) : Panel(k) {
    private var sure = false
    override fun build(): View {
        val m = deck.memory; val s = deck.settings
        if (!s.on("drafts")) return page("Drafts", body = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; addView(empty("file-pen-line", "Drafts are off", "Turn them on and half-typed text waits for you here.")); addView(kit.button("Turn on") { s.set("drafts", true); refresh() }, LinearLayout.LayoutParams(-2, -2)) })
        deck.host.lookNow(); val (here, others) = m.drafts.partition { it.id == m.writing && it.open }; val (open, done) = others.partition { it.open }
        if (m.drafts.isEmpty()) return page("Drafts", body = empty("file-pen-line", "No half-typed text", "This fills by itself while you type, in every app. However you leave, what you wrote waits here. Passwords, private browsing, number boxes and terminals are never kept."))
        fun one(c: com.urujlabs.thumbolt.core.Memory.Draft, now: Boolean = false): View = kit.row(with(kit) { kit.col(kit.text(c.text.trim().take(300), 15, lines = 2), kit.text(if (now) "In this box right now, and already kept" else Panels.appName(context, c.app) + ", " + Panels.ago(c.at) + SAID[c.how.coerceIn(0, 4)], 12, if (now) ink.accent else ink.soft)).grow() }, if (now) Icon(context, "check", ink.accent, 20) else kit.iconButton("x", "Remove", ink.soft, 40) { m.dropDraft(c); refresh() }).apply { setPadding(kit.dp(14), kit.dp(8), kit.dp(if (now) 14 else 4), kit.dp(8)); background = if (now) kit.shape(Colors.a(ink.high, 0.92f), 14, ink.accent) else kit.press(Colors.a(ink.high, 0.92f), 14, ink.line); if (!now) with(kit) { tap("Put in ${c.text.take(60)}") { deck.insert(c.text) } } }
        fun head(t: String) = kit.text(t, 13, ink.soft, true).apply { setPadding(kit.dp(4), kit.dp(8), 0, 0) }
        val rows = here.map { one(it, true) } + (if (here.isNotEmpty() && open.isNotEmpty()) listOf(head("Not sent")) else emptyList()) + open.map { one(it) } + (if (done.isNotEmpty()) listOf(head("Sent or deleted. Gone within an hour")) else emptyList()) + done.map { one(it) }
        return page("Drafts", kit.chip(if (sure) "Tap again to clear" else "Clear", sure, "trash-2") { if (sure) { m.clearDrafts(); sure = false } else sure = true; refresh() }, sub = "What you write is kept by itself, a few seconds behind your thumbs. Tap one to put it in.", body = scroll(kit.col(*rows.toTypedArray(), gap = 6).apply { setPadding(kit.dp(12), 0, kit.dp(12), kit.dp(12)) }))
    }
    companion object { /** What is known about a text, behind its app and time. */ val SAID = listOf("", ", also still in the app", ", perhaps sent", ", deleted", ", sent") }
}

/** How much is changed by itself, right where it happens, and what was changed lately. */
private class CorrectPanel(k: Deck) : Panel(k) {
    override fun build(): View {
        val s = deck.settings; val m = deck.memory; val app = deck.editor.app; val name = Panels.appName(context, app); val single = s.has("fix")
        fun put(v: String) { s.set("fix", v); deck.readSettings(); refresh() }
        val now = deck.writer.level.name.lowercase(); val said = Settings.SPEC["fix"]!!.options
        val levels = kit.wrap(said.map { (k, n) -> kit.chip(n, s.pick("fix") == k) { put(k) } } + kit.chip("Only in $name", single, "app-window") { if (single) s.follow("fix") else s.keepFor(app, "fix", s.pick("fix")); deck.readSettings(); refresh() })
        val why = if (deck.editor.kind == Rows.Field.TEXT && (deck.editor.noFix || deck.editor.noHelp)) "This box is for a name or a search, so nothing changes in it by itself." else if (now != s.pick("fix")) "${said.first { it.first == now }.second} here, because of what $name is for." else when (now) { "off" -> "Words stay exactly as you type them."; "gentle" -> "Only clear slips are fixed. Delete takes a fix back."; else -> "Also fixes slips it is less sure of. Delete takes a fix back." }
        val rows = m.fixes.take(30).map { f -> kit.row(with(kit) { kit.text("${f.typed} → ${f.text}", 15, lines = 1).grow() }, kit.chip("Never", f.typed.lowercase() in m.never, "ban") { m.keepAsIs(f.typed, f.typed.lowercase() !in m.never); deck.writer.ready(); refresh() }, kit.chip("Always", s.always[f.typed.lowercase()] == f.text, "check-check") { s.always = if (s.always[f.typed.lowercase()] == f.text) s.always - f.typed.lowercase() else s.always + (f.typed.lowercase() to f.text); deck.writer.ready(); refresh() }, gap = 7).apply { setPadding(kit.dp(14), kit.dp(6), kit.dp(6), kit.dp(6)); background = kit.shape(Colors.a(ink.high, 0.92f), 14, ink.line) } }
        val offers = kit.wrap(listOf("suggest" to "Finish words", "nextWord" to "Next word", "emojiIdeas" to "Emoji").map { (k, n) -> lateinit var v: View; v = kit.chip(n, s.on(k), if (s.on(k)) "check" else "plus") { flip(k, v, !s.on(k)) { s.set(k, !s.on(k)); deck.readSettings(); refresh() } }; v })
        val gaps = kit.wrap(Settings.SPEC["gapFix"]!!.options.map { (k, n) -> kit.chip(n, s.pick("gapFix") == k) { s.set("gapFix", k); deck.readSettings(); refresh() } })
        return page("Autocorrect", kit.chip("All options", true, "settings") { deck.host.act("page:correct") }, body = scroll(kit.col(levels, kit.text(why, 13, ink.soft), kit.text("Put in missed spaces", 13, ink.accent, true), gaps, kit.text("Suggest above the keys", 13, ink.accent, true), offers, kit.text(if (rows.isEmpty()) (if (now == "off") "" else "What it changes shows up here.") else "Lately", 13, ink.accent, true), *rows.toTypedArray(), gap = 8).apply { setPadding(kit.dp(16), 0, kit.dp(12), kit.dp(12)) }))
    }
}

private class ShortcutsPanel(k: Deck) : Panel(k) {
    override fun build(): View {
        val l = deck.settings.shortcuts; val add = kit.chip("New", true, "plus") { deck.host.act("shortcuts") }
        if (l.isEmpty()) return page("Shortcuts", add, body = empty("zap", "No shortcuts yet", "You don't need any. If you like, save an address or a reply under a few letters, then type or tap those."))
        val rows = l.map { s -> kit.row(kit.text(s.trigger, 15, ink.accent, true, 1).apply { maxWidth = kit.dp(110) }, with(kit) { kit.text(s.text, 14, lines = 2).grow() }, gap = 12).apply { setPadding(kit.dp(14), kit.dp(11), kit.dp(14), kit.dp(11)); background = kit.press(Colors.a(ink.high, 0.92f), 14, ink.line); with(kit) { tap("Use ${s.trigger}") { deck.insert(s.fill(deck.memory.copies.firstOrNull()?.text ?: "")) } } } }
        return page("Shortcuts", add, sub = "Your own letters for longer texts. Tap one, or type its letters.", body = scroll(kit.col(*rows.toTypedArray(), gap = 6).apply { setPadding(kit.dp(12), 0, kit.dp(12), kit.dp(12)) }))
    }
}

private class EditPanel(k: Deck) : Panel(k) {
    private var select = false
    override fun build(): View {
        fun key(code: Int) { deck.feel.touch(); deck.editor.key(code, if (select) android.view.KeyEvent.META_SHIFT_ON or android.view.KeyEvent.META_SHIFT_LEFT_ON else 0) }
        fun btn(icon: String?, label: String, big: Boolean = false, on: Boolean = false, rep: Boolean = false, f: () -> Unit): View = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; val fg = if (on) ink.onAccent else ink.text; background = if (on) kit.press(ink.accent, 16) else kit.press(Colors.a(ink.high, 0.92f), 16, ink.line)
            if (icon != null) addView(Icon(context, icon, if (on) ink.onAccent else ink.accent, if (big) 28 else 21)); if (!big) addView(kit.text(label, 12, fg, lines = 1).apply { gravity = Gravity.CENTER; setPadding(0, kit.dp(3), 0, 0) }); contentDescription = label; isClickable = true
            if (!rep) setOnClickListener { f() } else { val again = object : Runnable { override fun run() { f(); postDelayed(this, 55) } }; setOnTouchListener { v, e -> when (e.actionMasked) { MotionEvent.ACTION_DOWN -> { v.isPressed = true; f(); postDelayed(again, 340) }; MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { v.isPressed = false; removeCallbacks(again) } }; true } }
        }
        val K = android.view.KeyEvent.KEYCODE_DPAD_LEFT
        fun line(vararg v: View) = LinearLayout(context).apply { for (x in v) addView(x, LinearLayout.LayoutParams(0, -1, 1f).apply { setMargins(kit.dp(3), kit.dp(3), kit.dp(3), kit.dp(3)) }) }
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL; setPadding(kit.dp(9), kit.dp(5), kit.dp(9), kit.dp(9)); val w = LinearLayout.LayoutParams(-1, 0, 1f)
            addView(line(btn("arrow-left-to-line", "Line start") { key(android.view.KeyEvent.KEYCODE_MOVE_HOME) }, btn("chevron-up", "Up", true, rep = true) { key(android.view.KeyEvent.KEYCODE_DPAD_UP) }, btn("arrow-right-to-line", "Line end") { key(android.view.KeyEvent.KEYCODE_MOVE_END) }, btn("undo-2", "Undo") { deck.run("!undo") }, btn("redo-2", "Redo") { deck.run("!redo") }), w)
            addView(line(btn("chevron-left", "Left", true, rep = true) { key(K) }, btn("text-select", if (select) "Selecting" else "Select", on = select) { select = !select; refresh() }, btn("chevron-right", "Right", true, rep = true) { key(android.view.KeyEvent.KEYCODE_DPAD_RIGHT) }, btn("copy", "Copy") { deck.run("!copy"); select = false; refresh() }, btn("scissors", "Cut") { deck.run("!cut"); select = false; refresh() }), w)
            addView(line(btn("text-select", "Select all") { deck.run("!selectAll") }, btn("chevron-down", "Down", true, rep = true) { key(android.view.KeyEvent.KEYCODE_DPAD_DOWN) }, btn("delete", "Delete", rep = true) { deck.feel.touch(); deck.editor.delete() }, btn("clipboard-paste", "Paste") { deck.run("!paste") }, btn("corner-down-left", "New line") { deck.feel.touch(); deck.editor.enter(true) }), w)
        }
    }
}

private class LooksPanel(k: Deck) : Panel(k) {
    private var family = "All"
    override fun build(): View {
        val s = deck.settings; val night = s.on("dayNight") && deck.night(); val now = if (night) s.nightLookId else s.lookId
        val fams = listOf("All") + (if (s.mine.isNotEmpty()) listOf("Mine") else emptyList()) + Looks.FAMILIES
        val all = if (family == "Mine") s.mine else if (family == "All") s.mine + Looks.ALL else Looks.ALL.filter { it.family == family }
        val w = kit.dp(148); val h = kit.dp(96)
        fun put(id: String) { if (night) s.nightLookId = id else s.lookId = id; deck.readSettings() }
        val row = LinearLayout(context).apply { setPadding(kit.dp(10), 0, kit.dp(10), 0) }
        for (l in all) row.addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL; val on = l.id == now; background = if (on) kit.press(ink.high, 16, ink.accent).also { (it.getDrawable(0) as android.graphics.drawable.GradientDrawable).setStroke(kit.dp(3), ink.accent) } else kit.press(ink.high, 16, ink.line); setPadding(kit.dp(6), kit.dp(6), kit.dp(6), kit.dp(4))
            addView(ImageView(context).apply { clipToOutline = true; outlineProvider = object : android.view.ViewOutlineProvider() { override fun getOutline(v: View, o: android.graphics.Outline) = o.setRoundRect(0, 0, v.width, v.height, 11 * d) }; Thumbs.into(this, l, w, h, if (l.s("bgKind") == "photo") deck.photo else null) }, LinearLayout.LayoutParams(w, h))
            addView(kit.row(kit.text(l.name, 13, bold = on, lines = 1), *(if (on) arrayOf<View>(Icon(context, "check", ink.accent, 14)) else emptyArray()), gap = 5).apply { setPadding(kit.dp(4), kit.dp(5), 0, kit.dp(2)) })
            with(kit) { tap("Theme ${l.name}" + if (on) ", in use" else "") { put(l.id) } }
        }, LinearLayout.LayoutParams(-2, -2).apply { setMargins(kit.dp(4), kit.dp(2), kit.dp(4), kit.dp(2)) })
        val hs = KeepSide(context, spots, "themes $family").apply { addView(row) }
        val chips = KeepSide(context, spots, "chips").apply { addView(kit.row(kit.chip("Surprise me", true, "dices") { val l = Looks.surprise(System.nanoTime()); s.keep(l); put(l.id) }, kit.chip("Change this one", false, "brush") { deck.host.act("editLook") }, *fams.map { f -> kit.chip(f, f == family) { family = f; refresh() } }.toTypedArray(), gap = 7).apply { setPadding(kit.dp(14), kit.dp(6), kit.dp(14), kit.dp(8)) }) }
        return LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; addView(chips); addView(hs, LinearLayout.LayoutParams(-1, 0, 1f)) }
    }
}

/**
 * Size and shape, set by pulling at the keyboard itself: its top edge, its sides, the space below it, and one big key
 * in the middle that stands for all of them. The sliders do the same with numbers.
 */
private class SizePanel(k: Deck, private var sliders: Boolean = false) : Panel(k) {
    override val clear get() = !sliders
    private val wide = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    private val tall = if (wide) "heightWide" else "height"
    private val all = listOf("height", "heightWide", "letterScale", "lift", "oneHandWidth", "capGapX", "capGapY", "capRound", "capShape", "hintScale")
    private fun reset() { val s = deck.settings; for (x in all) s.set(x, Settings.SPEC[x]!!.default); s.set("oneHand", "off"); deck.readSettings(); super.refresh() }
    private fun turn(on: Boolean) { sliders = on; super.refresh(); deck.invalidate() }
    override fun build(): View {
        val s = deck.settings
        if (!sliders) return FrameLayout(context).apply {
            addView(Stage(deck, ink, tall), LayoutParams(-1, -1))
            addView(kit.row(kit.chip("Reset", false, "rotate-ccw") { reset() }, kit.chip("Sliders", false, "sliders-horizontal") { turn(true) }, kit.chip("Done", true, "check") { deck.closePanel() }, gap = 8).apply { gravity = Gravity.CENTER; setPadding(0, 0, 0, kit.dp(27)) }, LayoutParams(-1, -2, Gravity.BOTTOM))
        }
        val cap = OneKey(deck, ink)
        fun slide(key: String): View { val x = Settings.SPEC[key]!!; val v = kit.text("", 13, ink.accent, true); fun show() { v.text = tell(key, s) }; show(); return kit.col(kit.row(with(kit) { kit.text(x.title, 14).grow() }, v), Slider(context, ink, s.num(key), x.min, x.max, x.default as Float, { deck.readSettings(); cap.again() }) { s.set(key, it); show(); cap.again() }) }
        val body = kit.col(kit.wrap(com.urujlabs.thumbolt.ui.BoardPage.SIZES.map { (n, v) -> kit.chip(n, false) { for ((k, x) in v) s.set(k, x); deck.readSettings(); super.refresh() } }), slide(tall), slide("letterScale"), slide("capGapX"), slide("capGapY"), slide("capRound"), slide("hintScale"), slide("lift"), slide("oneHandWidth"), gap = 2).apply { setPadding(kit.dp(18), 0, kit.dp(18), kit.dp(10)) }
        return page("Size", kit.chip("Reset", false, "rotate-ccw") { reset() }, kit.chip("Drag", false, "move") { turn(false) }, kit.chip("Done", true, "check") { deck.closePanel() }, body = kit.col(cap, scroll(body), gap = 0).apply { (cap.layoutParams as LinearLayout.LayoutParams).height = kit.dp(66); (getChildAt(1).layoutParams as LinearLayout.LayoutParams).apply { height = 0; weight = 1f } })
    }
    /** What is under the finger must not be taken away while it moves, so this page is only made anew by its own buttons. */
    override fun refresh() { (0 until childCount).map { getChildAt(it) }.forEach { v -> if (v is android.view.ViewGroup) for (i in 0 until v.childCount) (v.getChildAt(i) as? Stage)?.again() } }
    companion object {
        /** A setting in words: the theme's own, or how much more or less. */
        fun tell(key: String, s: Settings): String { val x = Settings.SPEC[key]!!; val v = s.num(key); return when (x.unit) { "own" -> if (abs(v) < 0.01f) "As in the theme" else "%+d%%".format((v * 100).toInt()); "×" -> "%.2f×".format(v); else -> "${v.toInt()} ${x.unit}" } }
    }
}

/** One key, large, as it comes out with everything chosen so far. */
private open class OneKey(val deck: Deck, val ink: Ink) : View(deck.context) {
    protected val d = deck.d; private var art: com.urujlabs.thumbolt.ime.KeyArt? = null; protected val box = android.graphics.RectF(); protected val p = Paint(Paint.ANTI_ALIAS_FLAG); protected var cellW = 0f; protected var cellH = 0f
    open val most get() = height * 0.86f
    fun again() { art = null; invalidate() }
    protected fun paintKey(c: android.graphics.Canvas, cx: Float, cy: Float) {
        val s = deck.settings; val b = deck.board; val z = most / b.rowHeight; cellW = b.unit * z; cellH = b.rowHeight * z; val top = cy - cellH / 2; val left = cx - cellW / 2
        val a = art ?: KeyArt().also { x -> val k = Key(Act.CHAR, "g", hint = "&").apply { this.x = 0f; y = 0f; w = cellW; h = cellH }; x.build(s.shaped(s.currentLook(deck.night())), Board(listOf(k), cellW, cellH, cellW, cellH, Layer.LETTERS), d * z.coerceAtMost(2.2f), 0f, cellH.toInt() + 1, s.num("letterScale"), s.on("hints")); art = x }
        a.picture?.let { c.drawBitmap(it, left, top, null) }; a.shapes.firstOrNull()?.let { box.set(it.box); box.offset(left, top) }
    }
    override fun onDraw(c: android.graphics.Canvas) { paintKey(c, width / 2f, height / 2f) }
}

/** The keyboard with handles on it. Each one changes one thing while it is pulled, and the keys behind follow at once. */
private class Stage(k: Deck, ink: Ink, private val tall: String) : OneKey(k, ink) {
    private val s = deck.settings; private val t = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = android.graphics.Typeface.create("sans-serif-medium", 0) }
    private enum class Grip(val key: String, val say: String) { TOP("height", "Key height"), LIFT("lift", "Space below"), LEFT("oneHandWidth", "Width"), RIGHT("oneHandWidth", "Width"), SIDE("capGapX", "Space between keys"), LOW("capGapY", "Space between rows"), CORNER("capRound", "Roundness"), LETTER("letterScale", "Letter size") }
    private var held: Grip? = null; private var x0 = 0f; private var y0 = 0f; private var v0 = 0f; private var last = 0f
    override val most get() = (height - 134 * d).coerceIn(44 * d, 112 * d)
    private val midY get() = 25 * d + 27 * d + most / 2
    init { contentDescription = "Pull the edges to change the size. Pull the big key to change its shape" }
    private fun key(g: Grip) = if (g == Grip.TOP) tall else g.key
    private fun at(g: Grip): Pair<Float, Float> = when (g) { Grip.TOP -> width / 2f to 13 * d; Grip.LIFT -> width / 2f to height - 12 * d; Grip.LEFT -> side(true) to midY; Grip.RIGHT -> side(false) to midY; Grip.SIDE -> box.right to box.centerY(); Grip.LOW -> box.centerX() to box.bottom; Grip.CORNER -> box.right to box.top; Grip.LETTER -> box.left to box.centerY() }
    private fun side(left: Boolean): Float { val g = (1 - s.num("oneHandWidth")) * width; val one = s.pick("oneHand"); return if (left) (if (one == "right") g else 0f) + 15 * d else width - (if (one == "left") g else 0f) - 15 * d }
    override fun onDraw(c: android.graphics.Canvas) {
        // A calm ground behind the big key, so it reads as a model of all the others.
        val w = most * (deck.board.unit / deck.board.rowHeight); val card = android.graphics.RectF(width / 2f - max(w / 2 + 30 * d, 92 * d), 25 * d, width / 2f + max(w / 2 + 30 * d, 92 * d), midY + most / 2 + 13 * d); p.style = Paint.Style.FILL; p.color = ink.card; c.drawRoundRect(card, 20 * d, 20 * d, p); p.style = Paint.Style.STROKE; p.strokeWidth = d; p.color = ink.line; c.drawRoundRect(card, 20 * d, 20 * d, p)
        p.pathEffect = android.graphics.DashPathEffect(floatArrayOf(4 * d, 4 * d), 0f); p.color = Colors.a(ink.soft, 0.7f); c.drawRect(width / 2f - w / 2, midY - most / 2, width / 2f + w / 2, midY + most / 2, p); p.pathEffect = null; p.style = Paint.Style.FILL
        paintKey(c, width / 2f, midY)
        for (g in Grip.values()) grip(c, g)
        val h = held; val words = if (h == null) "Pull any handle" else "${h.say}: " + (if (h == Grip.LEFT || h == Grip.RIGHT) (if (s.pick("oneHand") == "off") "full" else "%d%%".format((s.num("oneHandWidth") * 100).toInt())) else SizePanel.tell(key(h), s).replaceFirstChar { it.lowercase() })
        t.textSize = 12.5f * d; t.color = if (h != null) ink.accent else ink.text; val room = card.width() - 16 * d; val tw = t.measureText(words); if (tw > room) t.textSize *= room / tw; c.drawText(words, width / 2f, card.top + 13 * d - (t.ascent() + t.descent()) / 2, t)
    }
    private fun grip(c: android.graphics.Canvas, g: Grip) {
        val (x, y) = at(g); val on = held == g; val flat = g == Grip.TOP || g == Grip.LIFT; val upright = g == Grip.LEFT || g == Grip.RIGHT; val big = if (on) 1.2f else 1f
        if (flat || upright) { val a = (if (flat) 38 else 9) * d * big; val b = (if (flat) 9 else 30) * d * big; p.color = ink.accent; c.drawRoundRect(x - a, y - b, x + a, y + b, 9 * d, 9 * d, p); p.color = ink.onAccent; Icons.draw(c, if (flat) "chevrons-up-down" else "chevrons-left-right", x, y, 15 * d * big, p, 2.2f) }
        else { p.color = ink.accent; c.drawCircle(x, y, 11 * d * big, p); p.color = ink.onAccent; if (g == Grip.LETTER) { t.textSize = 12 * d * big; t.color = ink.onAccent; c.drawText("Aa", x, y - (t.ascent() + t.descent()) / 2, t) } else Icons.draw(c, when (g) { Grip.SIDE -> "chevrons-left-right"; Grip.LOW -> "chevrons-up-down"; else -> "squircle" }, x, y, 13 * d * big, p, 2.2f) }
    }
    private fun find(x: Float, y: Float): Grip? { val near = Grip.values().map { it to at(it).let { (a, b) -> val dx = abs(a - x); val dy = abs(b - y); when (it) { Grip.TOP, Grip.LIFT -> maxOf(dx - 70 * d, 0f) + dy; Grip.LEFT, Grip.RIGHT -> dx + maxOf(dy - 40 * d, 0f); else -> kotlin.math.hypot(dx, dy) } } }.minByOrNull { it.second }!!; return near.first.takeIf { near.second < 34 * d } }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { val g = find(e.x, e.y) ?: return true; held = g; x0 = e.rawX; y0 = e.rawY; v0 = if (g == Grip.LEFT || g == Grip.RIGHT) (if (s.pick("oneHand") == (if (g == Grip.LEFT) "right" else "left")) 1 - s.num("oneHandWidth") else 0f) else s.num(key(g)); last = v0; deck.feel.touch(); parent?.requestDisallowInterceptTouchEvent(true); invalidate() }
            MotionEvent.ACTION_MOVE -> pull(e.rawX - x0, e.rawY - y0)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { held = null; deck.readSettings(); invalidate(); if (e.actionMasked == MotionEvent.ACTION_UP) performClick() }
        }
        return true
    }
    override fun performClick(): Boolean { super.performClick(); return true }
    /** Limits come from the settings themselves, so nothing can be pulled to a size that no longer types. */
    private fun pull(dx: Float, dy: Float) {
        val g = held ?: return; val rows = deck.board.rows.size.coerceAtLeast(1)
        if (g == Grip.LEFT || g == Grip.RIGHT) {
            val v = (v0 + (if (g == Grip.LEFT) dx else -dx) / width).coerceIn(0f, 0.4f); if (abs(v - last) < 0.004f) return; last = v; val side = if (g == Grip.LEFT) "right" else "left"
            if (v < 0.05f) { if (s.pick("oneHand") == side) s.set("oneHand", "off") } else { if (s.pick("oneHand") != side) s.set("oneHand", side); s.set("oneHandWidth", 1 - v) }
        } else {
            val x = Settings.SPEC[key(g)]!!; var v = v0 + when (g) { Grip.TOP -> -dy / (rows * (if (rows > 4) 52f else 59f) * d); Grip.LIFT -> -dy / d; Grip.SIDE -> -dx / (cellW * 0.1f) ; Grip.LOW -> -dy / (cellH * 0.1f); Grip.CORNER -> (dy - dx) / (70 * d); else -> -dy / (90 * d) }
            v = v.coerceIn(x.min, x.max); val std = x.default as Float; if (abs(v - std) < (x.max - x.min) * 0.02f) v = std; if (v == last) return; if (v == std || v == x.min || v == x.max) deck.feel.touch(); last = v; s.set(x.key, v)
        }
        deck.readSettings(); again()
    }
}

/** Money symbols, chosen without leaving the app someone types in. */
private class MoneyPanel(k: Deck) : Panel(k) {
    private var at = 0
    init { if (!k.settings.flag("moneyTold")) k.settings.set("moneyTold", true) }
    /** A choice changes only what it is about, so the list stays where it is. */
    override fun refresh() { if (Ink(deck.trying ?: deck.look).bg != ink.bg) super.refresh() }
    override fun build(): View {
        val had = deck.settings.moneyChosen; val pick = MoneyPick(context, kit, deck.settings, resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE) { at = it; deck.feel.touch(); if (deck.settings.moneyChosen != had) post { super.refresh() } }; if (at != 0) { pick.at = at; pick.fill() }
        return page("Tap a place, then its symbol", *listOfNotNull(if (deck.settings.moneyChosen) kit.chip("Reset", false, "rotate-ccw") { deck.settings.moneyBack(); at = 0; super.refresh() } else null, kit.chip("Search", false, "search") { deck.host.act("page:money") }).toTypedArray(),
            body = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; addView(pick.places.apply { setPadding(kit.dp(10), 0, kit.dp(10), kit.dp(4)) }); addView(scroll(pick.signs.apply { setPadding(kit.dp(10), kit.dp(2), kit.dp(10), kit.dp(10)) }), LinearLayout.LayoutParams(-1, 0, 1f)) })
    }
}

private class LanguagesPanel(k: Deck) : Panel(k) {
    override fun build(): View {
        val s = deck.settings; val rows = s.languages.map { c -> val l = Langs.get(c); val on = c == s.language; kit.row(with(kit) { kit.text(l.name, 16, if (on) ink.onAccent else ink.text, true).grow() }, kit.text(if (l.englishName == l.name) "" else l.englishName, 13, if (on) ink.onAccent else ink.soft)).apply { setPadding(kit.dp(16), kit.dp(13), kit.dp(16), kit.dp(13)); background = if (on) kit.press(ink.accent, 14) else kit.press(Colors.a(ink.high, 0.92f), 14, ink.line); with(kit) { tap("Use ${l.englishName}") { deck.useLanguage(c); deck.closePanel() } } } }
        return page("Languages", kit.chip("Add or change", true, "plus") { deck.host.act("languages") }, body = scroll(kit.col(*rows.toTypedArray(), gap = 6).apply { setPadding(kit.dp(12), 0, kit.dp(12), kit.dp(12)) }))
    }
}

private class GuidePanel(k: Deck) : Panel(k) {
    private var at = 0; private var cards = if (k.settings.flag("started")) Guide.ALL else Guide.START
    override fun build(): View {
        deck.settings.set("toured", true)
        val c = cards[at]; val n = cards.size; if (at == n - 1) deck.settings.set("started", true)
        val dots = kit.row(*cards.indices.map { i -> View(context).apply { background = kit.shape(if (i == at) ink.accent else ink.line, 4); layoutParams = LinearLayout.LayoutParams(kit.dp(if (i == at) 16 else 6), kit.dp(6)) } }.toTypedArray(), gap = 5)
        val nav = kit.row(*(if (at > 0) arrayOf(kit.iconButton("chevron-left", "Back", ink.accent, 44, ink.high) { at--; refresh() }) else emptyArray()), with(kit) { FrameLayout(context).apply { addView(dots, LayoutParams(-2, -2, Gravity.CENTER)) }.grow() }, if (at < n - 1) kit.button("Next", null) { at++; refresh() } else kit.button(if (cards === Guide.START) "Go deeper" else "Done", null) { if (cards === Guide.START) { cards = Guide.ALL; at = 0; refresh() } else deck.closePanel() }, gap = 8).apply { setPadding(kit.dp(14), kit.dp(4), kit.dp(14), kit.dp(10)) }
        val links = kit.wrap(listOfNotNull(c.steps?.let { kit.chip("Watch it", false, "play") { deck.host.act("guide:${c.id}") } }, c.page?.let { p -> kit.chip("Settings for this", false, "settings") { deck.host.act("page:$p") } }))
        val body = kit.col(kit.row(Icon(context, c.icon, ink.accent, 24), with(kit) { kit.text(c.title, 18, bold = true).grow() }, gap = 10), kit.text(c.text, 15, ink.text).apply { setLineSpacing(0f, 1.12f) }, links, gap = 10).apply { setPadding(kit.dp(18), kit.dp(10), kit.dp(18), kit.dp(8)) }
        return LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; addView(scroll(body, "card $at"), LinearLayout.LayoutParams(-1, 0, 1f)); addView(nav) }
    }
}
