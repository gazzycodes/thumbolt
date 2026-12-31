package com.urujlabs.thumbolt.core

import android.content.Context
import android.content.SharedPreferences
import com.urujlabs.thumbolt.look.Look
import com.urujlabs.thumbolt.look.Looks
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.max

/** One switch, slider or choice. Pages, search, reset and backup are all made from the list below. */
class Setting(val key: String, val page: String, val title: String, private val says: String, val kind: Kind, val default: Any, val min: Float = 0f, val max: Float = 1f, val unit: String = "", val options: List<Pair<String, String>> = emptyList(), val head: String = "", /** Other words people look for it by. */ val also: String = "") {
    enum class Kind { SWITCH, RANGE, CHOICE }
    val info get() = says.replace("{pc}", Settings.pcApp)
}

/**
 * Everything a person can choose. The main setup holds for every app; an app can differ from it in any of these,
 * and follows the main setup in all the rest. With [page] this is the setup of one app, as its own pages show and
 * change it. The keyboard itself moves [scope] along with the app being typed in.
 */
class Settings(context: Context, private val page: String? = null) {
    // Kept where the phone can read it before the first unlock, so the keyboard also works on the lock screen. No typed text goes here.
    private val store: SharedPreferences = context.createDeviceProtectedStorageContext().getSharedPreferences("settings", Context.MODE_PRIVATE)

    var scope: String? = page
    /** True on the pages of one app: what is changed there counts only in that app. */
    val single get() = page != null
    private var raw: String? = null; private var apps: Map<String, Map<String, Any>> = emptyMap()
    private fun all(): Map<String, Map<String, Any>> {
        val r = store.getString("apps", null) ?: return emptyMap(); if (r === raw) return apps
        apps = try { JSONObject(r).let { o -> o.keys().asSequence().associateWith { a -> o.getJSONObject(a).let { x -> x.keys().asSequence().associateWith { k -> x.get(k) } } } } } catch (_: Exception) { emptyMap() }
        raw = r; return apps
    }
    private fun own(k: String): Any? { val a = scope ?: return null; return all()[a]?.get(k) }
    /** Does the app this is about have its own answer here? */
    fun has(k: String) = own(k) != null
    /** Did someone pick this themselves, here or for all apps? */
    fun chosen(k: String) = own(k) != null || store.contains(k)
    fun has(app: String, k: String? = null) = all()[app]?.let { k == null || k in it } == true
    /** How many things an app has its own answer for. */
    fun differs(app: String) = all()[app]?.size ?: 0
    fun sameFor(a: String?, b: String?) = all()[a ?: ""] == all()[b ?: ""]
    val ownApps: List<String> get() = all().keys.toList()
    private fun putOwn(app: String, k: String, v: Any?) { val o = try { JSONObject(text("apps", "{}")) } catch (_: Exception) { JSONObject() }; val x = o.optJSONObject(app) ?: JSONObject(); if (v == null) x.remove(k) else x.put(k, if (v is Float) v.toDouble() else v); if (x.length() == 0) o.remove(app) else o.put(app, x); store.edit().putString("apps", o.toString()).apply() }
    fun keepFor(app: String, k: String, v: Any) = putOwn(app, k, v)
    /** Goes back to the main setup, for one thing or for everything. */
    fun follow(k: String) { scope?.let { putOwn(it, k, null) } }
    fun followAll(app: String) { val o = try { JSONObject(text("apps", "{}")) } catch (_: Exception) { JSONObject() }; o.remove(app); store.edit().putString("apps", o.toString()).apply() }

    fun on(k: String): Boolean = own(k) as? Boolean ?: FOLLOWS[k]?.takeIf { !store.contains(k) }?.let { on(it) } ?: store.getBoolean(k, SPEC[k]!!.default as Boolean)
    fun num(k: String) = (own(k) as? Number)?.toFloat() ?: store.getFloat(k, SPEC[k]!!.default as Float)
    fun pick(k: String) = own(k) as? String ?: store.getString(k, null) ?: SPEC[k]!!.default as String
    fun value(k: String): Any = when (SPEC[k]!!.kind) { Setting.Kind.SWITCH -> on(k); Setting.Kind.RANGE -> num(k); Setting.Kind.CHOICE -> pick(k) }
    /** On an app's own pages this changes only that app. On the keyboard it changes whichever of the two is in charge right now. */
    fun set(k: String, v: Any) { val a = scope; if (a != null && (k in SPEC || k in TEXTS) && k !in SHARED && (page != null || has(k))) putOwn(a, k, v) else setMain(k, v) }
    private fun setMain(k: String, v: Any) { store.edit().apply { when (v) { is Boolean -> putBoolean(k, v); is Float -> putFloat(k, v); is Int -> putInt(k, v); is Long -> putLong(k, v); else -> putString(k, v.toString()) } }.apply() }
    fun reset(of: String) { if (page != null) { for (s in ALL) if (s.page == of) follow(s.key) } else store.edit().apply { for (s in ALL) if (s.page == of) remove(s.key) }.apply() }

    fun text(k: String, d: String = "") = (if (k in TEXTS) own(k) as? String else null) ?: (try { store.getString(k, d) } catch (_: ClassCastException) { null }) ?: d
    fun flag(k: String) = store.getBoolean(k, false)
    fun flagOr(k: String, d: Boolean) = store.getBoolean(k, d)
    fun count(k: String) = store.getInt(k, 0)

    fun listen(f: SharedPreferences.OnSharedPreferenceChangeListener) = store.registerOnSharedPreferenceChangeListener(f)
    fun ignore(f: SharedPreferences.OnSharedPreferenceChangeListener) = store.unregisterOnSharedPreferenceChangeListener(f)

    // Languages: the ones this person types in, in their own order.
    var languages: List<String>
        get() = text("languages").split(',').filter { it in Langs.codes }.ifEmpty { listOf("en") }
        set(v) = set("languages", v.distinct().joinToString(","))
    var language: String get() = text("language").takeIf { it in languages } ?: languages.first(); set(v) = set("language", v)
    var ownLayout: String get() = text("ownLayout", "q w e r t y u i o p\na s d f g h j k l\nz x c v b n m"); set(v) = set("ownLayout", v)
    var bottom: List<String> get() = text("bottom").split(' ').filter { it.isNotEmpty() }.takeIf { "space" in it && it.size in 2..9 } ?: BoardShape.DEFAULT_BOTTOM; set(v) = set("bottom", v.joinToString(" "))
    var extraRow: List<String> get() = text("extraRow").split(' ').filter { it.isNotEmpty() }.take(12); set(v) = set("extraRow", v.joinToString(" "))

    /** The six money symbols in their places. Until someone chooses, the phone's region does. */
    var money: List<String> get() = text("money").split(' ').map { Money.tidy(it) }.filter { it.isNotEmpty() }.let { if (it.isEmpty()) moneyAtStart else Money.fill(it) }; set(v) = set("money", v.joinToString(" "))
    val moneyChosen get() = text("money").isNotEmpty()
    fun moneyBack() { if (page != null) follow("money") else store.edit().remove("money").apply() }

    // Looks
    var lookId: String get() = text("look", Looks.DEFAULT); set(v) = set("look", v)
    var nightLookId: String get() = text("nightLook", Looks.DEFAULT); set(v) = set("nightLook", v)
    val mine: List<Look> get() = try { JSONArray(text("myLooks", "[]")).let { a -> List(a.length()) { Look.from(a.getJSONObject(it)) } } } catch (_: Exception) { emptyList() }
    fun keep(l: Look) { val rest = mine.filter { it.id != l.id }; set("myLooks", JSONArray((listOf(l) + rest).take(200).map { it.json() }).toString()) }
    fun drop(id: String) = set("myLooks", JSONArray(mine.filter { it.id != id }.map { it.json() }).toString())
    fun look(id: String): Look = Looks.byId(id) ?: mine.firstOrNull { it.id == id } ?: Looks.byId(Looks.DEFAULT)!!
    fun currentLook(night: Boolean): Look = look(if (on("dayNight") && night) nightLookId else lookId)
    /** The theme with this person's own keycaps on top. The same one again as long as nothing changed. */
    fun shaped(l: Look): Look {
        val k = listOf(num("capGapX"), num("capGapY"), num("capRound"), num("hintScale"), pick("capShape")); if (k == PLAIN) return l; if (l === shapedFrom && k == shapedBy) return shapedTo!!
        fun off(key: String, by: Float, most: Float) = (l.f(key) + by * most).coerceIn(0f, Look.FIELD[key]!!.max)
        var x = l.with("gapX", off("gapX", num("capGapX"), 0.2f)).with("gapY", off("gapY", num("capGapY"), 0.2f)).with("hintSize", (l.f("hintSize") * num("hintScale")).coerceIn(0.15f, 0.9f))
        val sh = pick("capShape"); if (sh != "own" && sh != l.s("shape")) { x = x.with("shape", sh); if (l.s("shape") in setOf("none", "line")) x = x.with("keyA", max(0.5f, l.f("keyA"))).with("actA", max(0.5f, l.f("actA"))) }
        x = x.with("radius", off("radius", num("capRound"), 0.8f)); shapedFrom = l; shapedBy = k; shapedTo = x; return x
    }
    private var shapedFrom: Look? = null; private var shapedBy: List<Any>? = null; private var shapedTo: Look? = null

    // App rows: what the strip shows inside each app.
    fun row(app: String): List<String>? = try { JSONObject(text("rows", "{}")).optJSONArray(app)?.let { a -> List(a.length()) { a.getString(it) } } } catch (_: Exception) { null }
    fun setRow(app: String, row: List<String>?) { val o = try { JSONObject(text("rows", "{}")) } catch (_: Exception) { JSONObject() }; if (row == null) o.remove(app) else o.put(app, JSONArray(row)); set("rows", o.toString()) }
    val rowApps: List<String> get() = try { JSONObject(text("rows", "{}")).keys().asSequence().toList() } catch (_: Exception) { emptyList() }

    // Shortcuts
    var shortcuts: List<Shortcut>
        get() = try { JSONArray(text("shortcuts", "[]")).let { a -> List(a.length()) { val o = a.getJSONObject(it); Shortcut(o.getString("t"), o.getString("x"), o.optBoolean("a")) } } } catch (_: Exception) { emptyList() }
        set(v) = set("shortcuts", JSONArray(v.map { JSONObject().put("t", it.trigger).put("x", it.text).put("a", it.auto) }).toString())

    /** Words this person never wants to see offered. They are still fine to type. */
    var muted: Set<String> get() = text("muted").split(' ').filter { it.isNotEmpty() }.toSet(); set(v) = set("muted", v.joinToString(" "))
    /** Words that always turn into another. */
    var always: Map<String, String>
        get() = try { JSONObject(text("always", "{}")).let { o -> o.keys().asSequence().associateWith { o.getString(it) } } } catch (_: Exception) { emptyMap() }
        set(v) = set("always", JSONObject(v).toString())

    /** Everything the person set, without anything they typed. */
    fun backup(): String { val o = JSONObject(); for ((k, v) in store.all) if (v != null && k !in PASSING) o.put(k, v); return JSONObject().put("app", "keyboard").put("version", 1).put("settings", o).toString(1) }
    fun restore(s: String): Boolean = try {
        val o = JSONObject(s); require(o.getString("app") == "keyboard"); val x = o.getJSONObject("settings"); val e = store.edit().clear()
        for (k in x.keys()) if (k !in PASSING && fits(k, x.get(k))) when (val v = x.get(k)) {
            is Boolean -> e.putBoolean(k, v)
            is String -> e.putString(k, v)
            is Number -> if (SPEC[k]?.kind == Setting.Kind.RANGE) e.putFloat(k, v.toFloat().coerceIn(SPEC[k]!!.min, SPEC[k]!!.max)) else if (v is Long) e.putLong(k, v) else e.putInt(k, v.toInt())
        }
        e.commit()
    } catch (_: Exception) { false }

    /** A damaged file, or one somebody edited, must not leave a value the keyboard can't read. That setting then keeps its usual value. */
    private fun fits(k: String, v: Any) = when (SPEC[k]?.kind) { Setting.Kind.SWITCH -> v is Boolean; Setting.Kind.RANGE -> v is Number; Setting.Kind.CHOICE -> v is String; null -> true }

    companion object {
        /** Kept beside the settings, but none. An erase is a signal to the running keyboard, which would forget the thumbs again. The others are from the time this app took over from an earlier name. */
        private val PASSING = setOf("forget", "moved", "moveNot", "oldStays")
        private val PLAIN = listOf<Any>(0f, 0f, 0f, 1f, "own")
        private val S = Setting.Kind.SWITCH; private val R = Setting.Kind.RANGE; private val O = Setting.Kind.CHOICE
        private fun ch(vararg p: String) = p.map { it.substringBefore('=') to it.substringAfter('=') }
        /** Looks and rows an app may have for itself, beside the switches below. */
        val TEXTS = setOf("look", "nightLook", "bottom", "extraRow", "language", "voiceLanguage", "voiceAlso", "money")
        /** These have one answer for the whole phone. */
        /** What Fix it all does is what typing does, until someone says otherwise. */
        val FOLLOWS = mapOf("allCaps" to "autoCaps", "allNames" to "capWords", "allTwo" to "twoCaps", "allAfter" to "spaceAfter", "allBefore" to "spaceBefore", "allQuotes" to "curly", "allDots" to "dots", "allDash" to "dash")
        val SHARED = setOf("speedText", "speedMarks", "speedCaps", "speedDigits", "speedLevel", "speedLength", "speedHelp", "historyDays", "draftDays", "copyDays", "copies", "toPc")
        /** What the region gives, set when the keyboard starts. */
        @Volatile var moneyAtStart: List<String> = Money.start("$")
        /** Switches for something this phone doesn't have. They are not shown anywhere. */
        @Volatile var away: Set<String> = setOf("toPc")
        /** What the app that takes copies to the PC is called here. */
        @Volatile var pcApp = "LinkWand"
        val ALL = listOf(
            Setting("fix", "correct", "Fix my typing slips", "It weighs where your thumbs landed and which words you use.", O, "gentle", options = ch("off=Off", "gentle=Gentle", "full=Full"), head = "Autocorrect", also = "auto correct autocorrect correction spelling spell check typo mistake wrong word"),
            Setting("gapFix", "correct", "Put in missed spaces", "alsomake becomes also make. It works on its own, with autocorrect on Gentle too. Delete right after joins them again, and that word is then left alone. Careful does only the clearest ones, Eager also those it is less sure of.", O, "normal", options = ch("off=Off", "careful=Careful", "normal=Normal", "eager=Eager"), head = "Missed spaces", also = "space spacing between words split joined together run glued missing gap autocorrect auto separate"),
            Setting("fitApp", "correct", "Fit it to the app", "Mail and documents get Full. Code and terminals are left alone. An app you set yourself keeps your choice.", S, true, head = "Autocorrect", also = "autocorrect per app email code"),
            Setting("undoFix", "correct", "Delete takes a fix back", "Press delete right after a fix and your own word returns. It then stays as it is from now on.", S, true, head = "Autocorrect", also = "autocorrect undo revert"),
            Setting("learnWords", "correct", "Learn the words I use", "Names, slang and any language. Kept on this phone, never from password or private fields.", S, true, head = "Autocorrect", also = "dictionary personal words saved"),
            Setting("suggest", "correct", "Finish the word", "Up to three words above the keys, as soon as you pause inside one.", S, true, head = "Suggestions", also = "word suggestions suggest prediction predict bar complete"),
            Setting("nextWord", "correct", "Suggest the next word", "Learned only from what you write, so it starts empty and gets better every day.", S, true, head = "Suggestions", also = "word suggestions suggest prediction predict"),
            Setting("emojiIdeas", "correct", "Suggest emoji", "pizza brings up 🍕. It also learns which emoji you put after which word, in any language.", S, true, head = "Suggestions", also = "emoji suggestions suggest smiley prediction"),
            Setting("emojiPut", "correct", "Tapping an emoji", "While you're still typing the word, the emoji takes its place. After a space the word stays, and the emoji goes behind it. One tap brings a word back. Numbers work the same way.", O, "fit", options = ch("fit=Swap, or add after a space", "swap=Always swap", "add=Always add"), head = "Suggestions", also = "emoji suggestions replace instead word behind after next to keep swap number smiley"),
            Setting("numberIdeas", "correct", "Help with numbers", "12*45= brings up 540, and 7:30 brings up AM and PM.", S, true, head = "Suggestions", also = "calculator math sum time suggestions numbers digits"),
            Setting("suggestAll", "correct", "Also where an app asks for none", "Some apps switch suggestions off for every keyboard. Nothing is changed there by itself, and nothing is learned.", S, true, head = "Suggestions", also = "suggestions missing not showing empty"),
            Setting("tapWord", "correct", "Tap a word to change it", "Shows what you had typed, other words, and Never change.", S, true, head = "Suggestions", also = "suggestions replace alternatives"),
            Setting("autoCaps", "correct", "Capital at sentence start", "Only where the app asks for it.", S, true, head = "Capitals", also = "auto capital capitalization uppercase shift formatting"),
            Setting("capWords", "correct", "I, days and months", "monday turns into Monday. In languages that write them so.", S, true, head = "Capitals", also = "capital capitalization formatting"),
            Setting("twoCaps", "correct", "TWo capitals", "THis turns into This.", S, true, head = "Capitals", also = "capital capitalization formatting"),
            Setting("doubleSpace", "correct", "Two spaces make a full stop", "", S, true, head = "Punctuation and spaces", also = "period dot double space punctuation formatting"),
            Setting("spaceAfter", "correct", "Space after a comma", "Also after ! and ?, when you go straight on with the next word.", S, true, head = "Punctuation and spaces", also = "auto space spacing punctuation formatting"),
            Setting("spaceBefore", "correct", "No space before a comma", "Also before . ! and ?, when you had already pressed space.", S, true, head = "Punctuation and spaces", also = "auto space spacing punctuation formatting"),
            Setting("pairs", "correct", "Close brackets and quotes", "( gives () with the cursor inside.", S, false, head = "Punctuation and spaces", also = "bracket parenthesis quote pair punctuation formatting"),
            Setting("curly", "correct", "Curly quotes", "“Like this” in place of \"this\".", S, false, head = "Punctuation and spaces", also = "smart quotes apostrophe punctuation formatting"),
            Setting("dots", "correct", "Three dots become …", "", S, false, head = "Punctuation and spaces", also = "ellipsis punctuation formatting"),
            Setting("dash", "correct", "Two hyphens become a dash", "", S, false, head = "Punctuation and spaces", also = "hyphen em dash punctuation formatting"),

            Setting("allSpell", "fixall", "Spelling", "How sure it has to be. Your own words and rules always count.", O, "full", options = ch("off=Leave it", "gentle=Clear slips", "full=Everything"), head = "Words", also = "fix it all button whole message autocorrect"),
            Setting("allCaps", "fixall", "Capital at sentence start", "", S, true, head = "Capitals", also = "fix it all button"),
            Setting("allNames", "fixall", "I, days and months", "", S, true, head = "Capitals", also = "fix it all button"),
            Setting("allTwo", "fixall", "TWo capitals", "", S, true, head = "Capitals", also = "fix it all button"),
            Setting("allAfter", "fixall", "Space after a comma", "Also after ! and ?.", S, true, head = "Spaces", also = "fix it all button"),
            Setting("allBefore", "fixall", "No space before a comma", "Also before . ! and ?.", S, true, head = "Spaces", also = "fix it all button"),
            Setting("allSplit", "fixall", "Missing space between words", "alsomake becomes also make.", S, true, head = "Spaces", also = "fix it all button space spacing split joined missing"),
            Setting("allGaps", "fixall", "One space between words", "Where two or more slipped in.", S, true, head = "Spaces", also = "fix it all button"),
            Setting("allQuotes", "fixall", "Curly quotes", "", S, false, head = "Signs", also = "fix it all button"),
            Setting("allDots", "fixall", "Three dots become …", "", S, false, head = "Signs", also = "fix it all button"),
            Setting("allDash", "fixall", "Two hyphens become a dash", "", S, false, head = "Signs", also = "fix it all button"),
            Setting("allStop", "fixall", "Full stop at the end", "If the last sentence has none.", S, false, head = "Signs", also = "fix it all button"),
            Setting("onTouch", "typing", "Type on touch", "Letters appear the moment your thumb lands. Off: they appear when it lifts, like most keyboards.", S, true, head = "Speed", also = "weird different used to other keyboard"),
            Setting("learn", "typing", "Learn my thumbs", "Moves each key's hidden target to where you really hit it. Never in password or private fields.", S, true, head = "Speed"),
            Setting("smartEdges", "typing", "Smart edges", "A touch between two keys goes to the one you most likely meant. Clear touches are never changed.", S, true, head = "Speed"),
            Setting("swipe", "typing", "Swipe to type", "Slide from letter to letter without lifting, and the word appears. Tapping works as before, mix both as you like.", S, false, head = "Swiping", also = "glide gesture typing slide"),
            Setting("swipeSpace", "typing", "Space between swiped words", "The next word or letter gets its space by itself. A comma or full stop sits right behind the word.", S, true, head = "Swiping"),
            Setting("swipeLine", "typing", "Show the line", "A line of light follows your finger.", S, true, head = "Swiping"),
            Setting("symbolsReturn", "typing", "Back to letters after space", "After typing a symbol and a space, the letters return.", S, true, head = "Writing"),
            Setting("appLanguage", "typing", "Remember my language in each app", "Each app opens with the language you last used there.", S, false, head = "Writing", also = "per app language"),
            Setting("longPress", "typing", "Long press time", "How long to hold a key for more letters.", R, 260f, 140f, 600f, "ms", head = "Gestures"),
            Setting("flick", "typing", "Flick down for symbols", "Pull a key down to type its small symbol.", S, false, head = "Gestures"),
            Setting("spaceSlide", "typing", "Slide on space to move", "Moves the cursor left and right.", S, true, head = "Gestures"),
            Setting("deleteSlide", "typing", "Slide on delete for words", "Slide left to take words away, back right to return them.", S, true, head = "Gestures"),
            Setting("enterHold", "typing", "Hold enter for a new line", "Even where enter sends the message.", S, true, head = "Gestures"),

            Setting("numberRow", "board", "Number row", "Numbers always on top.", S, false, head = "Rows"),
            Setting("hints", "board", "Small symbols on keys", "Shows what a long press gives.", S, true, head = "Rows"),
            Setting("strip", "board", "Strip above the keys", "Your app row, copies, drafts and voice.", S, true, head = "Rows"),
            Setting("height", "board", "Key height", "1.00 is as tall as most keyboards.", R, 1f, 0.7f, 1.45f, "×", head = "Size"),
            Setting("heightWide", "board", "Key height, phone sideways", "", R, 1f, 0.7f, 1.45f, "×", head = "Size"),
            Setting("letterScale", "board", "Letter size", "On top of the theme's own size.", R, 1f, 0.7f, 1.4f, "×", head = "Size"),
            Setting("capGapX", "board", "Space between keys", "Less space makes wider keys.", R, 0f, -1f, 1f, "own", head = "Keycaps", also = "keycap key cap size width gap spacing"),
            Setting("capGapY", "board", "Space between rows", "Less space makes taller keys.", R, 0f, -1f, 1f, "own", head = "Keycaps", also = "keycap key cap size height gap spacing"),
            Setting("capRound", "board", "Roundness", "From sharp corners to very round ones.", R, 0f, -1f, 1f, "own", head = "Keycaps", also = "keycap key cap corner radius rounded shape"),
            Setting("capShape", "board", "Shape", "On top of any theme.", O, "own", options = ch("own=The theme's own", "round=Rounded", "square=Square", "pill=Pill", "circle=Circle", "hex=Hexagon", "cut=Cut corners", "leaf=Leaf", "slant=Slanted", "arch=Arch", "line=Underline", "none=No outline"), head = "Keycaps", also = "keycap key cap shape outline"),
            Setting("hintScale", "board", "Small symbol size", "The little signs in the corner of each key.", R, 1f, 0.5f, 1.8f, "×", head = "Keycaps", also = "keycap hint symbol size"),
            Setting("edge", "board", "Keys down to the edge", "Hides Android's own arrow and globe below the keys. Hide and Other keyboard are in the menu. For Android 15 and newer.", S, false, head = "Size", also = "bottom gap space globe arrow edge to edge full"),
            Setting("lift", "board", "Space below", "Raises the keys from the bottom edge.", R, 0f, 0f, 60f, "dp", head = "Size"),
            Setting("oneHand", "board", "One hand", "Moves all keys to one side.", O, "off", options = ch("off=Off", "left=Left", "right=Right"), head = "Hands", also = "small"),
            Setting("oneHandWidth", "board", "One hand width", "", R, 0.8f, 0.6f, 0.95f, "×", head = "Hands"),
            Setting("splitWide", "board", "Split, phone sideways", "An empty middle, so both thumbs reach.", R, 0.18f, 0f, 0.4f, "×", head = "Hands"),
            Setting("arrangement", "board", "Latin letters", "For every language written in Latin letters.", O, "auto", options = Langs.ARRANGEMENTS.toList(), head = "Letters"),
            Setting("nativeDigits", "board", "Numbers in my script", "For languages that have their own.", S, false, head = "Letters"),

            Setting("haptic", "feel", "Vibration", "A small tick under each key.", S, true, head = "Touch"),
            Setting("hapticForce", "feel", "Vibration strength", "", R, 0.35f, 0.05f, 1f, head = "Touch"),
            Setting("sound", "feel", "Key sounds", "Each theme has its own. Silent when your phone is silent.", S, false, head = "Sound"),
            Setting("volume", "feel", "Sound volume", "", R, 0.35f, 0.05f, 1f, head = "Sound"),
            Setting("effects", "feel", "Effects", "All light, sparks and movement together. At zero nothing moves.", R, 1f, 0f, 1.5f, "×", head = "Effects"),
            Setting("calmSaver", "feel", "Calm in battery saver", "Turns effects off while the phone saves battery.", S, true, head = "Effects"),
            Setting("dayNight", "feel", "Follow day and night", "Uses your night theme when the phone is dark.", S, false, head = "Effects"),

            Setting("history", "memory", "Keep what I type", "Everything: also what was sent or deleted, to search and use again. It is locked with your finger or screen lock and stays on this phone.", O, "", options = ch("all=Everything", "unsent=Only unsent", "none=Nothing"), head = "History", also = "history typed sent deleted messages log saved find old text recover"),
            Setting("historyDays", "memory", "Forget it after", "", R, 30f, 1f, 365f, "days", head = "History", also = "history how long"),
            Setting("drafts", "memory", "Keep half-typed text", "In every app, by itself and while you type, so it is safe however you leave. What was sent or deleted stays for an hour. Never from passwords, private browsing, number boxes or terminals.", S, true, head = "Drafts", also = "saved unsent lost text"),
            Setting("draftOffer", "memory", "Offer it when I come back", "A small Put back for a few seconds, if the field is empty again. Once for each text, and nothing ever goes in by itself.", S, true, head = "Drafts"),
            Setting("draftDays", "memory", "Forget drafts after", "", R, 7f, 1f, 30f, "days", head = "Drafts"),
            Setting("copies", "memory", "Keep what I copy", "Text only. Anything an app marks as secret is skipped.", S, true, head = "Copies", also = "clipboard history paste saved"),
            Setting("copyOffer", "memory", "Offer a new copy", "Shows it on the strip for a minute.", S, true, head = "Copies"),
            Setting("toPc", "memory", "Send copies to my PC", "Copy here, paste on your PC. {pc} takes them over. What looks like a password, a code or a card number asks you first.", S, true, head = "Copies", also = "linkwand sidekick computer windows laptop clipboard sync share"),
            Setting("copyDays", "memory", "Forget copies after", "Pinned ones stay.", R, 3f, 1f, 30f, "days", head = "Copies"),

            Setting("speedText", "speed", "What to type", "Sentences are in English. Words come in your own language where there are some.", O, "lines", options = ch("lines=Sentences", "words=Words", "free=Type freely"), head = "Speed test", also = "speed test typing race wpm monkeytype practice"),
            Setting("speedMarks", "speed", "Punctuation", "On: full stops, commas and the like are in the text and count. Off: there are none.", S, true, head = "Speed test", also = "speed test strict period comma accuracy"),
            Setting("speedCaps", "speed", "Capitals", "On: capitals count. Off: everything is small.", S, true, head = "Speed test", also = "speed test strict uppercase shift accuracy"),
            Setting("speedDigits", "speed", "Numbers", "Puts numbers into the text.", S, false, head = "Speed test", also = "speed test strict digits"),
            Setting("speedLevel", "speed", "How hard", "Short everyday words, ordinary ones, or long and tricky ones.", O, "normal", options = ch("easy=Easy", "normal=Normal", "hard=Hard"), head = "Speed test", also = "speed test difficulty tough"),
            Setting("speedLength", "speed", "How long", "", O, "short", options = ch("short=Short", "medium=Medium", "long=Long"), head = "Speed test", also = "speed test length words"),
            Setting("speedHelp", "speed", "Autocorrect helps", "Off: no fixes and no suggestions, so only your thumbs count. On: they help as usual, and those results are kept apart.", S, false, head = "Speed test", also = "speed test autocorrect suggestions fair"),

            Setting("voicePlace", "voice", "Where speech is understood", "On this phone keeps your voice here, if your phone has it for your language.", O, "phone", options = ch("phone=On this phone first", "any=Phone's speech service"), head = "Listening"),
            Setting("voiceStop", "voice", "Stop after silence", "", R, 6f, 2f, 20f, "s", head = "Listening"),
            Setting("voiceLatin", "voice", "Write in my keyboard's letters", "If speech comes back in another script than your keys, it is spelled out in the letters you type with.", S, true, head = "Writing"),
            Setting("voiceFillers", "voice", "Leave out filler sounds", "The list is yours to change.", S, true, head = "Writing"),
            Setting("voiceCommands", "voice", "Spoken edits", "Say \"delete that\" or \"new line\". The words are yours to change.", S, true, head = "Writing"),
        )
        val SPEC = ALL.associateBy { it.key }
    }
}

/** A few letters that stand for more. [auto]: turns by itself after a space, only for exactly these letters. */
data class Shortcut(val trigger: String, val text: String, val auto: Boolean) {
    fun fill(copy: String, now: java.util.Date = java.util.Date()): String = text
        .replace("{date}", java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(now))
        .replace("{time}", java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(now))
        .replace("{copy}", copy)
}
