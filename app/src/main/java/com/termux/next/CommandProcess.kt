package com.termux.next

import android.os.Build
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

/** Non-interactive commands have no PTY. Never wait for EOF from an inherited pipe. */
internal object CommandProcess {
    private const val MAX_BYTES = 192_000
    private const val MAX_CHARS = 48_000

    fun run(
        builder: ProcessBuilder,
        timeoutMs: Long = 300_000L,
        cancelled: () -> Boolean = { false }
    ): Pair<Int, String> {
        if (Thread.currentThread().isInterrupted || cancelled()) return 130 to "Cancelled"
        val started = System.nanoTime()
        val process = builder.redirectErrorStream(true).start()
        var exit: Int? = null
        try {
            process.outputStream.close()
            val input = process.inputStream
            val buffer = ByteArray(8192)
            val output = ByteArrayOutputStream()
            var truncated = false
            var eof = false
            while (true) {
                if (Thread.currentThread().isInterrupted || cancelled()) return 130 to "Cancelled"
                if (TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started) >= timeoutMs) {
                    return 124 to "Command timed out after $timeoutMs ms"
                }

                val available = if (eof) 0 else input.available()
                if (available > 0) {
                    val count = input.read(buffer, 0, minOf(available, buffer.size))
                    if (count < 0) {
                        eof = true
                    } else {
                        val keep = minOf(count, MAX_BYTES - output.size())
                        output.write(buffer, 0, keep)
                        if (keep < count) truncated = true
                    }
                    // Keep draining even when the display limit has been reached.
                    continue
                }
                if (exit != null) break
                try {
                    exit = process.exitValue()
                    // Check available() again for bytes written just before exit.
                } catch (_: IllegalThreadStateException) {
                    Thread.sleep(15)
                }
            }
            val text = output.toString("UTF-8").trimEnd('\r', '\n')
            val result = if (truncated || text.length > MAX_CHARS) {
                text.take(MAX_CHARS) + "\n… (truncated)"
            } else text
            return exit to result
        } finally {
            if (exit == null) {
                runCatching {
                    if (Build.VERSION.SDK_INT >= 26) process.destroyForcibly() else process.destroy()
                }.onFailure { runCatching { process.destroy() } }
            }
            runCatching { process.inputStream.close() }
            runCatching { process.errorStream.close() }
            runCatching { process.outputStream.close() }
        }
    }
}
