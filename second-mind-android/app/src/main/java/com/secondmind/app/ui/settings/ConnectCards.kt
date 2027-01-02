package com.secondmind.app.ui.settings

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.NorthEast
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.secondmind.app.data.local.UserSettings
import com.secondmind.app.data.media.YtDlpAudioFetcher
import com.secondmind.app.ui.components.bounceClick
import com.secondmind.app.ui.components.openExternalUrl
import com.secondmind.app.ui.theme.LocalVaultColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where each free key comes from. Shown as a tappable link under each key box. */
object KeyLinks {
    const val GEMINI = "https://aistudio.google.com/apikey"
    const val TAVILY = "https://app.tavily.com"
    const val CLOUDFLARE = "https://dash.cloudflare.com/?to=/:account/ai/workers-ai"
    const val GEMINI_MODELS = "https://ai.google.dev/gemini-api/docs/models"
}

@Composable
private fun CardShell(content: @Composable () -> Unit) {
    val colors = LocalVaultColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(colors.card)
            .border(1.dp, colors.border, RoundedCornerShape(24.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) { content() }
}

@Composable
private fun CardHeader(icon: ImageVector, title: String, subtitle: String, linked: Boolean) {
    val colors = LocalVaultColors.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(colors.ai.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = colors.aiText, modifier = Modifier.size(22.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = colors.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = colors.text2, fontSize = 12.5.sp, lineHeight = 17.sp)
        }
        if (linked) {
            Icon(Icons.Rounded.CheckCircle, contentDescription = "Linked", tint = colors.mint, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun KeyField(value: String, onChange: (String) -> Unit, placeholder: String, secret: Boolean) {
    val colors = LocalVaultColors.current
    var show by remember { mutableStateOf(!secret) }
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
            value = value,
            onValueChange = onChange,
            singleLine = true,
            visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
            textStyle = TextStyle(color = colors.text, fontSize = 13.5.sp),
            cursorBrush = SolidColor(colors.pop),
            decorationBox = { inner ->
                if (value.isBlank()) Text(placeholder, color = colors.text2, fontSize = 13.5.sp)
                inner()
            },
            modifier = Modifier.weight(1f)
        )
        if (secret) {
            Text(
                text = if (show) "Hide" else "Show",
                color = colors.aiText,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.bounceClick(0.9f) { show = !show }
            )
        }
    }
}

@Composable
private fun SaveTestButtons(testing: Boolean, onSave: () -> Unit, onTest: () -> Unit) {
    val colors = LocalVaultColors.current
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .bounceClick(0.95f) { onSave() }
                .weight(1f)
                .clip(RoundedCornerShape(999.dp))
                .background(colors.pop)
                .padding(vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Text("Save", color = colors.onPop, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
        }
        Box(
            modifier = Modifier
                .bounceClick(0.95f, enabled = !testing) { onTest() }
                .weight(1f)
                .clip(RoundedCornerShape(999.dp))
                .background(colors.elev)
                .border(1.dp, colors.border, RoundedCornerShape(999.dp))
                .padding(vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(if (testing) "Testing..." else "Test", color = colors.text, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
internal fun KeyLinkRow(label: String, url: String) {
    val colors = LocalVaultColors.current
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .bounceClick(0.98f) { openExternalUrl(context, url) }
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.ai.copy(alpha = 0.12f))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = colors.aiText, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        Icon(Icons.Rounded.NorthEast, contentDescription = null, tint = colors.aiText, modifier = Modifier.size(15.dp))
    }
}

@Composable
private fun StatusText(status: String?) {
    val colors = LocalVaultColors.current
    if (status != null) {
        Text(
            text = status,
            color = if (status.startsWith("✓")) colors.mint else colors.rec,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            lineHeight = 16.sp
        )
    }
}

@Composable
private fun PrivacyLine(text: String) {
    val colors = LocalVaultColors.current
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Icons.Rounded.Shield, contentDescription = null, tint = colors.mint, modifier = Modifier.size(16.dp))
        Text(text, color = colors.text2, fontSize = 12.sp, lineHeight = 16.sp)
    }
}

@Composable
private fun ToggleLine(title: String, description: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val colors = LocalVaultColors.current
    Row(
        modifier = Modifier
            .bounceClick(0.985f) { onCheckedChange(!checked) }
            .fillMaxWidth(),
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

/** Optional key for real web search: the real website, Play Store or Spotify page for every saved name. */
@Composable
fun TavilyCard(
    settings: UserSettings,
    onSave: (String) -> Unit,
    onTest: suspend (String) -> Result<String>
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var key by remember(settings.tavilyApiKey) { mutableStateOf(settings.tavilyApiKey) }
    var status by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }

    CardShell {
        CardHeader(
            icon = Icons.Rounded.Language,
            title = "Real links (Tavily)",
            subtitle = "Optional. Finds the real website, Play Store or Spotify page for each save.",
            linked = settings.tavilyApiKey.isNotBlank()
        )
        KeyField(key, { key = it }, "Paste key (tvly-…)", secret = true)
        SaveTestButtons(
            testing = testing,
            onSave = {
                onSave(key)
                Toast.makeText(context, "Tavily key saved on this phone", Toast.LENGTH_SHORT).show()
            },
            onTest = {
                if (key.isBlank()) {
                    Toast.makeText(context, "Paste a Tavily key first", Toast.LENGTH_SHORT).show()
                } else {
                    onSave(key)
                    testing = true
                    status = "Testing..."
                    scope.launch {
                        val res = withContext(Dispatchers.IO) { onTest(key.trim()) }
                        testing = false
                        status = res.fold({ "✓ $it" }, { "✗ ${it.message ?: "Failed"}" })
                    }
                }
            }
        )
        StatusText(status)
        KeyLinkRow("Get a free Tavily key (1,000 searches a month, no card)", KeyLinks.TAVILY)
        PrivacyLine("Only the names (like “VN Video Editor”) are sent to Tavily, never your notes or pictures. Without a key, links open as plain searches.")
    }
}

/** Optional second AI (Gemma 4 on Cloudflare) for questions about saves, when Gemini's free limit is used up. */
@Composable
fun BackupAiCard(
    settings: UserSettings,
    onSave: (String, String) -> Unit,
    onTest: suspend (String, String) -> Result<String>,
    onToggleFirst: (Boolean) -> Unit
) {
    val colors = LocalVaultColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var accountId by remember(settings.backupAccountId) { mutableStateOf(settings.backupAccountId) }
    var token by remember(settings.backupApiToken) { mutableStateOf(settings.backupApiToken) }
    var status by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }
    val linked = settings.backupAccountId.isNotBlank() && settings.backupApiToken.isNotBlank()

    CardShell {
        CardHeader(
            icon = Icons.Rounded.Cloud,
            title = "Backup AI (Cloudflare)",
            subtitle = "Optional. Answers your AI questions when Gemini's free limit is used up.",
            linked = linked
        )
        KeyField(accountId, { accountId = it }, "Account ID", secret = false)
        KeyField(token, { token = it }, "API token", secret = true)
        SaveTestButtons(
            testing = testing,
            onSave = {
                onSave(accountId, token)
                Toast.makeText(context, "Backup AI saved on this phone", Toast.LENGTH_SHORT).show()
            },
            onTest = {
                if (accountId.isBlank() || token.isBlank()) {
                    Toast.makeText(context, "Paste the Account ID and the token first", Toast.LENGTH_SHORT).show()
                } else {
                    onSave(accountId, token)
                    testing = true
                    status = "Testing..."
                    scope.launch {
                        val res = withContext(Dispatchers.IO) { onTest(accountId.trim(), token.trim()) }
                        testing = false
                        status = res.fold({ "✓ $it" }, { "✗ ${it.message ?: "Failed"}" })
                    }
                }
            }
        )
        StatusText(status)
        KeyLinkRow("Get free Account ID and token on Cloudflare", KeyLinks.CLOUDFLARE)
        Text(
            "On that page tap “Use REST API”, then “Create a Workers AI API Token”. The Account ID is shown on the same page.",
            color = colors.text2,
            fontSize = 12.sp,
            lineHeight = 16.sp
        )
        ToggleLine(
            title = "Ask the backup AI first",
            description = "Saves your Gemini free limit for videos and pictures. Only questions about your saves go to the backup.",
            checked = settings.backupFirst,
            onCheckedChange = onToggleFirst
        )
        PrivacyLine("Free, no card, and Cloudflare does not train on your data. Videos and pictures always stay with Gemini.")
    }
}

/** For when Google adds a model and the list in the app has not caught up. */
@Composable
fun CustomModelRow(current: String, onSet: (String) -> Unit) {
    val colors = LocalVaultColors.current
    val context = LocalContext.current
    var text by remember(current) { mutableStateOf(current) }
    Column(
        modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Other model name", color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        KeyField(text, { text = it }, "e.g. gemini-helium", secret = false)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .bounceClick(0.95f) {
                        val name = text.trim()
                        if (name.isNotEmpty() && !com.secondmind.app.data.remote.GeminiModels.isValidName(name)) {
                            Toast.makeText(context, "That does not look like a model name", Toast.LENGTH_SHORT).show()
                        } else {
                            onSet(name)
                            Toast.makeText(
                                context,
                                if (name.isEmpty()) "Back to the model chosen above" else "Using $name",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                    .weight(1f)
                    .clip(RoundedCornerShape(999.dp))
                    .background(colors.elev)
                    .border(1.dp, colors.border, RoundedCornerShape(999.dp))
                    .padding(vertical = 11.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(if (text.isBlank()) "Use the list" else "Use this name", color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Text(
            "A wrong name makes every AI call fail until you clear this box. Names are listed by Google.",
            color = colors.text2,
            fontSize = 12.sp,
            lineHeight = 16.sp
        )
        KeyLinkRow("See Google's model list", KeyLinks.GEMINI_MODELS)
    }
}

/** Reels: Snag gets only the sound on the phone (yt-dlp) and Gemini listens, so a link alone is enough. */
@Composable
fun ReelAudioCard(
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    keepSound: Boolean,
    onToggleKeep: (Boolean) -> Unit,
    onUpdate: suspend () -> Result<String>
) {
    val colors = LocalVaultColors.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<String?>(null) }
    var updating by remember { mutableStateOf(false) }

    if (!YtDlpAudioFetcher.AVAILABLE) {
        CardShell {
            CardHeader(
                icon = Icons.Rounded.Headphones,
                title = "Reel sound (yt-dlp)",
                subtitle = "Not in this small edition of Snag.",
                linked = false
            )
            Text(
                "This edition is small on purpose (no Python inside). Install the full edition of Snag if you want it to listen to Instagram, Facebook and X reels from a link alone. It installs over this one and keeps your saves.",
                color = colors.text2,
                fontSize = 12.5.sp,
                lineHeight = 17.sp
            )
        }
        return
    }

    CardShell {
        CardHeader(
            icon = Icons.Rounded.Headphones,
            title = "Reel sound (yt-dlp)",
            subtitle = "A reel link alone is enough: Gemini listens to what it says.",
            linked = enabled
        )
        ToggleLine(
            title = "Listen to reels",
            description = "For Instagram, Facebook and X links, Snag gets only the sound (about 1 MB a minute) on your phone. Unless you keep it (below), it is deleted right after. Videos over 5 minutes are skipped. YouTube links do not need this.",
            checked = enabled,
            onCheckedChange = onToggle
        )
        ToggleLine(
            title = "Keep the sound",
            description = "Also save the sound of each reel in your phone's Music folder (Music/Snag/Reels), named after the save, so you can play it in any music app. Only reels saved from now on.",
            checked = keepSound,
            onCheckedChange = onToggleKeep
        )
        Box(
            modifier = Modifier
                .bounceClick(0.95f, enabled = !updating) {
                    updating = true
                    status = "Updating..."
                    scope.launch {
                        val res = withContext(Dispatchers.IO) { onUpdate() }
                        updating = false
                        status = res.fold({ "✓ $it" }, { "✗ ${it.message ?: "Failed"}" })
                    }
                }
                .fillMaxWidth()
                .clip(RoundedCornerShape(999.dp))
                .background(colors.elev)
                .border(1.dp, colors.border, RoundedCornerShape(999.dp))
                .padding(vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                if (updating) "Updating..." else "Update yt-dlp",
                color = colors.text,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        StatusText(status)
        Text(
            "Instagram changes often. If reels stop being heard, tap Update. Some posts ask for a login and cannot be heard; then Snag asks for a screenshot or a voice note instead.",
            color = colors.text2,
            fontSize = 12.sp,
            lineHeight = 16.sp
        )
        PrivacyLine("The sound goes to Gemini like any other save. Free Gemini content may be used by Google to improve its products.")
    }
}
