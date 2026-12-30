package com.urujlabs.thumbolt

import com.urujlabs.thumbolt.core.*
import com.urujlabs.thumbolt.voice.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.util.PriorityQueue
import java.util.Random

/** A clock tests can turn themselves, and a text field that only remembers. */
class FakeTime : Later {
    var now = 1000L; private class T(val at: Long, val n: Long, val run: () -> Unit) { var off = false }
    private val q = PriorityQueue<T>(compareBy<T>({ it.at }, { it.n })); private var c = 0L
    override fun post(delayMs: Long, run: () -> Unit): Any = T(now + delayMs, c++, run).also { q += it }
    override fun cancel(token: Any) { (token as T).off = true }
    fun to(t: Long) { while (q.isNotEmpty() && q.peek().at <= t) { val x = q.poll(); if (!x.off) { now = maxOf(now, x.at); x.run() } }; now = maxOf(now, t) }
}
class Sheet : Outlet {
    val text = StringBuilder(); var learn = true; val actions = ArrayList<String>(); var pipe: Pipeline? = null; var remake: (Layer) -> Unit = {}
    override fun type(text: String, key: Key) { this.text.append(text) }
    override fun swap(was: String, text: String) { this.text.setLength(this.text.length - was.length); this.text.append(text) }
    override fun delete() { if (text.isNotEmpty()) text.setLength(text.length - TextTools.lastPiece(text)) }
    override fun deleteWord() { text.setLength(text.length - TextTools.lastWord(text)) }
    override fun restoreWord() {}
    override fun space() { text.append(' ') }
    override fun moveCursor(steps: Int) { actions += "move $steps" }
    override fun enter(newLine: Boolean) { actions += if (newLine) "line" else "enter" }
    override fun action(act: Act) { actions += act.name }
    override fun layer(layer: Layer) = remake(layer)
    override fun before(): CharSequence = text
    override fun mayLearn() = learn
}

class TypingTest {
    @Before fun load() { Langs.load(javaClass.classLoader!!.getResourceAsStream("langs.txt")!!.bufferedReader().readText()) }
    class Rig(lang: String = "en", smart: Boolean = true, shape: BoardShape = BoardShape(1080f, 148f)) {
        val time = FakeTime(); val out = Sheet(); val next = NextLetters(); val model = TouchModel(next).also { it.smartEdges = smart }; val rules = TouchRules(); val l = Langs.get(lang)
        val pipe = Pipeline(model, next, rules, time, out).also { p -> out.remake = { y -> p.board = BoardMaker.make(l, y, shape) }; p.board = BoardMaker.make(l, Layer.LETTERS, shape) }
        fun key(c: Char) = if (c == ' ') pipe.board.find(Act.SPACE)!! else pipe.board.keys.first { it.text.equals(c.toString(), true) }
    }

    @Test fun everyTouchGivesOneLetterInOrder() {
        val r = Random(11); var letters = 0
        for (onTouch in listOf(true, false)) for (round in 0 until 400) {
            val g = Rig(); g.rules.onTouch = onTouch; val s = String(CharArray(60) { "abcdefghijklmnopqrstuvwxyz "[r.nextInt(27)] }); class E(val t: Long, val up: Boolean, val i: Int)
            // Up to four fingers at once, landing 8 to 90 ms apart and staying 15 to 240 ms.
            val ev = ArrayList<E>(); var t = 2000L; for (i in s.indices) { ev += E(t, false, i); ev += E(t + 15 + r.nextInt(225), true, i); t += 8 + r.nextInt(82) }
            ev.sortWith(compareBy({ it.t }, { !it.up }))
            for (e in ev) { g.time.to(e.t); val k = g.key(s[e.i]); if (e.up) g.pipe.up(e.i, e.t) else g.pipe.down(e.i, k.cx, k.cy, e.t) }
            assertEquals(s, g.out.text.toString()); letters += s.length; assertFalse(g.pipe.busy)
        }
        println("order: $letters letters with up to 4 fingers overlapping, none dropped, none swapped")
    }

    /** The phone was busy: the long press clock runs out before the lift, which happened long before, is handed over. */
    @Test fun aLateLiftIsNoLongPress() {
        for (onTouch in listOf(true, false)) {
            val g = Rig(); g.rules.onTouch = onTouch; val k = g.key('l'); g.time.to(2000); g.pipe.down(0, k.cx, k.cy, 2000); g.time.to(2500); g.pipe.up(0, 2070); assertEquals("l", g.out.text.toString())
            g.pipe.down(0, k.cx, k.cy, 3000); g.time.to(3500); val a = g.key('a'); g.pipe.down(1, a.cx, a.cy, 3090); g.pipe.up(0, 3100); g.pipe.up(1, 3150); assertEquals("lla", g.out.text.toString())
            g.pipe.down(0, k.cx, k.cy, 4000); g.time.to(4400); g.pipe.up(0, 4400); assertEquals("a real one still works", "lla" + k.alts[0], g.out.text.toString())
        }
    }

    /** A made-up person whose thumbs land off center, each in its own way, with spread. */
    private class Thumbs(seed: Long, val sx: Float, val sy: Float, bias: Float) {
        val r = Random(seed); private val lean = HashMap<String, Pair<Float, Float>>(); private val b = bias; private val gl = r.nextGaussian().toFloat() * 0.4f * bias to (0.6f + 0.4f * r.nextFloat()) * bias
        fun land(bd: Board, k: Key): Pair<Float, Float> { val l = lean.getOrPut(k.id) { gl.first + r.nextGaussian().toFloat() * b * 0.45f to gl.second + r.nextGaussian().toFloat() * b * 0.35f }
            val cx = if (k.act == Act.SPACE) k.x + k.w * (0.3f + 0.4f * r.nextFloat()) else k.cx
            return (cx + (l.first + r.nextGaussian().toFloat() * sx) * bd.unit).coerceIn(1f, bd.width - 1) to (k.cy + (l.second + r.nextGaussian().toFloat() * sy) * k.h).coerceIn(1f, bd.height - 1) }
    }
    private val TEXTS = mapOf(
        "Hindi and English mixed, Latin letters" to ("en" to "haan yaar kal milte hain station ke paas around six ok kya tumne wo file bhej di thi because boss ne phir se poocha hai main soch raha tha ki weekend pe kahin chalte hain if you are free nahi yaar mera kaam abhi khatam nahi hua i will call you later theek hai koi baat nahi just let me know jab time mile bhai ye app bahut mast hai try karke dekh usne bola tha ki train late hai so we have time chai peete hain pehle phir discuss karenge sab kuch achha tu bata how was your day mera to pura din meeting mein nikal gaya"),
        "English" to ("en" to "can you send me the address again because i deleted the message by mistake and now i am standing at the wrong station we should leave a little earlier next time the traffic near the bridge is always bad after five please tell your brother that his package arrived this morning i left it on the kitchen table next to the keys nobody knew where the noise was coming from until the old fan stopped it would be nice to have dinner together before you travel"),
        "Spanish" to ("es" to "oye puedes mandarme la direccion otra vez porque borre el mensaje sin querer y ahora estoy en la estacion equivocada manana salimos un poco antes el trafico cerca del puente siempre es malo despues de las cinco dile a tu hermano que su paquete llego esta manana lo deje en la mesa de la cocina junto a las llaves nadie sabia de donde venia el ruido hasta que se apago el ventilador"),
        "German" to ("de" to "kannst du mir bitte noch einmal die adresse schicken weil ich die nachricht aus versehen gelöscht habe und jetzt am falschen bahnhof stehe wir sollten das nächste mal etwas früher losfahren der verkehr an der brücke ist nach fünf immer schlecht sag deinem bruder dass sein paket heute morgen angekommen ist ich habe es auf den küchentisch gelegt neben die schlüssel"),
        "Russian" to ("ru" to "можешь еще раз прислать адрес я случайно удалил сообщение и теперь стою не на той станции в следующий раз надо выйти пораньше движение у моста всегда плохое после пяти скажи брату что его посылка пришла сегодня утром я оставил ее на кухонном столе рядом с ключами никто не знал откуда шум пока не остановился старый вентилятор"),
        "Arabic, right to left" to ("ar" to "هل يمكنك ارسال العنوان مرة اخرى لانني حذفت الرسالة بالخطا وانا الان في المحطة الخطا يجب ان نخرج مبكرا في المرة القادمة الزحام قرب الجسر سيء دائما بعد الخامسة قل لاخيك ان الطرد وصل هذا الصباح تركته على طاولة المطبخ بجانب المفاتيح لم يعرف احد من اين ياتي الصوت حتى توقفت المروحة القديمة"),
    )

    /** Types [s] and returns how many letters came out wrong. With [fix], mistakes are taken back and typed again, as people do. */
    private fun type(g: Rig, th: Thumbs, s: String, fix: Boolean): Int {
        var wrong = 0
        for (c in s) { val k = g.key(c); var tries = 0
            while (true) { val (x, y) = th.land(g.pipe.board, k); g.time.to(g.time.now + 90); val n = g.out.text.length; g.pipe.down(1, x, y, g.time.now); g.pipe.up(1, g.time.now + 40)
                val ok = g.out.text.length == n + 1 && g.out.text.last().equals(c, true); if (ok) break; if (tries == 0) wrong++
                val layer = g.pipe.layer; if (layer != Layer.LETTERS) { g.pipe.goTo(Layer.LETTERS); g.pipe.setShift(Shift.OFF) }
                if (!fix || tries++ > 4) { while (g.out.text.length > n) g.out.text.setLength(n); g.out.text.append(c); break }
                if (g.out.text.length > n) { val b = g.pipe.board.find(Act.BACKSPACE)!!; g.time.to(g.time.now + 160); g.pipe.down(1, b.cx, b.cy, g.time.now); g.pipe.up(1, g.time.now + 40) } else while (g.out.text.length < n) g.out.text.append(s[g.out.text.length % s.length]) } }
        return wrong
    }

    @Test fun learnsAnyone() {
        println("wrong keys per 100 touches (12 made-up people per row, spread 0.23 of a key)")
        for ((name, v) in TEXTS) { val (lang, text) = v; val own = BoardMaker.make(Langs.get(lang), Layer.LETTERS, BoardShape(1080f, 148f)).keys.map { it.text.lowercase() }.toSet()
            val w = text.split(' ').map { x -> x.filter { it.toString() in own } }.filter { it.isNotEmpty() }; var plain = 0; var fresh = 0; var hour = 0; var day = 0; var n = 0; var worse = 0
            for (p in 0 until 12) { val r = Random(p * 77L)
                fun some(k: Int) = List(k) { w[r.nextInt(w.size)] }.joinToString(" ")
                val test = some(160)
                fun run(smart: Boolean, train: Int): Int { val g = Rig(lang, smart); val th = Thumbs(p + 500L, 0.23f, 0.19f, 0.16f); val rr = Random(p * 3L + 1); if (train > 0) type(g, th, List(train) { w[rr.nextInt(w.size)] }.joinToString(" "), true); g.model.learning = false; g.out.learn = false; g.out.text.setLength(0); return type(g, th, test, false) }
                val a = run(false, 0); val b = run(true, 0); val c = run(true, 120); val d = run(true, 900); plain += a; fresh += b; hour += c; day += d; n += test.length; if (d > a) worse++ }
            fun f(x: Int) = "%.1f".format(100.0 * x / n)
            println("  $name: fixed keys ${f(plain)}, first minute ${f(fresh)}, after 120 words ${f(hour)}, after 900 words ${f(day)}"); assertTrue(name, day < plain * 0.75); assertEquals("nobody ends up worse", 0, worse) }
    }

    @Test fun clearTouchesAreNeverChanged() {
        // However strongly the letters so far suggest something else, the middle of a key is that key.
        val g = Rig(); val th = Thumbs(3, 0.2f, 0.16f, 0.2f); type(g, th, List(1500) { "the then there them they that this" }.joinToString(" ").take(9000), true); var n = 0
        for (k in g.pipe.board.keys) for (dx in -5..5) for (dy in -5..5) { val x = k.cx + dx * 0.05f * g.pipe.board.unit; val y = k.cy + dy * 0.055f * k.h; for (before in listOf("", "t", "th", "xq", "zz")) for (hand in 0..1) { assertSame("$k after $before", k, g.model.decode(g.pipe.board, x, y, hand, before)); n++ } }
        println("clear touches: $n tried on a heavily trained board, all gave the key they were on")
    }

    @Test fun reachEveryLetterOfEveryLanguage() {
        val short = ArrayList<String>(); var ok = 0
        for (c in Langs.codes) { val l = Langs.get(c); val have = l.reachable().map { it.lowercase(l.locale) }.toSet() + l.reachable(); val row = javaClass.classLoader!!.getResourceAsStream("langs.txt")!!.bufferedReader().lineSequence().first { it.startsWith("$c\t") }.split('\t')
            val need = row[2].split(' ').filter { it.isNotEmpty() }; val miss = need.filter { x -> x !in have && x.lowercase(l.locale) !in have && !(x.length > 1 && x.all { it.toString() in have }) }; if (miss.isEmpty()) ok++ else short += "$c ${miss.take(8)}"; for (r in l.rows + l.shifted) assertTrue("$c row of ${r.size}", r.size in 1..13) }
        println("languages: $ok of ${Langs.codes.size} can type every letter Unicode lists for them; short: $short"); assertTrue(short.toString(), short.isEmpty())
    }

    @Test fun noGapsAnywhere() {
        for (c in listOf("en", "de", "hi", "th", "ar", "ru")) for (sh in listOf(BoardShape(1080f, 148f), BoardShape(1080f, 140f, true, extraRow = listOf("a", "b")), BoardShape(2400f, 110f, split = 420f), BoardShape(1080f, 148f, sideLeft = 200f), BoardShape(1080f, 148f, bottom = listOf("sym", "emoji", "voice", "left", "space", "right", "arrowLeft", "arrowRight", "enter")))) for (y in Layer.values()) { val b = BoardMaker.make(Langs.get(c), y, sh); val m = TouchModel()
            for (k in b.keys) { assertTrue("$c $y $k ${k.w}", k.w > 20 && k.x >= -1 && k.x + k.w <= sh.width + 1); assertSame(k, m.plain(b, k.cx, k.cy)) }
            for (r in b.rows) for (i in 1 until r.size) assertTrue("$c $y overlap", r[i].x >= r[i - 1].x + r[i - 1].w - 1.5f) ; for (x in 0..20) for (z in 0..20) assertNotNull(m.plain(b, b.width * x / 20, b.height * z / 20)) }
    }

    @Test fun gestures() {
        val g = Rig()
        fun d(k: Key, id: Int = 1, dt: Long = 100) { g.time.to(g.time.now + dt); g.pipe.down(id, k.cx, k.cy, g.time.now) }
        fun u(id: Int = 1, dt: Long = 50) { g.time.to(g.time.now + dt); g.pipe.up(id, g.time.now) }
        fun act(a: Act) = g.pipe.board.find(a)!!
        d(act(Act.SHIFT)); u(); d(g.key('a')); u(); d(g.key('b')); u(); assertEquals("Ab", g.out.text.toString())
        d(act(Act.SHIFT)); u(); d(act(Act.SHIFT)); u(); for (c in "cd") { d(g.key(c)); u() }; assertEquals("AbCD", g.out.text.toString()); assertEquals(Shift.LOCK, g.pipe.shift); d(act(Act.SHIFT), dt = 500); u(); assertEquals(Shift.OFF, g.pipe.shift)
        d(act(Act.SHIFT), 1); d(g.key('e'), 2); u(2); d(g.key('f'), 2); u(2); u(1); d(g.key('g')); u(); assertEquals("AbCDEFg", g.out.text.toString())
        // A long press puts the other letter in place of the one already shown.
        d(g.key('e')); u(dt = 400); assertEquals("AbCDEFg3", g.out.text.toString()); val e = g.key('e'); d(e); g.time.to(g.time.now + 400); g.pipe.move(1, e.cx + g.pipe.board.unit * 1.05f, e.cy, g.time.now); u(); assertEquals("é", g.out.text.takeLast(1).toString())
        // Enter waits for the lift, so a slip can be seen coming; held, it makes a new line.
        d(act(Act.ENTER)); assertTrue(g.out.actions.isEmpty()); u(); d(act(Act.ENTER)); u(dt = 700); assertEquals(listOf("enter", "line"), g.out.actions)
        val s = act(Act.SPACE); val n = g.out.text.length; g.out.actions.clear(); d(s); for (i in 1..20) { g.time.to(g.time.now + 12); g.pipe.move(1, s.cx - i * 10f, s.cy, g.time.now) }; u(); assertEquals(n, g.out.text.length); assertTrue(g.out.actions.size >= 3)
        // The second thumb lands while the first is still on space: the space comes first.
        d(s, 1); d(g.key('z'), 2, 20); u(1, 20); u(2, 20); assertTrue(g.out.text.endsWith(" z"))
        g.pipe.cancel(); assertFalse(g.pipe.busy)
    }

    @Test fun textPieces() {
        for ((t, n) in listOf("a" to 1, "😀" to 2, "👨‍👩‍👧‍👦" to 11, "🇮🇳" to 4, "🇮🇳🇧🇩" to 4, "👍🏽" to 4, "❤️" to 2, "1️⃣" to 3, "नि" to 1, "é" to 1, "x👋" to 2, "🏴󠁧󠁢󠁥󠁮󠁧󠁿" to 14)) assertEquals(t, n, TextTools.lastPiece(t))
        assertEquals("three ", TextTools.lastWordText("one two three ")); assertEquals("don't", TextTools.lastWordText("i don't")); assertEquals("नमस्ते", TextTools.lastWordText("हाँ नमस्ते")); assertEquals("!!!", TextTools.lastWordText("wow!!!")); assertEquals(1, TextTools.lastWord("a\n"))
        assertEquals("482913", TextTools.code("482 913 is your code")); assertEquals("5521", TextTools.code("Your OTP is 5521. Do not share")); assertNull(TextTools.code("call 98300 12345 or 98300 54321")); assertNull(TextTools.code("paid ₹1500 today")); assertNull(TextTools.code("no digits"))
        val h = Hangul(); var x = ""; for (c in "ㄷㅏㄹㄱㅇㅡㄹㅗㅏ") { val j = if (x.isEmpty()) null else h.join(x.last(), c); x = if (j != null) x.dropLast(1) + j else x + c }; assertEquals("닭으롸", x)
        val p = Pace(); for (i in 0..40) p.hit(10_000 + i * 100L); assertEquals(120f, p.wpm(14_000), 3f); assertEquals(0f, p.energy(17_000), 0f)
    }

    @Test fun speech() {
        val s = Speech(Speech.FILLERS, Speech.COMMANDS + "\nbhej do=send")
        fun r(t: String) = s.read(t, true, true).joinToString("|") { when (it) { is Said.Words -> it.text; else -> it.javaClass.simpleName } }
        assertEquals("i will come tomorrow", r("um i will uh come tomorrow")); assertEquals("TakeBack", r("Delete that.")); assertEquals("see you there|NewLine", r("see you there new line")); assertEquals("we need a new line of credit", r("we need a new line of credit")); assertEquals("ok done|Send", r("ok done bhej do")); assertEquals("NewLine|next thing", r("new line next thing")); assertEquals("", r("um"))
        val want = listOf("मैं घर जा रहा हूँ" to "main ghar ja raha hun", "क्या तुम कल आओगे" to "kya tum kal aoge", "नमस्ते दोस्त" to "namaste dost", "करना है" to "karna hai", "लड़का" to "ladka", "बहुत अच्छा" to "bahut achchha", "ज़रूर मिलते हैं" to "zarur milte hain", "समझ गया" to "samajh gaya", "२५ तारीख" to "25 tarikh", "मित्र" to "mitra", "सत्य" to "satya", "धर्म" to "dharm", "वक्त" to "vakt", "शब्द" to "shabd", "कृष्ण" to "krishna", "चंद्र" to "chandra", "गर्व" to "garv", "पसंद है" to "pasand hai")
        val bad = want.filter { Spell.latin(it.first) { x -> x } != it.second }.map { "${it.first}: ${Spell.latin(it.first) { x -> x }} (wanted ${it.second})" }; println("spelling in Latin letters: ${want.size - bad.size} of ${want.size}; $bad"); assertTrue(bad.toString(), bad.isEmpty())
    }
}
