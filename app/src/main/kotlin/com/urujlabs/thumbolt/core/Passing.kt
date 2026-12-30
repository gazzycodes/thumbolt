package com.urujlabs.thumbolt.core

/** Decides which copies may go on to the person's own PC. Whatever the history would never keep doesn't go by itself either. */
object Passing {
    enum class Way { /** Goes on. */ GO, /** Looks like a code, a card number, a password or a command: only if the person says so. */ ASK, /** Stays here, and nobody is asked. */ STAY }
    /** What LinkWand, and Sidekick, its earlier version, writes on copies that came from the PC. They must not go back there. */
    val MARKS = setOf("LinkWand", "Sidekick")
    /** More than this doesn't fit through to another app in one piece. */
    const val MOST = 200_000

    /** [hidden]: the app marked it as secret. [secret]: copied while a password or private box had the keys. [raw]: from a number box or a terminal. */
    fun way(text: String?, label: String?, hidden: Boolean, secret: Boolean, raw: Boolean): Way = when {
        text.isNullOrBlank() || label in MARKS || hidden || secret || text.length > MOST -> Way.STAY
        raw || Secrets.clean(text) != text -> Way.ASK
        else -> Way.GO
    }
}
