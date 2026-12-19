package com.termux.next

import java.io.File

object TermuxNextShellHook {

    private const val HOME_PATH = "/data/data/com.termux/files/home"
    private const val PREFIX_ETC_BASHRC = "/data/data/com.termux/files/usr/etc/bash.bashrc"
    private const val HOOK_REL_PATH = ".termux/termux_next_hook.sh"
    private const val MARKER = "# termux-next-shell-integration-v2"

    private val HOOK_SCRIPT = """
        # Termux-next shell integration v2 (zero-fork OSC 7 cwd + OSC 133 semantic prompts)
        if [ -n "${'$'}{__termux_next_loaded:-}" ]; then
            return 0 2>/dev/null || true
        fi
        __termux_next_loaded=1

        __termux_next_emit_osc7() {
            # Encode bytes, not Unicode code points. Never inject a raw BEL/ESC into OSC 7.
            local LC_ALL=C dir=${'$'}PWD uri='' i ch hex
            case ${'$'}dir in
                *[!a-zA-Z0-9/._~-]*)
                    for ((i=0; i<${'$'}{#dir}; ++i)); do
                        ch=${'$'}{dir:i:1}
                        case ${'$'}ch in
                            [a-zA-Z0-9/._~-]) uri+=${'$'}ch ;;
                            *) printf -v hex '%%%02X' "'${'$'}ch"; uri+=${'$'}hex ;;
                        esac
                    done ;;
                *) uri=${'$'}dir ;;
            esac
            printf '\033]7;file://localhost%s\007' "${'$'}uri"
        }

        if [ -n "${'$'}BASH_VERSION" ]; then
            __termux_next_first_prompt=1
            __termux_next_precmd() {
                local ec=${'$'}?
                if [ "${'$'}__termux_next_first_prompt" = "1" ]; then
                    __termux_next_first_prompt=0
                else
                    printf '\033]133;D;%s\007' "${'$'}ec"
                fi
                __termux_next_emit_osc7
                printf '\033]133;A\007'
            }
            PS0="${'$'}{PS0:-}"${'$'}'\033]133;C\007'
            case "${'$'}PS1" in
                *"133;B"*) ;;
                *) PS1="${'$'}{PS1}\[\033]133;B\007\]" ;;
            esac
            case "${'$'}PROMPT_COMMAND" in
                *"__termux_next_precmd"*) ;;
                "") PROMPT_COMMAND="__termux_next_precmd" ;;
                *) PROMPT_COMMAND="__termux_next_precmd; ${'$'}PROMPT_COMMAND" ;;
            esac
        elif [ -n "${'$'}ZSH_VERSION" ]; then
            autoload -Uz add-zsh-hook 2>/dev/null || true
            __termux_next_zsh_first=1
            __termux_next_zsh_preexec() {
                printf '\033]133;C\007'
            }
            __termux_next_zsh_precmd() {
                local ec=${'$'}?
                if [ "${'$'}__termux_next_zsh_first" = "1" ]; then
                    __termux_next_zsh_first=0
                else
                    printf '\033]133;D;%s\007' "${'$'}ec"
                fi
                __termux_next_emit_osc7
                printf '\033]133;A\007'
            }
            add-zsh-hook preexec __termux_next_zsh_preexec 2>/dev/null || true
            add-zsh-hook precmd __termux_next_zsh_precmd 2>/dev/null || true
            case "${'$'}PROMPT" in
                *"133;B"*) ;;
                *) PROMPT+="%{"${'$'}'\033]133;B\007'"%}" ;;
            esac
        fi
    """.trimIndent() + "\n"

    @JvmStatic
    @Synchronized
    fun ensureInstalled() {
        try {
            val homeDir = File(HOME_PATH)
            if (!homeDir.exists()) {
                homeDir.mkdirs()
            }
            if (!homeDir.exists()) return

            val hookFile = File(homeDir, HOOK_REL_PATH)
            hookFile.parentFile?.mkdirs()
            if (!hookFile.exists() || hookFile.readText() != HOOK_SCRIPT) {
                hookFile.writeText(HOOK_SCRIPT)
            }

            ensureSourced(File(homeDir, ".bashrc"), includeBashrcFirst = false)
            ensureSourced(File(homeDir, ".bash_profile"), includeBashrcFirst = true)

            val sysBashrc = File(PREFIX_ETC_BASHRC)
            if (sysBashrc.exists() && sysBashrc.canWrite()) {
                ensureSourced(sysBashrc, includeBashrcFirst = false)
            }

            val zshrc = File(homeDir, ".zshrc")
            if (zshrc.exists()) {
                ensureSourced(zshrc, includeBashrcFirst = false)
            }
        } catch (_: Throwable) {
            // Best-effort non-destructive hook installation
        }
    }

    private fun ensureSourced(rcFile: File, includeBashrcFirst: Boolean) {
        val snippet = buildString {
            append("\n").append(MARKER).append("\n")
            if (includeBashrcFirst) {
                append("[ -f \"\$HOME/.bashrc\" ] && . \"\$HOME/.bashrc\"\n")
            }
            append("[ -f \"\$HOME/$HOOK_REL_PATH\" ] && . \"\$HOME/$HOOK_REL_PATH\"\n")
        }
        if (!rcFile.exists()) {
            rcFile.writeText(snippet.trimStart())
            return
        }
        val current = rcFile.readText()
        if (!current.contains(MARKER)) {
            rcFile.appendText(snippet)
        }
    }
}