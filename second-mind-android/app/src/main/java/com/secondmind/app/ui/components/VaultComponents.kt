package com.secondmind.app.ui.components

import android.content.Context
import kotlin.math.roundToInt
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.AnimatedVisibility
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NorthEast
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import coil.compose.AsyncImage
import com.secondmind.app.data.local.ItemStatus
import com.secondmind.app.data.local.VaultItemWithLinks
import com.secondmind.app.ui.theme.LocalVaultColors
import com.secondmind.app.ui.theme.categoryColor
import com.secondmind.app.ui.theme.categoryIcon
import java.io.File

/** Height of the system navigation area, so lists can scroll clear of the dock. */
@Composable
fun navBarBottom(): Dp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

fun openExternalUrl(context: Context, url: String) {
    if (url.isBlank()) {
        Toast.makeText(context, "No direct link attached yet", Toast.LENGTH_SHORT).show()
        return
    }
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }.onFailure {
        Toast.makeText(context, "Unable to open link", Toast.LENGTH_SHORT).show()
    }
}

@Composable
fun CategoryPillBadge(category: String, modifier: Modifier = Modifier) {
    val colors = LocalVaultColors.current
    val accent = categoryColor(category)
    val textTint = if (colors.isDark) accent else accent.copy(red = accent.red * 0.65f, green = accent.green * 0.65f, blue = accent.blue * 0.65f)
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(accent.copy(alpha = if (colors.isDark) 0.16f else 0.14f))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            imageVector = categoryIcon(category),
            contentDescription = null,
            tint = textTint,
            modifier = Modifier.size(13.dp)
        )
        Text(
            text = category,
            color = textTint,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
fun ResearchingShimmerCard(platform: String, modifier: Modifier = Modifier) {
    val colors = LocalVaultColors.current
    val infinite = rememberInfiniteTransition(label = "shimmer")
    val alpha by infinite.animateFloat(
        initialValue = 0.45f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse),
        label = "pulse"
    )
    val gradientBorder = Brush.linearGradient(
        colors = listOf(colors.ai, Color(0xFFC8F93B))
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(colors.card)
            .border(1.5.dp, gradientBorder, RoundedCornerShape(24.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(colors.ai.copy(alpha = 0.18f))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = colors.aiText, modifier = Modifier.size(14.dp))
                Text("Researching official link...", color = colors.aiText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
            Text(
                text = "${platform.lowercase().replaceFirstChar { it.uppercase() }} · now",
                color = colors.text2,
                fontSize = 11.5.sp
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth(0.75f)
                .height(14.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(colors.skel2.copy(alpha = alpha))
        )
        Box(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .height(10.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(colors.skel.copy(alpha = alpha))
        )
        Box(
            modifier = Modifier
                .fillMaxWidth(0.55f)
                .height(10.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(colors.skel.copy(alpha = alpha))
        )
    }
}

@Composable
fun SmartActionCard(
    wrapper: VaultItemWithLinks,
    onCardClick: () -> Unit,
    onPrimaryClick: () -> Unit,
    onSourceClick: () -> Unit,
    onTogglePin: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalVaultColors.current
    val item = wrapper.item
    val extraLinksCount = (wrapper.links.size - 1).coerceAtLeast(0)

    if (item.status == ItemStatus.RESEARCHING || item.status == ItemStatus.PENDING) {
        ResearchingShimmerCard(platform = item.sourcePlatform, modifier = modifier.bounceClick(0.98f) { onCardClick() })
        return
    }

    Column(
        modifier = modifier
            .bounceClick(0.98f) { onCardClick() }
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(colors.card)
            .border(1.dp, colors.border, RoundedCornerShape(24.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Top Row: Category Pill + Verified Indicator + Pin/Bookmark
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CategoryPillBadge(category = item.category)
                if (item.isPrimaryVerified) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = colors.mint,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Verified Link",
                            color = colors.mint,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
            PopSwap(
                targetState = item.isPinned,
                modifier = Modifier.bounceClick(0.8f) { onTogglePin() }
            ) { pinned ->
                Icon(
                    imageVector = if (pinned) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                    contentDescription = "Pin",
                    tint = if (pinned) colors.pop else colors.text2,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        // Title & 2-Line Utility Summary
        Text(
            text = item.title,
            color = colors.text,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.3).sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        if (item.summary.isNotBlank()) {
            Text(
                text = item.summary,
                color = colors.text2,
                fontSize = 13.5.sp,
                lineHeight = 19.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Status Prompts (Needs API Key / Needs Context / Multi-Tool Pill)
        if (item.status == ItemStatus.NEEDS_API_KEY) {
            Row(
                modifier = Modifier
                    .bounceClick(0.95f) { onOpenSettings() }
                    .clip(RoundedCornerShape(999.dp))
                    .background(colors.ai.copy(alpha = 0.16f))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Rounded.Key, contentDescription = null, tint = colors.aiText, modifier = Modifier.size(14.dp))
                Text("Link Gemini API Key in Settings ↗", color = colors.aiText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        } else if (item.status == ItemStatus.FAILED) {
            Text(
                text = "AI research failed. ${item.errorMessage}",
                color = colors.rec,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable { onCardClick() }
            )
        } else if (item.status == ItemStatus.NEEDS_CONTEXT) {
            Row(
                modifier = Modifier
                    .bounceClick(0.95f) { onCardClick() }
                    .clip(RoundedCornerShape(999.dp))
                    .background(colors.ai.copy(alpha = 0.16f))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Rounded.Mic, contentDescription = null, tint = colors.aiText, modifier = Modifier.size(14.dp))
                Text("Add Voice / Screenshot / Meta AI Summary", color = colors.aiText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        // Tags + Multi-Modal Indicators Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                item.tagList().take(3).forEach { tag ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(colors.elev)
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    ) {
                        Text("#$tag", color = colors.text2, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                    }
                }
                if (extraLinksCount > 0) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(colors.ai.copy(alpha = 0.18f))
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    ) {
                        Text("+$extraLinksCount more", color = colors.aiText, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (item.userGuidance.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(colors.ai.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Mic, contentDescription = "Voice Guided", tint = colors.aiText, modifier = Modifier.size(14.dp))
                    }
                }
                if (!item.localScreenshotPath.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(colors.elev),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Image, contentDescription = "Screenshot", tint = colors.text2, modifier = Modifier.size(14.dp))
                    }
                }
                if (item.rawSummaryText.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(colors.elev),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Description, contentDescription = "Summary", tint = colors.text2, modifier = Modifier.size(14.dp))
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(2.dp))

        // Bottom Action Row: Primary Acid Lime CTA + Ghost Source Pill
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier
                    .bounceClick(0.94f) { onPrimaryClick() }
                    .clip(RoundedCornerShape(999.dp))
                    .background(colors.pop)
                    .padding(horizontal = 18.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = if (wrapper.links.size > 1) "Open ${wrapper.links.size} Links" else item.primaryCtaLabel,
                    color = colors.onPop,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold
                )
                Icon(
                    imageVector = Icons.Rounded.NorthEast,
                    contentDescription = null,
                    tint = colors.onPop,
                    modifier = Modifier.size(15.dp)
                )
            }

            if (item.sourceUrl.isNotBlank()) {
                val srcLabel = when (item.sourcePlatform) {
                    "YOUTUBE" -> "Short"
                    "INSTAGRAM" -> "Reel"
                    else -> "Source"
                }
                Row(
                    modifier = Modifier
                        .bounceClick(0.94f) { onSourceClick() }
                        .clip(RoundedCornerShape(999.dp))
                        .background(colors.elev)
                        .border(1.dp, colors.border, RoundedCornerShape(999.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = colors.text2, modifier = Modifier.size(15.dp))
                    Text(srcLabel, color = colors.text2, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
fun GridVaultCard(
    wrapper: VaultItemWithLinks,
    onCardClick: () -> Unit,
    onPrimaryClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalVaultColors.current
    val item = wrapper.item
    val accent = categoryColor(item.category)

    Column(
        modifier = modifier
            .bounceClick(0.97f) { onCardClick() }
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(colors.card)
            .border(1.dp, colors.border, RoundedCornerShape(24.dp))
    ) {
        // Visual Header: Attached Screenshot or Stylized Category Visual Tile
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(104.dp)
                .background(accent.copy(alpha = if (colors.isDark) 0.14f else 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            if (!item.localScreenshotPath.isNullOrBlank() && File(item.localScreenshotPath).exists()) {
                AsyncImage(
                    model = File(item.localScreenshotPath),
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().height(104.dp)
                )
            } else {
                Icon(
                    imageVector = categoryIcon(item.category),
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(40.dp)
                )
            }
        }

        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(if (item.status == ItemStatus.FAILED) colors.rec else accent))
                Text(
                    text = if (item.status == ItemStatus.FAILED) "AI failed · tap to see" else item.category,
                    color = colors.text2,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Text(
                text = item.title,
                color = colors.text,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 18.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.height(36.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (item.userGuidance.isNotBlank()) {
                        Icon(Icons.Rounded.Mic, contentDescription = null, tint = colors.aiText, modifier = Modifier.size(14.dp))
                    }
                    if (!item.localScreenshotPath.isNullOrBlank()) {
                        Icon(Icons.Rounded.Image, contentDescription = null, tint = colors.text2, modifier = Modifier.size(14.dp))
                    }
                }
                Box(
                    modifier = Modifier
                        .bounceClick(0.88f) { onPrimaryClick() }
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(colors.pop),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.NorthEast, contentDescription = "Open", tint = colors.onPop, modifier = Modifier.size(17.dp))
                }
            }
        }
    }
}

@Composable
fun FloatingGlassDock(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    showFab: Boolean,
    onFabClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalVaultColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(999.dp))
                .background(colors.glass)
                .border(1.dp, colors.border, RoundedCornerShape(999.dp))
                .padding(6.dp)
        ) {
            val tabWidth = maxWidth / 3
            val tabWidthPx = with(LocalDensity.current) { tabWidth.toPx() }
            // The lime pill glides to the selected tab instead of jumping.
            val indicator by animateFloatAsState(
                targetValue = selectedTab.toFloat(),
                animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
                label = "dockIndicator"
            )
            Box(modifier = Modifier.matchParentSize()) {
                Box(
                    modifier = Modifier
                        .offset { IntOffset((indicator * tabWidthPx).roundToInt(), 0) }
                        .width(tabWidth)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(999.dp))
                        .background(colors.pop)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DockTabItem(
                    label = "Vault",
                    icon = Icons.Rounded.Inventory2,
                    selected = selectedTab == 0,
                    onClick = { onSelectTab(0) },
                    modifier = Modifier.weight(1f)
                )
                DockTabItem(
                    label = "Search",
                    icon = Icons.Rounded.Search,
                    selected = selectedTab == 1,
                    onClick = { onSelectTab(1) },
                    modifier = Modifier.weight(1f)
                )
                DockTabItem(
                    label = "Settings",
                    icon = Icons.Rounded.Tune,
                    selected = selectedTab == 2,
                    onClick = { onSelectTab(2) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        AnimatedVisibility(
            visible = showFab,
            enter = fadeIn(tween(Motion.Short)) +
                scaleIn(spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow), initialScale = 0.4f) +
                expandHorizontally(tween(Motion.Medium, easing = Motion.Emphasized), expandFrom = Alignment.Start),
            exit = fadeOut(tween(Motion.Quick)) +
                scaleOut(tween(Motion.Short), targetScale = 0.4f) +
                shrinkHorizontally(tween(Motion.Medium, easing = Motion.Emphasized), shrinkTowards = Alignment.Start)
        ) {
            Box(modifier = Modifier.padding(start = 12.dp)) {
                Box(
                    modifier = Modifier
                        .bounceClick(0.88f) { onFabClick() }
                        .size(58.dp)
                        .clip(CircleShape)
                        .background(colors.pop),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Quick Add",
                        tint = colors.onPop,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun DockTabItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalVaultColors.current
    val tint = animatedColor(if (selected) colors.onPop else colors.text2)
    // The selected icon gives a small springy "pop".
    val iconScale by animateFloatAsState(
        targetValue = if (selected) 1.14f else 1f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow),
        label = "dockIconScale"
    )
    Column(
        modifier = modifier
            .bounceClick(0.92f) { onClick() }
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier
                .size(19.dp)
                .graphicsLayer {
                    scaleX = iconScale
                    scaleY = iconScale
                }
        )
        Text(
            text = label,
            color = tint,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
