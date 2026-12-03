package id.vern.antigravity.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.vern.antigravity.data.PendingPermissionPrompt
import id.vern.antigravity.data.PendingQuestionPrompt
import id.vern.antigravity.ui.theme.AntigravityBlue
import id.vern.antigravity.ui.theme.AntigravityRed

@Composable
fun InteractivePermissionDialog(
    prompt: PendingPermissionPrompt,
    onSelectOption: (optionId: String?) -> Unit
) {
    AlertDialog(
        onDismissRequest = { onSelectOption(null) },
        shape = RoundedCornerShape(16.dp),
        icon = {
            Icon(
                imageVector = Icons.Default.Security,
                contentDescription = null,
                tint = AntigravityBlue,
                modifier = Modifier.size(26.dp)
            )
        },
        title = {
            DialogBlurEffect()
            Text(
                text = prompt.title.ifBlank { "Approval Required" },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (prompt.detail.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = prompt.detail,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
                if (!prompt.diffPreview.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = prompt.diffPreview,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier
                                .horizontalScroll(rememberScrollState())
                                .padding(10.dp)
                        )
                    }
                }
                prompt.options.forEach { opt ->
                    val isReject = opt.kind.contains("reject", ignoreCase = true) ||
                        opt.optionId.contains("reject", ignoreCase = true) ||
                        opt.optionId.contains("deny", ignoreCase = true)
                    OutlinedButton(
                        onClick = { onSelectOption(opt.optionId) },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(
                            1.dp,
                            if (isReject) AntigravityRed.copy(alpha = 0.5f) else AntigravityBlue.copy(alpha = 0.5f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = opt.name,
                            color = if (isReject) AntigravityRed else MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = { onSelectOption(null) }) {
                Text("Cancel", color = AntigravityRed)
            }
        }
    )
}

@Composable
fun InteractiveQuestionDialog(
    prompt: PendingQuestionPrompt,
    onSubmit: (Map<Int, String>) -> Unit,
    onDismiss: () -> Unit
) {
    val selectedSingle = remember(prompt.id) { mutableStateMapOf<Int, String>() }
    val selectedMulti = remember(prompt.id) { mutableStateMapOf<Int, Set<String>>() }
    val customAnswers = remember(prompt.id) { mutableStateMapOf<Int, String>() }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(16.dp),
        title = {
            DialogBlurEffect()
            Text(
                text = prompt.title.ifBlank { "Agent Question" },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                prompt.questions.forEachIndexed { idx, q ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = q.question,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        q.options.forEach { opt ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                                    .clickable {
                                        if (q.isMultiSelect) {
                                            val cur = selectedMulti[idx].orEmpty()
                                            selectedMulti[idx] = if (opt.label in cur) cur - opt.label else cur + opt.label
                                        } else {
                                            selectedSingle[idx] = opt.label
                                        }
                                    }
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                if (q.isMultiSelect) {
                                    Checkbox(
                                        checked = opt.label in selectedMulti[idx].orEmpty(),
                                        onCheckedChange = { checked ->
                                            val cur = selectedMulti[idx].orEmpty()
                                            selectedMulti[idx] = if (checked) cur + opt.label else cur - opt.label
                                        }
                                    )
                                } else {
                                    RadioButton(
                                        selected = selectedSingle[idx] == opt.label,
                                        onClick = { selectedSingle[idx] = opt.label }
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(opt.label, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                    if (opt.description.isNotBlank()) {
                                        Text(
                                            opt.description,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                        OutlinedTextField(
                            value = customAnswers[idx].orEmpty(),
                            onValueChange = { customAnswers[idx] = it },
                            label = { Text("Or type custom answer") },
                            singleLine = false,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val result = mutableMapOf<Int, String>()
                    prompt.questions.forEachIndexed { idx, q ->
                        val custom = customAnswers[idx]?.trim().orEmpty()
                        val chosen = if (q.isMultiSelect) {
                            selectedMulti[idx].orEmpty().joinToString(", ")
                        } else {
                            selectedSingle[idx].orEmpty()
                        }
                        result[idx] = when {
                            custom.isNotBlank() && chosen.isNotBlank() -> "$chosen ($custom)"
                            custom.isNotBlank() -> custom
                            else -> chosen
                        }
                    }
                    onSubmit(result)
                },
                colors = ButtonDefaults.buttonColors(containerColor = AntigravityBlue),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text("Submit", color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Dismiss")
            }
        }
    )
}

@Composable
fun CreateScheduledTaskDialog(
    onConfirm: (name: String, actionText: String, isAiPrompt: Boolean, triggerType: String, triggerValue: String, wakeApp: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    var actionText by remember { mutableStateOf("") }
    var isAiPrompt by remember { mutableStateOf(true) }
    var triggerType by remember { mutableStateOf("interval") }
    var triggerValue by remember { mutableStateOf("30m") }
    var wakeApp by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(16.dp),
        icon = {
            Icon(Icons.Default.Schedule, contentDescription = null, tint = AntigravityBlue)
        },
        title = {
            DialogBlurEffect()
            Text("Schedule Background Task", fontWeight = FontWeight.Bold)
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Task name") },
                    placeholder = { Text("e.g. Daily repo check") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    listOf("interval" to "Interval", "cron" to "Cron", "delay" to "One-shot", "watch-file" to "Watch File").forEach { (key, label) ->
                        FilterChip(
                            selected = triggerType == key,
                            onClick = {
                                triggerType = key
                                triggerValue = when (key) {
                                    "interval" -> "30m"
                                    "cron" -> "0 * * * *"
                                    "delay" -> "10m"
                                    else -> ""
                                }
                            },
                            label = { Text(label, fontSize = 11.sp) }
                        )
                    }
                }
                OutlinedTextField(
                    value = triggerValue,
                    onValueChange = { triggerValue = it },
                    label = {
                        Text(
                            when (triggerType) {
                                "cron" -> "5-field cron expression"
                                "watch-file" -> "Path to watch"
                                else -> "Duration (e.g. 10s, 15m, 1h)"
                            }
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Run as AI Prompt (off = Shell Command)", style = MaterialTheme.typography.bodySmall)
                    Switch(checked = isAiPrompt, onCheckedChange = { isAiPrompt = it })
                }
                OutlinedTextField(
                    value = actionText,
                    onValueChange = { actionText = it },
                    label = { Text(if (isAiPrompt) "Prompt" else "Shell command") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Wake app when completed", style = MaterialTheme.typography.bodySmall)
                    Switch(checked = wakeApp, onCheckedChange = { wakeApp = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank() && actionText.isNotBlank() && triggerValue.isNotBlank()) {
                        onConfirm(name.trim(), actionText.trim(), isAiPrompt, triggerType, triggerValue.trim(), wakeApp)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = AntigravityBlue),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text("Schedule", color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
