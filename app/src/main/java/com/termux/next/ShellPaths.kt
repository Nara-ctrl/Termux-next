package com.termux.next

internal object ShellPaths {
    fun quote(path: String): String = "'" + path.replace("'", "'\"'\"'") + "'"

    // A PTY interprets tabs, newlines and control keys before the shell parses quotes.
    fun pickerCommand(path: String): String {
        val word = if (path.any { it.isISOControl() }) {
            buildString {
                append("$'")
                for (c in path) {
                    when {
                        c.isISOControl() -> c.toString().toByteArray().forEach {
                            append("\\x").append((it.toInt() and 255).toString(16).padStart(2, '0'))
                        }
                        c == '\\' || c == '\'' -> append('\\').append(c)
                        else -> append(c)
                    }
                }
                append('\'')
            }
        } else quote(path)
        return "cd $word"
    }

    fun inDirectory(cwd: String, command: String): String =
        "CDPATH=; cd ${quote(cwd)} || exit 1\n$command"

    // Leave compound commands and expansions to the shell. Decode only literal cd arguments,
    // including adjacent quoted fragments and escaped spaces from a hand-written command.
    fun directory(command: String, base: String, previous: String?): String? {
        if (command == "cd") return "/sdcard"
        if (!command.startsWith("cd ") && !command.startsWith("cd\t")) return null
        val arg = command.substring(2).trimStart().removePrefix("-- ").trimStart()
        if (arg == "-") return previous
        if (arg == "~" || arg == "\$HOME" || arg == "\"\$HOME\"") return TermuxNextController.HOME_DIR
        val result = StringBuilder()
        var quote: Char? = null
        var i = 0
        while (i < arg.length) {
            val c = arg[i++]
            when {
                c == quote -> quote = null
                quote == '\'' -> result.append(c)
                c == '\\' -> {
                    if (i == arg.length) return null
                    val next = arg[i++]
                    if (quote == '"' && next !in "\\\"$`") result.append('\\')
                    result.append(next)
                }
                c == '$' || c == '`' -> return null
                quote == '"' -> result.append(c)
                c == '\'' || c == '"' -> quote = c
                c in ";&|<>()*?[]\r\n" || (c == '#' && (i == 1 || arg[i - 2].isWhitespace())) -> return null
                else -> result.append(c)
            }
        }
        if (quote != null || result.isEmpty()) return null
        val path = result.toString()
        return when {
            path.startsWith('/') -> path
            arg.startsWith("~/") -> TermuxNextController.HOME_DIR + path.drop(1)
            else -> base.trimEnd('/') + "/" + path
        }
    }
}
