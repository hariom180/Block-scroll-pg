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
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.secondmind.app.data.local.MAX_SAVE_IMAGES
import com.secondmind.app.data.repository.VaultRepository
import com.secondmind.app.ui.components.ImagePreviewDialog
import com.secondmind.app.ui.components.animatedColor
import com.secondmind.app.ui.components.bounceClick
import com.secondmind.app.ui.theme.LocalVaultColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.sin

@Composable
fun CompoundCaptureSheet(
    initialUrlOrText: String = "",
    initialImageUris: List<Uri> = emptyList(),
    isShareOverlay: Boolean = false,
    enableYoutubeAutoCountdown: Boolean = true,
    onDismiss: () -> Unit,
    onSave: (sourceUrl: String, rawSummary: String, userGuidance: String, images: List<Uri>) -> Unit
) {
    val context = LocalContext.current
    val colors = LocalVaultColors.current
    val scope = rememberCoroutineScope()

    val extractedInitialUrl = remember(initialUrlOrText) { VaultRepository.extractFirstUrl(initialUrlOrText) }
    val initialExtraText = remember(initialUrlOrText, extractedInitialUrl) {
        if (extractedInitialUrl.isBlank()) initialUrlOrText.trim()
        else initialUrlOrText.replace(extractedInitialUrl, "").trim()
    }

    var sourceUrl by remember { mutableStateOf(extractedInitialUrl) }
    // Long pasted text (a Meta AI summary, an article) lives in its own box instead of crowding the field.
    var pastedText by remember { mutableStateOf(initialExtraText) }
    var userGuidance by remember { mutableStateOf("") }
    val images = remember { mutableStateListOf<Uri>().apply { addAll(initialImageUris.take(MAX_SAVE_IMAGES)) } }
    var previewIndex by remember { mutableStateOf<Int?>(null) }
    var showTextDialog by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var isRecording by remember { mutableStateOf(false) }
    var voiceBase by remember { mutableStateOf("") }
    var clipboardHasImage by remember { mutableStateOf(false) }

    val platform = VaultRepository.detectPlatform(sourceUrl, pastedText, images.isNotEmpty())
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
                onSave(sourceUrl, pastedText, userGuidance, images.toList())
            }
        }
    }

    // Android only lets an app look at the clipboard while its window is in front, so check then.
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(windowFocused) {
        if (windowFocused) clipboardHasImage = clipboardHoldsImage(context)
    }

    val speechHelper = remember {
        SpeechGuideHelper(
            context = context,
            // Speech adds to whatever was typed before the mic was tapped.
            onPartialOrFinal = { spoken -> userGuidance = if (voiceBase.isBlank()) spoken else "$voiceBase $spoken" },
            onStateChanged = { listening -> isRecording = listening },
            onError = { msg -> Toast.makeText(context, msg, Toast.LENGTH_SHORT).show() }
        )
    }

    DisposableEffect(Unit) {
        onDispose { speechHelper.stopListening() }
    }

    val micPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            voiceBase = userGuidance.trim()
            speechHelper.startListening()
        } else {
            Toast.makeText(context, "Mic permission needed for voice", Toast.LENGTH_SHORT).show()
        }
    }

    val addImages: (List<Uri>) -> Unit = { uris ->
        if (uris.isNotEmpty()) {
            countdownPaused = true
            val room = MAX_SAVE_IMAGES - images.size
            uris.take(room.coerceAtLeast(0)).forEach { images.add(it) }
            if (uris.size > room) {
                Toast.makeText(context, "Up to $MAX_SAVE_IMAGES pictures can be added", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MAX_SAVE_IMAGES)) { uris ->
        addImages(uris)
    }

    val pasteClipboardImage: () -> Unit = {
        countdownPaused = true
        scope.launch {
            val uri = withContext(Dispatchers.IO) { copyClipboardImage(context) }
            if (uri != null) {
                addImages(listOf(uri))
                clipboardHasImage = false
            } else {
                Toast.makeText(context, "Could not read the copied picture", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val onMicTap: () -> Unit = {
        countdownPaused = true
        if (isRecording) {
            speechHelper.stopListening()
        } else {
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                voiceBase = userGuidance.trim()
                speechHelper.startListening()
            } else {
                micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    val onGuidanceChange: (String) -> Unit = { typed ->
        countdownPaused = true
        when (val outcome = classifyEdit(userGuidance, typed, haveLink = sourceUrl.isNotBlank())) {
            is PasteOutcome.Typed -> userGuidance = outcome.text
            is PasteOutcome.Link -> {
                sourceUrl = outcome.url
                userGuidance = outcome.remaining
            }
            is PasteOutcome.LongText -> {
                pastedText = if (pastedText.isBlank()) outcome.chunk else pastedText + "\n\n" + outcome.chunk
                userGuidance = outcome.remaining
            }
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
            // Pictures and text appearing grow the sheet smoothly.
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
            "SCREENSHOT" -> if (images.size > 1) "${images.size} screenshots" else "Screenshot"
            "META_AI" -> "Meta AI summary"
            else -> "Add a link, some text or screenshots"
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

        // Only shows when the clipboard really holds a picture (most screenshots are copied there).
        if (clipboardHasImage && images.size < MAX_SAVE_IMAGES) {
            Row(
                modifier = Modifier
                    .bounceClick(0.95f) { pasteClipboardImage() }
                    .clip(RoundedCornerShape(999.dp))
                    .background(colors.ai.copy(alpha = 0.14f))
                    .border(1.dp, colors.ai.copy(alpha = 0.4f), RoundedCornerShape(999.dp))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.ContentPaste, contentDescription = null, tint = colors.aiText, modifier = Modifier.size(16.dp))
                Text("Paste copied screenshot", color = colors.aiText, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        // The composer: attachments on top, the text, and a small "+" and mic underneath.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(colors.card)
                .border(
                    1.dp,
                    animatedColor(if (isRecording) colors.rec.copy(alpha = 0.7f) else colors.border),
                    RoundedCornerShape(24.dp)
                )
                .padding(start = 12.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (images.isNotEmpty() || pastedText.isNotBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    images.forEachIndexed { index, uri ->
                        PictureChip(
                            uri = uri,
                            onOpen = { previewIndex = index },
                            onRemove = {
                                countdownPaused = true
                                images.removeAt(index)
                            }
                        )
                    }
                    if (pastedText.isNotBlank()) {
                        PastedTextChip(
                            text = pastedText,
                            onOpen = { showTextDialog = true },
                            onRemove = {
                                countdownPaused = true
                                pastedText = ""
                            }
                        )
                    }
                }
            }

            if (isRecording) {
                LiveCoralWaveform(recColor = colors.rec)
            }

            BasicTextField(
                value = userGuidance,
                onValueChange = onGuidanceChange,
                minLines = 1,
                maxLines = 6,
                textStyle = TextStyle(color = colors.text, fontSize = 15.sp, lineHeight = 21.sp),
                cursorBrush = SolidColor(colors.pop),
                decorationBox = { inner ->
                    if (userGuidance.isBlank()) {
                        Text(
                            text = if (isRecording) "Listening…" else "Say or type what to find",
                            color = if (isRecording) colors.rec else colors.text2,
                            fontSize = 15.sp
                        )
                    }
                    inner()
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box {
                    Box(
                        modifier = Modifier
                            .bounceClick(0.88f) {
                                countdownPaused = true
                                if (images.size >= MAX_SAVE_IMAGES) {
                                    Toast.makeText(context, "Up to $MAX_SAVE_IMAGES pictures can be added", Toast.LENGTH_SHORT).show()
                                } else {
                                    menuOpen = true
                                }
                            }
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(colors.elev),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.Add,
                            contentDescription = "Add pictures",
                            tint = animatedColor(if (images.size >= MAX_SAVE_IMAGES) colors.text2 else colors.text),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                        modifier = Modifier.background(colors.card)
                    ) {
                        DropdownMenuItem(
                            text = { Text("Photos & screenshots", color = colors.text, fontSize = 14.sp) },
                            leadingIcon = { Icon(Icons.Rounded.Image, contentDescription = null, tint = colors.text2, modifier = Modifier.size(20.dp)) },
                            onClick = {
                                menuOpen = false
                                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            }
                        )
                        if (clipboardHasImage) {
                            DropdownMenuItem(
                                text = { Text("Paste copied screenshot", color = colors.text, fontSize = 14.sp) },
                                leadingIcon = { Icon(Icons.Rounded.ContentPaste, contentDescription = null, tint = colors.text2, modifier = Modifier.size(20.dp)) },
                                onClick = {
                                    menuOpen = false
                                    pasteClipboardImage()
                                }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                Box(
                    modifier = Modifier
                        .bounceClick(0.88f) { onMicTap() }
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(animatedColor(if (isRecording) colors.rec else colors.elev)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        if (isRecording) Icons.Rounded.Stop else Icons.Rounded.Mic,
                        contentDescription = if (isRecording) "Stop" else "Speak",
                        tint = animatedColor(if (isRecording) Color.White else colors.text),
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }

        // Primary Save to Vault Acid Lime CTA (with optional 3.5s radial countdown ring)
        Box(
            modifier = Modifier
                .bounceClick(0.97f) {
                    countdownPaused = true
                    speechHelper.stopListening()
                    if (sourceUrl.isBlank() && pastedText.isBlank() && userGuidance.isBlank() && images.isEmpty()) {
                        Toast.makeText(context, "Add a link, text, picture or voice note first", Toast.LENGTH_SHORT).show()
                    } else {
                        onSave(sourceUrl, pastedText, userGuidance, images.toList())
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
                "Auto-saves in ${"%.1f".format(secondsLeft)}s · tap anything to pause"
            } else {
                "Ready when you are · saves offline instantly"
            },
            color = colors.text2,
            fontSize = 11.5.sp,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
    }

    previewIndex?.let { start ->
        ImagePreviewDialog(models = images.toList(), startIndex = start, onDismiss = { previewIndex = null })
    }

    if (showTextDialog) {
        var draft by remember { mutableStateOf(pastedText) }
        Dialog(onDismissRequest = { showTextDialog = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(colors.sheet)
                    .border(1.dp, colors.border, RoundedCornerShape(24.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Pasted text", color = colors.text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 320.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.elev)
                        .padding(12.dp)
                ) {
                    BasicTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        textStyle = TextStyle(color = colors.text, fontSize = 14.sp, lineHeight = 20.sp),
                        cursorBrush = SolidColor(colors.pop),
                        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { showTextDialog = false }) {
                        Text("Cancel", color = colors.text2)
                    }
                    TextButton(onClick = {
                        pastedText = draft.trim()
                        showTextDialog = false
                    }) {
                        Text("Done", color = colors.pop, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

/** A small square picture in the attachment strip: tap to see it big, the corner cross removes it. */
@Composable
private fun PictureChip(uri: Uri, onOpen: () -> Unit, onRemove: () -> Unit) {
    val colors = LocalVaultColors.current
    Box(modifier = Modifier.size(82.dp)) {
        AsyncImage(
            model = uri,
            contentDescription = "Picture",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .bounceClick(0.95f) { onOpen() }
                .align(Alignment.BottomStart)
                .size(74.dp)
                .clip(RoundedCornerShape(14.dp))
                .border(1.dp, colors.border, RoundedCornerShape(14.dp))
        )
        RemoveBadge(onRemove = onRemove, modifier = Modifier.align(Alignment.TopEnd))
    }
}

/** Long pasted text as its own little card, like Claude shows it. */
@Composable
private fun PastedTextChip(text: String, onOpen: () -> Unit, onRemove: () -> Unit) {
    val colors = LocalVaultColors.current
    val words = remember(text) { text.trim().split(Regex("\\s+")).size }
    Box(modifier = Modifier.width(166.dp).height(82.dp)) {
        Column(
            modifier = Modifier
                .bounceClick(0.97f) { onOpen() }
                .align(Alignment.BottomStart)
                .width(158.dp)
                .height(74.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(colors.ai.copy(alpha = 0.14f))
                .border(1.dp, colors.ai.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = text.trim(),
                color = colors.text,
                fontSize = 11.5.sp,
                lineHeight = 15.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            Text("PASTED TEXT · $words words", color = colors.aiText, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        RemoveBadge(onRemove = onRemove, modifier = Modifier.align(Alignment.TopEnd))
    }
}

@Composable
private fun RemoveBadge(onRemove: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .bounceClick(0.8f) { onRemove() }
            .size(24.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.72f))
            .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(Icons.Rounded.Close, contentDescription = "Remove", tint = Color.White, modifier = Modifier.size(13.dp))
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

// ---- Clipboard -------------------------------------------------------------------------------------------

/** True when the clipboard holds a picture. Only the kind of content is checked here, never the content itself. */
private fun clipboardHoldsImage(context: Context): Boolean = runCatching {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val description = cm.primaryClipDescription
    cm.hasPrimaryClip() && description != null &&
        (0 until description.mimeTypeCount).any { description.getMimeType(it).startsWith("image/") }
}.getOrDefault(false)

/** Copies the clipboard picture into the app's cache right away, because Android may take the access back later. */
private fun copyClipboardImage(context: Context): Uri? = runCatching {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val source = cm.primaryClip?.getItemAt(0)?.uri ?: return@runCatching null
    val target = File(context.cacheDir, "clip-${System.currentTimeMillis()}.img")
    val stream = context.contentResolver.openInputStream(source) ?: return@runCatching null
    stream.use { input -> target.outputStream().use { output -> input.copyTo(output) } }
    Uri.fromFile(target)
}.getOrNull()

// ---- Pasting into the text field --------------------------------------------------------------------------

/** What an edit of the text field turned out to be. */
internal sealed interface PasteOutcome {
    /** Ordinary typing (or a short paste): keep it in the field. */
    data class Typed(val text: String) : PasteOutcome

    /** A link was pasted: it belongs in the link line. */
    data class Link(val url: String, val remaining: String) : PasteOutcome

    /** A long block of text was pasted: it becomes its own box. */
    data class LongText(val chunk: String, val remaining: String) : PasteOutcome
}

private const val PASTE_MIN_CHARS = 20
private const val LONG_PASTE_CHARS = 220

/**
 * Compares the field before and after an edit. Typing adds a character or two; a paste adds a lot at once.
 * A pasted link moves to the link line (when it is still empty) and a long paste becomes its own box.
 */
internal fun classifyEdit(old: String, new: String, haveLink: Boolean): PasteOutcome {
    if (new.length - old.length < PASTE_MIN_CHARS) return PasteOutcome.Typed(new)

    var start = 0
    while (start < old.length && old[start] == new[start]) start++
    var oldEnd = old.length
    var newEnd = new.length
    while (oldEnd > start && newEnd > start && old[oldEnd - 1] == new[newEnd - 1]) {
        oldEnd--
        newEnd--
    }
    // Something was replaced rather than inserted: leave it alone.
    if (oldEnd != start) return PasteOutcome.Typed(new)

    val chunk = new.substring(start, newEnd).trim()
    val remaining = new.removeRange(start, newEnd).trim()
    val url = VaultRepository.extractFirstUrl(chunk)
    val onlyALink = url.isNotBlank() && chunk.length - url.length <= 4

    return when {
        onlyALink && !haveLink -> PasteOutcome.Link(url, remaining)
        chunk.length >= LONG_PASTE_CHARS -> PasteOutcome.LongText(chunk, remaining)
        else -> PasteOutcome.Typed(new)
    }
}
