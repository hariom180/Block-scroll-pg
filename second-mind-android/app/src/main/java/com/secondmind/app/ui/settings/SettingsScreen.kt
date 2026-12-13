package com.secondmind.app.ui.settings

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import com.secondmind.app.data.local.UserSettings
import com.secondmind.app.ui.components.openExternalUrl
import com.secondmind.app.ui.theme.LocalVaultColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(
    settings: UserSettings,
    onSaveApiKey: (String) -> Unit,
    onTestApiKey: suspend (String, String) -> Result<String>,
    onSelectModel: (String) -> Unit,
    onSelectTheme: (ThemePreference) -> Unit,
    onSelectLayout: (LayoutPreference) -> Unit,
    onToggleAutoSave: (Boolean) -> Unit,
    onExportJson: suspend () -> String,
    onClearAll: () -> Unit,
    aiLog: List<AiLogEntry>
) {
    val colors = LocalVaultColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var keyInput by remember(settings.geminiApiKey) { mutableStateOf(settings.geminiApiKey) }
    var showKey by remember { mutableStateOf(false) }
    var testStatus by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 120.dp + navBarBottom()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .statusBarsPadding()
    ) {
        item {
            Text(
                text = "Settings",
                color = colors.text,
                fontSize = 26.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.5).sp
            )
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
                        modifier = Modifier.clickable { showKey = !showKey }
                    )
                }

                // Model Selector Pills
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Gemini Model", color = colors.text2, fontSize = 12.sp)
                    SegmentedRow(
                        options = listOf(GeminiModels.FAST to "3.5 Flash-Lite", GeminiModels.SMART to "3.8 Flash"),
                        selectedKey = settings.geminiModel,
                        onSelect = onSelectModel
                    )
                }

                // Save + Test Buttons
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(999.dp))
                            .background(colors.pop)
                            .clickable {
                                onSaveApiKey(keyInput)
                                Toast.makeText(context, "Gemini API key saved locally", Toast.LENGTH_SHORT).show()
                            }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Save Key", color = colors.onPop, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(999.dp))
                            .background(colors.elev)
                            .border(1.dp, colors.border, RoundedCornerShape(999.dp))
                            .clickable {
                                if (keyInput.isBlank()) {
                                    Toast.makeText(context, "Paste a Gemini API key first", Toast.LENGTH_SHORT).show()
                                    return@clickable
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
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(if (testing) "Testing..." else "Test Key", color = colors.text, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                if (testStatus != null) {
                    Text(
                        text = testStatus!!,
                        color = if (testStatus!!.startsWith("✓")) colors.mint else colors.rec,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.ai.copy(alpha = 0.12f))
                        .clickable { openExternalUrl(context, "https://aistudio.google.com/apikey") }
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

        // Proof of what was actually sent to Gemini and what came back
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

        // 2. Preferences Card (Exact match of 10-settings/dark.png)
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
                Text("Preferences", color = colors.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Theme", color = colors.text2, fontSize = 12.5.sp)
                    SegmentedRow(
                        options = listOf(
                            ThemePreference.OLED_DARK to "OLED Dark",
                            ThemePreference.CHALK_LIGHT to "Editorial Light",
                            ThemePreference.SYSTEM to "System"
                        ),
                        selectedKey = settings.theme,
                        onSelect = onSelectTheme
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Default vault layout", color = colors.text2, fontSize = 12.5.sp)
                    SegmentedRow(
                        options = listOf(
                            LayoutPreference.RICH_LIST to "Rich List",
                            LayoutPreference.GRID_2COL to "2-Col Grid"
                        ),
                        selectedKey = settings.defaultLayout,
                        onSelect = onSelectLayout
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("YouTube auto-save countdown", color = colors.text2, fontSize = 12.5.sp)
                    SegmentedRow(
                        options = listOf(true to "3.5s", false to "Manual"),
                        selectedKey = settings.autoSaveCountdown,
                        onSelect = onToggleAutoSave
                    )
                }
            }
        }

        // 3. Local Data & Backup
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
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.elev)
                        .clickable {
                            scope.launch {
                                val json = onExportJson()
                                context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                                    type = "application/json"
                                    putExtra(Intent.EXTRA_TEXT, json)
                                    putExtra(Intent.EXTRA_SUBJECT, "Snag Vault Backup")
                                }, "Export Vault JSON"))
                            }
                        }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, tint = colors.text, modifier = Modifier.size(18.dp))
                    Text("Export Vault (JSON)", color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.rec.copy(alpha = 0.12f))
                        .clickable {
                            onClearAll()
                            Toast.makeText(context, "Local vault cleared", Toast.LENGTH_SHORT).show()
                        }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = colors.rec, modifier = Modifier.size(18.dp))
                    Text("Clear All Local Saves", color = colors.rec, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }

                Spacer(modifier = Modifier.height(4.dp))
                Text("Snag · v1.0.1 (Local-First · Zero Login)", color = colors.text2, fontSize = 11.5.sp)
            }
        }
    }
}

@Composable
private fun <T> SegmentedRow(
    options: List<Pair<T, String>>,
    selectedKey: T,
    onSelect: (T) -> Unit
) {
    val colors = LocalVaultColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(999.dp))
            .background(colors.canvas)
            .border(1.dp, colors.border, RoundedCornerShape(999.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        options.forEach { (key, label) ->
            val selected = key == selectedKey
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (selected) colors.pop else colors.canvas)
                    .clickable { onSelect(key) }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    color = if (selected) colors.onPop else colors.text2,
                    fontSize = 12.5.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}
