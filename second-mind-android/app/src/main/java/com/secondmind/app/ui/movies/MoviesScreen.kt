package com.secondmind.app.ui.movies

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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.NorthEast
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.secondmind.app.data.local.VaultCategories
import com.secondmind.app.data.movies.MovieEntry
import com.secondmind.app.data.remote.SearchLinks
import com.secondmind.app.ui.components.Motion
import com.secondmind.app.ui.components.bounceClick
import com.secondmind.app.ui.components.navBarBottom
import com.secondmind.app.ui.components.openExternalUrl
import com.secondmind.app.ui.theme.LocalVaultColors
import com.secondmind.app.ui.theme.categoryColor

/**
 * Every saved film and show as a poster wall. Tap a poster to see what it is and open its page, trailer or reviews.
 * The poster is the film's own (Wikipedia's info box); a film without one shows its name on a coloured tile.
 */
@Composable
fun MoviesScreen(
    movies: List<MovieEntry>,
    fetching: Boolean,
    selectedKey: String?,
    onSelect: (String?) -> Unit,
    onBack: () -> Unit,
    onOpenSave: (String) -> Unit,
    onTogglePin: (String, Boolean) -> Unit
) {
    val colors = LocalVaultColors.current
    var onlyPinned by rememberSaveable { mutableStateOf(false) }
    val pinnedCount = movies.count { it.pinned }
    val shown = if (onlyPinned && pinnedCount > 0) movies.filter { it.pinned } else movies
    val selected = movies.firstOrNull { it.key == selectedKey }
    // Keeps the sheet's content while it slides away.
    val lastSelected = remember { arrayOfNulls<MovieEntry>(1) }
    if (selected != null) lastSelected[0] = selected

    Box(modifier = Modifier.fillMaxSize().background(colors.canvas)) {
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .bounceClick(0.88f) { onBack() }
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(colors.card)
                        .border(1.dp, colors.border, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.ArrowBack, contentDescription = "Back", tint = colors.text, modifier = Modifier.size(19.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Movies", color = colors.text, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp)
                    val withPoster = movies.count { it.posterUrl.isNotBlank() }
                    Text(
                        text = if (fetching) "Getting posters…" else "${movies.size} saved · $withPoster with posters",
                        color = if (fetching) colors.aiText else colors.text2,
                        fontSize = 12.sp
                    )
                }
            }

            if (movies.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(bottom = 12.dp)
                ) {
                    item { FilterChip("All · ${movies.size}", !onlyPinned) { onlyPinned = false } }
                    item { FilterChip("Pinned · $pinnedCount", onlyPinned && pinnedCount > 0) { onlyPinned = true } }
                }
            }

            if (shown.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Rounded.Movie, contentDescription = null, tint = categoryColor(VaultCategories.MOVIE), modifier = Modifier.size(42.dp))
                        Text("No movies saved yet", color = colors.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text(
                            text = "Save a reel or video that names films or shows. They appear here with their posters.",
                            color = colors.text2,
                            fontSize = 13.5.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp + navBarBottom()),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(shown, key = { it.key }) { movie ->
                        Column(
                            modifier = Modifier.bounceClick(0.95f) { onSelect(movie.key) },
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            PosterTile(movie, Modifier.fillMaxWidth(), showPin = true)
                            Text(
                                text = movie.name,
                                color = colors.text,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                lineHeight = 16.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (movie.year.isNotBlank()) {
                                Text(movie.year, color = colors.text2, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }

        // Dim the wall behind the sheet; a tap outside the sheet closes it.
        AnimatedVisibility(visible = selected != null, enter = fadeIn(tween(Motion.Medium)), exit = fadeOut(tween(Motion.Short))) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onSelect(null) }
            )
        }
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            AnimatedVisibility(
                visible = selected != null,
                enter = slideInVertically(tween(Motion.Long, easing = Motion.Emphasized)) { it } + fadeIn(tween(Motion.Medium)),
                exit = slideOutVertically(tween(Motion.Medium, easing = Motion.EmphasizedAccelerate)) { it } + fadeOut(tween(Motion.Quick))
            ) {
                lastSelected[0]?.let { movie ->
                    MovieSheet(
                        movie = movie,
                        onOpenSave = { onOpenSave(movie.itemId) },
                        onTogglePin = { onTogglePin(movie.itemId, movie.pinned) }
                    )
                }
            }
        }
    }
}

@Composable
private fun FilterChip(text: String, active: Boolean, onClick: () -> Unit) {
    val colors = LocalVaultColors.current
    Box(
        modifier = Modifier
            .bounceClick(0.93f) { onClick() }
            .clip(RoundedCornerShape(999.dp))
            .background(if (active) colors.pop else colors.card)
            .border(1.dp, if (active) colors.pop else colors.border, RoundedCornerShape(999.dp))
            .padding(horizontal = 16.dp, vertical = 9.dp)
    ) {
        Text(text, color = if (active) colors.onPop else colors.text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

/** A 2:3 poster. The name tile sits underneath, so a poster that fails to load still leaves something readable. */
@Composable
fun PosterTile(movie: MovieEntry, modifier: Modifier = Modifier, showPin: Boolean = false, corner: Dp = 16.dp) {
    val colors = LocalVaultColors.current
    val accent = categoryColor(VaultCategories.MOVIE)
    val shape = RoundedCornerShape(corner)
    Box(
        modifier = modifier
            .aspectRatio(2f / 3f)
            .clip(shape)
            .background(accent.copy(alpha = if (colors.isDark) 0.16f else 0.18f))
            .border(1.dp, colors.border, shape),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(Icons.Rounded.Movie, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
            Text(
                text = movie.name,
                color = colors.text,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (movie.posterUrl.isNotBlank()) {
            AsyncImage(
                model = movie.posterUrl,
                contentDescription = movie.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        if (showPin && movie.pinned) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.6f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Bookmark, contentDescription = "Pinned", tint = colors.pop, modifier = Modifier.size(14.dp))
            }
        }
    }
}

@Composable
private fun MovieSheet(movie: MovieEntry, onOpenSave: () -> Unit, onTogglePin: () -> Unit) {
    val colors = LocalVaultColors.current
    val context = LocalContext.current
    val topShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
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
            PosterTile(movie, Modifier.width(112.dp), corner = 14.dp)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = movie.name,
                    color = colors.text,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.4).sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                if (movie.year.isNotBlank()) {
                    Text(movie.year, color = colors.aiText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                if (movie.blurb.isNotBlank()) {
                    Text(movie.blurb, color = colors.text2, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 5, overflow = TextOverflow.Ellipsis)
                }
                Text("From: ${movie.saveTitle}", color = colors.text2, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        Row(
            modifier = Modifier
                .bounceClick(0.97f) { openExternalUrl(context, movie.pageUrl) }
                .fillMaxWidth()
                .clip(RoundedCornerShape(999.dp))
                .background(colors.pop)
                .padding(vertical = 14.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Open movie page", color = colors.onPop, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.width(6.dp))
            Icon(Icons.Rounded.NorthEast, contentDescription = null, tint = colors.onPop, modifier = Modifier.size(16.dp))
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SheetButton("Trailer", Icons.Rounded.PlayArrow, Modifier.weight(1f)) {
                openExternalUrl(context, SearchLinks.trailer(movie.name, movie.year))
            }
            SheetButton("Reviews", Icons.Rounded.Star, Modifier.weight(1f)) {
                openExternalUrl(context, SearchLinks.reviews(movie.name, movie.year))
            }
            SheetButton("Watch", Icons.Rounded.Search, Modifier.weight(1f)) {
                openExternalUrl(context, SearchLinks.whereToWatch(movie.name))
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SheetButton("Open save", Icons.Rounded.NorthEast, Modifier.weight(1f)) { onOpenSave() }
            SheetButton(
                text = if (movie.pinned) "Pinned" else "Pin save",
                icon = if (movie.pinned) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                modifier = Modifier.weight(1f),
                highlight = movie.pinned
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

/** The Home entry to the wall: a few posters, the count and a hint. Not a footer tab, so the dock stays as it is. */
@Composable
fun MoviesBanner(movies: List<MovieEntry>, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalVaultColors.current
    val shape = RoundedCornerShape(24.dp)
    val covers = movies.take(4)
    Row(
        modifier = modifier
            .bounceClick(0.98f) { onClick() }
            .fillMaxWidth()
            .clip(shape)
            .background(colors.card)
            .border(1.dp, colors.border, shape)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(modifier = Modifier.width((46 + 26 * (covers.size - 1).coerceAtLeast(0)).dp).height(68.dp)) {
            covers.forEachIndexed { i, movie ->
                PosterTile(
                    movie = movie,
                    modifier = Modifier.width(46.dp).offset(x = (26 * i).dp),
                    corner = 8.dp
                )
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Movies", color = colors.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text("${movies.size} saved · see all posters", color = colors.text2, fontSize = 12.5.sp)
        }
        Box(
            modifier = Modifier.size(36.dp).clip(CircleShape).background(colors.pop),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.NorthEast, contentDescription = "Open movies", tint = colors.onPop, modifier = Modifier.size(17.dp))
        }
    }
}
