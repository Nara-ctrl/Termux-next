package com.termux.next.shizuku

import android.os.Process
import androidx.annotation.Keep
import com.termux.next.CommandProcess
import com.termux.next.ShellPaths
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.system.exitProcess

@Keep
class TermuxShizukuUserService : ITermuxShizukuService.Stub() {
    // The one-way stop transaction can arrive before execCommand reaches a binder thread.
    private val cancelled = linkedSetOf<String>()
    private val activeCount = AtomicInteger()
    @Volatile private var closing = false

    override fun destroy() {
        closing = true
        // Give the command loops a chance to destroy their child processes before the VM exits.
        repeat(50) {
            if (activeCount.get() == 0) exitProcess(0)
            Thread.sleep(10)
        }
        exitProcess(0)
    }

    override fun getUid(): Int = Process.myUid()

    override fun cancelRunning(id: String) {
        synchronized(cancelled) {
            cancelled.add(id)
            if (cancelled.size > 64) cancelled.remove(cancelled.first())
        }
    }

    override fun execCommand(id: String, command: String, cwd: String): String {
        activeCount.incrementAndGet()
        return try {
            val script = ShellPaths.inDirectory(cwd, command)
            val (code, text) = CommandProcess.run(ProcessBuilder("/system/bin/sh", "-c", script)) {
                closing || synchronized(cancelled) { id in cancelled }
            }
            "$code\n$text"
        } catch (e: Exception) {
            "1\n${e.message ?: e.javaClass.simpleName}"
        } finally {
            activeCount.decrementAndGet()
            synchronized(cancelled) { cancelled.remove(id) }
        }
    }

    override fun listDirs(path: String?): Array<String> {
        if (path.isNullOrBlank()) return emptyArray()
        return try {
            val dir = File(path)
            if (!dir.exists() || !dir.isDirectory) return emptyArray()
            dir.listFiles()
                ?.filter { it.isDirectory && !it.name.startsWith(".") }
                ?.sortedBy { it.name.lowercase() }
                ?.take(120)
                ?.map { it.absolutePath }
                ?.toTypedArray()
                ?: emptyArray()
        } catch (_: SecurityException) {
            emptyArray()
        }
    }
}