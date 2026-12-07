package com.dungeon.descent

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.accessibility.AccessibilityManager

/**
 * Spoken feedback for TalkBack (Feedback.announce and Announcer on the
 * iPhone). Lines are said one at a time, and a line said when the screen
 * changes waits a moment, so TalkBack reading the new screen's first button
 * doesn't cut it off.
 */
object Speech {
    private var view: View? = null
    private var manager: AccessibilityManager? = null
    private val main = Handler(Looper.getMainLooper())
    private val queue = ArrayDeque<String>()
    private var speaking = false
    private var last: String? = null

    /** Lines waiting their turn, at most, so TalkBack never falls far behind the game. */
    private const val MAX_WAITING = 4

    fun attach(v: View) {
        view = v
        manager = v.context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
    }

    val screenReaderOn: Boolean get() = manager?.isTouchExplorationEnabled == true

    /** Says [text] after [delaySeconds]. [latest] drops lines not yet said. */
    fun announce(text: String, delaySeconds: Double = 0.0, latest: Boolean = false) {
        val t = text.trim()
        if (t.isEmpty()) return
        if (delaySeconds > 0) main.postDelayed({ say(t, latest) }, (delaySeconds * 1000).toLong())
        else say(t, latest)
    }

    private fun say(text: String, latest: Boolean) {
        if (manager?.isEnabled != true) return
        if (text == last && speaking || queue.lastOrNull() == text) return
        if (latest) queue.clear()
        queue.addLast(text)
        while (queue.size > MAX_WAITING) queue.removeFirst()
        if (!speaking) next()
    }

    @Suppress("DEPRECATION")
    private fun next() {
        val text = queue.removeFirstOrNull()
        if (text == null) { speaking = false; return }
        speaking = true
        last = text
        view?.announceForAccessibility(text)
        // TalkBack doesn't report when it's done: wait about as long as the line takes to say.
        main.postDelayed({ next() }, 900L + text.length * 55L)
    }
}
