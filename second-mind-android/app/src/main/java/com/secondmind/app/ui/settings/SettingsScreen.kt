package com.secondmind.app.ui.settings

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.animation.animateContentSize
import com.secondmind.app.data.local.LimitKind
import com.secondmind.app.data.local.GeminiUsageState
import com.secondmind.app.data.local.GeminiClock
import kotlin.math.roundToInt
import com.secondmind.app.ui.components.bounceClick
import com.secondmind.app.ui.components.animatedColor
import com.secondmind.app.ui.components.Motion
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.animation.togetherWith
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.expandVertically
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.NorthEast
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import com.secondmind.app.data.repository.ImportResult
import com.secondmind.app.data.search.SearchImprover
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.compose.ui.window.Dialog
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.animation.scaleIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.secondmind.app.data.local.AiLogEntry
import com.secondmind.app.data.remote.GeminiModels
import com.secondmind.app.ui.components.navBarBottom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.secondmind.app.data.local.LayoutPreference
import com.secondmind.app.data.local.ThemePreference
import com.secondmind.app.data.screenshot.ScreenshotWatcher
import com.secondmind.app.data.local.UserSettings
import com.secondmind.app.data.media.YtDlpAudioFetcher
import com.secondmind.app.ui.components.openExternalUrl
import com.secondmind.app.ui.theme.LocalVaultColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Settings has two pages: the everyday one, and "Advanced" for everything about how Gemini is used. */
@Composable
fun SettingsScreen(
    settings: UserSettings,
    onSaveApiKey: (String) -> Unit,
    onTestApiKey: suspend (String, String) -> Result<String>,
    onSelectModel: (String) -> Unit,
    onSetCustomModel: (String) -> Unit,
    onToggleReelAudio: (Boolean) -> Unit,
    onUpdateYtDlp: suspend () -> Result<String>,
    onSaveTavily: (String) -> Unit,
    onTestTavily: suspend (String) -> Result<String>,
    onSaveBackup: (String, String) -> Unit,
    onTestBackup: suspend (String, String) -> Result<String>,
    onToggleBackupFirst: (Boolean) -> Unit,
    onSelectTheme: (ThemePreference) -> Unit,
    onSelectLayout: (LayoutPreference) -> Unit,
    onSelectAskLimit: (Int) -> Unit,
    onToggleAutoSave: (Boolean) -> Unit,
    onToggleScreenshotPrompt: (Boolean) -> Unit,
    onExportJson: suspend () -> String,
    onImportJson: suspend (String) -> Result<ImportResult>,
    onExportKeys: () -> String?,
    onImportKeys: (String) -> Result<Int>,
    onOpenPlaylist: () -> Unit,
    onClearAll: () -> Unit,
    savesWithoutSearchWords: Int,
    onImproveSearch: suspend ((Int, Int) -> Unit) -> SearchImprover.Outcome,
    aiLog: List<AiLogEntry>,
    usage: GeminiUsageState,
    onBack: (() -> Unit)? = null
) {
    var advanced by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = advanced) { advanced = false }

    AnimatedContent(
        targetState = advanced,
        modifier = Modifier.fillMaxSize(),
        transitionSpec = {
            if (targetState) {
                (slideInHorizontally(tween(Motion.Medium, easing = Motion.Emphasized)) { it / 6 } +
                    fadeIn(tween(Motion.Medium, delayMillis = 40))) togetherWith
                    (slideOutHorizontally(tween(Motion.Medium, easing = Motion.Emphasized)) { -it / 8 } +
                        fadeOut(tween(Motion.Quick)))
            } else {
                (slideInHorizontally(tween(Motion.Medium, easing = Motion.Emphasized)) { -it / 8 } +
                    fadeIn(tween(Motion.Medium, delayMillis = 40))) togetherWith
                    (slideOutHorizontally(tween(Motion.Medium, easing = Motion.Emphasized)) { it / 6 } +
                        fadeOut(tween(Motion.Quick)))
            }
        },
        label = "settingsPage"
    ) { showAdvanced ->
        if (showAdvanced) {
            AdvancedSettingsPage(
                settings = settings,
                onSelectModel = onSelectModel,
                onSetCustomModel = onSetCustomModel,
                onToggleReelAudio = onToggleReelAudio,
                onUpdateYtDlp = onUpdateYtDlp,
                onSelectAskLimit = onSelectAskLimit,
                savesWithoutSearchWords = savesWithoutSearchWords,
                onImproveSearch = onImproveSearch,
                aiLog = aiLog,
                usage = usage,
                onBack = { advanced = false }
            )
        } else {
            SettingsMainPage(
                settings = settings,
                onSaveApiKey = onSaveApiKey,
                onTestApiKey = onTestApiKey,
                onSaveTavily = onSaveTavily,
                onTestTavily = onTestTavily,
                onSaveBackup = onSaveBackup,
                onTestBackup = onTestBackup,
                onToggleBackupFirst = onToggleBackupFirst,
                onSelectTheme = onSelectTheme,
                onSelectLayout = onSelectLayout,
                onToggleAutoSave = onToggleAutoSave,
                onToggleScreenshotPrompt = onToggleScreenshotPrompt,
                onExportJson = onExportJson,
                onImportJson = onImportJson,
                onExportKeys = onExportKeys,
                onImportKeys = onImportKeys,
                onOpenPlaylist = onOpenPlaylist,
                onClearAll = onClearAll,
                onOpenAdvanced = { advanced = true },
                onBack = onBack
            )
        }
    }
}

@Composable
private fun SettingsMainPage(
    settings: UserSettings,
    onSaveApiKey: (String) -> Unit,
    onTestApiKey: suspend (String, String) -> Result<String>,
    onSaveTavily: (String) -> Unit,
    onTestTavily: suspend (String) -> Result<String>,
    onSaveBackup: (String, String) -> Unit,
    onTestBackup: suspend (String, String) -> Result<String>,
    onToggleBackupFirst: (Boolean) -> Unit,
    onSelectTheme: (ThemePreference) -> Unit,
    onSelectLayout: (LayoutPreference) -> Unit,
    onToggleAutoSave: (Boolean) -> Unit,
    onToggleScreenshotPrompt: (Boolean) -> Unit,
    onExportJson: suspend () -> String,
    onImportJson: suspend (String) -> Result<ImportResult>,
    onExportKeys: () -> String?,
    onImportKeys: (String) -> Result<Int>,
    onOpenPlaylist: () -> Unit,
    onClearAll: () -> Unit,
    onOpenAdvanced: () -> Unit,
    onBack: (() -> Unit)? = null
) {
    val colors = LocalVaultColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var keyInput by remember(settings.geminiApiKey) { mutableStateOf(settings.geminiApiKey) }
    var showKey by remember { mutableStateOf(false) }
    var testStatus by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }

    // The screenshot prompt needs photo and notification access; the switch only turns on once both are allowed.
    val screenshotPermissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (ScreenshotWatcher.hasAccess(context)) {
            onToggleScreenshotPrompt(true)
        } else {
            Toast.makeText(context, "Allow notifications and photo access, then switch this on again.", Toast.LENGTH_LONG).show()
        }
    }

    // Backup goes to a real file the person picks, and comes back from one.
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            val saved = runCatching {
                val json = onExportJson()
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                        ?: error("Could not open the file")
                }
            }
            Toast.makeText(
                context,
                if (saved.isSuccess) "Backup saved" else "Could not save the backup",
                Toast.LENGTH_SHORT
            ).show()
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                        ?: error("Could not open the file")
                }
            }
            val result = text.fold(onSuccess = { onImportJson(it) }, onFailure = { Result.failure(it) })
            val message = result.fold(
                onSuccess = {
                    when {
                        it.added == 0 && it.skipped == 0 -> "The backup is empty"
                        it.added == 0 -> "Nothing new: all ${it.skipped} saves are already in your vault"
                        it.skipped == 0 -> "Added ${it.added} saves"
                        else -> "Added ${it.added} saves, skipped ${it.skipped} already in your vault"
                    }
                },
                onFailure = { (it as? IllegalArgumentException)?.message ?: "Could not read that file" }
            )
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }

    // The keys go into their own small file, so a new APK (after deleting the old one) needs no typing.
    val keysExportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            val saved = runCatching {
                val json = onExportKeys() ?: error("No keys to save")
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                        ?: error("Could not open the file")
                }
            }
            Toast.makeText(
                context,
                if (saved.isSuccess) "Keys saved to the file" else "Could not save the keys",
                Toast.LENGTH_SHORT
            ).show()
        }
    }
    val keysImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                        ?: error("Could not open the file")
                }
            }
            val result = text.fold(onSuccess = { onImportKeys(it) }, onFailure = { Result.failure(it) })
            val message = result.fold(
                onSuccess = { if (it == 1) "Loaded 1 key" else "Loaded $it keys" },
                onFailure = { (it as? IllegalArgumentException)?.message ?: "Could not read that file" }
            )
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 120.dp + navBarBottom()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .statusBarsPadding()
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (onBack != null) {
                    Box(
                        modifier = Modifier
                            .bounceClick(0.88f) { onBack() }
                            .size(40.dp)
                            .clip(androidx.compose.foundation.shape.CircleShape)
                            .background(colors.card)
                            .border(1.dp, colors.border, androidx.compose.foundation.shape.CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.ArrowBack, contentDescription = "Back", tint = colors.text, modifier = Modifier.size(19.dp))
                    }
                }
                Text(
                    text = "Settings",
                    color = colors.text,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.5).sp
                )
            }
        }

        // 1. Connect Your Own Gemini API Key (Hero Card for MVP)
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(colors.card)
                    .border(1.dp, colors.border, RoundedCornerShape(24.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.ai.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Key, contentDescription = null, tint = colors.aiText, modifier = Modifier.size(22.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Connect Your Gemini AI", color = colors.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text("Paste your free Google AI Studio key", color = colors.text2, fontSize = 12.5.sp)
                    }
                    if (settings.geminiApiKey.isNotBlank()) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = "Linked", tint = colors.mint, modifier = Modifier.size(20.dp))
                    }
                }

                // Masked Key Input
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.elev)
                        .border(1.dp, colors.border, RoundedCornerShape(16.dp))
                        .padding(horizontal = 14.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BasicTextField(
                        value = keyInput,
                        onValueChange = { keyInput = it },
                        singleLine = true,
                        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                        textStyle = TextStyle(color = colors.text, fontSize = 13.5.sp),
                        cursorBrush = SolidColor(colors.pop),
                        decorationBox = { inner ->
                            if (keyInput.isBlank()) Text("Paste key (AQ… or AIza…)", color = colors.text2, fontSize = 13.5.sp)
                            inner()
                        },
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = if (showKey) "Hide" else "Show",
                        color = colors.aiText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.bounceClick(0.9f) { showKey = !showKey }
                    )
                }

                // Save + Test Buttons
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .bounceClick(0.95f) {
                                onSaveApiKey(keyInput)
                                Toast.makeText(context, "Gemini API key saved locally", Toast.LENGTH_SHORT).show()
                            }
                            .weight(1f)
                            .clip(RoundedCornerShape(999.dp))
                            .background(colors.pop)
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Save Key", color = colors.onPop, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                    }

                    Box(
                        modifier = Modifier
                            .bounceClick(0.95f) {
                                if (keyInput.isBlank()) {
                                    Toast.makeText(context, "Paste a Gemini API key first", Toast.LENGTH_SHORT).show()
                                    return@bounceClick
                                }
                                onSaveApiKey(keyInput)
                                testing = true
                                testStatus = "Testing..."
                                scope.launch {
                                    val res = withContext(Dispatchers.IO) { onTestApiKey(keyInput.trim(), settings.geminiModel) }
                                    testing = false
                                    testStatus = res.fold(
                                        onSuccess = { "✓ $it" },
                                        onFailure = { "✗ ${it.message ?: "Failed"}" }
                                    )
                                }
                            }
                            .weight(1f)
                            .clip(RoundedCornerShape(999.dp))
                            .background(colors.elev)
                            .border(1.dp, colors.border, RoundedCornerShape(999.dp))
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(if (testing) "Testing..." else "Test Key", color = colors.text, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                if (testStatus != null) {
                    // The result fades in, and "Testing..." cross-fades into the verdict.
                    val statusVisible = remember { MutableTransitionState(false).apply { targetState = true } }
                    AnimatedVisibility(
                        visibleState = statusVisible,
                        enter = fadeIn(tween(Motion.Medium)) + expandVertically(tween(Motion.Medium, easing = Motion.Emphasized)),
                        exit = ExitTransition.None
                    ) {
                        AnimatedContent(
                            targetState = testStatus ?: "",
                            transitionSpec = { fadeIn(tween(Motion.Short, delayMillis = 60)) togetherWith fadeOut(tween(Motion.Quick)) },
                            label = "keyTestStatus"
                        ) { status ->
                            Text(
                                text = status,
                                color = if (status.startsWith("✓")) colors.mint else colors.rec,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .bounceClick(0.98f) { openExternalUrl(context, KeyLinks.GEMINI) }
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.ai.copy(alpha = 0.12f))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Get free Gemini key on Google AI Studio", color = colors.aiText, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    Icon(Icons.Rounded.NorthEast, contentDescription = null, tint = colors.aiText, modifier = Modifier.size(15.dp))
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Shield, contentDescription = null, tint = colors.mint, modifier = Modifier.size(16.dp))
                    Text("100% Local MVP · Key stays only on your phone", color = colors.text2, fontSize = 12.sp)
                }
            }
        }

        // Real links and a backup AI, both optional, each with its own free key.
        item { TavilyCard(settings = settings, onSave = onSaveTavily, onTest = onTestTavily) }
        item {
            BackupAiCard(
                settings = settings,
                onSave = onSaveBackup,
                onTest = onTestBackup,
                onToggleFirst = onToggleBackupFirst
            )
        }

        // 2. Preferences Card (Exact match of 10-settings/dark.png)
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(colors.card)
                    .border(1.dp, colors.border, RoundedCornerShape(24.dp))
                    .padding(vertical = 8.dp)
            ) {
                Text(
                    "Preferences",
                    color = colors.text,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 4.dp)
                )

                ChoiceRow(
                    title = "Theme",
                    options = listOf(
                        Choice(ThemePreference.OLED_DARK, "OLED Dark", "Pure black, easy on the eyes and the battery."),
                        Choice(ThemePreference.CHALK_LIGHT, "Editorial Light", "Bright and paper-like."),
                        Choice(ThemePreference.SYSTEM, "System default", "Follow your phone's dark or light setting.")
                    ),
                    selected = settings.theme,
                    onSelect = onSelectTheme
                )
                SettingsDivider()
                ChoiceRow(
                    title = "Vault layout",
                    options = listOf(
                        Choice(LayoutPreference.RICH_LIST, "Rich list", "One card per row with the full summary."),
                        Choice(LayoutPreference.GRID_2COL, "2-column grid", "Two compact cards per row.")
                    ),
                    selected = settings.defaultLayout,
                    onSelect = onSelectLayout
                )
                SettingsDivider()
                SwitchRow(
                    title = "YouTube auto-save",
                    description = "Save a shared YouTube link by itself after 3.5 seconds. Turn off to confirm each save yourself.",
                    checked = settings.autoSaveCountdown,
                    onCheckedChange = onToggleAutoSave
                )
                SettingsDivider()
                SwitchRow(
                    title = "Offer to save screenshots",
                    description = "Right after you take a screenshot, show a \"Save to Snag\" notification. Snag only looks at the newest screenshot, on this phone.",
                    checked = settings.screenshotPrompt,
                    onCheckedChange = { on ->
                        when {
                            !on -> onToggleScreenshotPrompt(false)
                            ScreenshotWatcher.hasAccess(context) -> onToggleScreenshotPrompt(true)
                            else -> screenshotPermissions.launch(ScreenshotWatcher.requiredPermissions())
                        }
                    }
                )
            }
        }

        // Everything about how Gemini is used lives one page deeper.
        item {
            Row(
                modifier = Modifier
                    .bounceClick(0.985f) { onOpenAdvanced() }
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(colors.card)
                    .border(1.dp, colors.border, RoundedCornerShape(24.dp))
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.elev),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Tune, contentDescription = null, tint = colors.text, modifier = Modifier.size(20.dp))
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Advanced", color = colors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Gemini model, daily AI limit, usage and activity",
                        color = colors.text2,
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp
                    )
                }
                Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = colors.text2, modifier = Modifier.size(22.dp))
            }
        }

        // 3-. Playlist download (full edition)
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(colors.card)
                    .border(1.dp, colors.border, RoundedCornerShape(24.dp))
                    .bounceClick(0.985f) { onOpenPlaylist() }
                    .padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(Icons.Rounded.Download, contentDescription = null, tint = colors.text, modifier = Modifier.size(20.dp))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("Playlist download", color = colors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (YtDlpAudioFetcher.AVAILABLE) "Save a whole YouTube playlist as MP3 or M4A songs"
                        else "Needs the full edition of Snag",
                        color = colors.text2,
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp
                    )
                }
                Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = colors.text2, modifier = Modifier.size(22.dp))
            }
        }

        // 3a. API keys file
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(colors.card)
                    .border(1.dp, colors.border, RoundedCornerShape(24.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Key, contentDescription = null, tint = colors.text, modifier = Modifier.size(18.dp))
                    Text("API keys file", color = colors.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
                Text(
                    "Save your keys once, then load them after installing a new APK. No typing again.",
                    color = colors.text2,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp
                )

                Row(
                    modifier = Modifier
                        .bounceClick(0.98f) {
                            if (onExportKeys() == null) {
                                Toast.makeText(context, "Add a key first, then save it", Toast.LENGTH_SHORT).show()
                            } else {
                                keysExportLauncher.launch("snag-keys.json")
                            }
                        }
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.elev)
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, tint = colors.text, modifier = Modifier.size(18.dp))
                    Text("Save keys to a file", color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }

                Row(
                    modifier = Modifier
                        .bounceClick(0.98f) { keysImportLauncher.launch(arrayOf("*/*")) }
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.elev)
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Rounded.Upload, contentDescription = null, tint = colors.text, modifier = Modifier.size(18.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Load keys from a file", color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Fills the key boxes from snag-keys.json. Keys already here stay unless the file has a new one.",
                            color = colors.text2,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp
                        )
                    }
                }

                Text(
                    "The file holds your keys as plain text. Keep it to yourself.",
                    color = colors.text2,
                    fontSize = 11.5.sp
                )
            }
        }

        // 3b. Local Data & Backup
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(colors.card)
                    .border(1.dp, colors.border, RoundedCornerShape(24.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Local Vault Data", color = colors.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)

                Row(
                    modifier = Modifier
                        .bounceClick(0.98f) {
                            val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                            exportLauncher.launch("snag-backup-$day.json")
                        }
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.elev)
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, tint = colors.text, modifier = Modifier.size(18.dp))
                    Text("Export backup (JSON)", color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }

                Row(
                    modifier = Modifier
                        .bounceClick(0.98f) { importLauncher.launch(arrayOf("*/*")) }
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.elev)
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Rounded.Upload, contentDescription = null, tint = colors.text, modifier = Modifier.size(18.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Import backup (JSON)", color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Adds saves from a backup file. Saves already here are skipped.",
                            color = colors.text2,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .bounceClick(0.98f) {
                            onClearAll()
                            Toast.makeText(context, "Local vault cleared", Toast.LENGTH_SHORT).show()
                        }
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.rec.copy(alpha = 0.12f))
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = colors.rec, modifier = Modifier.size(18.dp))
                    Text("Clear All Local Saves", color = colors.rec, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }

                Spacer(modifier = Modifier.height(4.dp))
                Text("Snag · v1.0.21 ${if (YtDlpAudioFetcher.AVAILABLE) "full" else "lite"} (Local-First · Zero Login)", color = colors.text2, fontSize = 11.5.sp)
            }
        }
    }
}

@Composable
private fun AdvancedSettingsPage(
    settings: UserSettings,
    onSelectModel: (String) -> Unit,
    onSetCustomModel: (String) -> Unit,
    onToggleReelAudio: (Boolean) -> Unit,
    onUpdateYtDlp: suspend () -> Result<String>,
    onSelectAskLimit: (Int) -> Unit,
    savesWithoutSearchWords: Int,
    onImproveSearch: suspend ((Int, Int) -> Unit) -> SearchImprover.Outcome,
    aiLog: List<AiLogEntry>,
    usage: GeminiUsageState,
    onBack: () -> Unit
) {
    val colors = LocalVaultColors.current
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 120.dp + navBarBottom()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .statusBarsPadding()
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.bounceClick(0.88f) { onBack() }.size(44.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.ArrowBack, contentDescription = "Back", tint = colors.text, modifier = Modifier.size(22.dp))
                }
                Text(
                    text = "Advanced",
                    color = colors.text,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.5).sp,
                    modifier = Modifier.padding(start = 2.dp)
                )
            }
        }

        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(colors.card)
                    .border(1.dp, colors.border, RoundedCornerShape(24.dp))
                    .padding(vertical = 8.dp)
            ) {
                Text(
                    "Gemini",
                    color = colors.text,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 4.dp)
                )
                ChoiceRow(
                    title = "Model",
                    options = listOf(
                        Choice(GeminiModels.FAST, "3.5 Flash-Lite", "Fast and light on your free limit. Recommended."),
                        Choice(GeminiModels.SMART, "3.8 Flash", "Smarter answers, uses more of your free limit."),
                        Choice(GeminiModels.NEWEST, "Helium (newest)", "Google's newest free model. Try it if answers feel weak.")
                    ),
                    selected = settings.geminiModel,
                    onSelect = onSelectModel
                )
                CustomModelRow(current = settings.customModel, onSet = onSetCustomModel)
                SettingsDivider()
                ChoiceRow(
                    title = "AI search limit",
                    options = listOf(10, 20, 50).map { Choice(it, "$it questions a day") },
                    selected = settings.aiAskLimit,
                    onSelect = onSelectAskLimit,
                    hint = "Each AI question sends only a few matching saves and gets a short reply, so it uses very few free tokens. Normal search never uses any."
                )
            }
        }

        item { ImproveSearchCard(missing = savesWithoutSearchWords, onImprove = onImproveSearch) }
        item { ReelAudioCard(enabled = settings.reelAudio, onToggle = onToggleReelAudio, onUpdate = onUpdateYtDlp) }

        // What Snag used today (Google offers no "quota left" call, so this is counted here)
        item { UsageCard(usage = usage) }

        // Proof of what was actually sent to Gemini and what came back
        item { ActivityCard(aiLog = aiLog) }
    }
}

/** One button that gives older saves Hindi / Hinglish / English search words, a few saves per Gemini request. */
@Composable
private fun ImproveSearchCard(
    missing: Int,
    onImprove: suspend ((Int, Int) -> Unit) -> SearchImprover.Outcome
) {
    val colors = LocalVaultColors.current
    val scope = rememberCoroutineScope()
    var running by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<String?>(null) }
    val requests = (missing + SearchImprover.BATCH - 1) / SearchImprover.BATCH

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(colors.card)
            .border(1.dp, colors.border, RoundedCornerShape(24.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Search", color = colors.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Text(
            text = if (missing == 0) {
                "Every save already has Hindi, Hinglish and English search words. New saves get them automatically."
            } else {
                "$missing older saves have no Hindi or Hinglish search words, so a Hindi question can miss them. " +
                    "This adds the words, $requests Gemini request${if (requests == 1) "" else "s"} in all. Needs your key."
            },
            color = colors.text2,
            fontSize = 12.5.sp,
            lineHeight = 17.sp
        )
        if (missing > 0 || running) {
            Row(
                modifier = Modifier
                    .bounceClick(0.98f, enabled = !running) {
                        running = true
                        result = null
                        progress = "Starting..."
                        scope.launch {
                            val outcome = onImprove { done, total -> progress = "Working... $done of $total saves" }
                            result = outcome.message
                            running = false
                        }
                    }
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.elev)
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = colors.aiText, modifier = Modifier.size(18.dp))
                Text(
                    if (running) progress else "Improve search",
                    color = colors.text,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        result?.let { Text(it, color = colors.text2, fontSize = 12.5.sp, lineHeight = 17.sp) }
    }
}

@Composable
private fun ActivityCard(aiLog: List<AiLogEntry>) {
    val colors = LocalVaultColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(colors.card)
            .border(1.dp, colors.border, RoundedCornerShape(24.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Gemini activity", color = colors.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        if (aiLog.isEmpty()) {
            Text("No request sent yet. Tap Test Key or save a link.", color = colors.text2, fontSize = 12.5.sp)
        }
        val clock = remember { SimpleDateFormat("d MMM, HH:mm:ss", Locale.getDefault()) }
        aiLog.forEach { entry ->
            val ok = entry.code in 200..299
            val status = when {
                entry.code == -1 -> "Not sent"
                entry.code == 0 -> "No response"
                ok -> "${entry.code} OK"
                else -> "Error ${entry.code}"
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "$status · ${clock.format(Date(entry.time))} · ${entry.millis} ms",
                    color = if (ok) colors.mint else colors.rec,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text("${entry.model} · ${entry.note}", color = colors.text2, fontSize = 11.5.sp, lineHeight = 16.sp)
            }
        }
    }
}

private data class Choice<T>(val key: T, val label: String, val description: String? = null)

@Composable
private fun SettingsDivider() {
    val colors = LocalVaultColors.current
    Box(
        modifier = Modifier
            .padding(horizontal = 18.dp)
            .fillMaxWidth()
            .height(1.dp)
            .background(colors.border)
    )
}

/** A settings line: the name, the current value under it, and a list of choices in a dialog when tapped. */
@Composable
private fun <T> ChoiceRow(
    title: String,
    options: List<Choice<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    hint: String? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 14.dp)
) {
    val colors = LocalVaultColors.current
    var open by remember { mutableStateOf(false) }
    val current = options.firstOrNull { it.key == selected }?.label.orEmpty()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .bounceClick(0.985f) { open = true }
            .padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = colors.text, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
            Text(current, color = colors.text2, fontSize = 12.5.sp, maxLines = 1)
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = colors.text2,
            modifier = Modifier.size(22.dp)
        )
    }

    if (open) {
        Dialog(onDismissRequest = { open = false }) {
            val visible = remember { MutableTransitionState(false).apply { targetState = true } }
            AnimatedVisibility(
                visibleState = visible,
                enter = fadeIn(tween(Motion.Short)) + scaleIn(initialScale = 0.92f, animationSpec = tween(Motion.Short))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(28.dp))
                        .background(colors.card)
                        .border(1.dp, colors.border, RoundedCornerShape(28.dp))
                        .padding(top = 22.dp, bottom = 10.dp)
                ) {
                    Text(
                        title,
                        color = colors.text,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 24.dp)
                    )
                    if (hint != null) {
                        Text(
                            hint,
                            color = colors.text2,
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp,
                            modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 6.dp)
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    options.forEach { option ->
                        val isSelected = option.key == selected
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .bounceClick(0.985f) {
                                    onSelect(option.key)
                                    open = false
                                }
                                .padding(horizontal = 24.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = null,
                                colors = RadioButtonDefaults.colors(
                                    selectedColor = colors.pop,
                                    unselectedColor = colors.text2
                                )
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    option.label,
                                    color = colors.text,
                                    fontSize = 15.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                )
                                if (option.description != null) {
                                    Text(option.description, color = colors.text2, fontSize = 12.sp, lineHeight = 16.sp)
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Text(
                            "Cancel",
                            color = colors.aiText,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .bounceClick(0.94f) { open = false }
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                        )
                    }
                }
            }
        }
    }
}

/** An on/off setting: name, a line of explanation, and a switch at the end. */
@Composable
internal fun SwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val colors = LocalVaultColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .bounceClick(0.985f) { onCheckedChange(!checked) }
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = colors.text, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
            Text(description, color = colors.text2, fontSize = 12.5.sp, lineHeight = 17.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.onPop,
                checkedTrackColor = colors.pop,
                checkedBorderColor = colors.pop,
                uncheckedThumbColor = colors.text2,
                uncheckedTrackColor = colors.canvas,
                uncheckedBorderColor = colors.border
            )
        )
    }
}

private fun modelLabel(model: String): String = when (model) {
    GeminiModels.FAST -> "3.5 Flash-Lite"
    GeminiModels.SMART -> "3.8 Flash"
    GeminiModels.NEWEST -> "Helium"
    else -> model
}

private fun compactCount(n: Long): String = when {
    n >= 1_000_000 -> String.format(Locale.US, "%.2fM", n / 1_000_000.0)
    n >= 1_000 -> String.format(Locale.US, "%.1fK", n / 1_000.0)
    else -> n.toString()
}

@Composable
private fun UsageCard(usage: GeminiUsageState) {
    val colors = LocalVaultColors.current
    val context = LocalContext.current
    val now = System.currentTimeMillis()
    val resetLabel = GeminiClock.nextResetLabel(now)
    val searchBlocked = usage.searchBlockedUntil > now
    val models = usage.byModel.entries.sortedByDescending { it.value.requests }
    val clock = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val note = usage.lastLimit?.takeIf {
        when (it.kind) {
            LimitKind.PER_DAY -> GeminiClock.nextResetMillis(it.time) > now
            LimitKind.SEARCH -> false // already explained by the "Web search is off" notice
            else -> now - it.time < 10 * 60_000L
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(colors.card)
            .border(1.dp, colors.border, RoundedCornerShape(24.dp))
            .animateContentSize(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Gemini usage today", color = colors.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text("Daily limits reset $resetLabel", color = colors.text2, fontSize = 11.5.sp)
        }

        if (models.isEmpty()) {
            Text("No Gemini request sent yet today.", color = colors.text2, fontSize = 12.5.sp)
        }

        val asks = usage.asksToday()
        if (asks > 0) {
            Text(
                "AI search questions answered today: $asks",
                color = colors.text2,
                fontSize = 12.5.sp
            )
        }

        models.forEach { (model, u) ->
            val dailyLimit = usage.lastLimit
                ?.takeIf { it.model == model && it.kind == LimitKind.PER_DAY }
                ?.limit?.takeIf { it > 0 }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(modelLabel(model), color = colors.text, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    UsageStat("Requests", u.requests.toString(), Modifier.weight(1f))
                    UsageStat("Tokens in", compactCount(u.promptTokens), Modifier.weight(1f))
                    UsageStat("Tokens out", compactCount(u.outputTokens), Modifier.weight(1f))
                    UsageStat("Web search", u.searchRequests.toString(), Modifier.weight(1f))
                }
                if (dailyLimit != null) {
                    val used = (u.requests - u.limited).coerceAtLeast(0)
                    val fraction = (used.toFloat() / dailyLimit).coerceIn(0f, 1f)
                    UsageBar(fraction = fraction, color = if (fraction >= 0.9f) colors.rec else colors.mint)
                    Text(
                        "$used of $dailyLimit daily requests used (limit reported by Google)",
                        color = colors.text2,
                        fontSize = 11.5.sp
                    )
                }
                if (u.limited > 0) {
                    Text(
                        "Google refused ${u.limited} request${if (u.limited == 1) "" else "s"} today because a limit was reached.",
                        color = colors.rec,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp
                    )
                }
            }
        }

        if (searchBlocked) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.ai.copy(alpha = 0.12f))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text("Web search is off for now", color = colors.text, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "Google refused Search for this key's quota, so Snag researches without it and links show as unverified. " +
                        "Google lists Search for Gemini 3 models only on paid plans. Tap Test Key to check again.",
                    color = colors.text2,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp
                )
            }
        }

        if (note != null) {
            val text = when (note.kind) {
                LimitKind.PER_DAY -> "Daily limit reached at ${clock.format(Date(note.time))}. It resets at $resetLabel."
                LimitKind.PER_MINUTE -> "Per-minute limit reached at ${clock.format(Date(note.time))}. Try again in about " +
                    "${note.retryAfterSec ?: 60} seconds."
                else -> "A usage limit was reached at ${clock.format(Date(note.time))}. Try again in a while."
            }
            Text(text, color = colors.rec, fontSize = 12.sp, lineHeight = 17.sp)
        }

        Text(
            "Google does not tell apps how much free quota is left. These numbers are counted on this phone only, " +
                "so other apps using the same key are not included. For the exact figure, open Google's dashboard.",
            color = colors.text2,
            fontSize = 11.5.sp,
            lineHeight = 16.sp
        )
        Box(
            modifier = Modifier
                .bounceClick(0.96f) { openExternalUrl(context, "https://aistudio.google.com/rate-limit") }
                .clip(RoundedCornerShape(999.dp))
                .background(colors.elev)
                .border(1.dp, colors.border, RoundedCornerShape(999.dp))
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Text("Open Google usage dashboard", color = colors.text, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun UsageStat(label: String, value: String, modifier: Modifier = Modifier) {
    val colors = LocalVaultColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(colors.elev)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(value, color = colors.text, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(label, color = colors.text2, fontSize = 10.sp, maxLines = 1)
    }
}

@Composable
private fun UsageBar(fraction: Float, color: androidx.compose.ui.graphics.Color) {
    val colors = LocalVaultColors.current
    val shown by animateFloatAsState(
        targetValue = fraction,
        animationSpec = tween(Motion.Long, easing = Motion.Emphasized),
        label = "usageBar"
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(colors.elev)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(shown)
                .fillMaxHeight()
                .clip(RoundedCornerShape(999.dp))
                .background(color)
        )
    }
}
