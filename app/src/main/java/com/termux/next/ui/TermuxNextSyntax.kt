package com.termux.next.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight

object TermuxNextSyntax {

    private val ColorKeyword = SpanStyle(color = Color(0xFFC084FC), fontWeight = FontWeight.Medium)
    private val ColorFlag = SpanStyle(color = Color(0xFF67E8F9))
    private val ColorPath = SpanStyle(color = Color(0xFF7DD3FC))
    private val ColorString = SpanStyle(color = Color(0xFFBEF264))
    private val ColorNumber = SpanStyle(color = Color(0xFFC4B5FD))
    private val ColorKey = SpanStyle(color = Color(0xFF93C5FD))
    private val ColorMediaFile = SpanStyle(color = Color(0xFFF472B6))
    private val ColorArchiveFile = SpanStyle(color = Color(0xFFFB923C))
    private val ColorCodeFile = SpanStyle(color = Color(0xFF5EEAD4))
    private val ColorPerm = SpanStyle(color = Color(0xFFA78BFA))
    private val ColorComment = SpanStyle(color = Color(0xFF6B7280))
    private val ColorSuccess = SpanStyle(color = Color(0xFF34D399), fontWeight = FontWeight.Medium)
    private val ColorWarning = SpanStyle(color = Color(0xFFFBBF24), fontWeight = FontWeight.Medium)
    private val ColorError = SpanStyle(color = Color(0xFFF87171), fontWeight = FontWeight.Medium)
    private val ColorSearchMatch = SpanStyle(
        background = Color(0x66FBBF24),
        color = Color(0xFFFFFFFF),
        fontWeight = FontWeight.SemiBold
    )

    private val RePerm = Regex("""(?m)^[d\-lcbps][rwx\-stST]{9}\b""")
    private val ReDiffAdd = Regex("""(?m)^\+.*$""")
    private val ReDiffDel = Regex("""(?m)^-.*$""")
    private val ReComment = Regex("""(?m)(?:^|\s)(?:#|//).*$""")
    private val ReNumber = Regex("""\b\d+(?:\.\d+)*(?:[KMGTP]?B|%|ms|s)?\b""")
    private val ReKeyword = Regex("""\b(?:true|false|null|none|def|fun|val|var|const|let|class|object|return|import|export|from|if|else|elif|for|while|switch|case|try|catch|public|private|total)\b""")
    private val ReKey = Regex("""(?m)^\s*["']?[A-Za-z0-9_.-]+["']?(?=\s*:)""")
    private val ReFlag = Regex("""(?<=^|\s)--?[A-Za-z0-9][\w-]*""")
    private val RePath = Regex("""(?:~|\.{1,2})?/[\w./@+-]+""")
    private val ReMediaFile = Regex("""\b[\w@.-]+\.(?:png|jpe?g|gif|webp|bmp|svg|mp4|mkv|mov|mp3|wav|ogg|flac)\b""", RegexOption.IGNORE_CASE)
    private val ReArchiveFile = Regex("""\b[\w@.-]+\.(?:zip|tar|gz|tgz|xz|bz2|7z|rar|apk|aab|deb|jar)\b""", RegexOption.IGNORE_CASE)
    private val ReCodeFile = Regex("""\b[\w@.-]+\.(?:kt|java|py|js|mjs|cjs|ts|tsx|jsx|json|xml|html|css|sh|bash|zsh|yml|yaml|toml|ini|conf|cfg|md|txt|bak|log|sql|c|cpp|h|rs|go|gradle|properties)\b""", RegexOption.IGNORE_CASE)
    private val ReQuoted = Regex("""'[^'\n]*'|"[^"\n]*"""")
    private val ReSuccess = Regex("""\b(?:ok|done|success|successful|succeeded|passed|installed|complete|completed|ready)\b""", RegexOption.IGNORE_CASE)
    private val ReWarning = Regex("""\b(?:warn|warning|deprecated|caution)\b""", RegexOption.IGNORE_CASE)
    private val ReError = Regex("""\b(?:error|errors|fatal|failed|failure|exception|traceback|denied|errno|refused|not found)\b""", RegexOption.IGNORE_CASE)

    private val ReCmdVerb = Regex("""^\s*[\w./-]+""")
    private val ReCmdPipe = Regex("""(?:\|\|?|&&|>>?|;)""")

    fun highlightOutput(
        text: String,
        enabled: Boolean,
        searchQuery: String = ""
    ): AnnotatedString {
        return buildAnnotatedString {
            append(text)
            if (enabled && text.length <= 16000) {
                applyRegex(ReNumber, text, ColorNumber)
                applyRegex(ReKeyword, text, ColorKeyword)
                applyRegex(ReKey, text, ColorKey)
                applyRegex(RePerm, text, ColorPerm)
                applyRegex(ReFlag, text, ColorFlag)
                applyRegex(RePath, text, ColorPath)
                applyRegex(ReCodeFile, text, ColorCodeFile)
                applyRegex(ReArchiveFile, text, ColorArchiveFile)
                applyRegex(ReMediaFile, text, ColorMediaFile)
                applyRegex(ReQuoted, text, ColorString)
                applyRegex(ReSuccess, text, ColorSuccess)
                applyRegex(ReWarning, text, ColorWarning)
                applyRegex(ReError, text, ColorError)
                applyRegex(ReDiffAdd, text, ColorSuccess)
                applyRegex(ReDiffDel, text, ColorError)
                applyRegex(ReComment, text, ColorComment)
            }
            applySearchHighlight(text, searchQuery)
        }
    }

    fun highlightCommand(
        command: String,
        enabled: Boolean,
        searchQuery: String = ""
    ): AnnotatedString {
        return buildAnnotatedString {
            append(command)
            if (enabled && command.length <= 16000) {
                applyRegex(ReNumber, command, ColorNumber)
                applyRegex(ReFlag, command, ColorFlag)
                applyRegex(RePath, command, ColorPath)
                applyRegex(ReQuoted, command, ColorString)
                applyRegex(ReCmdPipe, command, ColorKeyword)
                ReCmdVerb.find(command)?.let { m ->
                    addStyle(SpanStyle(color = Color(0xFF93C5FD), fontWeight = FontWeight.SemiBold), m.range.first, m.range.last + 1)
                }
            }
            applySearchHighlight(command, searchQuery)
        }
    }

    private fun AnnotatedString.Builder.applyRegex(regex: Regex, text: String, style: SpanStyle) {
        regex.findAll(text).forEach { match ->
            val start = match.range.first
            val end = match.range.last + 1
            if (start < end) {
                addStyle(style, start, end)
            }
        }
    }

    private fun AnnotatedString.Builder.applySearchHighlight(text: String, query: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        var index = text.indexOf(q, startIndex = 0, ignoreCase = true)
        var matches = 0
        while (index >= 0 && matches++ < 1024) {
            addStyle(ColorSearchMatch, index, index + q.length)
            index = text.indexOf(q, startIndex = index + q.length, ignoreCase = true)
        }
    }
}