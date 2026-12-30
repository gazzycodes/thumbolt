package com.urujlabs.thumbolt

import android.view.View
import com.urujlabs.thumbolt.core.*
import com.urujlabs.thumbolt.ime.*
import com.urujlabs.thumbolt.look.Looks
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.concurrent.TimeUnit

/** Fixes, capitals, spaces and everything the strip offers about words, typed key by key. */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(manifest = Config.NONE, sdk = [35], qualifiers = "w393dp-h873dp-440dpi")
class WriterTest {
    private lateinit var settings: Settings; private lateinit var memory: Memory
    private fun board(look: String = Looks.DEFAULT, set: (Settings) -> Unit = {}): Preview {
        settings = Shots.prepare(); settings.restore("{\"app\":\"keyboard\",\"settings\":{}}"); settings.lookId = look; settings.set("toured", true); settings.languages = listOf("en"); set(settings)
        memory = Memory(File(Shots.app.filesDir, "w" + System.nanoTime())).also { it.load(7f, 3f) }; Files.words.load(settings.languages)
        return Preview(Shots.app, settings, memory, fixing = true) { _, _ -> }.also { lay(it) }
    }
    private fun lay(v: View) { v.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)); v.layout(0, 0, 1080, v.measuredHeight) }
    private var clock = 1000L
    private fun tap(p: Preview, k: Key, dx: Float = 0f) { clock += 150; p.deck.pipe.down(0, k.cx + dx * k.w, k.cy, clock); p.deck.pipe.up(0, clock + 40) }
    private fun type(p: Preview, s: String) { p.deck.clock = { clock }; for (c in s) when (c) {
        ' ' -> tap(p, p.deck.board.find(Act.SPACE)!!); '<' -> tap(p, p.deck.board.find(Act.BACKSPACE)!!)
        else -> { val k = p.deck.board.keys.firstOrNull { it.isChar && it.text.equals(c.toString(), true) }; if (k != null) tap(p, k) else p.deck.type(c.toString(), p.deck.board.keys.first { it.isChar }) } } }
    private fun check(want: String, typed: String, set: (Settings) -> Unit = {}) { val p = board(set = set); type(p, typed); assertEquals("typed: $typed", want, p.field.text.toString()) }

    @Test fun fixes() {
        check("This is the way ", "thid is teh wau "); check("I can't wait, thanks", "i cant wait, thanks"); check("We work, it helps", "we eork, it helps")
        check("We go because the ", "we go becuase fhe "); check("Kal milte hain fir yaar ", "kal milte hain fir yaar "); check("On thid ", "on thid ") { it.set("fix", "off") }
    }
    @Test fun undo() {
        val p = board(); type(p, "on thid "); assertEquals("On this ", p.field.text.toString()); assertTrue(p.deck.strip.shown.toString(), "Put back thid" in p.deck.strip.shown)
        type(p, "<"); assertEquals("On thid ", p.field.text.toString()); type(p, "thid "); assertEquals("On thid thid ", p.field.text.toString()); assertTrue("thid" in memory.never)
        type(p, "eork <"); assertEquals("On thid thid eork ", p.field.text.toString()); type(p, "<<"); assertEquals("On thid thid eor", p.field.text.toString()); assertFalse("a word deleted after all is not protected", "eork" in memory.never)
    }
    @Test fun signs() {
        check("Hello, how are you", "hello,how are you"); check("Hello, you", "hello ,you"); check("Hi! How", "hi!how"); check("Ok. Then", "ok  then"); check("See 1,000 or 2.5", "see 1,000 or 2.5")
        check("On Monday I rest", "on monday i rest"); check("Go to example.com now", "go to example.com now"); check("Wait... what", "wait... what"); check("Wait… what", "wait... what") { it.set("dots", true) }
        check("“This” isn’t it ", "\"this\" isn't it ") { it.set("curly", true) }; check("So (this) works", "so (this) works") { it.set("pairs", true) }; check("One — two", "one -- two") { it.set("dash", true) }
        check("hello,how monday i am", "hello,how monday i am") { for (k in listOf("autoCaps", "capWords", "spaceAfter", "spaceBefore", "twoCaps")) it.set(k, false) }
        val p = board(); type(p, "hello ,<"); assertEquals("Hello ,", p.field.text.toString())
        check("I may march to turkey in may ", "i may march to turkey in may ")
    }
    @Test fun tidied() {
        val f = Fixer(Files.also { board() }.words); fun t(a: String) = Tidy.apply(a, Tidy.all(a, f, TidyRules()))
        assertEquals("The plan is ready, I will definitely receive it", t("teh plan is ready ,i will definately recieve it")); assertEquals("Ok! Then: 10,000 or 3.5, yes", t("ok! then: 10,000 or 3.5, yes")); assertEquals("Wait ... what", t("wait ... what")); assertEquals("A, b", t("a , b").replace("A, B", "A, b"))
        assertEquals("Mail me@exmaple.com or #teh #tag :) ;)", t("mail me@exmaple.com or #teh #tag :) ;)")); assertEquals("First line\nSecond line", t("first line\nsecond line"))
    }
    @Test fun missedSpaces() {
        check("Yeah and also make the spacing between words auto correction better ", "yeah and alsomake the spacing between wordsauto correctionbetter "); check("Yeah and alsomake it ", "yeah and alsomake it ") { it.set("gapFix", "off") }
        check("Is it is in this ", "is itis inthis "); check("I was at the river, then we left", "i was atthe river, thenwe left"); check("Kal milte hain fir yaar ", "kal milte hain fir yaar "); check("Go to alsomake.com and @alsomake now", "go to alsomake.com and @alsomake now")
        check("I also make. Then", "i alsomake. then"); check("Alsomake it ", "alsomake it ") { it.set("fix", "off") }; check("Also make teh ", "alsomake teh ") { it.set("fix", "off"); it.set("gapFix", "normal") }
        for (x in listOf("without", "together", "everyone", "maybe", "sometimes", "weekend", "football", "whatsapp", "instagram", "meenakshi", "abhishek", "bengaluru", "photosynthesis", "counterintuitive", "talkin", "shoulda", "icloud", "backend")) { val p = board(); type(p, "so $x "); assertFalse("$x became ${p.field.text}", ' ' in p.field.text.toString().drop(3).trim()) }
        val p = board(); type(p, "you can alsomake "); assertTrue("${p.deck.strip.shown}", "Put back alsomake" in p.deck.strip.shown); assertEquals(setOf("also", "make"), setOf("also", "make").filter { it in memory.own }.toSet()); type(p, "<"); assertEquals("You can alsomake ", p.field.text.toString()); type(p, "alsomake "); assertEquals("it learned that", "You can alsomake alsomake ", p.field.text.toString())
        // The full stop hit on its edge beside the space bar, and both thumbs on the bar at once.
        fun dot(at: Float, a: String, b: String): String { val q = board(); type(q, a); tap(q, q.deck.board.keys.first { it.text == "." }, at); type(q, b); return q.field.text.toString() }
        assertEquals("Is there like separate ", dot(-0.4f, "is there like", "separate ")); assertEquals("Is there like.separate ", dot(0f, "is there like", "separate ")); assertEquals("Go to like.com ", dot(-0.4f, "go to like", "com "))
        val r = board(); type(r, "is there like"); val sp = r.deck.board.find(Act.SPACE)!!; tap(r, sp); clock -= 110; tap(r, sp, 0.2f); type(r, "separate"); assertEquals("Is there like separate", r.field.text.toString())
        val f = Fixer(Files.also { board() }.words); assertEquals("You can also make it, then we go", Tidy.apply("you can alsomake it, thenwe go", Tidy.all("you can alsomake it, thenwe go", f, TidyRules(split = true))))
    }
    private fun put(p: Preview, t: String) { val e = p.field.text as android.text.Editable; e.replace(0, e.length, t); android.text.Selection.setSelection(e, t.length); p.deck.editor.moved(t.length, t.length) }
    /** The wand has one place. It lights up when there is something, and never tells of a text that is gone. */
    @Test fun wand() {
        val p = board { it.set("fix", "off"); it.set("gapFix", "off"); it.set("autoCaps", false) }; idle(900); assertTrue(p.deck.strip.fixes); assertFalse("Fix it all" in p.deck.strip.shown); Shots.shoot(p, 1080, 0, "wand-quiet")
        type(p, "teh plan is alsomake "); idle(600); assertEquals(2, p.deck.writer.found); Shots.shoot(p, 1080, 0, "wand-lit"); put(p, ""); p.deck.editor.refresh(); p.deck.cursorMoved(); assertEquals("sent: quiet at once", 0, p.deck.writer.found); assertFalse("Fix it all" in p.deck.strip.shown)
        type(p, "teh "); idle(600); assertEquals(1, p.deck.writer.found); type(p, "<<<<"); assertEquals("all deleted", 0, p.deck.writer.found); put(p, "teh old one"); p.deck.editor.refresh(); p.deck.cursorMoved(); idle(600); assertEquals("another text put there by the app", 1, p.deck.writer.found)
        val at = p.deck.strip.placeOf("Fix it all")!!; val t = android.os.SystemClock.uptimeMillis(); for (a in listOf(0, 1)) p.deck.strip.onTouchEvent(android.view.MotionEvent.obtain(t, t + a * 60, a, at.first, at.second, 0)); assertEquals("the old one", p.field.text.toString()); Shots.shoot(p, 1080, 0, "wand-done")
        val q = board { it.setRow("kind:ANY", listOf("!undo")) }; idle(500); assertFalse("taken out of the row, it stays away", q.deck.strip.fixes)
    }
    private fun idle(ms: Long) { Writer.settle(); org.robolectric.shadows.ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS); Writer.settle(); org.robolectric.shadows.ShadowLooper.idleMainLooper(5, TimeUnit.MILLISECONDS) }
    @Test fun offersForMore() {
        val p = board(); type(p, "howareyou"); idle(200); println("  ${p.deck.strip.shown}"); p.deck.strip.itemAt("Word How are you")!!.run(); assertEquals("How are you ", p.field.text.toString())
        val q = board { it.set("gapFix", "off") }; type(q, "see youtomorrow "); idle(200); assertEquals("nothing changes by itself with it off", "See youtomorrow ", q.field.text.toString()); q.deck.strip.itemAt("Word you tomorrow")!!.run(); assertEquals("See you tomorrow ", q.field.text.toString())
        type(q, "<"); assertEquals("delete takes it back", "See youtomorrow ", q.field.text.toString())
        val r = board(); type(r, "a solid 100"); idle(200); r.deck.strip.itemAt("Emoji 💯")!!.run(); assertEquals("A solid 💯", r.field.text.toString())
        val t = board(); type(t, "that is 12*45="); idle(200); t.deck.strip.itemAt("Word 540")!!.run(); assertEquals("That is 12*45=540", t.field.text.toString())
        val u = board { it.set("emojiIdeas", false) }; type(u, "a solid 100"); idle(200); assertNull(u.deck.strip.itemAt("Emoji 💯")); val v = board { it.set("numberIdeas", false) }; type(v, "12*45="); idle(200); assertNull(v.deck.strip.itemAt("Word 540"))
        val w = board(); type(w, "t"); idle(200); println("  one letter: ${w.deck.strip.shown.take(5)}"); assertEquals("words", w.deck.strip.barKind)
    }
    @Test fun fixItAllCounts() {
        val p = board { it.setRow("kind:ANY", listOf("!fixAll", "!undo")); it.set("fix", "off"); it.set("autoCaps", false) }; type(p, "all is well. "); idle(900); assertFalse("nothing to fix, nothing to show ${p.deck.strip.shown}", "Fix it all" in p.deck.strip.shown && p.deck.writer.found == 0)
        type(p, "teh plan is ready ,yes. "); assertFalse("not while typing", "Fix it all" in p.deck.strip.shown && p.deck.writer.found > 2); idle(900); val n = p.deck.writer.found; println("  ${p.field.text} -> $n ${p.deck.strip.shown}"); assertEquals(1, n); Shots.shoot(p, 1080, 0, "strip-fix-count")
        p.deck.strip.itemAt("Fix it all")!!.run(); println("  ${p.field.text}"); assertEquals("all is well. the plan is ready, yes. ", p.field.text.toString()); p.deck.writer.clear(); idle(900); assertFalse("done: ${p.deck.strip.shown} ${p.deck.writer.found}", "Fix it all" in p.deck.strip.shown)
    }
    @Test fun rules() { check("On my way now", "omw now") { it.always = mapOf("omw" to "on my way") }; check("On my way now", "omw now") { it.always = mapOf("omw" to "on my way"); it.set("fix", "off") } }
    @Test fun suggestions() {
        val p = board(); type(p, "i want to tomo"); org.robolectric.shadows.ShadowLooper.idleMainLooper(200, TimeUnit.MILLISECONDS); println("  offers: ${p.deck.strip.shown}"); Shots.shoot(p, 1080, 0, "strip-words")
        p.deck.strip.itemAt("Word tomorrow")!!.run(); assertEquals("I want to tomorrow ", p.field.text.toString()); type(p, ","); assertEquals("I want to tomorrow, ", p.field.text.toString()); type(p, " maybe"); assertEquals("I want to tomorrow, maybe", p.field.text.toString())
        val z = board(); type(z, "thats"); org.robolectric.shadows.ShadowLooper.idleMainLooper(200, TimeUnit.MILLISECONDS); assertNotNull(z.deck.strip.shown.toString(), z.deck.strip.itemAt("Word That's"))
        val q = board(); type(q, "see you thid "); Shots.shoot(q, 1080, 0, "strip-fix")
    }
    @Test fun wholeMessage() {
        val p = board { it.set("fix", "off"); it.set("autoCaps", false); it.set("capWords", false); it.set("doubleSpace", false) }; val t = "teh meeting is on monday ,i will definately be their.see https://exmaple.com/teh or ask @teh kal milte hain  ok"; type(p, t); val typed = p.field.text.toString(); settings.set("autoCaps", true); settings.set("capWords", true); p.deck.readSettings()
        val a = android.os.SystemClock.elapsedRealtimeNanos(); p.deck.run("!fixAll"); println("  all: ${p.field.text}  ${p.deck.strip.shown}"); Shots.shoot(p, 1080, 0, "strip-all")
        assertEquals("The meeting is on Monday, I will definitely be their.see https://exmaple.com/teh or ask @teh kal milte hain ok", p.field.text.toString())
        p.deck.run("!fixAll"); assertEquals(typed, p.field.text.toString())
        p.deck.run("!fixAll"); p.deck.strip.itemAt("Put back definately")!!.run(); assertTrue(p.field.text.toString(), "definately" in p.field.text && "The meeting" in p.field.text); p.deck.strip.itemAt("Put all back")!!.run(); assertEquals(typed, p.field.text.toString())
    }
    /** Every part of Fix it all can be left out or added on its own, and starts out like the switches for typing. */
    @Test fun wholeByChoice() {
        val t = "teh  plan is redy,we say \"go\" on monday --  dont wait... i am THere"
        fun run(set: (Settings) -> Unit): String { val p = board(); set(p.deck.settings); p.deck.readSettings(); p.deck.editor.type(t); p.deck.writer.fixAll(); return p.field.text.toString() }
        assertEquals("The plan is ready, we say \"go\" on Monday -- don't wait... I am There", run {}); assertEquals("The plan is ready, we say “go” on Monday — don’t wait… I am There", run { it.set("curly", true); it.set("dots", true); it.set("dash", true) })
        assertEquals("a choice of its own beats the one for typing", "The plan is ready, we say \"go\" on Monday -- don't wait... I am There.", run { it.set("curly", true); it.set("allQuotes", false); it.set("allStop", true) })
        assertEquals("teh  plan is redy,we say \"go\" on monday --  dont wait... i am THere", run { it.set("allSpell", "off"); for (k in listOf("allCaps", "allNames", "allTwo", "allAfter", "allBefore", "allGaps")) it.set(k, false) })
        for (keep in listOf("ls --all -la", "see https://a.b/c--d...e \"x\"")) { val p = board(); for (k in listOf("allQuotes", "allDash", "allDots")) p.deck.settings.set(k, true); p.deck.settings.set("allCaps", false); p.deck.editor.type(keep); p.deck.writer.fixAll(); assertTrue(p.field.text.toString(), keep.substringBefore(" \"") in p.field.text.toString()) }
    }
    /** The cards of the guide that act something out do what their words say. */
    @Test fun guideCardsShowIt() {
        for ((id, want) in listOf("fixall" to "The plan is also make sure it works", "spaces" to "You can alsomake ")) {
            board { it.set("fix", "gentle") }; val c = Guide.card(id); val seen = LinkedHashSet<String>(); val d = Demo(Shots.app, settings, memory, c.steps!!, c.start, 0.8f, c.fixing) { t, _ -> seen += t.toString() }; d.measure(android.view.View.MeasureSpec.makeMeasureSpec(900, android.view.View.MeasureSpec.EXACTLY), 0); d.layout(0, 0, 900, d.measuredHeight); d.play(1)
            repeat(160) { idle(100) }; println("  $id: ${seen.toList().takeLast(6)}"); assertTrue("$seen", want in seen)
        }
    }
    @Test fun draftsKnowWhatHappened() {
        var now = 1000L; val m = Memory(java.io.File(Shots.app.filesDir, "kd").apply { deleteRecursively() }) { now }; m.load(7f, 3f); m.keepDraft("chat", "1", "see you at the lake"); assertEquals("see you at the lake", m.draftFor("chat", "1")?.text)
        m.asked(m.drafts[0]); assertNull("not offered twice", m.draftFor("chat", "1")); assertEquals("still in the list", 1, m.drafts.size); m.keepDraft("chat", "1", "see you at the lake"); assertNull("nor when the same text is left again", m.draftFor("chat", "1")); m.keepDraft("chat", "1", "see you at the lake at nine"); assertNotNull("a longer one is new", m.draftFor("chat", "1")); assertEquals(1, m.drafts.size)
        m.vanished("chat", "1"); assertNull(m.draftFor("chat", "1")); assertEquals(1, m.drafts.size); m.ended(m.drafts[0].id, "chat", "1", "see you at the lake at nine", Memory.SENT); assertTrue("sent is no draft", m.drafts.none { it.open }); now += Memory.HOUR; m.tidy(7f, 3f); assertEquals("and gone after an hour", 0, m.drafts.size)
        m.keepDraft("own", "2", "half a thought"); assertTrue(m.settled("own", "2", "half a thought ") > 0); assertEquals(1, m.drafts[0].how); m.keepDraft("own", "2", "something else"); assertNull("an app that keeps text itself is never offered any", m.draftFor("own", "2")); m.flush()
        val n = Memory(java.io.File(Shots.app.filesDir, "kd")) { now }; n.load(7f, 3f); assertEquals(2, n.drafts.size); assertEquals(1, n.drafts[1].how); assertNull(n.draftFor("own", "2"))
    }
    @Test fun tapped() {
        val p = board(); type(p, "on thid day "); assertEquals("On this day ", p.field.text.toString()); android.text.Selection.setSelection(p.field.text, 5); p.deck.editor.moved(5, 5); p.deck.editor.refresh(); p.deck.cursorMoved(); println("  tapped: ${p.deck.strip.shown}"); Shots.shoot(p, 1080, 0, "strip-tap")
        p.deck.strip.itemAt("Put back thid")!!.run(); assertEquals("On thid day ", p.field.text.toString()); assertTrue("thid" in memory.never)
    }
    @Test fun perApp() {
        board(); settings.scope = "a.b"; settings.keepFor("a.b", "fix", "full"); assertEquals("full", settings.pick("fix")); settings.scope = "c.d"; assertEquals("gentle", settings.pick("fix"))
        val own = Settings(Shots.app, "a.b"); own.set("height", 1.2f); own.lookId = "lava"; settings.scope = "a.b"; assertEquals(1.2f, settings.num("height"), 0f); assertEquals("lava", settings.lookId); settings.set("fix", "off"); settings.scope = null; assertEquals("gentle", settings.pick("fix")); assertEquals(1f, settings.num("height"), 0f)
        settings.scope = "a.b"; assertEquals("off", settings.pick("fix")); settings.set("sound", true); settings.scope = "c.d"; assertTrue("what the app has no answer for changes everywhere", settings.on("sound")); settings.followAll("a.b"); settings.scope = "a.b"; assertEquals("gentle", settings.pick("fix"))
    }
    @Test fun nextAndEmoji() {
        val p = board(); EmojiIdeas.settle(); fun rest() = org.robolectric.shadows.ShadowLooper.idleMainLooper(200, TimeUnit.MILLISECONDS)
        type(p, "want pizza"); rest(); println("  pizza: ${p.deck.strip.shown}"); Shots.shoot(p, 1080, 0, "strip-emoji"); p.deck.strip.itemAt("Emoji 🍕")!!.run(); assertEquals("Want 🍕", p.field.text.toString())
        val q = board(); repeat(3) { type(q, "kal milte hain "); q.deck.run("^🙌"); type(q, " ") }; type(q, "kal "); rest(); println("  after kal: ${q.deck.strip.shown.take(4)}"); assertNotNull(q.deck.strip.itemAt("Word milte")); Shots.shoot(q, 1080, 0, "strip-next"); q.deck.strip.itemAt("Word milte")!!.run(); rest(); q.deck.strip.itemAt("Word hain")!!.run(); rest(); assertTrue(q.deck.strip.shown.toString(), "Emoji 🙌" in q.deck.strip.shown)
        for (off in listOf("suggest", "nextWord", "emojiIdeas")) settings.set(off, false); q.deck.readSettings(); type(q, "piz"); rest(); assertFalse(q.deck.strip.shown.any { it.startsWith("Word") }); assertEquals("", q.deck.strip.barKind.takeIf { q.deck.strip.bar.isNotEmpty() } ?: "")
    }
    /** Everything that can hold the strip, while words are being typed under it. */
    @Test fun stripInEveryState() {
        fun rest() = org.robolectric.shadows.ShadowLooper.idleMainLooper(200, TimeUnit.MILLISECONDS)
        for (look in listOf("off", "gentle", "full")) for (state in listOf("voice", "panel", "search", "copy", "shortcut", "tiny")) {
            val p = board { it.set("fix", look); it.shortcuts = listOf(Shortcut("addr", "221B Baker Street", false)); if (state == "tiny") { it.set("strip", false) } }
            when (state) { "voice" -> p.deck.strip.voice = Strip.Voice("Listening", "", 0f); "panel" -> p.deck.open("home"); "search" -> EmojiSearch.open(p.deck); "copy" -> p.deck.strip.fresh = "copied text" }
            for (w in listOf("tomo", " thid ", "pizza ", "addr", "<<<<", "kal milte ")) { type(p, w); rest(); Shots.idle(); lay(p); p.draw(android.graphics.Canvas(android.graphics.Bitmap.createBitmap(1080, p.height, android.graphics.Bitmap.Config.ARGB_8888))) }
            when (state) { "voice" -> { p.deck.strip.level(0.8f); p.deck.strip.hush(); type(p, "more"); rest() }; "panel" -> { p.deck.closePanel(); type(p, "more"); rest() } }
        }
    }
    @Test fun wave() {
        val p = board(); val a = org.robolectric.Robolectric.buildActivity(android.app.Activity::class.java).setup().get(); a.setContentView(p); Shots.idle(); val t = p.deck.strip; fun pass(ms: Long) = org.robolectric.shadows.ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS)
        t.fresh(); t.voice = Strip.Voice("Listening", "", 0f); repeat(25) { t.level(0.9f); pass(45) }; assertTrue(t.loud > 0.6f); pass(1200); println("  half way: ${t.loud}"); pass(2400); assertEquals(0f, t.loud, 0.001f)
        repeat(12) { t.level(0.9f); pass(45) }; t.hush(); pass(1500); t.fresh(); assertEquals(0f, t.loud, 0f)
    }
    @Test fun demo() { val p = board(); type(p, "on my wau "); assertEquals("On my way ", p.field.text.toString()); type(p, "<"); assertEquals("On my wau ", p.field.text.toString()) }
    @Test fun speech() {
        val f = Fixer(Files.also { board() }.words); val o = { w: String -> !f.isI(w) && f.ordinary(w) }; fun j(s: String, b: String, a: String = "") = com.urujlabs.thumbolt.voice.Speech.join(s, b, a, false, o)
        assertEquals(" customise everything", j("Customise everything", "we would be")); assertEquals("customise", j("Customise", "we would be ")); assertEquals(" Monday works", j("Monday works", "I think")); assertEquals(" I think so", j("I think so", "and")); assertEquals(" Shivangi called", j("Shivangi called", "then"))
        assertEquals(" The end", j("The end", "It is done.")); assertEquals(", and more", j(", and more", "this")); assertEquals("one ", j("One", "and ", "two")); assertEquals(" NASA", j("NASA", "at"))
    }
}
