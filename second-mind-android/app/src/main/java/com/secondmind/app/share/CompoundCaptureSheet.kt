package com.secondmind.app.share

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import kotlin.math.sin
import kotlin.math.abs
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import com.secondmind.app.ui.components.bounceClick
import com.secondmind.app.ui.components.animatedColor
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.secondmind.app.data.repository.VaultRepository
import com.secondmind.app.ui.theme.LocalVaultColors
import kotlinx.coroutines.delay

@Composable
fun CompoundCaptureSheet(
    initialUrlOrText: String = "",
    initialImageUri: Uri? = null,
    isShareOverlay: Boolean = false,
    enableYoutubeAutoCountdown: Boolean = true,
    onDismiss: () -> Unit,
    onSave: (sourceUrl: String, rawSummary: String, userGuidance: String, screenshotUri: Uri?) -> Unit
) {
    val context = LocalContext.current
    val colors = LocalVaultColors.current

    val extractedInitialUrl = remember(initialUrlOrText) { VaultRepository.extractFirstUrl(initialUrlOrText) }
    val initialExtraText = remember(initialUrlOrText, extractedInitialUrl) {
        if (extractedInitialUrl.isBlank()) initialUrlOrText.trim()
        else initialUrlOrText.replace(extractedInitialUrl, "").trim()
    }

    var sourceUrl by remember { mutableStateOf(extractedInitialUrl) }
    var rawSummary by remember { mutableStateOf(initialExtraText) }
    var userGuidance by remember { mutableStateOf("") }
    var screenshotUri by remember { mutableStateOf(initialImageUri) }
    var showVoiceBox by remember { mutableStateOf(false) }
    var isRecording by remember { mutableStateOf(false) }

    val platform = VaultRepository.detectPlatform(sourceUrl, rawSummary, screenshotUri != null)
    val shouldCountdown = isShareOverlay && enableYoutubeAutoCountdown && platform == "YOUTUBE"
    var countdownPaused by remember { mutableStateOf(!shouldCountdown) }
    var secondsLeft by remember { mutableFloatStateOf(3.5f) }

    LaunchedEffect(shouldCountdown, countdownPaused) {
        if (shouldCountdown && !countdownPaused) {
            while (secondsLeft > 0f && !countdownPaused) {
                delay(100L)
                secondsLeft = (secondsLeft - 0.1f).coerceAtLeast(0f)
            }
            if (secondsLeft <= 0f && !countdownPaused) {
                onSave(sourceUrl, rawSummary, userGuidance, screenshotUri)
            }
        }
    }

    val speechHelper = remember {
        SpeechGuideHelper(
            context = context,
            onPartialOrFinal = { spoken -> userGuidance = spoken },
            onStateChanged = { listening -> isRecording = listening },
            onError = { msg -> Toast.makeText(context, msg, Toast.LENGTH_SHORT).show() }
        )
    }

    DisposableEffect(Unit) {
        onDispose { speechHelper.stopListening() }
    }

    val micPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            showVoiceBox = true
            speechHelper.startListening()
        } else {
            Toast.makeText(context, "Mic permission needed for voice guidance", Toast.LENGTH_SHORT).show()
        }
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            countdownPaused = true
            screenshotUri = uri
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
            .background(colors.sheet)
            .border(1.dp, colors.border, RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            // Attachments appearing (voice box, screenshot) grow the sheet smoothly.
            .animateContentSize(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow))
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Drag Handle
        Box(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .width(42.dp)
                .height(4.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(colors.text2.copy(alpha = 0.4f))
        )

        // Header: what this is, and a close button
        val platformLabel = when (platform) {
            "YOUTUBE" -> "From YouTube"
            "INSTAGRAM" -> "From Instagram"
            "SCREENSHOT" -> "Screenshot"
            "META_AI" -> "Meta AI summary"
            else -> "Add a link, some text or a screenshot"
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Save to Snag", color = colors.text, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Text(platformLabel, color = colors.text2, fontSize = 12.5.sp)
            }
            Box(
                modifier = Modifier
                    .bounceClick(0.88f) { onDismiss() }
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(colors.elev),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Close", tint = colors.text, modifier = Modifier.size(18.dp))
            }
        }

        // The link gets its own full-width line, so the whole address can be seen
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colors.elev)
                .border(1.dp, colors.border, RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(Icons.Rounded.Link, contentDescription = null, tint = colors.text2, modifier = Modifier.size(18.dp))
            BasicTextField(
                value = sourceUrl,
                onValueChange = {
                    countdownPaused = true
                    sourceUrl = it
                },
                singleLine = true,
                textStyle = TextStyle(color = colors.text, fontSize = 14.sp),
                cursorBrush = SolidColor(colors.pop),
                decorationBox = { inner ->
                    if (sourceUrl.isBlank()) {
                        Text("Paste a link", color = colors.text2, fontSize = 14.sp, maxLines = 1)
                    }
                    inner()
                },
                modifier = Modifier.weight(1f)
            )
        }

        // Dynamic Attachment 1: Screenshot Pill
        if (screenshotUri != null) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.card)
                    .border(1.dp, colors.border, RoundedCornerShape(16.dp))
                    .padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AsyncImage(
                    model = screenshotUri,
                    contentDescription = "Screenshot",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(44.dp).clip(RoundedCornerShape(10.dp))
                )
                Column(modifier = Modifier.weight(1f, fill = false)) {
                    Text("Screenshot", color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text("Vision ON", color = colors.mint, fontSize = 11.5.sp)
                }
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = "Remove",
                    tint = colors.text2,
                    modifier = Modifier.size(18.dp).clickable { screenshotUri = null }
                )
            }
        }

        // Dynamic Attachment 2: Meta AI Summary / Pasted Text Pill
        if (rawSummary.isNotBlank()) {
            val words = rawSummary.trim().split(Regex("\\s+")).size
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.ai.copy(alpha = 0.14f))
                    .border(1.dp, colors.ai.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Rounded.Description, contentDescription = null, tint = colors.aiText, modifier = Modifier.size(20.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Meta AI Summary / Text", color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text("$words words · ${rawSummary.take(65)}...", color = colors.aiText, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = "Remove",
                    tint = colors.text2,
                    modifier = Modifier.size(18.dp).clickable { rawSummary = "" }
                )
            }
        }

        // Dynamic Attachment 3: voice note that tells Gemini what to look for
        if (showVoiceBox || userGuidance.isNotBlank() || isRecording) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(colors.card)
                    .border(1.dp, animatedColor(if (isRecording) colors.rec.copy(alpha = 0.7f) else colors.border), RoundedCornerShape(20.dp))
                    .padding(start = 16.dp, end = 10.dp, top = 8.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.Mic,
                        contentDescription = null,
                        tint = animatedColor(if (isRecording) colors.rec else colors.text2),
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (isRecording) "Listening…" else "Voice note",
                        color = animatedColor(if (isRecording) colors.rec else colors.text2),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f).padding(start = 8.dp)
                    )
                    Box(
                        modifier = Modifier
                            .bounceClick(0.88f) {
                                speechHelper.stopListening()
                                userGuidance = ""
                                showVoiceBox = false
                            }
                            .size(36.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Remove voice note", tint = colors.text2, modifier = Modifier.size(17.dp))
                    }
                }

                if (isRecording) {
                    LiveCoralWaveform(recColor = colors.rec)
                }

                BasicTextField(
                    value = userGuidance,
                    onValueChange = { userGuidance = it },
                    textStyle = TextStyle(color = colors.text, fontSize = 14.sp, lineHeight = 20.sp),
                    cursorBrush = SolidColor(colors.pop),
                    decorationBox = { inner ->
                        if (userGuidance.isBlank()) {
                            Text("Say or type what to find", color = colors.text2, fontSize = 14.sp)
                        }
                        inner()
                    },
                    modifier = Modifier.fillMaxWidth().padding(end = 6.dp)
                )
            }
        }

        // 3 One-Tap Enrichment Chips
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            EnrichmentChip(
                icon = if (isRecording) Icons.Rounded.Stop else Icons.Rounded.Mic,
                label = if (isRecording) "Stop" else "Guide AI",
                active = isRecording || showVoiceBox,
                activeColor = if (isRecording) colors.rec else colors.ai,
                onClick = {
                    countdownPaused = true
                    if (isRecording) {
                        speechHelper.stopListening()
                    } else {
                        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                        if (granted) {
                            showVoiceBox = true
                            speechHelper.startListening()
                        } else {
                            micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }
                },
                modifier = Modifier.weight(1f)
            )
            EnrichmentChip(
                icon = Icons.Rounded.ContentPaste,
                label = "Paste Summary",
                active = rawSummary.isNotBlank(),
                activeColor = colors.ai,
                onClick = {
                    countdownPaused = true
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    val clip = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty().trim()
                    if (clip.isNotBlank()) {
                        rawSummary = clip
                        Toast.makeText(context, "Pasted from clipboard", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
                    }
                },
                modifier = Modifier.weight(1f)
            )
            EnrichmentChip(
                icon = Icons.Rounded.Image,
                label = "Screenshot",
                active = screenshotUri != null,
                activeColor = colors.ai,
                onClick = {
                    countdownPaused = true
                    photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                modifier = Modifier.weight(1f)
            )
        }

        // Primary Save to Vault Acid Lime CTA (with optional 3.5s radial countdown ring)
        Box(
            modifier = Modifier
                .bounceClick(0.97f) {
                    countdownPaused = true
                    speechHelper.stopListening()
                    if (sourceUrl.isBlank() && rawSummary.isBlank() && userGuidance.isBlank() && screenshotUri == null) {
                        Toast.makeText(context, "Add a link, summary, screenshot, or voice note first", Toast.LENGTH_SHORT).show()
                    } else {
                        onSave(sourceUrl, rawSummary, userGuidance, screenshotUri)
                    }
                }
                .fillMaxWidth()
                .height(54.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(colors.pop)
                .padding(horizontal = 18.dp),
            contentAlignment = Alignment.Center
        ) {
            if (shouldCountdown && !countdownPaused) {
                Box(modifier = Modifier.align(Alignment.CenterStart), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        progress = { secondsLeft / 3.5f },
                        color = colors.onPop,
                        trackColor = colors.onPop.copy(alpha = 0.2f),
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(30.dp)
                    )
                    Text(
                        text = "${secondsLeft.toInt().coerceAtLeast(1)}",
                        color = colors.onPop,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Text("Save to Vault", color = colors.onPop, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
        }

        Text(
            text = if (shouldCountdown && !countdownPaused) {
                "Auto-saves in ${"%.1f".format(secondsLeft)}s · tap any chip to pause"
            } else {
                "Ready when you are · saves offline instantly"
            },
            color = colors.text2,
            fontSize = 11.5.sp,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
    }
}

@Composable
private fun EnrichmentChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    activeColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalVaultColors.current
    Column(
        modifier = modifier
            .bounceClick(0.94f) { onClick() }
            .clip(RoundedCornerShape(16.dp))
            .background(animatedColor(if (active) activeColor.copy(alpha = 0.16f) else colors.card))
            .border(1.dp, animatedColor(if (active) activeColor.copy(alpha = 0.7f) else colors.border), RoundedCornerShape(16.dp))
            .padding(vertical = 12.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(icon, contentDescription = label, tint = animatedColor(if (active) activeColor else colors.text), modifier = Modifier.size(19.dp))
        Text(label, color = animatedColor(if (active) activeColor else colors.text), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun LiveCoralWaveform(recColor: Color) {
    val infinite = rememberInfiniteTransition(label = "wave")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2 * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing)),
        label = "wavePhase"
    )
    // Evenly spaced bars that rise and fall in a travelling wave, centred in the box.
    Row(
        modifier = Modifier.fillMaxWidth().height(30.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        repeat(26) { idx ->
            Box(
                modifier = Modifier
                    .padding(horizontal = 2.dp)
                    .width(3.dp)
                    .height(30.dp)
                    .graphicsLayer { scaleY = 0.16f + 0.84f * abs(sin(phase + idx * 0.5f)) }
                    .clip(RoundedCornerShape(999.dp))
                    .background(recColor.copy(alpha = 0.9f))
            )
        }
    }
}
