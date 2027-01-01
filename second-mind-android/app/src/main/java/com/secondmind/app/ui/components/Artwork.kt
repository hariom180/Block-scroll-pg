package com.secondmind.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import com.secondmind.app.data.art.ArtImage
import com.secondmind.app.ui.theme.LocalVaultColors

private val TileColors = listOf(
    Color(0xFF6C8CFF), Color(0xFFFF7A59), Color(0xFF3FC9A5), Color(0xFFC77DFF), Color(0xFFFFB347), Color(0xFF4FC3F7)
)

/** The first letter of a name on a coloured tile: what shows while a picture loads, or when there is none. */
@Composable
fun LetterTile(label: String, modifier: Modifier = Modifier, fontSize: Int = 20) {
    val letter = label.trim().firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "•"
    val base = TileColors[(label.lowercase().hashCode() and 0x7fffffff) % TileColors.size]
    Box(
        modifier = modifier.background(base.copy(alpha = 0.22f)),
        contentAlignment = Alignment.Center
    ) {
        Text(letter, color = base, fontSize = fontSize.sp, fontWeight = FontWeight.ExtraBold)
    }
}

/**
 * One picture: a poster, a song cover, an app icon or an avatar. While it loads, or if it never does, the name's
 * first letter is shown instead, so a tile is never an empty hole.
 */
@Composable
fun ArtTile(
    url: String,
    label: String,
    modifier: Modifier = Modifier,
    corner: Dp = 12.dp,
    fontSize: Int = 20
) {
    val colors = LocalVaultColors.current
    val shape = RoundedCornerShape(corner)
    Box(
        modifier = modifier
            .clip(shape)
            .background(colors.elev)
            .border(1.dp, colors.border, shape)
    ) {
        if (url.isBlank()) {
            LetterTile(label, Modifier.fillMaxSize(), fontSize)
        } else {
            SubcomposeAsyncImage(
                model = url,
                contentDescription = label,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                loading = { LetterTile(label, Modifier.fillMaxSize(), fontSize) },
                error = { LetterTile(label, Modifier.fillMaxSize(), fontSize) }
            )
        }
    }
}

/** Up to three pictures of one save, overlapping like a small stack. [height] is the tile height; posters are narrower. */
@Composable
fun ArtStack(images: List<ArtImage>, height: Dp, modifier: Modifier = Modifier, corner: Dp = 12.dp) {
    if (images.isEmpty()) return
    val colors = LocalVaultColors.current
    fun widthOf(img: ArtImage): Dp = if (img.poster) height * 0.68f else height
    val step = height * 0.42f
    val total = widthOf(images.first()) + step * (images.size - 1)
    Box(modifier = modifier.width(total).height(height)) {
        // The first picture sits on top, so it is drawn last.
        for (i in images.indices.reversed()) {
            val img = images[i]
            ArtTile(
                url = img.url,
                label = img.label,
                corner = corner,
                modifier = Modifier
                    .offset(x = step * i)
                    .width(widthOf(img))
                    .height(height)
                    .then(if (i > 0) Modifier.border(2.dp, colors.card, RoundedCornerShape(corner)) else Modifier)
            )
        }
    }
}
