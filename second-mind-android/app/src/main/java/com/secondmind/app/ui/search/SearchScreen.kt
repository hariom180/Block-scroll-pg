package com.secondmind.app.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import com.secondmind.app.ui.components.bounceClick
import com.secondmind.app.ui.components.animatedColor
import com.secondmind.app.ui.components.Motion
import androidx.compose.animation.togetherWith
import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.secondmind.app.ui.components.navBarBottom
import com.secondmind.app.data.local.VaultCategories
import com.secondmind.app.data.local.VaultItemWithLinks
import com.secondmind.app.ui.components.SmartActionCard
import com.secondmind.app.ui.components.openExternalUrl
import com.secondmind.app.ui.theme.LocalVaultColors
import com.secondmind.app.ui.theme.categoryColor
import com.secondmind.app.ui.theme.categoryIcon

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    allItems: List<VaultItemWithLinks>,
    recentSearches: List<String>,
    onRecordSearch: (String) -> Unit,
    onOpenDetail: (String) -> Unit,
    onTogglePin: (String, Boolean) -> Unit,
    onOpenSettings: () -> Unit
) {
    val colors = LocalVaultColors.current
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf<String?>(null) }

    val quickFilters = listOf("Verified Links", "Voice Guided", "Screenshots", "Instagram", "YouTube", "Multi-Tool")

    val filtered = remember(allItems, query, activeFilter) {
        val q = query.trim().lowercase()
        allItems.filter { w ->
            val i = w.item
            val matchesQuery = q.isBlank() ||
                i.title.lowercase().contains(q) ||
                i.summary.lowercase().contains(q) ||
                i.tagsCsv.lowercase().contains(q) ||
                i.userGuidance.lowercase().contains(q) ||
                i.rawSummaryText.lowercase().contains(q) ||
                i.category.lowercase().contains(q) ||
                w.links.any { it.label.lowercase().contains(q) || it.url.lowercase().contains(q) }

            val matchesFilter = when (activeFilter) {
                "Verified Links" -> i.isPrimaryVerified
                "Voice Guided" -> i.userGuidance.isNotBlank()
                "Screenshots" -> !i.localScreenshotPath.isNullOrBlank()
                "Instagram" -> i.sourcePlatform == "INSTAGRAM"
                "YouTube" -> i.sourcePlatform == "YOUTUBE"
                "Multi-Tool" -> w.links.size > 1
                else -> true
            }
            matchesQuery && matchesFilter
        }
    }

    val popularTags = remember(allItems) {
        allItems.flatMap { it.item.tagList() }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .take(9)
            .map { it.key }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .statusBarsPadding()
    ) {
        Text(
            text = "Search",
            color = colors.text,
            fontSize = 26.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-0.5).sp,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
        )

        // Glowing Violet-Bordered Pill Search Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(colors.card)
                .border(1.5.dp, colors.ai.copy(alpha = 0.8f), RoundedCornerShape(999.dp))
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(Icons.Rounded.Search, contentDescription = null, tint = colors.aiText, modifier = Modifier.size(20.dp))
            BasicTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                textStyle = TextStyle(color = colors.text, fontSize = 15.sp),
                cursorBrush = SolidColor(colors.pop),
                decorationBox = { inner ->
                    if (query.isBlank()) {
                        Text("Search tools, songs, voice notes, #tags...", color = colors.text2, fontSize = 14.5.sp)
                    }
                    inner()
                },
                modifier = Modifier.weight(1f)
            )
            AnimatedVisibility(
                visible = query.isNotBlank(),
                enter = fadeIn(tween(Motion.Quick)) + scaleIn(tween(Motion.Short), initialScale = 0.5f),
                exit = fadeOut(tween(Motion.Quick)) + scaleOut(tween(Motion.Quick), targetScale = 0.5f)
            ) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = "Clear",
                    tint = colors.text2,
                    modifier = Modifier.bounceClick(0.8f) { query = "" }.size(18.dp)
                )
            }
        }

        // Quick Filter Chips
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(quickFilters) { f ->
                val selected = activeFilter == f
                Row(
                    modifier = Modifier
                        .bounceClick(0.93f) { activeFilter = if (selected) null else f }
                        .clip(RoundedCornerShape(999.dp))
                        .background(animatedColor(if (selected) colors.pop else colors.card))
                        .border(1.dp, animatedColor(if (selected) colors.pop else colors.border), RoundedCornerShape(999.dp))
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val icon = when (f) {
                        "Verified Links" -> Icons.Rounded.CheckCircle
                        "Voice Guided" -> Icons.Rounded.Mic
                        "Screenshots" -> Icons.Rounded.Image
                        else -> null
                    }
                    if (icon != null) {
                        Icon(icon, contentDescription = null, tint = animatedColor(if (selected) colors.onPop else colors.text2), modifier = Modifier.size(14.dp))
                    }
                    Text(f, color = animatedColor(if (selected) colors.onPop else colors.text), fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                }
            }
        }

        AnimatedContent(
            targetState = query.isBlank() && activeFilter == null,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                fadeIn(tween(Motion.Medium, delayMillis = 60)) togetherWith fadeOut(tween(Motion.Short))
            },
            label = "searchContent"
        ) { isDiscovery ->
        if (isDiscovery) {
            // Discovery View matching 06-search-discovery/dark.png
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp + navBarBottom()),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                if (recentSearches.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Recent searches", color = colors.text2, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                recentSearches.forEach { term ->
                                    Row(
                                        modifier = Modifier
                                            .bounceClick(0.94f) { query = term }
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(colors.card)
                                            .border(1.dp, colors.border, RoundedCornerShape(999.dp))
                                            .padding(horizontal = 13.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(Icons.Rounded.History, contentDescription = null, tint = colors.text2, modifier = Modifier.size(14.dp))
                                        Text(term, color = colors.text, fontSize = 13.sp)
                                    }
                                }
                            }
                        }
                    }
                }

                if (popularTags.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Trending in your vault", color = colors.text2, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                popularTags.forEachIndexed { idx, tag ->
                                    val highlight = idx < 2
                                    Text(
                                        text = "#$tag",
                                        color = if (highlight) colors.text else if (idx % 2 == 0) colors.aiText else colors.text2,
                                        fontSize = if (highlight) 18.sp else 14.5.sp,
                                        fontWeight = if (highlight) FontWeight.ExtraBold else FontWeight.SemiBold,
                                        modifier = Modifier.bounceClick(0.92f) {
                                            query = tag
                                            onRecordSearch(tag)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Quick jump by category", color = colors.text2, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        val cats = listOf(
                            VaultCategories.SFX, VaultCategories.SONG,
                            VaultCategories.TOOL, VaultCategories.PLACE,
                            VaultCategories.STUDY, VaultCategories.APP
                        )
                        cats.chunked(2).forEach { pair ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                pair.forEach { cat ->
                                    val count = allItems.count { it.item.category == cat }
                                    val accent = categoryColor(cat)
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .bounceClick(0.96f) { query = VaultCategories.shortLabel(cat) }
                                            .clip(RoundedCornerShape(20.dp))
                                            .background(accent.copy(alpha = if (colors.isDark) 0.12f else 0.14f))
                                            .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(20.dp))
                                            .padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        Icon(categoryIcon(cat), contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.Bottom
                                        ) {
                                            Text(VaultCategories.shortLabel(cat), color = colors.text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                            Text("$count ${if (count == 1) "save" else "saves"}", color = accent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp + navBarBottom()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                item {
                    Text("${filtered.size} matching saves", color = colors.text2, fontSize = 12.5.sp)
                }
                items(filtered, key = { it.item.id }) { wrapper ->
                    SmartActionCard(
                        wrapper = wrapper,
                        modifier = Modifier.animateItem(),
                        onCardClick = {
                            if (query.isNotBlank()) onRecordSearch(query)
                            onOpenDetail(wrapper.item.id)
                        },
                        onPrimaryClick = {
                            if (wrapper.links.size > 1) onOpenDetail(wrapper.item.id)
                            else openExternalUrl(context, wrapper.item.primaryUrl.ifBlank { wrapper.item.sourceUrl })
                        },
                        onSourceClick = { openExternalUrl(context, wrapper.item.sourceUrl) },
                        onTogglePin = { onTogglePin(wrapper.item.id, wrapper.item.isPinned) },
                        onOpenSettings = onOpenSettings
                    )
                }
            }
        }
        }
    }
}
