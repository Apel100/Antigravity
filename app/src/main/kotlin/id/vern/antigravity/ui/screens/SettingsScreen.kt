package id.vern.antigravity.ui.screens

import id.vern.antigravity.ui.theme.SemanticColors

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Extension
import id.vern.antigravity.oauth.OAuthManager
import id.vern.antigravity.service.AgyModelsService
import id.vern.antigravity.service.RuleItem
import id.vern.antigravity.service.McpServerItem
import id.vern.antigravity.ui.components.CustomAgentsDialog
import id.vern.antigravity.ui.components.HooksManagementDialog
import id.vern.antigravity.ui.components.InstallationProgressDialog
import id.vern.antigravity.ui.components.ProjectOverridesDialog
import id.vern.antigravity.ui.components.getModelQuotaPercentage
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.ui.graphics.SolidColor
import id.vern.antigravity.service.PermissionRule
import id.vern.antigravity.ui.components.DialogBlurEffect
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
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
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.vern.antigravity.data.ThemeMode
import id.vern.antigravity.data.ThemePreset
import id.vern.antigravity.data.ModelAvailability
import id.vern.antigravity.data.AvailableModelInfo
import id.vern.antigravity.data.SubscriptionTierType
import id.vern.antigravity.oauth.StoredAccount
import id.vern.antigravity.ui.components.LogViewer
import id.vern.antigravity.util.PermissionHelper
import id.vern.antigravity.ui.theme.AntigravityBlue
import id.vern.antigravity.ui.theme.AntigravityGreen
import id.vern.antigravity.ui.theme.AntigravityRed
import id.vern.antigravity.ui.theme.AntigravityAmber
import id.vern.antigravity.ui.theme.parseColorOrNull
import id.vern.antigravity.ui.theme.isColorDark
import id.vern.antigravity.viewmodel.AntigravityViewModel
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import id.vern.antigravity.R
import kotlinx.coroutines.launch
import java.io.File

enum class SettingsPage {
    MAIN,
    GENERAL,
    APPEARANCE,
    MODELS_AND_USAGE,
    CUSTOMIZATIONS,
    ACCOUNT,
    DEVELOPER,
    ABOUT
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsBottomSheet(
    viewModel: AntigravityViewModel,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    initialPage: SettingsPage = SettingsPage.MAIN
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val pageStack = remember(initialPage) {
        mutableStateListOf<SettingsPage>().apply {
            add(SettingsPage.MAIN)
            if (initialPage != SettingsPage.MAIN) {
                add(initialPage)
            }
        }
    }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        viewModel.refreshAuthState(context)
    }

    BackHandler(enabled = true) {
        if (pageStack.size > 1) {
            pageStack.removeAt(pageStack.lastIndex)
        } else {
            scope.launch {
                sheetState.hide()
                onDismissRequest()
            }
        }
    }

    val blockSheetScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset = Offset.Zero

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {

                return available
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {

                return available
            }
        }
    }

    val appearance by viewModel.appearanceConfig.collectAsStateWithLifecycle()
    val themePreset by viewModel.themePreset.collectAsStateWithLifecycle()
    val customBg by viewModel.customThemeBg.collectAsStateWithLifecycle()
    val customFg by viewModel.customThemeFg.collectAsStateWithLifecycle()
    val customAccent by viewModel.customThemeAccent.collectAsStateWithLifecycle()
    val isDark = when (appearance.themeMode) {
        id.vern.antigravity.data.ThemeMode.SYSTEM -> isSystemInDarkTheme()
        id.vern.antigravity.data.ThemeMode.LIGHT -> false
        id.vern.antigravity.data.ThemeMode.DARK -> true
    }

    id.vern.antigravity.ui.theme.AntigravityTheme(
        darkTheme = isDark,
        accentColor = appearance.accentColor,
        themePreset = themePreset,
        customBg = customBg,
        customFg = customFg,
        customAccent = customAccent
    ) {
        ModalBottomSheet(
            onDismissRequest = onDismissRequest,
            sheetState = sheetState,
            properties = ModalBottomSheetProperties(shouldDismissOnBackPress = false),
            containerColor = MaterialTheme.colorScheme.surface,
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
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        BackHandler(enabled = pageStack.size > 1) {
            pageStack.removeAt(pageStack.lastIndex)
        }

        val activeInstallProgress by viewModel.activeInstallProgress.collectAsStateWithLifecycle()
        if (activeInstallProgress != null) {
            InstallationProgressDialog(
                progress = activeInstallProgress!!,
                onDismissRequest = { viewModel.dismissInstallProgress() }
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.88f)
                .nestedScroll(blockSheetScrollConnection)
        ) {
            AnimatedContent(
                targetState = pageStack.last(),
                transitionSpec = {
                    if (targetState == SettingsPage.MAIN) {
                        (slideInHorizontally(animationSpec = tween(300), initialOffsetX = { -it }) + fadeIn(tween(300)))
                            .togetherWith(slideOutHorizontally(animationSpec = tween(250), targetOffsetX = { it }) + fadeOut(tween(250)))
                    } else {
                        (slideInHorizontally(animationSpec = tween(300), initialOffsetX = { it }) + fadeIn(tween(300)))
                            .togetherWith(slideOutHorizontally(animationSpec = tween(250), targetOffsetX = { -it }) + fadeOut(tween(250)))
                    }
                },
                label = "settings_navigation"
            ) { currentPage ->
                when (currentPage) {
                    SettingsPage.MAIN -> {
                        MainSettingsPage(
                            viewModel = viewModel,
                            onNavigateTo = { pageStack.add(it) }
                        )
                    }
                    SettingsPage.GENERAL -> {
                        GeneralSettingsPage(
                            viewModel = viewModel,
                            onBack = { pageStack.removeAt(pageStack.lastIndex) }
                        )
                    }
                    SettingsPage.APPEARANCE -> {
                        AppearanceSettingsPage(
                            viewModel = viewModel,
                            onBack = { pageStack.removeAt(pageStack.lastIndex) }
                        )
                    }
                    SettingsPage.MODELS_AND_USAGE -> {
                        ModelsAndUsageSettingsPage(
                            viewModel = viewModel,
                            onBack = { pageStack.removeAt(pageStack.lastIndex) }
                        )
                    }
                    SettingsPage.CUSTOMIZATIONS -> {
                        CustomizationsSettingsPage(
                            viewModel = viewModel,
                            onBack = { pageStack.removeAt(pageStack.lastIndex) }
                        )
                    }
                    SettingsPage.ACCOUNT -> {
                        AccountSettingsPage(
                            viewModel = viewModel,
                            onBack = { pageStack.removeAt(pageStack.lastIndex) },
                            onNavigateTo = { pageStack.add(it) }
                        )
                    }
                    SettingsPage.DEVELOPER -> {
                        DeveloperSettingsPage(
                            viewModel = viewModel,
                            onBack = { pageStack.removeAt(pageStack.lastIndex) }
                        )
                    }
                    SettingsPage.ABOUT -> {
                        AboutSettingsPage(
                            viewModel = viewModel,
                            onBack = { pageStack.removeAt(pageStack.lastIndex) }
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
fun SettingsScreen(
    viewModel: AntigravityViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    initialPage: SettingsPage = SettingsPage.MAIN
) {
    SettingsBottomSheet(
        viewModel = viewModel,
        onDismissRequest = onNavigateBack,
        modifier = modifier,
        initialPage = initialPage
    )
}

@Composable
fun MainSettingsPage(
    viewModel: AntigravityViewModel,
    onNavigateTo: (SettingsPage) -> Unit
) {
    val context = LocalContext.current
    val userEmail by viewModel.userEmail.collectAsStateWithLifecycle()
    val userName by viewModel.userName.collectAsStateWithLifecycle()
    val userPicture by viewModel.userPicture.collectAsStateWithLifecycle()
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 6.dp)
    ) {

        Text(
            text = "Settings",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.padding(start = 4.dp, bottom = 12.dp)
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(scrollState)
        ) {
            SettingsMenuRow(
                title = "General",
                onClick = { onNavigateTo(SettingsPage.GENERAL) }
            )
            SettingsMenuRow(
                title = "Appearance",
                onClick = { onNavigateTo(SettingsPage.APPEARANCE) }
            )
            SettingsMenuRow(
                title = "Models",
                onClick = { onNavigateTo(SettingsPage.MODELS_AND_USAGE) }
            )
            SettingsMenuRow(
                title = "Customizations",
                onClick = { onNavigateTo(SettingsPage.CUSTOMIZATIONS) }
            )
            SettingsMenuRow(
                title = "Developer & System",
                onClick = { onNavigateTo(SettingsPage.DEVELOPER) }
            )
            SettingsMenuRow(
                title = stringResource(R.string.settings_about_title),
                onClick = { onNavigateTo(SettingsPage.ABOUT) }
            )
        }

        Spacer(modifier = Modifier.height(14.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f))
        Spacer(modifier = Modifier.height(14.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable {
                    if (userEmail != null) {
                        onNavigateTo(SettingsPage.ACCOUNT)
                    } else {
                        viewModel.startGoogleSignIn(context)
                    }
                }
                .padding(horizontal = 4.dp, vertical = 8.dp)
        ) {

            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(if (userEmail != null) AntigravityBlue.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                if (!userPicture.isNullOrBlank()) {
                    AsyncImage(
                        model = userPicture,
                        contentDescription = userName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else if (userEmail != null) {
                    Text(
                        text = (userName.takeIf { it.isNotBlank() } ?: "U").take(1).uppercase(),
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = AntigravityBlue
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.AccountCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (userEmail != null) userName.ifBlank { "Google User" } else stringResource(R.string.account_sign_in_title),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (userEmail != null) stringResource(R.string.status_authenticated) else stringResource(R.string.account_tap_to_sign_in),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = if (userEmail != null) stringResource(R.string.account_title) else stringResource(R.string.account_btn_sign_in),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.size(20.dp)
            )
        }

        Spacer(modifier = Modifier.height(20.dp))
    }
}

@Composable
fun SettingsMenuRow(
    title: String,
    onClick: () -> Unit
) {
    Surface(
        color = Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable { onClick() }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 14.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurface
            )
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
fun SubSheetHeader(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    trailingAction: (@Composable () -> Unit)? = null
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable { onBack() }
                .padding(vertical = 4.dp, horizontal = 2.dp)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.common_back),
                modifier = Modifier.size(16.dp),
                tint = AntigravityBlue
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.common_back),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                color = AntigravityBlue
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (trailingAction != null) {
                trailingAction()
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            lineHeight = 16.sp
        )
    }
}

enum class GeneralSubPage {
    MAIN,
    TOOL_PERMISSIONS,
    FILE_PERMISSIONS,
    TERMINAL_COMMANDS,
    MCP_TOOLS,
    NETWORK_PERMISSIONS
}

@Composable
fun PermissionRulesCard(
    title: String,
    subtitle: String,
    rules: List<PermissionRule>,
    placeholder: String,
    onAddRule: (pattern: String, mode: String) -> Unit,
    onUpdateRule: (oldPattern: String, newPattern: String, newMode: String) -> Unit,
    onRemoveRule: (pattern: String) -> Unit
) {
    var isAdding by remember { mutableStateOf(false) }
    var addText by remember { mutableStateOf("") }
    var addMode by remember { mutableStateOf("allow") }
    var showAddModeDropdown by remember { mutableStateOf(false) }

    SettingsCard {
        Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp)
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = { isAdding = true },
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text(stringResource(R.string.common_add), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            if (rules.isNotEmpty() || isAdding) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f))
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(14.dp)
                ) {
                    if (isAdding) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable { showAddModeDropdown = true }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = addMode.replaceFirstChar { it.uppercase() },
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Icon(
                                            imageVector = Icons.Default.KeyboardArrowDown,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                                DropdownMenu(
                                    expanded = showAddModeDropdown,
                                    onDismissRequest = { showAddModeDropdown = false },
                                    shape = RoundedCornerShape(16.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                                ) {
                                    listOf("allow", "ask", "deny").forEach { m ->
                                        DropdownMenuItem(
                                            text = { Text(m.replaceFirstChar { it.uppercase() }) },
                                            onClick = {
                                                addMode = m
                                                showAddModeDropdown = false
                                            }
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.width(8.dp))

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                    .border(1.dp, AntigravityBlue, RoundedCornerShape(6.dp))
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                if (addText.isEmpty()) {
                                    Text(
                                        text = placeholder,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                    )
                                }
                                BasicTextField(
                                    value = addText,
                                    onValueChange = { addText = it },
                                    modifier = Modifier.fillMaxWidth(),
                                    textStyle = MaterialTheme.typography.bodySmall.copy(
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontFamily = FontFamily.Monospace
                                    ),
                                    cursorBrush = SolidColor(AntigravityBlue),
                                    singleLine = true
                                )
                            }

                            Spacer(modifier = Modifier.width(4.dp))

                            IconButton(
                                onClick = {
                                    if (addText.isNotBlank()) {
                                        onAddRule(addText.trim(), addMode)
                                        addText = ""
                                        isAdding = false
                                    }
                                },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = stringResource(R.string.common_confirm),
                                    tint = AntigravityGreen,
                                    modifier = Modifier.size(16.dp)
                                )
                            }

                            IconButton(
                                onClick = {
                                    isAdding = false
                                    addText = ""
                                },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = stringResource(R.string.common_cancel),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }

                    rules.forEach { rule ->
                        var isEditing by remember(rule.pattern, rule.mode) { mutableStateOf(false) }
                        var editText by remember(rule.pattern) { mutableStateOf(rule.pattern) }
                        var showRuleModeDropdown by remember { mutableStateOf(false) }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable { showRuleModeDropdown = true }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = rule.mode.replaceFirstChar { it.uppercase() },
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Medium,
                                            color = when (rule.mode.lowercase()) {
                                                "allow" -> AntigravityGreen
                                                "deny" -> MaterialTheme.colorScheme.error
                                                else -> Color(0xFFEAB308)
                                            }
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Icon(
                                            imageVector = Icons.Default.KeyboardArrowDown,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                                DropdownMenu(
                                    expanded = showRuleModeDropdown,
                                    onDismissRequest = { showRuleModeDropdown = false },
                                    shape = RoundedCornerShape(16.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                                ) {
                                    listOf("allow", "ask", "deny").forEach { m ->
                                        DropdownMenuItem(
                                            text = { Text(m.replaceFirstChar { it.uppercase() }) },
                                            onClick = {
                                                onUpdateRule(rule.pattern, rule.pattern, m)
                                                showRuleModeDropdown = false
                                            }
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.width(8.dp))

                            if (isEditing) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                        .border(1.dp, AntigravityBlue, RoundedCornerShape(6.dp))
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    BasicTextField(
                                        value = editText,
                                        onValueChange = { editText = it },
                                        modifier = Modifier.fillMaxWidth(),
                                        textStyle = MaterialTheme.typography.bodySmall.copy(
                                            color = MaterialTheme.colorScheme.onSurface,
                                            fontFamily = FontFamily.Monospace
                                        ),
                                        cursorBrush = SolidColor(AntigravityBlue),
                                        singleLine = true
                                    )
                                }

                                Spacer(modifier = Modifier.width(4.dp))

                                IconButton(
                                    onClick = {
                                        if (editText.isNotBlank()) {
                                            onUpdateRule(rule.pattern, editText.trim(), rule.mode)
                                            isEditing = false
                                        }
                                    },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = stringResource(R.string.common_save),
                                        tint = AntigravityGreen,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }

                                IconButton(
                                    onClick = {
                                        isEditing = false
                                        editText = rule.pattern
                                    },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = stringResource(R.string.common_cancel),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f), RoundedCornerShape(6.dp))
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    Text(
                                        text = rule.pattern,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontFamily = FontFamily.Monospace,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Spacer(modifier = Modifier.width(4.dp))

                                IconButton(
                                    onClick = { isEditing = true },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Edit,
                                        contentDescription = stringResource(R.string.common_edit),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }

                                IconButton(
                                    onClick = { onRemoveRule(rule.pattern) },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = stringResource(R.string.common_remove),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun GeneralSettingsPage(
    viewModel: AntigravityViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()

    val pageStack = remember { mutableStateListOf(GeneralSubPage.MAIN) }
    val currentSubPage = pageStack.last()

    val queuedMode by viewModel.queuedMessagesMode.collectAsStateWithLifecycle()
    val notifyOnCompletion by viewModel.notifyOnCompletion.collectAsStateWithLifecycle()
    val keepAwakeInBackground by viewModel.keepAwakeInBackground.collectAsStateWithLifecycle()
    val autoResumeInterrupted by viewModel.autoResumeInterrupted.collectAsStateWithLifecycle()
    val contextMemoryMode by viewModel.contextMemoryMode.collectAsStateWithLifecycle()
    val securityPreset by viewModel.securityPreset.collectAsStateWithLifecycle()
    val planReviewPolicy by viewModel.planReviewPolicy.collectAsStateWithLifecycle()
    val browserJsPolicy by viewModel.browserJsPolicy.collectAsStateWithLifecycle()
    val browserAllowlist by viewModel.browserAllowlist.collectAsStateWithLifecycle()
    val activeAgent by viewModel.activeAgent.collectAsStateWithLifecycle()
    val customAgents by viewModel.customAgents.collectAsStateWithLifecycle()
    val workspacePath by viewModel.workspacePath.collectAsStateWithLifecycle()
    val projectOverrides by viewModel.projectOverrides.collectAsStateWithLifecycle()
    val permissionState by viewModel.permissionState.collectAsStateWithLifecycle()

    var showSecurityMenu by remember { mutableStateOf(false) }
    var showPlanReviewMenu by remember { mutableStateOf(false) }
    var showBrowserJsMenu by remember { mutableStateOf(false) }
    var showAgentMenu by remember { mutableStateOf(false) }
    var showProjectOverridesDialog by remember { mutableStateOf(false) }
    var allowlistDraft by remember(browserAllowlist) { mutableStateOf(browserAllowlist) }

    LaunchedEffect(Unit) {
        viewModel.refreshPermissions(context)
    }

    BackHandler(enabled = pageStack.size > 1) {
        pageStack.removeAt(pageStack.lastIndex)
    }

    when (currentSubPage) {
        GeneralSubPage.MAIN -> {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp, vertical = 6.dp)
            ) {
                SubSheetHeader(
                    title = "General",
                    subtitle = "Configure agent execution, queued message delivery, and permissions.",
                    onBack = onBack
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(scrollState)
                ) {

                    SettingsSectionTitle(title = "Execution")
                    SettingsCard {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = "Queued Messages",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Configure when follow-up messages are sent.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(10.dp))

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .padding(2.dp)
                            ) {
                                listOf("Queue", "Send Immediately").forEach { opt ->
                                    val selected = queuedMode == opt
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (selected) MaterialTheme.colorScheme.surface else Color.Transparent,
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable { viewModel.setQueuedMessagesMode(context, opt) }
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.padding(vertical = 8.dp)
                                        ) {
                                            Text(
                                                text = opt,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                                color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = if (queuedMode.equals("Send Immediately", ignoreCase = true)) {
                                    "Sends follow-up messages straight into the active turn so the agent reads and analyzes both without stopping."
                                } else {
                                    "Holds follow-up messages in the queue until the current turn finishes completely."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Spacer(modifier = Modifier.height(14.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            Spacer(modifier = Modifier.height(14.dp))

                            Text(
                                text = "Context Memory Injection",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .padding(2.dp)
                            ) {
                                listOf(
                                    id.vern.antigravity.service.ProjectContextMemoryService.MEMORY_MODE_PC_CLEAN to "PC Clean",
                                    id.vern.antigravity.service.ProjectContextMemoryService.MEMORY_MODE_SMART_FULL to "Smart Full",
                                    id.vern.antigravity.service.ProjectContextMemoryService.MEMORY_MODE_OFF to "Off"
                                ).forEach { (modeKey, label) ->
                                    val selected = contextMemoryMode.equals(modeKey, ignoreCase = true)
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (selected) MaterialTheme.colorScheme.surface else Color.Transparent,
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable { viewModel.setContextMemoryMode(context, modeKey) }
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.padding(vertical = 8.dp)
                                        ) {
                                            Text(
                                                text = label,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                                color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = when {
                                    contextMemoryMode.equals(id.vern.antigravity.service.ProjectContextMemoryService.MEMORY_MODE_OFF, true) ->
                                        "Zero automatic prompt memory injection (relies strictly on native ACP session/resume)."
                                    contextMemoryMode.equals(id.vern.antigravity.service.ProjectContextMemoryService.MEMORY_MODE_SMART_FULL, true) ->
                                        "Injects cross-chat project summary and 10-minute idle continuity refreshes."
                                    else ->
                                        "Matches PC token usage: zero extra prompt injection on resumed or new chats, with automatic compact recovery if a session crashes."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Spacer(modifier = Modifier.height(14.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            Spacer(modifier = Modifier.height(14.dp))

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                    Text(
                                        text = stringResource(R.string.settings_notify_on_completion_title),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = stringResource(R.string.settings_notify_on_completion_desc),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = notifyOnCompletion,
                                    onCheckedChange = { viewModel.setNotifyOnCompletion(context, it) },
                                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = AntigravityBlue)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    SettingsSectionTitle(title = stringResource(R.string.settings_background_section_title))
                    SettingsCard {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                    Text(
                                        text = stringResource(R.string.settings_keep_awake_title),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = stringResource(R.string.settings_keep_awake_desc),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = keepAwakeInBackground,
                                    onCheckedChange = { viewModel.setKeepAwakeInBackground(context, it) },
                                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = AntigravityBlue)
                                )
                            }

                            Spacer(modifier = Modifier.height(12.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                            Spacer(modifier = Modifier.height(12.dp))

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                    Text(
                                        text = stringResource(R.string.settings_auto_resume_title),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = stringResource(R.string.settings_auto_resume_desc),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = autoResumeInterrupted,
                                    onCheckedChange = { viewModel.setAutoResumeInterrupted(context, it) },
                                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = AntigravityBlue)
                                )
                            }

                            Spacer(modifier = Modifier.height(12.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                            Spacer(modifier = Modifier.height(12.dp))

                            BatteryOptimizationStatusSection(
                                context = context,
                                showOemHint = true
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    SettingsSectionTitle(title = "Global Permissions")
                    SettingsCard {
                        Column(modifier = Modifier.padding(14.dp)) {

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        text = stringResource(R.string.chat_security_preset),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = stringResource(R.string.settings_security_preset_desc),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                val secPresetDisplay = when {
                                    securityPreset.startsWith("Turbo", ignoreCase = true) -> stringResource(R.string.security_preset_turbo_title)
                                    securityPreset.equals("Auto", ignoreCase = true) || securityPreset.equals("Permissive", ignoreCase = true) -> stringResource(R.string.security_preset_auto_title)
                                    securityPreset.equals("Default", ignoreCase = true) || securityPreset.equals("Standard", ignoreCase = true) -> stringResource(R.string.security_preset_default_title)
                                    securityPreset.equals("Request Review", ignoreCase = true) -> stringResource(R.string.security_preset_request_review_title)
                                    else -> securityPreset
                                }
                                Box {
                                    OutlinedButton(
                                        onClick = { showSecurityMenu = true },
                                        shape = RoundedCornerShape(8.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Text(secPresetDisplay, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(16.dp))
                                    }
                                    DropdownMenu(
                                        expanded = showSecurityMenu,
                                        onDismissRequest = { showSecurityMenu = false },
                                        shape = RoundedCornerShape(16.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                                    ) {
                                        val presetsList = listOf(
                                            Pair("Request Review", R.string.security_preset_request_review_title),
                                            Pair("Default", R.string.security_preset_default_title),
                                            Pair("Auto", R.string.security_preset_auto_title),
                                            Pair("Turbo", R.string.security_preset_turbo_title)
                                        )
                                        presetsList.forEach { (key, titleRes) ->
                                            DropdownMenuItem(
                                                text = { Text(stringResource(titleRes), fontSize = 13.sp) },
                                                onClick = {
                                                    viewModel.setSecurityPreset(context, key)
                                                    showSecurityMenu = false
                                                }
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(14.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f))
                            Spacer(modifier = Modifier.height(14.dp))

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = "Tool Permissions",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        if (permissionState.toolPermissionsCount > 0) {
                                            Spacer(modifier = Modifier.width(8.dp))
                                            BadgePill(text = "${permissionState.toolPermissionsCount}")
                                        }
                                    }
                                    Text(
                                        text = "Modify permissions for file, terminal, and MCP tools.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                OutlinedButton(
                                    onClick = { pageStack.add(GeneralSubPage.TOOL_PERMISSIONS) },
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                                ) {
                                    Text(stringResource(R.string.common_btn_open), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    SettingsSectionTitle(title = "Agent Behavior")
                    SettingsCard {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        text = "Plan Review Policy",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "Determine when the agent should pause and ask you to review its plan.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Box {
                                    OutlinedButton(
                                        onClick = { showPlanReviewMenu = true },
                                        shape = RoundedCornerShape(8.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Text(planReviewPolicy, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(16.dp))
                                    }
                                    DropdownMenu(
                                        expanded = showPlanReviewMenu,
                                        onDismissRequest = { showPlanReviewMenu = false },
                                        shape = RoundedCornerShape(16.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                                    ) {
                                        listOf("Always Ask", "Inherit Global", "Always Proceed").forEach { opt ->
                                            DropdownMenuItem(
                                                text = { Text(opt, fontSize = 13.sp) },
                                                onClick = {
                                                    viewModel.setPlanReviewPolicy(context, opt)
                                                    showPlanReviewMenu = false
                                                }
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(14.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f))
                            Spacer(modifier = Modifier.height(14.dp))

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        text = "Active Agent (--agent)",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "Select a default or custom agent profile for new turns.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Box {
                                    OutlinedButton(
                                        onClick = { showAgentMenu = true },
                                        shape = RoundedCornerShape(8.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Text(activeAgent.ifBlank { "Default" }, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(16.dp))
                                    }
                                    DropdownMenu(
                                        expanded = showAgentMenu,
                                        onDismissRequest = { showAgentMenu = false },
                                        shape = RoundedCornerShape(16.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("Default", fontSize = 13.sp) },
                                            onClick = {
                                                viewModel.setActiveAgent(context, "")
                                                showAgentMenu = false
                                            }
                                        )
                                        customAgents.forEach { agent ->
                                            DropdownMenuItem(
                                                text = { Text(agent.name, fontSize = 13.sp) },
                                                onClick = {
                                                    viewModel.setActiveAgent(context, agent.name)
                                                    showAgentMenu = false
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (workspacePath.isNotBlank()) {
                        Spacer(modifier = Modifier.height(16.dp))
                        SettingsSectionTitle(title = "Project Overrides")
                        SettingsCard {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp)
                            ) {
                                val activeOv = projectOverrides[workspacePath]
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        text = File(workspacePath).name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = if (activeOv == null) "Inheriting global settings"
                                        else "Custom preset: ${activeOv.securityPreset.ifBlank { "Global" }}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                OutlinedButton(
                                    onClick = { showProjectOverridesDialog = true },
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                                ) {
                                    Text("Configure", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    SettingsSectionTitle(title = "Network Permissions")
                    SettingsCard {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = "Network Access Rules",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        if (permissionState.networkPermissionsCount > 0) {
                                            Spacer(modifier = Modifier.width(8.dp))
                                            BadgePill(text = "${permissionState.networkPermissionsCount}")
                                        }
                                    }
                                    Text(
                                        text = "Configure allowed and denied URLs for reading.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                OutlinedButton(
                                    onClick = { pageStack.add(GeneralSubPage.NETWORK_PERMISSIONS) },
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                                ) {
                                    Text(stringResource(R.string.common_btn_open), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }

                            Spacer(modifier = Modifier.height(14.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f))
                            Spacer(modifier = Modifier.height(14.dp))

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        text = "Browser JS Policy",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "Control JavaScript execution in the built-in Android WebView browser.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Box {
                                    OutlinedButton(
                                        onClick = { showBrowserJsMenu = true },
                                        shape = RoundedCornerShape(8.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Text(browserJsPolicy, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(16.dp))
                                    }
                                    DropdownMenu(
                                        expanded = showBrowserJsMenu,
                                        onDismissRequest = { showBrowserJsMenu = false },
                                        shape = RoundedCornerShape(16.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                                    ) {
                                        listOf("Always Allow", "Request Review", "Disabled").forEach { opt ->
                                            DropdownMenuItem(
                                                text = { Text(opt, fontSize = 13.sp) },
                                                onClick = {
                                                    viewModel.setBrowserJsPolicy(context, opt)
                                                    showBrowserJsMenu = false
                                                }
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(14.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f))
                            Spacer(modifier = Modifier.height(14.dp))

                            Text(
                                text = "Browser Domain Allowlist",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Comma-separated domains (leave blank to allow all domains).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedTextField(
                                    value = allowlistDraft,
                                    onValueChange = { allowlistDraft = it },
                                    placeholder = { Text("github.com, developer.android.com", fontSize = 12.sp) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedButton(
                                    onClick = {
                                        viewModel.setBrowserAllowlist(context, allowlistDraft.trim())
                                        Toast.makeText(context, "Allowlist saved", Toast.LENGTH_SHORT).show()
                                    },
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text("Save", fontSize = 12.sp)
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(30.dp))
                }
            }

            if (showProjectOverridesDialog && workspacePath.isNotBlank()) {
                ProjectOverridesDialog(
                    projectPath = workspacePath,
                    current = projectOverrides[workspacePath],
                    onSave = { ov -> viewModel.setProjectOverride(context, ov) },
                    onDismiss = { showProjectOverridesDialog = false }
                )
            }
        }

        GeneralSubPage.TOOL_PERMISSIONS -> {
            val toolScrollState = rememberScrollState()
            val fileRulesCount = permissionState.getCountForAction("read_file") + permissionState.getCountForAction("write_file")
            val commandRulesCount = permissionState.getCountForAction("command")
            val mcpRulesCount = permissionState.getCountForAction("mcp")

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp, vertical = 6.dp)
            ) {
                SubSheetHeader(
                    title = "Tool Permissions",
                    subtitle = "Modify permissions for file, terminal, and MCP tools.",
                    onBack = { pageStack.removeAt(pageStack.lastIndex) }
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(toolScrollState)
                ) {
                    SettingsCard {
                        Column(modifier = Modifier.padding(14.dp)) {

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = "File Access Rules",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        if (fileRulesCount > 0) {
                                            Spacer(modifier = Modifier.width(8.dp))
                                            BadgePill(text = "$fileRulesCount")
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "Configure allowed and denied paths for file reads and writes.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                OutlinedButton(
                                    onClick = { pageStack.add(GeneralSubPage.FILE_PERMISSIONS) },
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(stringResource(R.string.common_open), fontSize = 12.sp)
                                }
                            }

                            Spacer(modifier = Modifier.height(14.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f))
                            Spacer(modifier = Modifier.height(14.dp))

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = "Terminal Commands",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        if (commandRulesCount > 0) {
                                            Spacer(modifier = Modifier.width(8.dp))
                                            BadgePill(text = "$commandRulesCount")
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "Configure allowed terminal commands.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                OutlinedButton(
                                    onClick = { pageStack.add(GeneralSubPage.TERMINAL_COMMANDS) },
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(stringResource(R.string.common_open), fontSize = 12.sp)
                                }
                            }

                            Spacer(modifier = Modifier.height(14.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f))
                            Spacer(modifier = Modifier.height(14.dp))

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = "MCP Tools",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        if (mcpRulesCount > 0) {
                                            Spacer(modifier = Modifier.width(8.dp))
                                            BadgePill(text = "$mcpRulesCount")
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "Configure external tools via Model Context Protocol.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                OutlinedButton(
                                    onClick = { pageStack.add(GeneralSubPage.MCP_TOOLS) },
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(stringResource(R.string.common_open), fontSize = 12.sp)
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(30.dp))
                }
            }
        }

        GeneralSubPage.FILE_PERMISSIONS -> {
            val fileScrollState = rememberScrollState()
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp, vertical = 6.dp)
            ) {
                SubSheetHeader(
                    title = "File Permissions",
                    subtitle = "Configure allowed and denied paths for file reads and writes.",
                    onBack = { pageStack.removeAt(pageStack.lastIndex) }
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(fileScrollState)
                ) {
                    PermissionRulesCard(
                        title = "File Reads",
                        subtitle = "Allow/deny agent read access to specific files or directories.",
                        rules = permissionState.getRulesForAction("read_file"),
                        placeholder = "e.g., /path/to/file",
                        onAddRule = { pattern, mode ->
                            viewModel.addPermissionRule(context, "read_file", pattern, mode)
                        },
                        onUpdateRule = { oldPattern, newPattern, newMode ->
                            viewModel.updatePermissionRule(context, "read_file", oldPattern, newPattern, newMode)
                        },
                        onRemoveRule = { pattern ->
                            viewModel.removePermissionRule(context, "read_file", pattern)
                        }
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    PermissionRulesCard(
                        title = "File Writes",
                        subtitle = "Allow/deny agent write access to specific files or directories.",
                        rules = permissionState.getRulesForAction("write_file"),
                        placeholder = "e.g., /path/to/file",
                        onAddRule = { pattern, mode ->
                            viewModel.addPermissionRule(context, "write_file", pattern, mode)
                        },
                        onUpdateRule = { oldPattern, newPattern, newMode ->
                            viewModel.updatePermissionRule(context, "write_file", oldPattern, newPattern, newMode)
                        },
                        onRemoveRule = { pattern ->
                            viewModel.removePermissionRule(context, "write_file", pattern)
                        }
                    )
                    Spacer(modifier = Modifier.height(30.dp))
                }
            }
        }

        GeneralSubPage.TERMINAL_COMMANDS -> {
            val termScrollState = rememberScrollState()
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp, vertical = 6.dp)
            ) {
                SubSheetHeader(
                    title = "Terminal Commands",
                    subtitle = "Configure allowed terminal commands.",
                    onBack = { pageStack.removeAt(pageStack.lastIndex) }
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(termScrollState)
                ) {
                    PermissionRulesCard(
                        title = "Terminal Commands",
                        subtitle = "Allow/deny specific terminal commands.",
                        rules = permissionState.getRulesForAction("command"),
                        placeholder = "e.g., npm test",
                        onAddRule = { pattern, mode ->
                            viewModel.addPermissionRule(context, "command", pattern, mode)
                        },
                        onUpdateRule = { oldPattern, newPattern, newMode ->
                            viewModel.updatePermissionRule(context, "command", oldPattern, newPattern, newMode)
                        },
                        onRemoveRule = { pattern ->
                            viewModel.removePermissionRule(context, "command", pattern)
                        }
                    )
                    Spacer(modifier = Modifier.height(30.dp))
                }
            }
        }

        GeneralSubPage.MCP_TOOLS -> {
            val mcpScrollState = rememberScrollState()
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp, vertical = 6.dp)
            ) {
                SubSheetHeader(
                    title = "MCP Tools",
                    subtitle = "External tools the agent can call via Model Context Protocol.",
                    onBack = { pageStack.removeAt(pageStack.lastIndex) }
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(mcpScrollState)
                ) {
                    PermissionRulesCard(
                        title = "MCP Tools",
                        subtitle = "External tools the agent can call via Model Context Protocol.",
                        rules = permissionState.getRulesForAction("mcp"),
                        placeholder = "Enter tool name or server...",
                        onAddRule = { pattern, mode ->
                            viewModel.addPermissionRule(context, "mcp", pattern, mode)
                        },
                        onUpdateRule = { oldPattern, newPattern, newMode ->
                            viewModel.updatePermissionRule(context, "mcp", oldPattern, newPattern, newMode)
                        },
                        onRemoveRule = { pattern ->
                            viewModel.removePermissionRule(context, "mcp", pattern)
                        }
                    )
                    Spacer(modifier = Modifier.height(30.dp))
                }
            }
        }

        GeneralSubPage.NETWORK_PERMISSIONS -> {
            val netScrollState = rememberScrollState()
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp, vertical = 6.dp)
            ) {
                SubSheetHeader(
                    title = "Network Permissions",
                    subtitle = "Configure allowed and denied URLs for reading.",
                    onBack = { pageStack.removeAt(pageStack.lastIndex) }
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(netScrollState)
                ) {
                    PermissionRulesCard(
                        title = "Read URLs",
                        subtitle = "Allow/deny agent read access to specific URLs or domains.",
                        rules = permissionState.getRulesForAction("read_url"),
                        placeholder = "e.g., https://example.com",
                        onAddRule = { pattern, mode ->
                            viewModel.addPermissionRule(context, "read_url", pattern, mode)
                        },
                        onUpdateRule = { oldPattern, newPattern, newMode ->
                            viewModel.updatePermissionRule(context, "read_url", oldPattern, newPattern, newMode)
                        },
                        onRemoveRule = { pattern ->
                            viewModel.removePermissionRule(context, "read_url", pattern)
                        }
                    )
                    Spacer(modifier = Modifier.height(30.dp))
                }
            }
        }

    }
}

@Composable
fun CircularQuotaRow(
    label: String,
    refreshText: String,
    percentage: Int,
    disabled: Boolean = false,
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 16.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (disabled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
            )
            if (refreshText.isNotBlank()) {
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = refreshText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 16.sp
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "$percentage%",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = if (disabled) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f) else MaterialTheme.colorScheme.onSurface
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(32.dp)
            ) {
                val sweepAngle = (percentage / 100f) * 360f
                val strokeColor = when {
                    disabled -> SemanticColors.DarkChipBorder
                    percentage == 0 -> SemanticColors.StatusError
                    percentage < 50 -> SemanticColors.StatusWarning
                    else -> AntigravityGreen
                }
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(2.dp)
                ) {
                    drawArc(
                        color = SemanticColors.DarkChipBg,
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                    )
                    drawArc(
                        color = strokeColor,
                        startAngle = -90f,
                        sweepAngle = sweepAngle,
                        useCenter = false,
                        style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }
        }
    }
}

@Composable
fun ModelsAndUsageSettingsPage(
    viewModel: AntigravityViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    val userEmail by viewModel.userEmail.collectAsStateWithLifecycle()
    val enableCreditOverages by viewModel.enableCreditOverages.collectAsStateWithLifecycle()
    val userQuotaSummary by viewModel.userQuotaSummary.collectAsStateWithLifecycle()
    val codeAssistTier by viewModel.codeAssistTier.collectAsStateWithLifecycle()
    val isQuotaLoading by viewModel.isQuotaLoading.collectAsStateWithLifecycle()
    val quotaErrorMessage by viewModel.quotaErrorMessage.collectAsStateWithLifecycle()
    val cliModels by viewModel.cliModels.collectAsStateWithLifecycle()

    LaunchedEffect(Unit, userEmail) {
        if (userEmail != null) {
            viewModel.refreshUserQuota(context)
            viewModel.refreshCliModels(context)
        }
    }

    val userName = remember(userEmail) { id.vern.antigravity.oauth.OAuthManager.getUserName(context) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 6.dp)
    ) {
        SubSheetHeader(
            title = "Models & Usage",
            subtitle = "Manage your model quota and account.",
            onBack = onBack,
            trailingAction = if (userEmail != null) {
                {
                    IconButton(
                        onClick = {
                            viewModel.refreshUserQuota(context)
                            viewModel.refreshCliModels(context)
                            Toast.makeText(context, "Refreshing live quota...", Toast.LENGTH_SHORT).show()
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = stringResource(R.string.file_manager_refresh),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else null
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(scrollState),
            verticalArrangement = if (userEmail == null) Arrangement.Center else Arrangement.Top
        ) {
            if (userEmail == null) {
                SettingsCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.AccountCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(36.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = "Sign In Required",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Connect your Google account with OAuth 2.0 to access Gemini models, synchronize live usage, and view model quotas.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                        Button(
                            onClick = { viewModel.startGoogleSignIn(context) },
                            colors = ButtonDefaults.buttonColors(containerColor = AntigravityBlue),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stringResource(R.string.account_sign_in_google), fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(30.dp))
            } else {

            if (isQuotaLoading && userQuotaSummary == null && codeAssistTier == null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(
                            color = AntigravityBlue,
                            modifier = Modifier.size(32.dp),
                            strokeWidth = 3.dp
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Fetching live model quota from Google Cloud Code...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (quotaErrorMessage != null && userQuotaSummary == null && !isQuotaLoading) {
                SettingsCard {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Quota Unavailable",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.error
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = quotaErrorMessage ?: "Check your connection or sign-in state.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = { viewModel.refreshUserQuota(context) },
                            colors = ButtonDefaults.buttonColors(containerColor = AntigravityBlue),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Text(stringResource(R.string.btn_retry), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }

            val curTier = codeAssistTier?.currentTier
            if (curTier != null && curTier.name.isNotBlank()) {
                val planName = curTier.name
                val upgradeDesc = curTier.upgradeSubscriptionText.ifBlank { curTier.description }
                val upgradeUri = curTier.upgradeSubscriptionUri.ifBlank {
                    codeAssistTier?.paidTier?.upgradeSubscriptionUri ?: ""
                }

                SettingsSectionTitle(title = "Plan")
                SettingsCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(
                                text = "Your Plan: $planName",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (upgradeDesc.isNotBlank()) {
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = upgradeDesc,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    lineHeight = 16.sp
                                )
                            }
                        }
                        if (upgradeUri.isNotBlank()) {
                            Button(
                                onClick = {
                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(upgradeUri))
                                    context.startActivity(intent)
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = AntigravityBlue),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.common_btn_upgrade),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(20.dp))
            }

            SettingsSectionTitle(title = "Model Credits")
            SettingsCard {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(
                                text = "Enable AI Credit Overages",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = "When toggled on, Antigravity will use your AI credits to fulfill model requests once you're out of model quota. Antigravity will always use your model quota first before using AI credits.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                lineHeight = 16.sp
                            )
                        }
                        Switch(
                            checked = enableCreditOverages,
                            onCheckedChange = { viewModel.setEnableCreditOverages(context, it) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = AntigravityBlue
                            )
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(20.dp))

            val groups = userQuotaSummary?.groups ?: emptyList()
            if (groups.isNotEmpty()) {
                groups.forEach { group ->
                    SettingsSectionTitleWithInfo(
                        title = group.displayName,
                        info = group.description ?: ""
                    )
                    SettingsCard {
                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp)) {
                            group.buckets.forEachIndexed { idx, bucket ->
                                if (idx > 0) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f))
                                }
                                CircularQuotaRow(
                                    label = bucket.displayName,
                                    refreshText = bucket.description,
                                    percentage = bucket.percentage,
                                    disabled = bucket.disabled
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(20.dp))
                }
            } else if (!isQuotaLoading && quotaErrorMessage == null) {
                SettingsCard {
                    Text(
                        text = "No quota information available for this account.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp)
                    )
                }
                Spacer(modifier = Modifier.height(20.dp))
            }

            val availableModels = userQuotaSummary?.availableModels ?: emptyList()
            val effectiveModels = remember(userQuotaSummary, availableModels, cliModels) {
                if (cliModels.isNotEmpty()) {
                    cliModels
                        .filter { AgyModelsService.isRealAiModel(it.cliId, it.displayName) }
                        .map { cli ->
                            val matchingAvail = availableModels.firstOrNull { avail ->
                                avail.modelId.equals(cli.cliId, ignoreCase = true) ||
                                avail.displayName.equals(cli.label, ignoreCase = true) ||
                                avail.displayName.equals(cli.displayName, ignoreCase = true) ||
                                avail.matches(cli.cliId) ||
                                avail.matches(cli.displayName)
                            }
                            val pct = matchingAvail?.percentage
                                ?: getModelQuotaPercentage(cli.cliId, userQuotaSummary).first
                                ?: getModelQuotaPercentage(cli.displayName, userQuotaSummary).first
                            val resetT = matchingAvail?.resetTime ?: run {
                                val ownerGroup = userQuotaSummary?.groups?.firstOrNull { g ->
                                    g.modelIds.contains(cli.cliId) ||
                                    g.sharedModels.any { shared ->
                                        id.vern.antigravity.data.AvailableModelInfo.normalizeForMatch(shared) == id.vern.antigravity.data.AvailableModelInfo.normalizeForMatch(cli.displayName)
                                    }
                                }
                                ownerGroup?.buckets?.firstOrNull()?.resetTime
                            }
                            val availStatus = matchingAvail?.availability ?: ModelAvailability.AVAILABLE
                            AvailableModelInfo(
                                modelId = cli.cliId,
                                displayName = cli.label.ifBlank { cli.displayName },
                                provider = cli.provider.ifBlank { AgyModelsService.providerForDisplayName(cli.displayName).ifBlank { "Google" } },
                                remainingFraction = pct?.let { it / 100.0 },
                                resetTime = resetT,
                                availability = availStatus
                            )
                        }
                } else {
                    availableModels
                        .filter { AgyModelsService.isRealAiModel(it.modelId, it.displayName) }
                }
            }

            if (effectiveModels.isNotEmpty()) {
                val modelsByProvider = effectiveModels
                    .distinctBy { it.displayName }
                    .groupBy { it.provider }

                if (modelsByProvider.isNotEmpty()) {
                    SettingsSectionTitle(title = "Models & Providers")
                    SettingsCard {
                        Column(modifier = Modifier.padding(14.dp)) {
                            modelsByProvider.entries.forEachIndexed { pIdx, (provider, modelsList) ->
                                if (pIdx > 0) {
                                    HorizontalDivider(
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f),
                                        modifier = Modifier.padding(vertical = 10.dp)
                                    )
                                }
                                val pColor = when (provider) {
                                    "Google" -> AntigravityBlue
                                    "OpenAI" -> AntigravityGreen
                                    else -> Color(0xFFD97706)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(pColor)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "$provider Models",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                modelsList.forEach { m ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 3.dp)
                                    ) {
                                        Text(
                                            text = m.displayName,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                                        )
                                        if (m.availability == ModelAvailability.UNAVAILABLE) {
                                            Text(
                                                text = stringResource(R.string.model_status_unavailable_account),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Medium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                            )
                                        } else if (m.percentage != null) {
                                            Text(
                                                text = stringResource(R.string.status_remaining_pct, m.percentage ?: 0),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if ((m.percentage ?: 0) > 20) AntigravityGreen else MaterialTheme.colorScheme.error
                                            )
                                        } else if (m.resetTime != null) {
                                            val countdown = id.vern.antigravity.service.CloudCodeQuotaService.formatResetCountdown(m.resetTime)
                                            Text(
                                                text = "${stringResource(R.string.status_weekly_limit_reached)} · $countdown",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Medium,
                                                color = MaterialTheme.colorScheme.error
                                            )
                                        } else {
                                            Text(
                                                text = stringResource(R.string.status_model_available),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Medium,
                                                color = AntigravityGreen
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(20.dp))
                }
            }

            Spacer(modifier = Modifier.height(30.dp))
            }
        }
    }
}

@Composable
fun CustomizationsSettingsPage(
    viewModel: AntigravityViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()

    var showRulesBreakdown by remember { mutableStateOf(false) }
    var showOtherBreakdown by remember { mutableStateOf(false) }
    var showAddMcpDialog by remember { mutableStateOf(false) }
    var showRawMcpConfigDialog by remember { mutableStateOf(false) }
    var showSkillsDialog by remember { mutableStateOf(false) }
    var showRulesDialog by remember { mutableStateOf(false) }
    var showPluginsDialog by remember { mutableStateOf(false) }
    var showAgentsDialog by remember { mutableStateOf(false) }
    var showHooksDialog by remember { mutableStateOf(false) }

    val installedSkills by viewModel.installedSkills.collectAsStateWithLifecycle()
    val installedPlugins by viewModel.installedPlugins.collectAsStateWithLifecycle()
    val installedRulesList by viewModel.installedRulesList.collectAsStateWithLifecycle()
    val customAgents by viewModel.customAgents.collectAsStateWithLifecycle()
    val activeAgent by viewModel.activeAgent.collectAsStateWithLifecycle()
    val hooks by viewModel.hooks.collectAsStateWithLifecycle()
    val hooksRawJson by viewModel.hooksRawJson.collectAsStateWithLifecycle()
    val mcpServers by viewModel.mcpServers.collectAsStateWithLifecycle()
    val tokenStats by viewModel.tokenUsageStats.collectAsStateWithLifecycle()
    val sessionTokens by viewModel.sessionTokenStats.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.refreshRules(context)
        viewModel.refreshSkills(context)
        viewModel.refreshPlugins(context)
        viewModel.refreshMcpServers(context)
        viewModel.refreshCustomAgents(context)
        viewModel.refreshHooks(context)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 6.dp)
    ) {
        SubSheetHeader(
            title = "Customizations",
            subtitle = "Configure default behaviors, skills, and MCP servers. Learn more.",
            onBack = onBack
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(scrollState)
        ) {

            SettingsSectionTitle(title = "Token Usage")
            SettingsCard {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "Context token footprint of loaded customizations.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(14.dp))

                    val rulesPct = if (tokenStats.totalLimit > 0) (tokenStats.rulesTokens.toFloat() / tokenStats.totalLimit * 100f) else 0f
                    TokenUsageItem(
                        label = "Rules",
                        usedTokens = tokenStats.rulesTokens,
                        totalTokens = tokenStats.totalLimit,
                        percentage = rulesPct,
                        color = AntigravityBlue,
                        isExpanded = showRulesBreakdown,
                        breakdownLabel = "Show ${tokenStats.rulesBreakdowns.size} breakdowns",
                        onToggleBreakdown = { showRulesBreakdown = !showRulesBreakdown },
                        breakdowns = tokenStats.rulesBreakdowns
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    val skillsPct = if (tokenStats.totalLimit > 0) (tokenStats.skillsTokens.toFloat() / tokenStats.totalLimit * 100f) else 0f
                    TokenUsageItem(
                        label = "Skills",
                        usedTokens = tokenStats.skillsTokens,
                        totalTokens = tokenStats.totalLimit,
                        percentage = skillsPct,
                        color = AntigravityGreen,
                        isExpanded = showOtherBreakdown,
                        breakdownLabel = "Show ${tokenStats.skillsBreakdowns.size} breakdowns",
                        onToggleBreakdown = { showOtherBreakdown = !showOtherBreakdown },
                        breakdowns = tokenStats.skillsBreakdowns
                    )

                    Spacer(modifier = Modifier.height(14.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Live Session Tokens (${sessionTokens.turnCount} turns · ${sessionTokens.source})",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "In: %,d · Out: %,d · Cached: %,d · Total: %,d".format(
                                    sessionTokens.totalInputTokens,
                                    sessionTokens.totalOutputTokens,
                                    sessionTokens.totalCachedTokens,
                                    sessionTokens.grandTotalTokens
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (sessionTokens.grandTotalTokens > 0L) {
                            TextButton(onClick = { viewModel.resetSessionTokenStats(context) }) {
                                Text("Reset", fontSize = 11.5.sp)
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            SettingsCard {
                Column {

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showSkillsDialog = true }
                            .padding(horizontal = 14.dp, vertical = 14.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.settings_customization_skills_label),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "${installedSkills.size}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.15f))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showRulesDialog = true }
                            .padding(horizontal = 14.dp, vertical = 14.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.settings_customization_rules_label),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "${installedRulesList.size}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.15f))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showPluginsDialog = true }
                            .padding(horizontal = 14.dp, vertical = 14.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.settings_customization_plugins_label),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "${installedPlugins.size}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.15f))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showAgentsDialog = true }
                            .padding(horizontal = 14.dp, vertical = 14.dp)
                    ) {
                        Text(
                            text = "Agents",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "${customAgents.size}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.15f))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showHooksDialog = true }
                            .padding(horizontal = 14.dp, vertical = 14.dp)
                    ) {
                        Text(
                            text = "Hooks (hooks.json)",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "${hooks.size}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Installed MCP Servers",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (mcpServers.isNotEmpty()) {
                        Spacer(modifier = Modifier.width(6.dp))
                        BadgePill(text = "${mcpServers.size}")
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            viewModel.refreshMcpServers(context)
                            Toast.makeText(context, "MCP servers refreshed (${mcpServers.size})", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = stringResource(R.string.mcp_btn_refresh),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    OutlinedButton(
                        onClick = { showRawMcpConfigDialog = true },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.height(30.dp)
                    ) {
                        Text(stringResource(R.string.mcp_btn_config), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Button(
                        onClick = { showAddMcpDialog = true },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AntigravityBlue),
                        modifier = Modifier.height(30.dp)
                    ) {
                        Text(stringResource(R.string.mcp_btn_add), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            SettingsCard {
                if (mcpServers.isEmpty()) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 36.dp, horizontal = 16.dp)
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "No MCP servers installed",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Use Add MCP to configure a local tool or remote service, or edit mcp_config.json directly.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        mcpServers.forEach { server ->
                            var showDeleteServerConfirm by remember { mutableStateOf(false) }

                            if (showDeleteServerConfirm) {
                                AlertDialog(
                                    onDismissRequest = { showDeleteServerConfirm = false },
                                    shape = RoundedCornerShape(16.dp),
                                    title = {
                                        DialogBlurEffect()
                                        Text(stringResource(R.string.settings_mcp_delete_title), fontWeight = FontWeight.Bold)
                                    },
                                    text = { Text(stringResource(R.string.settings_mcp_delete_confirm, server.name)) },
                                    confirmButton = {
                                        Button(
                                            onClick = {
                                                viewModel.deleteMcpServer(context, server.name) { ok ->
                                                    if (ok) Toast.makeText(context, context.getString(R.string.settings_mcp_deleted_toast, server.name), Toast.LENGTH_SHORT).show()
                                                }
                                                showDeleteServerConfirm = false
                                            },
                                            shape = RoundedCornerShape(8.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = AntigravityBlue)
                                        ) {
                                            Text(stringResource(R.string.settings_mcp_delete_btn))
                                        }
                                    },
                                    dismissButton = {
                                        TextButton(onClick = { showDeleteServerConfirm = false }) { Text(stringResource(R.string.btn_cancel)) }
                                    }
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                    .padding(10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = server.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Surface(
                                            shape = RoundedCornerShape(4.dp),
                                            color = if (server.isRemote) Color(0xFF6366F1).copy(alpha = 0.2f) else AntigravityBlue.copy(alpha = 0.2f)
                                        ) {
                                            Text(
                                                text = if (server.isRemote) "Remote HTTP" else "Stdio",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = if (server.isRemote) Color(0xFF818CF8) else AntigravityBlue,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Surface(
                                            shape = RoundedCornerShape(4.dp),
                                            color = AntigravityGreen.copy(alpha = 0.15f)
                                        ) {
                                            Text(
                                                text = "Active",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = AntigravityGreen,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = server.displayTarget,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontFamily = FontFamily.Monospace,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (server.source != "Global") {
                                        Text(
                                            text = "Source: ${server.source}",
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                        )
                                    }
                                }

                                IconButton(
                                    onClick = { showDeleteServerConfirm = true },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = stringResource(R.string.mcp_btn_delete_server),
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(30.dp))
        }
    }

    if (showAddMcpDialog) {
        AddMcpServerDialog(
            onConfirm = { server ->
                viewModel.saveMcpServer(context, server) { ok ->
                    if (ok) {
                        Toast.makeText(context, "MCP server '${server.name}' configured!", Toast.LENGTH_SHORT).show()
                        showAddMcpDialog = false
                    } else {
                        Toast.makeText(context, "Failed to configure MCP server", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onDismiss = { showAddMcpDialog = false }
        )
    }

    if (showRawMcpConfigDialog) {
        var rawJsonText by remember { mutableStateOf("") }
        var isRawLoading by remember { mutableStateOf(true) }

        LaunchedEffect(Unit) {
            rawJsonText = viewModel.loadRawMcpConfig(context)
            isRawLoading = false
        }

        if (!isRawLoading) {
            RawMcpConfigDialog(
                initialJson = rawJsonText,
                onSave = { updatedJson ->
                    viewModel.saveRawMcpConfig(context, updatedJson) { ok ->
                        if (ok) {
                            Toast.makeText(context, "mcp_config.json saved!", Toast.LENGTH_SHORT).show()
                            showRawMcpConfigDialog = false
                        } else {
                            Toast.makeText(context, "Invalid JSON format", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                onDismiss = { showRawMcpConfigDialog = false }
            )
        }
    }

    if (showAgentsDialog) {
        CustomAgentsDialog(
            agents = customAgents,
            activeAgent = activeAgent,
            onSelectActiveAgent = { name -> viewModel.setActiveAgent(context, name) },
            onCreateAgent = { name, desc, body ->
                viewModel.saveCustomAgent(context, name, desc, body) { ok ->
                    Toast.makeText(context, if (ok) "Agent saved" else "Failed saving agent", Toast.LENGTH_SHORT).show()
                }
            },
            onDeleteAgent = { name -> viewModel.deleteCustomAgent(context, name) },
            onDismiss = { showAgentsDialog = false }
        )
    }

    if (showHooksDialog) {
        HooksManagementDialog(
            hooks = hooks,
            rawJson = hooksRawJson,
            onToggleHook = { name, en -> viewModel.toggleHookEnabled(context, name, en) },
            onDeleteHook = { name -> viewModel.deleteHook(context, name) },
            onSaveRawJson = { raw ->
                viewModel.saveRawHooks(context, raw) { ok ->
                    Toast.makeText(context, if (ok) "hooks.json saved" else "Invalid JSON", Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = { showHooksDialog = false }
        )
    }

    if (showSkillsDialog) {
        SkillsManagementDialog(
            viewModel = viewModel,
            onDismiss = { showSkillsDialog = false }
        )
    }

    if (showRulesDialog) {
        RulesManagementDialog(
            viewModel = viewModel,
            onDismiss = { showRulesDialog = false }
        )
    }

    if (showPluginsDialog) {
        PluginsManagementDialog(
            viewModel = viewModel,
            onDismiss = { showPluginsDialog = false }
        )
    }
}

@Composable
fun AccountSettingsPage(
    viewModel: AntigravityViewModel,
    onBack: () -> Unit,
    onNavigateTo: (SettingsPage) -> Unit = {}
) {
    val context = LocalContext.current
    val userEmail by viewModel.userEmail.collectAsStateWithLifecycle()
    val userName by viewModel.userName.collectAsStateWithLifecycle()
    val userPicture by viewModel.userPicture.collectAsStateWithLifecycle()
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val codeAssistTier by viewModel.codeAssistTier.collectAsStateWithLifecycle()
    val scrollState = rememberScrollState()
    val token: String? = remember(userEmail) { OAuthManager.getAccessToken(context) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 6.dp)
    ) {
        SubSheetHeader(
            title = stringResource(R.string.account_title),
            subtitle = stringResource(R.string.account_subtitle),
            onBack = onBack
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(scrollState)
        ) {
            SettingsCard {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(if (userEmail != null) AntigravityBlue else MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center
                        ) {
                            if (!userPicture.isNullOrBlank()) {
                                AsyncImage(
                                    model = userPicture,
                                    contentDescription = userName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else if (userEmail != null) {
                                Text(
                                    text = (userName.takeIf { it.isNotBlank() } ?: "U").take(1).uppercase(),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 20.sp,
                                    color = Color.White
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.AccountCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = if (userEmail != null) userName.ifBlank { "Google User" } else stringResource(R.string.account_not_signed_in),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                if (userEmail != null) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    val tierType = codeAssistTier?.tierType ?: SubscriptionTierType.FREE
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = when (tierType) {
                                            SubscriptionTierType.ULTRA -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.15f)
                                            SubscriptionTierType.PRO -> AntigravityBlue.copy(alpha = 0.15f)
                                            SubscriptionTierType.ENTERPRISE -> MaterialTheme.colorScheme.secondary.copy(alpha = 0.15f)
                                            else -> MaterialTheme.colorScheme.surfaceVariant
                                        }
                                    ) {
                                        Text(
                                            text = when (tierType) {
                                                SubscriptionTierType.ULTRA -> stringResource(R.string.account_tier_ultra)
                                                SubscriptionTierType.PRO -> stringResource(R.string.account_tier_pro)
                                                SubscriptionTierType.ENTERPRISE -> stringResource(R.string.account_tier_enterprise)
                                                else -> stringResource(R.string.account_tier_free)
                                            },
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                            fontWeight = FontWeight.Bold,
                                            color = when (tierType) {
                                                SubscriptionTierType.ULTRA -> MaterialTheme.colorScheme.tertiary
                                                SubscriptionTierType.PRO -> AntigravityBlue
                                                SubscriptionTierType.ENTERPRISE -> MaterialTheme.colorScheme.secondary
                                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            if (!userEmail.isNullOrBlank()) {
                                Text(
                                    text = userEmail ?: "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = if (userEmail != null) stringResource(R.string.status_authenticated) else stringResource(R.string.account_not_authenticated),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (userEmail != null) AntigravityGreen else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f))
                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        stringResource(R.string.account_details_header),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        stringResource(R.string.account_token_path),
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        if (userEmail != null) stringResource(R.string.account_status_active) else stringResource(R.string.account_status_disconnected),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (userEmail != null) AntigravityGreen else MaterialTheme.colorScheme.error
                    )

                    if (!token.isNullOrBlank()) {
                        val displayToken = token
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = stringResource(R.string.account_token_label),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)
                            ) {
                                Text(
                                    text = displayToken,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cm.setPrimaryClip(ClipData.newPlainText("access_token", displayToken))
                                        Toast.makeText(context, context.getString(R.string.account_token_copied), Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ContentCopy,
                                        contentDescription = stringResource(R.string.chat_copy_code),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    if (userEmail != null) {
                        Button(
                            onClick = { onNavigateTo(SettingsPage.MODELS_AND_USAGE) },
                            colors = ButtonDefaults.buttonColors(containerColor = AntigravityBlue),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_model_gemini),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.account_btn_models_usage),
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedButton(
                                onClick = {
                                    viewModel.refreshAuthState(context)
                                    Toast.makeText(context, context.getString(R.string.account_toast_token_refreshed), Toast.LENGTH_SHORT).show()
                                },
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(stringResource(R.string.account_btn_refresh_token))
                            }

                            OutlinedButton(
                                onClick = {
                                    viewModel.signOutGoogle(context)
                                    Toast.makeText(context, context.getString(R.string.account_toast_signed_out), Toast.LENGTH_SHORT).show()
                                    onBack()
                                },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(stringResource(R.string.account_btn_sign_out))
                            }
                        }
                    } else {
                        Button(
                            onClick = {
                                viewModel.startGoogleSignIn(context)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = AntigravityBlue),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stringResource(R.string.account_btn_sign_in))
                        }
                    }
                }
            }

            if (userEmail != null || accounts.isNotEmpty()) {
                Spacer(modifier = Modifier.height(20.dp))

                Text(
                    text = stringResource(R.string.account_switcher_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.account_switcher_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(12.dp))

                val otherAccounts = remember(accounts, userEmail) {
                    accounts.filter { !it.email.equals(userEmail, ignoreCase = true) }
                }

                SettingsCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                            .animateContentSize()
                    ) {
                        if (otherAccounts.isNotEmpty()) {
                            otherAccounts.forEachIndexed { idx, acc ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            viewModel.switchAccount(context, acc.id)
                                            Toast.makeText(
                                                context,
                                                context.getString(R.string.account_switched_toast, acc.email),
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                        .padding(vertical = 8.dp, horizontal = 4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.surfaceVariant),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (!acc.picture.isNullOrBlank()) {
                                            AsyncImage(
                                                model = acc.picture,
                                                contentDescription = acc.name,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Text(
                                                text = acc.name.take(1).uppercase().ifBlank { "U" },
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.width(12.dp))

                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = acc.name.ifBlank { acc.email },
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Medium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = when (acc.tierType) {
                                                    SubscriptionTierType.ULTRA -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.15f)
                                                    SubscriptionTierType.PRO -> AntigravityBlue.copy(alpha = 0.15f)
                                                    SubscriptionTierType.ENTERPRISE -> MaterialTheme.colorScheme.secondary.copy(alpha = 0.15f)
                                                    else -> MaterialTheme.colorScheme.surfaceVariant
                                                }
                                            ) {
                                                Text(
                                                    text = when (acc.tierType) {
                                                        SubscriptionTierType.ULTRA -> stringResource(R.string.account_tier_ultra)
                                                        SubscriptionTierType.PRO -> stringResource(R.string.account_tier_pro)
                                                        SubscriptionTierType.ENTERPRISE -> stringResource(R.string.account_tier_enterprise)
                                                        else -> stringResource(R.string.account_tier_free)
                                                    },
                                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                                    fontWeight = FontWeight.Bold,
                                                    color = when (acc.tierType) {
                                                        SubscriptionTierType.ULTRA -> MaterialTheme.colorScheme.tertiary
                                                        SubscriptionTierType.PRO -> AntigravityBlue
                                                        SubscriptionTierType.ENTERPRISE -> MaterialTheme.colorScheme.secondary
                                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                                    },
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = acc.email,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    IconButton(
                                        onClick = {
                                            viewModel.removeAccount(context, acc.id)
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = stringResource(R.string.account_remove_button),
                                            tint = MaterialTheme.colorScheme.error.copy(alpha = 0.7f),
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }

                                if (idx < otherAccounts.size - 1) {
                                    HorizontalDivider(
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.15f),
                                        modifier = Modifier.padding(vertical = 4.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Button(
                            onClick = { viewModel.startGoogleSignIn(context) },
                            colors = ButtonDefaults.buttonColors(containerColor = AntigravityBlue),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.account_add_button),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(30.dp))
        }
    }
}

@Composable
fun DeveloperSettingsPage(
    viewModel: AntigravityViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val engineStatus by viewModel.engineStatus.collectAsStateWithLifecycle()
    val logs by viewModel.executionLogs.collectAsStateWithLifecycle()
    val remoteControlStatus by viewModel.remoteControlStatus.collectAsStateWithLifecycle()
    val isRemoteControlBusy by viewModel.isRemoteControlBusy.collectAsStateWithLifecycle()
    val scrollState = rememberScrollState()

    LaunchedEffect(Unit) {
        if (remoteControlStatus == null) {
            viewModel.refreshRemoteControlStatus(context)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 6.dp)
    ) {
        SubSheetHeader(
            title = "Developer & System",
            subtitle = "Runtime diagnostics, service status, and userspace management.",
            onBack = onBack
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(scrollState)
        ) {

            SettingsSectionTitle(title = stringResource(R.string.dev_userspace_engine_title))
            SettingsCard {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = stringResource(R.string.dev_userspace_prefix_title),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "${context.filesDir}/usr",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f))
                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column {
                            Text(
                                text = stringResource(R.string.dev_core_service_title),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = stringResource(R.string.dev_core_service_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(if (engineStatus.isRunning) AntigravityGreen else AntigravityRed)
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                if (engineStatus.isRunning) {
                                    viewModel.stopCoreService(context)
                                } else {
                                    viewModel.startCoreService(context)
                                }
                            },
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = if (engineStatus.isRunning) Icons.Default.Stop else Icons.Default.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(
                                    if (engineStatus.isRunning) R.string.dev_btn_stop_core_service
                                    else R.string.dev_btn_start_core_service
                                ),
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                viewModel.restartCoreService(context)
                            },
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.RestartAlt,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.dev_btn_restart_core_service),
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    OutlinedButton(
                        onClick = {
                            viewModel.bootEngine(context) {}
                        },
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = stringResource(R.string.dev_btn_reinstall_bootstrap))
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f))
                    Spacer(modifier = Modifier.height(12.dp))

                    BatteryOptimizationStatusSection(context = context)

                    val lastExitSummary = remember { viewModel.getLastProcessExitSummary(context) }
                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f))
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.dev_last_exit_title),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = lastExitSummary ?: stringResource(R.string.dev_last_exit_none),
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f))
                    Spacer(modifier = Modifier.height(12.dp))

                    val coreState by viewModel.coreUpdateState.collectAsStateWithLifecycle()
                    LaunchedEffect(Unit) {
                        if (coreState.currentVersion.isEmpty()) {
                            viewModel.checkForCoreEngineUpdate(context)
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.core_update_title),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            AnimatedContent(
                                targetState = coreState,
                                transitionSpec = {
                                    fadeIn(animationSpec = tween(250)).togetherWith(fadeOut(animationSpec = tween(200)))
                                },
                                label = "CoreUpdateSubtitle"
                            ) { state ->
                                val statusText = when {
                                    state.isChecking -> stringResource(R.string.core_update_checking)
                                    state.isUpdateAvailable -> stringResource(R.string.core_update_available, state.latestVersion ?: "")
                                    state.error != null -> stringResource(R.string.core_update_network_error)
                                    state.currentVersion.isNotEmpty() -> stringResource(R.string.core_update_current_version, state.currentVersion)
                                    else -> stringResource(R.string.core_update_up_to_date)
                                }
                                Text(
                                    text = statusText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (state.isUpdateAvailable) AntigravityBlue else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (coreState.isChecking) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = AntigravityBlue
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                viewModel.checkForCoreEngineUpdate(context, force = true)
                            },
                            enabled = !coreState.isChecking,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.core_update_btn_check),
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        AnimatedVisibility(
                            visible = coreState.isUpdateAvailable,
                            enter = fadeIn() + expandVertically(),
                            exit = fadeOut() + shrinkVertically(),
                            modifier = Modifier.weight(1f)
                        ) {
                            Button(
                                onClick = {
                                    viewModel.applyCoreEngineUpdate(context)
                                },
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = AntigravityBlue),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.core_update_btn_update),
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedButton(
                        onClick = { viewModel.openChangelogDialog(context) },
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Release Notes (agy changelog)",
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            SettingsSectionTitle(title = "Remote Control")
            SettingsCard {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Remote Control Daemon",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = remoteControlStatus ?: "Checking `agy remote-control status`...",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (isRemoteControlBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = AntigravityBlue
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { viewModel.startRemoteControl(context) },
                            enabled = !isRemoteControlBusy,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Start", fontSize = 12.sp, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { viewModel.stopRemoteControl(context) },
                            enabled = !isRemoteControlBusy,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Stop", fontSize = 12.sp, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { viewModel.refreshRemoteControlStatus(context) },
                            enabled = !isRemoteControlBusy,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Status", fontSize = 12.sp, maxLines = 1)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            SettingsSectionTitle(title = stringResource(R.string.dev_terminal_logs_title))
            LogViewer(
                logs = logs,
                onCopyLogs = { viewModel.copyLogsToClipboard(context) },
                onExportLogs = { viewModel.exportLogsToFile(context) }
            )

            Spacer(modifier = Modifier.height(30.dp))
        }
    }
}

@Composable
fun SettingsSectionTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
    )
}

@Composable
fun SettingsSectionTitleWithInfo(
    title: String,
    info: String = "",
    subtitle: String? = null
) {
    val context = LocalContext.current
    Column(modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (info.isNotBlank()) {
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = stringResource(R.string.common_info),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier
                        .size(14.dp)
                        .clickable {
                            Toast.makeText(context, info, Toast.LENGTH_SHORT).show()
                        }
                )
            }
        }
        if (!subtitle.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                fontSize = 11.sp
            )
        }
    }
}

@Composable
fun SettingsCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f)),
        modifier = modifier.fillMaxWidth(),
        content = content
    )
}

@Composable
fun BadgePill(text: String) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.padding(2.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
        )
    }
}

@Composable
fun CircularQuotaIndicator(
    percentage: Int,
    modifier: Modifier = Modifier
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(44.dp)
    ) {
        val sweepAngle = (percentage / 100f) * 360f
        Canvas(modifier = Modifier.fillMaxSize().padding(4.dp)) {

            drawArc(
                color = SemanticColors.DarkChipBg,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
            )

            drawArc(
                color = AntigravityGreen,
                startAngle = -90f,
                sweepAngle = sweepAngle,
                useCenter = false,
                style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
            )
        }
        Text(
            text = "$percentage%",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
fun TokenUsageItem(
    label: String,
    usedTokens: Int,
    totalTokens: Int,
    percentage: Float,
    color: Color,
    isExpanded: Boolean,
    breakdownLabel: String,
    onToggleBreakdown: () -> Unit,
    breakdowns: List<Pair<String, Int>>
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "%,d / %,d [%.1f%%]".format(usedTokens, totalTokens, percentage),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        LinearProgressIndicator(
            progress = { percentage / 100f },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp)),
            color = color,
            trackColor = MaterialTheme.colorScheme.surfaceVariant
        )

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = if (isExpanded) "Hide breakdowns" else breakdownLabel,
            style = MaterialTheme.typography.labelSmall,
            color = AntigravityBlue,
            fontWeight = FontWeight.Medium,
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .clickable { onToggleBreakdown() }
                .padding(vertical = 2.dp)
        )

        if (isExpanded) {
            Spacer(modifier = Modifier.height(4.dp))
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                    breakdowns.forEach { (name, tokens) ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                        ) {
                            Text(name, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Text(stringResource(R.string.settings_tokens_count, tokens), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

enum class CustomizationKind(
    val titleRes: Int,
    val emptyRes: Int,
    val addTitleRes: Int,
    val addDescRes: Int,
    val nameLabelRes: Int,
    val descLabelRes: Int,
    val isSkill: Boolean
) {
    SKILLS(
        titleRes = R.string.customization_skills_title,
        emptyRes = R.string.customization_skills_empty,
        addTitleRes = R.string.customization_add_skill_title,
        addDescRes = R.string.customization_add_skill_desc,
        nameLabelRes = R.string.customization_skill_name_label,
        descLabelRes = R.string.customization_desc_label,
        isSkill = true
    ),
    PLUGINS(
        titleRes = R.string.customization_plugins_title,
        emptyRes = R.string.customization_plugins_empty,
        addTitleRes = R.string.customization_add_plugin_title,
        addDescRes = R.string.customization_add_plugin_desc,
        nameLabelRes = R.string.customization_plugin_name_label,
        descLabelRes = R.string.customization_plugin_desc_label,
        isSkill = false
    )
}

