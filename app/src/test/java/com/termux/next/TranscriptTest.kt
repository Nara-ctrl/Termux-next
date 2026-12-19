package com.termux.next

import com.termux.next.ui.TermuxNextIcons
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class TranscriptTest {
    @Test fun semanticCommandDoesNotFinishOnOutputResemblingPrompt() {
        val transcript = CommandTranscript("~ $ test")
        val screen = "~ $ test\ntest\n~ $"
        assertNull(transcript.settledExit(screen))
        assertEquals("test\n~ $", transcript.output(screen))
    }

    @Test fun fallbackDoesNotStripLegitimateOutputOrReuseOldPrompt() {
        val transcript = CommandTranscript("~ $", "echo Permission denied")
        assertNull(transcript.settledExit("~ $"))
        val screen = "~ $ echo Permission denied\n$\n~ $"
        assertEquals(0, transcript.settledExit(screen))
        assertEquals("$", transcript.output(screen, stripPrompt = true))
    }

    @Test fun independentSessionsAndScrolledOffAnchor() {
        val first = CommandTranscript("one $", "ls")
        val second = CommandTranscript("two $", "pwd")
        val other = "two $ pwd\n/home\ntwo $"
        assertNull(first.settledExit("one $ ls"))
        assertEquals(0, second.settledExit(other))
        assertEquals("/home", second.output(other, stripPrompt = true))
        assertEquals(1, first.settledExit("one $ ls\nPermission denied\none $"))
        val rolled = CommandTranscript("a".repeat(700) + "command")
        assertEquals("done", rolled.output("a".repeat(520) + "command\ndone"))
        val long = rolled.output("x".repeat(120_000) + "end")
        assertTrue(long.length < 24_100 && long.endsWith("end"))
    }

    @Test fun alternateBufferDoesNotChangePreferredMode() {
        val original = TermuxNextUiState()
        val tui = original.copy(isAltScreenActive = true)
        assertEquals(TermuxUiMode.RAW_TERMINAL, tui.effectiveMode)
        assertEquals(TermuxUiMode.CHAT, tui.copy(isAltScreenActive = false).effectiveMode)
        assertEquals(TermuxUiMode.CHAT, tui.copy(autoSwitchTuiEnabled = false).effectiveMode)
        assertEquals(TermuxUiMode.RAW_TERMINAL, original.copy(preferredMode = TermuxUiMode.RAW_TERMINAL).effectiveMode)
    }

    @Test fun iconsAreCachedAndOnTheSameGrid() {
        val icons = TermuxNextIcons
        val pack = with(icons) {
            listOf(Menu, Search, Add, Terminal, Chat, Folder, Home, Storage, AppData, Up, Down, Right,
                History, Clock, Copy, Check, Run, Rerun, Edit, Trash, Settings, Bolt, Root, Send, Stop,
                Star, Pin, Close, Refresh, Shield, Clear, External, Code, Type, QuickKeys, Tab, Error)
        }
        assertSame(pack.first(), icons.Menu)
        assertEquals(pack.size, pack.distinctBy { it.name }.size)
        for (icon in pack) {
            assertEquals(24f, icon.viewportWidth)
            assertEquals(24f, icon.viewportHeight)
            assertTrue(icon.root.size > 0)
        }
    }
}
