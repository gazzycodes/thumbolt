package com.urujlabs.thumbolt.core

/** What a key does. CHAR types its text; everything else is an action. */
enum class Act { CHAR, SHIFT, BACKSPACE, SPACE, ENTER, SYMBOLS, SYMBOLS2, LETTERS, LANGUAGE, EMOJI, VOICE, LEFT, RIGHT, NUMPAD, PANEL, MONEY }

enum class Layer { LETTERS, SHIFTED, SYMBOLS, SYMBOLS2, NUMPAD }

/** One key on the board. [x],[y],[w],[h] is its whole tile: tiles touch each other, the drawn key is smaller. */
class Key(
    val act: Act,
    val text: String = "",
    val alts: List<String> = emptyList(),
    /** Small symbol in the corner; it is also the first of [alts]. So whoever looks at a key knows what holding it gives. */
    val hint: String? = null,
    val weight: Float = 1f,
) {
    var x = 0f; var y = 0f; var w = 0f; var h = 0f
    var row = 0; var index = 0
    val cx get() = x + w / 2
    val cy get() = y + h / 2
    val isChar get() = act == Act.CHAR
    /** Learned touches are kept under this name, so they survive a change of size or theme. */
    val id: String get() = if (act == Act.CHAR) text.lowercase() else act.name
    override fun toString() = if (isChar) text else act.name
}

class Board(val keys: List<Key>, val width: Float, val height: Float, val unit: Float, val rowHeight: Float, val layer: Layer) {
    val rows: List<List<Key>> = keys.groupBy { it.row }.toSortedMap().values.toList()
    fun find(act: Act) = keys.firstOrNull { it.act == act }
    fun find(text: String) = keys.firstOrNull { it.isChar && it.text == text }
}

/** How the board is put together. Every field is something the user can change. */
data class BoardShape(
    val width: Float,
    val rowHeight: Float,
    val numberRow: Boolean = false,
    val sideLeft: Float = 0f,
    val sideRight: Float = 0f,
    /** Empty space in the middle, for a wide phone held in two hands. */
    val split: Float = 0f,
    val bottom: List<String> = DEFAULT_BOTTOM,
    val showLanguageKey: Boolean = false,
    val hints: Boolean = true,
    /** What the comma and full stop keys turn into in address fields. */
    val left: String = ",",
    val right: String = ".",
    val nativeDigits: String? = null,
    /** An extra row the user made, one entry per key. Empty means none. */
    val extraRow: List<String> = emptyList(),
    /** The height of the board in rows. Pages with fewer rows get taller keys, so the board never changes size. */
    val fill: Int = 0,
    /** The six money symbols, see [Money]. */
    val money: List<String> = Money.fill(listOf("₹")),
) {
    companion object { val DEFAULT_BOTTOM = listOf("sym", "left", "space", "right", "enter") }
}

object BoardMaker {
    private const val DIGITS = "1234567890"

    fun make(lang: Lang, layer: Layer, s: BoardShape): Board {
        val rows = ArrayList<List<Key>>()
        if (s.extraRow.isNotEmpty() && layer != Layer.NUMPAD) rows += s.extraRow.map { Key(Act.CHAR, it) }
        when (layer) {
            Layer.LETTERS, Layer.SHIFTED -> letters(lang, layer == Layer.SHIFTED, s, rows)
            Layer.SYMBOLS -> symbols(false, s, rows)
            Layer.SYMBOLS2 -> symbols(true, s, rows)
            Layer.NUMPAD -> return numpad(s)
        }
        rows += bottomRow(layer, s).let { r -> if (s.hints) r.map(::marked) else r }
        val own = if (s.extraRow.isNotEmpty()) 1 else 0
        return place(if (s.hints && (layer == Layer.SYMBOLS || layer == Layer.SYMBOLS2)) rows.mapIndexed { i, r -> if (i < own) r else r.map(::marked) } else rows, s, layer)
    }

    private fun digits(s: BoardShape): List<Key> = DIGITS.mapIndexed { i, c ->
        val native = s.nativeDigits?.let { it[(c - '0')].toString() }
        val sup = "¹²³⁴⁵⁶⁷⁸⁹⁰"[i].toString()
        val frac = when (c) { '1' -> listOf("½", "⅓", "¼"); '2' -> listOf("⅔"); '3' -> listOf("¾"); '0' -> listOf("∅"); else -> emptyList() }
        if (native != null) Key(Act.CHAR, native, listOf(c.toString(), sup) + frac) else Key(Act.CHAR, c.toString(), listOf(sup) + frac)
    }

    private fun letters(lang: Lang, shifted: Boolean, s: BoardShape, out: MutableList<List<Key>>) {
        if (s.numberRow) out += digits(s)
        val src = if (shifted) lang.shifted else lang.rows
        src.forEachIndexed { r, row ->
            val last = r == src.lastIndex
            // Symbols sit on the letters in a fixed order, so the same place gives the same symbol in every language.
            val hintRow = when {
                src.size - r == 3 -> if (s.numberRow) HINTS_TOP_ALT else DIGITS
                src.size - r == 2 -> HINTS_MID
                last -> HINTS_LOW
                else -> ""
            }
            val keys = row.mapIndexed { i, t ->
                val hint = if (s.hints && row.size <= hintRow.length + 2) hintRow.getOrNull(i)?.toString()?.replace("¤", s.money[0]) else null
                val accents = lang.accents(t)
                Key(Act.CHAR, t, (listOfNotNull(hint) + accents + (if (hint == s.money[0]) s.money.subList(1, Money.FRONT) else emptyList())).distinct().filter { it != t }, hint)
            }
            out += if (last) (if (lang.hasShift) listOf(Key(Act.SHIFT, weight = 1.5f)) else emptyList()) + keys + Key(Act.BACKSPACE, weight = 1.5f) else keys
        }
    }

    private const val HINTS_TOP_ALT = "%\\|=[]<>{}"
    private const val HINTS_MID = "@#¤_&-+()"
    private const val HINTS_LOW = "*\"':;!?/"

    private fun k(t: String, vararg alts: String) = Key(Act.CHAR, t, alts.toList())

    private fun symbols(second: Boolean, s: BoardShape, out: MutableList<List<Key>>) {
        if (!second) {
            out += digits(s)
            out += listOf(k("@"), k("#", "№"), cash(s, 0), cash(s, 1), k("_"), k("&", "§"), k("-", "–", "—", "·"), k("+", "±"), k("(", "[", "{", "<"), k(")", "]", "}", ">"), k("/", "\\"))
            out += listOf(Key(Act.SYMBOLS2, weight = 1.5f), k("*", "★", "†", "×"), k("\"", "“", "”", "„", "«", "»"), k("'", "‘", "’", "‚", "‹", "›"), k(":"), k(";"), k("!", "¡"), k("?", "¿", "‽"), Key(Act.BACKSPACE, weight = 1.5f))
        } else {
            out += listOf(k("~"), k("`"), k("|"), k("•", "♪", "♥", "♠", "♦", "♣"), k("√"), k("π", "Π", "μ", "Ω"), k("÷"), k("×"), k("¶", "§"), k("∆"))
            out += listOf(cash(s, 2), cash(s, 3), cash(s, 4), cash(s, 5), k("^", "↑", "↓", "←", "→"), k("°", "′", "″"), k("=", "≠", "≈", "∞"), k("{"), k("}"), k("\\"))
            out += listOf(Key(Act.SYMBOLS, weight = 1.5f), k("%", "‰"), k("©", "®", "™", "℗"), k("✓", "✗", "☐"), k("["), k("]"), k("<", "≤", "«"), k(">", "≥", "»"), Key(Act.BACKSPACE, weight = 1.5f))
        }
    }

    private fun cash(s: BoardShape, i: Int) = Key(Act.CHAR, s.money[i], Money.held(s.money, i))
    /** On the symbol pages, and for comma and full stop, every key that gives more when held says so in its corner. */
    private fun marked(k: Key) = if (k.isChar && k.hint == null && k.alts.isNotEmpty() && k.alts[0] != Money.CHOOSE) Key(k.act, k.text, k.alts, k.alts[0], k.weight) else k

    private fun numpad(s: BoardShape): Board {
        val rows = listOf(
            listOf(k("+", "(", ")", "="), k("1", "½", "¼"), k("2", "²"), k("3", "³"), Key(Act.BACKSPACE)),
            listOf(k("-", "/", ":", "_"), k("4"), k("5"), k("6"), Key(Act.SPACE)),
            listOf(k("*", "×", "÷", "%"), k("7"), k("8"), k("9"), Key(Act.CHAR, "#", s.money + Money.CHOOSE)),
            listOf(Key(Act.LETTERS), k(",", ";"), k("0", "°"), k(".", ":"), Key(Act.ENTER)),
        )
        return place(if (s.hints) rows.map { r -> r.map(::marked) } else rows, s.copy(split = 0f), Layer.NUMPAD)
    }

    val STOPS = listOf("?", "!", ",", "'", "\"", "-", ":", ";", "…", "&", "@", "/")

    private fun bottomRow(layer: Layer, s: BoardShape): List<Key> = s.bottom.mapNotNull { t ->
        when (t) {
            "sym" -> Key(if (layer == Layer.LETTERS || layer == Layer.SHIFTED) Act.SYMBOLS else Act.LETTERS, weight = 1.5f)
            "left" -> Key(Act.CHAR, s.left, if (s.left == ",") listOf(";", "'", "\"", "-") else listOf(","))
            "right" -> Key(Act.CHAR, s.right, STOPS.filter { it != s.right })
            "space" -> Key(Act.SPACE, weight = 0f)
            "enter" -> Key(Act.ENTER, weight = 1.5f)
            "emoji" -> Key(Act.EMOJI)
            "voice" -> Key(Act.VOICE)
            "arrowLeft" -> Key(Act.LEFT)
            "arrowRight" -> Key(Act.RIGHT)
            "numpad" -> Key(Act.NUMPAD)
            "panel" -> Key(Act.PANEL)
            "language" -> Key(Act.LANGUAGE)
            else -> if (t.startsWith("=")) Key(Act.CHAR, t.substring(1)) else null
        }
    }.let { list ->
        if (!s.showLanguageKey || list.any { it.act == Act.LANGUAGE }) list
        else { val at = list.indexOfFirst { it.act == Act.SPACE }.coerceAtLeast(0); list.subList(0, at) + Key(Act.LANGUAGE) + list.subList(at, list.size) }
    }

    /** Lays the rows out so that every point of the board belongs to exactly one key. */
    private fun place(rows: List<List<Key>>, s0: BoardShape, layer: Layer): Board {
        val s = if (s0.fill > 0 && s0.fill != rows.size) s0.copy(rowHeight = s0.rowHeight * s0.fill / rows.size) else s0
        val left = s.sideLeft
        val usable = (s.width - s.sideLeft - s.sideRight - s.split).coerceAtLeast(1f)
        val widest = rows.dropLast(1).maxOf { r -> r.sumOf { (if (it.isChar) 1f else it.weight.coerceAtMost(if (r.size > 10) 1f else 1.5f)).toDouble() } }.toFloat()
        // The symbol pages always count in tenths, and a row with more keys than that makes only its own keys narrower.
        val signs = layer == Layer.SYMBOLS || layer == Layer.SYMBOLS2
        val unit = usable / if (layer == Layer.NUMPAD) widest else if (signs) 10f else widest.coerceAtLeast(10f)
        var y = 0f
        rows.forEachIndexed { ri, row ->
            val fixed = row.filter { it.isChar || (it.weight > 0f && it.act != Act.SPACE && ri == rows.lastIndex) }
            val stretch = row.filter { it !in fixed }; val total = fixed.sumOf { it.weight.toDouble() }.toFloat()
            val one = if (signs && stretch.isEmpty()) minOf(unit, usable / total) else unit
            val fixedW = total * one
            val stretchW = if (stretch.isEmpty() || layer == Layer.NUMPAD) 0f else (usable - fixedW) / stretch.size
            var x = left + if (stretch.isEmpty()) (usable - fixedW) / 2 else 0f
            val gapAt = left + usable / 2
            row.forEachIndexed { i, key ->
                key.row = ri; key.index = i; key.y = y; key.h = s.rowHeight
                key.w = if (layer == Layer.NUMPAD) usable / row.size else if (key in fixed) key.weight * one else stretchW
                key.x = x
                x += key.w
            }
            if (s.split > 0f && layer != Layer.NUMPAD) for (key in row) {
                if (key.act == Act.SPACE) { if (key.x < gapAt && key.x + key.w > gapAt) key.w += s.split else if (key.x >= gapAt) key.x += s.split }
                else if (key.cx > gapAt) key.x += s.split
            }
            y += s.rowHeight
        }
        return Board(rows.flatten(), s.width, y, unit, s.rowHeight, layer)
    }
}
