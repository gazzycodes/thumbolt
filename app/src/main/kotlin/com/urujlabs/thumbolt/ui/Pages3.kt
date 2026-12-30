package com.urujlabs.thumbolt.ui

import android.text.InputType
import android.content.Context
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.urujlabs.thumbolt.core.*
import com.urujlabs.thumbolt.ime.*

/** Everything that may change a word or a sign by itself, on one page. */
class CorrectPage(a: MainActivity, only: String? = null) : Page(a, only) {
    override val title = "Autocorrect"; override val card = "fix"
    override fun actions() = listOf(resetChip("correct"))
    override fun body(): View {
        val m = app.memory
        return col(*whose(),
            field("Try it here: type a word wrong, then space").apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_AUTO_CORRECT },
            *lines("correct", { it.key == "fix" }).drop(1).toTypedArray(),
            box(kit.text("Off", 15, bold = true), note("Your words stay exactly as you type them."), kit.text("Gentle", 15, bold = true), note("Changes a word only when it is clearly a slip. Any mix of languages stays as it is."), kit.text("Full", 15, bold = true), note("Also fixes slips it is less sure of."), gap = 3).apply { setPadding(kit.dp(18), kit.dp(14), kit.dp(18), kit.dp(14)) },
            *(if (only == null) arrayOf<View>(
                go("history", "Recent corrections", "Undo one, or decide it once and for all", m.fixes.size.takeIf { it > 0 }?.toString()) { app.open(FixesPage(app)) },
                go("book-open", "Your words", "Never change these, always change those, and what it learned") { app.open(WordsPage(app)) }) else emptyArray()),
            *lines("correct", { it.key != "fix" }).toTypedArray(),
            head("Fix it all"), go("wand-sparkles", "What Fix it all does", "One tap for a whole message. Pick exactly what it changes") { app.open(FixAllPage(app, only)) }, gap = 10)
    }
}

/** What one tap on Fix it all does, thing by thing. */
class FixAllPage(a: MainActivity, only: String? = null) : Page(a, only) {
    override val title = "Fix it all"; override val card = "fixall"
    override fun actions() = listOf(resetChip("fixall"))
    override fun body(): View = col(*whose(), note("One tap on the strip or in the keyboard's menu does the whole message, one more takes it back. These start out like your switches for typing. Change one here and it counts only for Fix it all."), *lines("fixall").toTypedArray(), gap = 10)
}

class FixesPage(a: MainActivity) : Page(a) {
    override val title = "Recent corrections"; override val card = "fix"
    override fun actions() = if (app.memory.fixes.isEmpty()) emptyList() else listOf(kit.chip("Clear", false, "trash-2") { app.memory.clearFixes(); app.again() })
    override fun body(): View {
        val m = app.memory; if (m.fixes.isEmpty()) return col(note("Words that autocorrect changes show up here for 7 days. You can tell it never to change one again, or always to."))
        return col(*m.fixes.map { f ->
            box(kit.row(kit.text(f.typed, 17, ink.soft, lines = 1).apply { paintFlags = paintFlags or android.graphics.Paint.STRIKE_THRU_TEXT_FLAG }, Icon(app, "arrow-right", ink.accent, 18), kit.text(f.text, 17, bold = true, lines = 1).grow(), kit.text(Panels.ago(f.at).toString(), 12, ink.soft), gap = 10),
                kit.wrap(listOf(kit.chip("Never change ${f.typed}", false, "ban") { m.keepAsIs(f.typed); m.dropFix(f); app.say("${f.typed} stays as you type it"); app.again() }, kit.chip("Always", s.always[f.typed.lowercase()] == f.text, "check-check") { s.always = s.always + (f.typed.lowercase() to f.text); app.again() })), gap = 9).apply { setPadding(kit.dp(16), kit.dp(12), kit.dp(16), kit.dp(12)) }
        }.toTypedArray(), gap = 8)
    }
}

/** The words that are this person's own: rules they made, and what was learned from their typing. */
class WordsPage(a: MainActivity) : Page(a) {
    override val title = "Your words"; override val card = "fix"
    override fun actions() = listOf(kit.chip("New rule", true, "plus") { ask("") })
    /** [from] may already hold what should come out of it, after a >. */
    fun ask(from: String) { if (from.isEmpty()) app.askText("Which word should always change?", "") { w -> if (w.isNotBlank()) into(w.trim()) } else into(from.trim()) }
    private fun into(w: String) = app.askText("Turn “$w” into", s.always[w.lowercase()] ?: "") { t -> if (t.isNotBlank() && w.none { it.isWhitespace() }) { s.always = s.always + (w.lowercase() to t.trim()); app.memory.keepAsIs(w, false); app.again() } }
    private var q = ""
    override fun body(): View {
        val m = app.memory; val hold = LinearLayout(app).apply { orientation = LinearLayout.VERTICAL }
        fun fill() {
            hold.removeAllViews(); val rules = s.always.entries.sortedBy { it.key }; val never = m.never.sorted()
            val l = m.words.entries.filter { it.key[0] != '?' && it.value > 1 && it.key.contains(q.trim(), true) && (q.isNotBlank() || Files.words.lists.none { l -> l.second.freqOf(it.key.lowercase()) > 130 }) }.sortedByDescending { it.value }.take(60)
            hold.addView(col(head("Always change"), if (rules.isEmpty()) note("Nothing yet. A word here always turns into what you choose, like omw into on my way.") else kit.wrap(rules.map { (k, v) -> kit.chip("$k → ${v.take(24)}", true, "x") { s.always = s.always - k; fill() } }),
                head("Never change"), if (never.isEmpty()) note("Nothing yet. When you take a fix back with delete, the word lands here.") else kit.wrap(never.take(200).map { w -> kit.chip(w, true, "x") { m.keepAsIs(w, false); fill() } }),
                head("Learned from your typing"), note("Autocorrect leaves these alone and suggestions offer them. It happens by itself. Tap one to forget it. Everyday words are only shown when you look for them."),
                kit.wrap(l.map { (w, _) -> kit.chip(w, false, "x") { m.dropWord(w); fill() } }), gap = 10))
        }
        fill(); return col(field("Find a word") { q = it; fill() }, hold, gap = 4)
    }
}

/** Every app that has something of its own. */
class AppsPage(a: MainActivity) : Page(a) {
    override val title = "Per app"; override val card = "apps"
    override fun body(): View = col(note("Any app can have its own theme, size, sounds, voice, autocorrect or row. Everything you don't touch there follows your main setup. On the keyboard, the menu has This app for the one you are in."),
        kit.row(kit.button("Choose an app", "plus") { app.open(ChooseApp(app) { app.open(AppPage(app, it)) }) }),
        *(s.ownApps + s.rowApps.filter { !it.startsWith("kind:") }).distinct().sortedBy { Panels.appName(app, it).lowercase() }.map { p -> go("app-window", Panels.appName(app, p), AppPage.tell(s, p)) { app.open(AppPage(app, p)) } }.toTypedArray(), gap = 10)
}

/** The setup of one app. Each row opens the same page as the main setup has, for this app alone. */
class AppPage(a: MainActivity, private val pkg: String) : Page(a, pkg) {
    override val title = Panels.appName(app, pkg); override val card = "apps"
    override fun actions() = if (s.differs(pkg) == 0 && s.row(pkg) == null) emptyList() else listOf(kit.chip("Reset", false, "rotate-ccw") { app.sure("Let $title follow your main setup in everything?", "Reset") { s.followAll(pkg); s.setRow(pkg, null); app.again() } })
    override fun body(): View {
        fun own(page: String, vararg more: String) = if (Settings.ALL.any { it.page == page && s.has(it.key) } || more.any { s.has(it) }) "Its own" else null
        val fix = Settings.SPEC["fix"]!!.options.first { it.first == s.pick("fix") }.second
        return col(*whose(), kit.col(
            go("palette", "Theme", s.currentLook(app.night).name, if (s.has("look") || s.has("nightLook")) "Its own" else null) { app.open(LooksPage(app, pkg)) },
            go("spell-check", "Autocorrect", if (s.has("fix") || !s.on("fitApp") || s.pick("fix") == "off") fix else when (Rows.kind(pkg)) { Rows.Kind.MAIL, Rows.Kind.NOTES -> "Full, because it is for writing"; Rows.Kind.CODE, Rows.Kind.TERMINAL -> "Off, because it is for code"; else -> fix }, own("correct")) { app.open(CorrectPage(app, pkg)) },
            go("keyboard", "Keys and size", "Rows, height, one hand, bottom row", own("board", "bottom", "extraRow", "money")) { app.open(BoardPage(app, pkg)) },
            go("vibrate", "Feel", "Vibration, sound, effects", own("feel")) { app.open(SettingsPage(app, "feel", "Feel", "looks", pkg)) },
            go("hand", "Typing", "Speed, learning, gestures", own("typing")) { app.open(SettingsPage(app, "typing", "Typing", "fast", pkg)) },
            go("mic", "Voice", "Language, filler sounds, spoken edits", own("voice", "voiceLanguage", "voiceAlso")) { app.open(VoicePage(app, pkg)) },
            go("clipboard", "Drafts and copies", "Kept from this app, or not", own("memory")) { app.open(SettingsPage(app, "memory", "Drafts and copies", "drafts", pkg)) },
            go("sliders-horizontal", "Row above the keys", "What the strip shows here", if (s.row(pkg) != null) "Its own" else null) { app.open(RowEditor(app, pkg)) },
            *(if (s.languages.size > 1) arrayOf<View>(go("languages", "Language", Langs.get(s.language).name, if (s.has("language")) "Its own" else null) { app.open(OneLanguage()) }) else emptyArray()), gap = 8), gap = 12)
    }
    private inner class OneLanguage : Page(app, pkg) {
        override val title = "Language"
        override fun body(): View = col(*whose(), kit.wrap(listOf(kit.chip("Follow the main setup", !s.has("language"), "undo-2") { s.follow("language"); app.again() }) + s.languages.map { c -> kit.chip(Langs.get(c).name, s.has("language") && s.language == c) { s.language = c; app.again() } }), gap = 12)
    }
    companion object {
        fun tell(s: Settings, p: String): String { val n = ArrayList<String>(); if (s.has(p, "look") || s.has(p, "nightLook")) n += "theme"; if (s.has(p, "fix")) n += "autocorrect"
            for ((k, t) in listOf("board" to "keys", "feel" to "feel", "typing" to "typing", "voice" to "voice", "memory" to "drafts")) if (Settings.ALL.any { it.page == k && s.has(p, it.key) } || k == "board" && s.has(p, "money")) n += t
            if (Settings.ALL.any { it.page == "correct" && it.key != "fix" && s.has(p, it.key) } && "autocorrect" !in n) n += "autocorrect"; if (s.has(p, "language")) n += "language"; if (s.row(p) != null) n += "row"
            return if (n.isEmpty()) "Follows the main setup" else "Its own " + n.joinToString(", ") }
    }
}

/** Whose work is inside, as their licences ask. */
class AboutPage(a: MainActivity) : Page(a) {
    override val title = "About"
    override fun body(): View { val v = try { @Suppress("DEPRECATION") app.packageManager.getPackageInfo(app.packageName, 0).versionName } catch (_: Exception) { "" }
        val t = Files.open(app, "credits.txt").bufferedReader().readText().trim().split("\n\n")
        return col(kit.row(*listOfNotNull(app.logo(72)).toTypedArray(), kit.col(kit.text(app.applicationInfo.loadLabel(app.packageManager).toString(), 24, bold = true), kit.text("Version $v, made by URUJ Labs", 14, ink.soft), gap = 2).grow(), gap = 14), note("The code is this app's own. These open data sets and pictures are built in:"), *t.map { x -> box(kit.text(x.substringBefore('\n'), 16, bold = true), note(x.substringAfter('\n')), gap = 4).apply { setPadding(kit.dp(18), kit.dp(14), kit.dp(18), kit.dp(14)) } }.toTypedArray(), gap = 10) }
}

/** While the app is being built: what the problem recorder holds, and the ways to send, read or erase it. */
class RecordPage(a: MainActivity) : Page(a) {
    override val title = "Problem recorder"; private var open = false
    private fun sw(key: String, d: Boolean, name: String, info: String): View { lateinit var t: Toggle; t = Toggle(app, ink, s.flagOr(key, d)) { s.set(key, it); Recorder.ready(app, s, true); app.again() }; t.contentDescription = name
        return kit.row(kit.col(kit.text(name, 16), kit.text(info, 13, ink.soft), gap = 2).grow(), t, gap = 14).apply { setPadding(0, kit.dp(10), 0, kit.dp(10)); isClickable = true; setOnClickListener { t.performClick() } } }
    override fun body(): View {
        if (KeyboardService.now == null) Recorder.ready(app, s, true)
        val on = Trace.on; val l = if (on) Trace.lines() else emptyList(); val n = l.count { "\tODD\t" in it }
        return col(
            box(kit.text(if (on) (if (n == 0) "Nothing marked yet" else if (n == 1) "1 moment marked" else "$n moments marked") else "Recording is off", 19, bold = true), note("When something is odd, tap the flag beside the microphone. Then send the record, and what went wrong can be looked up instead of described."),
                kit.wrap(listOf(kit.button("Send it", "share-2") { if (!on) app.say("Turn the recorder on first") else if (!Recorder.send(app, s)) app.say("No app on this phone can take it") }, kit.button(if (open) "Close" else "Read it", "info", false) { open = !open; app.again() }, kit.button("Erase", "trash-2", false) { app.sure("Erase the whole record?", "Erase") { Trace.erase(); Trace.settle(); app.again() } })), gap = 12).apply { setPadding(kit.dp(18), kit.dp(16), kit.dp(18), kit.dp(16)) },
            box(sw("recorder", true, "Record", "Turning it off erases what is there."), sw("recordButton", true, "Flag beside the microphone", "One tap marks the moment."), sw("recordWords", false, "Also the words I type", "Helps with wrong fixes and suggestions. Off: only how long each word was. Turning it off erases the record.")),
            *(if (open) arrayOf<View>(box(kit.text(Recorder.head(app, s) + "\n" + l.takeLast(250).joinToString("\n") { it.substringAfter('\t').replace('\t', ' ') }, 11, ink.soft).apply { setTextIsSelectable(true) }, gap = 0)) else emptyArray()),
            head("What is in it"), box(note("Where taps landed on a key, which kind of key, what was offered and fixed, menus opened, settings, the app and the kind of text box, sizes and spaces, how long drawing took, crashes, when the phone changed its keyboard, and small pictures of the keys at moments you marked."), gap = 0).apply { setPadding(kit.dp(18), kit.dp(14), kit.dp(18), kit.dp(14)) },
            head("What is never in it"), box(note("Anything from password or private fields. Digits from number boxes and lines from terminals, even with words on. It stays on this phone, never longer than ${Trace.HOURS} hours, until you send it yourself."), gap = 0).apply { setPadding(kit.dp(18), kit.dp(14), kit.dp(18), kit.dp(14)) })
    }
}

/** Everything the keyboard has picked up from this person, in plain words, and a way to take back any of it. */
class LearnedPage(a: MainActivity) : Page(a) {
    override val title = "What it learned"; override val card = "learned"
    override fun actions() = listOf(kit.chip("Forget all", false, "trash-2") { app.sure("Forget everything learned from your typing: where your thumbs land, your words, and what you write after what? Your rules, themes and settings stay.", "Forget") { forgetThumbs(); words { it.forgetWords() }; app.say("Forgotten"); app.again() } })
    private fun words(f: (Memory) -> Unit) { f(app.memory); KeyboardService.now?.memory?.let { if (it !== app.memory) f(it) } }
    private fun forgetThumbs() { app.memory.write("touch", ""); app.memory.write("next", ""); app.memory.flush(); s.set("forget", System.currentTimeMillis()) }
    private fun <T> chips(l: List<T>, name: (T) -> String, f: (T) -> Unit): View { val hold = FrameLayout(app); var left = l; fun fill() { hold.removeAllViews(); hold.addView(kit.wrap(left.map { x -> kit.chip(name(x), false, "x") { f(x); left = left - x; fill() } })) }; fill(); return hold }
    override fun body(): View {
        val m = app.memory; val t = TouchModel().also { it.load(m.read("touch")) }; val out = ArrayList<View>()
        out += box(*listOf("learn", "learnWords").map { line(Settings.SPEC[it]!!) }.toTypedArray())
        out += head("Where your thumbs land"); val map = ThumbMap(app, ink, t)
        out += box(note(if (t.seen < 60) "Not enough typing yet. After a day it shows here how far from the middle of each key you really land." else "From ${"%,d".format(t.seen)} touches. ${map.words()} Each key's hidden target has moved along, so those touches count as clean hits."), map, *(if (t.seen > 0) arrayOf<View>(kit.row(kit.button("Forget my thumbs", "hand", false) { app.sure("Forget where your thumbs land? It starts learning again with your next words.", "Forget") { forgetThumbs(); app.say("Forgotten"); app.again() } })) else emptyArray()), gap = 12).apply { setPadding(kit.dp(18), kit.dp(16), kit.dp(18), kit.dp(16)) }
        val mine = m.words.entries.filter { it.key[0] != '?' && it.value > 1 && Files.words.lists.none { l -> l.second.freqOf(it.key.lowercase()) > 110 } }.sortedByDescending { it.value }
        out += head("Words that are yours"); out += box(note(if (mine.isEmpty()) "None yet. Names, slang and words from any language land here once you have used them twice." else "Autocorrect leaves these ${mine.size} alone, suggestions offer them, and slips are mended towards them. Tap one to forget it."), chips(mine.take(24).map { it.key }, { it }) { w -> words { it.dropWord(w) } }, kit.row(kit.button("All words and rules", "book-open", false) { app.open(WordsPage(app)) }), gap = 12).apply { setPadding(kit.dp(18), kit.dp(16), kit.dp(18), kit.dp(16)) }
        val h = m.habits(); val next = h.filter { !EmojiIdeas.isEmoji(it.second) }; val emoji = h.filter { EmojiIdeas.isEmoji(it.second) }
        out += head("What you write next"); out += box(note(if (next.isEmpty()) "Nothing yet. When you write one word after another at least twice, it is offered the next time." else "After the first word, the second is offered."), chips(next.take(24), { "${it.first} → ${it.second}" }) { p -> words { it.forgetPair(p.first, p.second) } }, gap = 12).apply { setPadding(kit.dp(18), kit.dp(16), kit.dp(18), kit.dp(16)) }
        out += head("Your emoji"); out += box(note(if (emoji.isEmpty()) "Nothing yet. It learns which emoji you put after which word." else "Offered first after these words."), chips(emoji.take(24), { "${it.first} ${it.second}" }) { p -> words { it.forgetPair(p.first, p.second) } }, gap = 12).apply { setPadding(kit.dp(18), kit.dp(16), kit.dp(18), kit.dp(16)) }
        out += head("How it is used"); out += box(note("There is one memory for all of it. Autocorrect, suggestions, emoji, Tap a word and Fix it all use the same words, and the thumb positions help each of them. Voice does not learn, and nothing is taken from passwords, private fields or terminals. All of it stays on this phone."), gap = 0).apply { setPadding(kit.dp(18), kit.dp(14), kit.dp(18), kit.dp(14)) }
        return col(*out.toTypedArray(), gap = 10)
    }
}

/** A small board with a mark on each key for where the thumbs really come down. */
class ThumbMap(c: Context, private val ink: Ink, private val t: TouchModel) : View(c) {
    private val d = resources.displayMetrics.density; private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG); private val r = android.graphics.RectF()
    init { contentDescription = "Where your thumbs land on the keys" }
    private fun board(w: Float) = BoardMaker.make(Langs.get("en"), Layer.LETTERS, BoardShape(w, 38 * d))
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), (38 * d * 4 + 22 * d).toInt())
    override fun onDraw(c: android.graphics.Canvas) {
        val b = board(width.toFloat()); val hands = intArrayOf(ink.accent, com.urujlabs.thumbolt.look.Colors.mix(ink.accent, ink.text, 0.55f))
        for (k in b.keys) { r.set(k.x + 2 * d, k.y + 2 * d, k.x + k.w - 2 * d, k.y + k.h - 2 * d); p.style = android.graphics.Paint.Style.FILL; p.color = ink.high; c.drawRoundRect(r, 7 * d, 7 * d, p); p.color = ink.line; c.drawCircle(k.cx, k.cy, 2 * d, p)
            for (h in 0..1) { val s = t.spots[(if (h == 0) "L" else "R") + k.id.replace(" ", "_")] ?: continue; if (s.n < 4) continue; val (x, y) = t.shift(k, h); val px = k.cx + x * b.unit; val py = k.cy + y * k.h; p.color = hands[h]; p.strokeWidth = 1.6f * d; c.drawLine(k.cx, k.cy, px, py, p); c.drawCircle(px, py, 4.2f * d, p) } }
        val y = height - 6 * d; p.textSize = 12 * d; p.textAlign = android.graphics.Paint.Align.LEFT; var x = 4 * d
        for ((h, n) in listOf("Left thumb", "Right thumb").withIndex()) { p.color = hands[h]; c.drawCircle(x + 4 * d, y - 4 * d, 4.2f * d, p); p.color = ink.soft; c.drawText(n, x + 13 * d, y, p); x += 26 * d + p.measureText(n) }
    }
    /** The habit of each thumb in one sentence. */
    fun words(): String { val b = board(1080f); val o = ArrayList<String>()
        for (h in 0..1) { var n = 0f; var sx = 0f; var sy = 0f; for (k in b.keys) if (k.isChar) { val s = t.spots[(if (h == 0) "L" else "R") + k.id] ?: continue; n += s.n; sx += s.mx * s.n; sy += s.my * s.n }; if (n < 30) continue; val x = sx / n; val y = sy / n
            val w = listOfNotNull(if (y > 0.05f) "low" else if (y < -0.05f) "high" else null, if (x > 0.05f) "to the right" else if (x < -0.05f) "to the left" else null); o += "Your ${if (h == 0) "left" else "right"} thumb lands " + (if (w.isEmpty()) "right in the middle" else (if (maxOf(kotlin.math.abs(x), kotlin.math.abs(y)) > 0.16f) "clearly " else "a little ") + w.joinToString(" and ")) + "." }
        return o.joinToString(" ") }
}
