package com.termux.next

/** A snapshot at submit can include the prompt. OSC 133 C replaces it after the echo. */
internal class CommandTranscript(private val anchor: String, private val echo: String? = null) {
    val semantic: Boolean get() = echo == null

    private fun delta(snapshot: String): String {
        if (snapshot.startsWith(anchor)) return snapshot.substring(anchor.length)
        // Scrollback may have rolled over between consecutive PTY updates.
        val tail = anchor.takeLast(512)
        val index = snapshot.indexOf(tail)
        return if (index < 0) snapshot else snapshot.substring(index + tail.length)
    }

    fun settledExit(snapshot: String): Int? {
        if (semantic) return null
        val change = delta(snapshot).trimEnd()
        if (!looksLikePrompt(change.substringAfterLast('\n'))) return null
        val output = output(snapshot, stripPrompt = true)
        return if (output.contains("Permission denied", true) ||
            output.contains("command not found", true) || output.contains("No such file or directory", true)
        ) 1 else 0
    }

    fun output(snapshot: String, stripPrompt: Boolean = false): String {
        var text = delta(snapshot).trimStart('\r', '\n')
        if (echo != null) {
            val first = text.substringBefore('\n').trim()
            if (first == echo || first.endsWith("$ $echo") || first.endsWith("# $echo")) {
                text = text.substringAfter('\n', "")
            }
        }
        if (stripPrompt && !semantic && looksLikePrompt(text.substringAfterLast('\n'))) {
            text = text.substringBeforeLast('\n', "")
        }
        text = text.trimEnd('\r', '\n')
        return if (text.length <= 24_000) text else "... (truncated)\n" + text.takeLast(24_000)
    }

    private fun looksLikePrompt(line: String): Boolean {
        val t = line.trim()
        if (t == "$" || t == "#" || t == "%") return true
        return (t.endsWith(" $") || t.endsWith(" #") || t.endsWith(" %")) &&
            t.length <= 72 && !t.contains("  ")
    }
}
