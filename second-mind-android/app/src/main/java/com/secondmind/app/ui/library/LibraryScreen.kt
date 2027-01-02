package com.secondmind.app.ui.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NorthEast
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.ui.input.nestedscroll.nestedScroll
import com.secondmind.app.ui.components.rememberScrollChrome
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.secondmind.app.data.art.MediaEntry
import com.secondmind.app.data.art.MediaKind
import com.secondmind.app.data.remote.SearchLinks
import com.secondmind.app.data.search.LinkTypes
import com.secondmind.app.ui.components.ArtTile
import com.secondmind.app.ui.components.Motion
import com.secondmind.app.ui.components.bounceClick
import com.secondmind.app.ui.components.navBarBottom
import com.secondmind.app.ui.components.openExternalUrl
import com.secondmind.app.ui.theme.LocalVaultColors

fun kindIcon(kind: MediaKind): ImageVector = when (kind) {
    MediaKind.MOVIE -> Icons.Rounded.Movie
    MediaKind.SONG -> Icons.Rounded.MusicNote
    MediaKind.APP -> Icons.Rounded.Android
    MediaKind.REPO -> Icons.Rounded.Code
    MediaKind.SITE -> Icons.Rounded.Language
}

/**
 * Everything saved that has a face, in one place: films with their posters, songs with their covers, apps with their
 * icons, GitHub projects with their owner's picture and sites with their icon. Tap one to open it.
 */
@Composable
fun LibraryScreen(
    media: List<MediaEntry>,
    kind: MediaKind,
    onKind: (MediaKind) -> Unit,
    fetching: Boolean,
    onRefresh: () -> Unit,
    onSelect: (String) -> Unit,
    onChromeVisible: (Boolean) -> Unit = {}
) {
    val colors = LocalVaultColors.current
    val shown = media.filter { it.kind == kind }

    // Scrolling down hides the title and the kind chips and the bottom bar; pulling back a little shows them again.
    val gridState = remember(kind) { LazyGridState() }
    val chrome = rememberScrollChrome()
    val atTop by remember(kind) {
        derivedStateOf { gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset < 24 }
    }
    val barsVisible = atTop || chrome.visible
    LaunchedEffect(barsVisible) { onChromeVisible(barsVisible) }
    DisposableEffect(Unit) { onDispose { onChromeVisible(true) } }

    Column(modifier = Modifier.fillMaxSize().background(colors.canvas).statusBarsPadding().nestedScroll(chrome.connection)) {
      AnimatedVisibility(
        visible = barsVisible,
        enter = expandVertically(tween(Motion.Medium, easing = Motion.Emphasized)) + fadeIn(tween(Motion.Medium)),
        exit = shrinkVertically(tween(Motion.Medium, easing = Motion.EmphasizedAccelerate)) + fadeOut(tween(Motion.Quick))
      ) {
       Column {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Library", color = colors.text, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp)
                Text(
                    text = if (fetching) "Getting pictures…" else "${media.size} things from your saves",
                    color = if (fetching) colors.aiText else colors.text2,
                    fontSize = 12.sp
                )
            }
            Box(
                modifier = Modifier
                    .bounceClick(0.88f) { onRefresh() }
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(colors.card)
                    .border(1.dp, colors.border, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Look for pictures again", tint = colors.text, modifier = Modifier.size(19.dp))
            }
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(bottom = 12.dp)
        ) {
            items(MediaKind.values().toList()) { k ->
                val active = k == kind
                val count = media.count { it.kind == k }
                Row(
                    modifier = Modifier
                        .bounceClick(0.93f) { onKind(k) }
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (active) colors.pop else colors.card)
                        .border(1.dp, if (active) colors.pop else colors.border, RoundedCornerShape(999.dp))
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(kindIcon(k), contentDescription = null, tint = if (active) colors.onPop else colors.text2, modifier = Modifier.size(15.dp))
                    Text(
                        text = "${k.label} · $count",
                        color = if (active) colors.onPop else colors.text,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

       }
      }

        if (shown.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(kindIcon(kind), contentDescription = null, tint = colors.text2, modifier = Modifier.size(42.dp))
                    Text("No ${kind.label.lowercase()} yet", color = colors.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text(
                        text = emptyHint(kind),
                        color = colors.text2,
                        fontSize = 13.5.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            val columns = when (kind) {
                MediaKind.MOVIE -> 3
                MediaKind.SONG -> 2
                else -> 4
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                state = gridState,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp + navBarBottom()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(shown, key = { it.id }) { entry ->
                    MediaCell(entry, Modifier.bounceClick(0.95f) { onSelect(entry.id) })
                }
            }
        }
    }
}

private fun emptyHint(kind: MediaKind): String = when (kind) {
    MediaKind.MOVIE -> "Save a reel or video that names films or shows. They appear here with their posters."
    MediaKind.SONG -> "Save a song from a reel. It appears here with its cover and a direct YouTube link."
    MediaKind.APP -> "Save an app from a video. It appears here with its Play Store icon."
    MediaKind.REPO -> "Save a video that shows a GitHub project. It appears here."
    MediaKind.SITE -> "Websites and tools you save appear here with their icon."
}

/** The picture of one entry (a tall poster for films, a square for the rest) with its name and one line under it. */
@Composable
fun MediaCell(entry: MediaEntry, modifier: Modifier = Modifier, showSubtitle: Boolean = true) {
    val colors = LocalVaultColors.current
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        MediaCover(entry, Modifier.fillMaxWidth(), showPin = true)
        Text(
            text = entry.name,
            color = colors.text,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 16.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (showSubtitle && entry.subtitle.isNotBlank()) {
            Text(entry.subtitle, color = colors.text2, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Just the picture: 2:3 for a film, square for everything else; the corner shows a pin when the save is pinned. */
@Composable
fun MediaCover(entry: MediaEntry, modifier: Modifier = Modifier, showPin: Boolean = false, corner: Dp = 16.dp) {
    val colors = LocalVaultColors.current
    val ratio = if (entry.kind == MediaKind.MOVIE) 2f / 3f else 1f
    val radius = if (entry.kind == MediaKind.APP || entry.kind == MediaKind.REPO || entry.kind == MediaKind.SITE) corner + 4.dp else corner
    Box(modifier = modifier.aspectRatio(ratio)) {
        ArtTile(entry.imageUrl, entry.name, Modifier.fillMaxSize(), corner = radius, fontSize = 26)
        if (showPin && entry.pinned) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.6f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Bookmark, contentDescription = "Pinned", tint = colors.pop, modifier = Modifier.size(13.dp))
            }
        }
    }
}

/**
 * The sheet that opens for one entry: its picture, what it is, and the right buttons for its kind
 * (IMDb page and trailer for a film, the YouTube video for a song, the Play Store page for an app, ...).
 */
@Composable
fun MediaSheetHost(
    entry: MediaEntry?,
    onDismiss: () -> Unit,
    onOpenSave: (String) -> Unit,
    onTogglePin: (String, Boolean) -> Unit
) {
    // Keeps the sheet's content while it slides away.
    val last = remember { arrayOfNulls<MediaEntry>(1) }
    if (entry != null) last[0] = entry
    Box(modifier = Modifier.fillMaxSize()) {
        AnimatedVisibility(visible = entry != null, enter = fadeIn(tween(Motion.Medium)), exit = fadeOut(tween(Motion.Short))) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onDismiss() }
            )
        }
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            AnimatedVisibility(
                visible = entry != null,
                enter = slideInVertically(tween(Motion.Long, easing = Motion.Emphasized)) { it } + fadeIn(tween(Motion.Medium)),
                exit = slideOutVertically(tween(Motion.Medium, easing = Motion.EmphasizedAccelerate)) { it } + fadeOut(tween(Motion.Quick))
            ) {
                last[0]?.let { e ->
                    MediaSheet(e, onOpenSave = { onOpenSave(e.itemId) }, onTogglePin = { onTogglePin(e.itemId, e.pinned) })
                }
            }
        }
    }
}

@Composable
private fun MediaSheet(entry: MediaEntry, onOpenSave: () -> Unit, onTogglePin: () -> Unit) {
    val colors = LocalVaultColors.current
    val context = LocalContext.current
    val topShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    val isVideo = LinkTypes.isYoutubeVideo(entry.openUrl)
    val primary = when (entry.kind) {
        MediaKind.MOVIE -> "Open movie page"
        MediaKind.SONG -> if (isVideo) "Play on YouTube" else "Search on YouTube"
        MediaKind.APP -> "Open in Play Store"
        MediaKind.REPO -> "Open on GitHub"
        MediaKind.SITE -> "Open site"
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(topShape)
            .background(colors.sheet)
            .border(1.dp, colors.border, topShape)
            // A tap inside the sheet must not reach the dimmed area behind it.
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { }
            .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 20.dp)
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .width(40.dp)
                .height(4.dp)
                .clip(CircleShape)
                .background(colors.border)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            MediaCover(entry, Modifier.width(if (entry.kind == MediaKind.MOVIE) 112.dp else 96.dp), corner = 14.dp)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(entry.kind.single.uppercase(), color = colors.aiText, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)
                Text(
                    text = entry.name,
                    color = colors.text,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.4).sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                if (entry.subtitle.isNotBlank()) {
                    Text(entry.subtitle, color = colors.text2, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
                }
                Text("From: ${entry.saveTitle}", color = colors.text2, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        Row(
            modifier = Modifier
                .bounceClick(0.97f) { openExternalUrl(context, entry.openUrl) }
                .fillMaxWidth()
                .clip(RoundedCornerShape(999.dp))
                .background(colors.pop)
                .padding(vertical = 14.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(primary, color = colors.onPop, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.width(6.dp))
            Icon(Icons.Rounded.NorthEast, contentDescription = null, tint = colors.onPop, modifier = Modifier.size(16.dp))
        }

        when (entry.kind) {
            MediaKind.MOVIE -> {
                val year = entry.subtitle.take(4).takeIf { it.length == 4 && it.all { c -> c.isDigit() } }.orEmpty()
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SheetButton("Trailer", Icons.Rounded.PlayArrow, Modifier.weight(1f)) { openExternalUrl(context, SearchLinks.trailer(entry.name, year)) }
                    SheetButton("Reviews", Icons.Rounded.Star, Modifier.weight(1f)) { openExternalUrl(context, SearchLinks.reviews(entry.name, year)) }
                    SheetButton("Watch", Icons.Rounded.Search, Modifier.weight(1f)) { openExternalUrl(context, SearchLinks.whereToWatch(entry.name)) }
                }
            }
            MediaKind.SONG -> {
                val query = (entry.name + " " + entry.subtitle).trim()
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SheetButton("Spotify", Icons.Rounded.MusicNote, Modifier.weight(1f)) { openExternalUrl(context, SearchLinks.spotify(query)) }
                    SheetButton("Lyrics", Icons.Rounded.Search, Modifier.weight(1f)) { openExternalUrl(context, SearchLinks.google("$query lyrics")) }
                }
            }
            else -> Unit
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SheetButton("Open save", Icons.Rounded.NorthEast, Modifier.weight(1f)) { onOpenSave() }
            SheetButton(
                text = if (entry.pinned) "Pinned" else "Pin save",
                icon = if (entry.pinned) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                modifier = Modifier.weight(1f),
                highlight = entry.pinned
            ) { onTogglePin() }
        }
    }
}

@Composable
private fun SheetButton(
    text: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    highlight: Boolean = false,
    onClick: () -> Unit
) {
    val colors = LocalVaultColors.current
    Row(
        modifier = modifier
            .bounceClick(0.95f) { onClick() }
            .clip(RoundedCornerShape(16.dp))
            .background(colors.elev)
            .border(1.dp, if (highlight) colors.pop else colors.border, RoundedCornerShape(16.dp))
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = if (highlight) colors.pop else colors.text, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(text, color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}
