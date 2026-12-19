package com.termux.next

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import java.io.File
import java.io.IOException

class TermuxRootManager {

    fun hasSuBinary(): Boolean {
        val candidates = listOf(
            "/system/bin/su",
            "/system/xbin/su",
            "/sbin/su",
            "/su/bin/su",
            "/vendor/bin/su",
            "/data/adb/ksu/bin/su",
            "/data/adb/ap/bin/su",
            "/data/adb/magisk/su"
        )
        if (candidates.any { runCatching { File(it).exists() }.getOrDefault(false) }) {
            return true
        }
        val pathEnv = System.getenv("PATH") ?: return false
        return pathEnv.split(":").any { dir ->
            dir.isNotBlank() && runCatching { File(dir, "su").exists() }.getOrDefault(false)
        }
    }

    suspend fun requestAndVerifyRoot(): RootStatus = runInterruptible(Dispatchers.IO) {
        val (code, uid) = execute("id -u", 30_000L)
        when {
            code == 0 && uid.lineSequence().lastOrNull()?.trim() == "0" -> RootStatus.READY
            !hasSuBinary() && code == 127 -> RootStatus.UNAVAILABLE
            else -> RootStatus.DENIED
        }
    }

    suspend fun exec(command: String, cwd: String): Pair<Int, String> = runInterruptible(Dispatchers.IO) {
        execute(ShellPaths.inDirectory(cwd, command), 300_000L)
    }

    private fun execute(script: String, timeoutMs: Long): Pair<Int, String> = try {
        CommandProcess.run(ProcessBuilder("su", "-c", script), timeoutMs)
    } catch (e: IOException) {
        127 to "Root error: ${e.message}"
    } catch (e: SecurityException) {
        126 to "Root error: ${e.message}"
    }

    suspend fun listDirs(path: String): List<String> = runInterruptible(Dispatchers.IO) {
        // Use NUL separators. Parsing ls output loses leading spaces and splits names at newlines.
        val script = "cd ${ShellPaths.quote(path)} 2>/dev/null || exit 1\n" +
            "for d in */; do [ -d \"\$d\" ] && printf '%s\\0' \"\$d\"; done; exit 0"
        val (code, out) = execute(script, 10_000L)
        if (code != 0) return@runInterruptible emptyList()
        out.splitToSequence('\u0000')
            .filter { it.endsWith('/') && it.length > 1 && '/' !in it.dropLast(1) }
            .map { it.dropLast(1) }
            .sortedBy { it.lowercase() }
            .take(120)
            .map { File(path, it).absolutePath }
            .toList()
    }
}
