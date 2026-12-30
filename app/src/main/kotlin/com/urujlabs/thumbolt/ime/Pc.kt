package com.urujlabs.thumbolt.ime

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.urujlabs.thumbolt.core.Settings
import com.urujlabs.thumbolt.core.Trace
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * Hands new copies to LinkWand, the phone and PC app by the same maker, when it is on this phone. It takes them to the PC.
 * Sidekick, as it was called before, lets in only this keyboard's earlier name, so it isn't asked at all. The keyboard itself still has no way to any network. Everything here happens off to
 * the side, because the other app may be slow, gone or switched off, and typing must never feel that.
 */
object Pc {
    /** One app that takes copies to a PC, and what is known about it right now. */
    class Other(val name: String, val app: String, /** The marks of its real maker. Any app could take its name, none can take these. A store that signs it with a key of its own adds one more. */ val makers: List<String>) {
        val door = "$app.bridge"
        /** Is the real one on this phone? */ @Volatile var here = false; internal set
        /** Is a PC connected to it, and what is that called? Null while nobody knows. */ @Volatile var there: Boolean? = null; internal set
        @Volatile var pc = ""; internal set
        /** It has its own switch for this, and it is off. */ @Volatile var shut = false; internal set
        /** The PC was there, and the last copy still wasn't taken: sending is switched off or paused over there. */ @Volatile var held = false; internal set
        internal fun forget() { there = null; pc = ""; shut = false; held = false }
    }
    private const val MAKER = "40bc62ad508dbd8495f27aba9594cdb917d49e6d7f57c44d414e59a63a561e4e"
    /** With more than one here, the first is the only one asked. If it says no, the person may have switched it off there, so another one is never a way around it. */
    val apps = listOf(Other("LinkWand", "com.urujlabs.linkwand", listOf(MAKER)))
    /** Tests on a computer have no signatures to look at. */
    var signed: (Context, Other) -> Boolean = { c, o -> Build.VERSION.SDK_INT >= 28 && o.makers.any { c.packageManager.hasSigningCertificate(o.app, bytes(it), PackageManager.CERT_INPUT_SHA256) } }
    /** The one that copies go through. Looked up again for every copy, because it may have come or gone since. */
    val now: Other? get() = apps.firstOrNull { it.here }
    val here get() = now != null
    val there get() = now?.there
    val name get() = now?.pc ?: ""
    val shut get() = now?.shut == true
    val held get() = now?.held == true
    /** What the person knows it as, also when none is here. */
    val called get() = (now ?: apps[0]).name
    /** Told on the main thread when any of this changes. */
    var changed: (() -> Unit)? = null
    /** Told on the main thread when a copy has gone over. */
    var gone: ((String) -> Unit)? = null
    /** For tests: what was handed over and what came of it. */
    var asked = 0; private set
    var sent = 0; private set

    private val main = Handler(Looper.getMainLooper())
    // One thread, and none at all while nothing is copied.
    private val side = ThreadPoolExecutor(0, 1, 10, TimeUnit.SECONDS, LinkedBlockingQueue()) { r -> Thread(r, "pc").apply { isDaemon = true; priority = Thread.MIN_PRIORITY } }
    @Volatile private var newest = 0; private var lastText = ""; private var lastAt = -10_000L

    fun on(s: Settings) = here && s.on("toPc")
    /** Looks which of them is here. With [ask] also whether a PC is connected, which may wake them up. */
    fun look(c: Context, ask: Boolean = false) { val a = c.applicationContext ?: c; side.execute { val was = state(); find(a); if (ask) now?.let { o -> call(a, o, "there", null)?.let { hear(o, it) } }; if (state() != was) main.post { changed?.invoke() } } }
    private fun state() = apps.map { listOf(it.here, it.there, it.pc, it.shut, it.held) }
    private fun find(c: Context) {
        for (o in apps) { o.here = try { signed(c, o) && c.packageManager.resolveContentProvider(o.door, 0)?.packageName == o.app } catch (_: Exception) { false }; if (!o.here) o.forget() }
        Settings.away = if (here) emptySet() else setOf("toPc"); Settings.pcApp = called
    }
    private fun bytes(h: String) = ByteArray(h.length / 2) { h.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    private fun hear(o: Other, b: Bundle) { o.there = b.getBoolean("there"); o.pc = b.getString("name").orEmpty().trim().take(40) }

    /** Called on the main thread with a copy that may go. The same text twice in a moment is one copy that an app reported twice. */
    fun give(c: Context, text: String) {
        val now = SystemClock.uptimeMillis(); if (text == lastText && now - lastAt < 1200) return; lastText = text; lastAt = now
        val n = ++newest; val a = c.applicationContext ?: c
        // If the other app hangs, only the latest few wait for it.
        while (side.queue.size > 20) side.queue.poll()
        side.execute { pass(a, text, n, true) }
    }
    /** Something newer was copied that doesn't go. What came before is not tried a second time. */
    fun older() { newest++; lastText = "" }
    /** What was just copied must not go any more, for example because the switch was turned off. */
    fun drop() { newest++; side.queue.clear(); lastText = "" }
    private fun pass(c: Context, text: String, n: Int, again: Boolean) {
        val was = state(); find(c); val o = now; if (o != null) {
            asked++; val b = call(c, o, "copied", Bundle().apply { putString("text", text) }); val ok = b?.getBoolean("sent") == true
            Trace.note("pc", true) { "a copy, ${text.length} long, " + if (ok) "taken for the PC by ${o.name}" else if (o.shut) "${o.name} has it switched off" else "no PC took it through ${o.name}" }
            if (ok) { sent++; o.held = false; if (o.there != true || o.pc.isEmpty()) call(c, o, "there", null)?.let { hear(o, it) }; main.post { gone?.invoke(text) } }
            else if (!o.shut) {
                call(c, o, "there", null)?.let { hear(o, it) }; o.held = o.there == true
                // Wi-Fi drops for a moment now and then. One more try, unless something newer was copied meanwhile.
                if (again && !o.held) main.postDelayed({ if (n == newest) side.execute { if (n == newest) pass(c, text, n, false) } }, 3000)
            }
        }
        if (state() != was) main.post { changed?.invoke() }
    }
    /** Not the usual way to ask another app: with that, Android would take the keyboard down too if the other one ended in the middle, say during an update. */
    private fun call(c: Context, o: Other, what: String, b: Bundle?): Bundle? = try {
        val p = c.contentResolver.acquireUnstableContentProviderClient(Uri.parse("content://${o.door}")); if (p == null) null else try { p.call(what, null, b).also { o.shut = false } } finally { if (Build.VERSION.SDK_INT >= 24) p.close() }
    } catch (_: SecurityException) { o.shut = true; o.there = null; null } catch (_: Exception) { null }
    /** For tests. */
    fun settle() { side.submit { }.get() }
}
