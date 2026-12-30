package com.urujlabs.thumbolt.ui

import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.View
import com.urujlabs.thumbolt.core.*
import com.urujlabs.thumbolt.ime.*
import java.io.File

/** Brings a person's things over from this keyboard under its earlier name. They tick what comes, and nothing over there is changed. */
class MovePage(a: MainActivity, private val from: String) : Page(a) {
    override val title = "Bring everything over"
    /** The old name, as this phone shows it, so nobody has to guess which one is meant. */
    private val old = Fetch.called(app, from)
    private val fetch = Fetch(app.applicationContext, from); private val main = Handler(Looper.getMainLooper())
    private var has: Map<Load, Int>? = null; private var asked = false; private var busy = false; private var came: Map<Load, Boolean>? = null
    private val ticked = Load.entries.filter { !it.typed }.toMutableSet()

    override fun body(): View {
        val h = has
        if (!asked) { asked = true; Thread { val w = fetch.what(); main.post { has = w ?: emptyMap(); app.again() } }.start() }
        if (h == null) return col(note("Looking at what is there…"))
        if (h.isEmpty()) return col(box(kit.text("$old needs an update first", 18, bold = true), note("The $old on this phone is too old to hand anything over. Install its last version over it, open it once, and come back here. Nothing you have in it gets lost."), kit.wrap(listOf(kit.button("Get its last version", "download") { try { app.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(LAST))) } catch (_: Exception) { app.say("No browser on this phone") } }, kit.button("Try again", "rotate-ccw", false) { asked = false; has = null; app.again() })), gap = 10).pad())
        came?.let { return done(it) }
        fun row(l: Load): View {
            val n = h[l] ?: 0; val info = l.info + if (n == 0) ". Nothing there" else if (l == Load.DRAFTS || l == Load.COPIES) ". $n there" else ""
            lateinit var t: Toggle; t = Toggle(app, ink, l in ticked && n > 0) { if (it) ticked += l else ticked -= l }; t.contentDescription = l.title; t.isEnabled = n > 0
            return kit.row(kit.col(kit.text(l.title, 16), kit.text(info, 13, ink.soft), gap = 2).grow(), t, gap = 14).apply { setPadding(0, kit.dp(10), 0, kit.dp(10)); alpha = if (n > 0) 1f else 0.5f; if (n > 0) { isClickable = true; setOnClickListener { t.performClick() } } }
        }
        return col(note("Tick what should come along. It goes straight from $old to this app on your phone, and stays over there too."),
            box(*Load.entries.filter { !it.typed }.map { row(it) }.toTypedArray()), note("These take the place of what this keyboard has so far."),
            head("Your own texts"), box(*Load.entries.filter { it.typed }.map { row(it) }.toTypedArray()), note("Left out unless you tick them. They are added to what is here."),
            kit.row(kit.button(if (busy) "Bringing it over…" else "Bring it over", "download") { if (!busy) start() }))
    }
    private fun View.pad() = apply { setPadding(kit.dp(18), kit.dp(16), kit.dp(18), kit.dp(16)) }

    private fun start() {
        val l = Load.entries.filter { it in ticked && (has?.get(it) ?: 0) > 0 }; if (l.isEmpty()) { app.say("Nothing is ticked"); return }
        fun go(texts: Boolean) { busy = true; app.again(); Thread {
            val s = app.settings; val live = KeyboardService.now; val m = live?.memory ?: app.memory; val h = live?.history ?: History(File(app.noBackupFilesDir, "history"), PhoneLock(app))
            val r = l.associateWith { x -> (x != Load.HISTORY || texts && fetch.history() == "open") && fetch.bring(x, s, m, h) }
            main.post { if (live != null) live.arrived() else m.load(s.num("draftDays"), s.num("copyDays")); busy = false; came = r; app.restyle() }
        }.start() }
        if (Load.HISTORY !in l) { go(false); return }
        // Its history may be open right now. If not, the phone asks who is there, and one answer counts for both.
        busy = true; Thread { val now = fetch.history(); main.post { busy = false; if (now == "shut") app.prove("Bring your history over") { go(true) } else go(now == "open") } }.start()
    }
    private fun done(r: Map<Load, Boolean>): View = col(
        box(kit.text(if (r.values.all { it }) "Everything is here" else if (r.values.any { it }) "Most of it is here" else "Nothing came over", 19, bold = true),
            *r.map { (l, ok) -> kit.row(Icon(app, if (ok) "check" else "x", if (ok) ink.accent else ink.soft, 20), kit.text(l.title + if (ok) "" else ", not this time", 15).grow(), gap = 10) }.toTypedArray(), gap = 10).pad(),
        *(if (r.values.all { it }) emptyArray() else arrayOf<View>(kit.row(kit.button("Try again", "rotate-ccw") { came = null; asked = false; has = null; app.again() }))),
        *(if (app.status() < 2) arrayOf<View>(note("Next, let your phone use this keyboard. The two steps are on the first page."), kit.row(kit.button("To the first page", "keyboard") { app.go("home") })) else arrayOf<View>(note("$old isn't needed any more. Android's page for it has Uninstall."), kit.row(kit.button("Remove $old", "trash-2", false) { app.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$from"))) }))))
    private companion object { /** The last version under the earlier name. Its people need it once, to leave it. */ const val LAST = "https://github.com/gazzycodes/thumbolt/raw/apk/My-Keyboard.apk" }
}
