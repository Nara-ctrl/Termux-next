package com.termux.next

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.termux.app.TermuxActivity
import com.termux.app.activities.SettingsActivity
import com.termux.next.shizuku.TermuxShizukuManager
import com.termux.terminal.TerminalSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.util.UUID

class TermuxNextController(private val activity: TermuxActivity) {

    companion object {
        const val HOME_DIR = "/data/data/com.termux/files/home"
        private const val PREFS_NAME = "termux_next_prefs"
        private const val KEY_PINNED_PATHS = "pinned_paths"
        private const val KEY_RECENT_PATHS = "recent_paths"
        private const val KEY_COMMAND_HISTORY = "command_history"
        private const val KEY_SYNTAX_HIGHLIGHT = "syntax_highlight"
        private const val KEY_AUTO_TUI = "auto_switch_tui"
        private const val KEY_OUTPUT_FONT_SP = "output_font_sp"
        private const val MAX_BLOCKS_PER_SESSION = 120
        private const val TEXT_UPDATE_THROTTLE_MS = 50L
        private const val PROMPT_SETTLE_DELAY_MS = 380L
    }

    private inner class SessionRuntime(val session: TerminalSession) {
        val blocks = mutableListOf<CommandBlock>()
        var shellCwd = session.oscCwd ?: session.cwd ?: HOME_DIR
        val directories = mutableMapOf<ExecutionTarget, String>()
        val previous = mutableMapOf<ExecutionTarget, String>()
        var isAltScreen = session.emulator?.isAlternateBufferActive == true
        var active: CommandBlock? = null
        var job: Job? = null
        var closing = false
        var transcript: CommandTranscript? = null
        val sawSemanticC get() = transcript?.semantic == true
        var lastExitCode: Int? = null
        var flushScheduled = false
        var settleScheduled = false
        var lastTextAt = 0L
        val flush = Runnable {
            flushScheduled = false
            flushTerminalOutputNow(this)
        }
        val settle = Runnable {
            settleScheduled = false
            checkPromptSettledFallback(this)
        }

        fun cwd(target: ExecutionTarget): String = directories[target] ?: when {
            target == ExecutionTarget.SHIZUKU && shellCwd.startsWith("/data/") -> "/sdcard"
            else -> shellCwd
        }

        fun cancelCallbacks() {
            mainHandler.removeCallbacks(flush)
            mainHandler.removeCallbacks(settle)
            flushScheduled = false
            settleScheduled = false
        }

        fun cancelWork() {
            cancelCallbacks()
            active?.let { if (it.executionTarget == ExecutionTarget.SHIZUKU) shizukuManager.cancelRunning(it.id) }
            job?.cancel()
            job = null
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val prefs = activity.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val runtimes = mutableMapOf<String, SessionRuntime>()
    private val commandHistory = mutableListOf<String>()
    private var historyCursor = -1

    private var destroyed = false
    private var requestedTarget = ExecutionTarget.TERMUX

    private val _uiState: MutableStateFlow<TermuxNextUiState>
    val uiState: StateFlow<TermuxNextUiState>

    private val shizukuManager: TermuxShizukuManager
    private val rootManager = TermuxRootManager()

    init {
        val loadedHistory = loadStringList(KEY_COMMAND_HISTORY, emptyList())
        commandHistory.addAll(loadedHistory.distinct().takeLast(60))
        historyCursor = commandHistory.size

        val initialRootStatus = if (rootManager.hasSuBinary()) RootStatus.UNKNOWN else RootStatus.UNAVAILABLE

        _uiState = MutableStateFlow(
            TermuxNextUiState(
                pinnedPaths = loadStringList(KEY_PINNED_PATHS, listOf(HOME_DIR, "/sdcard")),
                recentPaths = loadStringList(KEY_RECENT_PATHS, emptyList()),
                commandHistory = commandHistory.asReversed().toList(),
                syntaxHighlightEnabled = prefs.getBoolean(KEY_SYNTAX_HIGHLIGHT, true),
                autoSwitchTuiEnabled = prefs.getBoolean(KEY_AUTO_TUI, true),
                outputFontSizeSp = prefs.getInt(KEY_OUTPUT_FONT_SP, 12).coerceIn(11, 15),
                rootStatus = initialRootStatus
            )
        )
        uiState = _uiState.asStateFlow()

        shizukuManager = TermuxShizukuManager(
            context = activity.applicationContext,
            onStateChanged = { status, uid ->
                val st = _uiState.value
                _uiState.value = st.copy(shizukuStatus = status, shizukuUid = uid)
                if ((status == ShizukuStatus.UNAVAILABLE || status == ShizukuStatus.NEED_PERMISSION) &&
                    st.executionTarget == ExecutionTarget.SHIZUKU
                ) activate(ExecutionTarget.TERMUX)
            },
            onPermissionGrantedAutoEnable = {
                if (requestedTarget == ExecutionTarget.SHIZUKU) activate(ExecutionTarget.SHIZUKU)
            }
        )
        shizukuManager.start()
    }

    fun onDestroy() {
        destroyed = true
        mainHandler.removeCallbacksAndMessages(null)
        runtimes.values.forEach { it.cancelWork() }
        runtimes.clear()
        scope.cancel()
        shizukuManager.destroy()
    }

    // Keep old newline-separated preferences readable. JSON also preserves multiline history
    // and distinguishes an explicitly empty pin list from the first launch.
    private fun loadStringList(key: String, defaults: List<String>): List<String> {
        val raw = prefs.getString(key, null) ?: return defaults
        if (!raw.startsWith("v2:")) return raw.split('\n').filter { it.isNotBlank() }.distinct()
        return runCatching {
            val items = JSONArray(raw.removePrefix("v2:"))
            List(items.length()) { items.getString(it) }.filter { it.isNotBlank() }.distinct()
        }.getOrDefault(defaults)
    }

    private fun saveStringList(key: String, items: List<String>) {
        prefs.edit().putString(key, "v2:" + JSONArray(items)).apply()
    }

    fun setSyntaxHighlightEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SYNTAX_HIGHLIGHT, enabled).apply()
        _uiState.update { it.copy(syntaxHighlightEnabled = enabled) }
    }

    fun setAutoSwitchTuiEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_TUI, enabled).apply()
        _uiState.update { it.copy(autoSwitchTuiEnabled = enabled) }
        applyHostVisibility()
    }

    fun setOutputFontSizeSp(sizeSp: Int) {
        val clamped = sizeSp.coerceIn(11, 15)
        prefs.edit().putInt(KEY_OUTPUT_FONT_SP, clamped).apply()
        _uiState.update { it.copy(outputFontSizeSp = clamped) }
    }

    fun refreshPrivilegedModes() {
        shizukuManager.refreshStatus()
        if (_uiState.value.rootStatus != RootStatus.READY && _uiState.value.rootStatus != RootStatus.CHECKING) {
            val next = if (rootManager.hasSuBinary()) RootStatus.UNKNOWN else RootStatus.UNAVAILABLE
            _uiState.update { it.copy(rootStatus = next) }
        }
    }

    private fun activate(target: ExecutionTarget) {
        _uiState.update { it.copy(executionTarget = target) }
        syncSessions()
    }

    fun selectExecutionTarget(target: ExecutionTarget) {
        requestedTarget = target
        when (target) {
            ExecutionTarget.TERMUX -> activate(target)
            ExecutionTarget.SHIZUKU -> {
                shizukuManager.refreshStatus()
                if (shizukuManager.isReady()) activate(target)
                else shizukuManager.requestPermissionAndConnect()
            }
            ExecutionTarget.ROOT -> {
                if (_uiState.value.rootStatus == RootStatus.READY) return activate(target)
                if (_uiState.value.rootStatus == RootStatus.CHECKING) return
                _uiState.update { it.copy(rootStatus = RootStatus.CHECKING) }
                scope.launch {
                    val result = rootManager.requestAndVerifyRoot()
                    _uiState.update { it.copy(rootStatus = result) }
                    if (requestedTarget == target && result == RootStatus.READY) activate(target)
                }
            }
        }
    }

    fun connectOrOpenShizuku() = selectExecutionTarget(ExecutionTarget.SHIZUKU)

    fun runPhantomProcessFix() {
        val cmd = "device_config set_sync_disabled_for_tests persistent && device_config put activity_manager max_phantom_processes 2147483647 && device_config get activity_manager max_phantom_processes"
        when {
            _uiState.value.rootStatus == RootStatus.READY -> runPrivileged(cmd, ExecutionTarget.ROOT)
            shizukuManager.isReady() -> runPrivileged(cmd, ExecutionTarget.SHIZUKU)
            else -> shizukuManager.requestPermissionAndConnect()
        }
    }

    fun onActivityResumed() {
        shizukuManager.refreshStatus()
        syncSessions()
        activity.currentSession?.let { session ->
            runtimes[session.mHandle]?.let { flushTerminalOutputNow(it) }
        }
    }

    fun onSessionSelected(session: TerminalSession) {
        if (_uiState.value.activeSessionHandle != session.mHandle) historyCursor = commandHistory.size
        syncSessions()
        runtimes[session.mHandle]?.let { rt ->
            if (session.oscCwd == null && !rt.isAltScreen) {
                session.cwd?.let { onCwdChanged(session, it) }
            }
            flushTerminalOutputNow(rt)
        }
    }

    fun syncSessions() {
        if (destroyed) return
        val service = activity.termuxService
        val current = activity.currentSession
        val target = _uiState.value.executionTarget
        val sessions = if (service == null) emptyList() else synchronized(service) {
            service.termuxSessions.map { it.terminalSession }.distinctBy { it.mHandle }
        }
        val items = sessions.mapIndexed { index, session ->
            val rt = runtimes.getOrPut(session.mHandle) { SessionRuntime(session) }
            session.emulator?.let { rt.isAltScreen = session.isRunning && it.isAlternateBufferActive }
            val cwd = rt.cwd(target)
            val name = session.mSessionName?.takeIf { it.isNotBlank() }
            SessionItemState(
                handle = session.mHandle,
                title = name ?: "Session ${index + 1} · ${leafFolderName(cwd)}",
                customName = name.orEmpty(),
                cwd = cwd,
                isRunning = rt.active != null,
                isActive = session === current,
                isAltScreen = rt.isAltScreen,
                lastExitCode = rt.lastExitCode
            )
        }
        val valid = items.mapTo(hashSetOf()) { it.handle }
        for (handle in runtimes.keys - valid) runtimes.remove(handle)?.cancelWork()
        val rt = current?.let { runtimes[it.mHandle] }
        _uiState.update {
            it.copy(
                sessions = items,
                activeSessionHandle = rt?.session?.mHandle,
                currentCwd = rt?.cwd(target) ?: HOME_DIR,
                shellCwd = rt?.shellCwd ?: HOME_DIR,
                blocks = rt?.blocks?.toList().orEmpty(),
                isAltScreenActive = rt?.isAltScreen == true,
                isCommandRunning = rt?.active != null
            )
        }
        applyHostVisibility()
    }

    fun onCwdChanged(session: TerminalSession, cwd: String) {
        val rt = runtimes[session.mHandle] ?: return
        if (!cwd.startsWith('/') || '\u0000' in cwd) return
        val clean = cwd.trimEnd('/').ifEmpty { "/" }
        if (rt.shellCwd == clean) return
        rt.shellCwd = clean
        recordRecentPath(clean)
        syncSessions()
    }

    private fun recordRecentPath(path: String) {
        val clean = path.trimEnd('/').ifEmpty { "/" }
        if (_uiState.value.recentPaths.firstOrNull() == clean) return
        val updatedRecent = (listOf(clean) + _uiState.value.recentPaths.filterNot { it == clean }).take(10)
        saveStringList(KEY_RECENT_PATHS, updatedRecent)
        _uiState.update { it.copy(recentPaths = updatedRecent) }
    }

    fun onAlternateBufferChanged(session: TerminalSession, isAltBuffer: Boolean) {
        val rt = runtimes[session.mHandle] ?: return
        rt.isAltScreen = isAltBuffer
        if (isAltBuffer) rt.cancelCallbacks() else onTerminalTextChanged(session)
        syncSessions()
    }

    fun onSemanticPromptEvent(session: TerminalSession, eventType: String, param: String?) {
        val rt = runtimes[session.mHandle] ?: return
        if (rt.closing || rt.isAltScreen) return
        val active = rt.active
        if (active != null && active.executionTarget != ExecutionTarget.TERMUX) return
        when (eventType) {
            "C" -> {
                if (rt.sawSemanticC) return
                val snapshot = safeTranscript(session)
                if (active == null) {
                    val command = inferLastCommandLine(snapshot).ifBlank { "(shell command)" }
                    if (command == "clear") {
                        rt.blocks.clear()
                        syncSessions()
                        return
                    }
                    begin(rt, command, ExecutionTarget.TERMUX)
                }
                rt.cancelCallbacks()
                rt.transcript = CommandTranscript(snapshot)
                syncSessions()
            }
            "D" -> {
                if (active == null) return
                finishTerminal(rt, param?.substringBefore(';')?.trim()?.toIntOrNull() ?: 0)
            }
            // B also fires on shell startup and on prompt redraws. Only consider a changed
            // transcript after the quiet period when the shell doesn't emit C/D.
            "B" -> if (active != null && !rt.sawSemanticC) schedulePromptSettleCheck(rt)
        }
    }

    fun onTerminalTextChanged(session: TerminalSession) {
        val rt = runtimes[session.mHandle] ?: return
        if (rt.active?.executionTarget != ExecutionTarget.TERMUX || rt.isAltScreen || rt.closing) return
        if (!rt.flushScheduled && session === activity.currentSession && activity.isVisible &&
            _uiState.value.effectiveMode == TermuxUiMode.CHAT
        ) {
            rt.flushScheduled = true
            mainHandler.postDelayed(rt.flush, TEXT_UPDATE_THROTTLE_MS)
        }
        if (!rt.sawSemanticC) schedulePromptSettleCheck(rt)
    }

    private fun schedulePromptSettleCheck(rt: SessionRuntime) {
        rt.lastTextAt = SystemClock.uptimeMillis()
        if (rt.settleScheduled) return
        rt.settleScheduled = true
        mainHandler.postDelayed(rt.settle, PROMPT_SETTLE_DELAY_MS)
    }

    private fun checkPromptSettledFallback(rt: SessionRuntime) {
        if (rt.sawSemanticC || rt.isAltScreen || rt.active?.executionTarget != ExecutionTarget.TERMUX) return
        val remaining = PROMPT_SETTLE_DELAY_MS - (SystemClock.uptimeMillis() - rt.lastTextAt)
        if (remaining > 0) {
            rt.settleScheduled = true
            mainHandler.postDelayed(rt.settle, remaining)
            return
        }
        val snapshot = safeTranscript(rt.session)
        val exit = rt.transcript?.settledExit(snapshot) ?: return
        finishTerminal(rt, exit, snapshot, stripPrompt = true)
    }

    private fun flushTerminalOutputNow(rt: SessionRuntime) {
        val active = rt.active ?: return
        if (active.executionTarget != ExecutionTarget.TERMUX || rt.isAltScreen ||
            rt.session !== activity.currentSession || !activity.isVisible
        ) return
        val output = rt.transcript?.output(safeTranscript(rt.session)) ?: return
        if (rt.blocks.lastOrNull()?.output == output) return
        rt.blocks[rt.blocks.lastIndex] = active.copy(output = output)
        _uiState.update { it.copy(blocks = rt.blocks.toList()) }
    }

    private fun begin(rt: SessionRuntime, cmd: String, target: ExecutionTarget): CommandBlock {
        val block = CommandBlock(
            id = UUID.randomUUID().toString(), command = cmd, output = "",
            cwd = rt.cwd(target), status = BlockStatus.RUNNING, executionTarget = target
        )
        rt.active = block
        rt.blocks.add(block)
        if (rt.blocks.size > MAX_BLOCKS_PER_SESSION) rt.blocks.removeAt(0)
        return block
    }

    fun sendCommand(
        rawCommand: String,
        target: ExecutionTarget = _uiState.value.executionTarget,
        asInput: Boolean = false
    ): Boolean {
        val cmd = rawCommand.trim()
        if (cmd.isEmpty() || '\u0000' in cmd) return false
        val session = activity.currentSession ?: return false
        val rt = runtimes[session.mHandle] ?: return false
        if (rt.closing || session.pid <= 0) return false
        if (rt.isAltScreen && target == ExecutionTarget.TERMUX) {
            if (!asInput) return false
            session.write("$rawCommand\n")
            return true
        }
        if (rt.active != null) {
            // Interactive stdin belongs to the existing PTY block and is never persisted.
            if (!asInput || target != ExecutionTarget.TERMUX || rt.active?.executionTarget != target) return false
            session.write("$rawCommand\n")
            return true
        }
        if (target == ExecutionTarget.SHIZUKU && !shizukuManager.isReady()) {
            selectExecutionTarget(target)
            return false
        }
        if (target == ExecutionTarget.ROOT && _uiState.value.rootStatus != RootStatus.READY) {
            selectExecutionTarget(target)
            return false
        }
        if (cmd == "clear") {
            clearBlocks()
            if (target == ExecutionTarget.TERMUX) session.write("\u000c")
            return true
        }
        commandHistory.remove(cmd)
        commandHistory.add(cmd)
        if (commandHistory.size > 60) commandHistory.removeAt(0)
        historyCursor = commandHistory.size
        saveStringList(KEY_COMMAND_HISTORY, commandHistory)
        _uiState.update { it.copy(commandHistory = commandHistory.asReversed().toList()) }

        if (target != ExecutionTarget.TERMUX) {
            runPrivileged(cmd, target)
        } else {
            begin(rt, cmd, target)
            rt.transcript = CommandTranscript(safeTranscript(session), cmd)
            session.write("$cmd\n")
            schedulePromptSettleCheck(rt)
            syncSessions()
        }
        return true
    }

    private fun runPrivileged(cmd: String, target: ExecutionTarget) {
        val session = activity.currentSession ?: return
        val rt = runtimes[session.mHandle] ?: return
        if (rt.active != null || rt.closing || session.pid <= 0) return
        val block = begin(rt, cmd, target)
        val dir = ShellPaths.directory(cmd, block.cwd, rt.previous[target])
        // Absolute cd must also work if the previous directory has been deleted.
        val cwd = if (dir == null) block.cwd else "/"
        val script = if (dir == null) cmd else "cd ${ShellPaths.quote(dir)} && printf '%s.' \"\$PWD\""
        syncSessions()
        rt.job = scope.launch {
            val (code, out) = if (target == ExecutionTarget.ROOT) rootManager.exec(script, cwd)
                else shizukuManager.exec(block.id, script, cwd)
            if (rt.active !== block || runtimes[session.mHandle] !== rt) return@launch
            if (dir != null && code == 0) {
                val resolved = out.removeSuffix(".").takeIf { it.startsWith('/') } ?: dir
                rt.previous[target] = block.cwd
                rt.directories[target] = resolved.trimEnd('/').ifEmpty { "/" }
                recordRecentPath(rt.cwd(target))
                finish(rt, code, "")
            } else {
                finish(rt, code, out)
            }
        }
    }

    fun clearHistory() {
        commandHistory.clear()
        historyCursor = 0
        saveStringList(KEY_COMMAND_HISTORY, emptyList())
        _uiState.update { it.copy(commandHistory = emptyList()) }
    }

    fun changeDirectory(path: String) {
        if (!path.startsWith('/') || '\u0000' in path) return
        val command = if (_uiState.value.executionTarget == ExecutionTarget.TERMUX)
            ShellPaths.pickerCommand(path) else "cd ${ShellPaths.quote(path)}"
        sendCommand(command)
    }

    fun sendCtrlC() {
        val session = activity.currentSession ?: return
        val rt = runtimes[session.mHandle] ?: return
        val active = rt.active
        if (active == null || active.executionTarget == ExecutionTarget.TERMUX) {
            session.write("\u0003")
            if (active != null) finishTerminal(rt, 130)
        } else {
            rt.cancelWork()
            finish(rt, 130, "Cancelled")
        }
    }

    fun sendRawBytes(text: String) {
        activity.currentSession?.write(text)
    }

    fun historyPrevious(): String? {
        if (commandHistory.isEmpty()) return null
        if (historyCursor > 0) historyCursor--
        else historyCursor = 0
        return commandHistory.getOrNull(historyCursor)
    }

    fun historyNext(): String {
        if (commandHistory.isEmpty()) return ""
        if (historyCursor < commandHistory.size - 1) {
            historyCursor++
            return commandHistory[historyCursor]
        }
        historyCursor = commandHistory.size
        return ""
    }

    fun setPreferredMode(mode: TermuxUiMode) {
        _uiState.update { it.copy(preferredMode = mode) }
        if (mode == TermuxUiMode.CHAT) activity.currentSession?.let { onTerminalTextChanged(it) }
        applyHostVisibility()
    }

    fun selectSession(handle: String) {
        val service = activity.termuxService ?: return
        val session = service.getTerminalSessionForHandle(handle) ?: return
        activity.termuxTerminalSessionClient?.setCurrentSession(session)
    }

    fun createNewSession() {
        activity.termuxTerminalSessionClient?.addNewSession(false, null)
    }

    fun closeSession(handle: String) {
        val rt = runtimes[handle] ?: return
        val session = rt.session
        if (rt.closing || session.pid == 0) return
        rt.closing = true
        rt.cancelWork()
        // finishIfRunning only sends SIGKILL. TermuxSession.finish ignores a live process.
        if (session.isRunning) session.finishIfRunning()
        else activity.termuxTerminalSessionClient?.removeFinishedSession(session)
    }

    fun onSessionFinished(session: TerminalSession): Boolean {
        val rt = runtimes[session.mHandle] ?: return false
        rt.cancelWork()
        if (rt.active?.executionTarget == ExecutionTarget.TERMUX) {
            finishTerminal(rt, session.exitStatus)
        } else if (rt.active != null) {
            finish(rt, 130, "Session closed")
        }
        return rt.closing
    }

    fun renameSessionDirect(handle: String, newName: String) {
        val service = activity.termuxService ?: return
        val session = service.getTerminalSessionForHandle(handle) ?: return
        val clean = newName.trim().ifEmpty { null }
        session.mSessionName = clean
        val termuxSession = service.getTermuxSessionForTerminalSession(session)
        if (termuxSession != null) {
            termuxSession.executionCommand.shellName = clean
        }
        activity.termuxTerminalSessionClient?.termuxSessionListNotifyUpdated()
    }

    fun openLegacySettings() {
        activity.startActivity(Intent(activity, SettingsActivity::class.java))
    }

    fun togglePinPath(path: String) {
        val clean = path.trimEnd('/').ifEmpty { "/" }
        val pinned = _uiState.value.pinnedPaths
        val next = if (clean in pinned) pinned - clean else pinned + clean
        saveStringList(KEY_PINNED_PATHS, next)
        _uiState.update { it.copy(pinnedPaths = next) }
    }

    fun clearBlocks() {
        val rt = runtimes[activity.currentSession?.mHandle] ?: return
        rt.blocks.removeAll { it.id != rt.active?.id }
        syncSessions()
    }

    suspend fun listSubdirectoriesAsync(path: String): List<File> = withContext(Dispatchers.IO) {
        val local = try {
            val dir = File(path)
            if (dir.exists() && dir.isDirectory && dir.canRead()) {
                dir.listFiles()
                    ?.filter { it.isDirectory && !it.name.startsWith(".") }
                    ?.sortedBy { it.name.lowercase() }
                    ?.take(80)
                    ?: emptyList()
            } else {
                emptyList()
            }
        } catch (_: SecurityException) {
            emptyList()
        }

        // Scoped storage can return just our package, even when other apps are present.
        val restricted = path.endsWith("/Android/data") || "/Android/data/" in path
        if (!restricted && local.isNotEmpty()) return@withContext local
        val state = _uiState.value
        val rootFirst = state.executionTarget == ExecutionTarget.ROOT && state.rootStatus == RootStatus.READY
        var paths = if (rootFirst) rootManager.listDirs(path) else emptyList()
        if (paths.isEmpty() && shizukuManager.isReady()) paths = shizukuManager.listDirs(path)
        if (paths.isEmpty() && !rootFirst && state.rootStatus == RootStatus.READY) paths = rootManager.listDirs(path)
        (paths.map { File(it) } + local).distinctBy { it.absolutePath }.sortedBy { it.name.lowercase() }
    }

    suspend fun isSdcardReadableAsync(): Boolean = withContext(Dispatchers.IO) {
        try {
            val sd = File("/sdcard")
            sd.exists() && sd.canRead() && sd.listFiles() != null
        } catch (_: SecurityException) {
            false
        }
    }

    fun applyHostVisibility() {
        activity.updateTermuxNextHostVisibility(_uiState.value.effectiveMode == TermuxUiMode.CHAT)
    }

    private fun finishTerminal(
        rt: SessionRuntime,
        exit: Int,
        snapshot: String = safeTranscript(rt.session),
        stripPrompt: Boolean = false
    ) {
        val output = if (rt.isAltScreen) rt.blocks.lastOrNull()?.output.orEmpty()
            else rt.transcript?.output(snapshot, stripPrompt).orEmpty()
        if (!rt.sawSemanticC) {
            rt.session.cwd?.let { cwd ->
                if (rt.shellCwd != cwd) {
                    rt.shellCwd = cwd
                    recordRecentPath(cwd)
                }
            }
        }
        finish(rt, exit, output)
    }

    private fun finish(rt: SessionRuntime, code: Int, output: String) {
        val active = rt.active ?: return
        rt.cancelCallbacks()
        rt.blocks[rt.blocks.lastIndex] = active.copy(
            output = output,
            status = if (code == 0) BlockStatus.SUCCESS else BlockStatus.ERROR,
            exitCode = code,
            finishedAtMs = System.currentTimeMillis()
        )
        rt.lastExitCode = code
        rt.active = null
        rt.job = null
        rt.transcript = null
        syncSessions()
    }

    // TerminalBuffer is owned by the main thread. Bound the rows inspected on each flush
    // instead of copying an arbitrarily large scrollback and splitting every line.
    private fun safeTranscript(session: TerminalSession): String {
        val emulator = session.emulator ?: return ""
        val screen = emulator.screen
        val rows = minOf(screen.activeTranscriptRows, 2048)
        return screen.getSelectedText(0, -rows, emulator.mColumns, emulator.mRows).trimEnd()
    }

    private fun inferLastCommandLine(transcript: String): String {
        val lastLine = transcript.substringAfterLast('\n').trim()
        val promptIdx = maxOf(lastLine.lastIndexOf("$ "), lastLine.lastIndexOf("# "), lastLine.lastIndexOf("> "))
        return if (promptIdx >= 0 && promptIdx + 2 < lastLine.length) {
            lastLine.substring(promptIdx + 2).trim()
        } else {
            lastLine.take(80)
        }
    }

    fun shortFolderName(path: String): String {
        if (path == HOME_DIR) return "~"
        if (path.startsWith("$HOME_DIR/")) {
            return "~/" + path.removePrefix("$HOME_DIR/")
        }
        if (path == "/sdcard" || path == "/storage/emulated/0") return "/sdcard"
        if (path.startsWith("/storage/emulated/0/")) {
            return "/sdcard/" + path.removePrefix("/storage/emulated/0/")
        }
        return path
    }

    fun leafFolderName(path: String): String {
        if (path == HOME_DIR) return "~"
        if (path == "/sdcard" || path == "/storage/emulated/0") return "sdcard"
        return path.trimEnd('/').substringAfterLast('/').ifEmpty { "/" }
    }
}