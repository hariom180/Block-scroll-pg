package com.secondmind.app.ui.detail

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NorthEast
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.secondmind.app.ui.components.navBarBottom
import com.secondmind.app.data.local.ItemStatus
import com.secondmind.app.data.local.MAX_SAVE_IMAGES
import com.secondmind.app.data.local.existingImageFiles
import com.secondmind.app.ui.components.ImageGalleryRow
import com.secondmind.app.ui.components.ImagePreviewDialog
import coil.compose.AsyncImage
import com.secondmind.app.data.art.ArtEntry
import com.secondmind.app.data.art.LinkArt
import com.secondmind.app.ui.components.ArtTile
import com.secondmind.app.data.local.VaultItemWithLinks
import com.secondmind.app.data.movies.MovieInfo
import com.secondmind.app.data.movies.MovieNames
import com.secondmind.app.data.remote.SearchLinks
import com.secondmind.app.data.search.LinkTypes
import com.secondmind.app.ui.components.CategoryPillBadge
import com.secondmind.app.ui.components.openExternalUrl
import com.secondmind.app.ui.theme.LocalVaultColors
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CardDetailScreen(
    wrapper: VaultItemWithLinks,
    onBack: () -> Unit,
    onTogglePin: () -> Unit,
    onDelete: () -> Unit,
    movieInfo: Map<String, MovieInfo> = emptyMap(),
    artCache: Map<String, ArtEntry> = emptyMap(),
    onReResearch: (newGuidance: String, newSummary: String, newImages: List<Uri>) -> Unit,
    onRetry: () -> Unit
) {
    val colors = LocalVaultColors.current
    val context = LocalContext.current
    val item = wrapper.item

    var showEnrichDialog by remember { mutableStateOf(false) }
    var editGuidance by remember(item.userGuidance) { mutableStateOf(item.userGuidance) }
    var editSummary by remember(item.rawSummaryText) { mutableStateOf(item.rawSummaryText) }
    var newImageUris by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var previewIndex by remember { mutableStateOf<Int?>(null) }
    val galleryFiles = remember(item.localScreenshotPath) { item.existingImageFiles }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MAX_SAVE_IMAGES)) { uris ->
        if (uris.isNotEmpty()) newImageUris = uris.take(MAX_SAVE_IMAGES)
    }

    Box(modifier = Modifier.fillMaxSize().background(colors.canvas).statusBarsPadding()) {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 104.dp + navBarBottom()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            // Top Bar
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    CircleIconBtn(Icons.Rounded.ArrowBack, "Back", onBack)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircleIconBtn(
                            Icons.Rounded.PushPin,
                            "Pin",
                            onTogglePin,
                            tint = if (item.isPinned) colors.pop else colors.text
                        )
                        CircleIconBtn(Icons.Rounded.Share, "Share", {
                            val shareBody = buildString {
                                appendLine(item.title)
                                if (item.summary.isNotBlank()) appendLine(item.summary)
                                if (item.primaryUrl.isNotBlank()) appendLine(item.primaryUrl)
                            }
                            context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, shareBody)
                            }, "Share Card"))
                        })
                        CircleIconBtn(Icons.Rounded.Delete, "Delete", onDelete, tint = colors.rec)
                    }
                }
            }

            // Hero Resource Card
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(colors.card)
                        .border(1.dp, colors.border, RoundedCornerShape(24.dp))
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CategoryPillBadge(category = item.category)
                        Text(item.sourcePlatform, color = colors.text2, fontSize = 12.sp)
                    }

                    Text(
                        text = item.title,
                        color = colors.text,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold,
                        lineHeight = 28.sp,
                        letterSpacing = (-0.4).sp
                    )

                    if (wrapper.links.isNotEmpty() || item.primaryUrl.isNotBlank()) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(colors.elev)
                                .border(1.dp, colors.border, RoundedCornerShape(999.dp))
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Rounded.Link, contentDescription = null, tint = colors.text2, modifier = Modifier.size(14.dp))
                            val domainLabel = if (wrapper.links.size > 1) "${wrapper.links.size} direct links inside"
                                else item.primaryUrl.removePrefix("https://").removePrefix("http://").substringBefore("/")
                            Text(domainLabel, color = colors.text2, fontSize = 12.sp)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .bounceClick(0.97f) {
                                    openExternalUrl(context, item.primaryUrl.ifBlank { item.sourceUrl })
                                }
                                .weight(1f)
                                .height(50.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(colors.pop),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = if (wrapper.links.size > 1) "Open Primary Link" else item.primaryCtaLabel,
                                    color = colors.onPop,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Icon(Icons.Rounded.NorthEast, contentDescription = null, tint = colors.onPop, modifier = Modifier.size(16.dp))
                            }
                        }

                        Box(
                            modifier = Modifier
                                .bounceClick(0.88f) {
                                    val urlToCopy = item.primaryUrl.ifBlank { item.sourceUrl }
                                    if (urlToCopy.isNotBlank()) {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cm.setPrimaryClip(ClipData.newPlainText("Link", urlToCopy))
                                        Toast.makeText(context, "Link copied", Toast.LENGTH_SHORT).show()
                                    }
                                }
                                .size(50.dp)
                                .clip(CircleShape)
                                .background(colors.elev)
                                .border(1.dp, colors.border, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy", tint = colors.text, modifier = Modifier.size(19.dp))
                        }
                    }
                }
            }

            // Multi-Resource / Direct Links List
            if (wrapper.links.isNotEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(24.dp))
                            .background(colors.card)
                            .border(1.dp, colors.border, RoundedCornerShape(24.dp))
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text(
                            text = "${wrapper.links.size} ${if (wrapper.links.size == 1) "direct link" else "tools & links"} resolved",
                            color = colors.text,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        wrapper.links.sortedBy { it.sortOrder }.forEachIndexed { idx, link ->
                            // A film shows its own poster, with a trailer and a reviews shortcut.
                            val film = if (LinkTypes.of(link, item.category) == "MOVIE") MovieNames.parse(link.label, link.description) else null
                            val linkType = LinkTypes.of(link, item.category)
                            val picture = LinkArt.imageFor(link, item.category, movieInfo, artCache)
                            val hasTile = picture.isNotBlank() || linkType == "MOVIE" || linkType == "SONG" || linkType == "ANDROID_APP"
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                if (hasTile) {
                                    ArtTile(
                                        url = picture,
                                        label = link.label,
                                        modifier = Modifier.size(
                                            width = if (linkType == "MOVIE") 44.dp else 54.dp,
                                            height = if (linkType == "MOVIE") 64.dp else 54.dp
                                        ),
                                        corner = 10.dp
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(colors.elev),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text("${idx + 1}", color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(link.label, color = colors.text, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                                    if (link.description.isNotBlank()) {
                                        Text(link.description, color = colors.text2, fontSize = 12.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                    Text(
                                        text = link.url.removePrefix("https://").removePrefix("http://").take(38),
                                        color = if (link.isVerified) colors.mint else colors.aiText,
                                        fontSize = 11.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (film != null) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                                            MiniChip("Trailer") { openExternalUrl(context, SearchLinks.trailer(film.name, film.year)) }
                                            MiniChip("Reviews") { openExternalUrl(context, SearchLinks.reviews(film.name, film.year)) }
                                        }
                                    }
                                }
                                Row(
                                    modifier = Modifier
                                        .bounceClick(0.94f) { openExternalUrl(context, link.url) }
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(colors.elev)
                                        .border(1.dp, colors.border, RoundedCornerShape(999.dp))
                                        .padding(horizontal = 13.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(link.ctaLabel, color = colors.text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    Icon(Icons.Rounded.NorthEast, contentDescription = null, tint = colors.text, modifier = Modifier.size(13.dp))
                                }
                            }
                        }
                    }
                }
            }

            // What Gemini did with this save, whenever it is not simply done
            if (item.status != ItemStatus.READY) {
                item {
                    val failed = item.status == ItemStatus.FAILED
                    val message = when (item.status) {
                        ItemStatus.FAILED -> item.errorMessage.ifBlank { "AI research failed." }
                        ItemStatus.NEEDS_API_KEY -> "Not sent to Gemini: no API key yet. Add it in Settings."
                        ItemStatus.NEEDS_CONTEXT -> "Not sent to Gemini: an Instagram link alone cannot be read. Add a screenshot, voice note or summary below."
                        else -> item.errorMessage.ifBlank { "Waiting for Gemini..." }
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background((if (failed) colors.rec else colors.ai).copy(alpha = 0.14f))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(message, color = colors.text, fontSize = 13.sp, lineHeight = 19.sp)
                        if (failed || item.status == ItemStatus.NEEDS_API_KEY) {
                            Text(
                                text = "Retry now",
                                color = colors.onPop,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .bounceClick(0.94f) { onRetry() }
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(colors.pop)
                                    .padding(horizontal = 18.dp, vertical = 9.dp)
                            )
                        }
                    }
                }
            }

            // AI Summary + Tags Card
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(colors.card)
                        .border(1.dp, colors.border, RoundedCornerShape(24.dp))
                        .animateContentSize(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = colors.aiText, modifier = Modifier.size(16.dp))
                        Text("AI summary", color = colors.text, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        text = item.summary.ifBlank { "No summary yet. Tap Add Context & Re-Research below." },
                        color = colors.text2,
                        fontSize = 13.5.sp,
                        lineHeight = 20.sp
                    )
                    if (item.tagList().isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            item.tagList().forEach { tag ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(colors.elev)
                                        .padding(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    Text("#$tag", color = colors.text2, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }

            // Your Guidance, Screenshot & Original Source
            if (item.userGuidance.isNotBlank() || item.rawSummaryText.isNotBlank() || !item.localScreenshotPath.isNullOrBlank() || item.sourceUrl.isNotBlank()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(24.dp))
                            .background(colors.card)
                            .border(1.dp, colors.border, RoundedCornerShape(24.dp))
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Your context & attachments", color = colors.text, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)

                        if (item.userGuidance.isNotBlank()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(colors.ai.copy(alpha = 0.14f))
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text("Voice guidance (Guides Gemini)", color = colors.aiText, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                Text(item.userGuidance, color = colors.text, fontSize = 13.5.sp)
                            }
                        }

                        if (galleryFiles.isNotEmpty()) {
                            ImageGalleryRow(files = galleryFiles, onOpen = { previewIndex = it })
                        }

                        if (item.rawSummaryText.isNotBlank()) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Pasted Meta AI summary / note", color = colors.text2, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                Text(item.rawSummaryText, color = colors.text2, fontSize = 13.sp, lineHeight = 18.sp)
                            }
                        }

                        if (item.sourceUrl.isNotBlank()) {
                            Row(
                                modifier = Modifier
                                    .bounceClick(0.98f) { openExternalUrl(context, item.sourceUrl) }
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(colors.elev)
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Original ${item.sourcePlatform} link",
                                    color = colors.text,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Icon(Icons.Rounded.NorthEast, contentDescription = null, tint = colors.text2, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }

        // Sticky Bottom CTA: Add Context & Re-Research
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(colors.canvas.copy(alpha = 0.94f))
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier
                    .bounceClick(0.97f) { showEnrichDialog = true }
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(colors.card)
                    .border(1.5.dp, colors.ai, RoundedCornerShape(999.dp)),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Rounded.Mic, contentDescription = null, tint = colors.aiText, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.size(8.dp))
                Text("Add Context & Re-Research", color = colors.text, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
            }
        }
    }

    previewIndex?.let { start ->
        ImagePreviewDialog(models = galleryFiles, startIndex = start, onDismiss = { previewIndex = null })
    }

    if (showEnrichDialog) {
        AlertDialog(
            onDismissRequest = { showEnrichDialog = false },
            containerColor = colors.card,
            title = { Text("Guide Gemini & Re-Research", color = colors.text, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Voice / Text Guidance", color = colors.text2, fontSize = 12.sp)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.elev)
                            .padding(10.dp)
                    ) {
                        BasicTextField(
                            value = editGuidance,
                            onValueChange = { editGuidance = it },
                            textStyle = TextStyle(color = colors.text, fontSize = 13.5.sp),
                            cursorBrush = SolidColor(colors.pop),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Text("Meta AI Summary / Extra Text", color = colors.text2, fontSize = 12.sp)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.elev)
                            .padding(10.dp)
                    ) {
                        BasicTextField(
                            value = editSummary,
                            onValueChange = { editSummary = it },
                            textStyle = TextStyle(color = colors.text, fontSize = 13.sp),
                            cursorBrush = SolidColor(colors.pop),
                            modifier = Modifier.fillMaxWidth().height(72.dp)
                        )
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(colors.elev)
                            .clickable { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (newImageUris.isNotEmpty()) "${newImageUris.size} new picture(s) ✓" else "Replace pictures (up to $MAX_SAVE_IMAGES)",
                            color = colors.aiText,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showEnrichDialog = false
                    onReResearch(editGuidance, editSummary, newImageUris)
                }) {
                    Text("Run Gemini", color = colors.pop, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEnrichDialog = false }) {
                    Text("Cancel", color = colors.text2)
                }
            }
        )
    }
}

@Composable
private fun MiniChip(text: String, onClick: () -> Unit) {
    val colors = LocalVaultColors.current
    Text(
        text = text,
        color = colors.text,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .bounceClick(0.94f) { onClick() }
            .clip(RoundedCornerShape(999.dp))
            .background(colors.elev)
            .border(1.dp, colors.border, RoundedCornerShape(999.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    )
}

@Composable
private fun CircleIconBtn(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    desc: String,
    onClick: () -> Unit,
    tint: androidx.compose.ui.graphics.Color? = null
) {
    val colors = LocalVaultColors.current
    Box(
        modifier = Modifier
            .bounceClick(0.88f) { onClick() }
            .size(40.dp)
            .clip(CircleShape)
            .background(colors.card)
            .border(1.dp, colors.border, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = desc, tint = animatedColor(tint ?: colors.text), modifier = Modifier.size(19.dp))
    }
}
