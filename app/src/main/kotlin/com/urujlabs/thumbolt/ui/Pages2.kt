package com.urujlabs.thumbolt.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import com.urujlabs.thumbolt.core.*
import com.urujlabs.thumbolt.ime.*
import com.urujlabs.thumbolt.look.*
import com.urujlabs.thumbolt.voice.Speech
import com.urujlabs.thumbolt.voice.Spell
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

class BoardPage(a: MainActivity, only: String? = null) : Page(a, only) {
    override val title = "Keys and size"
    private var p: Preview? = null
    override fun actions() = listOf(resetChip("board"))
    private var row: String? = null; private var letters: String? = null
    override fun rested() { row?.let { s.extraRow = it.split(' ') }; letters?.let { if (it.isNotBlank()) s.ownLayout = it }; if (row != null || letters != null) { row = null; letters = null; live() } }
    override fun gone() { rested(); p?.deck?.drop(); p = null }
    private fun live() { p?.deck?.readSettings() }
    override fun body(): View {
        val out = ArrayList<View>(whose().toList())
        out += kit.wrap(SIZES.map { (n, v) -> kit.chip(n, v.all { (k, x) -> kotlin.math.abs(s.num(k) - x) < 0.02f }) { for ((k, x) in v) s.set(k, x); live(); app.again() } })
        out += go("coins", "Money symbols", s.money.take(Money.FRONT).joinToString(" ") + " first, then " + s.money.drop(Money.FRONT).joinToString(" "), if (only != null && s.has("money")) "Its own" else null) { app.open(MoneyPage(app, only)) }
        out += lines("board", { (it.head in setOf("Rows", "Size", "Keycaps", "Hands")) && (it.key != "edge" || android.os.Build.VERSION.SDK_INT >= 35) }) { live() }
        out += head("Bottom row"); out += box(note("Tap a key to take it out, or add one. Space always stays."), bottomRow(), gap = 10).apply { setPadding(kit.dp(16), kit.dp(14), kit.dp(16), kit.dp(14)) }
        out += head("Extra row on top"); out += box(note("Up to 12 keys of your own, with a space between them. Leave it empty for none."), field("; { } ( ) / \\ or words", s.extraRow.joinToString(" ")) { row = it }.apply { setSingleLine() }, gap = 10).apply { setPadding(kit.dp(16), kit.dp(14), kit.dp(16), kit.dp(14)) }
        out += lines("board", { it.head == "Letters" }) { live(); if (s.pick("arrangement") == "own" != (ownShown)) app.again() }
        ownShown = s.pick("arrangement") == "own"
        if (ownShown) out += box(kit.text("My own letters", 16, bold = true), note("One line for each row, with a space between keys. A key can hold more than one letter."), field("", s.ownLayout, true) { letters = it }, gap = 10).apply { setPadding(kit.dp(16), kit.dp(14), kit.dp(16), kit.dp(14)) }
        return col(*out.toTypedArray(), gap = 10)
    }
    private var ownShown = false
    companion object {
        /** Whole sizes to start from. The first one matches what most phones come with. */
        val SIZES = listOf("Like most keyboards" to mapOf("height" to 1f, "letterScale" to 1f), "Low" to mapOf("height" to 0.9f, "letterScale" to 0.97f), "Tall" to mapOf("height" to 1.12f, "letterScale" to 1.06f), "Large letters" to mapOf("height" to 1.12f, "letterScale" to 1.25f))
    }
    private val NAMES = linkedMapOf("sym" to "?123", "left" to ", key", "space" to "Space", "right" to ". key", "enter" to "Enter", "emoji" to "Emoji", "voice" to "Voice", "language" to "Language", "numpad" to "Number pad", "panel" to "Menu", "arrowLeft" to "Arrow left", "arrowRight" to "Arrow right")
    private fun bottomRow(): View {
        val hold = LinearLayout(app).apply { orientation = LinearLayout.VERTICAL }
        fun fill() {
            hold.removeAllViews(); val b = s.bottom
            hold.addView(kit.wrap(b.mapIndexed { i, k -> kit.chip(NAMES[k] ?: k.removePrefix("="), true, if (k == "space") null else "x") { if (k != "space") { s.bottom = b.filterIndexed { j, _ -> j != i }; live(); fill() } } }))
            hold.addView(kit.text("Add", 13, ink.accent, true).apply { setPadding(0, kit.dp(12), 0, kit.dp(6)) })
            hold.addView(kit.wrap(NAMES.filterKeys { it !in b }.map { (k, n) -> kit.chip(n, false, "plus") { if (b.size >= 9) app.say("Nine keys fit at most") else { val at = when (k) { "sym" -> 0; "enter" -> b.size; "arrowRight" -> if ("enter" in b) b.size - 1 else b.size; "right" -> b.indexOf("space") + 1; else -> b.indexOf("space") }; s.bottom = b.toMutableList().also { it.add(at, k) }; live(); fill() } } } + kit.chip("Any letters", false, "plus") { app.askText("What should this key type?", "") { t -> if (t.isNotBlank() && s.bottom.size < 9) { s.bottom = s.bottom.toMutableList().also { it.add(it.indexOf("space") + 1, "=" + t.trim().replace(" ", "")) }; live(); fill() } } }))
        }
        fill(); return hold
    }
    override fun foot(): View { p?.deck?.drop(); val x = Preview(app, s, app.memory) { _, _ -> }; p = x; x.deck.photo = app.photo(); x.deck.inset = app.barBelow; return x }
}

/** Which money symbols are on the keys, and where. The keys below show it at once. */
class MoneyPage(a: MainActivity, only: String? = null) : Page(a, only) {
    override val title = "Money symbols"; override val card = "money"
    private var p: Preview? = null; private var at = 0; private var q = ""
    override fun actions() = if (only == null && s.moneyChosen) listOf(kit.chip("Reset", false, "rotate-ccw") { s.moneyBack(); at = 0; app.again() }) else emptyList()
    private fun turn() { val d = p?.deck ?: return; d.readSettings(); d.pipe.goTo(if (at < Money.FRONT) Layer.SYMBOLS else Layer.SYMBOLS2) }
    override fun body(): View {
        val had = s.moneyChosen; val pick = MoneyPick(app, kit, s, app.wide) { at = it; turn(); if (s.moneyChosen != had) app.again() }; pick.at = at; if (q.isNotEmpty()) pick.look(q) else pick.fill()
        return col(*whose(), *(if (only != null && s.has("money")) arrayOf<View>(kit.row(kit.chip("Follow the main setup", false, "undo-2") { s.follow("money"); app.again() })) else emptyArray()),
            note("Tap a place, then the symbol for it. If it stands somewhere else already, the two change places. The first one is also the small sign on the letters and on the number pad."), pick.places,
            kit.row(field("Name, country or code", q) { q = it; pick.look(it) }.apply { setSingleLine() }.grow(), kit.chip("Your own", false, "plus") { app.askText("Up to ${Money.LONGEST} letters or signs, such as USDT", "") { pick.own(it) } }, gap = 10), pick.signs, gap = 12)
    }
    override fun gone() { p?.deck?.drop(); p = null }
    override fun foot(): View { p?.deck?.drop(); val x = Preview(app, s, app.memory) { _, _ -> }; p = x; x.deck.photo = app.photo(); x.deck.inset = app.barBelow; x.post { if (p === x) turn() }; return x }
}

class LanguagesPage(a: MainActivity) : Page(a) {
    override val title = "Languages"; override val card = "mix"
    override fun body(): View {
        val mine = LinearLayout(app).apply { orientation = LinearLayout.VERTICAL }; val found = LinearLayout(app).apply { orientation = LinearLayout.VERTICAL }; var q = ""
        fun fill() {
            mine.removeAllViews(); val l = s.languages
            for ((i, c) in l.withIndex()) { val g = Langs.get(c, s.pick("arrangement"), s.ownLayout); mine.addView(kit.row(kit.col(kit.text(g.name, 17, bold = true), kit.text((if (g.englishName != g.name) g.englishName + ", " else "") + g.rows.first().take(6).joinToString("") { KeyArtNames.plain(it) }, 13, ink.soft)).grow(), *(if (i > 0) arrayOf(kit.iconButton("chevron-up", "Move ${g.englishName} up", ink.accent, 42, ink.high) { s.languages = l.toMutableList().also { it.removeAt(i); it.add(i - 1, c) }; fill() }) else emptyArray()), *(if (l.size > 1) arrayOf(kit.iconButton("x", "Remove ${g.englishName}", ink.accent, 42, ink.high) { s.languages = l - c; fill() }) else emptyArray()), gap = 8).apply { setPadding(kit.dp(18), kit.dp(12), kit.dp(12), kit.dp(12)); background = kit.shape(ink.card, 18, ink.accent) }, kit.lp(-1, -2).apply { topMargin = if (i > 0) kit.dp(8) else 0 }) }
            found.removeAllViews(); val w = q.trim().lowercase()
            val near = app.resources.configuration.locales.let { x -> List(x.size()) { Langs.closest(x.get(it).toLanguageTag()) } }
            val all = names.filter { it.first !in l && (w.isEmpty() || it.second.lowercase().contains(w) || it.third.lowercase().contains(w) || it.first == w) }.sortedBy { if (it.first in near) 0 else if (it.first in COMMON) 1 else 2 }
            for (x in all.take(if (w.isEmpty()) 24 else 40)) found.addView(kit.row(kit.col(kit.text(x.second, 16), *(if (x.third != x.second) arrayOf(kit.text(x.third, 13, ink.soft)) else emptyArray())).grow(), Icon(app, "plus", ink.accent, 22), gap = 10).apply { setPadding(kit.dp(18), kit.dp(12), kit.dp(16), kit.dp(12)); background = kit.press(ink.card, 18, ink.line); tap("Add ${x.third}") { s.languages = s.languages + x.first; fill() } }, kit.lp(-1, -2).apply { topMargin = kit.dp(8) })
            if (all.isEmpty()) found.addView(note("No language by that name.")) else if (all.size > found.childCount) found.addView(note("${all.size - found.childCount} more. Search to find them.").apply { setPadding(kit.dp(4), kit.dp(12), 0, 0) })
        }
        fill()
        return col(note("Languages in the same letters can share one board, so there is nothing to switch. The globe key appears when you have more than one."), mine, head("Add one"), field("Search ${Langs.codes.size} languages") { q = it; fill() }, found, gap = 10)
    }
    private val names by lazy { Langs.codes.map { c -> val l = Locale.forLanguageTag(c); Triple(c, l.getDisplayName(l).replaceFirstChar { it.uppercase(l) }, l.getDisplayName(Locale.ENGLISH)) }.filter { it.third != it.first }.sortedBy { it.third } }
    companion object { val COMMON = setOf("en", "hi", "bn", "es", "fr", "ar", "pt", "ru", "ur", "id", "de", "mr", "te", "ta", "tr", "vi", "ko", "it", "gu", "fa", "pa", "kn", "ml", "or") }
}
object KeyArtNames { fun plain(s: String) = if (s.isNotEmpty() && Character.getType(s.codePointAt(0)) in 6..8) "◌$s " else "$s " }

class RowsPage(a: MainActivity) : Page(a) {
    override val title = "App rows"; override val card = "rows"
    override fun body(): View {
        val own = s.rowApps.filter { !it.startsWith("kind:") }
        return col(note("The strip above the keys changes with the app. Change a whole kind of app here, or one app on its own. On the keyboard, hold the strip to change it for the app you are in."),
            head("One app"), kit.button("Choose an app", "plus", false) { pick() },
            *own.map { p -> go("star", Panels.appName(app, p), preview(s.row(p)!!)) { app.open(RowEditor(app, p)) } }.toTypedArray(),
            head("Kinds of apps"), *Rows.Kind.values().map { k -> go("layout-grid", k.title, preview(s.row("kind:" + k.name) ?: k.row)) { app.open(RowEditor(app, "kind:" + k.name)) } }.toTypedArray(), gap = 8)
    }
    private fun preview(r: List<String>) = r.take(8).joinToString("  ") { if (it.startsWith("=")) it.drop(1).trim() else if (it.startsWith("!")) Rows.DOING[it.drop(1)]?.let { d -> d.label ?: d.title } ?: "" else "emoji" }
    private fun pick() = app.open(ChooseApp(app) { app.open(RowEditor(app, it)) })
}

class ChooseApp(a: MainActivity, private val done: (String) -> Unit) : Page(a) {
    override val title = "Choose an app"
    override fun body(): View { val out = LinearLayout(app).apply { orientation = LinearLayout.VERTICAL }; val pm = app.packageManager; val all = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0).map { it.activityInfo.packageName to it.loadLabel(pm).toString() }.distinctBy { it.first }.sortedBy { it.second.lowercase() }
        fun fill(q: String) { out.removeAllViews(); for ((p, n) in all.filter { it.second.contains(q.trim(), true) }.take(60)) out.addView(kit.row(kit.text(n, 16).grow(), Icon(app, "chevron-right", ink.soft, 20)).apply { setPadding(kit.dp(18), kit.dp(14), kit.dp(14), kit.dp(14)); background = kit.press(ink.card, 18, ink.line); tap(n) { app.back(); done(p) } }, kit.lp(-1, -2).apply { topMargin = kit.dp(8) }) }
        fill(""); return col(field("Search apps") { fill(it) }, out, gap = 4) }
}


class RowEditor(a: MainActivity, private val of: String) : Page(a) {
    private val kind = if (of.startsWith("kind:")) Rows.Kind.valueOf(of.drop(5)) else null
    override val title = kind?.title ?: Panels.appName(app, of); override val card = "rows"
    private fun now() = s.row(of) ?: (kind ?: Rows.kind(of)).let { k -> s.row("kind:" + k.name) ?: k.row }
    override fun actions() = if (s.row(of) != null) listOf(kit.chip("Reset", false, "rotate-ccw") { s.setRow(of, null); app.again() }) else emptyList()
    private var picked = -1
    override fun body(): View {
        val hold = LinearLayout(app).apply { orientation = LinearLayout.VERTICAL }
        fun fill() {
            hold.removeAllViews(); val r = now(); fun put(n: List<String>) { s.setRow(of, n); fill() }
            hold.addView(box(note(if (picked < 0) "Tap one to move it or take it out." else "Move it, or take it out."), kit.wrap(r.mapIndexed { i, c -> val d = if (c.startsWith("!")) Rows.DOING[c.drop(1)] else null; kit.chip(if (c == "*emoji") "Recent emoji" else if (d != null) d.label ?: d.title else c.drop(1).ifBlank { "␣" }, i == picked, d?.icon) { picked = if (picked == i) -1 else i; fill() } }),
                *(if (picked in r.indices) arrayOf<View>(kit.wrap(listOf(kit.chip("Left", false, "chevron-left") { if (picked > 0) { val n = r.toMutableList(); n.add(picked - 1, n.removeAt(picked)); picked--; put(n) } }, kit.chip("Right", false, "chevron-right") { if (picked < r.lastIndex) { val n = r.toMutableList(); n.add(picked + 1, n.removeAt(picked)); picked++; put(n) } }, kit.chip("Take out", false, "trash-2") { val n = r.filterIndexed { i, _ -> i != picked }; picked = -1; put(n) }))) else emptyArray()), gap = 12).apply { setPadding(kit.dp(16), kit.dp(14), kit.dp(16), kit.dp(14)) })
            hold.addView(head("Add letters, signs or words")); val f = field("What it should type").apply { setSingleLine() }
            hold.addView(kit.row(f.grow(), kit.chip("Add", true, "plus") { val t = f.text.toString(); if (t.isNotEmpty()) put(r + "=$t") }, gap = 10), kit.lp(-1, -2).apply { topMargin = kit.dp(8) })
            hold.addView(head("Add an action"), kit.lp(-1, -2).apply { topMargin = kit.dp(8) })
            hold.addView(kit.wrap((if ("*emoji" !in r) listOf(kit.chip("Recent emoji", false, "smile") { put(r + "*emoji") }) else emptyList()) + Rows.DOING.values.filter { "!" + it.name !in r }.map { d -> kit.chip(d.title, false, d.icon ?: "plus") { put(r + ("!" + d.name)) } }), kit.lp(-1, -2).apply { topMargin = kit.dp(8) })
        }
        fill(); return hold
    }
}

class ShortcutsPage(a: MainActivity) : Page(a) {
    override val title = "Shortcuts"; override val card = "shortcuts"
    override fun actions() = listOf(kit.chip("New", true, "plus") { app.open(One(-1)) })
    override fun body(): View { val l = s.shortcuts
        if (l.isEmpty()) return col(note("Save an address, a reply or a link under a few letters. When you type those letters, the strip offers the whole text. Nothing changes unless you tap it."), kit.button("Make the first one", "plus") { app.open(One(-1)) }.let { kit.row(it) })
        return col(*l.mapIndexed { i, x -> kit.row(kit.text(x.trigger, 16, ink.accent, true, 1).apply { maxWidth = kit.dp(120) }, kit.text(x.text, 15, lines = 2).grow(), *(if (x.auto) arrayOf<View>(Icon(app, "zap", ink.accent, 18)) else emptyArray()), Icon(app, "chevron-right", ink.soft, 20), gap = 12).apply { setPadding(kit.dp(18), kit.dp(14), kit.dp(14), kit.dp(14)); background = kit.press(ink.card, 18, ink.line); tap("Change ${x.trigger}") { app.open(One(i)) } } }.toTypedArray(), gap = 8) }
    fun fresh(): Page = One(-1)
    private inner class One(val i: Int) : Page(app) {
        override val title = if (i < 0) "New shortcut" else "Shortcut"; private val old = s.shortcuts.getOrNull(i); private var t = old?.trigger ?: ""; private var x = old?.text ?: ""; private var auto = old?.auto ?: false
        override fun actions() = listOfNotNull(if (i >= 0) kit.iconButton("trash-2", "Delete", ink.accent, 42) { s.shortcuts = s.shortcuts.filterIndexed { j, _ -> j != i }; app.back() } else null, kit.chip("Save", true, "check") { val k = t.trim(); if (k.isEmpty() || k.any { it.isWhitespace() }) app.say("The short form needs letters without spaces") else if (x.isEmpty()) app.say("Add the text it stands for") else { val n = Shortcut(k, x, auto); s.shortcuts = (if (i < 0) listOf(n) + s.shortcuts.filter { it.trigger != k } else s.shortcuts.mapIndexed { j, y -> if (j == i) n else y }); app.back() } })
        override fun body(): View { val full = field("The whole text", x, true) { x = it }
            return col(head("Short form"), field("addr", t) { t = it }.apply { setSingleLine() }, head("Stands for"), full, kit.wrap(listOf("{date}" to "Today's date", "{time}" to "The time", "{copy}" to "Last copy").map { (k, n) -> kit.chip(n, false, "plus") { full.text.insert(full.selectionStart.coerceAtLeast(0), k) } }), box(kit.row(kit.col(kit.text("Turn by itself", 16), kit.text("Right after a space, without a tap. Only for exactly these letters.", 13, ink.soft)).grow(), Toggle(app, ink, auto) { auto = it }, gap = 14).apply { setPadding(0, kit.dp(8), 0, kit.dp(8)) }), gap = 10) }
    }
}

class VoicePage(a: MainActivity, only: String? = null) : Page(a, only) {
    override val title = "Voice"; override val card = "voice"
    override fun actions() = listOf(resetChip("voice"))
    override fun body(): View {
        val ok = app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED
        val lang = s.text("voiceLanguage"); val also = s.text("voiceAlso").split(',').filter { it.isNotEmpty() }
        fun nm(t: String) = Locale.forLanguageTag(t).let { it.getDisplayName(Locale.getDefault()) }
        return col(*whose(), *(if (!ok) arrayOf<View>(box(kit.text("Voice needs the microphone", 17, bold = true), note("Only while you hold a voice session open. The strip shows a moving line for as long as it listens."), kit.button("Allow the microphone", "mic") { app.askMic() }.let { kit.row(it) }, gap = 10).apply { setPadding(kit.dp(18), kit.dp(16), kit.dp(18), kit.dp(16)) }) else emptyArray()),
            head("I speak"), kit.wrap(listOf(kit.chip(if (lang.isEmpty()) "Phone language" else nm(lang), true, "languages") { choose("Speech language") { s.set("voiceLanguage", it); app.again() } }) + also.map { t -> kit.chip(nm(t), true, "x") { s.set("voiceAlso", (also - t).joinToString(",")); app.again() } } + (if (android.os.Build.VERSION.SDK_INT >= 34) listOf(kit.chip("Another in the same breath", false, "plus") { choose("Also listen for") { s.set("voiceAlso", (also + it).distinct().joinToString(",")); app.again() } }) else emptyList())),
            note("Your phone's own speech service does the listening. How well it follows a mix of languages depends on that service."),
            *lines("voice").toTypedArray(),
            head("Filler sounds"), field("um, uh", s.text("voiceFillerWords", Speech.FILLERS), true) { s.set("voiceFillerWords", it) }.takeIf { only == null } ?: note("The word lists are the same for every app."),
            head("Spoken edits"), note("One on each line: what you say = " + Speech.ACTIONS.joinToString(", ") { it.first } + ". Use any language."), field("", s.text("voiceCommandWords", Speech.COMMANDS), true) { s.set("voiceCommandWords", it) }, gap = 10)
    }
    private fun choose(t: String, done: (String) -> Unit) = app.open(object : Page(app) {
        override val title = t
        override fun body(): View { val out = LinearLayout(app).apply { orientation = LinearLayout.VERTICAL }; val all = TAGS.map { it to Locale.forLanguageTag(it).getDisplayName(Locale.getDefault()) }.sortedBy { it.second }
            fun fill(q: String) { out.removeAllViews(); for ((k, n) in all.filter { it.second.contains(q.trim(), true) }) out.addView(kit.text(n, 16).apply { setPadding(kit.dp(18), kit.dp(14), kit.dp(14), kit.dp(14)); background = kit.press(ink.card, 18, ink.line); tap(n) { app.back(); done(k) } }, kit.lp(-1, -2).apply { topMargin = kit.dp(8) }) }
            fill(""); return col(field("Search") { fill(it) }, out, gap = 4) }
    })
    companion object { val TAGS = "af-ZA am-ET ar-AE ar-EG ar-SA az-AZ bg-BG bn-BD bn-IN bs-BA ca-ES cs-CZ da-DK de-DE el-GR en-AU en-CA en-GB en-IN en-US es-419 es-ES es-MX et-EE eu-ES fa-IR fi-FI fil-PH fr-CA fr-FR gl-ES gu-IN he-IL hi-IN hr-HR hu-HU hy-AM id-ID is-IS it-IT ja-JP jv-ID ka-GE kk-KZ km-KH kn-IN ko-KR lo-LA lt-LT lv-LV mk-MK ml-IN mn-MN mr-IN ms-MY my-MM nb-NO ne-NP nl-NL pa-IN pl-PL pt-BR pt-PT ro-RO ru-RU si-LK sk-SK sl-SI sq-AL sr-RS su-ID sv-SE sw-KE ta-IN te-IN th-TH tr-TR uk-UA ur-IN ur-PK uz-UZ vi-VN yue-HK zh-CN zh-TW zu-ZA".split(' ') }
}

class PrivacyPage(a: MainActivity) : Page(a) {
    override val title = "Privacy"; override val card = "private"
    override fun body(): View { val m = app.memory.also { it.load(s.num("draftDays"), s.num("copyDays")) }
        fun row(n: String, v: String, i: String) = kit.row(kit.col(kit.text(n, 16), kit.text(i, 13, ink.soft)).grow(), kit.text(v, 16, ink.accent, true), gap = 12).apply { setPadding(0, kit.dp(10), 0, kit.dp(10)) }
        val live = KeyboardService.now
        return col(box(kit.text("Nothing you type can leave this phone", 18, bold = true), note((if (Pc.on(s)) "New copies are the exception, because you use ${Pc.called}. More on that below. " else "") + "The app does not have the internet permission, so Android itself stops it from sending anything. Voice is another thing to know about: your phone's speech service does the listening, and that service may go online unless it works on the phone."), gap = 8).apply { setPadding(kit.dp(18), kit.dp(16), kit.dp(18), kit.dp(16)) },
            head("Kept on this phone"), box(row("Drafts", "${m.drafts.size}", "Half-typed text, forgotten after ${s.num("draftDays").toInt()} days"), row("History", when (s.pick("history")) { "all" -> "Everything"; "unsent" -> "Unsent"; else -> "Off" }, "Scrambled, and opened only with your finger or screen lock. Forgotten after ${s.num("historyDays").toInt()} days"), row("Copies", "${m.copies.size}", "Forgotten after ${s.num("copyDays").toInt()} days unless pinned"), row("Touches learned from", "${live?.let { app.touches() } ?: app.touches()}", "Where your thumbs land on each key, and counts of which letters follow each other. No words."), row("Words you use", "${m.own.size}", if (s.on("learnWords")) "One by one with how often, so autocorrect leaves them alone. " else "Off"), row("Word pairs", "${m.pairs}", "Which word or emoji you tend to put after a word, for suggestions. Never whole sentences"), row("Recent corrections", "${m.fixes.size}", "The word before and after, forgotten after 7 days")),
            *(if (Pc.here) arrayOf<View>(head("Goes to your PC"), box(line(Settings.SPEC["toPc"]!!) { app.again() }, note(if (s.on("toPc")) "${Pc.called} is on this phone, so new copies are handed to it, and it takes them to your PC. The keyboard checks that it really is ${Pc.called}. Nothing else you type or copy leaves this app." else "New copies are not handed to ${Pc.called}."))) else emptyArray()),
            head("If this keyboard gets a new name"), box(note("For Android that is a new app. When you ask for it over there, it can take your settings and what was learned from here, and your own texts only if you tick them. Nothing but this same keyboard, signed with our own key, gets an answer."), gap = 0).apply { setPadding(kit.dp(18), kit.dp(14), kit.dp(18), kit.dp(14)) },
            head("Never kept"), box(note("Anything in password fields, in fields an app marks as private (such as private browsing), or in terminals. Nothing here goes into cloud backups."), gap = 0).apply { setPadding(kit.dp(18), kit.dp(14), kit.dp(18), kit.dp(14)) },
            kit.row(kit.button("Erase all of it", "trash-2", false) { app.sure("Erase drafts, history, copies, recent emoji, your words and everything learned from your typing? Your themes and settings stay.", "Erase") { m.forgetAll(); live?.memory?.forgetAll(); (live?.history ?: History(java.io.File(app.noBackupFilesDir, "history"), PhoneLock(app))).erase(); s.set("forget", System.currentTimeMillis()); app.say("Erased"); app.again() } }), gap = 10) }
}

class BackupPage(a: MainActivity) : Page(a) {
    override val title = "Backup"
    override fun body() = col(note("One file with all your settings, themes, app rows, languages and shortcuts. Drafts, copies and what was learned from your typing are left out."), kit.button("Save a backup", "download") { app.saveFile("keyboard-backup.json", s.backup()) }.let { kit.row(it) }, kit.button("Bring one back", "upload", false) { app.openFile { t -> if (s.restore(t)) { app.say("Everything is back"); app.restyle(); app.back() } else app.say("That file is not a backup from this keyboard") } }.let { kit.row(it) })
}

/** The tour. Each card shows its gesture on a real small keyboard, where there is one to show. */
class GuidePage(a: MainActivity, start: String? = null) : Page(a) {
    override val title = "Guide"; private var cards = if (start == null || Guide.START.any { it.id == start }) Guide.START else Guide.ALL; private var at = cards.indexOfFirst { it.id == start }.coerceAtLeast(0); private var list = start == null && s.flag("toured")
    override fun actions() = if (list) emptyList() else listOf(kit.chip("All topics", false, "layout-grid") { list = true; app.again() })
    private fun open(l: List<Card>, i: Int) { cards = l; at = i; list = false; app.again() }
    override fun body(): View {
        s.set("toured", true)
        if (list) return col(box(kit.text("The short way in", 19, bold = true), note("Six cards, about a minute. That is all anyone needs to start."), kit.row(kit.button("Start", "play") { open(Guide.START, 0) }), gap = 10).apply { setPadding(kit.dp(18), kit.dp(16), kit.dp(18), kit.dp(16)) },
            *Guide.TOPICS.flatMap { (n, l) -> listOf<View>(head(n)) + l.map { c -> go(c.icon, c.title, c.text.substringBefore('.') + ".") { open(l, l.indexOf(c)) } } }.toTypedArray(), gap = 8)
        val c = cards[at]; val out = ArrayList<View>()
        out += kit.row(FrameLayout(app).apply { background = kit.shape(Colors.a(ink.accent, 0.16f), 18); addView(Icon(app, c.icon, ink.accent, 28), FrameLayout.LayoutParams(kit.dp(28), kit.dp(28), Gravity.CENTER)); layoutParams = kit.lp(kit.dp(56), kit.dp(56)) }, kit.text("${at + 1} of ${cards.size}", 14, ink.soft), gap = 14)
        out += kit.text(c.title, 25, bold = true); out += kit.text(c.text, 16).apply { setLineSpacing(0f, 1.18f) }
        if (c.steps != null) { val t = kit.text("", 19, lines = 1).apply { setPadding(kit.dp(16), kit.dp(12), kit.dp(16), kit.dp(12)); minHeight = kit.dp(50) }
            val demo = Demo(app, s, app.memory, c.steps, c.start, 0.82f, c.fixing) { x, sel -> t.text = StringBuilder(x).insert(sel.coerceIn(0, x.length), "|") }
            out += LinearLayout(app).apply { orientation = LinearLayout.VERTICAL; background = kit.shape(ink.card, 22, ink.line); clipToOutline = true; addView(t); addView(demo) }
            out += kit.row(kit.chip("Play again", false, "play") { demo.play(1) }) }
        c.page?.let { p -> out += kit.row(kit.chip("Settings for this", false, "settings") { app.go(p) }) }
        return col(*out.toTypedArray(), gap = 14)
    }
    override fun foot(): View? { if (list) return null; val n = cards.size
        val dots = FrameLayout(app).apply { addView(kit.row(*cards.indices.map { i -> View(app).apply { background = kit.shape(if (i == at) ink.accent else ink.line, 4); layoutParams = LinearLayout.LayoutParams(kit.dp(if (i == at) 16 else 6), kit.dp(6)) } }.toTypedArray(), gap = 5), FrameLayout.LayoutParams(-2, -2, Gravity.CENTER)) }
        return kit.row(kit.iconButton("chevron-left", "Card before", if (at > 0) ink.accent else ink.line, 46, ink.card) { if (at > 0) { at--; app.again() } }, dots.grow(), kit.button(if (at < n - 1) "Next" else if (cards === Guide.START) "Go deeper" else "Done") { if (at < n - 1) { at++; app.again() } else { list = true; app.again() } }, gap = 10).apply { setPadding(kit.dp(16), kit.dp(10), kit.dp(16), kit.dp(12) + app.barBelow); setBackgroundColor(ink.bg) } }
}

