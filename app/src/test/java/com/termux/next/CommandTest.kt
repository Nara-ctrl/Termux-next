package com.termux.next

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CommandTest {
    @get:Rule val temporary = TemporaryFolder()

    private fun bash(script: String): ProcessBuilder {
        val executable = listOf("/bin/bash", "C:/Program Files/Git/bin/bash.exe").firstOrNull { File(it).isFile }
        assumeTrue(executable != null)
        // Windows re-parses double quotes in -c arguments before Git Bash receives them.
        val file = temporary.newFile().apply { writeText(script) }
        return ProcessBuilder(executable!!, "--noprofile", "--norc", file.absolutePath)
    }

    @Test fun literalDirectoryRoundTrip() {
        for (path in listOf("/folder with space ", "/a'b", "/\"&;#\$()[]", "/x\\y", "/한글/🚀", "/a\nb")) {
            val quoted = ShellPaths.quote(path)
            assertEquals(path, ShellPaths.directory("cd $quoted", "/", null))
            assertEquals(0 to path, CommandProcess.run(bash("printf '%s' " + ShellPaths.pickerCommand(path).drop(3))))
        }
    }

    @Test fun standaloneAndCompoundCd() {
        assertEquals("/one/two three", ShellPaths.directory("cd two\\ three", "/one", null))
        assertEquals("/one/a 'b'", ShellPaths.directory("cd \"a 'b'\"", "/one", null))
        assertEquals("/one/prev", ShellPaths.directory("cd -", "/one", "/one/prev"))
        assertEquals("/x", ShellPaths.directory("cd -- /x", "/one", null))
        assertNull(ShellPaths.directory("cd /x && pwd", "/", null))
        assertNull(ShellPaths.directory("cd /x; echo ok", "/", null))
        assertNull(ShellPaths.directory("cd 'incomplete", "/", null))
    }

    @Test fun failedCdDoesNotRunCommand() {
        val (code, output) = CommandProcess.run(bash(ShellPaths.inDirectory("/missing-999-not-a-dir", "echo wrong-dir")))
        assertTrue(code != 0 && "wrong-dir" !in output)
    }

    @Test(timeout = 5000) fun stderrAndExitCode() {
        assertEquals(7 to "stdout stderr", CommandProcess.run(bash("printf 'stdout '; printf stderr >&2; exit 7")))
    }

    @Test(timeout = 5000) fun drainsBeyondDisplayLimit() {
        val (code, out) = CommandProcess.run(bash("printf '%0300000d' 0 >&2"))
        assertEquals(0, code)
        assertTrue(out.endsWith("(truncated)") && out.length < 48100)
    }

    @Test(timeout = 5000) fun timeoutAndCancellation() {
        assertEquals(124, CommandProcess.run(bash("while true; do :; done"), 100).first)
        var polls = 0
        assertEquals(130, CommandProcess.run(bash("while true; do :; done")) { ++polls > 2 }.first)
    }
}
