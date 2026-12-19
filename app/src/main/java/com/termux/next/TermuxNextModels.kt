package com.termux.next

import androidx.compose.runtime.Immutable

enum class TermuxUiMode {
    CHAT,
    RAW_TERMINAL
}

enum class ExecutionTarget {
    TERMUX,
    SHIZUKU,
    ROOT
}

enum class ShizukuStatus {
    UNAVAILABLE,
    NEED_PERMISSION,
    CONNECTING,
    READY
}

enum class RootStatus {
    UNKNOWN,
    CHECKING,
    READY,
    DENIED,
    UNAVAILABLE
}

enum class BlockStatus {
    RUNNING,
    SUCCESS,
    ERROR
}

@Immutable
data class CommandBlock(
    val id: String,
    val command: String,
    val output: String,
    val cwd: String,
    val status: BlockStatus,
    val exitCode: Int? = null,
    val executionTarget: ExecutionTarget = ExecutionTarget.TERMUX,
    val startedAtMs: Long = System.currentTimeMillis(),
    val finishedAtMs: Long? = null
)

@Immutable
data class SessionItemState(
    val handle: String,
    val title: String,
    val customName: String = "",
    val cwd: String,
    val isRunning: Boolean,
    val isActive: Boolean,
    val isAltScreen: Boolean,
    val lastExitCode: Int? = null
)

@Immutable
data class TermuxNextUiState(
    val sessions: List<SessionItemState> = emptyList(),
    val activeSessionHandle: String? = null,
    val currentCwd: String = "/data/data/com.termux/files/home",
    val shellCwd: String = TermuxNextController.HOME_DIR,
    val blocks: List<CommandBlock> = emptyList(),
    val preferredMode: TermuxUiMode = TermuxUiMode.CHAT,
    val executionTarget: ExecutionTarget = ExecutionTarget.TERMUX,
    val shizukuStatus: ShizukuStatus = ShizukuStatus.UNAVAILABLE,
    val shizukuUid: Int? = null,
    val rootStatus: RootStatus = RootStatus.UNKNOWN,
    val isAltScreenActive: Boolean = false,
    val isCommandRunning: Boolean = false,
    val recentPaths: List<String> = emptyList(),
    val pinnedPaths: List<String> = listOf(
        "/data/data/com.termux/files/home",
        "/sdcard"
    ),
    val commandHistory: List<String> = emptyList(),
    val syntaxHighlightEnabled: Boolean = true,
    val autoSwitchTuiEnabled: Boolean = true,
    val outputFontSizeSp: Int = 12
) {
    val effectiveMode: TermuxUiMode
        get() = if (isAltScreenActive && autoSwitchTuiEnabled) TermuxUiMode.RAW_TERMINAL else preferredMode
}