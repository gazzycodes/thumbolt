package com.urujlabs.thumbolt.ime

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import com.urujlabs.thumbolt.core.Money
import com.urujlabs.thumbolt.core.Settings
import com.urujlabs.thumbolt.look.Colors

/**
 * Choosing money symbols, the same in the keyboard and in the app: six places as they are on the keys, and
 * every symbol to put in them. Tap a place, then the symbol for it.
 */
class MoneyPick(private val c: Context, private val kit: Kit, private val s: Settings, private val wide: Boolean, private val changed: (Int) -> Unit) {
    private val ink = kit.ink; var at = 0; private var q = ""
    val places: LinearLayout = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
    val signs: LinearLayout = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
    init { fill() }
    fun look(x: String) { q = x; list() }
    fun fill() { head(); list() }

    private fun put(sign: String) { s.money = Money.put(s.money, at, sign); fill(); changed(at) }
    fun own(t: String) { val x = Money.tidy(t); if (x.isNotEmpty()) put(x) }

    private fun head() {
        places.removeAllViews(); val m = s.money
        fun group(name: String, from: Int, to: Int) = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL; addView(kit.text(name, 12, ink.soft, lines = 1).apply { gravity = Gravity.CENTER })
            addView(LinearLayout(c).apply { for (i in from until to) addView(place(m[i], i), LinearLayout.LayoutParams(0, kit.dp(46), 1f).apply { setMargins(kit.dp(3), kit.dp(3), kit.dp(3), kit.dp(3)) }) })
        }
        places.addView(LinearLayout(c).apply {
            addView(group("First page", 0, Money.FRONT), LinearLayout.LayoutParams(0, -2, Money.FRONT.toFloat())); addView(View(c), LinearLayout.LayoutParams(kit.dp(14), 1))
            addView(group("Second page", Money.FRONT, Money.PLACES), LinearLayout.LayoutParams(0, -2, (Money.PLACES - Money.FRONT).toFloat()))
        })
    }
    private fun place(sign: String, i: Int): View { val on = i == at
        return kit.text(sign, if (sign.length > 3) 14 else 20, if (on) ink.onAccent else ink.text, true, 1).apply { gravity = Gravity.CENTER; background = if (on) kit.press(ink.accent, 12) else kit.press(ink.high, 12, ink.line); isSelected = on
            with(kit) { tap("Place ${i + 1}, $sign ${Money.name(sign)}" + if (on) ", chosen" else "") { at = i; fill(); changed(at) } } }
    }

    private fun list() {
        signs.removeAllViews(); val m = s.money; val found = Money.find(q); val cols = if (wide) 6 else 4
        val mine = if (q.isBlank()) m.filter { Money.of(it) == null } else emptyList()
        val all = found.map { it.sign to it.name } + mine.map { it to Money.name(it) }
        if (all.isEmpty()) { signs.addView(kit.text("No symbol by that name. You can add your own.", 14, ink.soft)); return }
        for (row in all.chunked(cols)) signs.addView(LinearLayout(c).apply {
            for ((sign, name) in row) { val i = m.indexOf(sign); val here = i == at
                addView(kit.col(kit.text(sign, if (sign.length > 3) 15 else 19, if (here) ink.onAccent else ink.text, true, 1).apply { gravity = Gravity.CENTER }, kit.text(name, 11, if (here) ink.onAccent else ink.soft, lines = 1).apply { gravity = Gravity.CENTER }).apply {
                    gravity = Gravity.CENTER; setPadding(kit.dp(4), kit.dp(4), kit.dp(4), kit.dp(5)); background = if (here) kit.press(ink.accent, 14) else if (i >= 0) kit.press(Colors.mix(ink.high, ink.accent, 0.22f), 14, ink.accent) else kit.press(ink.high, 14, ink.line)
                    with(kit) { tap("$sign, $name" + if (i >= 0) ", in place ${i + 1}" else "") { put(sign) } }
                }, LinearLayout.LayoutParams(0, kit.dp(54), 1f).apply { setMargins(kit.dp(3), kit.dp(3), kit.dp(3), kit.dp(3)) }) }
            repeat(cols - row.size) { addView(View(c), LinearLayout.LayoutParams(0, 1, 1f).apply { setMargins(kit.dp(3), 0, kit.dp(3), 0) }) }
        })
    }
}
