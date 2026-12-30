package com.urujlabs.thumbolt

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import com.urujlabs.thumbolt.ime.Thumbs
import com.urujlabs.thumbolt.look.*
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(manifest = Config.NONE, sdk = [35], qualifiers = "w393dp-h873dp-440dpi")
class LooksTest {
    @Test fun sheet() {
        Shots.prepare(); val w = 520; val h = 330; val cols = 4; val rows = (Looks.ALL.size + cols - 1) / cols
        val b = Bitmap.createBitmap(cols * (w + 16), rows * (h + 50), Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawColor(0xFF202020.toInt()); val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = -1; textSize = 26f }
        for ((i, l) in Looks.ALL.withIndex()) { val x = (i % cols) * (w + 16f) + 8; val y = (i / cols) * (h + 50f) + 8; c.drawBitmap(Thumbs.paint(l, w, h, 2.75f), x, y, null); c.drawText(l.name, x + 6, y + h + 30, p) }
        Shots.save(b, "themes")
    }
    @Test fun readable() {
        val bad = Looks.ALL.filter { Looks.readable(it) < 4.5 }.map { it.name + " " + "%.2f".format(Looks.readable(it)) } + Looks.ALL.filter { Looks.readable(it, "actText", "act", "actA") < 3.0 }.map { it.name + " side " + "%.2f".format(Looks.readable(it, "actText", "act", "actA")) } + Looks.ALL.filter { Looks.readable(it, "hint") < 3.0 }.map { it.name + " hint " + "%.2f".format(Looks.readable(it, "hint")) }
        println("hard to read: $bad"); assertTrue(bad.toString(), bad.isEmpty())
    }
    @Test fun surprises() { val bad = (1L..2000L).filter { Looks.readable(Looks.surprise(it)) < 4.5 }; println("surprises hard to read: ${bad.size} of 2000"); assertTrue(bad.size.toString(), bad.isEmpty()) }
    @Test fun sharing() { for (l in Looks.ALL + (1L..200L).map { Looks.surprise(it) }) assertTrue(l.name, Look.from(l.json()) == l) }
}
