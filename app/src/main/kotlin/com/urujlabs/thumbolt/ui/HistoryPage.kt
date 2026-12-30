package com.urujlabs.thumbolt.ui

import android.app.KeyguardManager
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import com.urujlabs.thumbolt.core.*
import com.urujlabs.thumbolt.ime.*
import java.io.File

/** Unsent text and, for those who want it, everything that was ever typed: one place to look for lost words. */
class HistoryPage(a: MainActivity) : Page(a) {
    override val title = "Drafts and history"; override val card = "history"
    private val history = KeyboardService.now?.history ?: History(File(app.noBackupFilesDir, "history"), PhoneLock(app))
    private val from = KeyboardService.now?.from ?: ""
    private val picked get() = s.pick("history")
    private var tab = if (picked == "all" || picked == "unsent") 1 else 0
    private var choosing = picked.isEmpty() && !s.flag("historySeen")
    private var all: List<Entry>? = null; private var shut = false; private var lost = false; private var busy = false; private var asked = false
    private var q = ""; private var who: String? = null; private var kind = -1; private var most = 40
    init { app.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    override fun gone() { app.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE); all = null }
    override fun actions() = listOf(kit.chip("Settings", false, "settings") { app.open(SettingsPage(app, "memory", "What is kept", "history")) })

    private fun choose(v: String) { s.set("history", v); s.set("historySeen", true); s.set("historyPaused", false); if (v == "none") s.set("drafts", false) else s.set("drafts", true); choosing = false; tab = if (v == "none") 0 else 1; all = null; app.again() }
    override fun body(): View {
        if (choosing) return guide()
        val list = LinearLayout(app).apply { orientation = LinearLayout.VERTICAL }; val on = picked == "all" || picked == "unsent"
        val tabs = kit.wrap(listOf(kit.chip("Unsent", tab == 0, "file-pen-line") { tab = 0; app.again() }, kit.chip(if (picked == "unsent") "Kept unsent" else "Everything typed", tab == 1, "history") { tab = 1; app.again() }))
        if (tab == 0) { drafts(list); return col(tabs, note(if (s.on("drafts")) "What you left before sending, from every app. Tap one to use it again." else "Nothing is kept at the moment. Settings has the switch."), list, gap = 12) }
        if (!on && !history.any) return col(tabs, guide(), gap = 12)
        val open = !history.guarded || android.os.SystemClock.elapsedRealtime() - openedAt < PhoneLock.OPEN_S * 1000L
        if (!open && all == null && !lost && !shut) { shut = true; if (!asked) { asked = true; app.window.decorView.post { if (shut) unlock() } } }
        if (all == null && !shut && !lost) load()
        val top = ArrayList<View>(); top += tabs
        if (s.flag("historyPaused")) top += kit.row(Icon(app, "eye-off", ink.accent, 20), kit.text("Paused. Nothing new is kept.", 15).grow(), kit.chip("Go on", true) { s.set("historyPaused", false); app.again() }, gap = 10).apply { setPadding(kit.dp(16), kit.dp(10), kit.dp(12), kit.dp(10)); background = kit.shape(ink.card, 16, ink.accent) }
        if (lost) return col(*top.toTypedArray(), box(kit.text("This can't be opened any more", 18, bold = true), note("The key was tied to your screen lock, and that lock was taken off or replaced. What is here can't be read by anyone now. A new history can start."), kit.row(kit.button("Start a new one", "rotate-ccw") { history.erase(); lost = false; all = null; app.again() }), gap = 10).apply { setPadding(kit.dp(18), kit.dp(16), kit.dp(18), kit.dp(16)) })
        if (shut) return col(*top.toTypedArray(), box(kit.row(Icon(app, "lock", ink.accent, 26), kit.text("Locked", 19, bold = true), gap = 12), note("Open it with your finger, your face or your screen lock. It closes again after two minutes."), kit.row(kit.button("Open", "lock-open") { unlock() }), gap = 12).apply { setPadding(kit.dp(18), kit.dp(18), kit.dp(18), kit.dp(18)) })
        val l = all ?: return col(*top.toTypedArray(), note("Opening…"))
        fun show() { list.removeAllViews(); fill(list, l) }
        if (history.older) top += note("Older texts can't be opened any more. They were tied to a screen lock that was taken off or replaced.")
        if (!history.guarded) top += note("This phone has no screen lock, so anyone who holds it can open this page. With a screen lock set, it asks for it from then on.")
        top += field("Search ${"%,d".format(l.size)} texts", q) { q = it; most = 40; show() }.apply { setSingleLine() }
        val apps = l.groupingBy { it.app }.eachCount().entries.sortedByDescending { it.value }.take(8)
        val chips = android.widget.FrameLayout(app); fun filters() { chips.removeAllViews(); chips.addView(kit.wrap(listOf("Sent" to 1, "Unsent" to 0, "Deleted" to 2).map { (n, k) -> kit.chip(n, kind == k) { kind = if (kind == k) -1 else k; most = 40; filters(); show() } } + apps.map { (p, _) -> kit.chip(Panels.appName(app, p), who == p, "app-window") { who = if (who == p) null else p; most = 40; filters(); show() } } + listOf(kit.chip("Delete…", false, "trash-2") { delete(l) }))) }; filters(); top += chips
        show(); return col(*top.toTypedArray(), list, gap = 12)
    }

    private fun hits(l: List<Entry>): List<Entry> { val w = q.trim().lowercase().split(' ').filter { it.isNotEmpty() }; return l.filter { e -> (who == null || e.app == who) && (kind < 0 || e.state == kind) && (w.isEmpty() || e.text.lowercase().let { t -> w.all { it in t } }) } }
    private fun fill(list: LinearLayout, l: List<Entry>) {
        val h = hits(l); if (h.isEmpty()) { list.addView(note(if (l.isEmpty()) "Nothing here yet. It fills by itself while you type." else "Nothing found.")); return }
        for (e in h.take(most)) list.addView(one(e.text, e.app, e.at, listOf("not sent", "sent", "deleted")[e.state.coerceIn(0, 2)]) { drop(listOf(e)) }, kit.lp(-1, -2).apply { bottomMargin = kit.dp(8) })
        if (h.size > most) list.addView(kit.row(kit.button("Show more", null, false) { most += 100; list.removeAllViews(); fill(list, l) }))
    }
    private fun drafts(list: LinearLayout) { val m = app.memory; KeyboardService.now?.lookNow(); if (m.drafts.isEmpty()) list.addView(note("Nothing unsent.")); val l = m.drafts.sortedBy { !it.open }; for (d in l) { if (d === l.firstOrNull { !it.open }) list.addView(head("Sent or deleted. Gone within an hour")); list.addView(one(d.text, d.app, d.at, listOf("not sent", "also still in the app", "perhaps sent", "deleted", "sent")[d.how.coerceIn(0, 4)]) { m.dropDraft(d); app.again() }, kit.lp(-1, -2).apply { bottomMargin = kit.dp(8) }) } }

    /** Tapping a text opens it up, with what can be done with it right below. */
    private fun one(text: String, pkg: String, at: Long, state: String, gone: () -> Unit): View {
        val t = kit.text(text.trim(), 15.5, lines = 3); val more = LinearLayout(app).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE; setPadding(0, kit.dp(10), 0, 0) }
        val back = from.isNotEmpty(); more.addView(kit.wrap(listOfNotNull(if (back) kit.chip("Put into ${Panels.appName(app, from)}", true, "corner-down-left") { give(text) } else null, kit.chip("Copy", !back, "copy") { copy(text) }, kit.chip("Delete", false, "x") { gone() })))
        return kit.col(t, kit.text("${Panels.appName(app, pkg)}, ${Panels.ago(at)}, $state", 12.5, ink.soft).apply { setPadding(0, kit.dp(4), 0, 0) }, more).apply { setPadding(kit.dp(16), kit.dp(12), kit.dp(16), kit.dp(12)); background = kit.press(ink.card, 16, ink.line); tap("${text.take(60)}, $state") { val o = more.visibility == View.GONE; more.visibility = if (o) View.VISIBLE else View.GONE; t.maxLines = if (o) 60 else 3 } }
    }
    private fun give(t: String) { KeyboardService.now?.give = Triple(from, t, System.currentTimeMillis()); app.moveTaskToBack(true) }
    private fun copy(t: String) { val c = ClipData.newPlainText("", t); if (Build.VERSION.SDK_INT >= 33) c.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }; (app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(c); app.say("Copied") }
    private fun drop(x: List<Entry>) { val l = (all ?: return) - x.toSet(); all = l; history.keep(l); app.again() }
    private fun delete(l: List<Entry>) { val h = hits(l); val what = if (h.size == l.size) "everything" else "the ${h.size} shown" + (who?.let { " from ${Panels.appName(app, it)}" } ?: ""); app.sure("Delete $what? It can't be brought back.", "Delete") { if (h.size == l.size) { all = emptyList(); history.erase() } else { drop(h) }; who = null; kind = -1; q = ""; app.again() } }

    private fun load() { if (busy) return; busy = true; Thread { val r = try { history.read() } catch (_: Shut) { shut = true; null } catch (_: Lost) { lost = true; null } catch (_: Exception) { emptyList() }; app.runOnUiThread { busy = false; all = r; app.again(); if (shut && !asked) { asked = true; unlock() } } }.start() }
    private fun unlock() = app.prove("Open your history") { openedAt = android.os.SystemClock.elapsedRealtime(); shut = false; all = null; app.again() }

    private fun guide(): View {
        fun pick(v: String, icon: String, t: String, x: String) = kit.row(Icon(app, icon, ink.accent, 24), kit.col(kit.text(t, 17, bold = true), kit.text(x, 14, ink.soft), gap = 3).grow(), Icon(app, "chevron-right", ink.soft, 20), gap = 14).apply { setPadding(kit.dp(16), kit.dp(14), kit.dp(14), kit.dp(14)); background = kit.press(ink.high, 16, ink.line); tap("$t. $x") { choose(v) } }
        return box(kit.text("Never lose a word again", 21, bold = true), note("The keyboard can keep what you type, so you can find it later, search it and use it again. You decide how much."),
            pick("all", "history", "Everything", "Also what you sent or deleted. Search it any time."), pick("unsent", "file-pen-line", "Only unsent", "What you left or deleted before sending."), pick("none", "ban", "Nothing", "Not even drafts."),
            kit.text("How it is guarded", 15, bold = true).apply { setPadding(0, kit.dp(6), 0, 0) }, note("It stays on this phone, scrambled, and opens only with your finger or screen lock. Backups leave it out. Any app can have its own choice under Per app, and Save typing in the keyboard's menu pauses it at any moment."),
            kit.text("Never kept", 15, bold = true), note("Password boxes, private browsing, number boxes and terminals. In other boxes, card numbers, sign-in codes and generated passwords are cut out where their form gives them away. A password made of ordinary words, typed into an ordinary box, can't be told from a sentence. Pause for those."), gap = 11).apply { setPadding(kit.dp(18), kit.dp(18), kit.dp(18), kit.dp(18)) }
    }
    companion object { /** When the person last showed who they are. Even right after the phone was unlocked, this page asks once more. */ private var openedAt = -PhoneLock.OPEN_S * 1000L }
}
