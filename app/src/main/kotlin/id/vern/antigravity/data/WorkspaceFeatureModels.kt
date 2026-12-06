package id.vern.antigravity.data

data class AcpPermissionOption(
    val optionId: String,
    val name: String,
    val kind: String = ""
)

data class PendingPermissionPrompt(
    val id: String,
    val title: String,
    val detail: String,
    val diffPreview: String? = null,
    val options: List<AcpPermissionOption>
)

data class QuestionOptionItem(
    val label: String,
    val description: String = ""
)

data class InteractiveQuestionItem(
    val question: String,
    val isMultiSelect: Boolean = false,
    val options: List<QuestionOptionItem> = emptyList()
)

data class PendingQuestionPrompt(
    val id: String,
    val title: String,
    val questions: List<InteractiveQuestionItem>
)

data class ArtifactComment(
    val id: String,
    val artifactPath: String,
    val lineNumber: Int? = null,
    val text: String,
    val timestamp: Long = System.currentTimeMillis()
)

data class MentionSuggestion(
    val token: String,
    val category: String,
    val subtitle: String,
    val insertText: String = "@$token ",
    val isFile: Boolean = false
)

data class ProjectOverrides(
    val projectPath: String,
    val securityPreset: String = "",
    val nonWorkspaceFileAccess: String = "",
    val internetAccess: String = "",
    val terminalSandbox: Boolean? = null
)

data class CustomAgentItem(
    val name: String,
    val description: String,
    val filePath: String,
    val body: String = ""
)

data class HookRuleItem(
    val name: String,
    val enabled: Boolean = true,
    val events: List<String> = emptyList(),
    val summary: String = "",
    val rawJson: String = "{}"
)

data class SwarmMemberInfo(
    val name: String,
    val model: String = "",
    val status: String = "working"
)

data class SwarmBoardMessage(
    val sender: String,
    val text: String,
    val timestamp: String = ""
)
