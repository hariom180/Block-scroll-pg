package com.secondmind.app.ui.vault

import androidx.compose.foundation.background
import com.secondmind.app.ui.components.staggerIn
import com.secondmind.app.ui.components.bounceClick
import com.secondmind.app.ui.components.animatedColor
import com.secondmind.app.ui.components.PopSwap
import com.secondmind.app.ui.components.Motion
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.animation.togetherWith
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedContent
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.ui.input.nestedscroll.nestedScroll
import com.secondmind.app.ui.components.rememberScrollChrome
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.painterResource
import com.secondmind.app.R
import com.secondmind.app.ui.components.navBarBottom
import com.secondmind.app.data.local.ItemStatus
import com.secondmind.app.data.local.LayoutPreference
import com.secondmind.app.data.local.VaultCategories
import com.secondmind.app.data.local.VaultItemWithLinks
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.ui.graphics.vector.ImageVector
import com.secondmind.app.data.art.ArtEntry
import com.secondmind.app.data.art.LinkArt
import com.secondmind.app.data.art.MediaEntry
import com.secondmind.app.data.art.MediaKind
import com.secondmind.app.data.art.MediaShelf
import com.secondmind.app.data.movies.MovieInfo
import com.secondmind.app.ui.library.MediaCell
import com.secondmind.app.ui.library.kindIcon
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import com.secondmind.app.ui.components.GridVaultCard
import com.secondmind.app.ui.components.ResearchingShimmerCard
import com.secondmind.app.ui.components.SmartActionCard
import com.secondmind.app.ui.components.openExternalUrl
import com.secondmind.app.ui.theme.LocalVaultColors
import com.secondmind.app.ui.theme.categoryColor

@Composable
fun VaultScreen(
    items: List<VaultItemWithLinks>,
    layout: LayoutPreference,
    onToggleLayout: () -> Unit,
    onToggleTheme: () -> Unit,
    onOpenDetail: (String) -> Unit,
    onTogglePin: (String, Boolean) -> Unit,
    onOpenSettings: () -> Unit,
    onQuickAdd: () -> Unit,
    media: List<MediaEntry> = emptyList(),
    movieInfo: Map<String, MovieInfo> = emptyMap(),
    artCache: Map<String, ArtEntry> = emptyMap(),
    onOpenSearch: () -> Unit = {},
    onOpenMedia: (String) -> Unit = {},
    onOpenLibrary: (MediaKind) -> Unit = {},
    onChromeVisible: (Boolean) -> Unit = {}
) {
    val colors = LocalVaultColors.current
    val context = LocalContext.current
    var selectedCategory by rememberSaveable { mutableStateOf<String?>(null) }

    val researchingItems = items.filter { it.item.status == ItemStatus.RESEARCHING || it.item.status == ItemStatus.PENDING }
    val readyItems = items.filter { it.item.status != ItemStatus.RESEARCHING && it.item.status != ItemStatus.PENDING }
    val filteredItems = if (selectedCategory == null) readyItems else readyItems.filter { it.item.category == selectedCategory }

    // Home, top to bottom: pinned saves, the shelves with pictures (films, songs, apps, projects), recent saves, earlier saves.
    val shelfKinds = when (selectedCategory) {
        null -> listOf(MediaKind.MOVIE, MediaKind.SONG, MediaKind.APP, MediaKind.REPO)
        VaultCategories.MOVIE -> listOf(MediaKind.MOVIE)
        VaultCategories.SONG -> listOf(MediaKind.SONG)
        VaultCategories.APP -> listOf(MediaKind.APP)
        else -> emptyList()
    }.filter { kind -> media.any { it.kind == kind } }
    val rows = remember(filteredItems, shelfKinds) {
        val sections = HomeSections.of(filteredItems)
        buildList<HomeRow> {
            fun part(id: String, title: String, hint: String, icon: ImageVector, list: List<VaultItemWithLinks>) {
                if (list.isEmpty()) return
                add(HomeRow.Header(id, title, hint, list.size, icon))
                list.forEach { add(HomeRow.Card(it)) }
            }
            part("pinned", "Pinned", "Kept at the top", Icons.Rounded.Bookmark, sections.pinned)
            shelfKinds.forEach { add(HomeRow.Shelf(it)) }
            part("recent", "Recent", "Newest saves", Icons.Rounded.Schedule, sections.recent)
            part("earlier", "Earlier", "Everything older", Icons.Rounded.Inventory2, sections.earlier)
        }
    }

    val mode = when {
        filteredItems.isEmpty() && researchingItems.isEmpty() -> VaultMode.EMPTY
        layout == LayoutPreference.RICH_LIST -> VaultMode.LIST
        else -> VaultMode.GRID
    }

    // Scrolling down hides the top bars (title, search, filters) and the bottom bar; pulling back a little shows them again.
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    val chrome = rememberScrollChrome()
    val atTop by remember(mode) {
        derivedStateOf {
            when (mode) {
                VaultMode.LIST -> listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < 24
                VaultMode.GRID -> gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset < 24
                VaultMode.EMPTY -> true
            }
        }
    }
    val barsVisible = atTop || chrome.visible
    LaunchedEffect(barsVisible) { onChromeVisible(barsVisible) }
    // Leaving Home (another tab, an opened save) always gives the bottom bar back.
    DisposableEffect(Unit) { onDispose { onChromeVisible(true) } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .statusBarsPadding()
            .nestedScroll(chrome.connection)
    ) {
      AnimatedVisibility(
        visible = barsVisible,
        enter = expandVertically(tween(Motion.Medium, easing = Motion.Emphasized)) + fadeIn(tween(Motion.Medium)),
        exit = shrinkVertically(tween(Motion.Medium, easing = Motion.EmphasizedAccelerate)) + fadeOut(tween(Motion.Quick))
      ) {
       Column {
        // Top bar: Snag mark and wordmark on the left; layout, theme and Settings buttons on the right.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        painter = painterResource(R.drawable.ic_snag_mark),
                        contentDescription = null,
                        tint = colors.text,
                        modifier = Modifier.size(30.dp)
                    )
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = "Snag",
                            color = colors.text,
                            fontSize = 21.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.5).sp
                        )
                        Box(
                            modifier = Modifier
                                .padding(start = 3.dp, bottom = 5.dp)
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFC8F93B))
                        )
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                val statusSub = if (researchingItems.isNotEmpty()) {
                    "${items.size} saves · ${researchingItems.size} researching"
                } else {
                    "${items.size} saves in vault"
                }
                Text(statusSub, color = colors.text2, fontSize = 12.sp)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TopButton(onToggleLayout) {
                    PopSwap(targetState = layout) { current ->
                        Icon(
                            imageVector = if (current == LayoutPreference.RICH_LIST) Icons.Rounded.GridView else Icons.Rounded.ViewAgenda,
                            contentDescription = "Toggle Layout",
                            tint = colors.text,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
                TopButton(onToggleTheme) {
                    PopSwap(targetState = colors.isDark) { dark ->
                        Icon(
                            imageVector = if (dark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                            contentDescription = "Toggle Theme",
                            tint = colors.text,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
                TopButton(onOpenSettings) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = "Settings",
                        tint = colors.text,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // A search bar that opens the Search tab.
        Row(
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .padding(bottom = 12.dp)
                .bounceClick(0.98f) { onOpenSearch() }
                .fillMaxWidth()
                .height(46.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(colors.card)
                .border(1.dp, colors.border, RoundedCornerShape(999.dp))
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(Icons.Rounded.Search, contentDescription = null, tint = colors.text2, modifier = Modifier.size(19.dp))
            Text("Search your saves or ask AI", color = colors.text2, fontSize = 14.sp)
        }

        // Scrollable Category Filter Chips
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(bottom = 12.dp)
        ) {
            item {
                val active = selectedCategory == null
                Box(
                    modifier = Modifier
                        .bounceClick(0.93f) { selectedCategory = null }
                        .clip(RoundedCornerShape(999.dp))
                        .background(animatedColor(if (active) colors.pop else colors.card))
                        .border(1.dp, animatedColor(if (active) colors.pop else colors.border), RoundedCornerShape(999.dp))
                        .padding(horizontal = 16.dp, vertical = 9.dp)
                ) {
                    Text(
                        text = "All",
                        color = animatedColor(if (active) colors.onPop else colors.text),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            items(VaultCategories.all) { cat ->
                val active = selectedCategory == cat
                val dot = categoryColor(cat)
                Row(
                    modifier = Modifier
                        .bounceClick(0.93f) { selectedCategory = if (active) null else cat }
                        .clip(RoundedCornerShape(999.dp))
                        .background(animatedColor(if (active) colors.pop else colors.card))
                        .border(1.dp, animatedColor(if (active) colors.pop else colors.border), RoundedCornerShape(999.dp))
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(animatedColor(if (active) colors.onPop else dot)))
                    Text(
                        text = VaultCategories.shortLabel(cat),
                        color = animatedColor(if (active) colors.onPop else colors.text),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

       }
      }

        // Empty state, list and grid cross-fade into each other; cards slide to their new places.
        AnimatedContent(
            targetState = mode,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                fadeIn(tween(Motion.Medium, delayMillis = 60)) togetherWith fadeOut(tween(Motion.Short))
            },
            label = "vaultContent"
        ) { current ->
            when (current) {
                VaultMode.EMPTY -> {
                    Box(modifier = Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = if (selectedCategory == null) "Your vault is empty" else "No saves in ${VaultCategories.shortLabel(selectedCategory!!)}",
                                color = colors.text,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Share any YouTube Short, Instagram Reel, or Screenshot — or tap + to save right now.",
                                color = colors.text2,
                                fontSize = 13.5.sp
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Box(
                                modifier = Modifier
                                    .bounceClick(0.94f) { onQuickAdd() }
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(colors.pop)
                                    .padding(horizontal = 20.dp, vertical = 12.dp)
                            ) {
                                Text("+ Add First Save", color = colors.onPop, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                VaultMode.LIST -> {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 120.dp + navBarBottom()),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        itemsIndexed(researchingItems, key = { _, r -> r.item.id }) { index, r ->
                            ResearchingShimmerCard(
                                platform = r.item.sourcePlatform,
                                modifier = Modifier
                                    .animateItem()
                                    .staggerIn(r.item.id, index)
                                    .bounceClick(0.98f) { onOpenDetail(r.item.id) }
                            )
                        }
                        itemsIndexed(rows, key = { _, row -> row.key }) { index, row ->
                            when (row) {
                                is HomeRow.Shelf -> MediaShelfRow(
                                    kind = row.kind,
                                    entries = MediaShelf.of(media, row.kind),
                                    onOpen = onOpenMedia,
                                    onSeeAll = { onOpenLibrary(row.kind) },
                                    modifier = Modifier.animateItem()
                                )
                                is HomeRow.Header -> SectionHeader(row, Modifier.animateItem())
                                is HomeRow.Card -> SmartActionCard(
                                    wrapper = row.wrapper,
                                    art = LinkArt.forItem(row.wrapper, movieInfo, artCache),
                                    modifier = Modifier
                                        .animateItem()
                                        .staggerIn(row.wrapper.item.id, researchingItems.size + index),
                                    onCardClick = { onOpenDetail(row.wrapper.item.id) },
                                    onPrimaryClick = {
                                        if (row.wrapper.links.size > 1) onOpenDetail(row.wrapper.item.id)
                                        else openExternalUrl(context, row.wrapper.item.primaryUrl.ifBlank { row.wrapper.item.sourceUrl })
                                    },
                                    onSourceClick = { openExternalUrl(context, row.wrapper.item.sourceUrl) },
                                    onTogglePin = { onTogglePin(row.wrapper.item.id, row.wrapper.item.isPinned) },
                                    onOpenSettings = onOpenSettings
                                )
                            }
                        }
                    }
                }

                VaultMode.GRID -> {
                    // 2-Column Visual Bento Grid (with 120.dp bottom padding so FAB never overlaps!)
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        state = gridState,
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 120.dp + navBarBottom()),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        gridItemsIndexed(researchingItems, key = { _, r -> r.item.id }, span = { _, _ -> GridItemSpan(2) }) { index, r ->
                            ResearchingShimmerCard(
                                platform = r.item.sourcePlatform,
                                modifier = Modifier
                                    .animateItem()
                                    .staggerIn(r.item.id, index)
                                    .bounceClick(0.98f) { onOpenDetail(r.item.id) }
                            )
                        }
                        gridItemsIndexed(
                            rows,
                            key = { _, row -> row.key },
                            span = { _, row -> if (row is HomeRow.Card) GridItemSpan(1) else GridItemSpan(2) }
                        ) { index, row ->
                            when (row) {
                                is HomeRow.Shelf -> MediaShelfRow(
                                    kind = row.kind,
                                    entries = MediaShelf.of(media, row.kind),
                                    onOpen = onOpenMedia,
                                    onSeeAll = { onOpenLibrary(row.kind) },
                                    modifier = Modifier.animateItem()
                                )
                                is HomeRow.Header -> SectionHeader(row, Modifier.animateItem())
                                is HomeRow.Card -> GridVaultCard(
                                    wrapper = row.wrapper,
                                    art = LinkArt.forItem(row.wrapper, movieInfo, artCache),
                                    modifier = Modifier
                                        .animateItem()
                                        .staggerIn(row.wrapper.item.id, researchingItems.size + index),
                                    onCardClick = { onOpenDetail(row.wrapper.item.id) },
                                    onPrimaryClick = {
                                        if (row.wrapper.links.size > 1) onOpenDetail(row.wrapper.item.id)
                                        else openExternalUrl(context, row.wrapper.item.primaryUrl.ifBlank { row.wrapper.item.sourceUrl })
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private enum class VaultMode { EMPTY, LIST, GRID }

/** What the Home list shows, top to bottom: each part's heading followed by its saves, with the picture shelves between them. */
private sealed interface HomeRow {
    val key: String

    data class Shelf(val kind: MediaKind) : HomeRow {
        override val key: String get() = "shelf-${kind.name}"
    }

    data class Header(val id: String, val title: String, val hint: String, val count: Int, val icon: ImageVector) : HomeRow {
        override val key: String get() = "section-$id"
    }

    data class Card(val wrapper: VaultItemWithLinks) : HomeRow {
        override val key: String get() = wrapper.item.id
    }
}

@Composable
private fun SectionHeader(header: HomeRow.Header, modifier: Modifier = Modifier) {
    val colors = LocalVaultColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 2.dp, end = 2.dp, top = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = header.icon,
            contentDescription = null,
            tint = if (header.id == "pinned") colors.pop else colors.text2,
            modifier = Modifier.size(18.dp)
        )
        Text(header.title, color = colors.text, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.3).sp)
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(colors.elev)
                .padding(horizontal = 8.dp, vertical = 2.dp)
        ) {
            Text("${header.count}", color = colors.text2, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(modifier = Modifier.weight(1f))
        Text(header.hint, color = colors.text2, fontSize = 11.5.sp)
    }
}

@Composable
private fun TopButton(onClick: () -> Unit, content: @Composable () -> Unit) {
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
        content()
    }
}

/** One shelf of pictures on Home: posters, covers, icons. Tap a picture for its sheet; "See all" opens the Library there. */
@Composable
private fun MediaShelfRow(
    kind: MediaKind,
    entries: List<MediaEntry>,
    onOpen: (String) -> Unit,
    onSeeAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalVaultColors.current
    val width = when (kind) {
        MediaKind.MOVIE -> 104.dp
        MediaKind.SONG -> 124.dp
        else -> 72.dp
    }
    Column(modifier = modifier.fillMaxWidth().padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(kindIcon(kind), contentDescription = null, tint = colors.text2, modifier = Modifier.size(18.dp))
            Text(kind.label, color = colors.text, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.3).sp)
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(colors.elev)
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text("${entries.size}", color = colors.text2, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(modifier = Modifier.weight(1f))
            Row(
                modifier = Modifier.bounceClick(0.94f) { onSeeAll() },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("See all", color = colors.aiText, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = colors.aiText, modifier = Modifier.size(16.dp))
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(entries.take(12), key = { it.id }) { entry ->
                MediaCell(
                    entry = entry,
                    modifier = Modifier.width(width).bounceClick(0.95f) { onOpen(entry.id) },
                    showSubtitle = kind == MediaKind.SONG || kind == MediaKind.MOVIE
                )
            }
        }
    }
}
