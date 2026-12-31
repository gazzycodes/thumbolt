package com.urujlabs.thumbolt.ui

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings.Secure
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import com.urujlabs.thumbolt.core.*
import com.urujlabs.thumbolt.ime.*
import java.io.File
import java.io.FileOutputStream

/** The app around the keyboard: one window, pages stacked on each other. */
class MainActivity : Activity() {
    lateinit var settings: Settings; lateinit var memory: Memory; lateinit var ink: Ink; lateinit var kit: Kit
    private class Open(val page: Page, var view: View?, var scroll: ScrollView?, var y: Int = 0)
    private val stack = ArrayList<Open>(); private lateinit var root: FrameLayout
    lateinit var flair: Flair; private set; private val feel by lazy { Feel(this, settings) }
    /** A switch was flipped: it acts out what it does. */
    fun act(key: String, v: View, on: Boolean, amp: Float, small: View = v) { flair.play(key, flair.place(small).apply { inset(-kit.dp(6).toFloat(), -kit.dp(9).toFloat()) }, on, ink, settings.currentLook(night), amp); Flair.move(v, key, on, amp); if (on && key == "haptic") feel.hello(); if (on && key == "sound") for (i in 0..2) root.postDelayed({ feel.sound(settings.currentLook(night).s("sound"), 0.2f + 0.3f * i, if (i == 2) 1 else 0) }, 60L + 130L * i) }
    /** The phone's own bars. Not called top and bottom, because inside a view those words mean the view's own edges. */
    var barAbove = 0; var barBelow = 0; private var ime = false
    var tryField: EditText? = null; var editing = false
    val night get() = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    val wide get() = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    override fun onCreate(b: Bundle?) {
        super.onCreate(b); last = this; KeyboardService.prepare(this); settings = Settings(this)
        memory = KeyboardService.now?.memory ?: Memory(File(filesDir, "kept")).also { it.load(settings.num("draftDays"), settings.num("copyDays")) }
        root = FrameLayout(this); flair = Flair(this); setContentView(FrameLayout(this).apply { addView(root); addView(flair, FrameLayout.LayoutParams(-1, -1)) }); colors()
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false) else root.post { root.requestApplyInsets() } // Older phones measure their bars once before they know we draw behind them.
        root.setOnApplyWindowInsetsListener { _, i ->
            val t: Int; val m: Int; val k: Int
            if (Build.VERSION.SDK_INT >= 30) { t = i.getInsets(WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout()).top; m = i.getInsets(WindowInsets.Type.navigationBars()).bottom; k = i.getInsets(WindowInsets.Type.ime()).bottom }
            else @Suppress("DEPRECATION") { t = i.systemWindowInsetTop; val all = i.systemWindowInsetBottom; m = (root.rootWindowInsets ?: i).stableInsetBottom; k = if (all > m + kit.dp(80)) all else 0 }
            // Android 10 and older can hand on a zero for the bar below while we already draw behind it, so the window itself is asked.
            // Nothing is ever built anew for this. Taking a page apart while its field is being typed in would close the keyboard again.
            root.setPadding(0, 0, 0, if (k > 0) k else 0); val was = ime; ime = k > 0; if (was && !ime) root.post { stack.lastOrNull()?.page?.rested() }; barAbove = t; barBelow = m; fit()
            i
        }
        stack += Open(HomePage(this), null, null); show(); go(intent)
    }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); intent = i; go(i) }
    override fun onResume() { super.onResume(); com.urujlabs.thumbolt.ime.Pc.look(this); if (stack.isNotEmpty() && !editing && !writing()) again() }
    /** Is someone in the middle of typing on this page? Then it stays exactly as it is. */
    private fun writing() = (currentFocus as? EditText)?.let { it.hasFocus() && (ime || it.text.isNotEmpty()) } == true && stack.last().view != null
    override fun onWindowFocusChanged(f: Boolean) { super.onWindowFocusChanged(f); if (f && stack.size == 1 && state != status()) again() }
    private var state = -1
    override fun onConfigurationChanged(c: Configuration) { super.onConfigurationChanged(c); colors(); again() }
    companion object { /** For tests. */ @android.annotation.SuppressLint("StaticFieldLeak") var last: MainActivity? = null }
    override fun onDestroy() { if (last === this) last = null; stack.forEach { it.page.gone() }; feel.release(); super.onDestroy() }
    @Deprecated("The plain way works on every version this app supports") override fun onBackPressed() { if (stack.size > 1) back() else @Suppress("DEPRECATION") super.onBackPressed() }

    private fun colors() { val l = settings.currentLook(night); ink = Ink(l); kit = Kit(this, ink); root.setBackgroundColor(ink.bg); if (Build.VERSION.SDK_INT >= 30) { val f = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS; window.insetsController?.setSystemBarsAppearance(if (ink.dark) 0 else f, f) }
        else @Suppress("DEPRECATION") { window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or (if (ink.dark) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR) } }
    /** A theme was chosen: the app takes on its colors too. */
    fun restyle() { colors(); stack.dropLast(1).forEach { it.view = null }; again() }

    private fun go(i: Intent?) { val p = i?.getStringExtra("page") ?: return; i.removeExtra("page"); go(p) }
    fun go(p: String) { when {
        p == "home" -> while (stack.size > 1) back(true)
        p == "looks" -> open(LooksPage(this)); p == "editor" -> open(EditorPage(this, settings.currentLook(night))); p == "board" || p == "size" -> open(BoardPage(this)); p == "languages" -> open(LanguagesPage(this)); p == "money" -> open(MoneyPage(this)); p.startsWith("money:") -> open(MoneyPage(this, p.drop(6)))
        p == "correct" -> open(CorrectPage(this)); p == "fixes" -> open(FixesPage(this)); p == "fixall" -> open(FixAllPage(this)); p == "words" -> open(WordsPage(this)); p.startsWith("rule:") -> { open(WordsPage(this)); (stack.last().page as WordsPage).ask(p.drop(5)) }
        p == "newShortcut" -> { val x = ShortcutsPage(this); open(x); open(x.fresh()) }; p == "apps" -> open(AppsPage(this)); p.startsWith("app:") -> open(AppPage(this, p.drop(4))); p == "backup" -> open(BackupPage(this)); p == "about" -> open(AboutPage(this))
        p == "typing" -> open(SettingsPage(this, "typing", "Typing", "fast")); p == "feel" -> open(SettingsPage(this, "feel", "Feel", "looks")); p == "memory" -> open(SettingsPage(this, "memory", "Drafts and copies", "drafts"))
        p == "rows" -> open(RowsPage(this)); p.startsWith("row:") -> open(RowEditor(this, p.drop(4).ifEmpty { packageName })); p == "shortcuts" -> open(ShortcutsPage(this)); p == "voice" -> open(VoicePage(this)); p == "mic" -> { open(VoicePage(this)); askMic() }
        p == "speed" -> open(SpeedPage(this)); p == "privacy" -> open(PrivacyPage(this)); p == "learned" -> open(LearnedPage(this)); p == "history" -> open(HistoryPage(this)); p == "record" -> if (Trial.RECORDER) open(RecordPage(this)); p == "guide" -> open(GuidePage(this)); p.startsWith("guide:") -> open(GuidePage(this, p.drop(6)))
    } }

    fun open(p: Page) { stack.last().let { it.y = it.scroll?.scrollY ?: 0 }; hideKeys(); stack += Open(p, null, null); show() }
    fun back(sure: Boolean = false) {
        if (stack.size < 2) return; val p = stack.last().page
        if (!sure && p is EditorPage && p.changed) { AlertDialog.Builder(this, dialog()).setTitle("Keep your changes?").setPositiveButton("Save") { _, _ -> p.save() }.setNegativeButton("Throw away") { _, _ -> back(true) }.setNeutralButton("Keep editing", null).show(); return }
        hideKeys(); p.gone(); stack.removeAt(stack.lastIndex); stack.last().view = null; show()
    }
    /** Builds the page on top anew and keeps its place. */
    fun again() { stack.last().let { it.y = it.scroll?.scrollY ?: it.y; it.view = null }; show(false) }

    private var frame: LinearLayout? = null; private var inner: FrameLayout? = null; private var footNow: View? = null; private var footBar = -1
    /** Makes room for the phone's bars and the keyboard around the page that is already there. */
    private fun fit() {
        val c = frame ?: return; c.setPadding(0, barAbove, 0, 0); val foot = footNow
        foot?.visibility = if (ime) View.GONE else View.VISIBLE
        inner?.setPadding(kit.dp(16), kit.dp(4), kit.dp(16), kit.dp(24) + if (foot == null && !ime) barBelow else 0)
        if (foot != null && footBar != barBelow) { footBar = barBelow; root.post { if (!ime && footNow === foot) { val p = stack.last().page; val i = c.indexOfChild(foot); c.removeView(foot); footNow = p.foot()?.also { c.addView(it, i, LinearLayout.LayoutParams(-1, -2)) } } } }
    }

    private fun show(slide: Boolean = true) {
        if (!::kit.isInitialized || stack.isEmpty()) return; state = status(); val o = stack.last(); val p = o.page; val keep = o.scroll?.scrollY; if (keep != null && o.view != null) o.y = keep
        root.removeAllViews()
        val bar = kit.row(*(if (stack.size > 1) arrayOf(kit.iconButton("arrow-left", "Back", ink.text, 46) { back() }) else listOfNotNull(logo(36)).toTypedArray()), kit.text(p.title, if (stack.size > 1) 21 else 25, bold = true, lines = 1).apply { layoutParams = kit.lp(0, -2, 1f); if (Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true }, *(listOfNotNull(p.card?.let { c -> kit.iconButton("circle-help", "How this works", ink.accent, 44) { open(GuidePage(this, c)) } }) + p.actions()).toTypedArray(), gap = 6).apply { setPadding(kit.dp(if (stack.size > 1) 6 else 20), kit.dp(8), kit.dp(14), kit.dp(8)); minimumHeight = kit.dp(60) }
        if (o.view == null) o.view = p.body(); val v = o.view!!; (v.parent as? ViewGroup)?.removeView(v)
        val foot = p.foot(); footNow = foot; footBar = barBelow
        val sc = KeepScroll(this, hashMapOf("" to o.y), "").apply { addView(FrameLayout(context).apply { addView(v, FrameLayout.LayoutParams(-1, -2)); inner = this }); clipToPadding = true; isFillViewport = true; id = View.generateViewId() }
        o.scroll = sc
        val c = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, barAbove, 0, 0); addView(bar, LinearLayout.LayoutParams(-1, -2)); addView(sc, LinearLayout.LayoutParams(-1, 0, 1f)); if (foot != null) addView(foot, LinearLayout.LayoutParams(-1, -2)) }
        frame = c; fit(); root.addView(c, FrameLayout.LayoutParams(-1, -1))
        if (slide && stack.size > 1) { c.alpha = 0f; c.translationX = kit.dp(26).toFloat(); c.animate().alpha(1f).translationX(0f).setDuration(170).start() }
    }

    // ---- things pages ask for
    /** 0: not allowed yet, 1: allowed but not in use, 2: in use. */
    fun status(): Int { val im = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager; val on = im.enabledInputMethodList.any { it.packageName == packageName }; val now = Secure.getString(contentResolver, Secure.DEFAULT_INPUT_METHOD) ?: ""; return if (!on) 0 else if (!now.startsWith("$packageName/")) 1 else 2 }
    fun keyboardName(): String { val im = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager; val now = Secure.getString(contentResolver, Secure.DEFAULT_INPUT_METHOD); return im.enabledInputMethodList.firstOrNull { it.id == now }?.loadLabel(packageManager)?.toString() ?: "This keyboard" }
    /** The app's own mark, drawn for this background. Below 48 dp the print has fewer lines. Null where there are no pictures, as in tests on a computer. */
    fun logo(size: Int): View? { val id = resources.getIdentifier("logo_${if (size < 48) "small_" else ""}on_${if (ink.dark) "dark" else "light"}", "drawable", packageName); return if (id == 0) null else ImageView(this).apply { setImageResource(id); layoutParams = kit.lp(kit.dp(size), kit.dp(size)); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO } }
    fun pickKeyboard() = (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
    fun keys(v: View) { (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(v, 0) }
    private fun hideKeys() { currentFocus?.let { (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(it.windowToken, 0); it.clearFocus() } }
    fun touches(): Long = memory.read("touch").lineSequence().firstOrNull()?.substringAfter(' ')?.toLongOrNull() ?: 0
    private fun dialog() = if (ink.dark) android.R.style.Theme_Material_Dialog_Alert else android.R.style.Theme_Material_Light_Dialog_Alert
    fun say(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()
    fun sure(q: String, yes: String, f: () -> Unit) { AlertDialog.Builder(this, dialog()).setMessage(q).setPositiveButton(yes) { _, _ -> f() }.setNegativeButton("Cancel", null).show() }
    fun askText(q: String, start: String, many: Boolean = false, f: (String) -> Unit) { val e = EditText(this).apply { setText(start); setSelection(start.length); setTextColor(if (ink.dark) -1 else 0xFF000000.toInt()); if (!many) setSingleLine() else { minLines = 3; gravity = Gravity.TOP } }; AlertDialog.Builder(this, dialog()).setTitle(q).setView(FrameLayout(this).apply { setPadding(kit.dp(20), kit.dp(8), kit.dp(20), 0); addView(e) }).setPositiveButton("OK") { _, _ -> f(e.text.toString()) }.setNegativeButton("Cancel", null).show(); e.post { e.requestFocus(); keys(e) } }
    fun share(t: String) { startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t), "Share this theme")) }

    private var picked: ((Uri) -> Unit)? = null
    /** Outlives this page: with little memory, Android may make a new one while its file list is in front. */
    private var writes by Held::writes; private object Held { var writes = "" }
    fun pickPhoto(done: () -> Unit) { picked = { u -> try {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; contentResolver.openInputStream(u)!!.use { BitmapFactory.decodeStream(it, null, o) }; var n = 1; while (o.outWidth / n > 2200 || o.outHeight / n > 2200) n *= 2
        val b = contentResolver.openInputStream(u)!!.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = n }) }!!; val f = File(createDeviceProtectedStorageContext().filesDir, "photo.jpg"); FileOutputStream(f).use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }; cached = null; settings.set("photoAt", System.currentTimeMillis()); done()
    } catch (_: Exception) { say("That picture could not be opened") } }; start(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), 1) }
    private var cached: Bitmap? = null
    fun photo(): Bitmap? { cached?.let { return it }; val f = File(createDeviceProtectedStorageContext().filesDir, "photo.jpg"); return if (f.exists()) BitmapFactory.decodeFile(f.path).also { cached = it } else null }
    fun openFile(f: (String) -> Unit) { picked = { u -> try { f(contentResolver.openInputStream(u)!!.use { it.readBytes().take(5_000_000).toByteArray().decodeToString() }) } catch (_: Exception) { say("That file could not be opened") } }; start(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 1) }
    fun saveFile(name: String, text: String) { writes = text; start(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/json").putExtra(Intent.EXTRA_TITLE, name), 2) }
    private var after: (() -> Unit)? = null
    /** Lets another screen of the phone answer, such as its screen lock. */
    /** Android asks for a finger, a face or the screen lock, and says only whether it was right. */
    fun prove(why: String, ok: () -> Unit) {
        if (Build.VERSION.SDK_INT >= 30) android.hardware.biometrics.BiometricPrompt.Builder(this).setTitle(why).setAllowedAuthenticators(android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG or android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL).build()
            .authenticate(android.os.CancellationSignal(), mainExecutor, object : android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() { override fun onAuthenticationSucceeded(r: android.hardware.biometrics.BiometricPrompt.AuthenticationResult) = ok() })
        else @Suppress("DEPRECATION") { val i = (getSystemService(Context.KEYGUARD_SERVICE) as android.app.KeyguardManager).createConfirmDeviceCredentialIntent(why, null); if (i != null) ask(i) { ok() } else ok() }
    }
    fun ask(i: Intent, ok: () -> Unit) { after = ok; start(i, 3) }
    private fun start(i: Intent, code: Int) { try { @Suppress("DEPRECATION") startActivityForResult(i, code) } catch (_: Exception) { say("No app on this phone can do that") } }
    @Deprecated("The plain way works on every version this app supports") override fun onActivityResult(q: Int, r: Int, d: Intent?) { @Suppress("DEPRECATION") super.onActivityResult(q, r, d); if (q == 3) { if (r == RESULT_OK) after?.invoke(); after = null; return }; val u = d?.data ?: return; if (r != RESULT_OK) return; if (q == 1) picked?.invoke(u) ?: say("Please pick it once more") else if (q == 2) try { require(writes.isNotEmpty()); contentResolver.openOutputStream(u)!!.use { it.write(writes.toByteArray()) }; writes = ""; say("Saved") } catch (_: Exception) { say("It could not be saved there") } }
    fun askMic() { if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 7) }
    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, r: IntArray) { super.onRequestPermissionsResult(c, p, r); if (c == 7) { again(); if (r.firstOrNull() == 0) say("Voice is ready. Tap the microphone on the keyboard") } }
}
