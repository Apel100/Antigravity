package id.vern.antigravity.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.vern.antigravity.data.CustomAgentItem
import id.vern.antigravity.data.HookRuleItem
import id.vern.antigravity.data.ProjectOverrides
import id.vern.antigravity.ui.theme.AntigravityBlue
import id.vern.antigravity.ui.theme.AntigravityRed
import java.io.File

@Composable
fun CustomAgentsDialog(
    agents: List<CustomAgentItem>,
    activeAgent: String,
    onSelectActiveAgent: (String) -> Unit,
    onCreateAgent: (name: String, description: String, instructions: String) -> Unit,
    onDeleteAgent: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var showCreate by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(16.dp),
        title = {
            DialogBlurEffect()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Custom Agents (${agents.size})", fontWeight = FontWeight.Bold)
                OutlinedButton(
                    onClick = { showCreate = true },
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.height(32.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("New", fontSize = 11.5.sp)
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        .clickable { onSelectActiveAgent("") }
                        .padding(10.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Default Agent", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                        Text("Built-in Antigravity agent", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (activeAgent.isBlank()) {
                        Icon(Icons.Default.Check, contentDescription = null, tint = AntigravityBlue, modifier = Modifier.size(18.dp))
                    }
                }

                if (agents.isEmpty()) {
                    Text(
                        text = "No custom agents in ~/.gemini/config/agents/*.md",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    agents.forEach { agent ->
                        val isSelected = activeAgent.equals(agent.name, ignoreCase = true)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (isSelected) 0.7f else 0.35f),
                            border = if (isSelected) BorderStroke(1.dp, AntigravityBlue) else null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onSelectActiveAgent(agent.name) }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(agent.name, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        text = agent.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (isSelected) {
                                    Icon(Icons.Default.Check, contentDescription = null, tint = AntigravityBlue, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                }
                                IconButton(
                                    onClick = { onDeleteAgent(agent.name) },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete agent", tint = AntigravityRed, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )

    if (showCreate) {
        var name by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        var body by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreate = false },
            shape = RoundedCornerShape(16.dp),
            title = { Text("Create Custom Agent", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Agent slug (e.g. security-auditor)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = desc,
                        onValueChange = { desc = it },
                        label = { Text("Description") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = body,
                        onValueChange = { body = it },
                        label = { Text("System instructions (Markdown)") },
                        minLines = 4,
                        maxLines = 8,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (name.isNotBlank() && body.isNotBlank()) {
                            onCreateAgent(name.trim(), desc.trim(), body.trim())
                            showCreate = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AntigravityBlue)
                ) {
                    Text("Save", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreate = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun HooksManagementDialog(
    hooks: List<HookRuleItem>,
    rawJson: String,
    onToggleHook: (name: String, enabled: Boolean) -> Unit,
    onDeleteHook: (name: String) -> Unit,
    onSaveRawJson: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var showRawEditor by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(16.dp),
        title = {
            DialogBlurEffect()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Lifecycle Hooks (${hooks.size})", fontWeight = FontWeight.Bold)
                OutlinedButton(
                    onClick = { showRawEditor = true },
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.height(32.dp)
                ) {
                    Icon(Icons.Default.Code, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Edit JSON", fontSize = 11.5.sp)
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (hooks.isEmpty()) {
                    Text(
                        text = "No hooks configured in hooks.json. Tap 'Edit JSON' to add PreToolUse, PostToolUse, or Stop hooks.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    hooks.forEach { hook ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(hook.name, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                                    Text(hook.summary, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Switch(
                                    checked = hook.enabled,
                                    onCheckedChange = { onToggleHook(hook.name, it) }
                                )
                                IconButton(
                                    onClick = { onDeleteHook(hook.name) },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete hook", tint = AntigravityRed, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )

    if (showRawEditor) {
        var jsonText by remember(rawJson) {
            mutableStateOf(
                if (rawJson.isBlank() || rawJson.trim() == "{}") {
                    "{\n  \"lint-check\": {\n    \"enabled\": true,\n    \"PostToolUse\": [\n      {\n        \"matcher\": \"write_file\",\n        \"hooks\": [\n          { \"type\": \"command\", \"command\": \"echo file updated\" }\n        ]\n      }\n    ]\n  }\n}"
                } else rawJson
            )
        }
        AlertDialog(
            onDismissRequest = { showRawEditor = false },
            shape = RoundedCornerShape(16.dp),
            title = { Text("Edit hooks.json", fontWeight = FontWeight.Bold) },
            text = {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp)
                ) {
                    BasicTextField(
                        value = jsonText,
                        onValueChange = { jsonText = it },
                        textStyle = MaterialTheme.typography.bodySmall.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.5.sp
                        ),
                        cursorBrush = SolidColor(AntigravityBlue),
                        modifier = Modifier
                            .padding(10.dp)
                            .verticalScroll(rememberScrollState())
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSaveRawJson(jsonText)
                        showRawEditor = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AntigravityBlue)
                ) {
                    Text("Save", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRawEditor = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun ProjectOverridesDialog(
    projectPath: String,
    current: ProjectOverrides?,
    onSave: (ProjectOverrides) -> Unit,
    onDismiss: () -> Unit
) {
    var secPreset by remember(projectPath, current) { mutableStateOf(current?.securityPreset.orEmpty()) }
    var fileAccess by remember(projectPath, current) { mutableStateOf(current?.nonWorkspaceFileAccess.orEmpty()) }
    var internetAccess by remember(projectPath, current) { mutableStateOf(current?.internetAccess.orEmpty()) }
    var sandboxMode by remember(projectPath, current) { mutableStateOf(current?.terminalSandbox) }

    var showSecMenu by remember { mutableStateOf(false) }
    var showFileMenu by remember { mutableStateOf(false) }
    var showNetMenu by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(16.dp),
        title = {
            DialogBlurEffect()
            Column {
                Text("Project Overrides", fontWeight = FontWeight.Bold)
                Text(
                    text = File(projectPath).name,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Execution Preset", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                    Box {
                        OutlinedButton(onClick = { showSecMenu = true }) {
                            Text(secPreset.ifBlank { "Inherit Global" }, fontSize = 11.5.sp)
                        }
                        DropdownMenu(expanded = showSecMenu, onDismissRequest = { showSecMenu = false }) {
                            listOf("", "Request Review", "Default", "Auto", "Turbo").forEach { opt ->
                                DropdownMenuItem(
                                    text = { Text(opt.ifBlank { "Inherit Global" }) },
                                    onClick = { secPreset = opt; showSecMenu = false }
                                )
                            }
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("External File Access", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                    Box {
                        OutlinedButton(onClick = { showFileMenu = true }) {
                            Text(fileAccess.ifBlank { "Inherit Global" }, fontSize = 11.5.sp)
                        }
                        DropdownMenu(expanded = showFileMenu, onDismissRequest = { showFileMenu = false }) {
                            listOf("", "Allow", "Ask", "Deny").forEach { opt ->
                                DropdownMenuItem(
                                    text = { Text(opt.ifBlank { "Inherit Global" }) },
                                    onClick = { fileAccess = opt; showFileMenu = false }
                                )
                            }
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Internet Access", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                    Box {
                        OutlinedButton(onClick = { showNetMenu = true }) {
                            Text(internetAccess.ifBlank { "Inherit Global" }, fontSize = 11.5.sp)
                        }
                        DropdownMenu(expanded = showNetMenu, onDismissRequest = { showNetMenu = false }) {
                            listOf("", "Allow", "Ask", "Deny").forEach { opt ->
                                DropdownMenuItem(
                                    text = { Text(opt.ifBlank { "Inherit Global" }) },
                                    onClick = { internetAccess = opt; showNetMenu = false }
                                )
                            }
                        }
                    }
                }
                HorizontalDivider()
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Terminal Sandbox", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                    Switch(
                        checked = sandboxMode == true,
                        onCheckedChange = { sandboxMode = it }
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        ProjectOverrides(
                            projectPath = projectPath,
                            securityPreset = secPreset,
                            nonWorkspaceFileAccess = fileAccess,
                            internetAccess = internetAccess,
                            terminalSandbox = sandboxMode
                        )
                    )
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = AntigravityBlue)
            ) {
                Text("Save", color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = {
                onSave(ProjectOverrides(projectPath = projectPath))
                onDismiss()
            }) {
                Text("Reset")
            }
        }
    )
}
