package id.vern.antigravity.ui.components

import id.vern.antigravity.ui.theme.SemanticColors

import android.content.Context
import android.os.Environment
import id.vern.antigravity.util.FileResolver
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Difference
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Upload
import id.vern.antigravity.ui.theme.AntigravityAmber
import id.vern.antigravity.viewmodel.GitStatusDelegate
import id.vern.antigravity.viewmodel.ParsedDiffLine
import kotlinx.coroutines.launch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.vern.antigravity.R
import id.vern.antigravity.data.ChangedFileItem
import id.vern.antigravity.data.OpenTab
import id.vern.antigravity.data.ArtifactFileItem
import id.vern.antigravity.ui.theme.AntigravityBlue
import id.vern.antigravity.ui.theme.AntigravityGreen
import id.vern.antigravity.ui.theme.AntigravityRed
import id.vern.antigravity.service.TerminalSessionManager
import id.vern.antigravity.service.TerminalLine
import id.vern.antigravity.util.ExternalFileOpener
import id.vern.antigravity.viewmodel.AntigravityViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File

data class UploadedMediaItem(
    val name: String,
    val path: String
)

data class InstalledSkillItem(
    val name: String,
    val path: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgentDetailsBottomSheet(
    viewModel: AntigravityViewModel,
    initialTab: Int = 0,
    initialFileToOpen: String? = null,
    onInitialFileConsumed: () -> Unit = {},
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val blockSheetScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset = Offset.Zero

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset = available

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity = available
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        dragHandle = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .width(36.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f))
                )
            }
        },
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        AgentDetailsPanelContent(
            viewModel = viewModel,
            selectedTab = selectedTab,
            onSelectTab = { selectedTab = it },
            initialFileToOpen = initialFileToOpen,
            onInitialFileConsumed = onInitialFileConsumed,
            isDockedPanel = false,
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .nestedScroll(blockSheetScrollConnection)
        )
    }
}

@Composable
fun AgentDetailsPanelContent(
    viewModel: AntigravityViewModel,
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    initialFileToOpen: String? = null,
    onInitialFileConsumed: () -> Unit = {},
    isDockedPanel: Boolean = false,
    modifier: Modifier = Modifier
) {
    val openEditorTabs by viewModel.openEditorTabs.collectAsStateWithLifecycle()
    val activeEditorTabId by viewModel.activeEditorTabId.collectAsStateWithLifecycle()
    val activeEditorTab = openEditorTabs.find { it.id == activeEditorTabId }
    val workspacePath by viewModel.workspacePath.collectAsStateWithLifecycle()
    val projectList by viewModel.projectList.collectAsStateWithLifecycle()
    val runningTasks by viewModel.runningTasks.collectAsStateWithLifecycle()
    val runningSubagents by viewModel.runningSubagents.collectAsStateWithLifecycle()
    val daemonTasks by viewModel.daemonTasks.collectAsStateWithLifecycle()
    val knowledgeWorkLayout by viewModel.knowledgeWorkLayout.collectAsStateWithLifecycle()
    val swarmMembers by viewModel.swarmMembers.collectAsStateWithLifecycle()
    val swarmMessages by viewModel.swarmMessages.collectAsStateWithLifecycle()
    val artifactComments by viewModel.artifactComments.collectAsStateWithLifecycle()
    val gitCurrentBranch by viewModel.gitCurrentBranch.collectAsStateWithLifecycle()
    val gitBranches by viewModel.gitBranches.collectAsStateWithLifecycle()
    val gitWorktrees by viewModel.gitWorktrees.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var showCreateTaskDialog by remember { mutableStateOf(false) }
    var showGitBranchDialog by remember { mutableStateOf(false) }
    var showGitCommitDialog by remember { mutableStateOf(false) }
    var expandedSwarm by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        viewModel.loadDaemonTasks(context)
        viewModel.refreshConversationArtifacts(context)
        viewModel.refreshSwarmState(context)
        viewModel.refreshGitBranches(context, workspacePath)
    }

    LaunchedEffect(selectedTab) {
        if (selectedTab == 2) {
            if (viewModel.isExecuting.value || viewModel.isAnyConversationExecuting()) {
                TerminalSessionManager.ensureAgyLiveSession(autoSwitch = true)
            } else {
                TerminalSessionManager.ensureBionicSession(autoSwitch = true)
            }
        }
    }

    LaunchedEffect(initialFileToOpen) {
        if (!initialFileToOpen.isNullOrBlank()) {
            val fileToLoad = FileResolver.resolveTargetFile(
                pathOrName = initialFileToOpen,
                workspacePath = workspacePath,
                projectList = projectList,
                context = context
            )
            if (fileToLoad != null) {
                if (ExternalFileOpener.isExternalBinaryFile(fileToLoad)) {
                    ExternalFileOpener.openContainingFolder(context, fileToLoad)
                } else {
                    viewModel.openFileInEditor(fileToLoad)
                    onSelectTab(3)
                }
            }
            onInitialFileConsumed()
        }
    }

    val filesChanged by viewModel.gitChangedFiles.collectAsStateWithLifecycle()
    var uploadsList by remember { mutableStateOf<List<UploadedMediaItem>>(emptyList()) }
    var skillsList by remember { mutableStateOf<List<InstalledSkillItem>>(emptyList()) }
    val artifactsList by viewModel.conversationArtifacts.collectAsStateWithLifecycle()

    var expandedFiles by remember { mutableStateOf(true) }
    var expandedUploads by remember { mutableStateOf(true) }
    var expandedSkills by remember { mutableStateOf(true) }
    var expandedArtifacts by remember { mutableStateOf(false) }
    var expandedSubagents by remember { mutableStateOf(false) }
    var expandedTasks by remember { mutableStateOf(false) }

    var showAllUploadsDialog by remember { mutableStateOf(false) }

    var isReviewSearching by remember { mutableStateOf(false) }
    var reviewSearchQuery by remember { mutableStateOf("") }
    var showReviewFilterMenu by remember { mutableStateOf(false) }
    var reviewFilterType by remember { mutableStateOf("all") }
    var showReviewMoreMenu by remember { mutableStateOf(false) }
    var expandAllDiffs by remember { mutableStateOf(false) }
    val fileDiffCache by viewModel.gitDiffCache.collectAsStateWithLifecycle()
    val loadingDiffs by viewModel.gitLoadingDiffs.collectAsStateWithLifecycle()

    var showTerminalSessionsMenu by remember { mutableStateOf(false) }
    var showTerminalMoreMenu by remember { mutableStateOf(false) }
    var showWorkspacePickerMenu by remember { mutableStateOf(false) }

    val chatMessages by viewModel.chatMessages.collectAsStateWithLifecycle()
    val attachedFiles by viewModel.attachedFiles.collectAsStateWithLifecycle()
    val installedSkills by viewModel.installedSkills.collectAsStateWithLifecycle()

    val reloadWorkspaceData: () -> Unit = {
        scope.launch(Dispatchers.IO) {
            viewModel.fetchGitChangedFiles(context, workspacePath)

            val currentUploads = mutableListOf<UploadedMediaItem>()
            val msgAttachments = chatMessages.flatMap { it.attachments }
            val combined = (msgAttachments + attachedFiles).distinctBy { it.uri.toString() }
            for (att in combined) {
                currentUploads.add(UploadedMediaItem(att.name, att.uri.toString()))
            }
            uploadsList = currentUploads

            val currentSkills = viewModel.getInstalledSkills(context).map {
                InstalledSkillItem(it.name, it.path ?: "builtin")
            }
            skillsList = currentSkills

            viewModel.refreshConversationArtifacts(context)
            viewModel.refreshSwarmState(context)
            viewModel.refreshGitBranches(context, workspacePath)
        }
    }

    LaunchedEffect(workspacePath, chatMessages, attachedFiles, installedSkills) {
        reloadWorkspaceData()
    }

    BackHandler(enabled = activeEditorTab != null && selectedTab == 3) {
        if (activeEditorTab != null) {
            viewModel.closeEditorTab(activeEditorTab.id)
        }
    }

    LaunchedEffect(knowledgeWorkLayout, selectedTab) {
        if (knowledgeWorkLayout && selectedTab != 0) {
            onSelectTab(0)
        }
    }

    val isCompactHeight = isDockedPanel && LocalConfiguration.current.screenHeightDp < 430
    val dockedHeaderHeight = if (isCompactHeight) 42.dp else 48.dp

    val activeTabTitle = when (selectedTab) {
        0 -> stringResource(R.string.agent_tab_overview)
        1 -> stringResource(R.string.agent_tab_review)
        2 -> stringResource(R.string.agent_tab_terminals)
        else -> activeEditorTab?.title ?: stringResource(R.string.agent_tab_files)
    }

    Column(modifier = modifier) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val isNarrowPanel = isDockedPanel && maxWidth < 260.dp
            val pillBtnSize = when {
                isNarrowPanel -> 28.dp
                isDockedPanel && isCompactHeight -> 30.dp
                else -> 32.dp
            }
            val pillGap = if (isNarrowPanel) 2.dp else 3.dp
            val pillBarHeight = pillBtnSize + 6.dp

            Row(
                modifier = if (isDockedPanel) {
                    Modifier
                        .fillMaxWidth()
                        .height(dockedHeaderHeight)
                        .padding(horizontal = if (isNarrowPanel) 8.dp else 12.dp)
                } else {
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.height(pillBarHeight)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(3.dp)
                    ) {
                        TabPillButton(
                            selected = selectedTab == 0,
                            icon = Icons.AutoMirrored.Filled.Article,
                            contentDescription = stringResource(R.string.agent_tab_overview),
                            buttonSize = pillBtnSize,
                            onClick = { onSelectTab(0) }
                        )
                        if (!knowledgeWorkLayout) {
                            Spacer(modifier = Modifier.width(pillGap))
                            TabPillButton(
                                selected = selectedTab == 1,
                                icon = Icons.Default.Difference,
                                contentDescription = stringResource(R.string.agent_tab_review),
                                buttonSize = pillBtnSize,
                                onClick = { onSelectTab(1) }
                            )
                            Spacer(modifier = Modifier.width(pillGap))
                            TabPillButton(
                                selected = selectedTab == 2,
                                icon = Icons.Default.Terminal,
                                contentDescription = stringResource(R.string.agent_tab_terminals),
                                buttonSize = pillBtnSize,
                                onClick = { onSelectTab(2) }
                            )
                            Spacer(modifier = Modifier.width(pillGap))
                            TabPillButton(
                                selected = selectedTab == 3,
                                icon = Icons.Default.Folder,
                                contentDescription = stringResource(R.string.agent_tab_files),
                                buttonSize = pillBtnSize,
                                onClick = { onSelectTab(3) }
                            )
                        }
                    }
                }

                if (isDockedPanel) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = activeTabTitle,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
            }
        }

        if (isDockedPanel) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.18f))
        } else {
            Spacer(modifier = Modifier.height(4.dp))
        }

        AnimatedContent(
            targetState = selectedTab,
            transitionSpec = {
                fadeIn(animationSpec = tween(250)) togetherWith fadeOut(animationSpec = tween(200))
            },
            label = "AgentDetailsTabTransition",
            modifier = Modifier.fillMaxSize()
        ) { targetTab ->
            when (targetTab) {
                0 -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = 16.dp)
                    ) {
                        item {
                            val totalChars = chatMessages.sumOf { it.content.length + (it.thinking?.length ?: 0) }
                            val estTokens = (totalChars / 4).coerceAtLeast(0)
                            val contextLimit = 1_000_000
                            val pct = (estTokens.toFloat() / contextLimit.toFloat()).coerceIn(0f, 1f)
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Row(
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("Context Window", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                                        Text("~${estTokens / 1000}k / 1M tokens", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Spacer(modifier = Modifier.height(5.dp))
                                    LinearProgressIndicator(
                                        progress = { pct },
                                        color = if (pct > 0.8f) AntigravityRed else AntigravityBlue,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(4.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                    )
                                }
                            }
                        }

                        if (swarmMembers.isNotEmpty() || swarmMessages.isNotEmpty()) {
                            item {
                                AccordionHeader(
                                    title = "Swarm Board",
                                    count = swarmMembers.size,
                                    isExpanded = expandedSwarm,
                                    onToggle = { expandedSwarm = !expandedSwarm }
                                )
                            }
                            if (expandedSwarm) {
                                items(swarmMembers) { member ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 24.dp, vertical = 5.dp)
                                    ) {
                                        Surface(
                                            shape = CircleShape,
                                            color = if (member.status.equals("working", true)) AntigravityGreen else AntigravityBlue,
                                            modifier = Modifier.size(8.dp)
                                        ) {}
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(member.name, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                        if (member.model.isNotBlank()) {
                                            Text(member.model, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Spacer(modifier = Modifier.width(6.dp))
                                        }
                                        Text(member.status, style = MaterialTheme.typography.labelSmall, color = AntigravityBlue)
                                    }
                                }
                                if (swarmMessages.isNotEmpty()) {
                                    items(swarmMessages) { msg ->
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 24.dp, vertical = 3.dp)
                                        ) {
                                            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Text(
                                                        text = msg.sender,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        color = AntigravityBlue
                                                    )
                                                    if (msg.timestamp.isNotBlank()) {
                                                        Spacer(modifier = Modifier.width(6.dp))
                                                        Text(
                                                            text = msg.timestamp,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                                Text(
                                                    text = msg.text,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    maxLines = 4,
                                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            AccordionHeader(
                                title = stringResource(R.string.agent_details_subagents),
                                count = runningSubagents.size,
                                isExpanded = expandedSubagents,
                                onToggle = { expandedSubagents = !expandedSubagents }
                            )
                        }
                        if (expandedSubagents) {
                            if (runningSubagents.isEmpty()) {
                                item {
                                    Text(
                                        text = stringResource(R.string.agent_details_no_subagents),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp)
                                    )
                                }
                            } else {
                                items(runningSubagents) { sub ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable {
                                                viewModel.openSubagentAsActiveConversation(context, sub)
                                            }
                                            .padding(horizontal = 20.dp, vertical = 8.dp)
                                    ) {
                                        if (sub.isRunning) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(13.dp),
                                                strokeWidth = 2.dp,
                                                color = AntigravityBlue
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Default.CheckCircle,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                                tint = AntigravityGreen
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = sub.role.ifEmpty { sub.typeName.ifEmpty { stringResource(R.string.subagent_default_title) } },
                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = if (sub.isRunning) stringResource(R.string.subagent_chat_running) else stringResource(R.string.subagent_chat_completed),
                                                fontSize = 10.5.sp,
                                                color = if (sub.isRunning) AntigravityBlue else AntigravityGreen
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (runningTasks.isNotEmpty()) {
                            item {
                                AccordionHeader(
                                    title = stringResource(R.string.chat_tasks_running, runningTasks.size),
                                    count = runningTasks.size,
                                    isExpanded = expandedTasks,
                                    onToggle = { expandedTasks = !expandedTasks }
                                )
                            }
                            if (expandedTasks) {
                                items(runningTasks) { task ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable {
                                                onSelectTab(2)
                                            }
                                            .padding(horizontal = 20.dp, vertical = 8.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(13.dp),
                                            strokeWidth = 2.dp,
                                            color = AntigravityBlue
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Icon(
                                            imageVector = Icons.Default.Terminal,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                            tint = AntigravityBlue
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = task.command,
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = stringResource(R.string.agent_subagent_task_subtext, task.id),
                                                fontSize = 10.5.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            AccordionHeader(
                                title = stringResource(R.string.agent_details_files_changed),
                                count = filesChanged.size,
                                isExpanded = expandedFiles,
                                onToggle = { expandedFiles = !expandedFiles }
                            )
                        }
                        if (expandedFiles) {
                            if (filesChanged.isEmpty()) {
                                item {
                                    Text(
                                        text = stringResource(R.string.agent_details_no_files_changed),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp)
                                    )
                                }
                            } else {
                                items(filesChanged.take(8)) { file ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable {
                                                val ws = workspacePath
                                                val relFilePath = if (file.relativePath.isNotBlank()) "${file.relativePath}/${file.name}" else file.name
                                                val target = if (!ws.isNullOrBlank()) File(ws, relFilePath) else File(relFilePath)
                                                if (target.exists() && target.isFile) {
                                                    if (ExternalFileOpener.isExternalBinaryFile(target)) {
                                                        ExternalFileOpener.openContainingFolder(context, target)
                                                    } else {
                                                        viewModel.openFileInEditor(target)
                                                        onSelectTab(3)
                                                    }
                                                } else {
                                                    onSelectTab(1)
                                                }
                                            }
                                            .padding(horizontal = 20.dp, vertical = 6.dp)
                                    ) {
                                        FileBadgeIcon(fileName = file.name)
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = file.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = file.relativePath,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                if (filesChanged.size > 8) {
                                    item {
                                        TextButton(
                                            onClick = { onSelectTab(1) },
                                            modifier = Modifier.padding(start = 16.dp)
                                        ) {
                                            Text(
                                                text = stringResource(R.string.agent_details_see_all, filesChanged.size),
                                                fontSize = 13.sp,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            AccordionHeader(
                                title = stringResource(R.string.agent_details_artifacts),
                                count = artifactsList.size,
                                isExpanded = expandedArtifacts,
                                onToggle = { expandedArtifacts = !expandedArtifacts }
                            )
                        }
                        if (expandedArtifacts) {
                            if (artifactsList.isEmpty()) {
                                item {
                                    Text(
                                        text = stringResource(R.string.agent_details_no_artifacts),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp)
                                    )
                                }
                            } else {
                                items(artifactsList) { art ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable {
                                                val target = File(art.filePath)
                                                if (target.exists() && target.isFile) {
                                                    if (ExternalFileOpener.isExternalBinaryFile(target)) {
                                                        ExternalFileOpener.openContainingFolder(context, target)
                                                    } else {
                                                        viewModel.openFileInEditor(target)
                                                        onSelectTab(3)
                                                    }
                                                }
                                            }
                                            .padding(horizontal = 20.dp, vertical = 6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Description,
                                            contentDescription = null,
                                            tint = AntigravityBlue,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = art.name,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = "${art.byteSize / 1024} KB • ${art.filePath}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            AccordionHeader(
                                title = stringResource(R.string.agent_details_uploads),
                                count = uploadsList.size,
                                isExpanded = expandedUploads,
                                onToggle = { expandedUploads = !expandedUploads }
                            )
                        }
                        if (expandedUploads) {
                            if (uploadsList.isEmpty()) {
                                item {
                                    Text(
                                        text = stringResource(R.string.agent_details_no_uploads),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp)
                                    )
                                }
                            } else {
                                items(uploadsList.take(6)) { upload ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 20.dp, vertical = 6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Image,
                                            contentDescription = null,
                                            tint = SemanticColors.TextSlateDark,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = upload.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                if (uploadsList.size > 6) {
                                    item {
                                        TextButton(
                                            onClick = { showAllUploadsDialog = true },
                                            modifier = Modifier.padding(start = 16.dp)
                                        ) {
                                            Text(
                                                text = stringResource(R.string.agent_details_see_all, uploadsList.size),
                                                fontSize = 13.sp,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        val isTerminalRunning = TerminalSessionManager.isRunning.value
                        val totalTasksCount = runningTasks.size + daemonTasks.size + (if (isTerminalRunning) 1 else 0)
                        item {
                            AccordionHeader(
                                title = stringResource(R.string.agent_details_background_tasks),
                                count = totalTasksCount,
                                isExpanded = expandedTasks,
                                onToggle = { expandedTasks = !expandedTasks }
                            )
                        }
                        if (expandedTasks) {
                            item {
                                Row(
                                    horizontalArrangement = Arrangement.End,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 20.dp, vertical = 4.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { showCreateTaskDialog = true },
                                        shape = RoundedCornerShape(8.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier.height(30.dp)
                                    ) {
                                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Schedule Task", fontSize = 11.5.sp)
                                    }
                                }
                            }
                            if (totalTasksCount == 0) {
                                item {
                                    Text(
                                        text = stringResource(R.string.agent_details_no_tasks),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp)
                                    )
                                }
                            } else {
                                if (isTerminalRunning) {
                                    item {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 24.dp, vertical = 8.dp)
                                        ) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp,
                                                color = AntigravityGreen
                                            )
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Text(
                                                text = stringResource(R.string.agent_details_active_task),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                                items(runningTasks) { task ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 24.dp, vertical = 6.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(14.dp),
                                            strokeWidth = 1.8.dp,
                                            color = AntigravityBlue
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = task.name,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            if (task.command.isNotBlank()) {
                                                Text(
                                                    text = task.command,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    fontFamily = FontFamily.Monospace,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                                items(daemonTasks) { dtask ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 24.dp, vertical = 6.dp)
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(4.dp),
                                            color = if (dtask.enabled) AntigravityGreen else MaterialTheme.colorScheme.outlineVariant,
                                            modifier = Modifier.size(8.dp)
                                        ) {}
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    text = dtask.name,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.Medium,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                val schedText = if (dtask.triggerType == "cron" && dtask.cron.isNotBlank()) {
                                                    stringResource(R.string.daemon_task_cron, dtask.cron)
                                                } else if (dtask.intervalSec > 0) {
                                                    stringResource(R.string.daemon_task_interval, dtask.intervalSec)
                                                } else {
                                                    dtask.triggerType
                                                }
                                                Surface(
                                                    shape = RoundedCornerShape(4.dp),
                                                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                                                ) {
                                                    Text(
                                                        text = schedText,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                    )
                                                }
                                            }
                                            if (dtask.command.isNotBlank()) {
                                                Text(
                                                    text = dtask.command,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    fontFamily = FontFamily.Monospace,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        Text(
                                            text = if (dtask.enabled) stringResource(R.string.daemon_task_status_active) else stringResource(R.string.daemon_task_status_disabled),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (dtask.enabled) AntigravityGreen else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        IconButton(
                                            onClick = { viewModel.runScheduledTaskAction(context, "run-now", dtask.id) },
                                            modifier = Modifier.size(26.dp)
                                        ) {
                                            Icon(Icons.Default.PlayArrow, contentDescription = "Run now", modifier = Modifier.size(15.dp), tint = AntigravityBlue)
                                        }
                                        IconButton(
                                            onClick = {
                                                viewModel.runScheduledTaskAction(
                                                    context,
                                                    if (dtask.enabled) "pause" else "resume",
                                                    dtask.id
                                                )
                                            },
                                            modifier = Modifier.size(26.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (dtask.enabled) Icons.Default.Pause else Icons.Default.PlayArrow,
                                                contentDescription = if (dtask.enabled) "Pause" else "Resume",
                                                modifier = Modifier.size(15.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = { viewModel.runScheduledTaskAction(context, "remove", dtask.id) },
                                            modifier = Modifier.size(26.dp)
                                        ) {
                                            Icon(Icons.Default.Delete, contentDescription = "Delete", modifier = Modifier.size(15.dp), tint = AntigravityRed)
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            AccordionHeader(
                                title = stringResource(R.string.agent_details_terminals),
                                count = TerminalSessionManager.sessionNames.size,
                                isExpanded = false,
                                onToggle = {
                                    onSelectTab(2)
                                }
                            )
                        }

                        item {
                            AccordionHeader(
                                title = stringResource(R.string.agent_details_skills_used),
                                count = skillsList.size,
                                isExpanded = expandedSkills,
                                onToggle = { expandedSkills = !expandedSkills }
                            )
                        }
                        if (expandedSkills) {
                            if (skillsList.isEmpty()) {
                                item {
                                    Text(
                                        text = stringResource(R.string.agent_details_no_skills),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp)
                                    )
                                }
                            } else {
                                items(skillsList) { skill ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 20.dp, vertical = 6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Description,
                                            contentDescription = null,
                                            tint = SemanticColors.TextSlateDark,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = skill.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = skill.path,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    val filteredFiles = remember(filesChanged, reviewSearchQuery, reviewFilterType) {
                        filesChanged.filter { file ->
                            val matchSearch = reviewSearchQuery.isBlank() ||
                                file.name.contains(reviewSearchQuery, ignoreCase = true) ||
                                file.relativePath.contains(reviewSearchQuery, ignoreCase = true)
                            val matchFilter = when (reviewFilterType) {
                                "kotlin" -> file.name.endsWith(".kt") || file.name.endsWith(".kts")
                                "config" -> file.name.endsWith(".json") || file.name.endsWith(".xml") || file.name.endsWith(".gradle")
                                "markdown" -> file.name.endsWith(".md")
                                else -> true
                            }
                            matchSearch && matchFilter
                        }
                    }

                    val filterOptions = listOf(
                        "all" to R.string.agent_review_filter_all,
                        "kotlin" to R.string.agent_review_filter_kotlin,
                        "config" to R.string.agent_review_filter_config,
                        "markdown" to R.string.agent_review_filter_markdown
                    )

                    val totalDiffComments = remember(artifactComments) { artifactComments.values.sumOf { it.size } }
                    var fileToDiscard by remember { mutableStateOf<ChangedFileItem?>(null) }
                    var diffCommentTarget by remember { mutableStateOf<Pair<String, ParsedDiffLine>?>(null) }
                    var diffCommentText by remember { mutableStateOf("") }

                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = if (isDockedPanel) 12.dp else 16.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.agent_review_header_count, filteredFiles.size, filesChanged.size),
                                style = if (isDockedPanel) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { isReviewSearching = !isReviewSearching },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Search,
                                        contentDescription = stringResource(R.string.chat_search),
                                        tint = if (isReviewSearching) AntigravityBlue else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }

                                Box {
                                    IconButton(
                                        onClick = { showReviewFilterMenu = true },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Filled.List,
                                            contentDescription = stringResource(R.string.common_filter),
                                            tint = if (reviewFilterType != "all") AntigravityBlue else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = showReviewFilterMenu,
                                        onDismissRequest = { showReviewFilterMenu = false },
                                        shape = RoundedCornerShape(16.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                                    ) {
                                        filterOptions.forEach { (key, labelRes) ->
                                            DropdownMenuItem(
                                                text = { Text(stringResource(labelRes), fontSize = 13.sp) },
                                                onClick = {
                                                    reviewFilterType = key
                                                    showReviewFilterMenu = false
                                                }
                                            )
                                        }
                                    }
                                }

                                Box {
                                    IconButton(
                                        onClick = { showReviewMoreMenu = true },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.MoreVert,
                                            contentDescription = stringResource(R.string.common_more),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = showReviewMoreMenu,
                                        onDismissRequest = { showReviewMoreMenu = false },
                                        shape = RoundedCornerShape(16.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.git_refresh_status), fontSize = 13.sp) },
                                            leadingIcon = { Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                            onClick = {
                                                viewModel.clearGitDiffCache()
                                                reloadWorkspaceData()
                                                showReviewMoreMenu = false
                                                Toast.makeText(context, context.getString(R.string.agent_review_diff_refreshed), Toast.LENGTH_SHORT).show()
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    stringResource(
                                                        if (expandAllDiffs) R.string.agent_review_collapse_all else R.string.agent_review_expand_all
                                                    ),
                                                    fontSize = 13.sp
                                                )
                                            },
                                            onClick = {
                                                expandAllDiffs = !expandAllDiffs
                                                showReviewMoreMenu = false
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = if (isDockedPanel) 12.dp else 16.dp, vertical = 4.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { showGitBranchDialog = true }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.CallSplit, contentDescription = null, modifier = Modifier.size(13.dp), tint = AntigravityBlue)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = gitCurrentBranch.ifBlank { "Branches" },
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = { showGitCommitDialog = true },
                                enabled = filesChanged.isNotEmpty(),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier.height(28.dp)
                            ) {
                                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(13.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Commit", fontSize = 11.sp)
                            }
                            OutlinedButton(
                                onClick = {
                                    viewModel.runGitBranchAction(context, "git pull") { _, msg ->
                                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                    }
                                },
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier.height(28.dp)
                            ) {
                                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(13.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Pull", fontSize = 11.sp)
                            }
                            OutlinedButton(
                                onClick = {
                                    viewModel.runGitBranchAction(context, "git push") { _, msg ->
                                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                    }
                                },
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier.height(28.dp)
                            ) {
                                Icon(Icons.Default.Upload, contentDescription = null, modifier = Modifier.size(13.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Push", fontSize = 11.sp)
                            }
                            if (totalDiffComments > 0) {
                                Button(
                                    onClick = { viewModel.submitAllDiffReviews(context) },
                                    shape = RoundedCornerShape(8.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = AntigravityGreen),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                    modifier = Modifier.height(28.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(12.dp), tint = Color.White)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Review ($totalDiffComments)", fontSize = 11.sp, color = Color.White)
                                }
                            }
                        }

                        AnimatedVisibility(
                            visible = isReviewSearching,
                            enter = expandVertically(animationSpec = tween(180)) + fadeIn(tween(150)),
                            exit = shrinkVertically(animationSpec = tween(150)) + fadeOut(tween(120))
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Icon(Icons.Default.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    BasicTextField(
                                        value = reviewSearchQuery,
                                        onValueChange = { reviewSearchQuery = it },
                                        modifier = Modifier.weight(1f),
                                        textStyle = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurface),
                                        singleLine = true
                                    )
                                    if (reviewSearchQuery.isNotEmpty()) {
                                        IconButton(onClick = { reviewSearchQuery = "" }, modifier = Modifier.size(20.dp)) {
                                            Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.chat_clear), modifier = Modifier.size(14.dp))
                                        }
                                    }
                                }
                            }
                        }

                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(bottom = 16.dp)
                        ) {
                            if (filteredFiles.isEmpty()) {
                                item {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 40.dp, start = 20.dp, end = 20.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = stringResource(
                                                if (reviewSearchQuery.isNotEmpty()) R.string.agent_review_empty_search else R.string.agent_review_empty
                                            ),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            } else {
                                items(filteredFiles) { file ->
                                    val fullRelPath = file.fullRelativePath
                                    val fileComments = artifactComments[fullRelPath].orEmpty()
                                    var itemExpanded by remember(expandAllDiffs) { mutableStateOf(expandAllDiffs) }

                                    LaunchedEffect(itemExpanded) {
                                        if (itemExpanded && !fileDiffCache.containsKey(fullRelPath)) {
                                            viewModel.fetchGitDiff(context, workspacePath, fullRelPath)
                                        }
                                    }

                                    Card(
                                        shape = RoundedCornerShape(8.dp),
                                        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 2.dp)
                                    ) {
                                        Column {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .clickable { itemExpanded = !itemExpanded }
                                                    .padding(vertical = 8.dp)
                                            ) {
                                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                                    FileBadgeIcon(fileName = file.name)
                                                    Spacer(modifier = Modifier.width(8.dp))
                                                    Surface(
                                                        shape = RoundedCornerShape(4.dp),
                                                        color = if (file.isStaged) AntigravityGreen.copy(alpha = 0.2f) else AntigravityAmber.copy(alpha = 0.2f)
                                                    ) {
                                                        Text(
                                                            text = file.statusBadge,
                                                            fontSize = 10.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            fontFamily = FontFamily.Monospace,
                                                            color = if (file.isStaged) AntigravityGreen else AntigravityAmber,
                                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                        )
                                                    }
                                                    Spacer(modifier = Modifier.width(8.dp))
                                                    Text(
                                                        text = file.name,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text(
                                                        text = file.relativePath,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    if (file.isStaged) {
                                                        IconButton(
                                                            onClick = {
                                                                viewModel.unstageGitFile(context, file) { _, msg ->
                                                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                                                }
                                                            },
                                                            modifier = Modifier.size(28.dp)
                                                        ) {
                                                            Icon(Icons.Default.Remove, contentDescription = "Unstage file", tint = AntigravityAmber, modifier = Modifier.size(16.dp))
                                                        }
                                                    }
                                                    if (file.hasUnstagedChanges || !file.isStaged) {
                                                        IconButton(
                                                            onClick = {
                                                                viewModel.stageGitFile(context, file) { _, msg ->
                                                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                                                }
                                                            },
                                                            modifier = Modifier.size(28.dp)
                                                        ) {
                                                            Icon(Icons.Default.Add, contentDescription = "Stage file", tint = AntigravityGreen, modifier = Modifier.size(16.dp))
                                                        }
                                                    }
                                                    IconButton(
                                                        onClick = { fileToDiscard = file },
                                                        modifier = Modifier.size(28.dp)
                                                    ) {
                                                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Discard changes", tint = AntigravityRed, modifier = Modifier.size(15.dp))
                                                    }
                                                    Icon(
                                                        imageVector = if (itemExpanded) Icons.Default.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                            }

                                            AnimatedVisibility(visible = itemExpanded) {
                                                Surface(
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(start = 18.dp, bottom = 8.dp, top = 2.dp)
                                                ) {
                                                    if (loadingDiffs.contains(fullRelPath)) {
                                                        Box(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .padding(14.dp),
                                                            contentAlignment = Alignment.Center
                                                        ) {
                                                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                                        }
                                                    } else {
                                                        val content = fileDiffCache[fullRelPath] ?: ""
                                                        val parsedLines = remember(content) {
                                                            GitStatusDelegate.parseUnifiedDiffLineNumbers(content).take(80)
                                                        }
                                                        Column(modifier = Modifier.padding(10.dp)) {
                                                            Text(
                                                                text = "Tap any diff line to add a review comment",
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                                                modifier = Modifier.padding(bottom = 4.dp)
                                                            )
                                                            parsedLines.forEach { dLine ->
                                                                val color = when {
                                                                    dLine.isAdded -> AntigravityGreen
                                                                    dLine.isRemoved -> AntigravityRed
                                                                    dLine.isHunkHeader -> AntigravityBlue
                                                                    else -> SemanticColors.TextSubtle
                                                                }
                                                                Row(
                                                                    verticalAlignment = Alignment.CenterVertically,
                                                                    modifier = Modifier
                                                                        .fillMaxWidth()
                                                                        .clip(RoundedCornerShape(3.dp))
                                                                        .clickable(enabled = !dLine.isHunkHeader) {
                                                                            diffCommentTarget = Pair(fullRelPath, dLine)
                                                                            diffCommentText = ""
                                                                        }
                                                                        .padding(vertical = 1.dp)
                                                                ) {
                                                                    Text(
                                                                        text = dLine.newLineNumber?.toString()?.padStart(3) ?: "   ",
                                                                        fontFamily = FontFamily.Monospace,
                                                                        fontSize = 10.sp,
                                                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                                                        modifier = Modifier.width(26.dp)
                                                                    )
                                                                    Text(
                                                                        text = dLine.text,
                                                                        fontFamily = FontFamily.Monospace,
                                                                        fontSize = 11.sp,
                                                                        color = color,
                                                                        lineHeight = 15.sp
                                                                    )
                                                                }
                                                                val lineComments = if (dLine.newLineNumber != null) {
                                                                    fileComments.filter { it.lineNumber == dLine.newLineNumber }
                                                                } else emptyList()
                                                                lineComments.forEach { c ->
                                                                    Surface(
                                                                        shape = RoundedCornerShape(6.dp),
                                                                        color = AntigravityBlue.copy(alpha = 0.14f),
                                                                        modifier = Modifier
                                                                            .fillMaxWidth()
                                                                            .padding(start = 26.dp, top = 2.dp, bottom = 3.dp)
                                                                    ) {
                                                                        Row(
                                                                            verticalAlignment = Alignment.CenterVertically,
                                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                                        ) {
                                                                            Icon(Icons.Default.AddComment, contentDescription = null, tint = AntigravityBlue, modifier = Modifier.size(12.dp))
                                                                            Spacer(modifier = Modifier.width(6.dp))
                                                                            Text(c.text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                                                            IconButton(
                                                                                onClick = { viewModel.removeArtifactComment(fullRelPath, c.id) },
                                                                                modifier = Modifier.size(20.dp)
                                                                            ) {
                                                                                Icon(Icons.Default.Clear, contentDescription = "Remove comment", modifier = Modifier.size(12.dp))
                                                                            }
                                                                        }
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (fileToDiscard != null) {
                        val discardTarget = fileToDiscard!!
                        AlertDialog(
                            onDismissRequest = { fileToDiscard = null },
                            shape = RoundedCornerShape(14.dp),
                            title = { Text("Discard Changes?", fontWeight = FontWeight.Bold) },
                            text = { Text("Discard all local edits to ${discardTarget.fullRelativePath}? This cannot be undone.") },
                            confirmButton = {
                                Button(
                                    onClick = {
                                        viewModel.discardGitFile(context, discardTarget) { _, msg ->
                                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                        }
                                        fileToDiscard = null
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = AntigravityRed)
                                ) {
                                    Text("Discard", color = Color.White)
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = { fileToDiscard = null }) { Text("Cancel") }
                            }
                        )
                    }

                    if (diffCommentTarget != null) {
                        val (relFilePath, dLine) = diffCommentTarget!!
                        AlertDialog(
                            onDismissRequest = { diffCommentTarget = null },
                            shape = RoundedCornerShape(14.dp),
                            title = {
                                Text(
                                    text = "Comment on $relFilePath${dLine.newLineNumber?.let { ":#L$it" } ?: ""}",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp
                                )
                            },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = dLine.text.trim().take(120),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    OutlinedTextField(
                                        value = diffCommentText,
                                        onValueChange = { diffCommentText = it },
                                        label = { Text("Review comment for agent") },
                                        minLines = 2,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            },
                            confirmButton = {
                                Button(
                                    onClick = {
                                        if (diffCommentText.isNotBlank()) {
                                            viewModel.addArtifactComment(relFilePath, dLine.newLineNumber, diffCommentText)
                                        }
                                        diffCommentTarget = null
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = AntigravityBlue)
                                ) {
                                    Text("Add Comment", color = Color.White)
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = { diffCommentTarget = null }) { Text("Cancel") }
                            }
                        )
                    }
                }

                2 -> {

                    val projName = workspacePath?.let { File(it).name }.orEmpty()
                    val currentSession = TerminalSessionManager.currentSessionName.value
                    val totalDiffComments = remember(artifactComments) { artifactComments.values.sumOf { it.size } }
                    var fileToDiscard by remember { mutableStateOf<ChangedFileItem?>(null) }
                    var diffCommentTarget by remember { mutableStateOf<Pair<String, ParsedDiffLine>?>(null) }
                    var diffCommentText by remember { mutableStateOf("") }

                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = if (isDockedPanel) 12.dp else 16.dp, vertical = if (isDockedPanel) 4.dp else 6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 6.dp)
                            ) {
                                if (!isDockedPanel) {
                                    Text(
                                        text = stringResource(R.string.agent_tab_terminals),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                }

                                Box {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier
                                            .widthIn(max = 175.dp)
                                            .clickable { showTerminalSessionsMenu = true }
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        ) {
                                            val isAgy = currentSession == TerminalSessionManager.AGY_SESSION_NAME
                                            if (isAgy) {
                                                androidx.compose.foundation.Image(
                                                    painter = painterResource(id = R.drawable.ic_launcher_logo),
                                                    contentDescription = null,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                            } else {
                                                Icon(
                                                    imageVector = Icons.Default.Terminal,
                                                    contentDescription = null,
                                                    tint = AntigravityGreen,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = currentSession,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Icon(
                                                imageVector = Icons.Default.KeyboardArrowDown,
                                                contentDescription = null,
                                                modifier = Modifier.size(14.dp),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    DropdownMenu(
                                        expanded = showTerminalSessionsMenu,
                                        onDismissRequest = { showTerminalSessionsMenu = false },
                                        shape = RoundedCornerShape(16.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                                    ) {
                                        TerminalSessionManager.sessionNames.forEach { sName ->
                                            val isAgy = sName == TerminalSessionManager.AGY_SESSION_NAME
                                            val isSelected = sName == TerminalSessionManager.currentSessionName.value
                                            val canClose = TerminalSessionManager.canCloseSession(sName)
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        sName,
                                                        fontSize = 13.sp,
                                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                                        color = if (isAgy) SemanticColors.StatusInfo else Color.Unspecified
                                                    )
                                                },
                                                leadingIcon = {
                                                    if (isAgy) {
                                                        androidx.compose.foundation.Image(
                                                            painter = painterResource(id = R.drawable.ic_launcher_logo),
                                                            contentDescription = null,
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                    } else {
                                                        Icon(
                                                            imageVector = Icons.Default.Terminal,
                                                            contentDescription = null,
                                                            tint = if (isSelected) AntigravityGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                    }
                                                },
                                                trailingIcon = if (canClose) {
                                                    {
                                                        IconButton(
                                                            onClick = { TerminalSessionManager.closeSession(sName) },
                                                            modifier = Modifier.size(24.dp)
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Default.Clear,
                                                                contentDescription = "Close session",
                                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                modifier = Modifier.size(14.dp)
                                                            )
                                                        }
                                                    }
                                                } else null,
                                                onClick = {
                                                    TerminalSessionManager.switchSession(sName)
                                                    showTerminalSessionsMenu = false
                                                }
                                            )
                                        }
                                    }
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                IconButton(
                                    onClick = { TerminalSessionManager.newSession() },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = stringResource(R.string.terminal_btn_new),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }

                                Box {
                                    IconButton(
                                        onClick = { showTerminalMoreMenu = true },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Menu,
                                            contentDescription = stringResource(R.string.terminal_sessions_title),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = showTerminalMoreMenu,
                                        onDismissRequest = { showTerminalMoreMenu = false },
                                        shape = RoundedCornerShape(16.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.terminal_clear_buffer), fontSize = 13.sp) },
                                            leadingIcon = { Icon(Icons.Default.Clear, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                            onClick = {
                                                TerminalSessionManager.clear()
                                                showTerminalMoreMenu = false
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.terminal_kill_process), fontSize = 13.sp, color = MaterialTheme.colorScheme.error) },
                                            leadingIcon = { Icon(Icons.Default.Stop, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp)) },
                                            onClick = {
                                                TerminalSessionManager.killCurrentProcess()
                                                showTerminalMoreMenu = false
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.terminal_restart_shell), fontSize = 13.sp) },
                                            leadingIcon = { Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                            onClick = {
                                                TerminalSessionManager.restartShell()
                                                showTerminalMoreMenu = false
                                            }
                                        )
                                        if (projName.isNotBlank()) {
                                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f))
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.workspace_label, projName), fontSize = 13.sp) },
                                                leadingIcon = { Icon(Icons.Default.Folder, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                                onClick = {
                                                    showWorkspacePickerMenu = true
                                                    showTerminalMoreMenu = false
                                                }
                                            )
                                        }
                                    }

                                    if (showWorkspacePickerMenu) {
                                        DropdownMenu(
                                            expanded = showWorkspacePickerMenu,
                                            onDismissRequest = { showWorkspacePickerMenu = false },
                                            shape = RoundedCornerShape(16.dp),
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                                        ) {
                                            if (projectList.isEmpty()) {
                                                DropdownMenuItem(
                                                    text = { Text(stringResource(R.string.workspaces_empty_configured), fontSize = 12.sp) },
                                                    onClick = { showWorkspacePickerMenu = false }
                                                )
                                            } else {
                                                projectList.forEach { p ->
                                                    DropdownMenuItem(
                                                        text = { Text(p.name, fontSize = 13.sp, fontWeight = if (p.absolutePath == workspacePath) FontWeight.Bold else FontWeight.Normal) },
                                                        leadingIcon = { Icon(Icons.Default.Folder, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                                        onClick = {
                                                            viewModel.setWorkspacePath(context, p.absolutePath)
                                                            showWorkspacePickerMenu = false
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        TerminalView(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            showHeader = false
                        )
                    }
                }
                3 -> {
                    val effectiveRootDir = remember(workspacePath) {
                        val wsDir = workspacePath?.takeIf { it.isNotBlank() }?.let { File(it) }
                        if (wsDir != null && wsDir.exists() && wsDir.isDirectory) {
                            wsDir
                        } else {
                            val docs = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
                            if (docs != null && docs.exists()) docs else (Environment.getExternalStorageDirectory() ?: File("/"))
                        }
                    }

                    AnimatedContent(
                        targetState = activeEditorTab,
                        transitionSpec = {
                            fadeIn(animationSpec = tween(200)) togetherWith fadeOut(animationSpec = tween(160))
                        },
                        label = "AgentFilesEditorTransition",
                        modifier = Modifier.fillMaxSize()
                    ) { currentTab ->
                        if (currentTab == null) {
                            FileTree(
                                rootDirectory = effectiveRootDir,
                                onFileSelected = { file ->
                                    if (file.isFile) {
                                        if (ExternalFileOpener.isExternalBinaryFile(file)) {
                                            ExternalFileOpener.openFile(context, file)
                                        } else {
                                            viewModel.openFileInEditor(file)
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        } else if (currentTab.isDiffView) {
                            DiffViewer(
                                fileName = currentTab.title,
                                originalText = currentTab.originalContent,
                                modifiedText = currentTab.content,
                                onApplyChanges = {
                                    currentTab.file.writeText(currentTab.content)
                                    viewModel.updateEditorContent(currentTab.id, currentTab.content)
                                    viewModel.saveEditorTab(context, currentTab.id)
                                },
                                onDiscardChanges = {
                                    viewModel.updateEditorContent(currentTab.id, currentTab.originalContent)
                                },
                                onBack = {
                                    viewModel.setEditorTabDiffView(currentTab.id, false)
                                },
                                onAddLineComment = { lineNo, _, text ->
                                    viewModel.addArtifactComment(currentTab.file.absolutePath, lineNo, text)
                                }
                            )
                        } else {
                            CodeEditor(
                                tab = currentTab,
                                onSaveFile = { _, newContent ->
                                    viewModel.updateEditorContent(currentTab.id, newContent)
                                    viewModel.saveEditorTab(context, currentTab.id)
                                },
                                onCloseTab = {
                                    viewModel.closeEditorTab(currentTab.id)
                                },
                                onToggleDiff = {
                                    viewModel.setEditorTabDiffView(currentTab.id, true)
                                },
                                comments = artifactComments[currentTab.file.absolutePath].orEmpty(),
                                onAddComment = { lineNo, text ->
                                    viewModel.addArtifactComment(currentTab.file.absolutePath, lineNo, text)
                                },
                                onRemoveComment = { cid ->
                                    viewModel.removeArtifactComment(currentTab.file.absolutePath, cid)
                                },
                                onSubmitReview = {
                                    viewModel.submitArtifactReview(context, currentTab.file.absolutePath)
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAllUploadsDialog) {
        AlertDialog(
            onDismissRequest = { showAllUploadsDialog = false },
            shape = RoundedCornerShape(16.dp),
            title = {
                DialogBlurEffect()
                Text(stringResource(R.string.agent_uploaded_attachments, uploadsList.size), fontWeight = FontWeight.Bold)
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    uploadsList.forEach { item ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.Image, contentDescription = null, tint = SemanticColors.TextSlateDark, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(item.path, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            },
            confirmButton = {}
        )
    }

    if (showCreateTaskDialog) {
        CreateScheduledTaskDialog(
            onConfirm = { name, actionText, isAiPrompt, triggerType, triggerValue, wakeApp ->
                showCreateTaskDialog = false
                viewModel.addScheduledTask(context, name, actionText, isAiPrompt, triggerType, triggerValue, wakeApp) { ok, msg ->
                    Toast.makeText(context, if (ok) "Task scheduled" else msg, Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = { showCreateTaskDialog = false }
        )
    }

    if (showGitBranchDialog) {
        var newBranchName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showGitBranchDialog = false },
            shape = RoundedCornerShape(16.dp),
            title = {
                DialogBlurEffect()
                Text("Git Branches & Worktrees", fontWeight = FontWeight.Bold)
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = newBranchName,
                        onValueChange = { newBranchName = it },
                        label = { Text("New branch name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                if (newBranchName.isNotBlank()) {
                                    val clean = newBranchName.trim().replace(" ", "-")
                                    viewModel.runGitBranchAction(context, "git checkout -b '$clean'") { _, msg ->
                                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                    }
                                    showGitBranchDialog = false
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Create Branch", fontSize = 11.5.sp)
                        }
                        OutlinedButton(
                            onClick = {
                                if (newBranchName.isNotBlank() && !workspacePath.isNullOrBlank()) {
                                    val clean = newBranchName.trim().replace(" ", "-")
                                    val wtPath = "${workspacePath}_$clean"
                                    viewModel.runGitBranchAction(context, "git worktree add '$wtPath' -b '$clean'") { _, msg ->
                                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                    }
                                    showGitBranchDialog = false
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("New Worktree", fontSize = 11.5.sp)
                        }
                    }
                    if (gitBranches.isNotEmpty()) {
                        HorizontalDivider()
                        Text("Switch Branch", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        gitBranches.forEach { b ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        viewModel.runGitBranchAction(context, "git checkout '$b'") { _, msg ->
                                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                        }
                                        showGitBranchDialog = false
                                    }
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = b,
                                    fontWeight = if (b == gitCurrentBranch) FontWeight.Bold else FontWeight.Normal,
                                    color = if (b == gitCurrentBranch) AntigravityBlue else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                if (b == gitCurrentBranch) {
                                    Icon(Icons.Default.Check, contentDescription = null, tint = AntigravityBlue, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                    if (gitWorktrees.size > 1) {
                        HorizontalDivider()
                        Text("Worktrees", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        gitWorktrees.forEach { wt ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        viewModel.setWorkspacePath(context, wt)
                                        showGitBranchDialog = false
                                    }
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Default.Folder, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(wt, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showGitBranchDialog = false }) { Text("Close") }
            }
        )
    }

    if (showGitCommitDialog) {
        var commitMsg by remember { mutableStateOf("") }
        var isGeneratingCommit by remember { mutableStateOf(false) }
        val stagedCount = filesChanged.count { it.isStaged }
        AlertDialog(
            onDismissRequest = { showGitCommitDialog = false },
            shape = RoundedCornerShape(16.dp),
            title = {
                DialogBlurEffect()
                Text("Commit Changes", fontWeight = FontWeight.Bold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (stagedCount > 0) "Committing $stagedCount staged file(s)." else "No staged files — will stage and commit all ${filesChanged.size} changed file(s).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = commitMsg,
                        onValueChange = { commitMsg = it },
                        label = { Text("Commit message") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(
                        onClick = {
                            if (!isGeneratingCommit) {
                                scope.launch {
                                    isGeneratingCommit = true
                                    commitMsg = viewModel.generateGitCommitMessage(context)
                                    isGeneratingCommit = false
                                }
                            }
                        },
                        enabled = !isGeneratingCommit,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (isGeneratingCommit) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Generating commit message...", fontSize = 12.sp)
                        } else {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(15.dp), tint = AntigravityBlue)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Generate AI Commit Message", fontSize = 12.sp)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (commitMsg.isNotBlank()) {
                            viewModel.commitGitChanges(context, commitMsg) { _, msg ->
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            }
                            showGitCommitDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AntigravityBlue)
                ) {
                    Text("Commit", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showGitCommitDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun TabPillButton(
    selected: Boolean,
    icon: ImageVector,
    contentDescription: String,
    buttonSize: Dp = 32.dp,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(7.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        modifier = Modifier
            .size(buttonSize)
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(if (buttonSize < 30.dp) 16.dp else 18.dp)
            )
        }
    }
}

@Composable
fun AccordionHeader(
    title: String,
    count: Int,
    isExpanded: Boolean,
    onToggle: () -> Unit
) {
    val isCompactHeight = LocalConfiguration.current.screenHeightDp < 430
    val arrowRotation by animateFloatAsState(
        targetValue = if (isExpanded) 0f else -90f,
        animationSpec = tween(durationMillis = 200),
        label = "accordionArrow"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(
                horizontal = if (isCompactHeight) 14.dp else 16.dp,
                vertical = if (isCompactHeight) 9.dp else 12.dp
            ),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = count.toString(),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            imageVector = Icons.Default.KeyboardArrowDown,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .size(16.dp)
                .rotate(arrowRotation)
        )
    }
}

@Composable
fun FileBadgeIcon(
    fileName: String,
    modifier: Modifier = Modifier.size(18.dp)
) {
    val isKotlin = fileName.endsWith(".kt") || fileName.endsWith(".kts")
    if (isKotlin) {
        Surface(
            shape = RoundedCornerShape(3.dp),
            color = SemanticColors.AccentKotlinPurple.copy(alpha = 0.18f),
            border = BorderStroke(1.dp, SemanticColors.AccentKotlinPurple),
            modifier = modifier
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = "K",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFC084FC)
                )
            }
        }
    } else {
        Icon(
            imageVector = Icons.Default.Description,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier
        )
    }
}

