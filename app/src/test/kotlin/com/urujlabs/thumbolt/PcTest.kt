package com.urujlabs.thumbolt

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.ProviderInfo
import android.net.Uri
import android.os.Bundle
import com.urujlabs.thumbolt.core.*
import com.urujlabs.thumbolt.ime.Guide
import com.urujlabs.thumbolt.ime.Pc
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

/** Copies on their way to the PC: which may go, to whom, and what happens when the other side is slow, shut, gone or false. */
@RunWith(RobolectricTestRunner::class) @Config(manifest = Config.NONE, sdk = [35])
class PcTest {
    /** Stands in for Sidekick, LinkWand's earlier version, which lets this keyboard in no more. */
    class Kick : Side()
    /** Stands in for LinkWand. */
    open class Side : ContentProvider() {
        override fun onCreate() = true
        override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
            if (this is Kick) { kicks++; throw SecurityException("not this one") }; calls++; if (mode == "shut") throw SecurityException("not for this app"); if (mode == "breaks") throw IllegalStateException("broken"); if (mode == "slow") Thread.sleep(120)
            return Bundle().apply { if (method == "copied") { val t = extras!!.getString("text")!!; val ok = mode != "alone" && mode != "held"; if (ok) got += t; putBoolean("sent", ok) } else { putBoolean("there", mode != "alone"); putString("name", if (mode != "alone") "Desk" else null) } }
        }
        override fun query(u: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?) = null; override fun getType(u: Uri): String? = null; override fun insert(u: Uri, v: ContentValues?): Uri? = null; override fun delete(u: Uri, s: String?, a: Array<String>?) = 0; override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<String>?) = 0
        companion object { var mode = ""; val got = java.util.Collections.synchronizedList(ArrayList<String>()); var calls = 0; var kicks = 0 }
    }
    private val c: Context get() = Shots.app
    private val wand = Pc.apps.single(); private val old = Pc.Other("Sidekick", "com.uruj.sidekick", wand.makers); private val real = HashSet<String>()
    private fun install(sign: String, owner: String? = null, o: Pc.Other = wand) {
        val pi = PackageInfo().apply { packageName = o.app; applicationInfo = android.content.pm.ApplicationInfo().also { it.packageName = o.app } }; val k = if (o === old) Kick::class.java else Side::class.java
        shadowOf(c.packageManager).installPackage(pi); val p = ProviderInfo().apply { authority = o.app + ".bridge"; packageName = owner ?: o.app; name = k.simpleName; applicationInfo = pi.applicationInfo }
        shadowOf(c.packageManager).addOrUpdateProvider(p); Robolectric.buildContentProvider(k).create(p)
        if (sign == "real") real += o.app; Pc.signed = { _, x -> x.app in real }
    }
    private fun give(t: String) { Pc.give(c, t); Pc.settle(); ShadowLooper.idleMainLooper() }
    private fun later(ms: Long) { ShadowLooper.idleMainLooper(ms, java.util.concurrent.TimeUnit.MILLISECONDS); Pc.settle(); ShadowLooper.idleMainLooper() }
    @Before fun clean() { Pc.drop(); Side.mode = ""; Side.got.clear(); Side.calls = 0; Side.kicks = 0; Pc.signed = { _, _ -> false }; Pc.look(c); Pc.settle(); ShadowSystemClock.advanceBy(Duration.ofSeconds(5)) }
    @After fun back() { Pc.drop(); Pc.signed = first }
    private val first = Pc.signed

    @Test fun whatMayGo() {
        fun w(t: String?, label: String? = null, hidden: Boolean = false, secret: Boolean = false, raw: Boolean = false) = Passing.way(t, label, hidden, secret, raw)
        for (t in listOf("hello there", "Haan bhai kal milte hain 5 baje", "https://example.org/a?b=c", "call me at 98765 43210", "नमस्ते 😂", "line one\nline two")) assertEquals(t, Passing.Way.GO, w(t))
        for (t in listOf("482193", "4111 1111 1111 1111", "the password is hunter22", "your OTP is 482193", "Tr0ub4dor&3", "sk-abcdef1234567890abcd")) assertEquals(t, Passing.Way.ASK, w(t))
        assertEquals("from a terminal or number box", Passing.Way.ASK, w("ls -la", raw = true)); assertEquals("came from the PC", Passing.Way.STAY, w("hello", "Sidekick")); assertEquals("and from there under its new name", Passing.Way.STAY, w("hello", "LinkWand")); assertEquals("marked secret", Passing.Way.STAY, w("hello", hidden = true)); assertEquals("private box", Passing.Way.STAY, w("hello", secret = true))
        assertEquals("a secret one is never even asked about", Passing.Way.STAY, w("482193", hidden = true)); for (t in listOf(null, "", "  \n")) assertEquals(Passing.Way.STAY, w(t)); assertEquals("too long to hand over", Passing.Way.STAY, w("a b".repeat(80_000)))
    }
    @Test fun goesOverOnce() {
        install("real"); give("first"); assertEquals(listOf("first"), Side.got.toList()); assertTrue(Pc.here); assertEquals(true, Pc.there); assertEquals("Desk", Pc.name)
        give("first"); assertEquals("reported twice, sent once", 1, Side.got.size); ShadowSystemClock.advanceBy(Duration.ofSeconds(2)); give("first"); assertEquals("copied again on purpose", 2, Side.got.size)
        for (i in 1..15) Pc.give(c, "quick $i"); Pc.settle(); assertEquals("in order, none lost", (1..15).map { "quick $it" }, Side.got.drop(2)); assertTrue("toPc" !in Settings.away)
    }
    @Test fun nobodyThere() { Pc.signed = first; Pc.look(c); Pc.settle(); assertFalse(Pc.here); assertTrue("its switch is not shown", "toPc" in Settings.away); give("alone"); later(4000); assertEquals(0, Side.calls) }
    @Test fun aFalseOneGetsNothing() { install("someone else"); give("for the PC"); later(4000); assertFalse(Pc.here); assertEquals(0, Side.calls) }
    @Test fun aFalseDoorGetsNothing() { install("real", "com.other.app"); give("for the PC"); later(4000); assertFalse(Pc.here); assertEquals(0, Side.calls) }
    @Test fun switchedOffOverThere() { install("real"); Side.mode = "shut"; give("hello"); later(4000); assertTrue(Pc.shut); assertEquals("asked once, not again and again", 1, Side.calls); Side.mode = ""; ShadowSystemClock.advanceBy(Duration.ofSeconds(2)); give("hello"); assertFalse(Pc.shut); assertEquals(listOf("hello"), Side.got.toList()) }
    @Test fun oneMoreTry() {
        install("real"); Side.mode = "alone"; give("hello"); assertEquals(false, Pc.there); assertEquals(0, Side.got.size); Side.mode = ""; later(3100); assertEquals("the PC came back", listOf("hello"), Side.got.toList())
        Side.mode = "alone"; give("old"); give("new"); Side.mode = ""; later(3100); assertEquals("only the newest is tried again", listOf("hello", "new"), Side.got.toList())
        Side.mode = "alone"; give("changed my mind"); Pc.drop(); Side.mode = ""; later(3100); assertEquals(2, Side.got.size); Side.mode = "alone"; val n = Side.calls; give("nobody"); later(3100); later(9000); assertTrue("${Side.calls - n} calls", Side.calls - n <= 4)
    }
    @Test fun heldBackOverThere() { install("real"); Side.mode = "held"; give("hello"); later(4000); assertTrue(Pc.held); assertEquals("no second try", 2, Side.calls); Side.mode = ""; ShadowSystemClock.advanceBy(Duration.ofSeconds(2)); give("hello"); assertFalse(Pc.held); assertEquals(listOf("hello"), Side.got.toList()) }
    @Test fun breakingOverThereDoesNotMatter() { install("real"); Side.mode = "breaks"; give("hello"); later(3100); assertTrue(Pc.here); assertEquals(0, Side.got.size) }
    @Test fun slowOverThereIsNotFeltHere() { install("real"); Side.mode = "slow"; val t = System.nanoTime(); for (i in 1..60) Pc.give(c, "n $i"); val ms = (System.nanoTime() - t) / 1e6; assertTrue("$ms ms", ms < 60); Pc.settle(); assertEquals("n 60", Side.got.last()); assertTrue("${Side.got.size}", Side.got.size <= 23) }

    @Test fun itsEarlierVersionIsLeftAlone() {
        install("real", o = old); give("hello"); later(4000); assertEquals(0, Side.kicks); assertFalse(Pc.here); assertTrue("no switch that could not work", "toPc" in Settings.away)
        install("real"); give("one"); give("two"); assertEquals(listOf("one", "two"), Side.got.toList()); for (m in listOf("shut", "held", "alone", "breaks")) { Side.mode = m; ShadowSystemClock.advanceBy(Duration.ofSeconds(2)); give("no $m"); later(4000); assertEquals(m, 0, Side.kicks) }
        real -= wand.app; Side.mode = ""; give("three"); assertEquals("it is gone again, or was never real", 2, Side.got.size); assertEquals(0, Side.kicks)
    }
    @Test fun wordsNameIt() { assertEquals("LinkWand", Pc.called); assertTrue("LinkWand takes them" in Settings.SPEC["toPc"]!!.info); install("real"); Pc.look(c); Pc.settle(); val w = Settings.SPEC["toPc"]!!.info + Guide.TOPICS.flatMap { it.second }.filter { it.id == "pc" }.joinToString { it.text }; assertTrue(w, "LinkWand takes them" in w && "With LinkWand" in w && "Sidekick" !in w && "{" !in w); assertEquals("LinkWand", Pc.called) }
}
