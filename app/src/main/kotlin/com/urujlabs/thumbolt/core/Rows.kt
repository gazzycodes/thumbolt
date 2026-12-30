package com.urujlabs.thumbolt.core

/**
 * What the strip above the keys shows in each app. A row is a list of small codes:
 * "=text" types that text, "!name" does something, "*emoji" stands for the emoji used most recently.
 */
object Rows {
    class Doing(val name: String, val title: String, val icon: String?, val label: String? = null)
    val DOING = listOf(
        Doing("left", "Cursor left", "chevron-left"), Doing("right", "Cursor right", "chevron-right"), Doing("up", "Cursor up", "chevron-up"), Doing("down", "Cursor down", "chevron-down"),
        Doing("start", "Start of line", "arrow-left-to-line"), Doing("end", "End of line", "arrow-right-to-line"),
        Doing("selectAll", "Select all", "text-select"), Doing("cut", "Cut", "scissors"), Doing("copy", "Copy", "copy"), Doing("paste", "Paste", "clipboard-paste"),
        Doing("fixAll", "Fix it all", "wand-sparkles", "Fix it all"),
        Doing("history", "History", "history"), Doing("pause", "Pause saving", "eye-off"),
        Doing("undo", "Undo", "undo-2"), Doing("redo", "Redo", "redo-2"),
        Doing("esc", "Escape", null, "Esc"), Doing("tab", "Tab", null, "Tab"), Doing("ctrl", "Ctrl for the next key", null, "Ctrl"), Doing("alt", "Alt for the next key", null, "Alt"),
        Doing("clipboard", "Copies", "clipboard"), Doing("drafts", "Drafts", "file-pen-line"), Doing("shortcuts", "Shortcuts", "zap"), Doing("emoji", "Emoji", "smile"), Doing("edit", "Editing pad", "move"),
        Doing("looks", "Themes", "palette"), Doing("numbers", "Number pad", "calculator"), Doing("hide", "Hide keyboard", "chevron-down"), Doing("voice", "Voice", "mic"), Doing("language", "Next language", "globe"),
    ).associateBy { it.name }

    enum class Kind(val title: String, val row: List<String>) {
        CHAT("Chats", listOf("*emoji", "!fixAll", "!clipboard", "=?", "=!", "!undo")),
        SOCIAL("Social apps", listOf("=@", "=#", "*emoji", "!fixAll", "!clipboard")),
        TERMINAL("Terminals", listOf("!esc", "!tab", "!ctrl", "!alt", "=/", "=-", "=|", "=~", "!up", "!down", "!left", "!right", "=$", "=&", "=*", "=\"")),
        CODE("Code editors", listOf("!tab", "={", "=}", "=(", "=)", "=[", "=]", "=;", "==", "=\"", "='", "=<", "=>", "=/", "!undo", "!redo", "!left", "!right")),
        BROWSER("Browsers", listOf("!clipboard", "!selectAll", "=/", "=.com", "=www.", "=-", "=?", "!left", "!right")),
        MAIL("Mail", listOf("!fixAll", "!clipboard", "!shortcuts", "=@", "!undo", "!redo", "!selectAll", "!left", "!right")),
        NOTES("Notes and documents", listOf("!fixAll", "!undo", "!redo", "=- ", "=• ", "!clipboard", "!shortcuts", "!start", "!end", "!selectAll")),
        ANY("Everywhere else", listOf("!fixAll", "!clipboard", "!drafts", "!shortcuts", "!emoji", "!edit", "!undo", "!left", "!right")),
    }

    private val KNOWN: Map<String, Kind> = HashMap<String, Kind>().apply {
        fun k(kind: Kind, vararg p: String) { for (x in p) put(x, kind) }
        k(Kind.CHAT, "com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "org.thunderdog.challegram", "org.thoughtcrime.securesms", "com.google.android.apps.messaging", "com.samsung.android.messaging", "com.facebook.orca", "com.discord", "com.Slack", "com.microsoft.teams", "com.google.android.apps.dynamite", "com.viber.voip", "jp.naver.line.android", "com.tencent.mm", "com.kakao.talk", "com.snapchat.android", "im.vector.app", "com.skype.raider", "com.google.android.apps.tachyon")
        k(Kind.SOCIAL, "com.instagram.android", "com.twitter.android", "com.instagram.barcelona", "com.facebook.katana", "com.facebook.lite", "com.linkedin.android", "com.reddit.frontpage", "com.zhiliaoapp.musically", "com.pinterest", "org.joinmastodon.android", "com.google.android.youtube", "xyz.blueskyweb.app", "com.quora.android")
        k(Kind.TERMINAL, "com.termux", "org.connectbot", "com.sonelli.juicessh", "com.server.auditor.ssh.client", "jackpal.androidterm", "com.realvnc.viewer.android", "com.microsoft.rdc.androidx")
        k(Kind.CODE, "com.foxdebug.acode", "com.foxdebug.acodefree", "com.rhmsoft.edit", "io.spck", "ru.iiec.pydroid3", "com.github.android", "com.itsaky.androidide", "com.duy.compiler.javanide", "com.aor.droidedit")
        k(Kind.BROWSER, "com.android.chrome", "org.mozilla.firefox", "com.brave.browser", "com.microsoft.emmx", "com.opera.browser", "com.duckduckgo.mobile.android", "com.sec.android.app.sbrowser", "com.vivaldi.browser", "org.chromium.chrome", "org.torproject.torbrowser", "com.kiwibrowser.browser")
        k(Kind.MAIL, "com.google.android.gm", "com.microsoft.office.outlook", "ch.protonmail.android", "com.fsck.k9", "net.thunderbird.android", "eu.faircode.email", "com.yahoo.mobile.client.android.mail")
        k(Kind.NOTES, "com.google.android.keep", "com.google.android.apps.docs.editors.docs", "com.google.android.apps.docs.editors.sheets", "notion.id", "md.obsidian", "com.microsoft.office.onenote", "com.microsoft.office.word", "com.automattic.simplenote", "com.evernote", "net.cozic.joplin", "com.samsung.android.app.notes", "com.todoist", "com.ticktick.task")
    }

    fun kind(app: String, terminal: Boolean = false): Kind = KNOWN[app] ?: if (terminal) Kind.TERMINAL else Kind.ANY

    /** Field types come first: an address field needs @ in every app. */
    fun forField(app: String, field: Field, custom: (String) -> List<String>?): List<String> {
        if (field == Field.EMAIL) return listOf("=@", "=.com", "=.", "=_", "=-", "!clipboard", "!left", "!right")
        custom(app)?.let { return it }
        if (field == Field.URL) return custom("kind:" + Kind.BROWSER.name) ?: Kind.BROWSER.row
        val k = kind(app, field == Field.RAW)
        return custom("kind:" + k.name) ?: k.row
    }
    enum class Field { TEXT, EMAIL, URL, NUMBER, PASSWORD, RAW }

    fun title(code: String): String = when { code == "*emoji" -> "Recent emoji"; code.startsWith("=") -> "Types ${code.drop(1)}"; code.startsWith("!") -> DOING[code.drop(1)]?.title ?: code; else -> code }
}
