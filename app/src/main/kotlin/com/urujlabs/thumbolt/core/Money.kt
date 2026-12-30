package com.urujlabs.thumbolt.core

/**
 * Money symbols. The keyboard has six places for them: two on the first symbols page and four on the second. The
 * region only fills them to begin with. After that any symbol can go in any place, in any country.
 */
object Money {
    class One(val sign: String, val name: String, /** Which currencies are written with it. */ codes: String, /** Other words people look for it by. */ val also: String = "", /** Written in Arabic letters, so only for people who use the phone in Arabic. */ val arabic: Boolean = false) { val codes = codes.split(' ').filter { it.isNotEmpty() } }

    /** The most used first. What this phone's fonts can't draw is left out. */
    private val EVERY = listOf(
        One("₹", "Indian rupee", "INR", "rupees india"), One("$", "Dollar, peso", "USD CAD AUD NZD SGD HKD TWD MXN ARS CLP COP UYU DOP JMD TTD BBD BSD BZD BMD KYD XCD GYD SRD FJD SBD LRD NAD BND CUP PAB SVC", "us dollars canada australia mexico singapore"), One("€", "Euro", "EUR HRK BGN", "euros europe"), One("£", "Pound", "GBP GIP FKP SHP SSP SDG SYP", "pounds sterling uk britain"),
        One("¥", "Yen, yuan", "JPY CNY", "japan china rmb renminbi"), One("¢", "Cent", "", "cents"), One("₩", "Won", "KRW KPW", "korea"), One("₿", "Bitcoin", "BTC", "crypto"),
        One("Rs", "Rupee", "PKR LKR NPR MUR SCR", "pakistan sri lanka nepal rupees"), One("₨", "Rupee sign", "", "pakistan sri lanka nepal rupees"), One("৳", "Taka", "BDT", "bangladesh"), One("₽", "Ruble", "RUB", "russia rouble"), One("₺", "Lira", "TRY", "turkey turkish"), One("₴", "Hryvnia", "UAH", "ukraine"),
        One("₫", "Dong", "VND", "vietnam"), One("₱", "Philippine peso", "PHP", "philippines"), One("฿", "Baht", "THB", "thailand thai"), One("Rp", "Rupiah", "IDR", "indonesia"), One("RM", "Ringgit", "MYR", "malaysia"), One("៛", "Riel", "KHR", "cambodia"), One("₭", "Kip", "LAK", "laos"), One("₮", "Tugrik", "MNT", "mongolia"),
        One("₪", "Shekel", "ILS", "israel"), One("R$", "Real", "BRL", "brazil reais"), One("S/", "Sol", "PEN", "peru"), One("Bs", "Boliviano", "BOB VES", "bolivia venezuela"), One("₲", "Guarani", "PYG", "paraguay"), One("₡", "Colon", "CRC", "costa rica"), One("Q", "Quetzal", "GTQ", "guatemala"), One("C$", "Cordoba", "NIO", "nicaragua"),
        One("zł", "Zloty", "PLN", "poland polish"), One("Kč", "Koruna", "CZK", "czech"), One("Ft", "Forint", "HUF", "hungary"), One("kr", "Krona, krone", "SEK NOK DKK ISK", "sweden norway denmark iceland"), One("lei", "Leu", "RON MDL", "romania moldova"), One("CHF", "Swiss franc", "CHF", "switzerland"), One("RSD", "Dinar", "RSD", "serbia"),
        One("₦", "Naira", "NGN", "nigeria"), One("₵", "Cedi", "GHS", "ghana"), One("R", "Rand", "ZAR LSL SZL", "south africa"), One("KSh", "Kenyan shilling", "KES", "kenya"), One("TSh", "Tanzanian shilling", "TZS", "tanzania"), One("USh", "Ugandan shilling", "UGX", "uganda"), One("Br", "Birr, rouble", "ETB BYN", "ethiopia belarus"), One("FCFA", "CFA franc", "XOF XAF", "west central africa senegal"),
        One("₸", "Tenge", "KZT", "kazakhstan"), One("₼", "Manat", "AZN", "azerbaijan"), One("₾", "Lari", "GEL", "georgia"), One("֏", "Dram", "AMD", "armenia"), One("؋", "Afghani", "AFN", "afghanistan"), One("﷼", "Rial", "IRR YER", "iran yemen"),
        One("د.إ", "UAE dirham", "AED", "emirates dubai", true), One("ر.س", "Saudi riyal", "SAR", "saudi arabia", true), One("ج.م", "Egyptian pound", "EGP", "egypt", true), One("د.ك", "Kuwaiti dinar", "KWD", "kuwait", true), One("ر.ق", "Qatari riyal", "QAR", "qatar", true), One("ر.ع", "Omani rial", "OMR", "oman", true), One("د.ب", "Bahraini dinar", "BHD", "bahrain", true), One("د.أ", "Jordanian dinar", "JOD", "jordan", true), One("ع.د", "Iraqi dinar", "IQD", "iraq", true), One("د.م", "Moroccan dirham", "MAD", "morocco", true), One("د.ج", "Algerian dinar", "DZD", "algeria", true), One("د.ت", "Tunisian dinar", "TND", "tunisia", true),
        One("AED", "UAE dirham", "", "emirates dubai"), One("SAR", "Saudi riyal", "", "saudi arabia"), One("USD", "US dollar", "", "dollars"), One("INR", "Indian rupee", "", "rupees"), One("₠", "Old euro sign", ""), One("¤", "Any currency", ""), One("₣", "French franc", ""), One("₤", "Lira sign", ""), One("₧", "Peseta", ""), One("₯", "Drachma", ""), One("₰", "Pfennig", ""), One("₥", "Mill", ""), One("₳", "Austral", ""), One("₶", "Livre tournois", ""), One("₷", "Spesmilo", ""), One("₻", "Nordic mark", ""),
    )
    /** Asks the phone's fonts. Set once at the start. */
    var draws: (String) -> Boolean = { true }
    val ALL: List<One> by lazy { EVERY.filter { draws(it.sign) } }
    fun of(sign: String) = EVERY.firstOrNull { it.sign == sign }
    fun name(sign: String) = of(sign)?.name ?: "Your own"
    fun find(q: String): List<One> { val w = q.trim().lowercase(); return if (w.isEmpty()) ALL else ALL.filter { o -> o.sign.lowercase() == w || o.codes.any { it.lowercase().startsWith(w) } || (o.name.lowercase() + " " + o.also).split(' ', ',').any { it.startsWith(w) } } }

    const val PLACES = 6
    /** How many of them are on the first symbols page. */
    const val FRONT = 2
    const val LONGEST = 5
    /** What a currency is written with, for someone who uses the phone in [lang]. */
    fun sign(code: String, lang: String): String { val o = EVERY.firstOrNull { code in it.codes } ?: return code; return if (o.arabic && lang != "ar" || !draws(o.sign)) code else o.sign }
    /** The six to begin with: this region's own first, then the ones used all over the world. */
    fun start(vararg own: String?): List<String> { val mine = own.filterNotNull().filter { it.isNotBlank() }.distinct(); return fill(mine) }
    /** Always six, never one twice. */
    fun fill(l: List<String>): List<String> = (l + (if (l.firstOrNull() == "$") listOf("€", "£", "¥", "¢", "₹", "₩") else listOf("$", "£", "¥", "€", "¢", "₹", "₩"))).filter { it.isNotBlank() }.distinct().take(PLACES)
    /** Puts [sign] in one place. Where it stood before gets what was there, so nothing is ever lost or doubled. */
    fun put(l: List<String>, at: Int, sign: String): List<String> { val x = fill(l).toMutableList(); val was = x.indexOf(sign); if (was >= 0) x[was] = x[at]; x[at] = sign; return x }
    /** Someone's own, such as USDT. Without spaces, and short enough to read on a key. */
    fun tidy(s: String) = s.filter { !it.isWhitespace() }.let { if (it.codePointCount(0, it.length) > LONGEST) it.substring(0, it.offsetByCodePoints(0, LONGEST)) else it }

    /** The last choice when a money key is held: it opens the page where they are chosen. */
    const val CHOOSE = "\u0001money"
    /** What holding the key in place [i] gives: what is not on this page first, and nothing that is. */
    fun held(l: List<String>, i: Int): List<String> {
        val front = i < FRONT; val rest = fill(emptyList()) + listOf("₩", "₿", "₹")
        val far = ((if (front) l.drop(FRONT) else emptyList()) + rest).distinct().filter { it !in (if (front) l.take(FRONT) else l) }
        val turn = if (far.isEmpty()) 0 else (if (front) i else i - FRONT) % far.size
        // Each key starts with another one, so its corner shows something new.
        return (far.drop(turn) + far.take(turn)).take(6) + CHOOSE
    }
}
