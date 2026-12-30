package com.urujlabs.thumbolt.look

import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/** One thing about a look that can be changed. The editor, sharing, undo and reset are all made from this list. */
class Field(val key: String, val group: String, val title: String, val info: String, val kind: Kind, val default: Any, val min: Float = 0f, val max: Float = 1f, val options: List<Pair<String, String>> = emptyList(), val only: ((Look) -> Boolean)? = null) {
    enum class Kind { COLOR, RANGE, CHOICE, SWITCH }
}

class Look(val id: String, val name: String, given: Map<String, Any> = emptyMap(), val family: String = "Mine", val about: String = "") {
    /** Numbers are kept to three places, so a shared look comes back exactly as it was. */
    private val v: Map<String, Any> = if (given.values.any { it is Float }) given.mapValues { (_, x) -> if (x is Float) (x * 1000).roundToInt() / 1000f else x } else given
    operator fun get(k: String): Any = v[k] ?: FIELD[k]!!.default
    fun c(k: String) = get(k) as Int
    fun f(k: String) = get(k) as Float
    fun s(k: String) = get(k) as String
    fun b(k: String) = get(k) as Boolean
    fun with(k: String, value: Any) = Look(id, name, v + (k to value), family, about)
    fun named(newId: String, newName: String) = Look(newId, newName, v, "Mine", about)
    val dark: Boolean get() = Colors.light(c("bg1")) < 0.4f
    override fun equals(other: Any?) = other is Look && other.id == id && other.name == name && FIELDS.all { other[it.key] == get(it.key) }
    override fun hashCode() = id.hashCode()

    fun json(): JSONObject = JSONObject().apply {
        put("id", id); put("name", name)
        for (f in FIELDS) { val x = this@Look[f.key]; if (x != f.default) put(f.key, when (x) { is Int -> Colors.hex(x); is Float -> (x * 1000).roundToInt() / 1000.0; else -> x }) }
    }

    companion object {
        const val VERSION = 1

        /** Reads a look from anywhere, including text a stranger shared: unknown or odd values fall back to normal ones. */
        fun from(o: JSONObject): Look {
            val m = HashMap<String, Any>()
            for (f in FIELDS) {
                if (!o.has(f.key)) continue
                when (f.kind) {
                    Field.Kind.COLOR -> Colors.parse(o.optString(f.key))?.let { m[f.key] = it }
                    Field.Kind.RANGE -> o.optDouble(f.key, Double.NaN).toFloat().let { if (it.isFinite()) m[f.key] = it.coerceIn(f.min, f.max) }
                    Field.Kind.CHOICE -> o.optString(f.key).let { x -> if (f.options.any { it.first == x }) m[f.key] = x }
                    Field.Kind.SWITCH -> m[f.key] = o.optBoolean(f.key)
                }
            }
            return Look(o.optString("id").take(40).ifEmpty { "mine" }, o.optString("name").take(40).ifEmpty { "Untitled" }, m)
        }

        private fun ch(vararg p: String) = p.map { it.substringBefore('=') to it.substringAfter('=') }
        private val C = Field.Kind.COLOR; private val R = Field.Kind.RANGE; private val O = Field.Kind.CHOICE; private val S = Field.Kind.SWITCH
        private fun hex(s: String) = Colors.parse(s)!!

        val FIELDS: List<Field> = listOf(
            Field("bgKind", "Background", "Pattern", "What is drawn behind the keys.", O, "glow", options = ch("solid=Plain", "fade=Fade", "glow=Soft glow", "aurora=Aurora", "grid=Horizon grid", "stars=Stars", "waves=Waves", "dots=Dots", "lines=Scan lines", "carbon=Carbon", "circuit=Circuit", "paper=Paper", "hills=Hills", "bubbles=Bubbles", "rays=Rays", "photo=My photo")),
            Field("bg1", "Background", "Main color", "The base of the board.", C, hex("#0B0E14")),
            Field("bg2", "Background", "Second color", "Mixed in by the pattern.", C, hex("#1B2340")),
            Field("bg3", "Background", "Third color", "A small touch in some patterns.", C, hex("#3A2A6B")),
            Field("bgForce", "Background", "Pattern strength", "How clearly the pattern shows.", R, 0.7f),
            Field("bgLive", "Background", "Reacts to typing", "The background moves while you type and stands still when you stop.", R, 0.5f),
            Field("photoDim", "Background", "Photo dimming", "Darkens or lightens your photo so letters stay readable.", R, 0.45f, only = { it.s("bgKind") == "photo" }),

            Field("shape", "Keys", "Shape", "The outline of every key.", O, "round", options = ch("round=Rounded", "pill=Pill", "circle=Circle", "square=Square", "cut=Cut corners", "hex=Hexagon", "leaf=Leaf", "slant=Slanted", "arch=Arch", "line=Underline", "none=No outline")),
            Field("radius", "Keys", "Corner roundness", "From sharp to very round.", R, 0.28f, only = { it.s("shape") in setOf("round", "cut", "slant", "leaf") }),
            Field("fill", "Keys", "Material", "What the keys are made of.", O, "flat", options = ch("flat=Flat", "fade=Soft fade", "glass=Glass", "outline=Outline only", "raised=Raised", "cap=Keycap", "inset=Pressed in", "neon=Neon tube")),
            Field("key", "Keys", "Letter keys", "Color of the letter keys.", C, hex("#232A3B")),
            Field("keyA", "Keys", "Letter keys, strength", "Lower lets the background through.", R, 0.8f),
            Field("act", "Keys", "Side keys", "Shift, delete, symbols and the like.", C, hex("#171C2A")),
            Field("actA", "Keys", "Side keys, strength", "Lower lets the background through.", R, 0.8f),
            Field("gapX", "Keys", "Space between keys", "Sideways. Touches never fall into the gap.", R, 0.08f, 0f, 0.3f),
            Field("gapY", "Keys", "Space between rows", "Up and down.", R, 0.10f, 0f, 0.3f),
            Field("line", "Keys", "Edge line", "Thickness of the line around each key.", R, 0f, 0f, 1f),
            Field("lineC", "Keys", "Edge line color", "", C, hex("#5B6B95")),
            Field("depth", "Keys", "Depth", "How far keys stand out.", R, 0.4f, only = { it.s("fill") in setOf("raised", "cap", "inset", "glass", "neon") }),

            Field("text", "Letters", "Letter color", "", C, hex("#EEF2FF")),
            Field("actText", "Letters", "Side key icons", "", C, hex("#AAB6D8")),
            Field("hint", "Letters", "Small symbols", "The hint in the corner of each key.", C, hex("#7785AB")),
            Field("font", "Letters", "Typeface", "", O, "system", options = ch("system=Standard", "medium=Medium", "light=Light", "thin=Thin", "black=Heavy", "condensed=Narrow", "mono=Typewriter", "serif=Book", "casual=Handwritten", "cursive=Script", "caps=Small capitals")),
            Field("bold", "Letters", "Bold", "", S, false),
            Field("size", "Letters", "Letter size", "", R, 0.45f, 0.2f, 0.8f),
            Field("hintSize", "Letters", "Small symbol size", "", R, 0.4f, 0.2f, 0.9f),
            Field("case", "Letters", "Capitals on keys", "Only how the keys look. What you type is not changed.", O, "typed", options = ch("typed=As typed", "upper=Always capitals")),
            Field("textGlow", "Letters", "Letter glow", "", R, 0f),

            Field("accent", "Color of light", "Accent", "Enter, highlights and effects.", C, hex("#7C9BFF")),
            Field("accent2", "Color of light", "Second accent", "Effects fade towards this.", C, hex("#C86BFF")),
            Field("onAccent", "Color of light", "On accent", "The icon on the enter key.", C, hex("#0B0E14")),
            Field("fxColor", "Color of light", "Effect colors", "", O, "two", options = ch("one=Accent", "two=Both accents", "rainbow=Rainbow", "speed=By speed, cool to hot", "place=By place on the board")),

            Field("press", "Movement", "When pressed", "How a key moves under your thumb.", O, "sink", options = ch("sink=Sinks", "lift=Lifts", "shrink=Shrinks", "grow=Grows", "flash=Lights up", "invert=Swaps colors", "tilt=Tilts", "wobble=Wobbles")),
            Field("fadeMs", "Movement", "Afterglow", "How long a key stays lit after you lift.", R, 0.45f),
            Field("bubble", "Movement", "Letter above thumb", "Shows the letter you hit, above your thumb.", S, true),
            Field("glow", "Effects", "Glow", "Light under your thumb.", R, 0.6f),
            Field("ripple", "Effects", "Ripple", "A ring that runs over the keys.", R, 0.3f),
            Field("trail", "Effects", "Trail", "A line of light from key to key.", R, 0.4f),
            Field("sparks", "Effects", "Sparks", "Small pieces fly off each key.", R, 0.25f),
            Field("spark", "Effects", "Spark shape", "", O, "dots", options = ch("dots=Dots", "squares=Pixels", "stars=Stars", "petals=Petals", "bubbles=Bubbles", "streaks=Streaks", "snow=Snow", "embers=Embers", "drops=Ink drops"), only = { it.f("sparks") > 0f }),
            Field("wave", "Effects", "Key wave", "Neighbor keys bounce as the ring passes.", R, 0f),
            Field("letters", "Effects", "Flying letters", "The letter you typed floats up and fades.", R, 0f),
            Field("edge", "Effects", "Edge light", "The rim of the board lights up with your speed.", R, 0.3f),
            Field("sound", "Sound", "Key sound", "Plays only if sound is on in Feel.", O, "soft", options = ch("soft=Soft tap", "clack=Clack", "thock=Deep thock", "typewriter=Typewriter", "bubble=Bubble", "marble=Marble", "wood=Wood", "synth=Synth notes", "laser=Laser", "drop=Water drop", "paper=Paper", "pixel=8-bit")),
        )
        val FIELD: Map<String, Field> = FIELDS.associateBy { it.key }
        val GROUPS: List<String> = FIELDS.map { it.group }.distinct()
    }
}

object Colors {
    fun hex(c: Int) = if (c ushr 24 == 0xFF) "#%06X".format(c and 0xFFFFFF) else "#%08X".format(c)
    fun parse(s: String): Int? {
        val t = s.trim().removePrefix("#")
        if (t.length != 6 && t.length != 8 || t.any { it !in "0123456789abcdefABCDEF" }) return null
        val n = t.toLong(16)
        return if (t.length == 6) (n or 0xFF000000).toInt() else n.toInt()
    }
    fun a(c: Int, alpha: Float) = (c and 0xFFFFFF) or ((((c ushr 24) * alpha.coerceIn(0f, 1f)).roundToInt()) shl 24)
    fun mix(x: Int, y: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f); var r = 0
        for (sh in intArrayOf(24, 16, 8, 0)) { val p = x ushr sh and 255; val q = y ushr sh and 255; r = r or (((p + (q - p) * k).roundToInt()) shl sh) }
        return r
    }
    private fun lin(v: Int): Double { val s = v / 255.0; return if (s <= 0.04045) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4) }
    fun luminance(c: Int) = 0.2126 * lin(c ushr 16 and 255) + 0.7152 * lin(c ushr 8 and 255) + 0.0722 * lin(c and 255)
    fun light(c: Int): Float = luminance(c).pow(1 / 2.2).toFloat()
    fun contrast(a: Int, b: Int): Double { val x = luminance(a); val y = luminance(b); return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05) }
    /** Color [c] laid over [under]. */
    fun over(c: Int, under: Int, alpha: Float = 1f) = mix(under or (0xFF shl 24), c or (0xFF shl 24), (c ushr 24) / 255f * alpha)
    fun hsv(h: Float, s: Float, v: Float): Int {
        val hh = ((h % 360f) + 360f) % 360f / 60f; val c = v * s; val x = c * (1 - abs(hh % 2 - 1)); val m = v - c
        val (r, g, b) = when (hh.toInt()) { 0 -> Triple(c, x, 0f); 1 -> Triple(x, c, 0f); 2 -> Triple(0f, c, x); 3 -> Triple(0f, x, c); 4 -> Triple(x, 0f, c); else -> Triple(c, 0f, x) }
        return (0xFF shl 24) or (((r + m) * 255).roundToInt() shl 16) or (((g + m) * 255).roundToInt() shl 8) or ((b + m) * 255).roundToInt()
    }
    fun toHsv(c: Int): FloatArray {
        val r = (c ushr 16 and 255) / 255f; val g = (c ushr 8 and 255) / 255f; val b = (c and 255) / 255f
        val mx = maxOf(r, g, b); val mn = minOf(r, g, b); val d = mx - mn
        val h = when { d == 0f -> 0f; mx == r -> 60 * (((g - b) / d) % 6); mx == g -> 60 * ((b - r) / d + 2); else -> 60 * ((r - g) / d + 4) }
        return floatArrayOf((h + 360) % 360, if (mx == 0f) 0f else d / mx, mx)
    }
}
