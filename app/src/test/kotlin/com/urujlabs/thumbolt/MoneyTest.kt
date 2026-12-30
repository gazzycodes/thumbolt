package com.urujlabs.thumbolt

import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import com.urujlabs.thumbolt.core.*
import com.urujlabs.thumbolt.ime.*
import com.urujlabs.thumbolt.look.Looks
import com.urujlabs.thumbolt.ui.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.util.Currency
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/** Money symbols: visible without a long press, for every country, and anyone can put any of them anywhere. */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(manifest = Config.NONE, sdk = [35], qualifiers = "w393dp-h873dp-440dpi")
class MoneyTest {
    private fun clean(look: String = Looks.DEFAULT): Settings { val s = Shots.prepare(); s.restore("{\"app\":\"keyboard\",\"settings\":{}}"); s.set("toured", true); s.set("chosen", true); s.lookId = look; return s }
    private fun lay(v: View) { v.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)); v.layout(0, 0, 1080, v.measuredHeight) }
    private fun views(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { views(v.getChildAt(it)) } else emptyList()
    private fun click(root: View, say: (String) -> Boolean) { val v = views(root).firstOrNull { it.isClickable && it.contentDescription?.toString()?.let(say) == true }; assertNotNull("nothing like that to tap: " + views(root).mapNotNull { it.contentDescription }.take(90), v); v!!.performClick(); Shots.idle() }
    private fun row(s: Settings, l: Layer, r: Int) = BoardMaker.make(Langs.get("en"), l, BoardShape(1080f, 150f, money = s.money)).rows[r].filter { it.isChar }.map { it.text }

    @Test fun rupeeAndDollarSideBySide() {
        val s = clean(); Settings.moneyAtStart = Money.start("₹", "₹")
        assertEquals(listOf("@", "#", "₹", "$", "_", "&", "-", "+", "(", ")", "/"), row(s, Layer.SYMBOLS, 1)); assertEquals(listOf("£", "¥", "€", "¢"), row(s, Layer.SYMBOLS2, 1).take(4))
        val b = BoardMaker.make(Langs.get("en"), Layer.SYMBOLS, BoardShape(1080f, 150f, money = s.money)); assertFalse("₹" in b.find("₹")!!.alts || "$" in b.find("₹")!!.alts || "$" in b.find("$")!!.alts)
        // The other rows stand where they always stood, delete above all.
        val del = b.find(Act.BACKSPACE)!!; assertEquals(1080f * 0.85f, del.x, 1f); assertEquals(1080f * 0.15f, del.w, 1f); assertEquals(108f, b.find("1")!!.w, 0.5f)
        assertEquals("₹", BoardMaker.make(Langs.get("en"), Layer.LETTERS, BoardShape(1080f, 150f, money = s.money)).find("d")!!.hint)
    }
    @Test fun everyRegion() {
        clean(); val seen = HashMap<String, String>()
        for (c in Locale.getISOCountries()) { val code = try { Currency.getInstance(Locale("", c))?.currencyCode } catch (_: Exception) { null } ?: continue; val m = Money.start(Money.sign(code, "en")); seen[c] = m[0]
            assertEquals("$c $m", 6, m.toSet().size); assertTrue("$c $m", m.take(2).any { it == "$" }); assertTrue("$c $m", m.all { it.isNotBlank() && it.length <= Money.LONGEST })
            for (sh in listOf(BoardShape(1080f, 150f, money = m), BoardShape(2400f, 110f, split = 420f, money = m), BoardShape(1080f, 150f, sideLeft = 200f, money = m), BoardShape(1080f, 150f, extraRow = listOf("a", "b", "c"), money = m))) for (l in Layer.values()) { val b = BoardMaker.make(Langs.get("en"), l, sh); for (r in b.rows) { assertTrue("$c $l", r.first().x >= sh.sideLeft - 1 && r.last().x + r.last().w <= sh.width + 1); r.zipWithNext { p, q -> assertTrue("$c $l overlap", q.x >= p.x + p.w - 1) } }; for (k in b.keys) assertFalse("$c ${k.text} holds itself", k.text in k.alts) } }
        assertEquals(listOf("₹", "$", "€", "£", "¥", "₩", "₱", "R$", "₦", "zł", "$", "$"), listOf("IN", "US", "DE", "GB", "JP", "KR", "PH", "BR", "NG", "PL", "AU", "CA").map { seen[it] }); println("  " + seen.values.groupingBy { it }.eachCount().toList().sortedByDescending { it.second })
        assertEquals("د.إ", Money.sign("AED", "ar")); assertEquals("AED", Money.sign("AED", "en")); assertEquals("XPF", Money.sign("XPF", "fr")); assertEquals(listOf("$", "€"), Money.start("$").take(2)); assertEquals(listOf("$", "₹", "€"), Money.start("$", "₹").take(3))
    }
    @Test fun theRegionOnlyStartsIt() {
        val s = clean(); val l = Locale.getDefault(); val z = TimeZone.getDefault()
        try {
            Locale.setDefault(Locale("en", "US")); TimeZone.setDefault(TimeZone.getTimeZone("Asia/Bangkok")); KeyboardService.region(s); assertEquals(listOf("$", "฿"), s.money.take(2))
            // A trip does not move the keys.
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo")); KeyboardService.region(s); assertEquals(listOf("$", "฿"), s.money.take(2))
            s.money = listOf("₿", "zł", "₦", "₹", "kr", "$"); Locale.setDefault(Locale("de", "DE")); KeyboardService.region(s); assertEquals(listOf("₿", "zł", "₦", "₹", "kr", "$"), s.money)
            val b = s.backup(); s.moneyBack(); assertEquals("€", s.money[0]); assertTrue(s.restore(b)); assertEquals("₿", s.money[0])
            val w = Settings(Shots.app, "com.whatsapp"); w.money = Money.put(w.money, 0, "$"); assertEquals("$", w.money[0]); assertEquals("₿", s.money[0]); s.scope = "com.whatsapp"; assertEquals("$", s.money[0]); s.scope = null; w.moneyBack(); assertEquals("₿", w.money[0])
        } finally { Locale.setDefault(l); TimeZone.setDefault(z); s.moneyBack(); KeyboardService.region(s) }
    }
    @Test fun anySignAnywhere() {
        val r = java.util.Random(5); var m = Money.start("₹")
        repeat(3000) { val at = r.nextInt(6); val x = Money.ALL[r.nextInt(Money.ALL.size)].sign; val was = m; m = Money.put(m, at, x); assertEquals(x, m[at]); assertEquals(6, m.toSet().size); if (x in was) assertEquals(was.toSet(), m.toSet()); for (i in 0..5) { val h = Money.held(m, i); assertEquals(h.size, h.toSet().size); assertFalse(m[i] in h); assertEquals(Money.CHOOSE, h.last()); assertTrue(h.size in 2..8) } }
        assertEquals("USDT", Money.tidy(" US DT ")); assertEquals("ABCDE", Money.tidy("ABCDEFG")); assertEquals("", Money.tidy("  "))
        for ((q, x) in listOf("dollar" to "$", "usd" to "$", "rupee" to "₹", "Euro" to "€", "nigeria" to "₦", "₿" to "₿", "pln" to "zł", "swiss" to "CHF", "dubai" to "AED")) assertTrue(q, Money.find(q).any { it.sign == x }); assertTrue(Money.find("qqq").isEmpty())
        assertEquals(Money.ALL.size, Money.ALL.map { it.sign }.toSet().size)
    }
    @Test fun heldAndChosenOnTheKeys() {
        val s = clean(); Settings.moneyAtStart = Money.start("₹"); var asked = ""; val p = Preview(Shots.app, s, Memory(File(Shots.app.filesDir, "money")), { asked = it }) { _, _ -> }; lay(p); val d = p.deck
        fun hold(k: Key, to: String?) { val t = android.os.SystemClock.uptimeMillis(); d.pipe.down(0, k.cx, k.cy, t); ShadowLooper.idleMainLooper(420, TimeUnit.MILLISECONDS); val g = PopupGrid(k.alts, k.cx, d.board.width, d.board.unit); val i = if (to == null) 0 else k.alts.indexOf(to); Shots.shoot(p, 1080, 0, "money-held-${if (to == null) "first" else "gear"}"); if (to != null) { val x = g.left + (g.col(i) + 0.5f) * g.step; d.pipe.move(0, x, k.cy - g.row(i) * d.board.rowHeight, t + 430) ; Shots.shoot(p, 1080, 0, "money-held-gear") }; d.pipe.up(0, t + 500); Shots.idle() }
        d.pipe.goTo(Layer.SYMBOLS); hold(d.board.find("₹")!!, null); assertEquals("£", p.field.text.toString()); p.wipe()
        d.pipe.goTo(Layer.SYMBOLS); hold(d.board.find("₹")!!, Money.CHOOSE); assertEquals("money", asked); assertEquals("nothing is left behind by it", "", p.field.text.toString())
        asked = ""; d.pipe.goTo(Layer.NUMPAD); hold(d.board.find("#")!!, null); assertEquals("₹", p.field.text.toString()); p.wipe(); hold(d.board.find("D") ?: d.board.find("d")!!, null); assertEquals("₹", p.field.text.toString())
    }
    @Test fun pictures() {
        for (l in listOf(Looks.DEFAULT, "rice-paper", "hive")) { val s = clean(l); Settings.moneyAtStart = Money.start("₹"); val p = Preview(Shots.app, s, Memory(File(Shots.app.filesDir, "money"))) { _, _ -> }; lay(p)
            for (y in listOf(Layer.SYMBOLS, Layer.SYMBOLS2, Layer.NUMPAD, Layer.LETTERS)) { p.deck.pipe.goTo(y); Shots.shoot(p, 1080, 0, "money-$l-$y") }
            p.deck.open("money"); lay(p); Shots.shoot(p, 1080, 0, "money-$l-panel"); if (l == "rice-paper") continue
            click(p) { it.startsWith("Place 2") }; click(p) { it.startsWith("₦") }; lay(p); Shots.shoot(p, 1080, 0, "money-$l-panel2"); assertEquals(listOf("₹", "₦"), s.money.take(2)); p.deck.closePanel(); lay(p); p.deck.pipe.goTo(Layer.LETTERS); p.deck.pipe.goTo(Layer.SYMBOLS); Shots.shoot(p, 1080, 0, "money-$l-after")
            s.money = listOf("CHF", "USDT", "FCFA", "zł", "R$", "₿"); p.deck.readSettings(); lay(p); Shots.shoot(p, 1080, 0, "money-$l-long"); p.deck.pipe.goTo(Layer.LETTERS); Shots.shoot(p, 1080, 0, "money-$l-long-letters"); s.moneyBack() }
    }
    @Test fun thePage() {
        val s = clean(); Settings.moneyAtStart = Money.start("₹"); val a = Robolectric.buildActivity(MainActivity::class.java).setup().get(); val w = a.window.decorView
        fun shoot(n: String) { Shots.idle(); ShadowLooper.idleMainLooper(400, TimeUnit.MILLISECONDS); Shots.shoot(w, 1080, 2400, "page-$n") }
        a.open(SearchPage(a)); for (q in listOf("dollar", "currency", "rupee", "₹")) { views(w).filterIsInstance<EditText>().first().setText(q); shoot("money-search"); assertTrue(q, views(w).any { it.contentDescription?.startsWith("Money symbols") == true }) }
        a.back(true); a.go("board"); shoot("money-board"); click(w) { it.startsWith("Money symbols") }; shoot("money")
        click(w) { it.startsWith("$, ") }; assertEquals(listOf("$", "₹"), s.money.take(2)); shoot("money-2"); assertTrue("a way back shows", views(w).any { it.contentDescription == "Reset" })
        click(w) { it.startsWith("Place 4") }; views(w).filterIsInstance<EditText>().first().setText("thai"); click(w) { it.startsWith("฿") }; assertEquals("฿", s.money[3]); shoot("money-3"); click(w) { it == "Reset" }; assertEquals(listOf("₹", "$"), s.money.take(2))
        a.back(true); a.go("guide:money"); shoot("money-guide")
    }
}
