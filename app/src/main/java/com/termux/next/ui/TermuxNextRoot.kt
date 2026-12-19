package com.termux.next.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.termux.R
import com.termux.next.*
import com.termux.next.ui.TermuxNextIcons as Glyph
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TermuxNextChatOverlay(controller: TermuxNextController) {
    val state by controller.uiState.collectAsStateWithLifecycle()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val searchListState = rememberLazyListState()
    val context = LocalContext.current

    val drafts = remember { mutableStateMapOf<String, TextFieldValue>() }
    val handle = state.activeSessionHandle
    val inputText = drafts[handle] ?: TextFieldValue()
    fun setDraft(value: TextFieldValue) {
        if (handle != null) drafts[handle] = value
    }
    fun pickCommand(command: String) = setDraft(TextFieldValue(command, TextRange(command.length)))

    LaunchedEffect(state.sessions) {
        val live = state.sessions.mapTo(hashSetOf()) { it.handle }
        (drafts.keys - live).forEach { drafts.remove(it) }
    }
    if (state.effectiveMode != TermuxUiMode.CHAT) return

    var showDirectoryPicker by remember(handle) { mutableStateOf(false) }
    var showQuickTray by remember { mutableStateOf(false) }
    var showSessionSearch by remember(handle) { mutableStateOf(false) }
    var sessionSearchQuery by remember(handle) { mutableStateOf("") }
    var showSettingsPopup by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<SessionItemState?>(null) }

    val activeSession = remember(state.sessions, state.activeSessionHandle) {
        state.sessions.firstOrNull { it.handle == state.activeSessionHandle }
    }

    val displayedBlocks = remember(state.blocks, showSessionSearch, sessionSearchQuery) {
        val q = if (showSessionSearch) sessionSearchQuery.trim() else ""
        if (q.isEmpty()) state.blocks
        else state.blocks.filter {
            it.command.contains(q, ignoreCase = true) ||
                it.output.contains(q, ignoreCase = true) ||
                it.cwd.contains(q, ignoreCase = true)
        }
    }

    val focus = LocalFocusManager.current
    fun closeSearch() {
        focus.clearFocus()
        showSessionSearch = false
        sessionSearchQuery = ""
    }
    BackHandler(enabled = showSessionSearch) { closeSearch() }

    LaunchedEffect(handle, state.blocks.lastOrNull()?.id) {
        if (!showSessionSearch && state.blocks.isNotEmpty()) {
            listState.scrollToItem(state.blocks.lastIndex)
        }
    }

    TermuxNextTheme {
        ModalNavigationDrawer(
            drawerState = drawerState,
            drawerContent = {
                SessionDrawerContent(
                    sessions = state.sessions,
                    onSelect = { handle ->
                        controller.selectSession(handle)
                        scope.launch { drawerState.close() }
                    },
                    onNewSession = {
                        controller.createNewSession()
                        scope.launch { drawerState.close() }
                    },
                    onRename = { item -> renameTarget = item },
                    onClose = { controller.closeSession(it) },
                    onSettings = {
                        scope.launch { drawerState.close() }
                        showSettingsPopup = true
                    }
                )
            }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(NextColors.Bg)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .background(NextColors.Bg),
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedContent(
                        targetState = showSessionSearch,
                        transitionSpec = {
                            fadeIn(tween(150)).togetherWith(fadeOut(tween(120)))
                        },
                        label = "headerSearchMorph"
                    ) { searching ->
                        if (searching) {
                            InPlaceHeaderSearchBar(
                                query = sessionSearchQuery,
                                onQueryChange = { sessionSearchQuery = it },
                                matchCount = displayedBlocks.size,
                                totalCount = state.blocks.size,
                                onClose = ::closeSearch
                            )
                        } else {
                            MinimalHeaderBar(
                                sessionTitle = activeSession?.title ?: "Termux-next",
                                isRunning = state.isCommandRunning,
                                onOpenDrawer = { scope.launch { drawerState.open() } },
                                onOpenSearch = { showSessionSearch = true },
                                onNewSession = { controller.createNewSession() },
                                onSwitchToRaw = { controller.setPreferredMode(TermuxUiMode.RAW_TERMINAL) }
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    when {
                        state.blocks.isEmpty() -> {
                            EmptyTerminal(
                                displayPath = controller.shortFolderName(state.currentCwd),
                                onQuickCommand = { controller.sendCommand(it) }
                            )
                        }
                        displayedBlocks.isEmpty() && sessionSearchQuery.isNotBlank() -> {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "No matches for \"$sessionSearchQuery\"",
                                    color = NextColors.TextMuted,
                                    fontSize = 13.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                        else -> {
                            val activeQuery = if (showSessionSearch) sessionSearchQuery else ""
                            LazyColumn(
                                state = if (activeQuery.isBlank()) listState else searchListState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = 8.dp,
                                    bottom = 14.dp
                                ),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(displayedBlocks, key = { it.id }) { block ->
                                    CommandTurn(
                                        block = block,
                                        shortCwd = controller.shortFolderName(block.cwd),
                                        syntaxEnabled = state.syntaxHighlightEnabled,
                                        outputFontSp = state.outputFontSizeSp,
                                        searchQuery = activeQuery,
                                        onCopy = { text -> copyToClipboard(context, text) },
                                        onRerun = { if (!state.isCommandRunning) controller.sendCommand(block.command) }
                                    )
                                }
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = showQuickTray,
                    enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(tween(150)),
                    exit = shrinkVertically(spring(stiffness = Spring.StiffnessMedium)) + fadeOut(tween(120))
                ) {
                    QuickKeyStrip(
                        onHistoryPrev = { controller.historyPrevious()?.let(::pickCommand) },
                        onHistoryNext = { pickCommand(controller.historyNext()) },
                        onTab = { controller.sendRawBytes("\t") },
                        onCtrlC = { controller.sendCtrlC() },
                        onClear = {
                            controller.clearBlocks()
                            showQuickTray = false
                        },
                        onQuickCmd = { controller.sendCommand(it) }
                    )
                }

                ComposerDock(
                    value = inputText,
                    onValueChange = ::setDraft,
                    folderLabel = controller.leafFolderName(state.currentCwd),
                    fullShortPath = controller.shortFolderName(state.currentCwd),
                    executionTarget = state.executionTarget,
                    shizukuStatus = state.shizukuStatus,
                    shizukuUid = state.shizukuUid,
                    rootStatus = state.rootStatus,
                    history = state.commandHistory,
                    isDirPickerOpen = showDirectoryPicker,
                    isQuickTrayOpen = showQuickTray,
                    isRunning = state.isCommandRunning,
                    acceptsInput = state.blocks.lastOrNull()?.executionTarget == ExecutionTarget.TERMUX,
                    onSelectTarget = { controller.selectExecutionTarget(it) },
                    onRefreshModes = { controller.refreshPrivilegedModes() },
                    onOpenDirPicker = { showDirectoryPicker = true },
                    onToggleQuickTray = { showQuickTray = !showQuickTray },
                    onPickHistory = ::pickCommand,
                    onRunHistory = { cmd -> controller.sendCommand(cmd) },
                    onClearHistory = { controller.clearHistory() },
                    onStop = { controller.sendCtrlC() },
                    onSend = {
                        if (handle == controller.uiState.value.activeSessionHandle && inputText.text.isNotBlank() &&
                            controller.sendCommand(inputText.text, asInput = true)
                        ) {
                            setDraft(TextFieldValue())
                        }
                    }
                )
            }
        }

        if (showDirectoryPicker) {
            ProjectDirectoryPickerSheet(
                currentCwd = state.currentCwd,
                pinnedPaths = state.pinnedPaths,
                recentPaths = state.recentPaths,
                privilegedReady = state.shizukuStatus == ShizukuStatus.READY || state.rootStatus == RootStatus.READY,
                controller = controller,
                onDismiss = { showDirectoryPicker = false },
                onSelectPath = { path ->
                    showDirectoryPicker = false
                    controller.changeDirectory(path)
                },
                onTogglePin = { controller.togglePinPath(it) },
                onSetupStorage = {
                    showDirectoryPicker = false
                    controller.sendCommand("termux-setup-storage", ExecutionTarget.TERMUX)
                }
            )
        }

        if (showSettingsPopup) {
            TermuxNextSettingsPopup(
                state = state,
                onDismiss = { showSettingsPopup = false },
                onConnectShizuku = { controller.connectOrOpenShizuku() },
                onSelectTarget = { controller.selectExecutionTarget(it) },
                onFixPhantomProcess = {
                    showSettingsPopup = false
                    controller.runPhantomProcessFix()
                },
                onToggleSyntax = { controller.setSyntaxHighlightEnabled(it) },
                onToggleAutoTui = { controller.setAutoSwitchTuiEnabled(it) },
                onChangeFontSize = { controller.setOutputFontSizeSp(it) },
                onSetupStorage = {
                    showSettingsPopup = false
                    controller.sendCommand("termux-setup-storage", ExecutionTarget.TERMUX)
                },
                onClearSession = {
                    controller.clearBlocks()
                    showSettingsPopup = false
                },
                onOpenLegacySettings = {
                    showSettingsPopup = false
                    controller.openLegacySettings()
                }
            )
        }

        renameTarget?.let { target ->
            RenameSessionDialog(
                initialName = target.customName,
                placeholder = target.title,
                onDismiss = { renameTarget = null },
                onConfirm = { newName ->
                    controller.renameSessionDirect(target.handle, newName)
                    renameTarget = null
                }
            )
        }
    }
}

@Composable
private fun ExecutionModeIcon(
    target: ExecutionTarget,
    size: Dp = 15.dp
) {
    when (target) {
        ExecutionTarget.TERMUX -> TermuxLogo(size)
        ExecutionTarget.SHIZUKU -> {
            Icon(
                imageVector = Glyph.Bolt,
                contentDescription = "Shizuku",
                tint = NextColors.ShizukuBlue,
                modifier = Modifier.size(size + 1.dp)
            )
        }
        ExecutionTarget.ROOT -> {
            Icon(
                imageVector = Glyph.Root,
                contentDescription = "Root",
                tint = NextColors.RootRed,
                modifier = Modifier.size(size)
            )
        }
    }
}

@Composable
private fun MinimalHeaderBar(
    sessionTitle: String,
    isRunning: Boolean,
    onOpenDrawer: () -> Unit,
    onOpenSearch: () -> Unit,
    onNewSession: () -> Unit,
    onSwitchToRaw: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ActionIcon(onClick = onOpenDrawer, size = 40.dp) {
            Icon(
                imageVector = Glyph.Menu,
                contentDescription = "Sessions",
                tint = NextColors.TextPrimary,
                modifier = Modifier.size(21.dp)
            )
        }

        Spacer(Modifier.width(4.dp))

        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StatusDot(
                color = if (isRunning) NextColors.Warning else NextColors.Success,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = sessionTitle,
                color = NextColors.TextPrimary,
                fontSize = 15.sp,
                letterSpacing = (-0.2).sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        ActionIcon(onClick = onOpenSearch, size = 40.dp) {
            Icon(
                imageVector = Glyph.Search,
                contentDescription = "Search in session",
                tint = NextColors.TextSecondary,
                modifier = Modifier.size(20.dp)
            )
        }

        ActionIcon(onClick = onNewSession, size = 40.dp) {
            Icon(
                imageVector = Glyph.Add,
                contentDescription = "New Session",
                tint = NextColors.TextSecondary,
                modifier = Modifier.size(21.dp)
            )
        }

        Spacer(Modifier.width(4.dp))

        Surface(
            onClick = onSwitchToRaw,
            color = NextColors.SurfaceElevated,
            shape = RoundedCornerShape(9.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Glyph.Terminal,
                    contentDescription = "Raw Terminal",
                    tint = NextColors.TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = "Raw",
                    color = NextColors.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun InPlaceHeaderSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    matchCount: Int,
    totalCount: Int,
    onClose: () -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(focusRequester) {
        withFrameNanos { }
        focusRequester.requestFocus()
    }

    val searchTextStyle = TerminalText.copy(
        color = NextColors.TextPrimary,
        fontSize = 14.sp,
        lineHeight = 20.sp
    )

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(NextColors.SurfaceElevated)
            .padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Glyph.Search,
            contentDescription = null,
            tint = NextColors.TextMuted,
            modifier = Modifier.size(17.dp)
        )
        Spacer(Modifier.width(8.dp))

        BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { defaultKeyboardAction(ImeAction.Done) }),
            textStyle = searchTextStyle,
            cursorBrush = SolidColor(NextColors.ActionWhite),
            modifier = Modifier
                .weight(1f)
                .focusRequester(focusRequester),
            decorationBox = { innerTextField ->
                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (query.isEmpty()) {
                        Text(
                            text = "Search in session",
                            style = searchTextStyle.copy(color = NextColors.TextMuted),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    innerTextField()
                }
            }
        )

        if (query.isNotBlank()) {
            Text(
                text = "$matchCount/$totalCount",
                color = NextColors.TextSecondary,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.padding(horizontal = 6.dp)
            )
        }
        ActionIcon(onClick = onClose, size = 34.dp) {
            Icon(
                imageVector = Glyph.Close,
                contentDescription = "Close Search",
                tint = NextColors.TextSecondary,
                modifier = Modifier.size(17.dp)
            )
        }
    }
}

@Composable
private fun ComposerDock(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    folderLabel: String,
    fullShortPath: String,
    executionTarget: ExecutionTarget,
    shizukuStatus: ShizukuStatus,
    shizukuUid: Int?,
    rootStatus: RootStatus,
    history: List<String>,
    isDirPickerOpen: Boolean,
    isQuickTrayOpen: Boolean,
    isRunning: Boolean,
    acceptsInput: Boolean,
    onSelectTarget: (ExecutionTarget) -> Unit,
    onRefreshModes: () -> Unit,
    onOpenDirPicker: () -> Unit,
    onToggleQuickTray: () -> Unit,
    onPickHistory: (String) -> Unit,
    onRunHistory: (String) -> Unit,
    onClearHistory: () -> Unit,
    onStop: () -> Unit,
    onSend: () -> Unit
) {
    var showModePopup by remember { mutableStateOf(false) }
    var showHistoryPopup by remember { mutableStateOf(false) }

    val composerBorderColor = when (executionTarget) {
        ExecutionTarget.SHIZUKU -> NextColors.ShizukuBlue.copy(alpha = 0.42f)
        ExecutionTarget.ROOT -> NextColors.RootRed.copy(alpha = 0.56f)
        ExecutionTarget.TERMUX -> NextColors.Border
    }
    val dirChevronRot by animateFloatAsState(
        targetValue = if (isDirPickerOpen) 180f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "dirChevron"
    )
    val modeChevronRot by animateFloatAsState(
        targetValue = if (showModePopup) 180f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "modeChevron"
    )
    val histChevronRot by animateFloatAsState(
        targetValue = if (showHistoryPopup) 180f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "histChevron"
    )
    val plusRotation by animateFloatAsState(
        targetValue = if (isQuickTrayOpen) 45f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "plusRotate"
    )
    val canSend = value.text.isNotBlank() && (!isRunning || (acceptsInput && executionTarget == ExecutionTarget.TERMUX))
    val compact = LocalConfiguration.current.screenWidthDp < 240 + 110 * LocalDensity.current.fontScale
    val sendBg by animateColorAsState(
        targetValue = when {
            isRunning && !canSend -> NextColors.Error
            canSend && executionTarget == ExecutionTarget.SHIZUKU -> NextColors.ShizukuBlue
            canSend && executionTarget == ExecutionTarget.ROOT -> NextColors.RootRed
            canSend -> NextColors.ActionWhite
            else -> NextColors.Border
        },
        animationSpec = tween(180),
        label = "sendBg"
    )

    val cursorColor = when (executionTarget) {
        ExecutionTarget.SHIZUKU -> NextColors.ShizukuBlue
        ExecutionTarget.ROOT -> NextColors.RootRed
        ExecutionTarget.TERMUX -> NextColors.ActionWhite
    }

    val inputStyle = TerminalText.copy(
        color = NextColors.TextPrimary,
        fontSize = 14.sp,
        lineHeight = 20.sp
    )

    val modeLabel = when (executionTarget) {
        ExecutionTarget.TERMUX -> "Termux"
        ExecutionTarget.SHIZUKU -> "Shizuku"
        ExecutionTarget.ROOT -> "Root"
    }
    val modeTextColor = when (executionTarget) {
        ExecutionTarget.SHIZUKU -> NextColors.ShizukuBlue
        ExecutionTarget.ROOT -> NextColors.RootGlow
        ExecutionTarget.TERMUX -> NextColors.TextPrimary
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 10.dp, end = 10.dp, top = 4.dp, bottom = 10.dp)
    ) {
        Surface(
            color = NextColors.Surface,
            shape = RoundedCornerShape(ComposerRadius),
            border = BorderStroke(0.75.dp, composerBorderColor),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 7.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 32.dp)
                        .padding(horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onOpenDirPicker() }
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Glyph.Folder,
                            contentDescription = null,
                            tint = NextColors.TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (fullShortPath.length <= 28) fullShortPath else folderLabel,
                            modifier = Modifier.weight(1f, fill = false),
                            style = TerminalText,
                            color = NextColors.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.width(2.dp))
                        Icon(
                            imageVector = Glyph.Down,
                            contentDescription = "Select Directory",
                            tint = NextColors.TextSecondary,
                            modifier = Modifier
                                .size(16.dp)
                                .graphicsLayer { rotationZ = dirChevronRot }
                        )
                    }
                }

                Spacer(Modifier.height(4.dp))

                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    textStyle = inputStyle,
                    cursorBrush = SolidColor(cursorColor),
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send, autoCorrectEnabled = false),
                    keyboardActions = KeyboardActions(onSend = { if (canSend) onSend() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(NextColors.SurfaceElevated, RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .heightIn(min = 24.dp),
                    decorationBox = { innerTextField ->
                        Box(
                            contentAlignment = Alignment.CenterStart,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (value.text.isEmpty()) {
                                Text(
                                    text = when (executionTarget) {
                                        ExecutionTarget.SHIZUKU -> "Shizuku command"
                                        ExecutionTarget.ROOT -> "Root command"
                                        ExecutionTarget.TERMUX -> "Enter command"
                                    },
                                    style = inputStyle.copy(color = NextColors.TextMuted)
                                )
                            }
                            innerTextField()
                        }
                    }
                )

                Spacer(Modifier.height(4.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 40.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ActionIcon(
                        onClick = onToggleQuickTray,
                        size = 38.dp
                    ) {
                        Icon(
                            imageVector = Glyph.Add,
                            contentDescription = "Quick Keys",
                            tint = if (isQuickTrayOpen) NextColors.TextPrimary else NextColors.TextSecondary,
                            modifier = Modifier
                                .size(20.dp)
                                .graphicsLayer { rotationZ = plusRotation }
                        )
                    }

                    Spacer(Modifier.width(2.dp))

                    Box {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    onRefreshModes()
                                    showModePopup = true
                                }
                                .padding(horizontal = 6.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ExecutionModeIcon(
                                target = executionTarget,
                                size = 15.dp
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = modeLabel,
                                maxLines = 1,
                                color = modeTextColor,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Spacer(Modifier.width(2.dp))
                            Icon(
                                imageVector = Glyph.Down,
                                contentDescription = "Select Mode",
                                tint = NextColors.TextSecondary,
                                modifier = Modifier
                                    .size(14.dp)
                                    .graphicsLayer { rotationZ = modeChevronRot }
                            )
                        }

                        ModePickerPopup(
                            expanded = showModePopup,
                            currentTarget = executionTarget,
                            shizukuStatus = shizukuStatus,
                            shizukuUid = shizukuUid,
                            rootStatus = rootStatus,
                            onDismiss = { showModePopup = false },
                            onRefresh = onRefreshModes,
                            onSelect = { chosen ->
                                showModePopup = false
                                onSelectTarget(chosen)
                            }
                        )
                    }

                    Spacer(Modifier.width(2.dp))

                    // History Picker (height-capped scrollable popup)
                    Box {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { showHistoryPopup = true }
                                .padding(horizontal = 6.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Glyph.History,
                                contentDescription = "Command History",
                                tint = if (showHistoryPopup) NextColors.TextPrimary else NextColors.TextSecondary,
                                modifier = Modifier.size(15.dp)
                            )
                            if (!compact) {
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = "History",
                                    color = if (showHistoryPopup) NextColors.TextPrimary else NextColors.TextSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                            Spacer(Modifier.width(2.dp))
                            Icon(
                                imageVector = Glyph.Down,
                                contentDescription = null,
                                tint = NextColors.TextSecondary,
                                modifier = Modifier
                                    .size(14.dp)
                                    .graphicsLayer { rotationZ = histChevronRot }
                            )
                        }

                        HistoryPopup(
                            expanded = showHistoryPopup,
                            history = history,
                            onDismiss = { showHistoryPopup = false },
                            onSelectToInput = { cmd ->
                                showHistoryPopup = false
                                onPickHistory(cmd)
                            },
                            onRunDirect = { cmd ->
                                showHistoryPopup = false
                                onRunHistory(cmd)
                            },
                            onClearHistory = {
                                onClearHistory()
                                showHistoryPopup = false
                            }
                        )
                    }

                    Spacer(Modifier.weight(1f))

                    val sendInteraction = remember { MutableInteractionSource() }
                    val pressed by sendInteraction.collectIsPressedAsState()
                    val pressScale by animateFloatAsState(
                        targetValue = if (pressed) 0.9f else 1f,
                        animationSpec = spring(stiffness = Spring.StiffnessMedium),
                        label = "sendScale"
                    )

                    Surface(
                        onClick = { if (isRunning && !canSend) onStop() else onSend() },
                        interactionSource = sendInteraction,
                        color = sendBg,
                        shape = CircleShape,
                        modifier = Modifier
                            .size(38.dp)
                            .graphicsLayer {
                                scaleX = pressScale
                                scaleY = pressScale
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            AnimatedContent(
                                targetState = isRunning && !canSend,
                                transitionSpec = {
                                    (fadeIn(tween(140)) + scaleIn(initialScale = 0.7f))
                                        .togetherWith(fadeOut(tween(100)) + scaleOut(targetScale = 0.7f))
                                },
                                label = "sendStopIcon"
                            ) { showStop ->
                                val iconTint = when {
                                    showStop -> Color.White
                                    canSend && executionTarget == ExecutionTarget.ROOT -> Color.White
                                    canSend -> NextColors.ActionOnWhite
                                    else -> NextColors.TextMuted
                                }
                                Icon(
                                    imageVector = if (showStop) Glyph.Stop else Glyph.Send,
                                    contentDescription = if (showStop) "Stop" else "Run",
                                    tint = iconTint,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        if (executionTarget != ExecutionTarget.TERMUX) {
            ComposerModeEffectsOverlay(executionTarget, Modifier.matchParentSize())
        }
    }
}

@Composable
private fun ModePickerPopup(
    expanded: Boolean,
    currentTarget: ExecutionTarget,
    shizukuStatus: ShizukuStatus,
    shizukuUid: Int?,
    rootStatus: RootStatus,
    onDismiss: () -> Unit,
    onRefresh: () -> Unit,
    onSelect: (ExecutionTarget) -> Unit
) {
    val shizukuBadge = when (shizukuStatus) {
        ShizukuStatus.READY -> when (shizukuUid) {
            0 -> "UID 0"
            null -> "Ready"
            else -> "ADB"
        }
        ShizukuStatus.NEED_PERMISSION -> "Grant"
        ShizukuStatus.CONNECTING -> "Connecting"
        ShizukuStatus.UNAVAILABLE -> "Off"
    }
    val rootBadge = when (rootStatus) {
        RootStatus.READY -> "UID 0"
        RootStatus.CHECKING -> "Checking"
        RootStatus.DENIED -> "Denied"
        RootStatus.UNAVAILABLE -> "No su"
        RootStatus.UNKNOWN -> "su"
    }

    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        offset = DpOffset(0.dp, 4.dp),
        shape = RoundedCornerShape(12.dp),
        containerColor = NextColors.Surface,
        border = BorderStroke(0.6.dp, NextColors.Border),
        shadowElevation = 12.dp,
        modifier = Modifier
            .width(minOf(276.dp, (LocalConfiguration.current.screenWidthDp.dp - 24.dp).coerceAtLeast(1.dp)))
            .heightIn(max = minOf(240.dp, LocalConfiguration.current.screenHeightDp.dp * 0.55f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 8.dp, top = 4.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Execution Mode",
                color = NextColors.TextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            ActionIcon(onClick = onRefresh, size = 36.dp) {
                Icon(
                    imageVector = Glyph.Refresh,
                    contentDescription = "Refresh status",
                    tint = NextColors.TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        HorizontalDivider(color = NextColors.BorderSoft, thickness = 0.75.dp)
        Spacer(Modifier.height(4.dp))

        ModePickerRow(
            target = ExecutionTarget.TERMUX,
            title = "Termux",
            subtitle = "Local Shell",
            badgeText = null,
            badgeColor = NextColors.TextSecondary,
            selected = currentTarget == ExecutionTarget.TERMUX,
            onClick = { onSelect(ExecutionTarget.TERMUX) }
        )

        ModePickerRow(
            target = ExecutionTarget.SHIZUKU,
            title = "Shizuku",
            subtitle = "Privileged ADB",
            badgeText = shizukuBadge,
            badgeColor = if (shizukuStatus == ShizukuStatus.READY) NextColors.ShizukuBlue else NextColors.TextSecondary,
            selected = currentTarget == ExecutionTarget.SHIZUKU,
            onClick = { onSelect(ExecutionTarget.SHIZUKU) }
        )

        ModePickerRow(
            target = ExecutionTarget.ROOT,
            title = "Root",
            subtitle = "Superuser",
            badgeText = rootBadge,
            badgeColor = when (rootStatus) {
                RootStatus.READY -> NextColors.RootRed
                RootStatus.DENIED -> NextColors.Error
                else -> NextColors.TextSecondary
            },
            selected = currentTarget == ExecutionTarget.ROOT,
            onClick = { onSelect(ExecutionTarget.ROOT) }
        )

        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun ModePickerRow(
    target: ExecutionTarget,
    title: String,
    subtitle: String,
    badgeText: String?,
    badgeColor: Color,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) NextColors.SurfaceElevated else Color.Transparent)
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ExecutionModeIcon(
            target = target,
            size = 16.dp
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = title,
            color = NextColors.TextPrimary,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = subtitle,
            color = NextColors.TextMuted,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (badgeText != null) {
            Surface(
                color = badgeColor.copy(alpha = 0.14f),
                shape = RoundedCornerShape(8.dp),
            ) {
                Text(
                    text = badgeText,
                    color = badgeColor,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                )
            }
            Spacer(Modifier.width(6.dp))
        }
        if (selected) {
            Icon(
                imageVector = Glyph.Check,
                contentDescription = "Selected",
                tint = NextColors.TextPrimary,
                modifier = Modifier.size(16.dp)
            )
        } else {
            Icon(
                imageVector = Glyph.Right,
                contentDescription = null,
                tint = NextColors.TextMuted,
                modifier = Modifier.size(15.dp)
            )
        }
    }
}

@Composable
private fun HistoryPopup(
    expanded: Boolean,
    history: List<String>,
    onDismiss: () -> Unit,
    onSelectToInput: (String) -> Unit,
    onRunDirect: (String) -> Unit,
    onClearHistory: () -> Unit
) {
    val fallbackQuick = remember {
        listOf("ls -la", "pwd", "pkg update", "termux-setup-storage")
    }
    val displayItems = if (history.isNotEmpty()) history else fallbackQuick
    val isEmptyHistory = history.isEmpty()

    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        offset = DpOffset(0.dp, 4.dp),
        shape = RoundedCornerShape(12.dp),
        containerColor = NextColors.Surface,
        border = BorderStroke(0.6.dp, NextColors.Border),
        shadowElevation = 12.dp,
        modifier = Modifier
            .width(minOf(276.dp, (LocalConfiguration.current.screenWidthDp.dp - 24.dp).coerceAtLeast(1.dp)))
            .heightIn(max = minOf(240.dp, LocalConfiguration.current.screenHeightDp.dp * 0.55f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 8.dp, top = 4.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (isEmptyHistory) "Quick Commands" else "History (${displayItems.size})",
                color = NextColors.TextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            if (!isEmptyHistory) {
                ActionIcon(onClick = onClearHistory, size = 36.dp) {
                    Icon(
                        imageVector = Glyph.Trash,
                        contentDescription = "Clear History",
                        tint = NextColors.TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        HorizontalDivider(color = NextColors.BorderSoft, thickness = 0.75.dp)
        Spacer(Modifier.height(4.dp))

        // DropdownMenu already owns a scroll container. Bound that viewport, not a nested one.
        displayItems.forEachIndexed { idx, cmd ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 2.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onSelectToInput(cmd) }
                    .padding(start = 10.dp, end = 4.dp, top = 7.dp, bottom = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (idx == 0 && !isEmptyHistory) Glyph.Clock else Glyph.Terminal,
                    contentDescription = null,
                    tint = if (idx == 0 && !isEmptyHistory) NextColors.Accent else NextColors.TextSecondary,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = cmd,
                    color = NextColors.TextPrimary,
                    fontSize = 13.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(4.dp))
                ActionIcon(
                    onClick = { onRunDirect(cmd) },
                    size = 36.dp
                ) {
                    Icon(
                        imageVector = Glyph.Run,
                        contentDescription = "Run now",
                        tint = NextColors.TextSecondary,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun CommandTurn(
    block: CommandBlock,
    shortCwd: String,
    syntaxEnabled: Boolean,
    outputFontSp: Int,
    searchQuery: String,
    onCopy: (String) -> Unit,
    onRerun: () -> Unit
) {
    val lineCount = remember(block.output) { 1 + block.output.count { it == '\n' } }
    val longOutput = lineCount > 22
    var expanded by remember(block.id) { mutableStateOf(false) }
    val matchingOutput = remember(searchQuery, block.output) {
        longOutput && searchQuery.isNotBlank() && block.output.contains(searchQuery, ignoreCase = true)
    }
    val visible = remember(block.output, expanded, matchingOutput) {
        if (!longOutput || expanded || matchingOutput) block.output
        else block.output.lineSequence().take(18).joinToString("\n")
    }
    val command = remember(block.command, syntaxEnabled, searchQuery) {
        TermuxNextSyntax.highlightCommand(block.command, syntaxEnabled, searchQuery)
    }
    val output = remember(visible, syntaxEnabled, searchQuery) {
        TermuxNextSyntax.highlightOutput(visible, syntaxEnabled, searchQuery)
    }
    var copied by remember(block.id) { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1300)
            copied = false
        }
    }

    val targetColor = when (block.executionTarget) {
        ExecutionTarget.TERMUX -> NextColors.TextSecondary
        ExecutionTarget.SHIZUKU -> NextColors.ShizukuBlue
        ExecutionTarget.ROOT -> NextColors.RootGlow
    }
    val statusColor = when (block.status) {
        BlockStatus.SUCCESS -> NextColors.Success
        BlockStatus.ERROR -> NextColors.Error
        BlockStatus.RUNNING -> NextColors.Warning
    }

    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(NextColors.SurfaceElevated, RoundedCornerShape(10.dp))
                .padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = when (block.executionTarget) {
                    ExecutionTarget.SHIZUKU -> Glyph.Bolt
                    ExecutionTarget.ROOT -> Glyph.Root
                    ExecutionTarget.TERMUX -> Glyph.Right
                },
                contentDescription = block.executionTarget.name,
                tint = targetColor,
                modifier = Modifier.padding(top = 2.dp).size(15.dp)
            )
            Text(command, color = NextColors.TextPrimary, style = TerminalText, modifier = Modifier.weight(1f))
        }
        if (visible.isNotEmpty()) {
            Text(
                text = output,
                style = TerminalText,
                color = NextColors.TextOutput,
                fontSize = outputFontSp.sp,
                lineHeight = (outputFontSp + 5).sp,
                modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 4.dp, top = 8.dp, bottom = 2.dp)
            )
            if (longOutput && !matchingOutput) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { expanded = !expanded }
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (expanded) "Show less" else "Show all $lineCount lines",
                        color = NextColors.Accent, fontSize = 12.sp
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(if (expanded) Glyph.Up else Glyph.Down, null, Modifier.size(15.dp), NextColors.Accent)
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = when (block.status) {
                    BlockStatus.RUNNING -> Glyph.Clock
                    BlockStatus.SUCCESS -> Glyph.Check
                    BlockStatus.ERROR -> Glyph.Error
                },
                contentDescription = block.status.name,
                tint = statusColor,
                modifier = Modifier.size(14.dp)
            )
            Spacer(Modifier.width(5.dp))
            val elapsed = block.finishedAtMs?.let { (it - block.startedAtMs).coerceAtLeast(0) }
            Text(
                text = when {
                    block.status == BlockStatus.ERROR -> "exit ${block.exitCode ?: 1}"
                    elapsed == null -> "running"
                    elapsed < 1000 -> "$elapsed ms"
                    else -> "${elapsed / 1000}.${elapsed % 1000 / 100} s"
                },
                color = if (block.status == BlockStatus.SUCCESS) NextColors.TextSecondary else statusColor,
                style = TerminalText,
                fontSize = 11.sp
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = shortCwd,
                color = NextColors.TextMuted,
                style = TerminalText,
                fontSize = 11.sp,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            ActionIcon(onClick = {
                onCopy(block.output.ifBlank { block.command })
                copied = true
            }) {
                Icon(
                    if (copied) Glyph.Check else Glyph.Copy, "Copy", Modifier.size(16.dp),
                    if (copied) NextColors.Success else NextColors.TextSecondary
                )
            }
            if (block.status != BlockStatus.RUNNING) {
                ActionIcon(onClick = onRerun) {
                    Icon(Glyph.Rerun, "Re-run", Modifier.size(17.dp), NextColors.TextSecondary)
                }
            }
        }
    }
}

@Composable
private fun EmptyTerminal(
    displayPath: String,
    onQuickCommand: (String) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        TermuxLogo(43.dp)
        Spacer(Modifier.height(16.dp))
        Text(
            text = displayPath,
            style = TerminalText,
            fontSize = 15.sp,
            color = NextColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(18.dp))
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf("ls -la", "pwd", "uname -a", "pkg update").forEach { command ->
                Text(
                    text = command,
                    color = NextColors.TextSecondary,
                    style = TerminalText,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(NextColors.Surface)
                        .clickable { onQuickCommand(command) }
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun TermuxLogo(size: Dp) {
    // The original 40 x 32 mark is centered in the launcher's 108 x 108 safe area.
    Icon(
        painter = painterResource(R.drawable.ic_foreground),
        contentDescription = "Termux",
        tint = Color.White,
        modifier = Modifier.size(size).graphicsLayer {
            scaleX = 2.6f
            scaleY = 2.6f
        }
    )
}

@Composable
private fun RenameSessionDialog(
    initialName: String,
    placeholder: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var text by remember(initialName) { mutableStateOf(initialName) }
    val focusRequester = remember { FocusRequester() }

    val fieldStyle = TerminalText.copy(
        color = NextColors.TextPrimary,
        fontSize = 14.sp,
        lineHeight = 20.sp
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = NextColors.Surface,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(0.6.dp, NextColors.Border),
            modifier = Modifier
                .widthIn(max = 398.dp)
                .fillMaxWidth(0.9f)
        ) {
            LaunchedEffect(focusRequester) {
                withFrameNanos { }
                focusRequester.requestFocus()
            }
            Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 16.dp)) {
                Text(
                    text = "Rename session",
                    color = NextColors.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Leave blank to use the folder name.",
                    color = NextColors.TextMuted,
                    fontSize = 11.sp
                )
                Spacer(Modifier.height(14.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(NextColors.SurfaceElevated)
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                ) {
                    BasicTextField(
                        value = text,
                        onValueChange = { text = it },
                        singleLine = true,
                        textStyle = fieldStyle,
                        cursorBrush = SolidColor(NextColors.ActionWhite),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { onConfirm(text) }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester),
                        decorationBox = { inner ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (text.isEmpty()) {
                                    Text(
                                        text = placeholder,
                                        style = fieldStyle.copy(color = NextColors.TextMuted),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                inner()
                            }
                        }
                    )
                }

                Spacer(Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = NextColors.TextSecondary, fontSize = 13.sp)
                    }
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        onClick = { onConfirm(text) },
                        color = NextColors.ActionWhite,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = "Save",
                            color = NextColors.ActionOnWhite,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TermuxNextSettingsPopup(
    state: TermuxNextUiState,
    onDismiss: () -> Unit,
    onConnectShizuku: () -> Unit,
    onSelectTarget: (ExecutionTarget) -> Unit,
    onFixPhantomProcess: () -> Unit,
    onToggleSyntax: (Boolean) -> Unit,
    onToggleAutoTui: (Boolean) -> Unit,
    onChangeFontSize: (Int) -> Unit,
    onSetupStorage: () -> Unit,
    onClearSession: () -> Unit,
    onOpenLegacySettings: () -> Unit
) {
    val shizukuReady = state.shizukuStatus == ShizukuStatus.READY
    val rootReady = state.rootStatus == RootStatus.READY
    val shizukuStatusText = when (state.shizukuStatus) {
        ShizukuStatus.READY -> {
            when (val uid = state.shizukuUid) {
                0 -> "Connected · Root (UID 0)"
                null -> "Connected"
                else -> "Connected · ADB (UID $uid)"
            }
        }
        ShizukuStatus.NEED_PERMISSION -> "Running · Tap to grant permission"
        ShizukuStatus.CONNECTING -> "Connecting to Shizuku..."
        ShizukuStatus.UNAVAILABLE -> "Not running · Tap to open Shizuku"
    }
    val rootStatusText = when (state.rootStatus) {
        RootStatus.READY -> "Superuser granted (UID 0)"
        RootStatus.CHECKING -> "Requesting su permission..."
        RootStatus.DENIED -> "Permission denied · Tap to retry"
        RootStatus.UNAVAILABLE -> "su binary not detected"
        RootStatus.UNKNOWN -> "Tap to verify / grant root"
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = NextColors.Surface,
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(0.6.dp, NextColors.Border),
            modifier = Modifier
                .widthIn(max = 404.dp)
                .fillMaxWidth(0.92f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Glyph.Settings,
                        contentDescription = null,
                        tint = NextColors.ActionWhite,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(Modifier.width(9.dp))
                    Text(
                        text = "Settings",
                        color = NextColors.TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    ActionIcon(onClick = onDismiss, size = 34.dp) {
                        Icon(
                            imageVector = Glyph.Close,
                            contentDescription = "Close",
                            tint = NextColors.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                SettingsGroup("Execution")
                PrivilegeRow(
                    icon = Glyph.Bolt, title = "Shizuku", subtitle = shizukuStatusText,
                    accent = NextColors.ShizukuBlue, active = state.executionTarget == ExecutionTarget.SHIZUKU
                ) {
                    if (!shizukuReady) onConnectShizuku()
                    else onSelectTarget(if (state.executionTarget == ExecutionTarget.SHIZUKU)
                        ExecutionTarget.TERMUX else ExecutionTarget.SHIZUKU)
                }
                PrivilegeRow(
                    icon = Glyph.Root, title = "Root", subtitle = rootStatusText,
                    accent = NextColors.RootGlow, active = state.executionTarget == ExecutionTarget.ROOT
                ) {
                    onSelectTarget(if (state.executionTarget == ExecutionTarget.ROOT)
                        ExecutionTarget.TERMUX else ExecutionTarget.ROOT)
                }
                SettingsGroup("Terminal")

                SettingsToggleRow(
                    icon = Glyph.Code,
                    title = "Syntax highlighting",
                    subtitle = "Paths, files, flags and errors",
                    checked = state.syntaxHighlightEnabled,
                    onCheckedChange = onToggleSyntax
                )

                Spacer(Modifier.height(8.dp))

                SettingsToggleRow(
                    icon = Glyph.Terminal,
                    title = "Auto Raw mode",
                    subtitle = "Switch for full-screen apps like vim",
                    checked = state.autoSwitchTuiEnabled,
                    onCheckedChange = onToggleAutoTui
                )

                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Glyph.Type, null, Modifier.size(18.dp), NextColors.TextSecondary)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Output size",
                            color = NextColors.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "${state.outputFontSizeSp}sp monospace",
                            color = NextColors.TextMuted,
                            fontSize = 11.sp
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("S" to 11, "M" to 12, "L" to 14).forEach { (label, spVal) ->
                            val selected = state.outputFontSizeSp == spVal
                            Surface(
                                onClick = { onChangeFontSize(spVal) },
                                color = if (selected) NextColors.ActionWhite else NextColors.SurfaceElevated,
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Text(
                                    text = label,
                                    color = if (selected) NextColors.ActionOnWhite else NextColors.TextSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }

                SettingsGroup("Tools")
                SettingsActionRow(
                    icon = Glyph.Shield,
                    label = "Fix phantom process limit",
                    tint = if (shizukuReady || rootReady) NextColors.ShizukuBlue else NextColors.TextSecondary,
                    onClick = onFixPhantomProcess
                )
                SettingsActionRow(
                    icon = Glyph.Storage,
                    label = "Set up shared storage",
                    onClick = onSetupStorage
                )
                SettingsActionRow(
                    icon = Glyph.Clear,
                    label = "Clear session output",
                    onClick = onClearSession
                )
                SettingsActionRow(
                    icon = Glyph.External,
                    label = "Termux preferences",
                    onClick = onOpenLegacySettings
                )
            }
        }
    }
}

@Composable
private fun SettingsGroup(label: String) {
    Text(
        label, color = NextColors.TextSecondary, fontSize = 12.sp,
        fontWeight = FontWeight.Medium, letterSpacing = 0.3.sp,
        modifier = Modifier.padding(top = 12.dp, bottom = 6.dp)
    )
    HorizontalDivider(color = NextColors.BorderSoft, thickness = 0.5.dp)
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun PrivilegeRow(
    icon: ImageVector, title: String, subtitle: String, accent: Color, active: Boolean, onClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, Modifier.size(18.dp), accent)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = NextColors.TextPrimary, fontWeight = FontWeight.Medium, fontSize = 13.sp)
            Text(subtitle, color = NextColors.TextMuted, fontSize = 12.sp)
        }
        Icon(
            if (active) Glyph.Check else Glyph.Right, if (active) "Active" else null,
            Modifier.size(18.dp), if (active) accent else NextColors.TextMuted
        )
    }
}

@Composable
private fun SettingsToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, Modifier.size(18.dp), NextColors.TextSecondary)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = NextColors.TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = subtitle,
                color = NextColors.TextMuted,
                fontSize = 11.sp
            )
        }
        Spacer(Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = NextColors.ActionOnWhite,
                checkedTrackColor = NextColors.ActionWhite,
                uncheckedThumbColor = NextColors.TextSecondary,
                uncheckedTrackColor = NextColors.SurfaceElevated,
                uncheckedBorderColor = NextColors.Border
            )
        )
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    label: String,
    tint: Color = NextColors.TextSecondary,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(17.dp)
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = label,
            color = NextColors.TextPrimary,
            fontSize = 13.sp,
            modifier = Modifier.weight(1f)
        )
        Icon(
            imageVector = Glyph.Right,
            contentDescription = null,
            tint = NextColors.TextMuted,
            modifier = Modifier.size(16.dp)
        )
    }
}

@Composable
private fun QuickKeyStrip(
    onHistoryPrev: () -> Unit,
    onHistoryNext: () -> Unit,
    onTab: () -> Unit,
    onCtrlC: () -> Unit,
    onClear: () -> Unit,
    onQuickCmd: (String) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Glyph.QuickKeys, "Quick keys", Modifier.size(19.dp), NextColors.TextMuted)
        ActionIcon(onClick = onHistoryPrev) {
            Icon(Glyph.Up, "Previous", Modifier.size(17.dp), NextColors.TextSecondary)
        }
        ActionIcon(onClick = onHistoryNext) {
            Icon(Glyph.Down, "Next", Modifier.size(17.dp), NextColors.TextSecondary)
        }
        QuickKeyChip("Tab", icon = Glyph.Tab, onClick = onTab)
        QuickKeyChip("Ctrl+C", accent = NextColors.Error) { onCtrlC() }
        QuickKeyChip("cd ..") { onQuickCmd("cd ..") }
        QuickKeyChip("ls") { onQuickCmd("ls") }
        QuickKeyChip("Clear", icon = Glyph.Clear) { onClear() }
    }
}

@Composable
private fun QuickKeyChip(
    label: String,
    accent: Color = NextColors.TextSecondary,
    icon: ImageVector? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier.clip(RoundedCornerShape(7.dp))
            .background(NextColors.Surface).clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(15.dp), accent)
            Spacer(Modifier.width(5.dp))
        }
        Text(text = label, color = accent, style = TerminalText, fontSize = 12.sp)
    }
}

@Composable
fun TermuxNextRawTopBar(
    controller: TermuxNextController,
    onOpenNativeDrawer: () -> Unit
) {
    val state by controller.uiState.collectAsStateWithLifecycle()
    if (state.effectiveMode != TermuxUiMode.RAW_TERMINAL) return

    TermuxNextTheme {
        Surface(
            color = NextColors.Surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ActionIcon(onClick = onOpenNativeDrawer, size = 34.dp) {
                    Icon(
                        imageVector = Glyph.Menu,
                        contentDescription = "Sessions",
                        tint = NextColors.TextPrimary,
                        modifier = Modifier.size(19.dp)
                    )
                }

                Spacer(Modifier.width(6.dp))

                Text(
                    text = controller.shortFolderName(state.shellCwd),
                    color = NextColors.TextSecondary,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                if (state.isAltScreenActive && state.autoSwitchTuiEnabled) {
                    Surface(
                        color = Color(0x22FBBF24),
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text(
                            text = "TUI",
                            color = NextColors.Warning,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                } else {
                    Surface(
                        onClick = { controller.setPreferredMode(TermuxUiMode.CHAT) },
                        color = NextColors.ActionWhite,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Glyph.Chat,
                                contentDescription = null,
                                tint = NextColors.ActionOnWhite,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "Chat",
                                color = NextColors.ActionOnWhite,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProjectDirectoryPickerSheet(
    currentCwd: String,
    pinnedPaths: List<String>,
    recentPaths: List<String>,
    privilegedReady: Boolean,
    controller: TermuxNextController,
    onDismiss: () -> Unit,
    onSelectPath: (String) -> Unit,
    onTogglePin: (String) -> Unit,
    onSetupStorage: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var browsePath by remember(currentCwd) { mutableStateOf(currentCwd) }
    var searchQuery by remember { mutableStateOf("") }
    var subdirs by remember(browsePath, privilegedReady) { mutableStateOf<List<File>?>(null) }
    var sdcardReadable by remember { mutableStateOf(true) }

    LaunchedEffect(browsePath, privilegedReady) {
        subdirs = controller.listSubdirectoriesAsync(browsePath)
    }
    LaunchedEffect(Unit) {
        sdcardReadable = controller.isSdcardReadableAsync()
    }

    val filteredDirs = remember(subdirs, searchQuery) {
        val dirs = subdirs.orEmpty().distinctBy { it.absolutePath }
        if (searchQuery.isBlank()) dirs
        else dirs.filter { it.name.contains(searchQuery.trim(), ignoreCase = true) }
    }

    val cleanBrowse = browsePath.trimEnd('/').ifEmpty { "/" }
    val isPinned = pinnedPaths.contains(cleanBrowse)

    val filterStyle = TerminalText.copy(color = NextColors.TextPrimary)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = NextColors.Surface,
        contentColor = NextColors.TextPrimary,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Project directory",
                    color = NextColors.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                ActionIcon(onClick = { onTogglePin(cleanBrowse) }, size = 40.dp) {
                    Icon(
                        imageVector = if (isPinned) Glyph.Star else Glyph.Pin,
                        contentDescription = if (isPinned) "Unpin folder" else "Pin folder",
                        tint = if (isPinned) NextColors.Warning else NextColors.TextSecondary,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(NextColors.SurfaceElevated)
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Glyph.Search,
                    contentDescription = null,
                    tint = NextColors.TextMuted,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(Modifier.width(8.dp))
                BasicTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    singleLine = true,
                    textStyle = filterStyle,
                    cursorBrush = SolidColor(NextColors.ActionWhite),
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = "Filter folders...",
                                    style = filterStyle.copy(color = NextColors.TextMuted)
                                )
                            }
                            inner()
                        }
                    }
                )
                if (searchQuery.isNotEmpty()) {
                    Icon(
                        imageVector = Glyph.Close,
                        contentDescription = "Clear",
                        tint = NextColors.TextSecondary,
                        modifier = Modifier
                            .size(16.dp)
                            .clickable { searchQuery = "" }
                    )
                }
            }

            if (!sdcardReadable) {
                Spacer(Modifier.height(10.dp))
                Surface(
                    onClick = onSetupStorage,
                    color = NextColors.AccentSoft,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Glyph.Storage,
                            contentDescription = null,
                            tint = NextColors.Accent,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Grant /sdcard access (termux-setup-storage)",
                            color = NextColors.Accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                val dataPath = "/sdcard/Android/data"
                val shortcuts = buildList {
                    add(TermuxNextController.HOME_DIR)
                    add("/sdcard")
                    if (privilegedReady) add(dataPath)
                    addAll(pinnedPaths)
                    addAll(recentPaths.filterNot { it in pinnedPaths }.take(4))
                }
                shortcuts.distinctBy { controller.shortFolderName(it) }.forEach { path ->
                    val label = controller.shortFolderName(path)
                    val current = label == controller.shortFolderName(cleanBrowse)
                    val color = when {
                        current -> NextColors.TextPrimary
                        path == dataPath -> NextColors.ShizukuBlue
                        else -> NextColors.TextSecondary
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (current) NextColors.Border else NextColors.SurfaceElevated)
                            .clickable {
                                if (path == dataPath && privilegedReady) {
                                    searchQuery = ""
                                    browsePath = dataPath
                                } else onSelectPath(path)
                            }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            when (label) {
                                "~" -> Glyph.Home
                                "/sdcard" -> Glyph.Storage
                                dataPath -> Glyph.AppData
                                else -> if (path in pinnedPaths) Glyph.Star else Glyph.History
                            },
                            null, Modifier.size(16.dp), color
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (label == dataPath) "Android/data" else label,
                            style = TerminalText, fontSize = 12.sp, color = color,
                            modifier = Modifier.widthIn(max = 190.dp), maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BreadcrumbPathBar(
                    path = cleanBrowse,
                    onJump = {
                        searchQuery = ""
                        browsePath = it
                    },
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Surface(
                    onClick = { onSelectPath(cleanBrowse) },
                    color = NextColors.ActionWhite,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        text = "Use",
                        color = NextColors.ActionOnWhite,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 120.dp, max = 280.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (filteredDirs.isEmpty()) {
                    item {
                        Text(
                            text = when {
                                subdirs == null -> "Loading folders…"
                                searchQuery.isNotBlank() -> "No matching folders"
                                else -> "No subfolders here"
                            },
                            color = NextColors.TextMuted,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(vertical = 18.dp, horizontal = 4.dp)
                        )
                    }
                } else {
                    items(filteredDirs, key = { it.absolutePath }) { folder ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .padding(start = 8.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        searchQuery = ""
                                        browsePath = folder.absolutePath
                                    }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Glyph.Folder,
                                    contentDescription = null,
                                    tint = NextColors.TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = folder.name,
                                    color = NextColors.TextPrimary,
                                    fontSize = 13.sp,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            ActionIcon(
                                onClick = { onSelectPath(folder.absolutePath) },
                                size = 40.dp
                            ) {
                                Icon(
                                    imageVector = Glyph.Check,
                                    contentDescription = "Select folder",
                                    tint = NextColors.ActionWhite,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BreadcrumbPathBar(
    path: String,
    onJump: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val segments = remember(path) { buildBreadcrumbs(path) }
    val scroll = rememberScrollState()
    LaunchedEffect(path) { scroll.scrollTo(scroll.maxValue) }

    Row(
        modifier = modifier.horizontalScroll(scroll),
        verticalAlignment = Alignment.CenterVertically
    ) {
        segments.forEachIndexed { idx, (label, targetPath) ->
            if (idx > 0) {
                Icon(
                    imageVector = Glyph.Right,
                    contentDescription = null,
                    tint = NextColors.TextMuted,
                    modifier = Modifier.size(14.dp)
                )
            }
            Text(
                text = label,
                color = if (idx == segments.lastIndex) NextColors.TextPrimary else NextColors.TextSecondary,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = if (idx == segments.lastIndex) FontWeight.SemiBold else FontWeight.Normal,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { onJump(targetPath) }
                    .padding(horizontal = 5.dp, vertical = 4.dp)
            )
        }
    }
}

private fun buildBreadcrumbs(path: String): List<Pair<String, String>> {
    val home = TermuxNextController.HOME_DIR
    if (path.startsWith("/storage/emulated/0/")) {
        return buildBreadcrumbs("/sdcard/" + path.removePrefix("/storage/emulated/0/"))
    }
    if (path == home) return listOf("~" to home)
    if (path.startsWith("$home/")) {
        val parts = path.removePrefix("$home/").split("/").filter { it.isNotEmpty() }
        val result = mutableListOf("~" to home)
        var acc = home
        for (part in parts) {
            acc = "$acc/$part"
            result.add(part to acc)
        }
        return result
    }
    if (path == "/sdcard" || path == "/storage/emulated/0") return listOf("sdcard" to "/sdcard")
    if (path.startsWith("/sdcard/")) {
        val parts = path.removePrefix("/sdcard/").split("/").filter { it.isNotEmpty() }
        val result = mutableListOf("sdcard" to "/sdcard")
        var acc = "/sdcard"
        for (part in parts) {
            acc = "$acc/$part"
            result.add(part to acc)
        }
        return result
    }
    val parts = path.split("/").filter { it.isNotEmpty() }
    val result = mutableListOf("/" to "/")
    var acc = ""
    for (part in parts) {
        acc = "$acc/$part"
        result.add(part to acc)
    }
    return result
}

@Composable
private fun SessionDrawerContent(
    sessions: List<SessionItemState>,
    onSelect: (String) -> Unit,
    onNewSession: () -> Unit,
    onRename: (SessionItemState) -> Unit,
    onClose: (String) -> Unit,
    onSettings: () -> Unit
) {
    ModalDrawerSheet(
        drawerContainerColor = NextColors.Surface,
        drawerContentColor = NextColors.TextPrimary,
        windowInsets = WindowInsets(0.dp),
        modifier = Modifier.width(292.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Sessions",
                    letterSpacing = (-0.3).sp,
                    color = NextColors.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                ActionIcon(onClick = onSettings, size = 40.dp) {
                    Icon(
                        imageVector = Glyph.Settings,
                        contentDescription = "Settings",
                        tint = NextColors.TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            HorizontalDivider(color = NextColors.BorderSoft, thickness = 0.75.dp)

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(sessions, key = { it.handle }) { item ->
                    val bg = if (item.isActive) NextColors.SurfaceElevated else Color.Transparent
                    Surface(
                        color = bg,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onSelect(item.handle) }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                StatusDot(
                                    color = when {
                                        item.isRunning -> NextColors.Warning
                                        item.isActive -> NextColors.Success
                                        else -> NextColors.TextMuted
                                    },
                                    size = 7.dp
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.title,
                                        color = NextColors.TextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = if (item.isActive) FontWeight.SemiBold else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = item.cwd.replaceFirst(TermuxNextController.HOME_DIR, "~"),
                                        color = NextColors.TextMuted,
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            ActionIcon(
                                onClick = { onRename(item) },
                                size = 44.dp
                            ) {
                                Icon(
                                    imageVector = Glyph.Edit,
                                    contentDescription = "Set Session Name",
                                    tint = NextColors.TextSecondary,
                                    modifier = Modifier.size(17.dp)
                                )
                            }

                            if (sessions.size > 1) {
                                ActionIcon(
                                    onClick = { onClose(item.handle) },
                                    size = 44.dp
                                ) {
                                    Icon(
                                        imageVector = Glyph.Trash,
                                        contentDescription = "Delete Session",
                                        tint = NextColors.Error.copy(alpha = 0.85f),
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Surface(
                onClick = onNewSession,
                color = NextColors.ActionWhite,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp)
            ) {
                Row(
                    modifier = Modifier.padding(vertical = 11.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Glyph.Add,
                        contentDescription = null,
                        tint = NextColors.ActionOnWhite,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "New Session",
                        color = NextColors.ActionOnWhite,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusDot(color: Color, size: Dp = 7.dp) {
    Box(Modifier.size(size).background(color, CircleShape))
}

@Composable
private fun ActionIcon(
    onClick: () -> Unit,
    size: Dp = 38.dp,
    content: @Composable () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.95f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "iconBounce"
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = ripple(bounded = true, color = NextColors.ActionWhite.copy(alpha = 0.16f)),
                onClick = onClick
            )
    ) {
        content()
    }
}

private fun copyToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    runCatching { cm.setPrimaryClip(ClipData.newPlainText("Termux-next", text)) }
}
