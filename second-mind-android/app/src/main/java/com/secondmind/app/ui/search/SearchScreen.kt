@file:OptIn(ExperimentalLayoutApi::class)

package com.secondmind.app.ui.search

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VolumeUp
import com.secondmind.app.share.SpeechGuideHelper
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.secondmind.app.data.local.VaultCategories
import com.secondmind.app.data.local.VaultItemWithLinks
import com.secondmind.app.data.search.AiAnswer
import com.secondmind.app.data.search.AiSearchException
import com.secondmind.app.data.search.Suggestion
import com.secondmind.app.data.search.SuggestionKind
import com.secondmind.app.data.search.VaultRetriever
import com.secondmind.app.ui.components.BottomBarHeight
import com.secondmind.app.ui.components.Motion
import com.secondmind.app.ui.components.PopSwap
import com.secondmind.app.ui.components.SmartActionCard
import com.secondmind.app.ui.components.animatedColor
import com.secondmind.app.ui.components.bounceClick
import com.secondmind.app.ui.components.navBarBottom
import com.secondmind.app.ui.theme.LocalVaultColors
import com.secondmind.app.ui.theme.categoryColor
import com.secondmind.app.ui.theme.categoryIcon
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class Pane { IDLE, SUGGEST, RESULTS, AI }

/** A search or question that arrived from outside the app (launcher shortcut, assistant, another app). */
data class SearchRequest(val id: Long, val text: String, val ai: Boolean)

private sealed interface AiUi {
    data object Idle : AiUi
    data object Loading : AiUi
    data class Answer(val question: String, val answer: AiAnswer) : AiUi
    data class Failure(val kind: AiSearchException.Kind?, val message: String) : AiUi
}

@Composable
fun SearchScreen(
    allItems: List<VaultItemWithLinks>,
    recentSearches: List<String>,
    onRecordSearch: (String) -> Unit,
    onRemoveRecent: (String) -> Unit,
    onOpenDetail: (String) -> Unit,
    onTogglePin: (String, Boolean) -> Unit,
    onOpenSettings: () -> Unit,
    hasApiKey: Boolean,
    askLimit: Int,
    asksToday: Int,
    onAskAi: suspend (String, Boolean) -> Result<AiAnswer>,
    hasTavilyKey: Boolean = false,
    onWebSearch: suspend (String) -> Result<List<com.secondmind.app.data.remote.WebHit>> = { Result.success(emptyList()) },
    request: SearchRequest? = null,
    onRequestConsumed: () -> Unit = {}
) {
    val colors = LocalVaultColors.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()

    var query by rememberSaveable { mutableStateOf("") }
    var submitted by rememberSaveable { mutableStateOf<String?>(null) }
    var aiMode by rememberSaveable { mutableStateOf(false) }
    var activeFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var focused by remember { mutableStateOf(false) }
    var ai by remember { mutableStateOf<AiUi>(AiUi.Idle) }

    val quickFilters = listOf("Verified Links", "Voice Guided", "Screenshots", "Instagram", "YouTube", "Multi-Tool")

    val typing = !aiMode && query.isNotBlank() && query.trim() != submitted
    val showingResults = !aiMode && !typing &&
        ((submitted != null && query.trim() == submitted) || (query.isBlank() && activeFilter != null))
    val pane = when {
        aiMode -> Pane.AI
        typing -> Pane.SUGGEST
        showingResults -> Pane.RESULTS
        else -> Pane.IDLE
    }
    val showBack = query.isNotEmpty() || submitted != null || activeFilter != null || focused || ai !is AiUi.Idle

    val resultQuery = (submitted ?: "").lowercase()
    val filtered = remember(allItems, resultQuery, activeFilter) {
        allItems.filter { w ->
            val i = w.item
            // Whole phrase, or most of its words, in any field incl. Hindi/Hinglish search words; Hindi spellings are folded.
            val matchesQuery = resultQuery.isBlank() || VaultRetriever.matchesQuery(w, resultQuery)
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
    val suggestions = remember(query, recentSearches, allItems) {
        VaultRetriever.suggestions(query, recentSearches, allItems)
    }

    fun submitSearch(text: String) {
        val t = text.trim()
        query = t
        submitted = t.ifBlank { null }
        if (t.isNotBlank()) onRecordSearch(t)
        focusManager.clearFocus()
    }

    fun askAi(fresh: Boolean = false, question: String = query) {
        val q = question.trim()
        if (q.isBlank() || ai is AiUi.Loading) return
        focusManager.clearFocus()
        ai = AiUi.Loading
        scope.launch {
            val result = onAskAi(q, fresh)
            ai = result.fold(
                onSuccess = { AiUi.Answer(q, it) },
                onFailure = { e -> AiUi.Failure((e as? AiSearchException)?.kind, e.message ?: "Something went wrong.") }
            )
        }
    }

    fun goBack() {
        query = ""
        submitted = null
        activeFilter = null
        ai = AiUi.Idle
        focusManager.clearFocus()
    }

    LaunchedEffect(request?.id) {
        val r = request ?: return@LaunchedEffect
        aiMode = r.ai
        query = r.text.trim()
        if (r.text.isNotBlank()) {
            if (r.ai) askAi() else submitSearch(r.text)
        }
        onRequestConsumed()
    }

    val density = LocalDensity.current
    val imeBottom = with(density) { WindowInsets.ime.getBottom(density).toDp() }
    // The bar rests just above the dock, and rides on top of the keyboard when it is open.
    val bottomInset = maxOf(imeBottom, BottomBarHeight + navBarBottom())
    var composerHeightPx by remember { mutableIntStateOf(0) }
    val listBottom = if (composerHeightPx > 0) with(density) { composerHeightPx.toDp() } else 250.dp

    // Voice typing: speech only fills the field. Nothing is sent until the send button is pressed.
    var listening by remember { mutableStateOf(false) }
    val voiceBase = remember { mutableStateOf("") }
    val speech = remember {
        SpeechGuideHelper(
            context = context,
            onPartialOrFinal = { spoken -> query = (voiceBase.value + " " + spoken).trim() },
            onStateChanged = { listening = it },
            onError = { msg -> Toast.makeText(context, msg, Toast.LENGTH_SHORT).show() }
        )
    }
    DisposableEffect(Unit) { onDispose { speech.stopListening() } }

    fun startVoice() {
        voiceBase.value = query.trim()
        focusManager.clearFocus()
        speech.startListening()
    }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startVoice()
        else Toast.makeText(context, "Allow the microphone to type with your voice", Toast.LENGTH_SHORT).show()
    }
    fun onMicTap() {
        if (listening) {
            speech.stopListening()
            return
        }
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) startVoice() else micPermission.launch(Manifest.permission.RECORD_AUDIO)
    }

    BackHandler(enabled = showBack) {
        speech.stopListening()
        goBack()
    }

    Box(modifier = Modifier.fillMaxSize().background(colors.canvas)) {
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
            // Large title. The back arrow appears once you start searching; the system back gesture does the same.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 16.dp, top = 10.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AnimatedVisibility(
                    visible = showBack,
                    enter = fadeIn(tween(Motion.Short)) + expandHorizontally(tween(Motion.Medium, easing = Motion.Emphasized)),
                    exit = fadeOut(tween(Motion.Quick)) + shrinkHorizontally(tween(Motion.Short))
                ) {
                    Box(
                        modifier = Modifier
                            .bounceClick(0.88f) {
                                speech.stopListening()
                                goBack()
                            }
                            .size(44.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.ArrowBack, contentDescription = "Back", tint = colors.text, modifier = Modifier.size(22.dp))
                    }
                }
                PopSwap(targetState = aiMode) { isAi ->
                    Text(
                        text = if (isAi) "AI Mode" else "Search",
                        color = colors.text,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(start = 4.dp)
                    )
                }
            }


            // Quick filters belong to normal search only.
            AnimatedVisibility(
                visible = pane == Pane.IDLE || pane == Pane.RESULTS,
                enter = fadeIn(tween(Motion.Short)) + expandVertically(tween(Motion.Medium, easing = Motion.Emphasized)),
                exit = fadeOut(tween(Motion.Quick)) + shrinkVertically(tween(Motion.Short))
            ) {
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
            }

            AnimatedContent(
                targetState = pane,
                modifier = Modifier.fillMaxSize(),
                transitionSpec = {
                    fadeIn(tween(Motion.Medium, delayMillis = 60)) togetherWith fadeOut(tween(Motion.Short))
                },
                label = "searchPane"
            ) { current ->
                when (current) {
                    Pane.IDLE -> LazyColumn(
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = listBottom),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        if (recentSearches.isNotEmpty()) {
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        "Recent searches",
                                        color = colors.text2,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.padding(bottom = 6.dp)
                                    )
                                    recentSearches.forEach { term ->
                                        SuggestionRow(
                                            suggestion = Suggestion(term, SuggestionKind.RECENT),
                                            onClick = { submitSearch(term) },
                                            onFill = { query = term },
                                            onRemove = { onRemoveRecent(term) }
                                        )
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
                                                modifier = Modifier.bounceClick(0.92f) { submitSearch(tag) }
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
                                    VaultCategories.MOVIE, VaultCategories.TOOL,
                                    VaultCategories.PLACE, VaultCategories.STUDY,
                                    VaultCategories.APP, VaultCategories.PRODUCT
                                )
                                cats.chunked(2).forEach { pair ->
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        pair.forEach { cat ->
                                            val count = allItems.count { it.item.category == cat }
                                            val accent = categoryColor(cat)
                                            Column(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .bounceClick(0.96f) { submitSearch(VaultCategories.shortLabel(cat)) }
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

                    Pane.SUGGEST -> LazyColumn(
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = listBottom),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        item {
                            SuggestionRow(
                                suggestion = Suggestion(query.trim(), SuggestionKind.TAG),
                                onClick = { submitSearch(query) },
                                onFill = null,
                                onRemove = null
                            )
                        }
                        item {
                            AskAiRow(query = query.trim(), onClick = {
                                aiMode = true
                                askAi()
                            })
                        }
                        items(suggestions, key = { it.kind.name + it.text }) { s ->
                            SuggestionRow(
                                suggestion = s,
                                onClick = { submitSearch(s.text) },
                                onFill = { query = s.text },
                                onRemove = if (s.kind == SuggestionKind.RECENT) ({ onRemoveRecent(s.text) }) else null
                            )
                        }
                    }

                    Pane.RESULTS -> LazyColumn(
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = listBottom),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        item {
                            Text(
                                if (filtered.isEmpty()) "No saves match" else "${filtered.size} matching ${if (filtered.size == 1) "save" else "saves"}",
                                color = colors.text2,
                                fontSize = 12.5.sp
                            )
                        }
                        if (filtered.isEmpty() && resultQuery.isNotBlank()) {
                            item {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(colors.ai.copy(alpha = 0.12f))
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        "Not finding it by words? Describe what you needed in AI mode and it will look through your saves for you.",
                                        color = colors.text,
                                        fontSize = 13.sp,
                                        lineHeight = 19.sp
                                    )
                                    PillButton("Try AI mode", filled = true) { aiMode = true }
                                }
                            }
                        }
                        items(filtered, key = { it.item.id }) { wrapper ->
                            SmartActionCard(
                                wrapper = wrapper,
                                modifier = Modifier.animateItem(),
                                onCardClick = { onOpenDetail(wrapper.item.id) },
                                onPrimaryClick = {
                                    if (wrapper.links.size > 1) onOpenDetail(wrapper.item.id)
                                    else com.secondmind.app.ui.components.openExternalUrl(
                                        context, wrapper.item.primaryUrl.ifBlank { wrapper.item.sourceUrl }
                                    )
                                },
                                onSourceClick = { com.secondmind.app.ui.components.openExternalUrl(context, wrapper.item.sourceUrl) },
                                onTogglePin = { onTogglePin(wrapper.item.id, wrapper.item.isPinned) },
                                onOpenSettings = onOpenSettings
                            )
                        }
                        if (resultQuery.isNotBlank()) {
                            item(key = "web-search") {
                                WebSearchSection(
                                    query = resultQuery,
                                    hasKey = hasTavilyKey,
                                    onSearch = onWebSearch,
                                    onOpenSettings = onOpenSettings
                                )
                            }
                        }
                    }

                    Pane.AI -> AiPane(
                        bottomPadding = listBottom,
                        allItems = allItems,
                        ai = ai,
                        hasApiKey = hasApiKey,
                        askLimit = askLimit,
                        asksToday = asksToday,
                        popularTags = popularTags,
                        onPickExample = { query = it },
                        onAskAgain = { q -> askAi(fresh = true, question = q) },
                        onOpenDetail = onOpenDetail,
                        onOpenSettings = onOpenSettings
                    )
                }
            }
        }

        SearchComposer(
            query = query,
            onQueryChange = { query = it },
            aiMode = aiMode,
            onModeChange = { aiMode = it },
            loading = ai is AiUi.Loading,
            listening = listening,
            onMic = { onMicTap() },
            onSubmit = {
                speech.stopListening()
                if (aiMode) askAi() else submitSearch(query)
            },
            onClear = {
                query = ""
                submitted = null
            },
            onFocusChange = { isFocused ->
                focused = isFocused
                if (isFocused && listening) speech.stopListening()
            },
            bottomInset = bottomInset,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .onSizeChanged { composerHeightPx = it.height }
        )
    }
}

/**
 * One card at the bottom, in thumb reach. The text wraps and grows upward; underneath sit the small "AI" switch and a
 * round button that is the microphone while the field is empty and becomes send once there is text.
 */
@Composable
private fun SearchComposer(
    query: String,
    onQueryChange: (String) -> Unit,
    aiMode: Boolean,
    onModeChange: (Boolean) -> Unit,
    loading: Boolean,
    listening: Boolean,
    onMic: () -> Unit,
    onSubmit: () -> Unit,
    onClear: () -> Unit,
    onFocusChange: (Boolean) -> Unit,
    bottomInset: Dp,
    modifier: Modifier = Modifier
) {
    val colors = LocalVaultColors.current
    val shape = RoundedCornerShape(28.dp)
    val hasText = query.isNotBlank()

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0f to colors.canvas.copy(alpha = 0f),
                    0.25f to colors.canvas.copy(alpha = 0.96f),
                    1f to colors.canvas
                )
            )
            .padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = bottomInset + 10.dp)
    ) {
        // The text takes the full width and wraps onto new lines, growing the box upward (up to 6 lines, then it
        // scrolls inside). The buttons stay on their own row underneath, like in Gemini.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(tween(Motion.Short))
                .clip(shape)
                .background(colors.card)
                .border(
                    1.5.dp,
                    animatedColor(
                        when {
                            listening -> colors.rec.copy(alpha = 0.9f)
                            aiMode -> colors.ai.copy(alpha = 0.9f)
                            else -> colors.border
                        }
                    ),
                    shape
                )
                .padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(verticalAlignment = Alignment.Top) {
                // The search icon only makes sense in normal search; in AI mode the field gets the room.
                AnimatedVisibility(
                    visible = !aiMode,
                    enter = fadeIn(tween(Motion.Short)) + expandHorizontally(tween(Motion.Medium, easing = Motion.Emphasized)),
                    exit = fadeOut(tween(Motion.Quick)) + shrinkHorizontally(tween(Motion.Short))
                ) {
                    Icon(
                        Icons.Rounded.Search,
                        contentDescription = null,
                        tint = colors.text2,
                        modifier = Modifier.padding(end = 10.dp, top = 3.dp).size(20.dp)
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    minLines = 1,
                    maxLines = 6,
                    textStyle = TextStyle(color = colors.text, fontSize = 15.5.sp, lineHeight = 22.sp),
                    cursorBrush = SolidColor(colors.pop),
                    // In AI mode Enter starts a new line (long instructions); send with the arrow button.
                    keyboardOptions = KeyboardOptions(imeAction = if (aiMode) ImeAction.Default else ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSubmit() }, onSend = { onSubmit() }),
                    decorationBox = { inner ->
                        if (query.isBlank()) {
                            Text(
                                when {
                                    listening -> "Listening…"
                                    aiMode -> "Ask about your saves"
                                    else -> "Search your vault"
                                },
                                color = if (listening) colors.rec else colors.text2,
                                fontSize = 15.5.sp,
                                maxLines = 1
                            )
                        }
                        inner()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = 2.dp, bottom = 4.dp)
                        .onFocusChanged { onFocusChange(it.isFocused) }
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AiSwitch(active = aiMode, onClick = { onModeChange(!aiMode) })
                Spacer(modifier = Modifier.weight(1f))
                AnimatedVisibility(
                    visible = hasText,
                    enter = fadeIn(tween(Motion.Quick)) + scaleIn(tween(Motion.Short), initialScale = 0.5f),
                    exit = fadeOut(tween(Motion.Quick)) + scaleOut(tween(Motion.Quick), targetScale = 0.5f)
                ) {
                    Box(
                        modifier = Modifier.bounceClick(0.8f) { onClear() }.size(36.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Clear", tint = colors.text2, modifier = Modifier.size(18.dp))
                    }
                }
                Box(modifier = Modifier.padding(start = 6.dp)) {
                    ComposerAction(
                        hasText = hasText,
                        aiMode = aiMode,
                        loading = loading,
                        listening = listening,
                        onMic = onMic,
                        onSend = onSubmit
                    )
                }
            }
        }
    }
}

/** The small "AI" switch inside the bar: outlined tint when off, solid when AI mode is on. */
@Composable
private fun AiSwitch(active: Boolean, onClick: () -> Unit) {
    val colors = LocalVaultColors.current
    val background = animatedColor(if (active) colors.ai else colors.ai.copy(alpha = 0.12f))
    val content = animatedColor(if (active) Color.White else colors.aiText)
    Row(
        modifier = Modifier
            .bounceClick(0.92f) { onClick() }
            .height(36.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(background)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(Icons.Rounded.AutoAwesome, contentDescription = "AI mode", tint = content, modifier = Modifier.size(16.dp))
        Text("AI", color = content, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun ComposerAction(
    hasText: Boolean,
    aiMode: Boolean,
    loading: Boolean,
    listening: Boolean,
    onMic: () -> Unit,
    onSend: () -> Unit
) {
    val colors = LocalVaultColors.current
    val sending = hasText
    val blocked = sending && loading
    val container = animatedColor(
        when {
            blocked -> colors.elev
            sending -> if (aiMode) colors.ai else colors.pop
            listening -> colors.rec
            else -> colors.elev
        }
    )
    val content = animatedColor(
        when {
            blocked -> colors.text2
            sending -> if (aiMode) Color.White else colors.onPop
            listening -> Color.White
            else -> colors.text
        }
    )
    val pulse = rememberInfiniteTransition(label = "micPulse")
    val ringScale by pulse.animateFloat(
        initialValue = 1f,
        targetValue = 1.3f,
        animationSpec = infiniteRepeatable(tween(1100), RepeatMode.Restart),
        label = "micRingScale"
    )
    val ringAlpha by pulse.animateFloat(
        initialValue = 0.4f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(tween(1100), RepeatMode.Restart),
        label = "micRingAlpha"
    )

    Box(modifier = Modifier.size(42.dp), contentAlignment = Alignment.Center) {
        if (listening && !sending) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .graphicsLayer {
                        scaleX = ringScale
                        scaleY = ringScale
                        alpha = ringAlpha
                    }
                    .clip(CircleShape)
                    .background(colors.rec)
            )
        }
        Box(
            modifier = Modifier
                .bounceClick(0.88f, enabled = !blocked) { if (sending) onSend() else onMic() }
                .size(42.dp)
                .clip(CircleShape)
                .background(container),
            contentAlignment = Alignment.Center
        ) {
            PopSwap(targetState = if (sending) 2 else if (listening) 1 else 0) { state ->
                Icon(
                    imageVector = when (state) {
                        2 -> Icons.Rounded.ArrowUpward
                        1 -> Icons.Rounded.Stop
                        else -> Icons.Rounded.Mic
                    },
                    contentDescription = when (state) {
                        2 -> if (aiMode) "Ask AI" else "Search"
                        1 -> "Stop listening"
                        else -> "Speak"
                    },
                    tint = content,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

/** "Ask AI" line shown under the search suggestions while typing. */
@Composable
private fun AskAiRow(query: String, onClick: () -> Unit) {
    val colors = LocalVaultColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .bounceClick(0.98f) { onClick() }
            .heightIn(min = 52.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = colors.aiText, modifier = Modifier.size(22.dp))
        Text(
            "Ask AI: “$query”",
            color = colors.aiText,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

/** A suggested question in AI mode. Tapping only fills the field; nothing is sent. */
@Composable
private fun PromptRow(text: String, onClick: () -> Unit) {
    val colors = LocalVaultColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .bounceClick(0.98f) { onClick() }
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = colors.aiText, modifier = Modifier.size(18.dp))
        Text(text, color = colors.text, fontSize = 14.5.sp, lineHeight = 20.sp, modifier = Modifier.weight(1f))
        Icon(
            Icons.Rounded.ArrowUpward,
            contentDescription = "Use this question",
            tint = colors.text2,
            modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = -45f }
        )
    }
}

@Composable
private fun SuggestionRow(
    suggestion: Suggestion,
    onClick: () -> Unit,
    onFill: (() -> Unit)?,
    onRemove: (() -> Unit)?
) {
    val colors = LocalVaultColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .bounceClick(0.98f) { onClick() }
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(
            imageVector = when (suggestion.kind) {
                SuggestionKind.RECENT -> Icons.Rounded.History
                SuggestionKind.TITLE -> Icons.Rounded.Inventory2
                SuggestionKind.TAG -> Icons.Rounded.Search
            },
            contentDescription = null,
            tint = colors.text2,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = if (suggestion.kind == SuggestionKind.TAG && onFill != null) "#${suggestion.text}" else suggestion.text,
            color = colors.text,
            fontSize = 15.sp,
            maxLines = 1,
            modifier = Modifier.weight(1f)
        )
        if (onRemove != null) {
            Box(
                modifier = Modifier.bounceClick(0.8f) { onRemove() }.size(36.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Remove", tint = colors.text2, modifier = Modifier.size(16.dp))
            }
        }
        if (onFill != null) {
            // An arrow pointing up and left, like YouTube: copies the suggestion into the search box.
            Box(
                modifier = Modifier.bounceClick(0.8f) { onFill() }.size(36.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.ArrowBack,
                    contentDescription = "Use in search box",
                    tint = colors.text2,
                    modifier = Modifier.size(18.dp).rotate(45f)
                )
            }
        }
    }
}

@Composable
private fun PillButton(label: String, filled: Boolean, onClick: () -> Unit) {
    val colors = LocalVaultColors.current
    Box(
        modifier = Modifier
            .bounceClick(0.95f) { onClick() }
            .clip(RoundedCornerShape(999.dp))
            .background(if (filled) colors.ai else colors.elev)
            .border(1.dp, if (filled) colors.ai else colors.border, RoundedCornerShape(999.dp))
            .padding(horizontal = 18.dp, vertical = 10.dp)
    ) {
        Text(label, color = if (filled) Color.White else colors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Reads the answer out loud; while it speaks the same button stops it. */
@Composable
private fun ListenPill(speaking: Boolean, onClick: () -> Unit) {
    val colors = LocalVaultColors.current
    Row(
        modifier = Modifier
            .bounceClick(0.95f) { onClick() }
            .clip(RoundedCornerShape(999.dp))
            .background(if (speaking) colors.ai.copy(alpha = 0.16f) else colors.elev)
            .border(1.dp, if (speaking) colors.ai else colors.border, RoundedCornerShape(999.dp))
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            if (speaking) Icons.Rounded.Stop else Icons.Rounded.VolumeUp,
            contentDescription = null,
            tint = colors.aiText,
            modifier = Modifier.size(17.dp)
        )
        Text(if (speaking) "Stop" else "Listen", color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

private fun tokenLabel(tokens: Long): String =
    if (tokens >= 1000) String.format(java.util.Locale.US, "%.1fK", tokens / 1000.0) else tokens.toString()

@Composable
private fun AiPane(
    bottomPadding: Dp,
    allItems: List<VaultItemWithLinks>,
    ai: AiUi,
    hasApiKey: Boolean,
    askLimit: Int,
    asksToday: Int,
    popularTags: List<String>,
    onPickExample: (String) -> Unit,
    onAskAgain: (String) -> Unit,
    onOpenDetail: (String) -> Unit,
    onOpenSettings: () -> Unit
) {
    val colors = LocalVaultColors.current
    val speaker = com.secondmind.app.ui.components.rememberAnswerSpeaker()
    val examples = remember(popularTags) {
        buildList {
            popularTags.firstOrNull()?.let { add("What did I save about $it?") }
            add("Which app or tool did I save for editing videos?")
            add("Songs or sounds I saved for reels?")
            add("Mera kaunsa save travel ke liye tha?")
        }
    }

    // Reversed: the newest content sits right above the input bar, where the thumb is.
    LazyColumn(
        reverseLayout = true,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item(key = "budget") {
            Text(
                "AI questions today: $asksToday of $askLimit. Normal search never uses tokens.",
                color = colors.text2,
                fontSize = 11.5.sp,
                lineHeight = 16.sp
            )
        }

        item(key = "state") {
            AnimatedContent(
                targetState = ai,
                transitionSpec = {
                    (fadeIn(tween(Motion.Medium, delayMillis = 60)) +
                        expandVertically(tween(Motion.Medium, easing = Motion.Emphasized))) togetherWith
                        fadeOut(tween(Motion.Quick))
                },
                contentKey = { it::class },
                label = "aiState"
            ) { state ->
                when (state) {
                    AiUi.Idle -> Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(24.dp))
                                .background(colors.card)
                                .border(1.dp, colors.ai.copy(alpha = 0.45f), RoundedCornerShape(24.dp))
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = colors.aiText, modifier = Modifier.size(20.dp))
                                Text("Ask your vault", color = colors.text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                            }
                            Text(
                                "Say what you needed, in your own words. Snag reads your saved items and tells you which one it was.",
                                color = colors.text2,
                                fontSize = 13.sp,
                                lineHeight = 19.sp
                            )
                        }
                        if (!hasApiKey) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(colors.ai.copy(alpha = 0.12f))
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    "AI mode needs your free Gemini key, or the free backup AI. Normal search works without either.",
                                    color = colors.text,
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp
                                )
                                PillButton("Open Settings", filled = true) { onOpenSettings() }
                            }
                        }
                        Text("Try asking", color = colors.text2, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Column {
                            examples.forEach { example -> PromptRow(example) { onPickExample(example) } }
                        }
                    }

                    AiUi.Loading -> AiLoadingCard()

                    is AiUi.Answer -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(24.dp))
                                .background(colors.card)
                                .border(1.dp, colors.ai.copy(alpha = 0.6f), RoundedCornerShape(24.dp))
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = colors.aiText, modifier = Modifier.size(16.dp))
                                Text("AI answer", color = colors.aiText, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Text(state.question, color = colors.text2, fontSize = 12.5.sp, maxLines = 2)
                            Text(state.answer.answer, color = colors.text, fontSize = 15.5.sp, lineHeight = 23.sp)
                            // A new answer (or leaving this screen) must not keep talking.
                            DisposableEffect(state.answer) { onDispose { speaker.stop() } }
                            ListenPill(speaking = speaker.speaking) { speaker.toggle(state.answer.answer) }

                            val picked = state.answer.itemIds.mapNotNull { id -> allItems.firstOrNull { it.item.id == id } }
                            if (picked.isNotEmpty()) {
                                Text("From your saves", color = colors.text2, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    picked.forEach { w -> SavedRow(w) { onOpenDetail(w.item.id) } }
                                }
                            }
                            val a = state.answer
                            val viaBackup = a.provider != "Gemini"
                            Text(
                                text = (if (viaBackup && !a.fromCache) "Answered by backup AI · " else "") + when {
                                    a.fromCache -> "Saved answer from earlier · no tokens used"
                                    a.indexMode && a.considered < a.total ->
                                        "Looked through ${a.considered} of ${a.total} saves (titles and tags) · about ${tokenLabel(a.tokens)} tokens"
                                    a.indexMode ->
                                        "Looked through all ${a.total} saves (titles and tags) · about ${tokenLabel(a.tokens)} tokens"
                                    a.considered >= a.total ->
                                        "Read all ${a.total} saves · about ${tokenLabel(a.tokens)} tokens"
                                    else ->
                                        "Read the closest ${a.considered} of ${a.total} saves · about ${tokenLabel(a.tokens)} tokens"
                                },
                                color = colors.text2,
                                fontSize = 11.sp
                            )
                            if (a.fromCache || a.itemIds.isEmpty()) {
                                PillButton("Ask again", filled = false) { onAskAgain(state.question) }
                                Text("Asks the AI fresh and uses one of today's AI questions.", color = colors.text2, fontSize = 11.sp)
                            }
                        }
                    }

                    is AiUi.Failure -> Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(colors.rec.copy(alpha = 0.10f))
                            .border(1.dp, colors.rec.copy(alpha = 0.35f), RoundedCornerShape(20.dp))
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(state.message, color = colors.text, fontSize = 13.sp, lineHeight = 19.sp)
                        if (state.kind == AiSearchException.Kind.NO_KEY || state.kind == AiSearchException.Kind.DAILY_CAP) {
                            PillButton("Open Settings", filled = false) { onOpenSettings() }
                        }
                    }
                }
            }
        }

    }
}

@Composable
private fun SavedRow(w: VaultItemWithLinks, onClick: () -> Unit) {
    val colors = LocalVaultColors.current
    val accent = categoryColor(w.item.category)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .bounceClick(0.97f) { onClick() }
            .clip(RoundedCornerShape(16.dp))
            .background(colors.elev)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier.size(38.dp).clip(CircleShape).background(accent.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(categoryIcon(w.item.category), contentDescription = null, tint = accent, modifier = Modifier.size(19.dp))
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(w.item.title, color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(
                w.item.summary.ifBlank { VaultCategories.shortLabel(w.item.category) },
                color = colors.text2,
                fontSize = 12.sp,
                maxLines = 1
            )
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = colors.text2, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun AiLoadingCard() {
    val colors = LocalVaultColors.current
    val pulse by rememberInfiniteTransition(label = "aiPulse").animateFloat(
        initialValue = 0.35f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(tween(850), RepeatMode.Reverse),
        label = "aiPulseValue"
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(colors.card)
            .border(1.dp, colors.ai.copy(alpha = 0.45f), RoundedCornerShape(24.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = colors.aiText, modifier = Modifier.size(16.dp))
            Text("Reading your saves…", color = colors.text2, fontSize = 13.sp)
        }
        listOf(1f, 0.92f, 0.6f).forEach { w ->
            Box(
                modifier = Modifier
                    .fillMaxWidth(w)
                    .height(12.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(colors.elev.copy(alpha = pulse))
            )
        }
    }
}
