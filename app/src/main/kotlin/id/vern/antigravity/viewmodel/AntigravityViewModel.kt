package id.vern.antigravity.viewmodel

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.SharedPreferences
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.isActive
import id.vern.antigravity.AntigravityApp
import id.vern.antigravity.R
import id.vern.antigravity.data.AccentColor
import id.vern.antigravity.data.AppearanceConfig
import id.vern.antigravity.data.AttachedFile
import id.vern.antigravity.data.ChatMessage
import id.vern.antigravity.data.QueuedMessage
import id.vern.antigravity.data.RunningTask
import id.vern.antigravity.data.RunningSubagent
import id.vern.antigravity.data.DaemonTask
import id.vern.antigravity.data.AgentExecutionStep
import id.vern.antigravity.data.AgentStepKind
import id.vern.antigravity.data.ChangedFileDetail
import id.vern.antigravity.data.ChangedFileItem
import id.vern.antigravity.data.OpenTab
import id.vern.antigravity.data.ArtifactComment
import id.vern.antigravity.data.ArtifactFileItem
import id.vern.antigravity.data.CustomAgentItem
import id.vern.antigravity.data.HookRuleItem
import id.vern.antigravity.data.MentionSuggestion
import id.vern.antigravity.data.PendingPermissionPrompt
import id.vern.antigravity.data.PendingQuestionPrompt
import id.vern.antigravity.data.ProjectOverrides
import id.vern.antigravity.data.SwarmBoardMessage
import id.vern.antigravity.data.SwarmMemberInfo
import id.vern.antigravity.data.TurnFileChanges
import id.vern.antigravity.data.EngineStatus
import id.vern.antigravity.data.ExecutionLogEntry
import id.vern.antigravity.data.MessageRole
import id.vern.antigravity.data.MessageStatus
import id.vern.antigravity.data.ProjectSortOrder
import id.vern.antigravity.data.ThemeMode
import id.vern.antigravity.data.ThemePreset
import id.vern.antigravity.data.UserQuotaSummary
import id.vern.antigravity.data.CodeAssistTier
import id.vern.antigravity.data.CliSlashCommand
import id.vern.antigravity.data.ModelAvailability
import id.vern.antigravity.data.SlashAction
import id.vern.antigravity.data.SlashCommandParser
import id.vern.antigravity.data.SYSTEM_SLASH_COMMANDS
import id.vern.antigravity.data.mergeDynamicSlashActions
import id.vern.antigravity.service.AgentAndHookConfigService
import id.vern.antigravity.service.AgentCompletionNotification
import id.vern.antigravity.service.AgyModelsService
import id.vern.antigravity.service.CliModel
import id.vern.antigravity.service.CloudCodeQuotaService
import id.vern.antigravity.service.ConversationTitleGenerator
import id.vern.antigravity.service.CustomApiModelsService
import id.vern.antigravity.service.PermissionConfigService
import id.vern.antigravity.service.PermissionGrantsState
import id.vern.antigravity.service.PermissionRule
import id.vern.antigravity.service.RuleConfigService
import id.vern.antigravity.service.RuleItem
import id.vern.antigravity.service.McpConfigService
import id.vern.antigravity.service.McpServerItem
import id.vern.antigravity.service.WakeLockHolder
import id.vern.antigravity.service.TerminalLine
import id.vern.antigravity.service.TerminalSessionManager
import id.vern.antigravity.executor.CustomApiExecutor
import id.vern.antigravity.executor.EngineExecutor
import id.vern.antigravity.install.BootstrapInstaller
import id.vern.antigravity.install.CoreUpdateManager
import id.vern.antigravity.install.CoreUpdateInfo
import id.vern.antigravity.oauth.OAuthManager
import id.vern.antigravity.oauth.AccountManager
import id.vern.antigravity.oauth.AccountVerificationHelper
import id.vern.antigravity.oauth.StoredAccount
import id.vern.antigravity.service.CoreServerService
import id.vern.antigravity.service.ForegroundNotification
import id.vern.antigravity.service.NotificationActionBus
import id.vern.antigravity.service.ProjectContextMemoryService
import id.vern.antigravity.service.RecoveryRecord
import id.vern.antigravity.service.TurnRecoveryManager
import id.vern.antigravity.util.AppLogger
import id.vern.antigravity.util.AppUpdateState
import id.vern.antigravity.util.UpdateChecker
import android.content.pm.PackageManager
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import android.provider.DocumentsContract
import android.util.Log
import android.system.Os
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

data class CoreEngineUpdateState(
    val isChecking: Boolean = false,
    val currentVersion: String = "",
    val latestVersion: String? = null,
    val isUpdateAvailable: Boolean = false,
    val downloadUrl: String? = null,
    val lastCheckedTime: Long = 0L,
    val error: String? = null
)

data class CustomizationInstallProgress(
    val title: String,
    val command: String,
    val lines: List<TerminalLine> = emptyList(),
    val isRunning: Boolean = true,
    val isSuccess: Boolean? = null
)

data class ConversationSummary(
    val id: String,
    val title: String,
    val timestamp: Long,
    val messageCount: Int,
    val isPinned: Boolean = false,
    val projectPath: String? = null
)

data class CustomizationItem(
    val id: String,
    val name: String,
    val description: String,
    val type: String,
    val isBuiltIn: Boolean = false,
    val path: String? = null
)

data class SkillCatalogueItem(
    val id: String,
    val name: String,
    val description: String,
    val category: String,
    val isPlugin: Boolean = false,
    val defaultPrompt: String = "",
    val repoUrl: String = "",
    val subPath: String? = null
)

data class DiscoveredRepoSkill(
    val id: String,
    val name: String,
    val description: String,
    val subPath: String,
    val isSelected: Boolean = true
)

data class CustomizationRepoTrack(
    val id: String,
    val name: String,
    val repoUrl: String,
    val isPlugin: Boolean = false,
    val subPath: String? = null,
    val installedSha: String = "",
    val remoteSha: String? = null,
    val lastChecked: Long = 0L,
    val hasUpdate: Boolean = false
)

data class TokenUsageStats(
    val rulesTokens: Int,
    val rulesBreakdowns: List<Pair<String, Int>>,
    val skillsTokens: Int,
    val skillsBreakdowns: List<Pair<String, Int>>,
    val totalLimit: Int = 20000
)

class AntigravityViewModel : ViewModel() {

    private class ActiveTurnState(
        var currentAssistantMsgId: String,
        var currentTurnStartMs: Long,
        val isShellCommand: Boolean = false,
        val outputSb: StringBuilder = StringBuilder(),
        var steerCount: Int = 0,
        var hasSplitBubble: Boolean = false,
        var needParagraphBreak: Boolean = false,
        val pendingBeforeAcpBuffer: MutableList<String> = mutableListOf(),
        var acpDispatchedInitialPrompt: Boolean = false,
        val errorPayloads: MutableList<String> = mutableListOf(),
        val rawDiagnosticSb: StringBuilder = StringBuilder(),
        val lock: Any = Any()
    )

    companion object {
        const val PREFS_NAME = "antigravity_prefs"
        const val KEY_THEME_MODE = "ag_theme_mode"
        const val KEY_ACCENT_COLOR = "ag_accent_color"
        const val KEY_WORKSPACE_PATH = "ag_workspace_path"
        const val KEY_SELECTED_MODEL = "ag_selected_model"
        const val KEY_SELECTED_MODEL_CLI_ID = "ag_selected_model_cli_id"
        const val KEY_CLI_MODELS_JSON = "ag_cli_models_json"
        const val KEY_CLI_MODELS_FETCHED_AT = "ag_cli_models_fetched_at"
        const val KEY_CLI_SLASH_COMMANDS = "ag_cli_slash_commands"
        const val KEY_CLI_SLASH_VERSION = "ag_cli_slash_version"
        const val KEY_CLI_SLASH_FETCHED_AT = "ag_cli_slash_fetched_at"
        const val CLI_MODELS_THROTTLE_MS = 10L * 60L * 1000L
        const val KEY_THINKING_BUDGET = "ag_thinking_budget"
        const val KEY_VERBOSE_THINKING = "ag_verbose_thinking"
        const val KEY_NOTIFY_ON_COMPLETION = "ag_notify_on_completion"
        const val KEY_CONVERSATION_WIDTH = "ag_conversation_width"
        const val KEY_THEME_PRESET = "ag_theme_preset"
        const val KEY_CUSTOM_THEME_BG = "ag_custom_theme_bg"
        const val KEY_CUSTOM_THEME_FG = "ag_custom_theme_fg"
        const val KEY_CUSTOM_THEME_ACCENT = "ag_custom_theme_accent"
        const val KEY_EDITOR_WORD_WRAP = "ag_editor_word_wrap"
        const val KEY_EDITOR_LINE_NUMBERS = "ag_editor_line_numbers"
        const val KEY_EDITOR_FONT_SIZE = "ag_editor_font_size"
        const val KEY_SKIP_PERMISSIONS = "ag_skip_permissions"
        const val KEY_PROJECT_SORT = "ag_project_sort"
        const val KEY_QUEUED_MESSAGES_MODE = "ag_queued_messages_mode"
        const val KEY_SECURITY_PRESET = "ag_security_preset"
        const val KEY_PLAN_REVIEW_POLICY = "ag_plan_review_policy"
        const val KEY_BROWSER_JS_POLICY = "ag_browser_js_policy"
        const val KEY_ENABLE_CREDIT_OVERAGES = "ag_enable_credit_overages"
        const val KEY_KNOWLEDGE_WORK_LAYOUT = "ag_knowledge_work_layout"
        const val KEY_ACTIVE_AGENT = "ag_active_agent"
        const val KEY_BROWSER_ALLOWLIST = "ag_browser_allowlist"
        const val KEY_CONTEXT_MEMORY_MODE = "ag_context_memory_mode"
        const val KEY_PROJECT_OVERRIDES = "ag_project_overrides"
        const val KEY_USER_PROJECTS = "ag_user_projects"
        const val KEY_CONVERSATION_HISTORY = "ag_conversation_history"
        const val KEY_LAST_ACTIVE_CONV_ID = "ag_last_active_conv_id"
        const val KEY_CUSTOMIZATION_TRACKING = "ag_customization_tracking"
        const val KEY_CUSTOMIZATION_LAST_CHECK = "ag_customization_last_check"
        const val KEY_CUSTOM_API_ENABLED = "ag_custom_api_enabled"
        const val KEY_CUSTOM_API_BASE_URL = "ag_custom_api_base_url"
        const val KEY_CUSTOM_API_KEY = "ag_custom_api_key"
        const val KEY_CUSTOM_API_PROTOCOL = "ag_custom_api_protocol"
        const val KEY_CUSTOM_API_MODELS_JSON = "ag_custom_api_models_json"
        const val KEY_KEEP_AWAKE_IN_BACKGROUND = "ag_keep_awake_in_background"
        const val KEY_AUTO_RESUME_INTERRUPTED = "ag_auto_resume_interrupted"

        private const val EXECUTION_WAKELOCK_MS = 15 * 60 * 1000L
        private const val EXECUTION_WAKELOCK_RENEW_INTERVAL_MS = 4 * 60 * 1000L
        private const val DISK_CHECKPOINT_MIN_INTERVAL_MS = 8_000L
        private const val MEMORY_CHECKPOINT_INTERVAL_MS = 30_000L
        private const val MAX_CACHED_IDLE_CONVERSATIONS = 3
        private const val MAX_STEP_DETAIL_CHARS = 4_096
        private const val MAX_THOUGHT_DETAIL_CHARS = 16_384

        @Volatile
        private var activeVmRef: java.lang.ref.WeakReference<AntigravityViewModel>? = null
        @Volatile
        private var cachedAppContext: Context? = null
        @Volatile
        private var activeHeadlessRunner: AntigravityViewModel? = null
        private val cachedIdleConvOrder = ArrayDeque<String>()

        private val convIdToCliSessionId = java.util.concurrent.ConcurrentHashMap<String, String>()
        private val executionWakeLock = WakeLockHolder()
        private val activeExecutionJobs = java.util.concurrent.ConcurrentHashMap<String, Job>()
        private val executingConversations = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
        private val conversationLiveMessages = java.util.concurrent.ConcurrentHashMap<String, List<ChatMessage>>()
        private val conversationQueuedMessages = java.util.concurrent.ConcurrentHashMap<String, List<QueuedMessage>>()
        private val immediateSteerConversations = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
        private val stoppedByUserConversations = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
        private val activeTurnStates = java.util.concurrent.ConcurrentHashMap<String, ActiveTurnState>()
        private val steerLocks = java.util.concurrent.ConcurrentHashMap<String, Any>()
        private val checkpointSavesInFlight = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
        private val lastMemoryCheckpointMsByConv = java.util.concurrent.ConcurrentHashMap<String, Long>()

        @Volatile
        private var activePermissionPrompt: PendingPermissionPrompt? = null
        @Volatile
        private var permissionLatch: java.util.concurrent.CountDownLatch? = null
        @Volatile
        private var permissionDecision: String? = null

        @Volatile
        private var activeQuestionPrompt: PendingQuestionPrompt? = null
        @Volatile
        private var questionLatch: java.util.concurrent.CountDownLatch? = null
        @Volatile
        private var questionAnswers: Map<Int, String>? = null

        private fun rememberIdleCachedConversation(convId: String, activeConvId: String?) {
            synchronized(cachedIdleConvOrder) {
                cachedIdleConvOrder.remove(convId)
                cachedIdleConvOrder.addLast(convId)
                while (cachedIdleConvOrder.size > MAX_CACHED_IDLE_CONVERSATIONS) {
                    val evictId = cachedIdleConvOrder.removeFirst()
                    val isBusy = executingConversations[evictId] == true || activeExecutionJobs[evictId]?.isActive == true
                    if (!isBusy && evictId != activeConvId) {
                        conversationLiveMessages.remove(evictId)
                    }
                }
            }
        }

        @Suppress("DEPRECATION")
        fun onAppTrimMemory(level: Int) {
            val isMemoryPressure = level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
                level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN
            if (!isMemoryPressure) return
            val activeId = activeVmRef?.get()?.activeConversationId?.value
            val keys = conversationLiveMessages.keys.toList()
            for (convId in keys) {
                val isBusy = executingConversations[convId] == true || activeExecutionJobs[convId]?.isActive == true
                if (!isBusy && convId != activeId) {
                    conversationLiveMessages.remove(convId)
                    lastMemoryCheckpointMsByConv.remove(convId)
                }
            }
            synchronized(cachedIdleConvOrder) {
                cachedIdleConvOrder.clear()
            }
        }

        fun resumeInterruptedTurnsHeadless(context: Context) {
            val appContext = context.applicationContext ?: context
            cachedAppContext = appContext
            val activeUiVm = NotificationActionBus.get()
            if (activeUiVm != null) {
                if (!activeUiVm.isBooting.value) {
                    activeUiVm.resumeInterruptedTurnsIfNeeded(appContext)
                }
                return
            }
            if (!BootstrapInstaller.isInstalled(appContext)) return
            AntigravityApp.getApplicationScope(appContext).launch(Dispatchers.IO) {
                val claimed = TurnRecoveryManager.claimRecoverableTurns(appContext) { convId ->
                    executingConversations[convId] == true || activeExecutionJobs[convId]?.isActive == true
                }
                if (claimed.isEmpty()) return@launch
                val runner = activeHeadlessRunner ?: AntigravityViewModel().also {
                    activeHeadlessRunner = it
                }
                runner.initForHeadlessRecovery(appContext)
                runner.dispatchClaimedRecoveries(appContext, claimed)
            }
        }
    }

    private val projectWorkspaceDelegate = ProjectWorkspaceDelegate()
    private val conversationManagerDelegate = ConversationManagerDelegate()
    private val authDelegate = AuthDelegate()
    private val settingsPreferencesDelegate = SettingsPreferencesDelegate()
    private val customizationInstallerDelegate = CustomizationInstallerDelegate()
    private val customizationCatalogueDelegate = CustomizationCatalogueDelegate()

    private val mutableChatMessages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val chatMessages: StateFlow<List<ChatMessage>> = mutableChatMessages.asStateFlow()

    val conversationTitle: StateFlow<String> = conversationManagerDelegate.conversationTitle
    val activeConversationId: StateFlow<String?> = conversationManagerDelegate.activeConversationId
    val isConversationPinned: StateFlow<Boolean> = conversationManagerDelegate.isConversationPinned
    val conversationHistory: StateFlow<List<ConversationSummary>> = conversationManagerDelegate.conversationHistory

    val appearanceConfig: StateFlow<AppearanceConfig> = settingsPreferencesDelegate.appearanceConfig
    val workspacePath: StateFlow<String> = projectWorkspaceDelegate.workspacePath
    val selectedModel: StateFlow<String> = settingsPreferencesDelegate.selectedModel
    val selectedModelCliId: StateFlow<String?> = settingsPreferencesDelegate.selectedModelCliId
    val thinkingBudget: StateFlow<String> = settingsPreferencesDelegate.thinkingBudget
    val verboseThinking: StateFlow<Boolean> = settingsPreferencesDelegate.verboseThinking
    val notifyOnCompletion: StateFlow<Boolean> = settingsPreferencesDelegate.notifyOnCompletion
    val keepAwakeInBackground: StateFlow<Boolean> = settingsPreferencesDelegate.keepAwakeInBackground
    val autoResumeInterrupted: StateFlow<Boolean> = settingsPreferencesDelegate.autoResumeInterrupted
    val conversationWidth: StateFlow<String> = settingsPreferencesDelegate.conversationWidth
    val themePreset: StateFlow<String> = settingsPreferencesDelegate.themePreset
    val customThemeBg: StateFlow<String> = settingsPreferencesDelegate.customThemeBg
    val customThemeFg: StateFlow<String> = settingsPreferencesDelegate.customThemeFg
    val customThemeAccent: StateFlow<String> = settingsPreferencesDelegate.customThemeAccent
    val editorWordWrap: StateFlow<Boolean> = settingsPreferencesDelegate.editorWordWrap
    val editorLineNumbers: StateFlow<Boolean> = settingsPreferencesDelegate.editorLineNumbers
    val editorFontSize: StateFlow<Int> = settingsPreferencesDelegate.editorFontSize
    val skipPermissions: StateFlow<Boolean> = settingsPreferencesDelegate.skipPermissions
    val queuedMessagesMode: StateFlow<String> = settingsPreferencesDelegate.queuedMessagesMode
    val securityPreset: StateFlow<String> = settingsPreferencesDelegate.securityPreset
    val planReviewPolicy: StateFlow<String> = settingsPreferencesDelegate.planReviewPolicy
    val browserJsPolicy: StateFlow<String> = settingsPreferencesDelegate.browserJsPolicy
    val enableCreditOverages: StateFlow<Boolean> = settingsPreferencesDelegate.enableCreditOverages
    val knowledgeWorkLayout: StateFlow<Boolean> = settingsPreferencesDelegate.knowledgeWorkLayout
    val activeAgent: StateFlow<String> = settingsPreferencesDelegate.activeAgent
    val browserAllowlist: StateFlow<String> = settingsPreferencesDelegate.browserAllowlist
    val contextMemoryMode: StateFlow<String> = settingsPreferencesDelegate.contextMemoryMode
    val projectOverrides: StateFlow<Map<String, ProjectOverrides>> = settingsPreferencesDelegate.projectOverrides
    val permissionState: StateFlow<PermissionGrantsState> = settingsPreferencesDelegate.permissionState
    val installedRulesList: StateFlow<List<RuleItem>> = settingsPreferencesDelegate.installedRulesList
    val mcpServers: StateFlow<List<McpServerItem>> = settingsPreferencesDelegate.mcpServers
    val customApiEnabled: StateFlow<Boolean> = settingsPreferencesDelegate.customApiEnabled
    val customApiBaseUrl: StateFlow<String> = settingsPreferencesDelegate.customApiBaseUrl
    val customApiKey: StateFlow<String> = settingsPreferencesDelegate.customApiKey
    val customApiProtocol: StateFlow<String> = settingsPreferencesDelegate.customApiProtocol
    val customApiModels: StateFlow<List<String>> = settingsPreferencesDelegate.customApiModels

    private val mutableIsFetchingCustomApiModels = MutableStateFlow(false)
    val isFetchingCustomApiModels: StateFlow<Boolean> = mutableIsFetchingCustomApiModels.asStateFlow()

    private val mutableIsCheckingCustomApiQuota = MutableStateFlow(false)
    val isCheckingCustomApiQuota: StateFlow<Boolean> = mutableIsCheckingCustomApiQuota.asStateFlow()

    private val mutableCustomApiStatusMessage = MutableStateFlow<String?>(null)
    val customApiStatusMessage: StateFlow<String?> = mutableCustomApiStatusMessage.asStateFlow()

    val isAuthenticating: StateFlow<Boolean> = authDelegate.isAuthenticating
    val authError: StateFlow<String?> = authDelegate.authError
    val showGoogleSignInDialog: StateFlow<Boolean> = authDelegate.showGoogleSignInDialog
    val pendingAuthUrl: StateFlow<String?> = authDelegate.pendingAuthUrl
    val userEmail: StateFlow<String?> = authDelegate.userEmail
    val userName: StateFlow<String> = authDelegate.userName
    val userPicture: StateFlow<String?> = authDelegate.userPicture
    val accounts: StateFlow<List<StoredAccount>> = authDelegate.accounts

    val projectList: StateFlow<List<File>> = projectWorkspaceDelegate.projectList
    val projectSortOrder: StateFlow<ProjectSortOrder> = projectWorkspaceDelegate.projectSortOrder

    val installedSkills: StateFlow<List<CustomizationItem>> = customizationCatalogueDelegate.installedSkills
    val installedPlugins: StateFlow<List<CustomizationItem>> = customizationCatalogueDelegate.installedPlugins
    val customizationTracks: StateFlow<Map<String, CustomizationRepoTrack>> = customizationCatalogueDelegate.customizationTracks
    val isCheckingCustomizationUpdates: StateFlow<Boolean> = customizationCatalogueDelegate.isCheckingCustomizationUpdates
    val skillsCatalogue: StateFlow<List<SkillCatalogueItem>> = customizationCatalogueDelegate.skillsCatalogue
    val pluginsCatalogue: StateFlow<List<SkillCatalogueItem>> = customizationCatalogueDelegate.pluginsCatalogue
    val isFetchingCatalogue: StateFlow<Boolean> = customizationCatalogueDelegate.isFetchingCatalogue
    val installingItemId: StateFlow<String?> = customizationCatalogueDelegate.installingItemId
    val tokenUsageStats: StateFlow<TokenUsageStats> = customizationCatalogueDelegate.tokenUsageStats

    val activeInstallProgress: StateFlow<CustomizationInstallProgress?> = customizationInstallerDelegate.activeInstallProgress
    val isInspectingRepo: StateFlow<Boolean> = customizationInstallerDelegate.isInspectingRepo
    val discoveredRepoSkills: StateFlow<List<DiscoveredRepoSkill>> = customizationInstallerDelegate.discoveredRepoSkills
    val repoInspectionError: StateFlow<String?> = customizationInstallerDelegate.repoInspectionError
    private val mutableAttachedFiles = MutableStateFlow<List<AttachedFile>>(emptyList())
    val attachedFiles: StateFlow<List<AttachedFile>> = mutableAttachedFiles.asStateFlow()

    private val mutableIsExecuting = MutableStateFlow(false)
    val isExecuting: StateFlow<Boolean> = mutableIsExecuting.asStateFlow()

    private val mutableQueuedMessages = MutableStateFlow<List<QueuedMessage>>(emptyList())
    val queuedMessages: StateFlow<List<QueuedMessage>> = mutableQueuedMessages.asStateFlow()

    private val mutableActiveWorkingStatus = MutableStateFlow<String?>(null)
    val activeWorkingStatus: StateFlow<String?> = mutableActiveWorkingStatus.asStateFlow()

    private val mutableRunningTasks = MutableStateFlow<List<RunningTask>>(emptyList())
    val runningTasks: StateFlow<List<RunningTask>> = mutableRunningTasks.asStateFlow()

    private val mutableRunningSubagents = MutableStateFlow<List<RunningSubagent>>(emptyList())
    val runningSubagents: StateFlow<List<RunningSubagent>> = mutableRunningSubagents.asStateFlow()

    private val mutableDaemonTasks = MutableStateFlow<List<DaemonTask>>(emptyList())
    val daemonTasks: StateFlow<List<DaemonTask>> = mutableDaemonTasks.asStateFlow()

    private val mutableExecutionLogs = MutableStateFlow<List<ExecutionLogEntry>>(emptyList())
    val executionLogs: StateFlow<List<ExecutionLogEntry>> = mutableExecutionLogs.asStateFlow()

    private val editorSessionDelegate = EditorSessionDelegate()
    val openEditorTabs: StateFlow<List<OpenTab>> = editorSessionDelegate.openTabs
    val activeEditorTabId: StateFlow<String?> = editorSessionDelegate.activeTabId

    fun openFileInEditor(file: File) = editorSessionDelegate.openFile(file)
    fun closeEditorTab(tabId: String) = editorSessionDelegate.closeTab(tabId)
    fun selectEditorTab(tabId: String) = editorSessionDelegate.selectTab(tabId)
    fun updateEditorContent(tabId: String, newContent: String) = editorSessionDelegate.updateContent(tabId, newContent)
    fun setEditorTabDiffView(tabId: String, isDiff: Boolean) = editorSessionDelegate.setDiffView(tabId, isDiff)
    fun saveEditorTab(context: Context, tabId: String): Boolean = editorSessionDelegate.saveTab(context, tabId)

    private val artifactManagerDelegate = ArtifactManagerDelegate()
    val conversationArtifacts: StateFlow<List<ArtifactFileItem>> = artifactManagerDelegate.conversationArtifacts

    fun refreshConversationArtifacts(context: Context) {
        viewModelScope.launch {
            artifactManagerDelegate.refreshArtifacts(context, activeConversationId.value)
        }
    }

    private val gitStatusDelegate = GitStatusDelegate()
    val gitChangedFiles: StateFlow<List<ChangedFileItem>> = gitStatusDelegate.changedFiles
    val gitDiffCache: StateFlow<Map<String, String>> = gitStatusDelegate.diffCache
    val gitLoadingDiffs: StateFlow<Set<String>> = gitStatusDelegate.loadingDiffs

    suspend fun fetchGitChangedFiles(context: Context, workspacePath: String?): List<ChangedFileItem> =
        gitStatusDelegate.fetchGitChangedFiles(context, workspacePath)

    suspend fun fetchGitDiff(context: Context, workspacePath: String?, relativePath: String): String =
        gitStatusDelegate.fetchGitDiff(context, workspacePath, relativePath)

    fun clearGitDiffCache() = gitStatusDelegate.clearDiffCache()

    init {
        activeVmRef = java.lang.ref.WeakReference(this)
        attachLiveLogHandler()
    }

    private fun attachLiveLogHandler() {
        AppLogger.setHandler { tag, message, isError ->
            val entry = ExecutionLogEntry(
                tag = tag,
                message = message,
                isError = isError
            )
            mutableExecutionLogs.update { current ->
                val capacity = 1000
                if (current.size >= capacity) {
                    val dropCount = current.size - capacity + 1
                    ArrayList<ExecutionLogEntry>(capacity).apply {
                        addAll(current.subList(dropCount, current.size))
                        add(entry)
                    }
                } else {
                    ArrayList<ExecutionLogEntry>(current.size + 1).apply {
                        addAll(current)
                        add(entry)
                    }
                }
            }
        }
    }

    private val mutableEngineStatus = MutableStateFlow(EngineStatus())
    val engineStatus: StateFlow<EngineStatus> = mutableEngineStatus.asStateFlow()

    private val mutablePendingInputText = MutableStateFlow<String?>(null)
    val pendingInputText: StateFlow<String?> = mutablePendingInputText.asStateFlow()

    fun clearPendingInputText() {
        mutablePendingInputText.value = null
    }

    fun setPendingInputText(text: String) {
        mutablePendingInputText.value = text
    }

    @Suppress("DEPRECATION")
    fun handleIncomingIntent(context: Context, intent: Intent?) {
        if (intent == null) return
        val quickReply = intent.getStringExtra(id.vern.antigravity.service.NotificationActionReceiver.EXTRA_QUICK_REPLY)
        if (!quickReply.isNullOrBlank()) {
            intent.removeExtra(id.vern.antigravity.service.NotificationActionReceiver.EXTRA_QUICK_REPLY)
            val appCtx = context.applicationContext ?: context
            val pendingLoad = asyncStartupLoadJob
            if (pendingLoad != null && pendingLoad.isActive) {
                viewModelScope.launch {
                    pendingLoad.join()
                    sendMessage(appCtx, quickReply)
                }
            } else {
                sendMessage(appCtx, quickReply)
            }
            return
        }
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.trim().orEmpty()
                val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
                val streamUri = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                if (streamUri != null) {
                    addAttachment(context, streamUri)
                }
                val combined = listOf(subject, text).filter { it.isNotEmpty() }.joinToString("\n\n")
                if (combined.isNotEmpty()) {
                    val cur = mutablePendingInputText.value.orEmpty()
                    mutablePendingInputText.value = if (cur.isBlank()) combined else "$cur\n$combined"
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val uris = intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
                uris.take(5).forEach { uri -> addAttachment(context, uri) }
                val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
                if (text.isNotEmpty()) {
                    val cur = mutablePendingInputText.value.orEmpty()
                    mutablePendingInputText.value = if (cur.isBlank()) text else "$cur\n$text"
                }
            }
            Intent.ACTION_VIEW -> {
                val data = intent.data
                if (data?.scheme.equals("antigravity", ignoreCase = true)) {
                    val promptParam = data?.getQueryParameter("prompt") ?: data?.getQueryParameter("text")
                    if (!promptParam.isNullOrBlank()) {
                        mutablePendingInputText.value = promptParam
                    }
                }
            }
        }
    }

    private val mutableIsBooting = MutableStateFlow(true)
    val isBooting: StateFlow<Boolean> = mutableIsBooting.asStateFlow()

    private val mutableSetupProgress = MutableStateFlow(0f)
    val setupProgress: StateFlow<Float> = mutableSetupProgress.asStateFlow()

    private val mutableBootStatusText = MutableStateFlow("Initializing Antigravity...")
    val bootStatusText: StateFlow<String> = mutableBootStatusText.asStateFlow()

    private val mutableBootError = MutableStateFlow<String?>(null)
    val bootError: StateFlow<String?> = mutableBootError.asStateFlow()

    private val mutableBootErrorDetail = MutableStateFlow<String?>(null)
    val bootErrorDetail: StateFlow<String?> = mutableBootErrorDetail.asStateFlow()

    private val mutableUserQuotaSummary = MutableStateFlow<UserQuotaSummary?>(null)
    val userQuotaSummary: StateFlow<UserQuotaSummary?> = mutableUserQuotaSummary.asStateFlow()

    private val mutableCodeAssistTier = MutableStateFlow<CodeAssistTier?>(null)
    val codeAssistTier: StateFlow<CodeAssistTier?> = mutableCodeAssistTier.asStateFlow()

    private val mutableIsQuotaLoading = MutableStateFlow(false)
    val isQuotaLoading: StateFlow<Boolean> = mutableIsQuotaLoading.asStateFlow()

    private val mutableQuotaErrorMessage = MutableStateFlow<String?>(null)
    val quotaErrorMessage: StateFlow<String?> = mutableQuotaErrorMessage.asStateFlow()

    private val mutableCliModels = MutableStateFlow<List<CliModel>>(emptyList())
    val cliModels: StateFlow<List<CliModel>> = mutableCliModels.asStateFlow()

    fun refreshCliModels(context: Context, force: Boolean = false) {
        viewModelScope.launch {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val lastFetch = prefs.getLong(KEY_CLI_MODELS_FETCHED_AT, 0L)
            if (!force && System.currentTimeMillis() - lastFetch < CLI_MODELS_THROTTLE_MS && mutableCliModels.value.isNotEmpty()) return@launch
            val result = AgyModelsService.fetchCliModels(context, force = force)
            if (result.models.isNotEmpty()) {
                adoptCliCatalog(context, result.models)
                val currentAvail = mutableUserQuotaSummary.value?.availableModels.orEmpty()
                val hasUnmappedCliModel = currentAvail.isEmpty() || result.models.any { cli ->
                    currentAvail.none { avail ->
                        avail.modelId.equals(cli.cliId, ignoreCase = true) ||
                        avail.matches(cli.cliId) ||
                        avail.matches(cli.displayName)
                    }
                }
                if (hasUnmappedCliModel) {
                    val refreshedQuota = CloudCodeQuotaService.fetchQuotaSummary(context, mutableCodeAssistTier.value)
                    if (refreshedQuota != null) {
                        mutableUserQuotaSummary.value = refreshedQuota
                    }
                }
            } else {
                val quotaFallback = mutableUserQuotaSummary.value?.pickerModels.orEmpty()
                if (mutableCliModels.value.isEmpty() && quotaFallback.isNotEmpty()) {
                    adoptCliCatalog(context, quotaFallback)
                    addLog("Models", "Adopted backend model catalog as fallback (${quotaFallback.size} models)")
                } else if (mutableCliModels.value.isNotEmpty()) {
                    addLog("Models", "CLI model query skipped or timed out, keeping active catalog (${mutableCliModels.value.size} models)")
                } else if (result.error != null) {
                    addLog("Models", "agy models failed: ${result.error}" + (result.detail?.let { " — $it" } ?: ""))
                }
            }
        }
    }

    private fun adoptCliCatalog(context: Context, models: List<CliModel>) {
        if (models.isEmpty()) return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        mutableCliModels.value = models
        prefs.edit()
            .putString(KEY_CLI_MODELS_JSON, AgyModelsService.encodeCliModels(models))
            .putLong(KEY_CLI_MODELS_FETCHED_AT, System.currentTimeMillis())
            .apply()
        reconcileSelectionWithCatalog(prefs, models)
    }

    private fun reconcileSelectionWithCatalog(prefs: android.content.SharedPreferences, catalog: List<CliModel>) {
        if (catalog.isEmpty()) return
        val currentId = selectedModelCliId.value
        if (CustomApiModelsService.isCustomModelId(currentId)) return
        if (currentId != null && catalog.any { it.cliId == currentId }) return
        val currentName = selectedModel.value
        val family = catalog.filter { it.displayName == currentName }
        val adopted = when {
            family.isNotEmpty() -> family.firstOrNull { it.effort.equals(thinkingBudget.value, ignoreCase = true) }
                ?: family.firstOrNull { it.effort.isEmpty() }
                ?: family.firstOrNull()
            currentName.isBlank() -> defaultCatalogEntry(catalog)
            else -> null
        }
        settingsPreferencesDelegate.setSelectedModelCliIdDirect(adopted?.cliId)
        val editor = prefs.edit()
        if (adopted != null) {
            editor.putString(KEY_SELECTED_MODEL_CLI_ID, adopted.cliId)
            if (currentName.isBlank()) {
                settingsPreferencesDelegate.setSelectedModelDirect(adopted.displayName)
                settingsPreferencesDelegate.setThinkingBudgetDirect(adopted.effort)
                editor.putString(KEY_SELECTED_MODEL, adopted.displayName)
                editor.putString(KEY_THINKING_BUDGET, adopted.effort)
            }
        } else {
            editor.remove(KEY_SELECTED_MODEL_CLI_ID)
        }
        editor.apply()
        addLog("Model", "CLI catalog changed; stored model id reconciled to ${adopted?.cliId ?: "(CLI default)"}")
    }

    private fun defaultCatalogEntry(catalog: List<CliModel> = mutableCliModels.value): CliModel? {
        if (catalog.isEmpty()) return null
        return catalog.firstOrNull { it.isDefault }
            ?: catalog.firstOrNull { it.effort.equals("High", ignoreCase = true) }
            ?: catalog.firstOrNull { it.effort.isEmpty() }
            ?: catalog.firstOrNull()
    }

    fun refreshUserQuota(context: Context) {
        viewModelScope.launch {
            mutableIsQuotaLoading.value = true
            mutableQuotaErrorMessage.value = null
            try {
                val tier = CloudCodeQuotaService.fetchCodeAssistTier(context)
                val quota = CloudCodeQuotaService.fetchQuotaSummary(context, tier)
                mutableCodeAssistTier.value = tier
                mutableUserQuotaSummary.value = quota
                if (mutableCliModels.value.isEmpty() && !quota?.pickerModels.isNullOrEmpty()) {
                    adoptCliCatalog(context, quota!!.pickerModels)
                }

                refreshCliModels(context)
                val currentSelected = selectedModel.value
                val isCustomSelected = CustomApiModelsService.isCustomModelId(selectedModelCliId.value)

                val currentAvailability = if (isCustomSelected) {
                    ModelAvailability.AVAILABLE
                } else {
                    quota?.availableModels?.firstOrNull { it.matches(currentSelected) }?.availability ?: ModelAvailability.UNKNOWN
                }
                if (currentAvailability == ModelAvailability.UNAVAILABLE) {

                    val fallback = defaultCatalogEntry()
                    settingsPreferencesDelegate.setSelectedModelDirect(fallback?.displayName ?: "")
                    settingsPreferencesDelegate.setSelectedModelCliIdDirect(fallback?.cliId)
                    settingsPreferencesDelegate.setThinkingBudgetDirect(fallback?.effort ?: "")
                    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    val editor = prefs.edit()
                    if (fallback != null) {
                        editor.putString(KEY_SELECTED_MODEL, fallback.displayName)
                        editor.putString(KEY_SELECTED_MODEL_CLI_ID, fallback.cliId)
                        editor.putString(KEY_THINKING_BUDGET, fallback.effort)
                    } else {
                        editor.remove(KEY_SELECTED_MODEL).remove(KEY_SELECTED_MODEL_CLI_ID).remove(KEY_THINKING_BUDGET)
                    }
                    editor.apply()
                    val fallbackMsg = if (fallback != null) {
                        context.getString(
                            R.string.model_switched_fallback,
                            currentSelected,
                            fallback.displayName
                        )
                    } else {
                        context.getString(R.string.model_switched_none, currentSelected)
                    }
                    addLog("Model", fallbackMsg)
                    Toast.makeText(context, fallbackMsg, Toast.LENGTH_SHORT).show()
                }
                if (quota?.modelsFetchFailed == true || (quota == null && tier == null)) {
                    mutableQuotaErrorMessage.value = context.getString(R.string.quota_models_load_failed)
                }
            } catch (e: Exception) {
                mutableQuotaErrorMessage.value = e.localizedMessage ?: "Network error fetching quota."
            } finally {
                mutableIsQuotaLoading.value = false
            }
        }
    }

    private val mutableShowModelSelector = MutableStateFlow(false)
    val showModelSelector: StateFlow<Boolean> = mutableShowModelSelector.asStateFlow()

    private val mutableShowUsageLimitsDialog = MutableStateFlow(false)
    val showUsageLimitsDialog: StateFlow<Boolean> = mutableShowUsageLimitsDialog.asStateFlow()

    private val mutableShowChangelogDialog = MutableStateFlow(false)
    val showChangelogDialog: StateFlow<Boolean> = mutableShowChangelogDialog.asStateFlow()

    private val mutableChangelogText = MutableStateFlow<String?>(null)
    val changelogText: StateFlow<String?> = mutableChangelogText.asStateFlow()

    private val mutableIsChangelogLoading = MutableStateFlow(false)
    val isChangelogLoading: StateFlow<Boolean> = mutableIsChangelogLoading.asStateFlow()

    private val mutableRemoteControlStatus = MutableStateFlow<String?>(null)
    val remoteControlStatus: StateFlow<String?> = mutableRemoteControlStatus.asStateFlow()

    private val mutableIsRemoteControlBusy = MutableStateFlow(false)
    val isRemoteControlBusy: StateFlow<Boolean> = mutableIsRemoteControlBusy.asStateFlow()

    private val mutablePendingPermissionPrompt = MutableStateFlow<PendingPermissionPrompt?>(activePermissionPrompt)
    val pendingPermissionPrompt: StateFlow<PendingPermissionPrompt?> = mutablePendingPermissionPrompt.asStateFlow()

    private val mutablePendingQuestionPrompt = MutableStateFlow<PendingQuestionPrompt?>(activeQuestionPrompt)
    val pendingQuestionPrompt: StateFlow<PendingQuestionPrompt?> = mutablePendingQuestionPrompt.asStateFlow()

    private val mutableArtifactComments = MutableStateFlow<Map<String, List<ArtifactComment>>>(emptyMap())
    val artifactComments: StateFlow<Map<String, List<ArtifactComment>>> = mutableArtifactComments.asStateFlow()

    private val mutableCustomAgents = MutableStateFlow<List<CustomAgentItem>>(emptyList())
    val customAgents: StateFlow<List<CustomAgentItem>> = mutableCustomAgents.asStateFlow()

    private val mutableHooks = MutableStateFlow<List<HookRuleItem>>(emptyList())
    val hooks: StateFlow<List<HookRuleItem>> = mutableHooks.asStateFlow()

    private val mutableHooksRawJson = MutableStateFlow("{}")
    val hooksRawJson: StateFlow<String> = mutableHooksRawJson.asStateFlow()

    private val mutableSwarmMembers = MutableStateFlow<List<SwarmMemberInfo>>(emptyList())
    val swarmMembers: StateFlow<List<SwarmMemberInfo>> = mutableSwarmMembers.asStateFlow()

    private val mutableSwarmMessages = MutableStateFlow<List<SwarmBoardMessage>>(emptyList())
    val swarmMessages: StateFlow<List<SwarmBoardMessage>> = mutableSwarmMessages.asStateFlow()

    val gitCurrentBranch: StateFlow<String> = gitStatusDelegate.currentBranch
    val gitBranches: StateFlow<List<String>> = gitStatusDelegate.branches
    val gitWorktrees: StateFlow<List<String>> = gitStatusDelegate.worktrees

    @Volatile
    private var hasLoadedThemePrefs = false
    private var asyncStartupLoadJob: Job? = null

    /**
     * Load persisted theme/workspace preferences immediately for the first Compose frame,
     * then load heavy disk/JSON state once off the main thread without duplicating work
     * between MainActivity.onCreate and SplashScreen's bootEngine.
     */
    fun loadPreferences(context: Context, forceReload: Boolean = false) {
        NotificationActionBus.bind(this)
        activeVmRef = java.lang.ref.WeakReference(this)
        attachLiveLogHandler()
        val appContext = context.applicationContext ?: context
        cachedAppContext = appContext
        if (this !== activeHeadlessRunner) {
            activeHeadlessRunner = null
        }
        if (!hasLoadedThemePrefs || forceReload) {
            settingsPreferencesDelegate.loadPreferences(
                context = appContext,
                onCliModelsDecoded = { mutableCliModels.value = it },
                onWorkspaceLoaded = { projectWorkspaceDelegate.setWorkspacePathDirect(it) }
            )
            hasLoadedThemePrefs = true
        }
        val existingJob = asyncStartupLoadJob
        if (!forceReload && existingJob != null && (existingJob.isActive || (existingJob.isCompleted && !existingJob.isCancelled))) {
            return
        }
        if (forceReload) {
            existingJob?.cancel()
        }
        asyncStartupLoadJob = viewModelScope.launch(Dispatchers.IO) {
            val loadedCliMap = ConversationPersistence.loadCliSessionMap(appContext)
            if (loadedCliMap.isNotEmpty()) {
                convIdToCliSessionId.putAll(loadedCliMap)
            }
            refreshAuthState(appContext)
            refreshPermissions(appContext)
            refreshRules(appContext)
            refreshSkills(appContext)
            refreshPlugins(appContext)
            refreshMcpServers(appContext)
            refreshCustomAgents(appContext)
            refreshHooks(appContext)
            loadProjects(appContext)
            loadConversationHistory(appContext)
        }
    }

    fun setModel(context: Context, model: String, budget: String = thinkingBudget.value, cliId: String? = null) =
        settingsPreferencesDelegate.setModel(context, model, budget, cliId, mutableUserQuotaSummary.value, ::addLog)

    fun saveCustomApiConfig(
        context: Context,
        enabled: Boolean,
        baseUrl: String,
        apiKey: String,
        protocol: String
    ) {
        settingsPreferencesDelegate.setCustomApiConfig(context, enabled, baseUrl, apiKey, protocol, ::addLog)
        mutableCustomApiStatusMessage.value = "Saved (${CustomApiModelsService.normalizeBaseUrl(baseUrl)})"
    }

    fun setCustomApiEnabled(context: Context, enabled: Boolean) =
        settingsPreferencesDelegate.setCustomApiEnabled(context, enabled, ::addLog)

    fun addCustomApiModel(context: Context, modelId: String) =
        settingsPreferencesDelegate.addCustomApiModel(context, modelId)

    fun removeCustomApiModel(context: Context, modelId: String) =
        settingsPreferencesDelegate.removeCustomApiModel(context, modelId)

    fun selectCustomApiModel(context: Context, modelId: String) {
        val trimmed = modelId.trim()
        if (trimmed.isEmpty()) return
        if (!customApiEnabled.value) {
            settingsPreferencesDelegate.setCustomApiEnabled(context, true, ::addLog)
        }
        if (customApiModels.value.none { it.equals(trimmed, ignoreCase = true) }) {
            settingsPreferencesDelegate.addCustomApiModel(context, trimmed)
        }
        setModel(context, trimmed, "", CustomApiModelsService.toCustomCliId(trimmed))
    }

    fun fetchCustomApiModels(
        context: Context,
        baseUrlOverride: String? = null,
        apiKeyOverride: String? = null
    ) {
        if (mutableIsFetchingCustomApiModels.value) return
        val targetBaseUrl = baseUrlOverride ?: customApiBaseUrl.value
        val targetKey = apiKeyOverride ?: customApiKey.value
        viewModelScope.launch {
            mutableIsFetchingCustomApiModels.value = true
            mutableCustomApiStatusMessage.value = null
            try {
                val (models, err) = CustomApiModelsService.fetchModels(targetBaseUrl, targetKey)
                if (models.isNotEmpty()) {
                    settingsPreferencesDelegate.setCustomApiModels(context, models)
                    mutableCustomApiStatusMessage.value = "Loaded ${models.size} models from endpoint"
                    addLog("CustomAPI", "Fetched ${models.size} models from $targetBaseUrl")
                } else {
                    mutableCustomApiStatusMessage.value = err ?: "No models returned"
                    addLog("CustomAPI", "Model fetch failed: ${err ?: "empty"}")
                }
            } finally {
                mutableIsFetchingCustomApiModels.value = false
            }
        }
    }

    fun checkCustomApiQuota(
        baseUrlOverride: String? = null,
        apiKeyOverride: String? = null
    ) {
        if (mutableIsCheckingCustomApiQuota.value) return
        val targetBaseUrl = baseUrlOverride ?: customApiBaseUrl.value
        val targetKey = apiKeyOverride ?: customApiKey.value
        viewModelScope.launch {
            mutableIsCheckingCustomApiQuota.value = true
            try {
                val (ok, summary) = CustomApiModelsService.checkKeyQuota(targetBaseUrl, targetKey)
                mutableCustomApiStatusMessage.value = summary
                addLog("CustomAPI", "Quota check ($ok): $summary")
            } finally {
                mutableIsCheckingCustomApiQuota.value = false
            }
        }
    }

    fun setThinkingBudget(context: Context, budget: String) =
        settingsPreferencesDelegate.setThinkingBudget(context, budget)

    fun setVerboseThinking(context: Context, verbose: Boolean) =
        settingsPreferencesDelegate.setVerboseThinking(context, verbose)

    fun setNotifyOnCompletion(context: Context, enabled: Boolean) =
        settingsPreferencesDelegate.setNotifyOnCompletion(context, enabled)

    fun setKeepAwakeInBackground(context: Context, enabled: Boolean) =
        settingsPreferencesDelegate.setKeepAwakeInBackground(context, enabled, ::addLog)

    fun setAutoResumeInterrupted(context: Context, enabled: Boolean) =
        settingsPreferencesDelegate.setAutoResumeInterrupted(context, enabled, ::addLog)

    fun getLastProcessExitSummary(context: Context): String? =
        TurnRecoveryManager.getLastExitSummary(context)

    fun setConversationWidth(context: Context, width: String) =
        settingsPreferencesDelegate.setConversationWidth(context, width)

    fun setThemeMode(context: Context, mode: ThemeMode) =
        settingsPreferencesDelegate.setThemeMode(context, mode, ::addLog)

    fun setAccentColor(context: Context, accent: AccentColor) =
        settingsPreferencesDelegate.setAccentColor(context, accent, ::addLog)

    fun setThemePreset(context: Context, preset: String) =
        settingsPreferencesDelegate.setThemePreset(context, preset, ::addLog)

    fun updateCustomThemeColor(context: Context, target: String, newHex: String, currentPreset: ThemePreset) =
        settingsPreferencesDelegate.updateCustomThemeColor(context, target, newHex, currentPreset, ::addLog)

    fun setEditorWordWrap(context: Context, wrap: Boolean) =
        settingsPreferencesDelegate.setEditorWordWrap(context, wrap)

    fun setEditorLineNumbers(context: Context, show: Boolean) =
        settingsPreferencesDelegate.setEditorLineNumbers(context, show)

    fun setEditorFontSize(context: Context, size: Int) =
        settingsPreferencesDelegate.setEditorFontSize(context, size)

    fun setSkipPermissions(context: Context, skip: Boolean) =
        settingsPreferencesDelegate.setSkipPermissions(context, skip)

    fun setQueuedMessagesMode(context: Context, mode: String) =
        settingsPreferencesDelegate.setQueuedMessagesMode(context, mode, ::addLog)

    fun setSecurityPreset(context: Context, preset: String) =
        settingsPreferencesDelegate.setSecurityPreset(context, preset, viewModelScope, ::addLog)

    fun setPlanReviewPolicy(context: Context, policy: String) =
        settingsPreferencesDelegate.setPlanReviewPolicy(context, policy, viewModelScope, ::addLog)

    fun setBrowserJsPolicy(context: Context, policy: String) =
        settingsPreferencesDelegate.setBrowserJsPolicy(context, policy, ::addLog)

    fun setEnableCreditOverages(context: Context, enabled: Boolean) =
        settingsPreferencesDelegate.setEnableCreditOverages(context, enabled, ::addLog)

    fun setKnowledgeWorkLayout(context: Context, enabled: Boolean) =
        settingsPreferencesDelegate.setKnowledgeWorkLayout(context, enabled, ::addLog)

    fun setActiveAgent(context: Context, agentName: String) =
        settingsPreferencesDelegate.setActiveAgent(context, agentName, ::addLog)

    fun setBrowserAllowlist(context: Context, allowlist: String) =
        settingsPreferencesDelegate.setBrowserAllowlist(context, allowlist, ::addLog)

    fun setContextMemoryMode(context: Context, mode: String) =
        settingsPreferencesDelegate.setContextMemoryMode(context, mode, ::addLog)

    fun setProjectOverride(context: Context, override: ProjectOverrides) =
        settingsPreferencesDelegate.setProjectOverride(context, override, ::addLog)

    fun effectiveSecurityPreset(projectPath: String = workspacePath.value): String {
        val ov = projectOverrides.value[projectPath]?.securityPreset?.takeIf { it.isNotBlank() }
        return ov ?: securityPreset.value
    }

    fun effectiveNonWorkspaceAccess(projectPath: String = workspacePath.value): String {
        val ov = projectOverrides.value[projectPath]?.nonWorkspaceFileAccess?.takeIf { it.isNotBlank() }
        if (ov != null) return ov
        val policy = permissionState.value.nonWorkspaceFileAccessPolicy
        return when {
            policy.contains("DENY", ignoreCase = true) -> "Deny"
            policy.contains("ASK", ignoreCase = true) -> "Ask"
            else -> "Allow"
        }
    }

    fun effectiveInternetAccess(projectPath: String = workspacePath.value): String {
        val ov = projectOverrides.value[projectPath]?.internetAccess?.takeIf { it.isNotBlank() }
        if (ov != null) return ov
        return if (browserJsPolicy.value.equals("Deny", ignoreCase = true)) "Deny" else "Allow"
    }

    val sessionTokenStats: StateFlow<id.vern.antigravity.service.SessionTokenStats> =
        id.vern.antigravity.service.TokenUsageTracker.globalStats

    fun resetSessionTokenStats(context: Context) {
        id.vern.antigravity.service.TokenUsageTracker.reset(context)
    }

    fun resolvePermissionPrompt(optionId: String?) {
        permissionDecision = optionId
        activePermissionPrompt = null
        mutablePendingPermissionPrompt.value = null
        uiVm().mutablePendingPermissionPrompt.value = null
        permissionLatch?.countDown()
        permissionLatch = null
    }

    fun resolveQuestionPrompt(answers: Map<Int, String>?) {
        questionAnswers = answers
        activeQuestionPrompt = null
        mutablePendingQuestionPrompt.value = null
        uiVm().mutablePendingQuestionPrompt.value = null
        questionLatch?.countDown()
        questionLatch = null
    }

    fun addArtifactComment(artifactPath: String, lineNumber: Int?, text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val comment = ArtifactComment(
            id = UUID.randomUUID().toString(),
            artifactPath = artifactPath,
            lineNumber = lineNumber,
            text = clean
        )
        mutableArtifactComments.update { map ->
            val current = map[artifactPath].orEmpty()
            map + (artifactPath to (current + comment))
        }
    }

    fun removeArtifactComment(artifactPath: String, commentId: String) {
        mutableArtifactComments.update { map ->
            val filtered = map[artifactPath].orEmpty().filterNot { it.id == commentId }
            if (filtered.isEmpty()) map - artifactPath else map + (artifactPath to filtered)
        }
    }

    fun submitArtifactReview(context: Context, artifactPath: String) {
        val comments = mutableArtifactComments.value[artifactPath].orEmpty()
        val fileName = File(artifactPath).name
        val message = if (comments.isEmpty()) {
            "Proceed"
        } else {
            buildString {
                appendLine("Review feedback on `$fileName` ($artifactPath):")
                comments.forEach { c ->
                    val lineLabel = c.lineNumber?.let { "Line $it: " } ?: ""
                    appendLine("- $lineLabel${c.text}")
                }
            }.trim()
        }
        mutableArtifactComments.update { it - artifactPath }
        sendMessage(context, message)
    }

    fun refreshCustomAgents(context: Context) {
        val appContext = context.applicationContext ?: context
        viewModelScope.launch(Dispatchers.IO) {
            mutableCustomAgents.value = AgentAndHookConfigService.loadCustomAgents(appContext)
        }
    }

    fun saveCustomAgent(context: Context, name: String, description: String, instructions: String, onDone: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val ok = AgentAndHookConfigService.saveCustomAgent(context, name, description, instructions)
            if (ok) {
                mutableCustomAgents.value = AgentAndHookConfigService.loadCustomAgents(context)
                addLog("Agents", "Saved custom agent: $name")
            }
            onDone(ok)
        }
    }

    fun deleteCustomAgent(context: Context, name: String) {
        viewModelScope.launch {
            if (AgentAndHookConfigService.deleteCustomAgent(context, name)) {
                if (activeAgent.value.equals(name, ignoreCase = true)) {
                    setActiveAgent(context, "")
                }
                mutableCustomAgents.value = AgentAndHookConfigService.loadCustomAgents(context)
                addLog("Agents", "Deleted custom agent: $name")
            }
        }
    }

    fun refreshHooks(context: Context) {
        val appContext = context.applicationContext ?: context
        viewModelScope.launch(Dispatchers.IO) {
            val (list, raw) = AgentAndHookConfigService.loadHooks(appContext)
            mutableHooks.value = list
            mutableHooksRawJson.value = raw
        }
    }

    fun saveRawHooks(context: Context, rawJson: String, onDone: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val ok = AgentAndHookConfigService.saveRawHooks(context, rawJson)
            if (ok) refreshHooks(context)
            onDone(ok)
        }
    }

    fun toggleHookEnabled(context: Context, hookName: String, enabled: Boolean) {
        viewModelScope.launch {
            if (AgentAndHookConfigService.toggleHookEnabled(context, hookName, enabled)) {
                refreshHooks(context)
            }
        }
    }

    fun deleteHook(context: Context, hookName: String) {
        viewModelScope.launch {
            if (AgentAndHookConfigService.deleteHook(context, hookName)) {
                refreshHooks(context)
            }
        }
    }

    fun refreshGitBranches(context: Context, wsPath: String? = workspacePath.value) {
        viewModelScope.launch {
            gitStatusDelegate.fetchBranchInfo(context, wsPath)
        }
    }

    fun runGitBranchAction(context: Context, command: String, onComplete: (Boolean, String) -> Unit = { _, _ -> }) {
        viewModelScope.launch {
            val (ok, msg) = gitStatusDelegate.runGitAction(context, workspacePath.value, command)
            addLog("Git", "$command -> $msg", isError = !ok)
            onComplete(ok, msg)
        }
    }

    fun stageGitFile(context: Context, item: ChangedFileItem, onComplete: (Boolean, String) -> Unit = { _, _ -> }) {
        viewModelScope.launch {
            val (ok, msg) = gitStatusDelegate.stageFile(context, workspacePath.value, item.fullRelativePath)
            addLog("Git", "stage ${item.fullRelativePath} -> $msg", isError = !ok)
            onComplete(ok, msg)
        }
    }

    fun unstageGitFile(context: Context, item: ChangedFileItem, onComplete: (Boolean, String) -> Unit = { _, _ -> }) {
        viewModelScope.launch {
            val (ok, msg) = gitStatusDelegate.unstageFile(context, workspacePath.value, item.fullRelativePath)
            addLog("Git", "unstage ${item.fullRelativePath} -> $msg", isError = !ok)
            onComplete(ok, msg)
        }
    }

    fun discardGitFile(context: Context, item: ChangedFileItem, onComplete: (Boolean, String) -> Unit = { _, _ -> }) {
        viewModelScope.launch {
            val (ok, msg) = gitStatusDelegate.discardFile(context, workspacePath.value, item)
            addLog("Git", "discard ${item.fullRelativePath} -> $msg", isError = !ok)
            onComplete(ok, msg)
        }
    }

    fun commitGitChanges(context: Context, message: String, onComplete: (Boolean, String) -> Unit = { _, _ -> }) {
        viewModelScope.launch {
            val (ok, msg) = gitStatusDelegate.commitChanges(context, workspacePath.value, message)
            addLog("Git", "commit -> $msg", isError = !ok)
            onComplete(ok, msg)
        }
    }

    suspend fun generateGitCommitMessage(context: Context): String =
        gitStatusDelegate.generateCommitMessage(
            context = context,
            workspacePath = workspacePath.value,
            customApiEnabled = customApiEnabled.value,
            customBaseUrl = customApiBaseUrl.value,
            customApiKey = customApiKey.value,
            customProtocol = customApiProtocol.value,
            customModelId = selectedModelCliId.value?.takeIf { it.isNotBlank() } ?: selectedModel.value,
            cliModelId = selectedModelCliId.value?.takeIf { it.isNotBlank() }
        )

    fun submitAllDiffReviews(context: Context) {
        val all = mutableArtifactComments.value
        if (all.isEmpty()) return
        val message = buildString {
            appendLine("Code review comments across changed files:")
            all.forEach { (path, comments) ->
                if (comments.isNotEmpty()) {
                    appendLine("\n**$path**")
                    comments.forEach { c ->
                        val lineLabel = c.lineNumber?.let { "Line $it: " } ?: ""
                        appendLine("- $lineLabel${c.text}")
                    }
                }
            }
        }.trim()
        mutableArtifactComments.value = emptyMap()
        if (message.isNotEmpty()) {
            sendMessage(context, message)
        }
    }

    fun refreshSwarmState(context: Context) {
        viewModelScope.launch(Dispatchers.IO) {
            val members = mutableListOf<SwarmMemberInfo>()
            val messages = mutableListOf<SwarmBoardMessage>()
            val swarmDirs = listOf(
                File(context.filesDir, "home/.gemini/antigravity-cli/swarm"),
                File(context.filesDir, ".gemini/antigravity-cli/swarm")
            )
            for (dir in swarmDirs) {
                if (dir.exists() && dir.isDirectory) {
                    dir.walkTopDown().maxDepth(3).filter { it.isFile }.forEach { f ->
                        when (f.extension.lowercase()) {
                            "json" -> try {
                                val obj = org.json.JSONObject(f.readText())
                                val mArr = obj.optJSONArray("members")
                                if (mArr != null) {
                                    for (i in 0 until mArr.length()) {
                                        val m = mArr.optJSONObject(i) ?: continue
                                        members.add(
                                            SwarmMemberInfo(
                                                name = m.optString("name", "worker-$i"),
                                                model = m.optString("model", ""),
                                                status = m.optString("status", "waiting")
                                            )
                                        )
                                    }
                                }
                                val msgArr = obj.optJSONArray("messages") ?: obj.optJSONArray("posts")
                                if (msgArr != null) {
                                    for (i in 0 until msgArr.length()) {
                                        val msg = msgArr.optJSONObject(i) ?: continue
                                        val body = msg.optString("text", msg.optString("content", msg.optString("body", ""))).trim()
                                        if (body.isNotEmpty()) {
                                            messages.add(
                                                SwarmBoardMessage(
                                                    sender = msg.optString("sender", msg.optString("from", msg.optString("author", "member"))),
                                                    text = body,
                                                    timestamp = msg.optString("timestamp", msg.optString("createdAt", ""))
                                                )
                                            )
                                        }
                                    }
                                }
                            } catch (_: Exception) {}
                            "jsonl" -> try {
                                f.readLines().takeLast(25).forEach { line ->
                                    if (line.isBlank()) return@forEach
                                    val msg = org.json.JSONObject(line)
                                    val body = msg.optString("text", msg.optString("content", msg.optString("body", ""))).trim()
                                    if (body.isNotEmpty()) {
                                        messages.add(
                                            SwarmBoardMessage(
                                                sender = msg.optString("sender", msg.optString("from", "member")),
                                                text = body,
                                                timestamp = msg.optString("timestamp", "")
                                            )
                                        )
                                    }
                                }
                            } catch (_: Exception) {}
                        }
                    }
                }
            }
            if (members.isEmpty() && runningSubagents.value.isNotEmpty()) {
                runningSubagents.value.forEach { sub ->
                    val name = sub.role.ifBlank { sub.typeName.ifBlank { "subagent" } }
                    members.add(
                        SwarmMemberInfo(
                            name = name,
                            model = selectedModel.value,
                            status = if (sub.isRunning) "working" else "done"
                        )
                    )
                    val lastOutput = sub.prompt.trim()
                    if (lastOutput.isNotEmpty()) {
                        messages.add(
                            SwarmBoardMessage(
                                sender = name,
                                text = (if (sub.isRunning) "[Running] " else "[Done] ") + lastOutput.take(220),
                                timestamp = ""
                            )
                        )
                    }
                }
            }
            mutableSwarmMembers.value = members.distinctBy { it.name }
            mutableSwarmMessages.value = messages.takeLast(12)
        }
    }

    fun refreshPermissions(context: Context) =
        settingsPreferencesDelegate.refreshPermissions(context, viewModelScope)

    fun addPermissionRule(context: Context, action: String, pattern: String, mode: String) =
        settingsPreferencesDelegate.addPermissionRule(context, action, pattern, mode, viewModelScope, ::addLog)

    fun updatePermissionRule(context: Context, action: String, oldPattern: String, newPattern: String, newMode: String) =
        settingsPreferencesDelegate.updatePermissionRule(context, action, oldPattern, newPattern, newMode, viewModelScope, ::addLog)

    fun removePermissionRule(context: Context, action: String, pattern: String) =
        settingsPreferencesDelegate.removePermissionRule(context, action, pattern, viewModelScope, ::addLog)

    fun refreshRules(context: Context) =
        settingsPreferencesDelegate.refreshRules(context, workspacePath.value, viewModelScope)

    fun saveRuleContent(context: Context, filePath: String, content: String, onComplete: ((Boolean) -> Unit)? = null) =
        settingsPreferencesDelegate.saveRuleContent(context, filePath, content, workspacePath.value, viewModelScope, ::addLog, onComplete)

    fun createRule(context: Context, ruleName: String, content: String, onComplete: ((Boolean) -> Unit)? = null) =
        settingsPreferencesDelegate.createRule(context, ruleName, content, workspacePath.value, viewModelScope, ::addLog, onComplete)

    fun deleteRule(context: Context, filePath: String, onComplete: ((Boolean) -> Unit)? = null) =
        settingsPreferencesDelegate.deleteRule(context, filePath, workspacePath.value, viewModelScope, ::addLog, onComplete)

    fun refreshMcpServers(context: Context) =
        settingsPreferencesDelegate.refreshMcpServers(context, viewModelScope)

    fun saveMcpServer(context: Context, server: McpServerItem, onComplete: ((Boolean) -> Unit)? = null) =
        settingsPreferencesDelegate.saveMcpServer(context, server, viewModelScope, ::addLog, onComplete)

    fun deleteMcpServer(context: Context, serverName: String, onComplete: ((Boolean) -> Unit)? = null) =
        settingsPreferencesDelegate.deleteMcpServer(context, serverName, viewModelScope, ::addLog, onComplete)

    suspend fun loadRawMcpConfig(context: Context): String =
        settingsPreferencesDelegate.loadRawMcpConfig(context)

    fun saveRawMcpConfig(context: Context, rawJson: String, onComplete: ((Boolean) -> Unit)? = null) =
        settingsPreferencesDelegate.saveRawMcpConfig(context, rawJson, viewModelScope, ::addLog, onComplete)

    fun refreshAuthState(context: Context) =
        authDelegate.refreshAuthState(context, viewModelScope, ::refreshUserQuota)

    fun switchAccount(context: Context, accountId: String) =
        authDelegate.switchAccount(context, accountId, viewModelScope) {
            mutableUserQuotaSummary.value = null
            mutableCodeAssistTier.value = null
            mutableCliModels.value = emptyList()
            refreshAuthState(context)
            CloudCodeQuotaService.restartLocalLanguageServer(context)
            restartCoreService(context)
            refreshUserQuota(context)
            refreshCliModels(context, force = true)
        }

    fun removeAccount(context: Context, accountId: String) =
        authDelegate.removeAccount(context, accountId, viewModelScope) {
            refreshAuthState(context)
            val currentActive = AccountManager.getActiveAccount(context)
            if (currentActive != null) {
                mutableUserQuotaSummary.value = null
                mutableCodeAssistTier.value = null
                mutableCliModels.value = emptyList()
                CloudCodeQuotaService.restartLocalLanguageServer(context)
                restartCoreService(context)
                refreshUserQuota(context)
                refreshCliModels(context, force = true)
            }
        }

    fun startGoogleSignIn(context: Context) =
        authDelegate.startGoogleSignIn(
            context = context,
            scope = viewModelScope,
            onSuccess = { email ->
                mutableUserQuotaSummary.value = null
                mutableCodeAssistTier.value = null
                mutableCliModels.value = emptyList()
                AgyModelsService.invalidateCache()
                refreshAuthState(context)
                CloudCodeQuotaService.restartLocalLanguageServer(context)
                restartCoreService(context)
                refreshCliModels(context, force = true)
                addLog("Auth", "Google sign-in successful: $email")
                Toast.makeText(context, context.getString(R.string.auth_signed_in_success, email ?: ""), Toast.LENGTH_SHORT).show()
                viewModelScope.launch {
                    delay(2500)
                    refreshUserQuota(context)
                }
            },
            onLog = ::addLog
        )

    fun onActivityResume(context: Context) =
        authDelegate.onActivityResume(
            context = context,
            scope = viewModelScope,
            onCheckUpdates = {
                checkForCoreEngineUpdate(it)
                checkForOtaUpdates(it)
            },
            onAccountChangeDetected = { email ->
                mutableUserQuotaSummary.value = null
                mutableCodeAssistTier.value = null
                mutableCliModels.value = emptyList()
                AgyModelsService.invalidateCache()
                CloudCodeQuotaService.restartLocalLanguageServer(context)
                restartCoreService(context)
                addLog("Auth", "Account switch detected on app resume: $email")
                refreshAuthState(context)
                refreshCliModels(context, force = true)
            }
        )

    fun exchangeManualAuthCode(context: Context, rawCodeOrToken: String) =
        authDelegate.exchangeManualAuthCode(
            context = context,
            rawCodeOrToken = rawCodeOrToken,
            scope = viewModelScope,
            onStdinSent = {
                viewModelScope.launch {
                    delay(1500)
                    OAuthManager.checkAndImportExistingToken(context)
                    refreshAuthState(context)
                    restartCoreService(context)
                }
            },
            onSuccess = { email ->
                mutableUserQuotaSummary.value = null
                mutableCodeAssistTier.value = null
                mutableCliModels.value = emptyList()
                AgyModelsService.invalidateCache()
                refreshAuthState(context)
                restartCoreService(context)
                refreshCliModels(context, force = true)
                addLog("Auth", "Google sign-in successful: $email")
                Toast.makeText(context, context.getString(R.string.auth_signed_in_success, email ?: ""), Toast.LENGTH_SHORT).show()
                viewModelScope.launch {
                    delay(2500)
                    refreshUserQuota(context)
                }
            },
            onLog = ::addLog
        )

    fun signOutGoogle(context: Context) =
        authDelegate.signOutGoogle(
            context = context,
            onSignedOut = {
                mutableUserQuotaSummary.value = null
                mutableCodeAssistTier.value = null
                mutableCliModels.value = emptyList()
                if (!CustomApiModelsService.isCustomModelId(selectedModelCliId.value)) {
                    settingsPreferencesDelegate.setSelectedModelCliIdDirect(null)
                    settingsPreferencesDelegate.setSelectedModelDirect("")
                    settingsPreferencesDelegate.setThinkingBudgetDirect("")
                }
                CloudCodeQuotaService.restartLocalLanguageServer(context)
                restartCoreService(context)
            },
            onLog = ::addLog
        )

    fun showGoogleSignInDialog() = authDelegate.showGoogleSignInDialog()
    fun dismissGoogleSignInDialog() = authDelegate.dismissGoogleSignInDialog()

    fun loadProjects(context: Context) = projectWorkspaceDelegate.loadProjects(context)
    fun saveProjects(context: Context, list: List<File>) = projectWorkspaceDelegate.saveProjects(context, list)
    fun addProject(context: Context, path: String): File = projectWorkspaceDelegate.addProject(context, path, ::addLog)
    fun removeProject(context: Context, path: String) = projectWorkspaceDelegate.removeProject(context, path, ::addLog)
    fun resolveTreeUriToFolder(context: Context, treeUri: Uri): File? = projectWorkspaceDelegate.resolveTreeUriToFolder(context, treeUri)
    fun addProjectFromTreeUri(context: Context, treeUri: Uri): File? = projectWorkspaceDelegate.addProjectFromTreeUri(context, treeUri, ::addLog)
    fun setProjectSortOrder(context: Context, order: ProjectSortOrder) = projectWorkspaceDelegate.setProjectSortOrder(context, order)
    fun createProjectInFolder(context: Context, name: String, parentDir: File): File? = projectWorkspaceDelegate.createProjectInFolder(context, name, parentDir, ::addLog)
    fun createProjectFolder(context: Context, name: String, targetBase: File? = null): File? = projectWorkspaceDelegate.createProjectFolder(context, name, targetBase, ::addLog)
    fun setWorkspacePath(context: Context, path: String) = projectWorkspaceDelegate.setWorkspacePath(context, path, ::addLog)

    private fun uiVm(): AntigravityViewModel = activeVmRef?.get() ?: this

    private fun truncateStepDetail(raw: String?, maxChars: Int = MAX_STEP_DETAIL_CHARS): String? {
        if (raw.isNullOrEmpty() || raw.length <= maxChars) return raw
        val headChars = (maxChars / 4).coerceAtLeast(256)
        val tailChars = (maxChars - headChars - 64).coerceAtLeast(512)
        return buildString(maxChars) {
            append(raw, 0, headChars)
            append("\n… [")
            append(raw.length - headChars - tailChars)
            append(" chars truncated] …\n")
            append(raw, raw.length - tailChars, raw.length)
        }
    }

    private fun normalizeInterruptedMessages(convId: String, messages: List<ChatMessage>): Pair<List<ChatMessage>, Boolean> {
        if (isConversationExecuting(convId) || messages.isEmpty()) return messages to false
        var changed = false
        val normalized = messages.map { msg ->
            if (msg.role == MessageRole.ASSISTANT && msg.status == MessageStatus.SENDING) {
                changed = true
                val finalizedSteps = msg.steps.map { step ->
                    if (!step.isCompleted) step.copy(isCompleted = true) else step
                }
                val suffix = "\n\n*[Interrupted before completion — send a follow-up to continue]*"
                val recoveredContent = when {
                    msg.content.isNotBlank() && !msg.content.contains("Interrupted before completion") ->
                        msg.content.trimEnd() + suffix
                    msg.content.isBlank() && finalizedSteps.isNotEmpty() ->
                        "*[Task interrupted after ${finalizedSteps.size} step(s) — send \"continue\" to resume]*"
                    msg.content.isBlank() ->
                        "*[Task interrupted before output — send a follow-up to resume]*"
                    else -> msg.content
                }
                msg.copy(
                    status = MessageStatus.SENT,
                    content = recoveredContent,
                    steps = finalizedSteps,
                    thinking = null
                )
            } else {
                msg
            }
        }
        return (if (changed) normalized else messages) to changed
    }

    private fun resolveLoadedMessages(context: Context, convId: String, diskMessages: List<ChatMessage>): List<ChatMessage> {
        val live = conversationLiveMessages[convId]
        if (live != null && isConversationExecuting(convId)) return live
        val source = live ?: diskMessages
        val (normalized, changed) = normalizeInterruptedMessages(convId, source)
        if (changed) {
            saveMessagesForConversation(context, convId, normalized)
        }
        return normalized
    }

    private fun maybeSaveExecutionCheckpoint(
        appContext: Context,
        convId: String,
        lastSavedMs: Long,
        minIntervalMs: Long = DISK_CHECKPOINT_MIN_INTERVAL_MS
    ): Long {
        val now = System.currentTimeMillis()
        if (now - lastSavedMs < minIntervalMs) return lastSavedMs
        if (checkpointSavesInFlight.putIfAbsent(convId, true) != null) return lastSavedMs
        val snapshot = conversationLiveMessages[convId]?.toList()
        if (snapshot.isNullOrEmpty()) {
            checkpointSavesInFlight.remove(convId)
            return lastSavedMs
        }
        AntigravityApp.getApplicationScope(appContext).launch {
            try {
                ConversationPersistence.saveMessagesForConversation(appContext, convId, snapshot)
                TurnRecoveryManager.updateTurnProgress(appContext, convId, convIdToCliSessionId[convId])
                val lastMemAt = lastMemoryCheckpointMsByConv[convId] ?: 0L
                if (now - lastMemAt >= MEMORY_CHECKPOINT_INTERVAL_MS) {
                    lastMemoryCheckpointMsByConv[convId] = now
                    val vm = uiVm()
                    val title = vm.conversationHistory.value.firstOrNull { it.id == convId }?.title
                        ?: vm.conversationTitle.value
                    val projPath = vm.conversationHistory.value.firstOrNull { it.id == convId }?.projectPath?.takeIf { it.isNotBlank() }
                        ?: vm.workspacePath.value
                    ProjectContextMemoryService.updateMemoryForConversation(
                        context = appContext,
                        convId = convId,
                        title = title,
                        projectPath = projPath,
                        cliSessionId = convIdToCliSessionId[convId],
                        messages = snapshot
                    )
                }
            } finally {
                checkpointSavesInFlight.remove(convId)
            }
        }
        return now
    }

    fun saveConversationHistory(context: Context) = conversationManagerDelegate.saveConversationHistory(context)
    fun saveLastActiveConversationId(context: Context, id: String?) = conversationManagerDelegate.saveLastActiveConversationId(context, id)
    fun saveMessagesForConversation(context: Context, conversationId: String, messages: List<ChatMessage>) {
        val appContext = context.applicationContext ?: context
        conversationManagerDelegate.saveMessagesForConversation(
            appContext,
            conversationId,
            messages,
            AntigravityApp.getApplicationScope(appContext)
        )
    }
    fun loadMessagesForConversation(context: Context, conversationId: String): List<ChatMessage> =
        resolveLoadedMessages(
            context,
            conversationId,
            conversationManagerDelegate.loadMessagesForConversation(context, conversationId)
        )
    fun loadConversationHistory(context: Context) =
        conversationManagerDelegate.loadConversationHistory(
            context = context,
            onWorkspaceChange = { setWorkspacePath(context, it) },
            onMessagesLoaded = { diskMessages ->
                val activeId = activeConversationId.value
                val resolved = if (activeId != null) resolveLoadedMessages(context, activeId, diskMessages) else diskMessages
                if (activeId != null) {
                    conversationLiveMessages[activeId] = resolved
                }
                mutableChatMessages.value = resolved
                val executing = isConversationExecuting(activeId)
                mutableIsExecuting.value = executing
                mutableActiveWorkingStatus.value = if (executing) "Working" else null
                refreshActiveQueuedMessages()
            }
        )
    fun startNewConversation(context: Context? = null, projectPath: String? = workspacePath.value) {
        activeConversationId.value?.let { prevId ->
            if (mutableChatMessages.value.isNotEmpty()) {
                conversationLiveMessages[prevId] = mutableChatMessages.value
                rememberIdleCachedConversation(prevId, null)
            }
        }
        conversationManagerDelegate.startNewConversation(
            context = context,
            projectPath = projectPath,
            currentMessages = mutableChatMessages.value,
            scope = viewModelScope,
            onWorkspaceChange = { if (context != null) setWorkspacePath(context, it) else projectWorkspaceDelegate.setWorkspacePathDirect(it) },
            onClearState = {
                mutableChatMessages.value = emptyList()
                mutableAttachedFiles.value = emptyList()
                mutableIsExecuting.value = false
                mutableActiveWorkingStatus.value = null
                refreshActiveQueuedMessages()
            }
        )
    }
    fun loadConversation(context: Context, summary: ConversationSummary) {
        activeConversationId.value?.let { prevId ->
            if (mutableChatMessages.value.isNotEmpty() && prevId != summary.id) {
                conversationLiveMessages[prevId] = mutableChatMessages.value
                rememberIdleCachedConversation(prevId, summary.id)
            }
        }
        conversationManagerDelegate.loadConversation(
            context = context,
            summary = summary,
            currentMessages = mutableChatMessages.value,
            scope = viewModelScope,
            onWorkspaceChange = { setWorkspacePath(context, it) },
            onMessagesLoaded = { diskMessages ->
                val resolved = resolveLoadedMessages(context, summary.id, diskMessages)
                conversationLiveMessages[summary.id] = resolved
                mutableChatMessages.value = resolved
                mutableIsExecuting.value = isConversationExecuting(summary.id)
                mutableActiveWorkingStatus.value = if (mutableIsExecuting.value) "Working" else null
                refreshActiveQueuedMessages()
            },
            onLog = ::addLog
        )
    }
    fun loadConversation(summary: ConversationSummary) {
        conversationManagerDelegate.loadConversation(
            summary = summary,
            onWorkspaceChange = { projectWorkspaceDelegate.setWorkspacePathDirect(it) },
            onLog = ::addLog
        )
        mutableIsExecuting.value = isConversationExecuting(summary.id)
        mutableActiveWorkingStatus.value = if (mutableIsExecuting.value) "Working" else null
        refreshActiveQueuedMessages()
    }
    fun renameConversation(newTitle: String, summaryId: String? = null, context: Context? = null) =
        conversationManagerDelegate.renameConversation(
            newTitle = newTitle,
            summaryId = summaryId,
            context = context,
            currentMessageCount = mutableChatMessages.value.size,
            currentWorkspacePath = workspacePath.value,
            onLog = ::addLog
        )
    fun togglePinConversation(summaryId: String? = null, context: Context? = null): Boolean =
        conversationManagerDelegate.togglePinConversation(summaryId, context, ::addLog)
    fun deleteConversation(id: String) {
        cleanupDeletedConversationState(id)
        conversationManagerDelegate.deleteConversation(
            context = null,
            id = id,
            onNextSummaryLoaded = { loadConversation(it) },
            onCleared = {
                mutableChatMessages.value = emptyList()
                mutableAttachedFiles.value = emptyList()
                mutableIsExecuting.value = false
                mutableActiveWorkingStatus.value = null
                refreshActiveQueuedMessages()
            },
            onLog = ::addLog
        )
    }
    fun deleteConversation(context: Context, id: String) {
        val projPath = conversationHistory.value.firstOrNull { it.id == id }?.projectPath ?: workspacePath.value
        cleanupDeletedConversationState(id)
        ProjectContextMemoryService.removeConversationMemory(context, id, projPath)
        conversationManagerDelegate.deleteConversation(
            context = context,
            id = id,
            onNextSummaryLoaded = { loadConversation(context, it) },
            onCleared = {
                mutableChatMessages.value = emptyList()
                mutableAttachedFiles.value = emptyList()
                mutableIsExecuting.value = false
                mutableActiveWorkingStatus.value = null
                refreshActiveQueuedMessages()
            },
            onLog = ::addLog
        )
    }
    fun deleteCurrentConversation(context: Context) {
        val currentId = activeConversationId.value
        val projPath = currentId?.let { id ->
            conversationHistory.value.firstOrNull { it.id == id }?.projectPath
        } ?: workspacePath.value
        if (currentId != null) {
            cleanupDeletedConversationState(currentId)
            ProjectContextMemoryService.removeConversationMemory(context, currentId, projPath)
        }
        conversationManagerDelegate.deleteCurrentConversation(
            context = context,
            onNextSummaryLoaded = { loadConversation(context, it) },
            onCleared = {
                mutableChatMessages.value = emptyList()
                mutableAttachedFiles.value = emptyList()
                mutableIsExecuting.value = false
                mutableActiveWorkingStatus.value = null
                refreshActiveQueuedMessages()
            },
            onLog = ::addLog
        )
    }
    fun archiveConversation(context: Context? = null) =
        conversationManagerDelegate.archiveConversation(context, mutableChatMessages.value, workspacePath.value)

    fun clearRepoInspection() = customizationInstallerDelegate.clearRepoInspection()
    fun toggleRepoSkillSelection(skillId: String) = customizationInstallerDelegate.toggleRepoSkillSelection(skillId)
    fun setAllRepoSkillsSelection(selectAll: Boolean) = customizationInstallerDelegate.setAllRepoSkillsSelection(selectAll)
    fun normalizeGitRepoUrl(rawUrl: String): Pair<String, String?> = customizationInstallerDelegate.normalizeGitRepoUrl(rawUrl)
    fun inspectRepoForSkills(context: Context, rawRepoUrl: String) = customizationInstallerDelegate.inspectRepoForSkills(context, rawRepoUrl, viewModelScope)
    fun installSkillViaTerminal(context: Context, skillItem: SkillCatalogueItem) =
        customizationInstallerDelegate.installSkillViaTerminal(context, skillItem, getBuiltinSkillsDir(context), viewModelScope, ::fetchLatestRepoCommitSha, ::registerTrackedCustomization, ::refreshSkills)
    fun installPluginViaTerminal(context: Context, pluginItem: SkillCatalogueItem) =
        customizationInstallerDelegate.installPluginViaTerminal(context, pluginItem, viewModelScope, ::fetchLatestRepoCommitSha, ::registerTrackedCustomization, ::refreshPlugins)
    fun updateCustomizationViaTerminal(context: Context, track: CustomizationRepoTrack) =
        customizationInstallerDelegate.updateCustomizationViaTerminal(context, track, viewModelScope, ::getTrackedCustomizations, ::saveTrackedCustomizations, ::refreshSkills, ::refreshPlugins)
    fun installCustomFromRepoViaTerminal(context: Context, rawRepoUrl: String, customName: String, subPath: String?, isPlugin: Boolean) =
        customizationInstallerDelegate.installCustomFromRepoViaTerminal(context, rawRepoUrl, customName, subPath, isPlugin, viewModelScope, ::fetchLatestRepoCommitSha, ::registerTrackedCustomization, ::refreshSkills, ::refreshPlugins)
    fun installSelectedRepoSkillsViaTerminal(context: Context, rawRepoUrl: String, selectedSkills: List<DiscoveredRepoSkill>) =
        customizationInstallerDelegate.installSelectedRepoSkillsViaTerminal(context, rawRepoUrl, selectedSkills, viewModelScope, ::fetchLatestRepoCommitSha, ::registerTrackedCustomization, ::refreshSkills)
    fun dismissInstallProgress() = customizationInstallerDelegate.dismissInstallProgress()

    fun getTrackedCustomizations(context: Context): Map<String, CustomizationRepoTrack> = customizationCatalogueDelegate.getTrackedCustomizations(context)
    fun saveTrackedCustomizations(context: Context, tracks: Map<String, CustomizationRepoTrack>) = customizationCatalogueDelegate.saveTrackedCustomizations(context, tracks)
    fun registerTrackedCustomization(context: Context, track: CustomizationRepoTrack) = customizationCatalogueDelegate.registerTrackedCustomization(context, track)
    fun unregisterTrackedCustomization(context: Context, id: String) = customizationCatalogueDelegate.unregisterTrackedCustomization(context, id)
    fun loadTrackedCustomizations(context: Context) = customizationCatalogueDelegate.loadTrackedCustomizations(context)
    fun fetchLatestRepoCommitSha(repoUrl: String, subPath: String? = null): String? = customizationCatalogueDelegate.fetchLatestRepoCommitSha(repoUrl, subPath)
    fun seedCatalogueTrackingIfInstalled(context: Context) = customizationCatalogueDelegate.seedCatalogueTrackingIfInstalled(context)
    fun checkForCustomizationUpdates(context: Context, force: Boolean = false) = customizationCatalogueDelegate.checkForCustomizationUpdates(context, viewModelScope, force)
    fun getGeminiConfigDir(context: Context): File = customizationCatalogueDelegate.getGeminiConfigDir(context)
    fun syncConfigBidirectional(context: Context) = customizationCatalogueDelegate.syncConfigBidirectional(context)
    fun syncConfigToRoot(context: Context) = customizationCatalogueDelegate.syncConfigToRoot(context)
    fun getBuiltinSkillsDir(context: Context): File = customizationCatalogueDelegate.getBuiltinSkillsDir(context)
    fun getInstalledSkills(context: Context): List<CustomizationItem> = customizationCatalogueDelegate.getInstalledSkills(context, workspacePath.value)
    fun refreshSkills(context: Context) = customizationCatalogueDelegate.refreshSkills(context, viewModelScope, workspacePath.value)
    fun installSkill(context: Context, name: String, description: String, content: String): Boolean = customizationCatalogueDelegate.installSkill(context, name, description, content, viewModelScope, ::addLog)
    fun uninstallSkill(context: Context, name: String): Boolean = customizationCatalogueDelegate.uninstallSkill(context, name, viewModelScope, ::addLog)
    fun getInstalledPlugins(context: Context): List<CustomizationItem> = customizationCatalogueDelegate.getInstalledPlugins(context)
    fun refreshPlugins(context: Context) = customizationCatalogueDelegate.refreshPlugins(context, viewModelScope)
    fun installPlugin(context: Context, name: String, description: String): Boolean = customizationCatalogueDelegate.installPlugin(context, name, description, viewModelScope, ::addLog)
    fun uninstallPlugin(context: Context, name: String): Boolean = customizationCatalogueDelegate.uninstallPlugin(context, name, viewModelScope, ::addLog)
    fun getAvailableSkillsCatalogue(): List<SkillCatalogueItem> = customizationCatalogueDelegate.getAvailableSkillsCatalogue()
    fun getDefaultSkillsCatalogue(): List<SkillCatalogueItem> = customizationCatalogueDelegate.getDefaultSkillsCatalogue()
    fun getAvailablePluginsCatalogue(): List<SkillCatalogueItem> = customizationCatalogueDelegate.getAvailablePluginsCatalogue()
    fun getDefaultPluginsCatalogue(): List<SkillCatalogueItem> = customizationCatalogueDelegate.getDefaultPluginsCatalogue()
    fun loadCachedCatalogue(context: Context) = customizationCatalogueDelegate.loadCachedCatalogue(context, viewModelScope)
    fun fetchRemoteCatalogue(context: Context, force: Boolean = false) = customizationCatalogueDelegate.fetchRemoteCatalogue(context, viewModelScope, force, ::addLog)
    fun getInstalledRules(context: Context): List<Pair<String, String>> = customizationCatalogueDelegate.getInstalledRules(context)
    fun installPluginFromCatalogueAsync(context: Context, pluginId: String, onComplete: (Boolean) -> Unit) = customizationCatalogueDelegate.installPluginFromCatalogueAsync(context, pluginId, viewModelScope, ::addLog, onComplete)
    fun installSkillFromCatalogueAsync(context: Context, skillId: String, onComplete: (Boolean) -> Unit) = customizationCatalogueDelegate.installSkillFromCatalogueAsync(context, skillId, viewModelScope, ::addLog, onComplete)
    fun installSkillFromCatalogue(context: Context, skillId: String): Boolean {
        installSkillFromCatalogueAsync(context, skillId) {}
        return true
    }
    fun installPluginFromCatalogue(context: Context, pluginId: String): Boolean {
        installPluginFromCatalogueAsync(context, pluginId) {}
        return true
    }
    fun calculateTokenUsage(context: Context): TokenUsageStats = customizationCatalogueDelegate.calculateTokenUsage(context)
    private val mutableOpenTerminalRequest = MutableStateFlow<String?>(null)
    val openTerminalRequest: StateFlow<String?> = mutableOpenTerminalRequest.asStateFlow()

    fun requestOpenTerminal(cmd: String? = null) {
        mutableOpenTerminalRequest.value = cmd ?: ""
    }

    fun consumeOpenTerminalRequest() {
        mutableOpenTerminalRequest.value = null
    }

    val coreUpdateState = MutableStateFlow(CoreEngineUpdateState())

    val otaState = MutableStateFlow<AppUpdateState>(AppUpdateState.Idle)

    fun checkForOtaUpdates(context: Context, isManualCheck: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            val newState = CoreUpdateDelegate.checkForOtaUpdates(context, isManualCheck)
            if (newState != null) {
                otaState.value = newState
            }
        }
    }

    fun startOtaDownload(context: Context, info: UpdateChecker.UpdateInfo) {
        otaState.value = AppUpdateState.Downloading(0)
        viewModelScope.launch(Dispatchers.IO) {
            CoreUpdateDelegate.startOtaDownload(context, info) { state ->
                otaState.value = state
            }
        }
    }

    fun dismissOtaUpdate() {
        otaState.value = AppUpdateState.Idle
    }

    fun checkForCoreEngineUpdate(context: Context, force: Boolean = false) {
        val current = CoreUpdateManager.getCurrentVersion(context)
        coreUpdateState.value = coreUpdateState.value.copy(
            isChecking = true,
            currentVersion = current,
            error = null
        )
        viewModelScope.launch(Dispatchers.IO) {
            val updated = CoreUpdateDelegate.checkForCoreEngineUpdate(context, force, coreUpdateState.value)
            if (updated != null) {
                coreUpdateState.value = updated
            } else {
                coreUpdateState.value = coreUpdateState.value.copy(isChecking = false)
            }
        }
    }

    fun applyCoreEngineUpdate(context: Context) {
        val state = coreUpdateState.value
        val latestVer = state.latestVersion ?: return
        val url = state.downloadUrl ?: return

        val initialLines = listOf(
            TerminalLine(text = "$ " + context.getString(R.string.core_update_cmd_title), isCommand = true),
            TerminalLine(text = context.getString(R.string.core_update_checking))
        )
        customizationInstallerDelegate.setActiveInstallProgressDirect(CustomizationInstallProgress(
            title = context.getString(R.string.core_update_dialog_title),
            command = "agy-upgrade core ($latestVer)",
            lines = initialLines,
            isRunning = true
        ))

        viewModelScope.launch(Dispatchers.IO) {
            val outputLines = mutableListOf<TerminalLine>().apply { addAll(initialLines) }
            CoreUpdateDelegate.applyCoreEngineUpdate(
                context = context,
                state = state,
                onOutputLine = { line ->
                    synchronized(outputLines) { outputLines.add(line) }
                    customizationInstallerDelegate.setActiveInstallProgressDirect(activeInstallProgress.value?.copy(
                        lines = outputLines.toList()
                    ))
                },
                onSuccess = { newVer ->
                    coreUpdateState.value = coreUpdateState.value.copy(
                        currentVersion = newVer,
                        isUpdateAvailable = false,
                        latestVersion = newVer
                    )
                    customizationInstallerDelegate.setActiveInstallProgressDirect(activeInstallProgress.value?.copy(
                        lines = outputLines.toList(),
                        isRunning = false,
                        isSuccess = true
                    ))
                    if (engineStatus.value.isRunning) {
                        restartCoreService(context)
                    }
                },
                onError = { err ->
                    customizationInstallerDelegate.setActiveInstallProgressDirect(activeInstallProgress.value?.copy(
                        lines = outputLines.toList(),
                        isRunning = false,
                        isSuccess = false
                    ))
                }
            )
        }
    }

    fun bootEngine(context: Context, onReady: () -> Unit) {
        viewModelScope.launch {
            mutableIsBooting.value = true
            mutableBootError.value = null
            mutableSetupProgress.value = 0.05f
            loadPreferences(context)

            mutableBootStatusText.value = "Checking Linux userspace bootstrap..."
            addLog("Boot", "Checking Linux userspace installation...")

            val installOk = BootstrapInstaller.installIfNeeded(context) { step, progress ->
                mutableBootStatusText.value = step
                mutableSetupProgress.value = progress
                addLog("Setup", step)
            }

            if (!installOk) {
                val detail = BootstrapInstaller.lastStackTrace
                    ?: BootstrapInstaller.lastError
                    ?: "Failed to extract bootstrap. Please ensure device internal storage is sufficient."
                mutableBootError.value = BootstrapInstaller.lastError ?: "Failed to extract Linux bootstrap & engine."
                mutableBootErrorDetail.value = detail
                addLog("Boot", "Bootstrap installation failed: $detail", isError = true)
                mutableIsBooting.value = false
                return@launch
            }

            mutableSetupProgress.value = 0.90f
            mutableBootStatusText.value = "Starting Antigravity Core Service..."
            addLog("Boot", "Launching CoreServerService (port 45158 & 45161)...")
            startCoreService(context)

            delay(100)
            asyncStartupLoadJob?.join()
            mutableSetupProgress.value = 1.0f
            mutableBootStatusText.value = "Antigravity ready"
            addLog("Boot", "Antigravity ready")
            mutableIsBooting.value = false
            onReady()
            resumeInterruptedTurnsIfNeeded(context)
        }
    }

    private fun initForHeadlessRecovery(context: Context) {
        val appContext = context.applicationContext ?: context
        cachedAppContext = appContext
        settingsPreferencesDelegate.loadPreferences(
            context = appContext,
            onCliModelsDecoded = { mutableCliModels.value = it },
            onWorkspaceLoaded = { projectWorkspaceDelegate.setWorkspacePathDirect(it) }
        )
        val loadedCliMap = ConversationPersistence.loadCliSessionMap(appContext)
        if (loadedCliMap.isNotEmpty()) {
            convIdToCliSessionId.putAll(loadedCliMap)
        }
        loadConversationHistory(appContext)
    }

    fun resumeInterruptedTurnsIfNeeded(context: Context) {
        val appContext = context.applicationContext ?: context
        AntigravityApp.getApplicationScope(appContext).launch(Dispatchers.IO) {
            val claimed = TurnRecoveryManager.claimRecoverableTurns(appContext) { convId ->
                isConversationExecuting(convId)
            }
            if (claimed.isEmpty()) return@launch
            dispatchClaimedRecoveries(appContext, claimed)
        }
    }

    private fun dispatchClaimedRecoveries(appContext: Context, records: List<RecoveryRecord>) {
        for (rec in records) {
            if (isConversationExecuting(rec.convId)) continue
            if (!rec.cliSessionId.isNullOrBlank()) {
                convIdToCliSessionId.putIfAbsent(rec.convId, rec.cliSessionId)
            }
            // Finalize any leftover SENDING message on disk so ProjectContextMemory triggers recovery summary cleanly.
            val normalized = loadMessagesForConversation(appContext, rec.convId)
            conversationLiveMessages[rec.convId] = normalized
            if (activeConversationId.value == rec.convId) {
                mutableChatMessages.value = normalized
            }
            addLog(
                "Recovery",
                "Auto-resuming interrupted task (conv=${rec.convId}, attempt=${rec.autoResumeCount}/${TurnRecoveryManager.MAX_AUTO_RESUME_ATTEMPTS})"
            )
            dispatchMessageForConversation(
                context = appContext,
                targetConvId = rec.convId,
                content = "continue",
                currentAttachments = emptyList()
            )
        }
    }

    fun startCoreService(context: Context) {
        CoreServerService.startService(context)
        mutableEngineStatus.update { it.copy(isRunning = true) }
        addLog("Engine", "Core Server started")
    }

    fun stopCoreService(context: Context) {
        CoreServerService.stopService(context)
        mutableEngineStatus.update { it.copy(isRunning = false) }
        addLog("Engine", "Core Server stopped")
    }

    fun restartCoreService(context: Context) {
        viewModelScope.launch {
            addLog("Engine", "Restarting Core Server...")
            stopCoreService(context)
            delay(500)
            startCoreService(context)
        }
    }

    fun addLog(tag: String, message: String, isError: Boolean = false) {
        AppLogger.log(tag, message, isError)
    }

    fun clearLogs() {
        mutableExecutionLogs.value = emptyList()
    }

    fun copyLogsToClipboard(context: Context) {
        val logs = mutableExecutionLogs.value
        val logText = if (logs.isEmpty()) {
            context.getString(R.string.settings_logs_empty)
        } else {
            logs.joinToString("\n") { "[${it.formattedTime}] [${it.tag}] ${it.message}" }
        }
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = ClipData.newPlainText("Terminal Logs", logText)
        clipboard.setPrimaryClip(clip)
        Toast.makeText(context, context.getString(R.string.splash_logs_copied), Toast.LENGTH_SHORT).show()
    }

    fun exportLogsToFile(context: Context) {
        viewModelScope.launch {
            try {
                val logs = mutableExecutionLogs.value
                val logDir = File(context.filesDir, "logs").apply { mkdirs() }
                val logFile = File(logDir, "execution_${System.currentTimeMillis()}.log")
                val logText = logs.joinToString("\n") { "[${it.formattedTime}] [${it.tag}] ${it.message}" }
                logFile.writeText(logText, Charsets.UTF_8)
                Toast.makeText(context, "Logs exported: ${logFile.name}", Toast.LENGTH_SHORT).show()
                addLog("Log", "Exported logs to ${logFile.absolutePath}")
            } catch (e: Exception) {
                addLog("Log", "Failed to export logs: ${e.message}", isError = true)
            }
        }
    }

    fun addAttachment(context: Context, uri: Uri): Boolean {
        if (mutableAttachedFiles.value.size >= 5) {
            return false
        }
        try {
            var name = "file_${System.currentTimeMillis()}"
            var size = 0L
            val cursor = context.contentResolver.query(uri, null, null, null, null)
            cursor?.use {
                if (it.moveToFirst()) {
                    val nameIndex = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIndex = it.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIndex != -1) name = it.getString(nameIndex)
                    if (sizeIndex != -1) size = it.getLong(sizeIndex)
                }
            }
            val mimeType = context.contentResolver.getType(uri) ?: "application/octet-stream"

            val uploadsDir = File(context.filesDir, "uploads").apply { mkdirs() }
            uploadsDir.setReadable(true, false)
            uploadsDir.setExecutable(true, false)
            try { android.system.Os.chmod(uploadsDir.absolutePath, 493) } catch (e: Exception) {}

            val safeName = name.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val targetFile = File(uploadsDir, "${System.currentTimeMillis()}_$safeName")
            context.contentResolver.openInputStream(uri)?.use { input ->
                targetFile.outputStream().use { output -> input.copyTo(output) }
            }
            targetFile.setReadable(true, false)
            try { android.system.Os.chmod(targetFile.absolutePath, 420) } catch (e: Exception) {}

            val file = AttachedFile(
                id = UUID.randomUUID().toString(),
                uri = uri,
                name = name,
                sizeBytes = if (size > 0L) size else targetFile.length(),
                mimeType = mimeType,
                localPath = targetFile.absolutePath
            )
            mutableAttachedFiles.update { if (it.size < 5) it + file else it }
            addLog("Chat", "Attached file: $name (${file.formattedSize})")
            return true
        } catch (e: Exception) {
            addLog("Chat", "Error attaching file: ${e.message}", isError = true)
            return false
        }
    }

    fun removeAttachment(file: AttachedFile) {
        file.localPath?.let { path ->
            runCatching {
                val f = File(path)
                if (f.exists() && f.parentFile?.name == "uploads") {
                    f.delete()
                }
            }
        }
        mutableAttachedFiles.update { it.filter { item -> item.id != file.id } }
    }

    fun showModelSelector() {
        mutableShowModelSelector.value = true
    }

    fun dismissModelSelector() {
        mutableShowModelSelector.value = false
    }

    fun showUsageLimitsDialog() {
        mutableShowUsageLimitsDialog.value = true
    }

    fun dismissUsageLimitsDialog() {
        mutableShowUsageLimitsDialog.value = false
    }

    fun openChangelogDialog(context: Context, forceRefresh: Boolean = false) {
        mutableShowChangelogDialog.value = true
        if (!forceRefresh && !mutableChangelogText.value.isNullOrBlank()) return
        if (mutableIsChangelogLoading.value) return
        viewModelScope.launch(Dispatchers.IO) {
            mutableIsChangelogLoading.value = true
            try {
                val res = runAgyCapture(context, listOf("changelog"), 15_000L)
                val body = res?.second?.trim().orEmpty()
                mutableChangelogText.value = if (body.isNotEmpty()) {
                    body
                } else {
                    "Could not load changelog from `agy changelog`. Ensure the core engine is installed."
                }
            } catch (e: Exception) {
                mutableChangelogText.value = "Failed to load changelog: ${e.message}"
            } finally {
                mutableIsChangelogLoading.value = false
            }
        }
    }

    fun dismissChangelogDialog() {
        mutableShowChangelogDialog.value = false
    }

    fun refreshRemoteControlStatus(context: Context) {
        runRemoteControlSubcommand(context, "status")
    }

    fun startRemoteControl(context: Context) {
        runRemoteControlSubcommand(context, "start")
    }

    fun stopRemoteControl(context: Context) {
        runRemoteControlSubcommand(context, "stop")
    }

    private fun runRemoteControlSubcommand(context: Context, subcommand: String) {
        if (mutableIsRemoteControlBusy.value) return
        viewModelScope.launch(Dispatchers.IO) {
            mutableIsRemoteControlBusy.value = true
            try {
                val sb = StringBuilder()
                val exit = withTimeoutOrNull(15_000L) {
                    EngineExecutor.executeAgy(context, listOf("remote-control", subcommand)) { line, _ ->
                        if (line.isNotBlank()) sb.appendLine(line)
                    }
                }
                val output = sb.toString().trim()
                mutableRemoteControlStatus.value = when {
                    output.isNotEmpty() -> output
                    exit == null -> "Timed out running `agy remote-control $subcommand`"
                    else -> "Command exited with code $exit"
                }
                addLog("RemoteControl", "`agy remote-control $subcommand`: ${mutableRemoteControlStatus.value}")
            } catch (e: Exception) {
                mutableRemoteControlStatus.value = "Error: ${e.message}"
            } finally {
                mutableIsRemoteControlBusy.value = false
            }
        }
    }

    fun queueMessage(
        content: String,
        attachments: List<AttachedFile> = emptyList(),
        conversationId: String? = activeConversationId.value,
        insertFront: Boolean = false
    ) {
        if (content.isBlank() && attachments.isEmpty()) return
        val targetConvId = conversationId?.takeIf { it.isNotBlank() }
            ?: executingConversations.entries.firstOrNull { it.value }?.key
            ?: return
        val item = QueuedMessage(
            content = content.trim(),
            attachments = attachments,
            conversationId = targetConvId
        )
        conversationQueuedMessages.compute(targetConvId) { _, existing ->
            val current = existing.orEmpty()
            if (insertFront) listOf(item) + current else current + item
        }
        refreshActiveQueuedMessages()
    }

    fun addRunningTask(name: String, command: String): RunningTask {
        val task = RunningTask(name = name, command = command)
        mutableRunningTasks.update { it + task }
        return task
    }

    fun removeRunningTask(id: String) {
        mutableRunningTasks.update { list -> list.filter { it.id != id } }
    }

    fun stopRunningTask(id: String) {
        removeRunningTask(id)
        if (mutableRunningTasks.value.isEmpty()) {
            stopAiExecution()
        }
    }

    fun addRunningSubagent(subagent: RunningSubagent) {
        mutableRunningSubagents.update { list ->
            val idx = list.indexOfFirst { it.id == subagent.id || (it.conversationId != null && it.conversationId == subagent.conversationId) }
            if (idx >= 0) {
                list.toMutableList().apply { set(idx, subagent) }
            } else {
                list + subagent
            }
        }
    }

    fun completeSubagent(convIdOrId: String) {
        mutableRunningSubagents.update { list ->
            list.map { if (it.conversationId == convIdOrId || it.id == convIdOrId) it.copy(isRunning = false) else it }
        }
    }

    fun removeRunningSubagent(id: String) {
        mutableRunningSubagents.update { list -> list.filter { it.id != id && it.conversationId != id } }
    }

    fun stopSubagent(id: String) {
        val target = runningSubagents.value.firstOrNull { it.id == id || it.conversationId == id }
        val convId = target?.conversationId ?: id
        if (target?.isRunning == true) {
            EngineExecutor.cancelAcpSession(convId)
            activeExecutionJobs.remove(convId)?.cancel()
            executingConversations.remove(convId)
            completeSubagent(id)
            addLog("Subagent", "Stopped subagent session: ${target.role.ifBlank { id }}")
        } else {
            removeRunningSubagent(id)
        }
    }

    fun sendFollowUpToSubagent(context: Context, subagent: RunningSubagent, prompt: String) {
        val clean = prompt.trim()
        if (clean.isEmpty()) return
        val convId = subagent.conversationId
        if (!convId.isNullOrBlank()) {
            if (EngineExecutor.hasAcpSession(convId)) {
                val ok = EngineExecutor.steerAcpTurn(convId, clean)
                if (ok) {
                    addLog("Subagent", "Steered follow-up into running subagent ${subagent.role}")
                    return
                }
            }
            val currentActive = activeConversationId.value
            openSubagentAsActiveConversation(context, subagent)
            sendMessage(context, clean)
            if (!currentActive.isNullOrBlank() && currentActive != convId) {
                addLog("Subagent", "Dispatched follow-up to subagent conversation $convId")
            }
        } else {
            val prefix = if (subagent.role.isNotBlank()) "[Follow-up for ${subagent.role}] " else ""
            sendMessage(context, "$prefix$clean")
        }
    }

    fun loadSubagentMessages(context: Context, convId: String?): List<ChatMessage> {
        if (convId.isNullOrBlank()) return emptyList()
        val persisted = ConversationPersistence.loadMessagesForConversation(context, convId)
        if (persisted.isNotEmpty()) return persisted
        return TranscriptTurnParser.parseTranscriptToMessages(context, convId)
    }

    fun openSubagentAsActiveConversation(context: Context, subagent: RunningSubagent) {
        val convId = subagent.conversationId ?: subagent.id
        val title = subagent.role.ifEmpty { subagent.typeName.ifEmpty { context.getString(R.string.subagent_default_title) } }
        val summary = ConversationSummary(
            id = convId,
            title = title,
            timestamp = System.currentTimeMillis(),
            messageCount = 1,
            isPinned = false,
            projectPath = workspacePath.value
        )
        val history = ConversationPersistence.loadConversationHistory(context)
        if (history.none { it.id == convId }) {
            ConversationPersistence.saveConversationHistory(context, listOf(summary) + history)
        }
        loadConversation(context, summary)
    }

    fun forkConversation(context: Context, summaryId: String? = activeConversationId.value) {
        val targetId = summaryId ?: return
        val sourceMessages = if (targetId == activeConversationId.value) {
            mutableChatMessages.value
        } else {
            loadMessagesForConversation(context, targetId)
        }
        val baseTitle = conversationHistory.value.firstOrNull { it.id == targetId }?.title ?: conversationTitle.value
        val newId = UUID.randomUUID().toString()
        val forkedTitle = "$baseTitle (Fork)"
        val newSummary = ConversationSummary(
            id = newId,
            title = forkedTitle,
            timestamp = System.currentTimeMillis(),
            messageCount = sourceMessages.size,
            isPinned = false,
            projectPath = workspacePath.value
        )
        saveMessagesForConversation(context, newId, sourceMessages)
        conversationManagerDelegate.updateConversationHistoryDirect { list -> listOf(newSummary) + list }
        saveConversationHistory(context)
        loadConversation(context, newSummary)
        addLog("Chat", "Forked conversation '$baseTitle' -> '$forkedTitle'")
        Toast.makeText(context, "Conversation forked", Toast.LENGTH_SHORT).show()
    }

    fun exportConversationMarkdown(context: Context, summaryId: String? = activeConversationId.value): String {
        val targetId = summaryId ?: ""
        val msgs = if (targetId == activeConversationId.value || targetId.isBlank()) {
            mutableChatMessages.value
        } else {
            loadMessagesForConversation(context, targetId)
        }
        val title = conversationHistory.value.firstOrNull { it.id == targetId }?.title ?: conversationTitle.value
        return buildString {
            appendLine("# $title")
            appendLine()
            msgs.forEach { m ->
                val who = when (m.role) {
                    MessageRole.USER -> "User"
                    MessageRole.ASSISTANT -> "Assistant"
                    MessageRole.SYSTEM -> "System"
                }
                appendLine("## $who (${m.formattedTime})")
                if (!m.thinking.isNullOrBlank()) {
                    appendLine("<details><summary>Thought</summary>\n\n${m.thinking}\n\n</details>\n")
                }
                if (m.content.isNotBlank()) {
                    appendLine(m.content)
                }
                appendLine()
            }
        }
    }

    fun exportConversationJson(context: Context, summaryId: String? = activeConversationId.value): String {
        val targetId = summaryId ?: ""
        val msgs = if (targetId == activeConversationId.value || targetId.isBlank()) {
            mutableChatMessages.value
        } else {
            loadMessagesForConversation(context, targetId)
        }
        val title = conversationHistory.value.firstOrNull { it.id == targetId }?.title ?: conversationTitle.value
        val arr = org.json.JSONArray()
        msgs.forEach { m ->
            arr.put(org.json.JSONObject().apply {
                put("id", m.id)
                put("role", m.role.name)
                put("content", m.content)
                put("timestamp", m.timestamp)
                if (!m.thinking.isNullOrBlank()) put("thinking", m.thinking)
            })
        }
        return org.json.JSONObject().apply {
            put("title", title)
            put("messages", arr)
        }.toString(2)
    }

    fun getMentionSuggestions(query: String): List<MentionSuggestion> {
        val q = query.trim().lowercase()
        val out = mutableListOf<MentionSuggestion>()
        for (path in getWorkspaceFiles(query).take(8)) {
            out.add(MentionSuggestion(token = path, category = "File", subtitle = "Workspace file", isFile = true))
        }
        conversationHistory.value.filter { q.isEmpty() || it.title.lowercase().contains(q) }.take(4).forEach { convo ->
            val slug = convo.title.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(28).ifBlank { convo.id.take(8) }
            out.add(MentionSuggestion(token = "conversation:$slug", category = "Conversation", subtitle = convo.title))
        }
        installedRulesList.value.filter { q.isEmpty() || it.name.lowercase().contains(q) }.take(4).forEach { r ->
            out.add(MentionSuggestion(token = "rule:${r.name}", category = "Rule", subtitle = r.filePath))
        }
        mcpServers.value.filter { it.isEnabled && (q.isEmpty() || it.name.lowercase().contains(q)) }.take(4).forEach { m ->
            out.add(MentionSuggestion(token = "mcp:${m.name}", category = "MCP", subtitle = m.displayTarget))
        }
        customAgents.value.filter { q.isEmpty() || it.name.lowercase().contains(q) }.take(4).forEach { a ->
            out.add(MentionSuggestion(token = "agent:${a.name}", category = "Agent", subtitle = a.description))
        }
        if (q.isEmpty() || "terminal".contains(q)) {
            out.add(MentionSuggestion(token = "terminal", category = "Terminal", subtitle = "Include recent terminal output"))
        }
        return out
    }

    fun addScheduledTask(
        context: Context,
        name: String,
        actionText: String,
        isAiPrompt: Boolean,
        triggerType: String,
        triggerValue: String,
        wakeApp: Boolean,
        onComplete: (Boolean, String) -> Unit = { _, _ -> }
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val args = mutableListOf("task", "add", "--name", name)
            if (isAiPrompt) {
                args.add("--prompt"); args.add(actionText)
            } else {
                args.add("--command"); args.add(actionText)
            }
            if (workspacePath.value.isNotBlank()) {
                args.add("--project"); args.add(workspacePath.value)
            }
            when (triggerType) {
                "cron" -> { args.add("--cron"); args.add(triggerValue) }
                "delay" -> { args.add("--delay"); args.add(triggerValue) }
                "watch-file" -> { args.add("--watch-file"); args.add(triggerValue) }
                else -> { args.add("--interval"); args.add(triggerValue) }
            }
            if (wakeApp) args.add("--wake-app")
            args.add("--json")
            val (ok, msg) = runDaemonCliCommand(context, args)
            loadDaemonTasks(context)
            withContext(Dispatchers.Main) { onComplete(ok, msg) }
        }
    }

    fun runScheduledTaskAction(context: Context, subcommand: String, taskId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            runDaemonCliCommand(context, listOf("task", subcommand, taskId, "--json"))
            loadDaemonTasks(context)
        }
    }

    private fun runDaemonCliCommand(context: Context, daemonArgs: List<String>): Pair<Boolean, String> {
        val daemonBin = File(context.filesDir, "usr/bin/agy-daemon")
        val pyBin = File(context.filesDir, "usr/bin/python3")
        if (!daemonBin.exists()) return Pair(false, "agy-daemon not installed")
        return try {
            val cmd = if (pyBin.canExecute()) listOf(pyBin.absolutePath, daemonBin.absolutePath) + daemonArgs
            else listOf(daemonBin.absolutePath) + daemonArgs
            val pb = ProcessBuilder(cmd).redirectErrorStream(true)
            pb.environment()["HOME"] = File(context.filesDir, "home").absolutePath
            pb.environment()["PREFIX"] = File(context.filesDir, "usr").absolutePath
            val p = pb.start()
            val out = p.inputStream.bufferedReader().use { it.readText() }.trim()
            val code = p.waitFor()
            Pair(code == 0, out)
        } catch (e: Exception) {
            Pair(false, e.message ?: "Failed")
        }
    }

    fun pasteClipboardAttachment(context: Context): Boolean {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
        val clip = cm.primaryClip ?: return false
        if (clip.itemCount <= 0) return false
        val item = clip.getItemAt(0)
        val uri = item.uri
        if (uri != null) {
            addAttachment(context, uri)
            return true
        }
        val txt = item.text?.toString()
        if (!txt.isNullOrBlank()) {
            mutablePendingInputText.value = txt
            return true
        }
        return false
    }

    fun loadDaemonTasks(context: Context) {
        viewModelScope.launch(Dispatchers.IO) {
            val tasks = mutableListOf<DaemonTask>()
            val candidates = listOf(
                File(context.filesDir, ".gemini/antigravity-app/daemon/tasks.json"),
                File(context.filesDir, "home/.gemini/antigravity-app/daemon/tasks.json")
            )
            for (file in candidates) {
                if (file.exists() && file.isFile) {
                    try {
                        val text = file.readText()
                        val array = org.json.JSONArray(text)
                        for (i in 0 until array.length()) {
                            val obj = array.getJSONObject(i)
                            tasks.add(
                                DaemonTask(
                                    id = obj.optString("id", "task_$i"),
                                    name = obj.optString("name", obj.optString("id", "Task")),
                                    command = obj.optString("command", obj.optString("prompt", "")),
                                    triggerType = obj.optString("trigger_type", "interval"),
                                    intervalSec = obj.optInt("interval", 0),
                                    cron = obj.optString("cron", ""),
                                    enabled = obj.optBoolean("enabled", true),
                                    lastStatus = obj.optString("last_status", "idle")
                                )
                            )
                        }
                        break
                    } catch (e: Exception) {

                    }
                }
            }
            mutableDaemonTasks.value = tasks
        }
    }

    fun removeQueuedMessage(id: String) {
        for (convKey in conversationQueuedMessages.keys.toList()) {
            conversationQueuedMessages.computeIfPresent(convKey) { _, list ->
                val filtered = list.filter { it.id != id }
                filtered.takeIf { it.isNotEmpty() }
            }
        }
        refreshActiveQueuedMessages()
    }

    fun editQueuedMessage(id: String): QueuedMessage? {
        val item = conversationQueuedMessages.values.flatten().find { it.id == id } ?: return null
        removeQueuedMessage(id)
        if (item.attachments.isNotEmpty()) {
            mutableAttachedFiles.update { it + item.attachments }
        }
        return item
    }

    fun processQueuedMessageNow(context: Context, id: String) {
        val item = conversationQueuedMessages.values.flatten().find { it.id == id } ?: return
        val targetConvId = item.conversationId.ifBlank { activeConversationId.value ?: "" }
        if (targetConvId.isNotBlank() && isConversationExecuting(targetConvId)) {
            val isShellRunning = activeTurnStates[targetConvId]?.isShellCommand == true
            if (!isShellRunning) {
                removeQueuedMessage(id)
                enqueueLiveFollowUp(context, targetConvId, item.content, item.attachments)
                return
            }
            conversationQueuedMessages.compute(targetConvId) { _, existing ->
                val list = existing.orEmpty()
                val rest = list.filter { it.id != id }
                listOf(item.copy(conversationId = targetConvId)) + rest
            }
            immediateSteerConversations[targetConvId] = true
            refreshActiveQueuedMessages()
            addLog("Chat", "Prioritized queued follow-up for next step without interrupting current reply (conv=$targetConvId)")
            return
        }
        removeQueuedMessage(id)
        dispatchMessageForConversation(
            context = context,
            targetConvId = targetConvId.ifBlank { null },
            content = item.content,
            currentAttachments = item.attachments
        )
    }

    fun processNextQueuedMessage(context: Context, convId: String? = activeConversationId.value) {
        val targetConvId = convId?.takeIf { it.isNotBlank() } ?: return
        if (isConversationExecuting(targetConvId)) return
        var nextItem: QueuedMessage? = null
        conversationQueuedMessages.compute(targetConvId) { _, existing ->
            val list = existing.orEmpty()
            if (list.isEmpty()) {
                null
            } else {
                nextItem = list.first()
                list.drop(1).takeIf { it.isNotEmpty() }
            }
        }
        refreshActiveQueuedMessages()
        val next = nextItem ?: return
        dispatchMessageForConversation(
            context = context,
            targetConvId = targetConvId,
            content = next.content,
            currentAttachments = next.attachments
        )
    }

    fun getWorkspaceFiles(query: String = ""): List<String> {
        val rootPath = workspacePath.value
        val rootDir = if (!rootPath.isNullOrEmpty()) File(rootPath) else null
        val result = mutableListOf<String>()

        if (rootDir != null && rootDir.exists() && rootDir.isDirectory) {
            try {
                fun scan(dir: File, depth: Int) {
                    if (depth > 4 || result.size > 50) return
                    dir.listFiles()?.forEach { file ->
                        if (file.name.startsWith(".") || file.name == "build" || file.name == "node_modules" || file.name == ".git") return@forEach
                        val relPath = file.relativeTo(rootDir).path
                        if (query.isBlank() || relPath.contains(query, ignoreCase = true) || file.name.contains(query, ignoreCase = true)) {
                            result.add(relPath)
                        }
                        if (file.isDirectory) scan(file, depth + 1)
                    }
                }
                scan(rootDir, 0)
            } catch (e: Exception) {}
        }
        if (result.isEmpty()) {
            listOf("README.md", "build.gradle.kts", "AndroidManifest.xml", "settings.gradle.kts", "package.json").forEach {
                if (query.isBlank() || it.contains(query, ignoreCase = true)) result.add(it)
            }
        }
        return result.take(15)
    }

    private val mutableSlashActions = MutableStateFlow<List<SlashAction>>(SYSTEM_SLASH_COMMANDS)
    val slashActions: StateFlow<List<SlashAction>> = mutableSlashActions.asStateFlow()
    private var slashRefreshJob: Job? = null

    fun refreshCliSlashCommands(context: Context) {
        if (slashRefreshJob?.isActive == true) return
        slashRefreshJob = viewModelScope.launch(Dispatchers.IO) {
            try {

                val skills = getInstalledSkills(context).map {
                    SlashAction(
                        cmd = it.name.lowercase().trimStart('/'),
                        descText = it.description.ifBlank { null },
                        category = if (it.isBuiltIn) "Built-in Skill" else "Skill"
                    )
                }

                val workflows = getDiscoveredWorkflows(context)

                val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val cached = loadCachedSlashCommands(prefs)
                val cachedVersion = prefs.getString(KEY_CLI_SLASH_VERSION, null)

                var cliCommands = cached
                if (!EngineExecutor.isAgyRunning() && !mutableIsExecuting.value) {
                    val version = runAgyCapture(context, listOf("--version"), 10_000L)
                        ?.second?.lines()?.firstOrNull { it.isNotBlank() }?.trim()

                    if (version != null && (version != cachedVersion || cached.isEmpty())) {
                        val help = runAgyCapture(context, listOf("--help"), 15_000L)
                        val parsed = help?.second?.let { SlashCommandParser.parse(it) } ?: emptyList()
                        if (parsed.isNotEmpty()) {
                            saveCachedSlashCommands(prefs, parsed, version)
                            cliCommands = parsed
                        }
                    }
                }

                val allActions = mergeDynamicSlashActions(
                    systemCommands = SYSTEM_SLASH_COMMANDS,
                    cliCommands = cliCommands,
                    skills = skills,
                    workflows = workflows
                )

                mutableSlashActions.value = allActions
                addLog("Slash", "Loaded dynamic slash menu (${allActions.size} actions: ${skills.size} skills, ${workflows.size} workflows, ${cliCommands.size} CLI)")
            } catch (e: Exception) {
                try {
                    val fallbackSkills = getInstalledSkills(context).map {
                        SlashAction(it.name.lowercase().trimStart('/'), it.description.ifBlank { null }, "Skill")
                    }
                    mutableSlashActions.value = mergeDynamicSlashActions(
                        systemCommands = SYSTEM_SLASH_COMMANDS,
                        cliCommands = emptyList(),
                        skills = fallbackSkills,
                        workflows = emptyList()
                    )
                } catch (e: Exception) {}
                addLog("Slash", "Failed to load slash menu: ${e.message}", isError = true)
            }
        }
    }

    private fun getDiscoveredWorkflows(context: Context): List<SlashAction> {
        val list = mutableListOf<SlashAction>()
        val seen = mutableSetOf<String>()
        val configDir = getGeminiConfigDir(context)
        val dirs = mutableListOf(
            File(configDir, "workflows"),
            File(context.filesDir, ".gemini/config/workflows"),
            File(context.filesDir, "home/.gemini/config/workflows")
        )
        val wsPath = workspacePath.value
        if (!wsPath.isNullOrBlank()) {
            val wsDir = File(wsPath)
            dirs.add(File(wsDir, ".gemini/workflows"))
            dirs.add(File(wsDir, ".agents/workflows"))
            dirs.add(File(wsDir, ".agent/workflows"))
            dirs.add(File(wsDir, "workflows"))
        }
        for (dir in dirs) {
            if (dir.isDirectory) {
                dir.listFiles()?.filter { it.isFile && (it.extension == "md" || it.extension == "prompt" || it.extension == "yaml") }?.forEach { f ->
                    val name = f.nameWithoutExtension.lowercase()
                    if (!seen.contains(name)) {
                        seen.add(name)
                        var desc = "Workflow from ${f.name}"
                        try {
                            val firstLine = f.readLines().firstOrNull { it.isNotBlank() && !it.startsWith("---") && !it.startsWith("#") }
                            if (!firstLine.isNullOrBlank()) desc = firstLine.trim()
                        } catch (e: Exception) {}
                        list.add(SlashAction(name, desc, "Workflow"))
                    }
                }
            }
        }
        return list
    }

    private suspend fun runAgyCapture(
        context: Context,
        args: List<String>,
        timeoutMs: Long,
    ): Pair<Int, String>? {
        val sb = StringBuilder()
        val wsDir = run {
            val currentWorkspace = workspacePath.value
            val dir = if (!currentWorkspace.isNullOrBlank()) File(currentWorkspace) else null
            if (dir != null && dir.exists() && dir.isDirectory) dir else null
        }
        val exit = withTimeoutOrNull(timeoutMs) {
            EngineExecutor.executeAgy(context, args, workingDir = wsDir) { line, isErr ->
                sb.appendLine(line)
            }
        } ?: return null
        if (exit != 0) return null
        return exit to sb.toString()
    }

    private fun loadCachedSlashCommands(
        prefs: SharedPreferences,
    ): List<CliSlashCommand> {
        val raw = prefs.getString(KEY_CLI_SLASH_COMMANDS, null) ?: return emptyList()
        val out = ArrayList<CliSlashCommand>()
        for (line in raw.lines()) {
            if (line.isBlank()) continue
            val tab = line.indexOf('\t')
            if (tab <= 0) continue
            out.add(CliSlashCommand(line.substring(0, tab), line.substring(tab + 1)))
        }
        return out
    }

    private fun saveCachedSlashCommands(
        prefs: SharedPreferences,
        commands: List<CliSlashCommand>,
        version: String?,
    ) {
        val text = commands.joinToString("\n") { cmd ->
            val desc = cmd.description.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')
            "${cmd.cmd}\t$desc"
        }
        prefs.edit()
            .putString(KEY_CLI_SLASH_COMMANDS, text)
            .putString(KEY_CLI_SLASH_VERSION, version)
            .putLong(KEY_CLI_SLASH_FETCHED_AT, System.currentTimeMillis())
            .apply()
    }

    fun sendMessage(context: Context, content: String, attachments: List<AttachedFile> = emptyList()) {
        val currentAttachments = if (attachments.isNotEmpty()) attachments else mutableAttachedFiles.value
        if (content.isBlank() && currentAttachments.isEmpty()) return

        val trimmedCmd = content.trim()
        if (trimmedCmd.equals("/clear", ignoreCase = true)) {
            val convId = activeConversationId.value
            mutableChatMessages.value = emptyList()
            if (convId != null) {
                convIdToCliSessionId.remove(convId)
                ConversationPersistence.removeCliSessionId(context, convId)
                ProjectContextMemoryService.clearConversationMemory(context, convId)
                conversationLiveMessages[convId] = emptyList()
                saveMessagesForConversation(context, convId, emptyList())
                conversationManagerDelegate.updateConversationHistoryDirect { list ->
                    list.map { if (it.id == convId) it.copy(messageCount = 0) else it }
                }
                saveConversationHistory(context)
            }
            return
        }

        if (trimmedCmd.equals("/changelog", ignoreCase = true)) {
            openChangelogDialog(context)
            return
        }

        if (trimmedCmd.equals("/usage", ignoreCase = true)) {
            refreshUserQuota(context)
            showUsageLimitsDialog()
            return
        }

        val currentConvId = activeConversationId.value
        val isActiveExecuting = mutableIsExecuting.value || isConversationExecuting(currentConvId)
        if (isActiveExecuting) {
            val targetConvId = currentConvId ?: executingConversations.entries.firstOrNull { it.value }?.key
            if (targetConvId != null) {
                mutableAttachedFiles.value = emptyList()
                if (queuedMessagesMode.value.equals("Send Immediately", ignoreCase = true)) {
                    enqueueLiveFollowUp(context, targetConvId, content, currentAttachments)
                } else {
                    addLog("Chat", "Follow-up message queued after current turn (conv=$targetConvId)")
                    queueMessage(content, currentAttachments, conversationId = targetConvId)
                    if (!isConversationExecuting(targetConvId)) {
                        processNextQueuedMessage(context, targetConvId)
                    }
                }
                return
            }
        }

        dispatchMessageForConversation(context, currentConvId, content, currentAttachments)
    }

    private fun dispatchMessageForConversation(
        context: Context,
        targetConvId: String?,
        content: String,
        currentAttachments: List<AttachedFile>
    ) {
        if (content.isBlank() && currentAttachments.isEmpty()) return

        val trimmedCmd = content.trim()
        var convId = targetConvId
        val existingMessages = if (convId != null) {
            conversationLiveMessages[convId]
                ?: if (activeConversationId.value == convId) mutableChatMessages.value
                else loadMessagesForConversation(context, convId)
        } else {
            emptyList()
        }
        val isFirstMessage = (convId == null || existingMessages.isEmpty())
        if (convId == null) {
            convId = UUID.randomUUID().toString()
            conversationManagerDelegate.setActiveConversationIdDirect(convId)
            refreshActiveQueuedMessages()
        }

        val isActiveConv = activeConversationId.value == convId
        val existingSummary = conversationHistory.value.firstOrNull { it.id == convId }
        val resolvedTitleBeforeSend = if (isActiveConv) {
            conversationTitle.value
        } else {
            existingSummary?.title ?: "New Conversation"
        }

        var autoTitleSeed: String? = null
        var updatedTitle = resolvedTitleBeforeSend
        if (resolvedTitleBeforeSend == "New Conversation" || resolvedTitleBeforeSend.isBlank()) {
            val titleCandidate = ConversationTitleGenerator.buildImmediateFallbackTitle(
                userPrompt = content,
                attachmentName = currentAttachments.firstOrNull()?.name
            )
            if (titleCandidate.isNotBlank() && titleCandidate != "New Conversation") {
                updatedTitle = titleCandidate
                if (isActiveConv) {
                    conversationManagerDelegate.setConversationTitleDirect(titleCandidate)
                }
                if (isFirstMessage) {
                    autoTitleSeed = titleCandidate
                }
            }
        }

        val effectiveContent = if (content.isBlank() && currentAttachments.isNotEmpty()) {
            context.getString(R.string.chat_attached_files_prompt)
        } else {
            content
        }

        val userMessage = ChatMessage(
            id = UUID.randomUUID().toString(),
            role = MessageRole.USER,
            content = effectiveContent,
            attachments = currentAttachments
        )
        val updatedMessages = conversationLiveMessages.compute(convId) { _, existing ->
            val base = existing ?: existingMessages
            base + userMessage
        } ?: (existingMessages + userMessage)
        if (isActiveConv) {
            mutableChatMessages.value = updatedMessages
            mutableAttachedFiles.value = emptyList()
        }

        val currentSummary = ConversationSummary(
            id = convId,
            title = updatedTitle,
            timestamp = System.currentTimeMillis(),
            messageCount = updatedMessages.size,
            isPinned = if (isActiveConv) isConversationPinned.value else (existingSummary?.isPinned ?: false),
            projectPath = existingSummary?.projectPath?.takeIf { it.isNotBlank() } ?: workspacePath.value
        )
        conversationManagerDelegate.updateConversationHistoryDirect { list ->
            listOf(currentSummary) + list.filter { it.id != convId }
        }
        saveConversationHistory(context)
        saveMessagesForConversation(context, convId, updatedMessages)
        if (isActiveConv) {
            saveLastActiveConversationId(context, convId)
        }

        val isShellCommand = content.startsWith("!") || content.startsWith("$ ")
        if (trimmedCmd.equals("/help", ignoreCase = true)) {
            val helpText = buildString {
                appendLine("### Antigravity Commands & Shortcuts")
                appendLine()
                appendLine("**Shortcuts:**")
                appendLine("- `!command` or `$ command` — Run a Linux shell command directly in the workspace")
                appendLine("- `@filename` — Mention and attach context from workspace files")
                appendLine()
                appendLine("**Slash Commands:**")
                SYSTEM_SLASH_COMMANDS.forEach { action ->
                    appendLine("- `/${action.cmd}` — ${action.descText.orEmpty()}")
                }
            }.trim()
            val assistantMsg = ChatMessage(
                id = UUID.randomUUID().toString(),
                role = MessageRole.ASSISTANT,
                content = helpText,
                status = MessageStatus.SENT,
                thinking = null
            )
            val finalMessages = updatedMessages + assistantMsg
            updateConvMessages(convId) { finalMessages }
            conversationManagerDelegate.updateConversationHistoryDirect { list ->
                list.map { if (it.id == convId) it.copy(messageCount = finalMessages.size) else it }
            }
            saveConversationHistory(context)
            saveMessagesForConversation(context, convId, finalMessages)
            return
        }

        addLog("Chat", "User prompt: ${effectiveContent.take(150)}")
        val vmForAuth = uiVm()
        var usingCustomModel = CustomApiModelsService.isCustomModelId(vmForAuth.selectedModelCliId.value)
        if (!isShellCommand && !usingCustomModel && !OAuthManager.hasToken(context)) {
            if (vmForAuth.customApiEnabled.value && vmForAuth.customApiKey.value.isNotBlank()) {
                val defaultCustom = vmForAuth.customApiModels.value.firstOrNull()
                    ?: CustomApiModelsService.DEFAULT_CUSTOM_MODELS.first()
                vmForAuth.selectCustomApiModel(context, defaultCustom)
                usingCustomModel = true
            } else {
                authDelegate.showGoogleSignInDialog()
                val assistantMsg = ChatMessage(
                    id = UUID.randomUUID().toString(),
                    role = MessageRole.ASSISTANT,
                    content = context.getString(R.string.chat_auth_required_error),
                    status = MessageStatus.SENT,
                    thinking = null
                )
                val finalMessages = updatedMessages + assistantMsg
                updateConvMessages(convId) { finalMessages }
                conversationManagerDelegate.updateConversationHistoryDirect { list ->
                    list.map { if (it.id == convId) it.copy(messageCount = finalMessages.size) else it }
                }
                saveConversationHistory(context)
                saveMessagesForConversation(context, convId, finalMessages)
                return
            }
        }

        executeAiTurn(context, effectiveContent, convId, currentAttachments, autoTitleSeed)
    }

    private fun stageAttachmentsAndBuildPrompt(
        context: Context,
        convId: String,
        prompt: String,
        attachments: List<AttachedFile>,
        readToolName: String = "view_file"
    ): String {
        if (attachments.isEmpty()) return prompt
        val stagedAttachments = mutableListOf<Triple<String, String, String>>()
        val targetDirs = listOf(
            File(context.filesDir, ".gemini/antigravity-app/brain/$convId/.user_uploaded"),
            File(context.filesDir, "home/.gemini/antigravity-app/brain/$convId/.user_uploaded")
        )
        for (dir in targetDirs) {
            dir.mkdirs()
            dir.setReadable(true, false)
            dir.setExecutable(true, false)
            try { android.system.Os.chmod(dir.absolutePath, 493) } catch (_: Exception) {}
        }
        for (att in attachments) {
            val safeName = att.name.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            var finalPath: String? = null
            for (dir in targetDirs) {
                val destFile = File(dir, safeName)
                val sourceFile = att.localPath?.let { File(it) }
                if (sourceFile != null && sourceFile.exists()) {
                    runCatching { sourceFile.copyTo(destFile, overwrite = true) }
                } else {
                    runCatching {
                        context.contentResolver.openInputStream(att.uri)?.use { input ->
                            destFile.outputStream().use { output -> input.copyTo(output) }
                        }
                    }
                }
                destFile.setReadable(true, false)
                try { android.system.Os.chmod(destFile.absolutePath, 420) } catch (_: Exception) {}
                if (destFile.exists() && finalPath == null) {
                    finalPath = destFile.absolutePath
                }
            }
            stagedAttachments.add(Triple(att.name, finalPath ?: (att.localPath ?: att.name), att.mimeType))
        }
        return buildString {
            append("### USER ATTACHMENTS\n")
            append("The user has attached the following ${stagedAttachments.size} file(s):\n")
            stagedAttachments.forEachIndexed { idx, (name, path, mime) ->
                append("${idx + 1}. [Filename: $name]\n")
                append("   Path: $path\n")
                append("   MIME: $mime\n")
                if (mime.startsWith("image/")) {
                    append("   Action: Call the `$readToolName` tool with path=\"$path\" to inspect this image.\n")
                } else {
                    append("   Action: Call the `$readToolName` tool with path=\"$path\" to inspect this file.\n")
                }
            }
            append("MANDATORY: You must inspect the attached file(s) with the `$readToolName` tool before answering.\n\n")
            append("### USER REQUEST\n")
            append(if (prompt.isNotBlank()) prompt else "Please inspect the attached file(s) and assist the user.")
        }
    }

    private fun enqueueLiveFollowUp(
        context: Context,
        targetConvId: String,
        content: String,
        attachments: List<AttachedFile>
    ) {
        if (content.isBlank() && attachments.isEmpty()) return
        val appContext = context.applicationContext ?: context
        val effectiveContent = if (content.isBlank() && attachments.isNotEmpty()) {
            appContext.getString(R.string.chat_attached_files_prompt)
        } else {
            content
        }
        val steerLock = steerLocks.getOrPut(targetConvId) { Any() }
        AntigravityApp.getApplicationScope(appContext).launch(Dispatchers.IO) {
            synchronized(steerLock) {
                if (!isConversationExecuting(targetConvId)) {
                    dispatchMessageForConversation(appContext, targetConvId, effectiveContent, attachments)
                    return@synchronized
                }

                val turnState = activeTurnStates[targetConvId]
                val canTrySteer = turnState != null &&
                    !turnState.isShellCommand &&
                    !effectiveContent.startsWith("!") &&
                    !effectiveContent.startsWith("$ ") &&
                    !effectiveContent.trim().equals("/help", ignoreCase = true)

                if (canTrySteer) {
                    val stagedPrompt = stageAttachmentsAndBuildPrompt(appContext, targetConvId, effectiveContent, attachments)
                    val steered = synchronized(turnState.lock) {
                        val accepted = if (EngineExecutor.hasAcpSession(targetConvId)) {
                            EngineExecutor.steerAcpTurn(targetConvId, stagedPrompt)
                        } else if (!turnState.acpDispatchedInitialPrompt) {
                            turnState.pendingBeforeAcpBuffer.add(stagedPrompt)
                            true
                        } else {
                            false
                        }
                        if (!accepted) return@synchronized false

                        val followUpUserMsg = ChatMessage(
                            id = UUID.randomUUID().toString(),
                            role = MessageRole.USER,
                            content = effectiveContent,
                            attachments = attachments
                        )
                        val oldAsstId = turnState.currentAssistantMsgId
                        val currentList = conversationLiveMessages[targetConvId]
                            ?: if (activeConversationId.value == targetConvId) mutableChatMessages.value else emptyList()
                        val activeAsst = currentList.firstOrNull { it.id == oldAsstId }
                        val hasMaterialOutput = activeAsst != null && (
                            activeAsst.content.isNotBlank() ||
                                activeAsst.steps.any { it.kind != AgentStepKind.THOUGHT }
                            )

                        if (!hasMaterialOutput && activeAsst != null) {
                            // Keep the single working assistant bubble directly after the new user message
                            // so the user sees both messages followed by ongoing analysis.
                            val withoutActive = currentList.filter { it.id != oldAsstId }
                            val updated = withoutActive + followUpUserMsg + activeAsst
                            conversationLiveMessages[targetConvId] = updated
                            if (activeConversationId.value == targetConvId) {
                                mutableChatMessages.value = updated
                            }
                        } else {
                            val elapsedSec = ((System.currentTimeMillis() - turnState.currentTurnStartMs) / 1000L).coerceAtLeast(1L)
                            val durText = if (elapsedSec >= 60) "${elapsedSec / 60}m" else "${elapsedSec}s"
                            val partialOut = turnState.outputSb.toString().trim()
                            val nextAsstId = UUID.randomUUID().toString()
                            val nextAsstMsg = ChatMessage(
                                id = nextAsstId,
                                role = MessageRole.ASSISTANT,
                                content = "",
                                status = MessageStatus.SENDING,
                                thinking = null
                            )
                            val finalizedList = currentList.map { msg ->
                                if (msg.id == oldAsstId) {
                                    msg.copy(
                                        status = MessageStatus.SENT,
                                        content = partialOut.ifBlank { msg.content },
                                        durationText = msg.durationText ?: durText,
                                        steps = msg.steps.map { step ->
                                            if (step.kind == AgentStepKind.THOUGHT && !step.isCompleted) {
                                                step.copy(isCompleted = true)
                                            } else step
                                        }
                                    )
                                } else msg
                            }
                            val updated = finalizedList + followUpUserMsg + nextAsstMsg
                            conversationLiveMessages[targetConvId] = updated
                            if (activeConversationId.value == targetConvId) {
                                mutableChatMessages.value = updated
                            }
                            turnState.currentAssistantMsgId = nextAsstId
                            turnState.currentTurnStartMs = System.currentTimeMillis()
                            turnState.outputSb.clear()
                            turnState.needParagraphBreak = false
                            turnState.hasSplitBubble = true
                        }
                        turnState.steerCount++
                        true
                    }

                    if (steered) {
                        val savedList = conversationLiveMessages[targetConvId].orEmpty()
                        conversationManagerDelegate.updateConversationHistoryDirect { list ->
                            list.map {
                                if (it.id == targetConvId) {
                                    it.copy(messageCount = savedList.size, timestamp = System.currentTimeMillis())
                                } else it
                            }
                        }
                        saveConversationHistory(appContext)
                        saveMessagesForConversation(appContext, targetConvId, savedList)
                        addLog("Chat", "Steered follow-up message live into active turn (conv=$targetConvId)")
                        TerminalSessionManager.appendAgyLine("[AGY] Steered follow-up into active turn")
                        return@synchronized
                    }
                }

                // Fallback when ACP turn already closing or non-ACP execution is running.
                immediateSteerConversations[targetConvId] = true
                queueMessage(effectiveContent, attachments, conversationId = targetConvId, insertFront = true)
                addLog("Chat", "Follow-up message scheduled immediately after active step (conv=$targetConvId)")
                if (!isConversationExecuting(targetConvId)) {
                    processNextQueuedMessage(appContext, targetConvId)
                }
            }
        }
    }

    private fun isConversationExecuting(convId: String?): Boolean =
        convId != null && (executingConversations[convId] == true || activeExecutionJobs[convId]?.isActive == true)

    private fun refreshActiveQueuedMessages() {
        val activeId = activeConversationId.value
        mutableQueuedMessages.value = if (activeId != null) {
            conversationQueuedMessages[activeId].orEmpty()
        } else {
            emptyList()
        }
    }

    private fun cleanupDeletedConversationState(convId: String) {
        stoppedByUserConversations[convId] = true
        (cachedAppContext ?: runCatching { AntigravityApp.instance }.getOrNull())?.let {
            TurnRecoveryManager.clearTurn(it, convId)
        }
        immediateSteerConversations.remove(convId)
        conversationQueuedMessages.remove(convId)
        activeTurnStates.remove(convId)
        activeExecutionJobs.remove(convId)?.cancel()
        executingConversations.remove(convId)
        conversationLiveMessages.remove(convId)
        convIdToCliSessionId.remove(convId)
        EngineExecutor.stopAgyProcess(convId)
        refreshActiveQueuedMessages()
    }

    private fun updateConvMessages(convId: String, transform: (List<ChatMessage>) -> List<ChatMessage>) {
        val vm = uiVm()
        val updated = conversationLiveMessages.compute(convId) { _, existing ->
            transform(existing ?: if (vm.activeConversationId.value == convId) vm.mutableChatMessages.value else emptyList())
        } ?: return
        if (vm.activeConversationId.value == convId) {
            vm.mutableChatMessages.value = updated
        }
    }

    fun isAnyConversationExecuting(): Boolean =
        executingConversations.values.any { it } || EngineExecutor.isAgyRunning()

    fun stopAiExecution() {
        val targetConvId = activeConversationId.value
        addLog("Chat", "AI generation stopped by user (conv=${targetConvId ?: "all"})")
        val appCtx = cachedAppContext ?: runCatching { AntigravityApp.instance }.getOrNull()
        if (targetConvId != null) {
            if (appCtx != null) TurnRecoveryManager.clearTurn(appCtx, targetConvId)
            stoppedByUserConversations[targetConvId] = true
            immediateSteerConversations.remove(targetConvId)
            activeTurnStates.remove(targetConvId)
            activeExecutionJobs.remove(targetConvId)?.cancel()
            executingConversations.remove(targetConvId)
            CustomApiExecutor.cancelTurn(targetConvId)
            EngineExecutor.cancelAcpSession(targetConvId)
            updateConvMessages(targetConvId) { list ->
                list.map { msg ->
                    if (msg.status == MessageStatus.SENDING) {
                        val finalizedSteps = msg.steps.map { if (!it.isCompleted) it.copy(isCompleted = true) else it }
                        msg.copy(
                            status = MessageStatus.SENT,
                            content = if (msg.content.isBlank()) "[Generation stopped by user]" else "${msg.content}\n\n*[Stopped by user]*",
                            steps = finalizedSteps,
                            thinking = null
                        )
                    } else msg
                }
            }
        } else {
            if (appCtx != null) TurnRecoveryManager.clearAll(appCtx)
            executingConversations.keys.forEach { stoppedByUserConversations[it] = true }
            activeExecutionJobs.keys.forEach { stoppedByUserConversations[it] = true }
            immediateSteerConversations.clear()
            activeTurnStates.clear()
            activeExecutionJobs.values.forEach { it.cancel() }
            activeExecutionJobs.clear()
            executingConversations.clear()
            CustomApiExecutor.cancelAllTurns()
            EngineExecutor.stopUserAgyProcesses()
            executionWakeLock.release(force = true)
            mutableChatMessages.update { list ->
                list.map { msg ->
                    if (msg.status == MessageStatus.SENDING) {
                        val finalizedSteps = msg.steps.map { if (!it.isCompleted) it.copy(isCompleted = true) else it }
                        msg.copy(
                            status = MessageStatus.SENT,
                            content = if (msg.content.isBlank()) "[Generation stopped by user]" else "${msg.content}\n\n*[Stopped by user]*",
                            steps = finalizedSteps,
                            thinking = null
                        )
                    } else msg
                }
            }
        }
        mutableIsExecuting.value = isConversationExecuting(activeConversationId.value)
        mutableRunningTasks.value = emptyList()
    }

    fun undoPrompt(context: Context, userMessage: ChatMessage) {
        if (mutableIsExecuting.value) {
            stopAiExecution()
        }
        val promptText = userMessage.content
        mutablePendingInputText.value = promptText

        val current = mutableChatMessages.value.toMutableList()
        val userIdx = current.indexOfFirst { it.id == userMessage.id }
        if (userIdx != -1) {
            var endIdx = userIdx + 1
            while (endIdx < current.size && current[endIdx].role != MessageRole.USER) {
                endIdx++
            }
            current.subList(userIdx, endIdx).clear()
            mutableChatMessages.value = current
            val activeId = activeConversationId.value
            if (activeId != null) {
                saveMessagesForConversation(context, activeId, current)
            }
        }

        viewModelScope.launch(Dispatchers.IO) {
            val root = File(workspacePath.value)
            if (root.exists() && File(root, ".git").exists()) {
                EngineExecutor.executeCommand(
                    context,
                    "cd '${root.absolutePath}' && (git restore --staged . 2>/dev/null || true) && (git restore . 2>/dev/null || git checkout -- . 2>/dev/null || true)"
                ) { _, _ -> }
            }
            withContext(Dispatchers.Main) {
                Toast.makeText(context, context.getString(R.string.chat_toast_prompt_undone), Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun retryVerificationTurn(context: Context, failedAssistantMessage: ChatMessage) {
        val convId = activeConversationId.value ?: return
        if (mutableIsExecuting.value || isConversationExecuting(convId)) return

        val currentMessages = conversationLiveMessages[convId] ?: mutableChatMessages.value
        val asstIdx = currentMessages.indexOfFirst { it.id == failedAssistantMessage.id }
        if (asstIdx == -1) return

        val userMsg = (asstIdx - 1 downTo 0)
            .map { currentMessages[it] }
            .firstOrNull { it.role == MessageRole.USER }
            ?: return

        if (!CustomApiModelsService.isCustomModelId(uiVm().selectedModelCliId.value) && !OAuthManager.hasToken(context)) {
            authDelegate.showGoogleSignInDialog()
            return
        }

        addLog("Chat", "Retrying prompt after Google account verification (conv=$convId)")
        if (asstIdx == currentMessages.lastIndex) {
            val trimmed = currentMessages.dropLast(1)
            updateConvMessages(convId) { trimmed }
            saveMessagesForConversation(context, convId, trimmed)
            executeAiTurn(
                context = context,
                prompt = userMsg.content,
                convId = convId,
                attachments = userMsg.attachments
            )
        } else {
            dispatchMessageForConversation(
                context = context,
                targetConvId = convId,
                content = userMsg.content,
                currentAttachments = userMsg.attachments
            )
        }
    }

    private fun executeAiTurn(
        context: Context,
        prompt: String,
        convId: String,
        attachments: List<AttachedFile> = emptyList(),
        autoTitleSeed: String? = null
    ) {
        val appContext = context.applicationContext ?: context
        cachedAppContext = appContext
        val executionScope = AntigravityApp.getApplicationScope(appContext)
        runCatching { CoreServerService.startService(appContext) }

        activeExecutionJobs.remove(convId)?.cancel()
        stoppedByUserConversations.remove(convId)
        executingConversations[convId] = true
        val initialAssistantMsgId = UUID.randomUUID().toString()
        val isShellTurn = prompt.startsWith("!") || prompt.startsWith("$ ")
        if (!isShellTurn) {
            TurnRecoveryManager.markTurnStarted(
                context = appContext,
                convId = convId,
                cliSessionId = convIdToCliSessionId[convId],
                isShellCommand = false,
                promptPreview = prompt
            )
        }
        val turnState = ActiveTurnState(
            currentAssistantMsgId = initialAssistantMsgId,
            currentTurnStartMs = System.currentTimeMillis(),
            isShellCommand = isShellTurn
        )
        activeTurnStates[convId] = turnState
        val initialAssistantMsg = ChatMessage(
            id = initialAssistantMsgId,
            role = MessageRole.ASSISTANT,
            content = "",
            status = MessageStatus.SENDING,
            thinking = null
        )
        uiVm().let { vm ->
            if (vm.activeConversationId.value == convId) {
                conversationLiveMessages.putIfAbsent(convId, vm.mutableChatMessages.value)
                vm.mutableIsExecuting.value = true
                vm.mutableActiveWorkingStatus.value = "Working"
            }
        }
        val existingBeforeAssistant = conversationLiveMessages[convId]
            ?: loadMessagesForConversation(appContext, convId)
        val priorMessagesBeforeCurrentTurn = if (existingBeforeAssistant.lastOrNull()?.role == MessageRole.USER) {
            existingBeforeAssistant.dropLast(1)
        } else {
            existingBeforeAssistant
        }
        updateConvMessages(convId) { it + initialAssistantMsg }

        val notification = ForegroundNotification.beginExecution(
            appContext.getString(R.string.notification_agent_working)
        )
        val rawSelectedCliIdSnapshot = uiVm().selectedModelCliId.value?.trim().orEmpty()
        val isCustomApiTurn = !isShellTurn && CustomApiModelsService.isCustomModelId(rawSelectedCliIdSnapshot)
        val job = executionScope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
            executionWakeLock.acquire(appContext, EXECUTION_WAKELOCK_MS)
            var wakeLockRenewJob: Job? = null

            val convProjectPath = uiVm().conversationHistory.value.firstOrNull { it.id == convId }?.projectPath?.takeIf { it.isNotBlank() }
            val currentWorkspace = convProjectPath ?: uiVm().workspacePath.value
            val wsDir = if (!currentWorkspace.isNullOrBlank()) File(currentWorkspace) else null
            val validWsDir = if (wsDir != null && wsDir.exists() && wsDir.isDirectory) wsDir else null

            try {
                wakeLockRenewJob = launch {
                    while (isActive) {
                        delay(EXECUTION_WAKELOCK_RENEW_INTERVAL_MS)
                        executionWakeLock.renewIfHeld(appContext, EXECUTION_WAKELOCK_MS)
                    }
                }

                if (isShellTurn) {
                    val cmd = if (prompt.startsWith("!")) prompt.substring(1).trim() else prompt.substring(2).trim()
                    ForegroundNotification.updateExecution(
                        notification, appContext.getString(R.string.notification_agent_command, cmd)
                    )
                    updateConvMessages(convId) { list ->
                        list.map { msg ->
                            if (msg.id == initialAssistantMsgId) {
                                msg.copy(commandRun = cmd, thinking = "Executing command in Linux shell...")
                            } else msg
                        }
                    }

                    val shellOutSb = StringBuilder()
                    var lastShellCheckpointMs = 0L
                    val exitCode = EngineExecutor.executeCommand(appContext, cmd, workingDir = validWsDir) { line, _ ->
                        if (shellOutSb.length < 65_536) {
                            shellOutSb.append(line).append("\n")
                        }
                        updateConvMessages(convId) { list ->
                            list.map { msg ->
                                if (msg.id == initialAssistantMsgId) {
                                    msg.copy(commandOutput = shellOutSb.toString())
                                } else msg
                            }
                        }
                        lastShellCheckpointMs = maybeSaveExecutionCheckpoint(appContext, convId, lastShellCheckpointMs)
                    }

                    updateConvMessages(convId) { list ->
                        list.map { msg ->
                            if (msg.id == initialAssistantMsgId) {
                                msg.copy(
                                    status = if (exitCode == 0) MessageStatus.SENT else MessageStatus.ERROR,
                                    content = "",
                                    thinking = null
                                )
                            } else msg
                        }
                    }
                } else if (isCustomApiTurn) {
                    executeCustomApiTurn(
                        appContext = appContext,
                        convId = convId,
                        initialAssistantMsgId = initialAssistantMsgId,
                        turnState = turnState,
                        notification = notification,
                        prompt = prompt,
                        rawCliId = rawSelectedCliIdSnapshot,
                        priorMessagesBeforeCurrentTurn = priorMessagesBeforeCurrentTurn,
                        attachments = attachments,
                        validWsDir = validWsDir,
                        convProjectPath = convProjectPath,
                        autoTitleSeed = autoTitleSeed
                    )
                } else {

                    val initialPromptWithAttachments = stageAttachmentsAndBuildPrompt(appContext, convId, prompt, attachments)
                    val thinking = uiVm().thinkingBudget.value

                    val rawCliId = uiVm().selectedModelCliId.value?.trim().orEmpty()
                    val cliId = AgyModelsService.cleanModelId(rawCliId)
                    val priorCliSession = convIdToCliSessionId[convId]
                        ?: ConversationPersistence.loadCliSessionMap(appContext)[convId]?.also {
                            convIdToCliSessionId[convId] = it
                        }
                    val convTitleForMemory = uiVm().conversationHistory.value.firstOrNull { it.id == convId }?.title
                        ?: uiVm().conversationTitle.value
                    val projectPathForMemory = validWsDir?.absolutePath ?: convProjectPath ?: uiVm().workspacePath.value
                    val turnContextPrep = ProjectContextMemoryService.prepareContextForTurn(
                        context = appContext,
                        convId = convId,
                        title = convTitleForMemory,
                        projectPath = projectPathForMemory,
                        cliSessionId = priorCliSession,
                        priorMessages = priorMessagesBeforeCurrentTurn
                    )

                    addLog("Agent", "Turn started: prompt='${prompt.take(120)}', attachments=${attachments.size}, model='${cliId.ifEmpty { "default" }}'")
                    TerminalSessionManager.ensureAgyLiveSession(autoSwitch = false)
                    TerminalSessionManager.appendAgyLine("[AGY] Turn started (model: ${cliId.ifEmpty { "default" }})", isCommand = true)
                    if (validWsDir != null) {
                        addLog("Agent", "Workspace: ${validWsDir.absolutePath}")
                        TerminalSessionManager.appendAgyLine("Working Directory: ${validWsDir.absolutePath}")
                    }

                    OAuthManager.checkAndImportExistingToken(appContext)
                    OAuthManager.refreshTokenIfNeeded(appContext)
                    OAuthManager.syncCompanionStateFiles(appContext)

                    var activeCliConvId: String? = priorCliSession
                    var lastStreamUpdateMs = 0L
                    var lastStepUpdateMs = 0L
                    var lastDiskCheckpointMs = maybeSaveExecutionCheckpoint(appContext, convId, 0L, minIntervalMs = 0L)
                    val activeNotificationSteps = linkedMapOf<String, String>()
                    var lastTranscriptPollMs = 0L
                    var activeThoughtStartMs = 0L
                    val activeThoughtSb = StringBuilder()
                    val liveThoughtDurations = mutableListOf<Int>()
                    var lastAgentResponseDurationSec = 0
                    var thoughtSeq = 0
                    val authUrlRegex = "(https://accounts\\.google\\.com/o/oauth2/auth\\S+)".toRegex()
                    val fallbackSteerQueue = ArrayDeque<String>()

                    var currentTurn = 0
                    val maxAutoTurns = 8
                    var autoContinue = true
                    var exitCode = 0
                    var authRequired = false
                    var validationRequired = false
                    var latestDiagnostics = ""

                    while (autoContinue && currentTurn < maxAutoTurns && coroutineContext.isActive) {
                        currentTurn++
                        synchronized(turnState.lock) {
                            turnState.outputSb.clear()
                            turnState.errorPayloads.clear()
                            turnState.rawDiagnosticSb.clear()
                            turnState.needParagraphBreak = false
                        }

                        val args = mutableListOf<String>()
                        val currentSec = effectiveSecurityPreset(validWsDir?.absolutePath ?: workspacePath.value).lowercase()
                        val agentMode = when {
                            currentSec == "request review" || currentSec == "request_review" -> "plan"
                            currentSec == "default" || currentSec == "standard" -> "accept-edits"
                            currentSec == "auto" || currentSec == "permissive" || currentSec.startsWith("turbo") -> "auto"
                            else -> null
                        }
                        val shouldSkipPermissions = currentSec.startsWith("turbo") || currentSec == "auto" || currentSec == "permissive"
                        if (shouldSkipPermissions) {
                            args.add("--dangerously-skip-permissions")
                        }
                        if (agentMode != null) {
                            args.add("--mode")
                            args.add(agentMode)
                        }
                        val selectedAgentName = activeAgent.value.trim()
                        if (selectedAgentName.isNotBlank()) {
                            args.add("--agent")
                            args.add(selectedAgentName)
                        }
                        val normalizedEffort = AgyModelsService.normalizeEffort(thinking)?.lowercase()
                        if (!normalizedEffort.isNullOrBlank()) {
                            args.add("--effort")
                            args.add(normalizedEffort)
                        }
                        args.add("--output-format")
                        args.add("stream-json")
                        if (cliId.isNotBlank()) {
                            args.add("--model")
                            args.add(cliId)
                        }
                        if (validWsDir != null) {
                            args.add("--add-dir")
                            args.add(validWsDir.absolutePath)
                        }
                        val sessionToResume = activeCliConvId ?: priorCliSession
                        if (!sessionToResume.isNullOrBlank()) {
                            args.add("--conversation")
                            args.add(sessionToResume)
                        }
                        args.add("--print")
                        val currentPrompt = if (currentTurn == 1) {
                            initialPromptWithAttachments
                        } else if (fallbackSteerQueue.isNotEmpty()) {
                            fallbackSteerQueue.removeFirst()
                        } else {
                            "Continue and complete the task based on previous tool results. Provide thorough analysis or confirmation once finished."
                        }
                        args.add(currentPrompt)

                        if (currentTurn > 1) {
                            addLog("Agent", "Autonomous turn $currentTurn started...")
                        }

                        val onAgyLine: (String, Boolean) -> Unit = { line, _ ->
                        val trimmed = line.trim()
                        val match = authUrlRegex.find(trimmed)
                        if (match != null) {
                            val url = match.value
                            uiVm().authDelegate.setPendingAuthUrl(url)
                            uiVm().authDelegate.showGoogleSignInDialog()
                        }

                        if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
                            try {
                                val json = org.json.JSONObject(trimmed)
                                val event = json.optString("event")
                                val detectedConv = json.optString("conversation_id").ifBlank {
                                    json.optString("conversationId").ifBlank {
                                        json.optString("session_id").ifBlank {
                                            json.optString("sessionId")
                                        }
                                    }
                                }
                                if (detectedConv.isNotBlank() && activeCliConvId != detectedConv) {
                                    activeCliConvId = detectedConv
                                    convIdToCliSessionId[convId] = detectedConv
                                    ConversationPersistence.saveCliSessionId(appContext, convId, detectedConv)
                                    TurnRecoveryManager.updateTurnProgress(appContext, convId, detectedConv)
                                    addLog("Agent", "Linked conversation session: $detectedConv")
                                }

                                when (event) {
                                    "step_update" -> {
                                        val stepUpdate = json.optJSONObject("step_update")
                                        if (stepUpdate != null) {
                                            val stepType = stepUpdate.optString("step_type")
                                            val state = stepUpdate.optString("state")
                                            if (stepType == "tool") {
                                                val rawToolName = stepUpdate.optString("tool_name")
                                                val toolName = rawToolName.substringAfterLast(":")
                                                val toolInfo = stepUpdate.optJSONObject("tool_info")
                                                val params = toolInfo?.optJSONObject("parameters")
                                                    ?: toolInfo?.optJSONObject("args")
                                                    ?: toolInfo?.optJSONObject("arguments")
                                                    ?: stepUpdate.optJSONObject("parameters")
                                                    ?: stepUpdate.optJSONObject("args")
                                                    ?: toolInfo

                                                val stepKind: AgentStepKind
                                                val stepTitle: String
                                                val stepLines: String?
                                                val stepDiff: String?
                                                val stepFilePath: String?

                                                when (toolName) {
                                                    "read_file", "view_file" -> {
                                                        val path = extractPathFromParams(params)
                                                        stepFilePath = path.ifEmpty { null }
                                                        stepTitle = extractFileNameFromPath(path, fallback = "file")
                                                        val start = params?.optInt("StartLine", -1) ?: -1
                                                        val end = params?.optInt("EndLine", -1) ?: -1
                                                        stepLines = if (start > 0 && end >= start) "#L$start-$end" else if (start > 0) "#L$start" else null
                                                        stepDiff = null
                                                        stepKind = AgentStepKind.ANALYZED
                                                    }
                                                    "write_to_file", "replace_file_content" -> {
                                                        val path = extractPathFromParams(params)
                                                        stepFilePath = path.ifEmpty { null }
                                                        stepTitle = extractFileNameFromPath(path, fallback = "file")
                                                        stepLines = null
                                                        val targetContent = params?.optString("TargetContent") ?: ""
                                                        val replacementContent = params?.optString("ReplacementContent") ?: params?.optString("CodeContent") ?: ""
                                                        val delCount = if (targetContent.isNotBlank()) targetContent.count { it == '\n' } + 1 else 0
                                                        val addCount = if (replacementContent.isNotBlank()) replacementContent.count { it == '\n' } + 1 else 1
                                                        stepDiff = "+$addCount -$delCount"
                                                        stepKind = AgentStepKind.EDITED
                                                    }
                                                    "run_command" -> {
                                                        val action = params?.optString("toolAction")?.trim()?.removeSurrounding("\"")?.removeSurrounding("'") ?: ""
                                                        val summary = params?.optString("toolSummary")?.trim()?.removeSurrounding("\"")?.removeSurrounding("'") ?: ""
                                                        val cmd = params?.optString("CommandLine")?.trim()?.removeSurrounding("\"")?.removeSurrounding("'") ?: ""
                                                        val cleanCmd = cmd.trim()
                                                        stepTitle = when {
                                                            action.isNotBlank() -> action
                                                            summary.isNotBlank() -> summary
                                                            cleanCmd.isNotBlank() -> cleanCmd
                                                            else -> "Command"
                                                        }
                                                        stepFilePath = null
                                                        stepLines = null
                                                        stepDiff = null
                                                        stepKind = AgentStepKind.COMMAND
                                                    }
                                                    "invoke_subagent" -> {
                                                        val subList = params?.optJSONArray("Subagents")
                                                        val firstSub = subList?.optJSONObject(0) ?: params
                                                        val role = firstSub?.optString("Role")?.ifEmpty { firstSub.optString("role") } ?: ""
                                                        val type = firstSub?.optString("TypeName")?.ifEmpty { firstSub.optString("typeName") } ?: ""
                                                        stepTitle = role.ifEmpty { type.ifEmpty { context.getString(R.string.subagent_default_title) } }
                                                        stepFilePath = null
                                                        stepLines = null
                                                        stepDiff = null
                                                        stepKind = AgentStepKind.WORKING
                                                    }
                                                    "manage_task" -> {
                                                        val action = params?.optString("Action") ?: "status"
                                                        val taskId = params?.optString("TaskId") ?: ""
                                                        stepTitle = if (taskId.isNotBlank()) "manage_task $action $taskId" else "manage_task $action"
                                                        stepFilePath = null
                                                        stepLines = null
                                                        stepDiff = null
                                                        stepKind = AgentStepKind.COMMAND
                                                    }
                                                    "schedule" -> {
                                                        val dur = params?.optInt("DurationSeconds", 0) ?: 0
                                                        stepTitle = if (dur > 0) "schedule (${dur}s)" else "schedule task"
                                                        stepFilePath = null
                                                        stepLines = null
                                                        stepDiff = null
                                                        stepKind = AgentStepKind.COMMAND
                                                    }
                                                    "search_web" -> {
                                                        val q = params?.optString("query")?.trim()?.removeSurrounding("\"") ?: ""
                                                        stepTitle = q.ifEmpty { "web" }
                                                        stepFilePath = null
                                                        stepLines = null
                                                        stepDiff = null
                                                        stepKind = AgentStepKind.SEARCH
                                                    }
                                                    "grep_search" -> {
                                                        val q = params?.optString("query")?.trim()?.removeSurrounding("\"") ?: ""
                                                        stepTitle = q.ifEmpty { "code" }
                                                        stepFilePath = null
                                                        stepLines = null
                                                        stepDiff = null
                                                        stepKind = AgentStepKind.SEARCH
                                                    }
                                                    "list_dir" -> {
                                                        val path = extractPathFromParams(params)
                                                        stepFilePath = path.ifEmpty { null }
                                                        stepTitle = extractFileNameFromPath(path, fallback = "directory")
                                                        stepLines = null
                                                        stepDiff = null
                                                        stepKind = AgentStepKind.ANALYZED
                                                    }
                                                    else -> {
                                                        stepFilePath = null
                                                        stepTitle = toolName.replace('_', ' ').ifBlank { "tool" }
                                                        stepLines = null
                                                        stepDiff = null
                                                        stepKind = AgentStepKind.COMMAND
                                                    }
                                                }

                                                val stepDetail = stepUpdate.optString("output").ifEmpty {
                                                    stepUpdate.optString("result").ifEmpty { null }
                                                }
                                                val safeDetail = truncateStepDetail(stepDetail, MAX_STEP_DETAIL_CHARS)
                                                val toolCallId = stepUpdate.optString("tool_call_id").trim()

                                                val stableStepId = if (toolCallId.isNotBlank()) {
                                                    "step_live_tool_$toolCallId"
                                                } else {
                                                    "step_live_${stepKind.name}_${stepFilePath ?: stepTitle}_${stepLines ?: ""}".replace(" ", "_")
                                                }
                                                val execStep = AgentExecutionStep(
                                                    id = stableStepId,
                                                    kind = stepKind,
                                                    title = stepTitle,
                                                    lines = stepLines,
                                                    diff = stepDiff,
                                                    filePath = stepFilePath,
                                                    detail = safeDetail,
                                                    isCompleted = state != "ACTIVE"
                                                )

                                                if (toolName == "run_command" || state != "ACTIVE") {
                                                    val cmdClean = params?.optString("CommandLine")?.trim()?.removeSurrounding("\"")?.removeSurrounding("'") ?: ""
                                                    val vm = uiVm()
                                                    if (toolName == "run_command" && state == "ACTIVE") {
                                                        if (cmdClean.isNotBlank() && vm.mutableRunningTasks.value.none { it.id == stableStepId || it.command == cmdClean }) {
                                                            vm.mutableRunningTasks.update { it + RunningTask(id = stableStepId, name = stepTitle, command = cmdClean) }
                                                        }
                                                    } else {
                                                        vm.removeRunningTask(stableStepId)
                                                        if (cmdClean.isNotBlank()) {
                                                            vm.mutableRunningTasks.update { list -> list.filter { it.command != cmdClean } }
                                                        }
                                                    }
                                                }
                                                if (toolName == "invoke_subagent") {
                                                    val vm = uiVm()
                                                    if (state == "ACTIVE") {
                                                        val subList = params?.optJSONArray("Subagents")
                                                        if (subList != null && subList.length() > 0) {
                                                            for (s in 0 until subList.length()) {
                                                                val sObj = subList.optJSONObject(s) ?: continue
                                                                val r = sObj.optString("Role").ifEmpty { sObj.optString("role") }
                                                                val t = sObj.optString("TypeName").ifEmpty { sObj.optString("typeName") }
                                                                val p = sObj.optString("Prompt").ifEmpty { sObj.optString("prompt") }
                                                                val subId = "${stableStepId}_$s"
                                                                vm.addRunningSubagent(RunningSubagent(id = subId, typeName = t, role = r, prompt = p, isRunning = true))
                                                            }
                                                        } else {
                                                            val r = params?.optString("Role")?.ifEmpty { params.optString("role") } ?: appContext.getString(R.string.subagent_default_title)
                                                            val t = params?.optString("TypeName")?.ifEmpty { params.optString("typeName") } ?: ""
                                                            val p = params?.optString("Prompt")?.ifEmpty { params.optString("prompt") } ?: ""
                                                            vm.addRunningSubagent(RunningSubagent(id = stableStepId, typeName = t, role = r, prompt = p, isRunning = true))
                                                        }
                                                    } else {
                                                        val detectedSubConvId = try {
                                                            if (!stepDetail.isNullOrBlank()) {
                                                                val detailJson = JSONObject(stepDetail)
                                                                val res = detailJson.optJSONObject("result")
                                                                res?.optString("conversationId")?.ifEmpty { null }
                                                                    ?: detailJson.optString("conversationId").ifEmpty { null }
                                                            } else null
                                                        } catch (e: Exception) {
                                                            val regex = "([a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12})".toRegex()
                                                            stepDetail?.let { regex.find(it)?.value }
                                                        }
                                                        if (!detectedSubConvId.isNullOrBlank()) {
                                                            vm.mutableRunningSubagents.update { list ->
                                                                list.map { if (it.id.startsWith(stableStepId) && it.conversationId == null) it.copy(conversationId = detectedSubConvId) else it }
                                                            }
                                                            val summary = ConversationSummary(
                                                                id = detectedSubConvId,
                                                                title = stepTitle,
                                                                timestamp = System.currentTimeMillis(),
                                                                messageCount = 1,
                                                                isPinned = false,
                                                                projectPath = validWsDir?.absolutePath
                                                            )
                                                            val history = ConversationPersistence.loadConversationHistory(appContext)
                                                            if (history.none { it.id == detectedSubConvId }) {
                                                                ConversationPersistence.saveConversationHistory(appContext, listOf(summary) + history)
                                                            }
                                                        }
                                                    }
                                                }

                                                val notificationStepId = stepUpdate.optString("step_id").ifBlank { stableStepId }
                                                if (state == "ACTIVE") {
                                                    val toolDesc = when {
                                                        stepKind == AgentStepKind.COMMAND -> "$stepTitle"
                                                        stepKind == AgentStepKind.EDITED -> "Edit $stepTitle ${stepDiff ?: ""}".trim()
                                                        stepKind == AgentStepKind.ANALYZED -> "Read $stepTitle ${stepLines ?: ""}".trim()
                                                        stepKind == AgentStepKind.SEARCH -> "Search $stepTitle"
                                                        else -> "$toolName $stepTitle"
                                                    }
                                                    val command = if (toolName == "run_command") {
                                                        params?.optString("CommandLine").orEmpty().trim()
                                                    } else ""
                                                    val notificationText = when {
                                                        command.isNotBlank() -> appContext.getString(R.string.notification_agent_command, command)
                                                        stepKind == AgentStepKind.EDITED -> appContext.getString(R.string.notification_agent_edit, "${stepTitle} ${stepDiff ?: ""}".trim())
                                                        stepKind == AgentStepKind.ANALYZED -> appContext.getString(R.string.notification_agent_read, "${stepTitle} ${stepLines ?: ""}".trim())
                                                        stepKind == AgentStepKind.SEARCH -> appContext.getString(R.string.notification_agent_search, stepTitle)
                                                        stepKind == AgentStepKind.COMMAND -> appContext.getString(R.string.notification_agent_command, stepTitle)
                                                        else -> stepTitle
                                                    }
                                                    synchronized<Unit>(activeNotificationSteps) {
                                                        activeNotificationSteps.remove(notificationStepId)
                                                        activeNotificationSteps[notificationStepId] = notificationText
                                                        ForegroundNotification.updateExecution(notification, notificationText)
                                                    }
                                                    TerminalSessionManager.appendAgyLine("> $toolDesc", isCommand = true)
                                                } else {
                                                    synchronized<Unit>(activeNotificationSteps) {
                                                        if (activeNotificationSteps.remove(notificationStepId) != null) {
                                                            ForegroundNotification.updateExecution(
                                                                notification,
                                                                activeNotificationSteps.values.lastOrNull() ?: notification.text
                                                            )
                                                        }
                                                    }
                                                    if (!stepDetail.isNullOrBlank()) {
                                                        TerminalSessionManager.appendAgyLine(stepDetail)
                                                    }
                                                }

                                                val now = System.currentTimeMillis()
                                                if (state != "ACTIVE" || now - lastStepUpdateMs > 300L) {
                                                    lastStepUpdateMs = now
                                                    val liveParsed = if (now - lastTranscriptPollMs > 3000L || state != "ACTIVE") {
                                                        lastTranscriptPollMs = now
                                                        parseTranscriptTurn(appContext, activeCliConvId)
                                                    } else null
                                                    val liveThinking = truncateStepDetail(liveParsed?.thinking, MAX_THOUGHT_DETAIL_CHARS)
                                                    val liveThoughts = liveParsed?.steps?.filter { it.kind == AgentStepKind.THOUGHT }
                                                        ?.map { it.copy(detail = truncateStepDetail(it.detail, MAX_THOUGHT_DETAIL_CHARS)) }
                                                        .orEmpty()
                                                    val targetAsstId = synchronized(turnState.lock) {
                                                        if (turnState.outputSb.isNotEmpty()) {
                                                            turnState.needParagraphBreak = true
                                                        }
                                                        turnState.currentAssistantMsgId
                                                    }
                                                    val hasToolCallId = toolCallId.isNotBlank()

                                                    updateConvMessages(convId) { list ->
                                                        val ownerMsgId = if (hasToolCallId) {
                                                            list.firstOrNull { m -> m.steps.any { it.id == stableStepId } }?.id ?: targetAsstId
                                                        } else {
                                                            targetAsstId
                                                        }
                                                        list.map { msg ->
                                                            if (msg.id == ownerMsgId) {
                                                                val curSteps = msg.steps
                                                                val completedSteps = curSteps.map { if (it.kind == AgentStepKind.THOUGHT && !it.isCompleted) it.copy(isCompleted = true) else it }
                                                                val existingIdx = completedSteps.indexOfFirst {
                                                                    it.id == stableStepId || (rawToolName.isNotBlank() && it.title == stepTitle && it.kind == stepKind)
                                                                }
                                                                val baseSteps = if (existingIdx >= 0) {
                                                                    val prev = completedSteps[existingIdx]
                                                                    val mergedStep = if (rawToolName.isBlank()) {
                                                                        prev.copy(
                                                                            detail = safeDetail ?: prev.detail,
                                                                            isCompleted = state != "ACTIVE"
                                                                        )
                                                                    } else {
                                                                        execStep.copy(
                                                                            detail = safeDetail ?: prev.detail
                                                                        )
                                                                    }
                                                                    completedSteps.toMutableList().apply { set(existingIdx, mergedStep) }
                                                                } else {
                                                                    completedSteps + execStep
                                                                }
                                                                val updatedSteps = if (liveThoughts.isNotEmpty() && baseSteps.none { it.kind == AgentStepKind.THOUGHT }) {
                                                                    liveThoughts + baseSteps
                                                                } else {
                                                                    baseSteps
                                                                }
                                                                msg.copy(steps = updatedSteps, thinking = liveThinking ?: msg.thinking)
                                                            } else msg
                                                        }
                                                    }
                                                    if (state != "ACTIVE") {
                                                        lastDiskCheckpointMs = maybeSaveExecutionCheckpoint(appContext, convId, lastDiskCheckpointMs)
                                                    }
                                                }
                                            } else if (stepType == "thought" || stepType == "reasoning") {
                                                val rawText = stepUpdate.optString("text", "")
                                                val textDelta = stepUpdate.optString("text_delta", "")
                                                if (rawText.isNotEmpty()) {
                                                    activeThoughtSb.clear()
                                                    activeThoughtSb.append(rawText)
                                                } else if (textDelta.isNotEmpty()) {
                                                    activeThoughtSb.append(textDelta)
                                                }
                                                if (activeThoughtSb.length > 32_768) {
                                                    activeThoughtSb.delete(0, activeThoughtSb.length - 32_768)
                                                }
                                                val thoughtText = truncateStepDetail(activeThoughtSb.toString(), MAX_THOUGHT_DETAIL_CHARS).orEmpty()
                                                val now = System.currentTimeMillis()
                                                if (activeThoughtStartMs == 0L) {
                                                    activeThoughtStartMs = now
                                                }
                                                val rawDur = stepUpdate.optDouble("duration_seconds", 0.0).toInt()
                                                val duration = if (rawDur > 0) {
                                                    rawDur
                                                } else {
                                                    ((now - activeThoughtStartMs) / 1000L).toInt().coerceAtLeast(1)
                                                }
                                                val isDone = state == "DONE"
                                                val targetAsstId = synchronized(turnState.lock) {
                                                    if (turnState.outputSb.isNotEmpty()) {
                                                        turnState.needParagraphBreak = true
                                                    }
                                                    turnState.currentAssistantMsgId
                                                }
                                                val thoughtStep = AgentExecutionStep(
                                                    id = "step_live_thought_${targetAsstId}_${thoughtSeq}",
                                                    kind = AgentStepKind.THOUGHT,
                                                    title = "Thought",
                                                    detail = thoughtText,
                                                    durationSeconds = duration,
                                                    isCompleted = isDone
                                                )
                                                if (isDone || now - lastStepUpdateMs > 150L) {
                                                    lastStepUpdateMs = now
                                                    if (thoughtText.isNotBlank() && isDone) {
                                                        TerminalSessionManager.appendAgyLine("* Thinking (${duration}s): ${thoughtText.replace('\n', ' ').take(200)}")
                                                    }
                                                    updateConvMessages(convId) { list ->
                                                        list.map { msg ->
                                                            if (msg.id == targetAsstId) {
                                                                val curSteps = msg.steps
                                                                val updated = if (curSteps.isNotEmpty() && curSteps.last().kind == AgentStepKind.THOUGHT && !curSteps.last().isCompleted) {
                                                                    curSteps.dropLast(1) + curSteps.last().copy(
                                                                        detail = thoughtText,
                                                                        durationSeconds = duration,
                                                                        isCompleted = isDone
                                                                    )
                                                                } else {
                                                                    curSteps.map { it.copy(isCompleted = true) } + thoughtStep
                                                                }
                                                                msg.copy(thinking = thoughtText.ifBlank { msg.thinking }, steps = updated)
                                                            } else msg
                                                        }
                                                    }
                                                }
                                                if (isDone) {
                                                    liveThoughtDurations.add(duration)
                                                    thoughtSeq++
                                                    activeThoughtStartMs = 0L
                                                    activeThoughtSb.clear()
                                                    lastDiskCheckpointMs = maybeSaveExecutionCheckpoint(appContext, convId, lastDiskCheckpointMs)
                                                }
                                            } else if (stepType == "agent_response") {
                                                val respDur = stepUpdate.optDouble("duration_seconds", 0.0).toInt()
                                                if (respDur > 0) {
                                                    lastAgentResponseDurationSec = respDur
                                                }
                                                val textDelta = stepUpdate.optString("text_delta", "")
                                                if (textDelta.isNotEmpty()) {
                                                    synchronized<Unit>(activeNotificationSteps) {
                                                        if (activeNotificationSteps.isEmpty()) {
                                                            ForegroundNotification.updateExecution(
                                                                notification, appContext.getString(R.string.notification_agent_responding)
                                                            )
                                                        }
                                                    }
                                                    val (targetAsstId, currentOutput) = synchronized(turnState.lock) {
                                                        if (turnState.needParagraphBreak && turnState.outputSb.isNotEmpty() &&
                                                            !turnState.outputSb.endsWith("\n") && !textDelta.startsWith("\n")
                                                        ) {
                                                            turnState.outputSb.append("\n\n")
                                                        }
                                                        turnState.needParagraphBreak = false
                                                        turnState.outputSb.append(textDelta)
                                                        turnState.currentAssistantMsgId to turnState.outputSb.toString()
                                                    }
                                                    val now = System.currentTimeMillis()
                                                    if (now - lastStreamUpdateMs > 200L) {
                                                        lastStreamUpdateMs = now
                                                        updateConvMessages(convId) { list ->
                                                            list.map { msg ->
                                                                if (msg.id == targetAsstId) {
                                                                    val finalizedSteps = msg.steps.map { step ->
                                                                        if (step.kind == AgentStepKind.THOUGHT && !step.isCompleted) {
                                                                            step.copy(isCompleted = true)
                                                                        } else step
                                                                    }
                                                                    msg.copy(content = currentOutput, steps = finalizedSteps)
                                                                } else msg
                                                            }
                                                        }
                                                        lastDiskCheckpointMs = maybeSaveExecutionCheckpoint(appContext, convId, lastDiskCheckpointMs)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    "result" -> {
                                        val resultObj = json.optJSONObject("result")
                                        val finalResponse = resultObj?.optString("response")
                                        val resultStatus = resultObj?.optString("status").orEmpty()
                                        val errNode = resultObj?.opt("error") ?: json.opt("error")
                                        var targetAsstId = ""
                                        var currentOutput = ""
                                        var steerCount = 0
                                        synchronized(turnState.lock) {
                                            if (resultStatus.equals("ERROR", ignoreCase = true) ||
                                                (errNode != null && errNode != JSONObject.NULL)
                                            ) {
                                                turnState.errorPayloads.add(trimmed)
                                            }
                                            if (!finalResponse.isNullOrBlank() && !turnState.hasSplitBubble) {
                                                if (turnState.outputSb.isEmpty()) {
                                                    turnState.outputSb.append(finalResponse)
                                                }
                                            } else if (errNode != null && errNode != JSONObject.NULL && turnState.outputSb.isEmpty()) {
                                                val errText = when (errNode) {
                                                    is JSONObject -> errNode.optString("message").ifBlank { errNode.toString() }
                                                    is String -> errNode
                                                    else -> resultObj?.optString("message").orEmpty()
                                                }.trim()
                                                if (errText.isNotBlank()) {
                                                    turnState.outputSb.append(errText)
                                                }
                                            }
                                            targetAsstId = turnState.currentAssistantMsgId
                                            currentOutput = turnState.outputSb.toString().trim()
                                            steerCount = turnState.steerCount
                                        }
                                        if (currentOutput.isNotBlank()) {
                                            TerminalSessionManager.appendAgyLine(currentOutput)
                                            val liveParsed = parseTranscriptTurn(appContext, activeCliConvId)
                                            val liveThinking = truncateStepDetail(liveParsed.thinking, MAX_THOUGHT_DETAIL_CHARS)
                                            val liveTranscriptSteps = if (steerCount == 0) {
                                                liveParsed.steps?.map {
                                                    it.copy(detail = truncateStepDetail(it.detail, if (it.kind == AgentStepKind.THOUGHT) MAX_THOUGHT_DETAIL_CHARS else MAX_STEP_DETAIL_CHARS))
                                                }
                                            } else null
                                            updateConvMessages(convId) { list ->
                                                list.map { msg ->
                                                    if (msg.id == targetAsstId) {
                                                        msg.copy(
                                                            content = currentOutput,
                                                            thinking = liveThinking ?: msg.thinking,
                                                            steps = liveTranscriptSteps ?: msg.steps
                                                        )
                                                    } else msg
                                                }
                                            }
                                        }
                                    }
                                    "acp_error", "error" -> {
                                        val errMsg = json.optString("message").ifBlank {
                                            json.optJSONObject("error")?.optString("message").orEmpty()
                                        }.ifBlank { trimmed }
                                        TerminalSessionManager.appendAgyLine(errMsg)
                                        val (targetAsstId, currentOutput) = synchronized(turnState.lock) {
                                            turnState.errorPayloads.add(trimmed)
                                            if (turnState.outputSb.isNotEmpty() && !turnState.outputSb.endsWith("\n")) {
                                                turnState.outputSb.append("\n")
                                            }
                                            turnState.outputSb.append(errMsg)
                                            turnState.currentAssistantMsgId to turnState.outputSb.toString()
                                        }
                                        updateConvMessages(convId) { list ->
                                            list.map { msg ->
                                                if (msg.id == targetAsstId) {
                                                    msg.copy(content = currentOutput)
                                                } else msg
                                            }
                                        }
                                    }
                                    else -> {
                                        if (json.has("error") ||
                                            json.optString("status").equals("PERMISSION_DENIED", ignoreCase = true) ||
                                            json.optString("reason").equals("VALIDATION_REQUIRED", ignoreCase = true) ||
                                            trimmed.contains("validation_url")
                                        ) {
                                            val errMsg = json.optJSONObject("error")?.optString("message").orEmpty()
                                                .ifBlank { json.optString("message") }
                                            synchronized(turnState.lock) {
                                                turnState.errorPayloads.add(trimmed)
                                                if (errMsg.isNotBlank() && turnState.outputSb.isEmpty()) {
                                                    turnState.outputSb.append(errMsg)
                                                }
                                            }
                                        }
                                    }
                                }
                            } catch (e: Exception) {
                                TerminalSessionManager.appendAgyLine(line)
                                val (targetAsstId, currentOutput) = synchronized(turnState.lock) {
                                    if (turnState.rawDiagnosticSb.length < 32_768) {
                                        turnState.rawDiagnosticSb.append(line).append('\n')
                                    }
                                    turnState.outputSb.append(line).append("\n")
                                    turnState.currentAssistantMsgId to turnState.outputSb.toString()
                                }
                                val now = System.currentTimeMillis()
                                if (now - lastStreamUpdateMs > 250L) {
                                    lastStreamUpdateMs = now
                                    updateConvMessages(convId) { list ->
                                        list.map { msg ->
                                            if (msg.id == targetAsstId) {
                                                msg.copy(content = currentOutput)
                                            } else msg
                                        }
                                    }
                                }
                            }
                        } else if (trimmed.isNotEmpty()) {
                            if (!trimmed.startsWith("Get:") && !trimmed.startsWith("#") && !trimmed.startsWith("Unpacking")) {
                                TerminalSessionManager.appendAgyLine(line)
                                val (targetAsstId, currentOutput) = synchronized(turnState.lock) {
                                    if (turnState.rawDiagnosticSb.length < 32_768) {
                                        turnState.rawDiagnosticSb.append(line).append('\n')
                                    }
                                    turnState.outputSb.append(line).append("\n")
                                    turnState.currentAssistantMsgId to turnState.outputSb.toString()
                                }
                                val now = System.currentTimeMillis()
                                if (now - lastStreamUpdateMs > 250L) {
                                    lastStreamUpdateMs = now
                                    updateConvMessages(convId) { list ->
                                        list.map { msg ->
                                            if (msg.id == targetAsstId) {
                                                msg.copy(content = currentOutput)
                                            } else msg
                                        }
                                    }
                                }
                            }
                        }
                    }

                        val memoryModeSnapshot = uiVm().contextMemoryMode.value
                        val promptDecoratorForTurn: ((Boolean) -> String)? = if (currentTurn == 1) {
                            { wasResumed -> turnContextPrep.decoratePrompt(currentPrompt, wasResumed, memoryModeSnapshot) }
                        } else null

                        exitCode = EngineExecutor.executeAgyAcpTurn(
                            context = appContext,
                            prompt = currentPrompt,
                            cliModelId = cliId.ifBlank { uiVm().selectedModel.value.ifBlank { null } },
                            thinkingEffort = uiVm().thinkingBudget.value,
                            agentMode = agentMode,
                            agentName = selectedAgentName.ifBlank { null },
                            skipPermissions = shouldSkipPermissions,
                            sessionToResume = sessionToResume,
                            workingDir = validWsDir,
                            conversationId = convId,
                            promptDecorator = promptDecoratorForTurn,
                            initialPendingSteers = {
                                synchronized(turnState.lock) {
                                    turnState.acpDispatchedInitialPrompt = true
                                    val buffered = turnState.pendingBeforeAcpBuffer.toList()
                                    turnState.pendingBeforeAcpBuffer.clear()
                                    buffered
                                }
                            },
                            onSteerFallback = { remaining ->
                                synchronized(turnState.lock) {
                                    fallbackSteerQueue.addAll(remaining)
                                }
                            },
                            onPermissionRequest = { promptReq ->
                                val latch = java.util.concurrent.CountDownLatch(1)
                                permissionDecision = null
                                permissionLatch = latch
                                activePermissionPrompt = promptReq
                                uiVm().mutablePendingPermissionPrompt.value = promptReq
                                latch.await(180_000L, java.util.concurrent.TimeUnit.MILLISECONDS)
                                activePermissionPrompt = null
                                uiVm().mutablePendingPermissionPrompt.value = null
                                permissionDecision
                            },
                            onQuestionRequest = { questionReq ->
                                val latch = java.util.concurrent.CountDownLatch(1)
                                questionAnswers = null
                                questionLatch = latch
                                activeQuestionPrompt = questionReq
                                uiVm().mutablePendingQuestionPrompt.value = questionReq
                                latch.await(300_000L, java.util.concurrent.TimeUnit.MILLISECONDS)
                                activeQuestionPrompt = null
                                uiVm().mutablePendingQuestionPrompt.value = null
                                questionAnswers
                            },
                            onOutputLine = onAgyLine
                        ).let { acpCode ->
                            if (acpCode == EngineExecutor.ACP_UNAVAILABLE) {
                                val fallbackPrompt = promptDecoratorForTurn?.invoke(false) ?: currentPrompt
                                val cliArgs = args.toMutableList().apply {
                                    if (isNotEmpty()) set(lastIndex, fallbackPrompt)
                                }
                                EngineExecutor.executeAgy(appContext, cliArgs, workingDir = validWsDir, conversationId = convId, onOutputLine = onAgyLine)
                            } else acpCode
                        }

                        val (targetAsstIdAfterTurn, finalCurrentOutput) = synchronized(turnState.lock) {
                            turnState.currentAssistantMsgId to turnState.outputSb.toString()
                        }
                        if (finalCurrentOutput.isNotEmpty()) {
                            updateConvMessages(convId) { list ->
                                list.map { msg ->
                                    if (msg.id == targetAsstIdAfterTurn && msg.content != finalCurrentOutput) {
                                        msg.copy(content = finalCurrentOutput)
                                    } else msg
                                }
                            }
                        }

                        latestDiagnostics = synchronized(turnState.lock) {
                            buildString {
                                if (turnState.errorPayloads.isNotEmpty()) {
                                    append(turnState.errorPayloads.joinToString("\n"))
                                    append('\n')
                                }
                                if (turnState.rawDiagnosticSb.isNotEmpty()) {
                                    append(turnState.rawDiagnosticSb.toString())
                                    append('\n')
                                }
                                append(finalCurrentOutput)
                            }
                        }
                        validationRequired = AccountVerificationHelper.isVerificationRequiredError(
                            output = finalCurrentOutput,
                            diagnosticPayload = latestDiagnostics,
                            exitCode = exitCode
                        )
                        authRequired = !validationRequired && (
                            finalCurrentOutput.contains("authentication required", ignoreCase = true) ||
                                finalCurrentOutput.contains("authentication failed", ignoreCase = true) ||
                                finalCurrentOutput.contains("visit the url to log in", ignoreCase = true)
                            )

                        val intermediateParsed = parseTranscriptTurn(appContext, activeCliConvId)
                        val transcriptResponse = intermediateParsed.assistantResponse
                        val hasTextOutput = finalCurrentOutput.isNotBlank() || !transcriptResponse.isNullOrBlank()
                        val liveTranscriptSteps = intermediateParsed.steps
                        val hasExecutedSteps = !liveTranscriptSteps.isNullOrEmpty()
                        lastDiskCheckpointMs = maybeSaveExecutionCheckpoint(appContext, convId, lastDiskCheckpointMs, minIntervalMs = 2_000L)

                        val hasImmediateFollowUp = immediateSteerConversations[convId] == true
                        if (fallbackSteerQueue.isNotEmpty() && exitCode == 0 && !authRequired && !validationRequired) {
                            autoContinue = true
                        } else if (hasImmediateFollowUp) {
                            autoContinue = false
                            addLog("Agent", "Yielding at step boundary for follow-up message (conv=$convId)")
                        } else if (exitCode != 0 || authRequired || validationRequired || hasTextOutput || !hasExecutedSteps) {
                            autoContinue = false
                        } else {
                            addLog("Agent", "Turn $currentTurn completed with intermediate tool execution. Continuing to next turn for completion...")
                        }
                    }

                    uiVm().authDelegate.setPendingAuthUrl(null)

                    if (exitCode == 0 && !validationRequired) {
                        OAuthManager.checkAndImportExistingToken(appContext)
                        OAuthManager.syncCompanionStateFiles(appContext)
                        uiVm().refreshAuthState(appContext)
                    } else if (authRequired) {
                        uiVm().authDelegate.showGoogleSignInDialog()
                    }

                    var finalAsstMsgId = ""
                    var finalTurnStartMs = 0L
                    var finalRawOut = ""
                    var finalHasSplit = false
                    var finalSteerCount = 0
                    synchronized(turnState.lock) {
                        finalAsstMsgId = turnState.currentAssistantMsgId
                        finalTurnStartMs = turnState.currentTurnStartMs
                        finalRawOut = turnState.outputSb.toString().trim()
                        finalHasSplit = turnState.hasSplitBubble
                        finalSteerCount = turnState.steerCount
                    }

                    val elapsedSec = ((System.currentTimeMillis() - finalTurnStartMs) / 1000).coerceAtLeast(1)
                    val durText = if (elapsedSec >= 60) "${elapsedSec / 60}m" else "${elapsedSec}s"
                    val turnChanges = computeTurnFileChanges(appContext, validWsDir?.absolutePath ?: uiVm().workspacePath.value)

                    val currentAsstMsg = (conversationLiveMessages[convId]
                        ?: if (uiVm().activeConversationId.value == convId) uiVm().mutableChatMessages.value else emptyList())
                        .find { it.id == finalAsstMsgId }
                    val currentSteps = currentAsstMsg?.steps.orEmpty()
                    val finalParsed = parseTranscriptTurn(appContext, activeCliConvId)
                    val finalThinking = truncateStepDetail(
                        if (finalSteerCount == 0) {
                            finalParsed.thinking ?: currentSteps.find { it.kind == AgentStepKind.THOUGHT }?.detail ?: currentAsstMsg?.thinking
                        } else {
                            currentAsstMsg?.thinking ?: currentSteps.find { it.kind == AgentStepKind.THOUGHT }?.detail ?: finalParsed.thinking
                        },
                        MAX_THOUGHT_DETAIL_CHARS
                    )

                    val transcriptSteps = if (finalSteerCount == 0) finalParsed.steps else null
                    val rawFinalSteps = if (!transcriptSteps.isNullOrEmpty()) {
                        val liveThoughtSteps = currentSteps.filter { it.kind == AgentStepKind.THOUGHT }
                        var thoughtIdx = 0
                        transcriptSteps.map { step ->
                            if (step.kind == AgentStepKind.THOUGHT) {
                                val resolvedDur = step.durationSeconds
                                    ?: liveThoughtDurations.getOrNull(thoughtIdx)
                                    ?: liveThoughtSteps.getOrNull(thoughtIdx)?.durationSeconds
                                    ?: if (thoughtIdx == 0 && lastAgentResponseDurationSec > 0) lastAgentResponseDurationSec else null
                                thoughtIdx++
                                step.copy(durationSeconds = resolvedDur, isCompleted = true)
                            } else {
                                step
                            }
                        }
                    } else if (currentSteps.isNotEmpty()) {
                        val hasThought = currentSteps.any { it.kind == AgentStepKind.THOUGHT }
                        if (!hasThought && finalThinking != null && !finalHasSplit) {
                            val thoughtStep = AgentExecutionStep(
                                id = "step_thought_final",
                                kind = AgentStepKind.THOUGHT,
                                title = "Thought",
                                detail = finalThinking,
                                durationSeconds = elapsedSec.toInt(),
                                isCompleted = true
                            )
                            listOf(thoughtStep) + currentSteps.map { it.copy(isCompleted = true) }
                        } else {
                            currentSteps.map { it.copy(isCompleted = true) }
                        }
                    } else if (finalThinking != null && !finalHasSplit) {
                        listOf(
                            AgentExecutionStep(
                                id = "step_thought_final",
                                kind = AgentStepKind.THOUGHT,
                                title = "Thought",
                                detail = finalThinking,
                                durationSeconds = elapsedSec.toInt(),
                                isCompleted = true
                            )
                        )
                    } else {
                        emptyList()
                    }
                    val finalSteps = rawFinalSteps.map { step ->
                        val maxLen = if (step.kind == AgentStepKind.THOUGHT) MAX_THOUGHT_DETAIL_CHARS else MAX_STEP_DETAIL_CHARS
                        step.copy(detail = truncateStepDetail(step.detail, maxLen))
                    }

                    val transcriptResponse = if (!finalHasSplit) finalParsed.assistantResponse else null
                    val hasToolSteps = finalSteps.any { it.kind != AgentStepKind.THOUGHT }
                    val combinedPayloadForVerification = buildString {
                        if (latestDiagnostics.isNotBlank()) append(latestDiagnostics).append('\n')
                        if (finalRawOut.isNotBlank()) append(finalRawOut).append('\n')
                        if (!transcriptResponse.isNullOrBlank()) append(transcriptResponse)
                    }
                    val isVerificationRequired = validationRequired || AccountVerificationHelper.isVerificationRequiredError(
                        output = finalRawOut.ifBlank { transcriptResponse.orEmpty() },
                        diagnosticPayload = combinedPayloadForVerification,
                        exitCode = exitCode,
                        hasToolSteps = hasToolSteps
                    )
                    val resolvedVerificationUrl = if (isVerificationRequired) {
                        AccountVerificationHelper.resolveVerificationUrl(
                            context = appContext,
                            payloadText = combinedPayloadForVerification,
                            signedInEmail = uiVm().userEmail.value
                        ).also { url ->
                            addLog("Auth", "Google account verification required (urlExtracted=${url != null})")
                        }
                    } else null
                    val effectiveExitCode = if (isVerificationRequired && exitCode == 0) 1 else exitCode

                    val finalContent = if (isVerificationRequired) {
                        appContext.getString(R.string.chat_verification_required_summary)
                    } else if (effectiveExitCode != 0 && authRequired) {
                        appContext.getString(R.string.chat_auth_required_error)
                    } else if (finalRawOut.isNotEmpty()) {
                        finalRawOut
                    } else if (!transcriptResponse.isNullOrBlank()) {
                        transcriptResponse
                    } else if (finalSteps.isNotEmpty()) {
                        val executedNames = finalSteps.filter { it.kind != AgentStepKind.THOUGHT }.map { it.title }
                        if (executedNames.isNotEmpty()) {
                            appContext.getString(R.string.chat_step_execution_finished, executedNames.joinToString(", "))
                        } else {
                            appContext.getString(R.string.chat_inspection_finished)
                        }
                    } else {
                        appContext.getString(R.string.chat_task_completed)
                    }

                    addLog("Agent", "Turn completed ($durText). Output: ${finalContent.take(150)}")
                    TerminalSessionManager.appendAgyLine("[AGY] Turn $currentTurn completed ($durText)")

                    updateConvMessages(convId) { list ->
                        list.map { msg ->
                            if (msg.id == finalAsstMsgId) {
                                val summaryParts = mutableListOf<String>()
                                if (finalSteps.any { it.kind == AgentStepKind.ANALYZED }) summaryParts.add("Explored file")
                                if (finalSteps.any { it.kind == AgentStepKind.COMMAND }) summaryParts.add("ran commands")
                                if (finalSteps.any { it.kind == AgentStepKind.EDITED } || (turnChanges != null && turnChanges.totalFiles > 0)) summaryParts.add("edited file")
                                val actSummary = if (summaryParts.isNotEmpty()) summaryParts.joinToString(", ") else null

                                msg.copy(
                                    status = if (effectiveExitCode == 0) MessageStatus.SENT else MessageStatus.ERROR,
                                    content = finalContent,
                                    thinking = finalThinking,
                                    durationText = durText,
                                    actionSummary = actSummary,
                                    fileChanges = turnChanges,
                                    steps = finalSteps,
                                    verificationUrl = resolvedVerificationUrl
                                )
                            } else msg
                        }
                    }

                    if (uiVm().notifyOnCompletion.value) {
                        val activeTitle = uiVm().conversationHistory.value.firstOrNull { it.id == convId }?.title
                            ?: uiVm().conversationTitle.value
                        AgentCompletionNotification.notifyTurnFinished(
                            context = appContext,
                            conversationTitle = activeTitle,
                            responsePreview = finalContent,
                            durationText = durText,
                            isError = effectiveExitCode != 0
                        )
                    }

                    if (autoTitleSeed != null && effectiveExitCode == 0 && !authRequired && !isVerificationRequired && finalContent.isNotBlank()) {
                        uiVm().launchContextualAutoTitle(
                            context = appContext,
                            convId = convId,
                            expectedCurrentTitle = autoTitleSeed,
                            userPrompt = prompt,
                            assistantResponse = finalContent
                        )
                    }
                }
            } catch (e: Throwable) {
                val targetAsstId = synchronized(turnState.lock) { turnState.currentAssistantMsgId }
                if (e is kotlinx.coroutines.CancellationException) {
                    updateConvMessages(convId) { list ->
                        list.mapNotNull { msg ->
                            if (msg.id != targetAsstId) {
                                msg
                            } else if (msg.content.isBlank() && msg.steps.isEmpty() && msg.thinking.isNullOrBlank()) {
                                null
                            } else {
                                val finalizedSteps = msg.steps.map { step ->
                                    if (!step.isCompleted) step.copy(isCompleted = true) else step
                                }
                                msg.copy(
                                    status = MessageStatus.SENT,
                                    content = if (msg.content.isBlank()) "*[Stopped — ${finalizedSteps.size} step(s) recorded]*" else msg.content,
                                    steps = finalizedSteps,
                                    thinking = null
                                )
                            }
                        }
                    }
                } else {
                    val errorMsg = "Execution error: ${e.message}"
                    updateConvMessages(convId) { list ->
                        list.map { msg ->
                            if (msg.id == targetAsstId) {
                                val finalizedSteps = msg.steps.map { step ->
                                    if (!step.isCompleted) step.copy(isCompleted = true) else step
                                }
                                msg.copy(
                                    status = MessageStatus.ERROR,
                                    content = errorMsg,
                                    steps = finalizedSteps,
                                    thinking = null
                                )
                            } else msg
                        }
                    }
                    if (uiVm().notifyOnCompletion.value) {
                        val activeTitle = uiVm().conversationHistory.value.firstOrNull { it.id == convId }?.title
                            ?: uiVm().conversationTitle.value
                        AgentCompletionNotification.notifyTurnFinished(
                            context = appContext,
                            conversationTitle = activeTitle,
                            responsePreview = errorMsg,
                            durationText = null,
                            isError = true
                        )
                    }
                }
            } finally {
                wakeLockRenewJob?.cancel()
                ForegroundNotification.endExecution(notification)
                executionWakeLock.release()
                TurnRecoveryManager.clearTurn(appContext, convId)
                val wasStoppedByUser = stoppedByUserConversations.remove(convId) == true
                immediateSteerConversations.remove(convId)
                activeTurnStates.remove(convId, turnState)
                executingConversations.remove(convId)
                if (executingConversations.isEmpty() && NotificationActionBus.get() == null) {
                    activeHeadlessRunner = null
                }
                val currentJob = currentCoroutineContext()[Job]
                if (currentJob != null) {
                    activeExecutionJobs.remove(convId, currentJob)
                } else {
                    activeExecutionJobs.remove(convId)
                }
                val vm = uiVm()
                if (vm.activeConversationId.value == convId) {
                    vm.mutableIsExecuting.value = false
                    vm.mutableActiveWorkingStatus.value = null
                    vm.mutableRunningTasks.value = emptyList()
                    vm.mutableRunningSubagents.update { list -> list.map { it.copy(isRunning = false) } }
                } else {
                    vm.mutableIsExecuting.value = isConversationExecuting(vm.activeConversationId.value)
                }
                val currentList = conversationLiveMessages[convId] ?: if (vm.activeConversationId.value == convId) vm.mutableChatMessages.value else emptyList()
                if (currentList.isNotEmpty()) {
                    vm.conversationManagerDelegate.updateConversationHistoryDirect { list ->
                        list.map { if (it.id == convId) it.copy(messageCount = currentList.size, timestamp = System.currentTimeMillis()) else it }
                    }
                    vm.saveConversationHistory(appContext)
                    saveMessagesForConversation(appContext, convId, currentList)
                    val convTitle = vm.conversationHistory.value.firstOrNull { it.id == convId }?.title ?: vm.conversationTitle.value
                    val projPath = validWsDir?.absolutePath ?: convProjectPath ?: vm.workspacePath.value
                    ProjectContextMemoryService.updateMemoryForConversation(
                        context = appContext,
                        convId = convId,
                        title = convTitle,
                        projectPath = projPath,
                        cliSessionId = convIdToCliSessionId[convId],
                        messages = currentList
                    )
                }
                if (!wasStoppedByUser) {
                    vm.processNextQueuedMessage(appContext, convId)
                }
                if (!isCustomApiTurn && OAuthManager.hasToken(appContext)) {
                    vm.refreshUserQuota(appContext)
                }
            }
        }
        activeExecutionJobs[convId] = job
        job.invokeOnCompletion { ForegroundNotification.endExecution(notification) }
        job.start()
    }

    private suspend fun executeCustomApiTurn(
        appContext: Context,
        convId: String,
        initialAssistantMsgId: String,
        turnState: ActiveTurnState,
        notification: ForegroundNotification.Execution,
        prompt: String,
        rawCliId: String,
        priorMessagesBeforeCurrentTurn: List<ChatMessage>,
        attachments: List<AttachedFile>,
        validWsDir: File?,
        convProjectPath: String?,
        autoTitleSeed: String?
    ) {
        val vm = uiVm()
        val modelId = CustomApiModelsService.rawModelId(rawCliId)
        val baseUrl = vm.customApiBaseUrl.value
        val apiKey = vm.customApiKey.value
        val protocol = vm.customApiProtocol.value

        val stagedPrompt = stageAttachmentsAndBuildPrompt(
            context = appContext,
            convId = convId,
            prompt = prompt,
            attachments = attachments,
            readToolName = "read_file"
        )
        val convTitleForMemory = vm.conversationHistory.value.firstOrNull { it.id == convId }?.title
            ?: vm.conversationTitle.value
        val projectPathForMemory = validWsDir?.absolutePath ?: convProjectPath ?: vm.workspacePath.value
        val turnContextPrep = ProjectContextMemoryService.prepareContextForTurn(
            context = appContext,
            convId = convId,
            title = convTitleForMemory,
            projectPath = projectPathForMemory,
            cliSessionId = null,
            priorMessages = priorMessagesBeforeCurrentTurn
        )

        addLog("CustomAPI", "Turn started: model='$modelId', protocol='$protocol', baseUrl='$baseUrl'")
        TerminalSessionManager.ensureAgyLiveSession(autoSwitch = false)
        TerminalSessionManager.appendAgyLine("[API] Turn started (model: $modelId)", isCommand = true)
        if (validWsDir != null) {
            addLog("CustomAPI", "Workspace: ${validWsDir.absolutePath}")
            TerminalSessionManager.appendAgyLine("Working Directory: ${validWsDir.absolutePath}")
        }

        val effectiveProj = validWsDir?.absolutePath ?: vm.workspacePath.value
        val currentSec = effectiveSecurityPreset(effectiveProj)
        val nonWsPolicy = effectiveNonWorkspaceAccess(effectiveProj)
        val netPolicy = effectiveInternetAccess(effectiveProj)
        val netAllowlist = vm.browserAllowlist.value
        val thoughtSb = StringBuilder()
        var thoughtStartMs = 0L
        var lastStreamUpdateMs = 0L
        var lastStepUpdateMs = 0L
        var lastDiskCheckpointMs = maybeSaveExecutionCheckpoint(appContext, convId, 0L, minIntervalMs = 0L)

        val customMemMode = vm.contextMemoryMode.value
        val customProjMemory = when {
            customMemMode.equals(ProjectContextMemoryService.MEMORY_MODE_OFF, ignoreCase = true) -> null
            customMemMode.equals(ProjectContextMemoryService.MEMORY_MODE_PC_CLEAN, ignoreCase = true) -> {
                if (priorMessagesBeforeCurrentTurn.isEmpty()) null else turnContextPrep.projectMemory.take(1500).takeIf { it.isNotBlank() }
            }
            else -> turnContextPrep.projectMemory.takeIf { it.isNotBlank() }
        }
        val result = CustomApiExecutor.executeTurn(
            context = appContext,
            baseUrl = baseUrl,
            apiKey = apiKey,
            protocol = protocol,
            modelId = modelId,
            prompt = stagedPrompt,
            priorMessages = priorMessagesBeforeCurrentTurn,
            attachments = attachments,
            workingDir = validWsDir,
            securityPreset = currentSec,
            projectMemoryContext = customProjMemory,
            conversationId = convId,
            nonWorkspaceFileAccess = nonWsPolicy,
            internetAccess = netPolicy,
            internetAllowlistRaw = netAllowlist,
            onPermissionRequest = { promptReq ->
                val latch = java.util.concurrent.CountDownLatch(1)
                permissionDecision = null
                permissionLatch = latch
                activePermissionPrompt = promptReq
                uiVm().mutablePendingPermissionPrompt.value = promptReq
                latch.await(180_000L, java.util.concurrent.TimeUnit.MILLISECONDS)
                activePermissionPrompt = null
                uiVm().mutablePendingPermissionPrompt.value = null
                permissionDecision
            },
            onQuestionRequest = { questionReq ->
                val latch = java.util.concurrent.CountDownLatch(1)
                questionAnswers = null
                questionLatch = latch
                activeQuestionPrompt = questionReq
                uiVm().mutablePendingQuestionPrompt.value = questionReq
                latch.await(300_000L, java.util.concurrent.TimeUnit.MILLISECONDS)
                activeQuestionPrompt = null
                uiVm().mutablePendingQuestionPrompt.value = null
                questionAnswers
            },
            onSubagentUpdate = { sub ->
                uiVm().mutableRunningSubagents.update { list ->
                    val idx = list.indexOfFirst { it.id == sub.id }
                    if (idx >= 0) list.toMutableList().apply { set(idx, sub) }
                    else list + sub
                }
            },
            onStepUpdate = { step ->
                if (!step.isCompleted) {
                    val notifText = when (step.kind) {
                        AgentStepKind.COMMAND -> appContext.getString(R.string.notification_agent_command, step.title)
                        AgentStepKind.EDITED -> appContext.getString(R.string.notification_agent_edit, "${step.title} ${step.diff ?: ""}".trim())
                        AgentStepKind.ANALYZED -> appContext.getString(R.string.notification_agent_read, "${step.title} ${step.lines ?: ""}".trim())
                        AgentStepKind.SEARCH -> appContext.getString(R.string.notification_agent_search, step.title)
                        else -> step.title
                    }
                    ForegroundNotification.updateExecution(notification, notifText)
                    TerminalSessionManager.appendAgyLine("> ${step.title}", isCommand = true)
                } else if (!step.detail.isNullOrBlank()) {
                    TerminalSessionManager.appendAgyLine(step.detail.take(400))
                }
                val now = System.currentTimeMillis()
                if (step.isCompleted || now - lastStepUpdateMs > 250L) {
                    lastStepUpdateMs = now
                    synchronized(turnState.lock) {
                        if (turnState.outputSb.isNotEmpty()) turnState.needParagraphBreak = true
                    }
                    updateConvMessages(convId) { list ->
                        list.map { msg ->
                            if (msg.id == initialAssistantMsgId) {
                                val baseSteps = msg.steps.map {
                                    if (it.kind == AgentStepKind.THOUGHT && !it.isCompleted) it.copy(isCompleted = true) else it
                                }
                                val existingIdx = baseSteps.indexOfFirst { it.id == step.id }
                                val updatedSteps = if (existingIdx >= 0) {
                                    baseSteps.toMutableList().apply { set(existingIdx, step) }
                                } else {
                                    baseSteps + step
                                }
                                msg.copy(steps = updatedSteps)
                            } else msg
                        }
                    }
                    if (step.isCompleted) {
                        lastDiskCheckpointMs = maybeSaveExecutionCheckpoint(appContext, convId, lastDiskCheckpointMs, minIntervalMs = 2_000L)
                    }
                }
            },
            onThinkingDelta = { delta ->
                if (thoughtStartMs == 0L) thoughtStartMs = System.currentTimeMillis()
                thoughtSb.append(delta)
                if (thoughtSb.length > MAX_THOUGHT_DETAIL_CHARS) {
                    thoughtSb.delete(0, thoughtSb.length - MAX_THOUGHT_DETAIL_CHARS)
                }
                val now = System.currentTimeMillis()
                if (now - lastStepUpdateMs > 200L) {
                    lastStepUpdateMs = now
                    val thoughtText = thoughtSb.toString()
                    val durSec = ((now - thoughtStartMs) / 1000L).toInt().coerceAtLeast(1)
                    val thoughtStep = AgentExecutionStep(
                        id = "custom_thought_$initialAssistantMsgId",
                        kind = AgentStepKind.THOUGHT,
                        title = "Thought",
                        detail = thoughtText,
                        durationSeconds = durSec,
                        isCompleted = false
                    )
                    updateConvMessages(convId) { list ->
                        list.map { msg ->
                            if (msg.id == initialAssistantMsgId) {
                                val existingIdx = msg.steps.indexOfFirst { it.id == thoughtStep.id }
                                val updatedSteps = if (existingIdx >= 0) {
                                    msg.steps.toMutableList().apply { set(existingIdx, thoughtStep) }
                                } else {
                                    msg.steps + thoughtStep
                                }
                                msg.copy(thinking = thoughtText, steps = updatedSteps)
                            } else msg
                        }
                    }
                }
            },
            onTextDelta = { delta ->
                ForegroundNotification.updateExecution(notification, appContext.getString(R.string.notification_agent_responding))
                val currentOutput = synchronized(turnState.lock) {
                    if (turnState.needParagraphBreak && turnState.outputSb.isNotEmpty() &&
                        !turnState.outputSb.endsWith("\n") && !delta.startsWith("\n")
                    ) {
                        turnState.outputSb.append("\n\n")
                    }
                    turnState.needParagraphBreak = false
                    turnState.outputSb.append(delta)
                    turnState.outputSb.toString()
                }
                val now = System.currentTimeMillis()
                if (now - lastStreamUpdateMs > 180L) {
                    lastStreamUpdateMs = now
                    updateConvMessages(convId) { list ->
                        list.map { msg ->
                            if (msg.id == initialAssistantMsgId) msg.copy(content = currentOutput) else msg
                        }
                    }
                    lastDiskCheckpointMs = maybeSaveExecutionCheckpoint(appContext, convId, lastDiskCheckpointMs)
                }
            },
            onDiagnosticLog = { msg ->
                addLog("CustomAPI", msg)
                TerminalSessionManager.appendAgyLine("[API] $msg")
            }
        )

        val elapsedSec = ((System.currentTimeMillis() - turnState.currentTurnStartMs) / 1000L).coerceAtLeast(1L)
        val durText = if (elapsedSec >= 60) "${elapsedSec / 60}m" else "${elapsedSec}s"
        val turnChanges = computeTurnFileChanges(appContext, validWsDir?.absolutePath)

        val finalThinking = (result.finalThinking ?: thoughtSb.toString().trim().ifBlank { null })
            ?.let { truncateStepDetail(it, MAX_THOUGHT_DETAIL_CHARS) }
        val finalText = when {
            result.errorMessage != null && result.finalText.isBlank() -> result.errorMessage
            result.errorMessage != null -> "${result.finalText}\n\n**Error:** ${result.errorMessage}"
            result.finalText.isNotBlank() -> result.finalText
            else -> synchronized(turnState.lock) { turnState.outputSb.toString().trim() }.ifBlank {
                appContext.getString(R.string.chat_task_completed)
            }
        }

        addLog("CustomAPI", "Turn completed ($durText, exit=${result.exitCode}). Output: ${finalText.take(150)}")
        TerminalSessionManager.appendAgyLine("[API] Turn completed ($durText)")

        updateConvMessages(convId) { list ->
            list.map { msg ->
                if (msg.id == initialAssistantMsgId) {
                    val finalizedSteps = msg.steps.map { step ->
                        val maxLen = if (step.kind == AgentStepKind.THOUGHT) MAX_THOUGHT_DETAIL_CHARS else MAX_STEP_DETAIL_CHARS
                        val finalized = step.copy(
                            detail = truncateStepDetail(step.detail, maxLen),
                            isCompleted = true
                        )
                        if (finalized.kind == AgentStepKind.THOUGHT && finalThinking != null && thoughtStartMs > 0L) {
                            finalized.copy(
                                detail = finalThinking,
                                durationSeconds = ((System.currentTimeMillis() - thoughtStartMs) / 1000L).toInt().coerceAtLeast(1)
                            )
                        } else finalized
                    }
                    val summaryParts = mutableListOf<String>()
                    if (finalizedSteps.any { it.kind == AgentStepKind.ANALYZED }) summaryParts.add("Explored file")
                    if (finalizedSteps.any { it.kind == AgentStepKind.COMMAND }) summaryParts.add("ran commands")
                    if (finalizedSteps.any { it.kind == AgentStepKind.EDITED } || (turnChanges != null && turnChanges.totalFiles > 0)) summaryParts.add("edited file")
                    msg.copy(
                        status = if (result.exitCode == 0) MessageStatus.SENT else MessageStatus.ERROR,
                        content = finalText,
                        thinking = finalThinking,
                        durationText = durText,
                        actionSummary = if (summaryParts.isNotEmpty()) summaryParts.joinToString(", ") else null,
                        fileChanges = turnChanges,
                        steps = finalizedSteps
                    )
                } else msg
            }
        }

        if (vm.notifyOnCompletion.value) {
            val activeTitle = vm.conversationHistory.value.firstOrNull { it.id == convId }?.title
                ?: vm.conversationTitle.value
            AgentCompletionNotification.notifyTurnFinished(
                context = appContext,
                conversationTitle = activeTitle,
                responsePreview = finalText,
                durationText = durText,
                isError = result.exitCode != 0
            )
        }

        if (autoTitleSeed != null && result.exitCode == 0 && finalText.isNotBlank()) {
            vm.launchContextualAutoTitle(
                context = appContext,
                convId = convId,
                expectedCurrentTitle = autoTitleSeed,
                userPrompt = prompt,
                assistantResponse = finalText
            )
        }
    }

    private fun launchContextualAutoTitle(
        context: Context,
        convId: String,
        expectedCurrentTitle: String,
        userPrompt: String,
        assistantResponse: String
    ) {
        val appContext = context.applicationContext ?: context
        AntigravityApp.getApplicationScope(appContext).launch(Dispatchers.IO) {
            try {
                val activeCliId = selectedModelCliId.value
                val generated = if (CustomApiModelsService.isCustomModelId(activeCliId)) {
                    CustomApiExecutor.generateQuickTitle(
                        baseUrl = customApiBaseUrl.value,
                        apiKey = customApiKey.value,
                        protocol = customApiProtocol.value,
                        modelId = activeCliId.orEmpty(),
                        userPrompt = userPrompt,
                        assistantResponse = assistantResponse
                    )
                } else {
                    ConversationTitleGenerator.generateContextualTitle(
                        context = context,
                        userPrompt = userPrompt,
                        assistantResponse = assistantResponse,
                        availableModels = mutableCliModels.value,
                        fallbackModelId = activeCliId
                    )
                } ?: return@launch

                val currentStoredTitle = conversationHistory.value.firstOrNull { it.id == convId }?.title
                if (currentStoredTitle != expectedCurrentTitle) {
                    return@launch
                }

                conversationManagerDelegate.renameConversation(
                    newTitle = generated,
                    summaryId = convId,
                    context = context,
                    onLog = ::addLog
                )
            } catch (e: Exception) {
                addLog("Conversation", "Auto-title skipped: ${e.message}")
            }
        }
    }

    suspend fun computeTurnFileChanges(context: Context, workspacePath: String?): TurnFileChanges? = withContext(Dispatchers.IO) {
        val root = workspacePath?.let { File(it) } ?: return@withContext null
        if (!root.exists() || !root.isDirectory || !File(root, ".git").exists()) return@withContext null

        val fileList = mutableListOf<ChangedFileDetail>()
        var totalAdd = 0
        var totalDel = 0

        try {
            val statusMap = mutableMapOf<String, String>()
            EngineExecutor.executeCommand(context, "cd '${root.absolutePath}' && git status --porcelain 2>/dev/null") { line, exitCode ->
                val trimmed = line.trim()
                if (trimmed.length >= 3) {
                    val st = trimmed.substring(0, 2).trim()
                    val path = trimmed.substring(2).trim().trim('"', '\'')
                    val statusDesc = when {
                        st.contains("D") -> "D"
                        st.contains("A") || st.contains("?") -> "A"
                        else -> "M"
                    }
                    statusMap[path] = statusDesc
                }
            }

            val numstats = mutableListOf<Triple<String, Int, Int>>()
            EngineExecutor.executeCommand(context, "cd '${root.absolutePath}' && git diff --numstat 2>/dev/null") { line, exitCode ->
                val parts = line.trim().split(Regex("""\s+"""))
                if (parts.size >= 3) {
                    val add = parts[0].toIntOrNull() ?: 0
                    val del = parts[1].toIntOrNull() ?: 0
                    val path = parts[2].trim().trim('"', '\'')
                    numstats.add(Triple(path, add, del))
                }
            }

            val diffsMap = mutableMapOf<String, String>()
            if (numstats.isNotEmpty() && numstats.size <= 30) {
                val combinedDiffSb = StringBuilder()
                EngineExecutor.executeCommand(context, "cd '${root.absolutePath}' && git diff -U3 2>/dev/null | head -n 1200") { line, isErr ->
                    combinedDiffSb.append(line).append("\n")
                }
                val fullDiff = combinedDiffSb.toString()
                if (fullDiff.isNotBlank()) {
                    val fileBlocks = fullDiff.split(Regex("""(?=diff --git)"""))
                    for (block in fileBlocks) {
                        val headerMatch = Regex("""diff --git a/(.+?) b/""").find(block)
                        if (headerMatch != null) {
                            val p = headerMatch.groupValues[1].trim()
                            diffsMap[p] = block.take(5000)
                        }
                    }
                }
            }

            for ((path, add, del) in numstats) {
                totalAdd += add
                totalDel += del
                val st = statusMap[path] ?: "M"
                val diffContent = diffsMap[path] ?: "[File modified (${add} additions, ${del} deletions)]"
                fileList.add(
                    ChangedFileDetail(
                        name = path.substringAfterLast('/'),
                        relativePath = path,
                        status = st,
                        additions = add,
                        deletions = del,
                        diff = diffContent
                    )
                )
            }

            for ((path, st) in statusMap) {
                if (fileList.none { it.relativePath == path }) {
                    val diffContent = diffsMap[path] ?: if (st == "A") "[New file created]" else "[File deleted]"
                    fileList.add(
                        ChangedFileDetail(
                            name = path.substringAfterLast('/'),
                            relativePath = path,
                            status = st,
                            additions = if (st == "A") 1 else 0,
                            deletions = if (st == "D") 1 else 0,
                            diff = diffContent
                        )
                    )
                    if (st == "A") totalAdd++
                    if (st == "D") totalDel++
                }
            }
        } catch (e: Throwable) {}

        if (fileList.isNotEmpty()) {
            TurnFileChanges(
                totalFiles = fileList.size,
                totalAdditions = totalAdd,
                totalDeletions = totalDel,
                files = fileList
            )
        } else null
    }

    private fun extractPathFromParams(params: JSONObject?): String =
        TranscriptTurnParser.extractPathFromParams(params)

    private fun extractFileNameFromPath(path: String, fallback: String = "file"): String =
        TranscriptTurnParser.extractFileNameFromPath(path, fallback)

    fun findActiveTranscriptFile(context: Context, cliConvId: String?): File? =
        TranscriptTurnParser.findActiveTranscriptFile(context, cliConvId)

    fun parseTranscriptTurn(context: Context, cliConvId: String?): ParsedTranscriptTurn =
        TranscriptTurnParser.parseTranscriptTurn(context, cliConvId)

    fun extractStepsFromCliTranscript(context: Context, cliConvId: String?): List<AgentExecutionStep>? =
        TranscriptTurnParser.parseTranscriptTurn(context, cliConvId).steps

    fun extractAllThinkingFromCliTranscript(context: Context, cliConvId: String?): String? =
        TranscriptTurnParser.parseTranscriptTurn(context, cliConvId).thinking

    fun extractAssistantResponseFromCliTranscript(context: Context, cliConvId: String?): String? =
        TranscriptTurnParser.parseTranscriptTurn(context, cliConvId).assistantResponse
}
