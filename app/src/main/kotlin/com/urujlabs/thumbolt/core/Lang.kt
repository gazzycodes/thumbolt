package com.urujlabs.thumbolt.core

import java.text.Normalizer
import java.util.Locale

/** One language: where its letters sit, and what a long press on each of them offers. */
class Lang(
    val code: String,
    val script: String,
    val rows: List<List<String>>,
    val shifted: List<List<String>>,
    private val extra: Map<String, List<String>>,
    val marks: List<String> = emptyList(),
) {
    val locale: Locale = Locale.forLanguageTag(code)
    val rtl get() = script == "ARABIC" || script == "HEBREW"
    /** False for scripts without capitals and without a second page, where shift would do nothing. */
    val hasShift get() = rows != shifted
    val hasCase get() = script in setOf("LATIN", "CYRILLIC", "GREEK", "ARMENIAN")
    fun accents(t: String): List<String> = extra[t] ?: emptyList()
    val name: String get() = locale.getDisplayName(locale).replaceFirstChar { it.uppercase(locale) }
    val englishName: String get() = locale.getDisplayName(Locale.ENGLISH)
    /** Everything this board can type without changing page. */
    fun reachable(): Set<String> = (rows + shifted).flatten().flatMap { listOf(it) + accents(it) }.toSet()
}

object Langs {
    class Row(val code: String, val script: String, val letters: List<String>, val more: List<String>, val marks: List<String>)

    private var table: LinkedHashMap<String, Row> = linkedMapOf()
    private val made = HashMap<String, Lang>()

    fun load(text: String) {
        val t = LinkedHashMap<String, Row>()
        for (l in text.lineSequence()) {
            val p = l.split('\t'); if (p.size < 5) continue
            fun s(i: Int) = p[i].split(' ').filter { it.isNotEmpty() }
            t[p[0]] = Row(p[0], p[1], s(2), s(3), s(4))
        }
        table = t; made.clear()
    }

    val codes: Collection<String> get() = table.keys

    /** Arrangements anyone writing in Latin letters can pick, whatever the language. "auto" is the usual one there. */
    val ARRANGEMENTS = linkedMapOf(
        "auto" to "Usual for the language", "qwerty" to "QWERTY", "qwertz" to "QWERTZ", "azerty" to "AZERTY",
        "dvorak" to "Dvorak", "colemak" to "Colemak", "colemakdh" to "Colemak-DH", "workman" to "Workman", "own" to "My own",
    )

    @Synchronized fun get(code: String, arrangement: String = "auto", own: String = ""): Lang {
        val key = "$code/$arrangement/$own"
        return made.getOrPut(key) { build(code, arrangement, own) }
    }

    /** Best match for a phone language such as "pt-BR" or "zh-Hans-CN". */
    fun closest(tag: String): String {
        var t = tag
        while (t.isNotEmpty()) { if (t in table) return t; t = t.substringBeforeLast('-', "") }
        return "en"
    }

    private fun build(code: String, arrangement: String, own: String): Lang {
        val row = table[code] ?: Row("en", "LATIN", ('a'..'z').map { "$it" }, emptyList(), emptyList())
        val locale = Locale.forLanguageTag(code)
        val base: List<List<String>>
        var second: List<List<String>>? = null
        if (row.script == "LATIN" || arrangement == "own" && own.isNotBlank()) {
            base = when {
                arrangement == "own" && own.isNotBlank() -> own.trim().lines().map { it.trim().split(Regex("\\s+")).filter { k -> k.isNotEmpty() } }.filter { it.isNotEmpty() }.take(5)
                arrangement == "auto" || arrangement == "own" -> split(LATIN_BY_LANG[code] ?: LATIN["qwerty"]!!)
                else -> split(LATIN[arrangement] ?: LATIN["qwerty"]!!)
            }
        } else if (code in OTHERS) { val (a, b) = OTHERS[code]!!; base = split(a); second = b?.let { split(it) } }
        else if (row.script in INDIC) { base = indic(INSCRIPT, row.script); second = indic(INSCRIPT_SHIFT, row.script) }
        else { val (a, b) = BY_SCRIPT[row.script] ?: (LATIN["qwerty"]!! to null); base = split(a); second = b?.let { split(it) } }

        val shifted = second ?: if (hasCase(row.script)) base.map { r -> r.map { upper(it, locale) } } else base
        val on = (base + shifted).flatten().toHashSet()
        val extra = HashMap<String, MutableList<String>>()
        val wanted = (row.letters + row.more).toMutableList()
        if (row.script == "LATIN") wanted += COMMON
        if (row.script in INDIC) wanted += INDIC[row.script]!!.let { o -> listOf("्र", "क्ष", "ज्ञ", "त्र", "श्र").map { shiftBlock(it, o) } }.filter { it.isNotEmpty() && it.all { c -> Character.isDefined(c) } }
        val flat = base.flatten()
        for (w in wanted.distinct()) {
            if (w in on) continue
            if (hasCase(row.script) && w.length > 1 && w.all { it.toString() in on }) continue
            val b = homeFor(w, on, flat, second != null, shifted.flatten())
            extra.getOrPut(b) { mutableListOf() } += w
        }
        if (second == null && hasCase(row.script)) for ((k, v) in extra.toMap()) {
            val u = upper(k, locale); if (u != k) extra[u] = v.map { upper(it, locale) }.toMutableList()
        }
        return Lang(code, row.script, base, shifted, extra, row.marks)
    }

    fun hasCase(script: String) = script in setOf("LATIN", "CYRILLIC", "GREEK", "ARMENIAN")
    fun upper(s: String, l: Locale) = if (s == "ß") "ẞ" else s.uppercase(l).let { if (it.length > s.length && s.length == 1) s else it }

    /** The key a letter without a key of its own hides under. */
    private fun homeFor(w: String, on: Set<String>, base: List<String>, two: Boolean, shifted: List<String>): String {
        val cand = LinkedHashSet<String>()
        RELATED[w[0]]?.let { cand += it.toString() }
        Normalizer.normalize(w, Normalizer.Form.NFD).firstOrNull()?.let { cand += it.toString() }
        cand += w[0].toString()
        for (c in cand) { if (c in on) return c; RELATED[c[0]]?.let { if (it.toString() in on) return it.toString() } }
        // Nothing looks like it: the key whose letter is closest in the alphabet's own order.
        val all = (if (two) base + shifted else base).filter { it.length == 1 && (it[0].isLetter() || Character.getType(it[0]) in 5..8) }
        return all.minByOrNull { kotlin.math.abs(it[0].code - w[0].code) } ?: base.first()
    }

    private val RELATED = mapOf(
        'æ' to 'a', 'œ' to 'o', 'ø' to 'o', 'ß' to 's', 'ð' to 'd', 'đ' to 'd', 'þ' to 't', 'ł' to 'l', 'ı' to 'i', 'ŋ' to 'n', 'ə' to 'e', 'ɛ' to 'e', 'ɔ' to 'o', 'ħ' to 'h', 'ŧ' to 't',
        'ʼ' to 'k', '’' to 'k', '\'' to 'k', 'ɓ' to 'b', 'ɗ' to 'd', 'ƙ' to 'k', 'ƴ' to 'y', 'ɖ' to 'd', 'ƒ' to 'f', 'ɣ' to 'g', 'ʋ' to 'v', 'ɩ' to 'i', 'ʊ' to 'u', 'ɲ' to 'n', 'ŀ' to 'l', 'ª' to 'a', 'º' to 'o', 'ʔ' to 'h', 'ʻ' to 'h', 'ʿ' to 'h',
        'ё' to 'е', 'ъ' to 'ь', 'ґ' to 'г', 'є' to 'е', 'і' to 'и', 'ї' to 'и', 'ў' to 'у', 'ә' to 'э', 'ө' to 'о', 'ү' to 'у', 'ұ' to 'у', 'қ' to 'к', 'ғ' to 'г', 'ң' to 'н', 'һ' to 'х', 'ҳ' to 'х', 'ҷ' to 'ч', 'ҙ' to 'з', 'ҫ' to 'с', 'ҡ' to 'к', 'җ' to 'ж', 'ӏ' to 'ь', 'ӈ' to 'н', 'ҥ' to 'н', 'ҕ' to 'г', 'ӣ' to 'и', 'ӯ' to 'у', 'ы' to 'и', 'э' to 'е', 'щ' to 'ш',
        'أ' to 'ا', 'إ' to 'ا', 'آ' to 'ا', 'ٱ' to 'ا', 'پ' to 'ب', 'چ' to 'ج', 'ژ' to 'ز', 'گ' to 'ک', 'ک' to 'ك', 'ی' to 'ي', 'ې' to 'ي', 'ێ' to 'ي', 'ئ' to 'ي', 'ۆ' to 'و', 'ڵ' to 'ل', 'ڕ' to 'ر', 'ڤ' to 'ف', 'ە' to 'ه', 'ھ' to 'ه', 'ہ' to 'ه', 'ٹ' to 'ت', 'ڈ' to 'د', 'ڑ' to 'ر', 'ں' to 'ن', 'ى' to 'ي', 'ك' to 'ک', 'ي' to 'ی', 'ه' to 'ہ', 'ة' to 'ہ',
        '\u200c' to 'ن', '\u200d' to 'ن', 'ς' to 'σ', 'և' to 'ե',
    )

    /** Accents people use in names and loan words even where their language has none. */
    private val COMMON = "é è ê ë á à â ä ã å æ í ì î ï ó ò ô ö õ ø œ ú ù û ü ñ ç ß ÿ ž š ł ā ē ī ō ū".split(' ')

    private fun split(s: String) = s.split('/').map { it.trim().split(' ').filter { k -> k.isNotEmpty() }.map { k -> if (k == "{slash}") "/" else k } }

    val LATIN = mapOf(
        "qwerty" to "q w e r t y u i o p/a s d f g h j k l/z x c v b n m",
        "qwertz" to "q w e r t z u i o p/a s d f g h j k l/y x c v b n m",
        "azerty" to "a z e r t y u i o p/q s d f g h j k l m/w x c v b n '",
        "dvorak" to "' , . p y f g c r l/a o e u i d h t n s/j k x b m w v z q",
        "colemak" to "q w f p g j l u y '/a r s t d h n e i o/z x c v b k m",
        "colemakdh" to "q w f p b j l u y '/a r s t g m n e i o/z x c d v k h",
        "workman" to "q d r w b j f u p '/a s h t g y n e o i/z x m c v k l",
    )
    private val QWERTZ_PLAIN = LATIN["qwertz"]!!
    private val LATIN_BY_LANG: Map<String, String> = HashMap<String, String>().apply {
        for (c in listOf("cs", "sk", "hu", "hr", "sl", "bs", "sr-Latn", "sq", "hsb", "dsb", "lb", "rm")) put(c, QWERTZ_PLAIN)
        put("de", "q w e r t z u i o p ü/a s d f g h j k l ö ä/y x c v b n m")
        put("gsw", "q w e r t z u i o p ü/a s d f g h j k l ö ä/y x c v b n m")
        for (c in listOf("fr", "br", "wo", "oc")) put(c, LATIN["azerty"]!!)
        for (c in listOf("es", "gl", "eu", "fil", "ast", "ceb", "gn", "qu")) put(c, "q w e r t y u i o p/a s d f g h j k l ñ/z x c v b n m")
        for (c in listOf("sv", "fi", "smn")) put(c, "q w e r t y u i o p å/a s d f g h j k l ö ä/z x c v b n m")
        put("da", "q w e r t y u i o p å/a s d f g h j k l æ ø/z x c v b n m")
        for (c in listOf("no", "nb", "nn", "fo")) put(c, "q w e r t y u i o p å/a s d f g h j k l ø æ/z x c v b n m")
        put("is", "q w e r t y u i o p ð/a s d f g h j k l æ ö/z x c v b n m þ")
        put("et", "q w e r t y u i o p ü/a s d f g h j k l ö ä/z x c v b n m õ")
        put("tr", "q w e r t y u ı o p ğ ü/a s d f g h j k l ş i/z x c v b n m ö ç")
        put("az", "q ü e r t y u i o p ö ğ/a s d f g h j k l ı ə/z x c v b n m ç ş"); put("az-Latn", get("az")!!)
        put("eo", "ŝ ĝ e r t ŭ u i o p/a s d f g h j k l ĵ/z ĉ c v b n m ĥ")
        put("mt", "q w e r t y u i o p ġ ħ/a s d f g h j k l ż/z x c v b n m ċ")
    }

    private const val RU = "й ц у к е н г ш щ з х/ф ы в а п р о л д ж э/я ч с м и т ь б ю"
    private const val AR = "ض ص ث ق ف غ ع ه خ ح ج/ش س ي ب ل ا ت ن م ك ط/ذ ء ؤ ر ى ة و ز ظ د"
    private const val FA = "ض ص ث ق ف غ ع ه خ ح ج/ش س ی ب ل ا ت ن م ک گ/ظ ط ژ ز ر ذ د پ و چ"
    private const val UR = "ق و ع ر ت ے ء ی ہ پ/ا س د ف گ ح ج ک ل/ز ش چ ط ب ن م"
    private const val UR2 = "ْ ؤ ٰ ڑ ٹ َ ئ ِ ۃ ُ/آ ص ڈ ّ غ ھ ض خ ٔ/ذ ژ ث ظ ً ں ٘"

    private val OTHERS: Map<String, Pair<String, String?>> = HashMap<String, Pair<String, String?>>().apply {
        put("uk", "й ц у к е н г ш щ з х ї/ф і в а п р о л д ж є/я ч с м и т ь б ю" to null)
        put("be", "й ц у к е н г ш ў з х/ф ы в а п р о л д ж э/я ч с м і т ь б ю" to null); put("be-tarask", get("be")!!)
        put("bg", "я в е р т ъ у и о п ч/а с д ф г х й к л ш щ/з ь ц ж б н м ю" to null)
        put("sr", "љ њ е р т з у и о п ш/а с д ф г х ј к л ч ћ/џ ц в б н м ђ ж" to null); put("bs-Cyrl", get("sr")!!)
        put("mk", "љ њ е р т ѕ у и о п ш/а с д ф г х ј к л ч ќ/з џ ц в б н м ѓ ж" to null)
        put("kk", "ә і ң ғ ү ұ қ ө һ/$RU" to null); put("kk-Cyrl", get("kk")!!)
        put("tt", "ә ө ү җ ң һ/$RU" to null); put("ba", "ә ө ҡ ғ ҫ ҙ һ ү ң/$RU" to null)
        put("mn", "ф ц у ж э н г ш ү з к/й ы б ө а х р о л д п/я ч ё с м и т ь в ю" to null)
        put("fa", FA to null); put("ps", "ض ص ث ق ف غ ع ه خ ح ج/ش س ی ب ل ا ت ن م ک ګ/ځ څ ې ز ر ذ د ړ و ږ" to null)
        put("ur", UR to UR2); put("pa-Arab", UR to UR2); put("ks", UR to UR2); put("ks-Arab", UR to UR2)
        put("ckb", "ق و ە ر ت ی ئ ح ۆ پ/ا س ش د ف گ ه ژ ک ل/ز خ ج چ ڤ ب ن م ڕ" to null)
    }

    private val BY_SCRIPT: Map<String, Pair<String, String?>> = mapOf(
        "CYRILLIC" to (RU to null),
        "GREEK" to ("ς ε ρ τ υ θ ι ο π/α σ δ φ γ η ξ κ λ/ζ χ ψ ω β ν μ" to null),
        "HEBREW" to ("ק ר א ט ו ן ם פ/ש ד ג כ ע י ח ל ך ף/ז ס ב ה נ מ צ ת ץ" to null),
        "ARABIC" to (AR to null),
        "GEORGIAN" to ("ქ წ ე რ ტ ყ უ ი ო პ/ა ს დ ფ გ ჰ ჯ კ ლ/ზ ხ ც ვ ბ ნ მ" to "ქ ჭ ე ღ თ ყ უ ი ო პ/ა შ დ ფ გ ჰ ჟ კ ლ/ძ ხ ჩ ვ ბ ნ მ"),
        "ARMENIAN" to ("է թ փ ձ ջ ր չ ճ ժ ծ/ք ո ե ռ տ ը ւ ի օ պ/ա ս դ ֆ գ հ յ կ լ խ/զ ղ ց վ բ ն մ շ" to null),
        "THAI" to ("ๅ {slash} _ ภ ถ ุ ึ ค ต จ ข ช/ๆ ไ ำ พ ะ ั ี ร น ย บ ล/ฟ ห ก ด เ ้ ่ า ส ว ง ฃ/ผ ป แ อ ิ ื ท ม ใ ฝ" to "+ ๑ ๒ ๓ ๔ ู ฿ ๕ ๖ ๗ ๘ ๙/๐ \" ฎ ฑ ธ ํ ๊ ณ ฯ ญ ฐ ,/ฤ ฆ ฏ โ ฌ ็ ๋ ษ ศ ซ . ฅ/( ) ฉ ฮ ฺ ์ ? ฒ ฬ ฦ"),
        "HANGUL" to ("ㅂ ㅈ ㄷ ㄱ ㅅ ㅛ ㅕ ㅑ ㅐ ㅔ/ㅁ ㄴ ㅇ ㄹ ㅎ ㅗ ㅓ ㅏ ㅣ/ㅋ ㅌ ㅊ ㅍ ㅠ ㅜ ㅡ" to "ㅃ ㅉ ㄸ ㄲ ㅆ ㅛ ㅕ ㅑ ㅒ ㅖ/ㅁ ㄴ ㅇ ㄹ ㅎ ㅗ ㅓ ㅏ ㅣ/ㅋ ㅌ ㅊ ㅍ ㅠ ㅜ ㅡ"),
    )

    /** India's standard arrangement. The scripts share one order in Unicode, so one table serves them all. */
    private const val INSCRIPT = "ौ ै ा ी ू ब ह ग द ज ड/ो े ् ि ु प र क त च ट/़ ं म न व ल स य ृ"
    private const val INSCRIPT_SHIFT = "औ ऐ आ ई ऊ भ ङ घ ध झ ढ/ओ ए अ इ उ फ ऱ ख थ छ ठ/ञ ँ ण ळ ः श ष । ऋ"
    private val INDIC = mapOf("DEVANAGARI" to 0, "BENGALI" to 0x80, "GURMUKHI" to 0x100, "GUJARATI" to 0x180, "ORIYA" to 0x200, "TAMIL" to 0x280, "TELUGU" to 0x300, "KANNADA" to 0x380, "MALAYALAM" to 0x400)

    private fun shiftBlock(s: String, by: Int) = s.map { if (it in '\u0900'..'\u0963' ) (it.code + by).toChar() else it }.joinToString("")

    private fun indic(t: String, script: String): List<List<String>> {
        val by = INDIC[script]!!
        return split(t).map { r -> r.mapNotNull { k ->
            val m = shiftBlock(k, by)
            if (m.all { Character.isDefined(it) }) m else FILL[script]?.get(k)
        } }.let { rows -> rows }
    }
    /** Where a script has no letter at that spot, one of its own takes the place. */
    private val FILL = mapOf(
        "TAMIL" to mapOf("ब" to "ப", "ग" to "ங", "द" to "ந", "ड" to "ஞ", "़" to "ஃ", "ृ" to "ழ", "ञ" to "ஞ", "भ" to "ஶ", "ध" to "ன", "घ" to "ற"),
        "GURMUKHI" to mapOf("ृ" to "ੱ", "ऋ" to "ੴ", "ष" to "ਖ਼"),
        "BENGALI" to mapOf("व" to "ৰ", "ऱ" to "ৎ", "ळ" to "ৱ"),
        "MALAYALAM" to mapOf("़" to "ൺ", "ँ" to "ൻ"),
        "TELUGU" to mapOf("़" to "ఁ"), "KANNADA" to mapOf("ँ" to "ೞ"),
    )
}
