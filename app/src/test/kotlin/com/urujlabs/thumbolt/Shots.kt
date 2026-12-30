package com.urujlabs.thumbolt

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import com.urujlabs.thumbolt.core.*
import com.urujlabs.thumbolt.ime.*
import org.robolectric.RuntimeEnvironment
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.io.FileOutputStream

/** Helpers for tests that look at real pixels. */
object Shots {
    val app: Application get() = RuntimeEnvironment.getApplication()
    val dir = File(System.getProperty("shots") ?: "build/shots").apply { mkdirs() }
    fun save(b: Bitmap, name: String) { FileOutputStream(File(dir, "$name.png")).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    fun prepare(c: Context = app): Settings { Files.open = { x, n -> javaClass.classLoader!!.getResourceAsStream(n) ?: x.assets.open(n) }; KeyboardService.prepare(c); return Settings(c) }
    fun shoot(v: View, w: Int, h: Int, name: String): Bitmap {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), if (h > 0) View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY) else View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        v.layout(0, 0, v.measuredWidth, v.measuredHeight)
        val b = Bitmap.createBitmap(v.measuredWidth, v.measuredHeight, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); save(b, name); return b
    }
    fun idle() = ShadowLooper.idleMainLooper()
}
