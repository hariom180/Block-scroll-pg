package com.secondmind.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.secondmind.app.data.media.PlaylistInfo
import com.secondmind.app.data.media.PlaylistJobState
import com.secondmind.app.data.media.PlaylistLinks
import com.secondmind.app.data.media.PlaylistPhase
import com.secondmind.app.data.media.PlaylistText
import com.secondmind.app.data.media.SongFormat
import com.secondmind.app.data.media.SongNames
import com.secondmind.app.data.media.SongSaver
import com.secondmind.app.ui.components.bounceClick
import com.secondmind.app.ui.components.navBarBottom
import com.secondmind.app.ui.theme.LocalVaultColors
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Save a whole YouTube playlist as songs: paste the link, check it, pick MP3 or M4A, download.
 * The download itself runs in the background (see PlaylistDownloadWorker); this screen only shows how it is going.
 */
@Composable
fun PlaylistScreen(
    available: Boolean,
    jobs: StateFlow<PlaylistJobState>,
    onCheck: suspend (String) -> Result<PlaylistInfo>,
    onStart: (PlaylistInfo, SongFormat) -> Unit,
    onStop: () -> Unit,
    onBack: () -> Unit
) {
    val colors = LocalVaultColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val job by jobs.collectAsState()

    var link by rememberSaveable { mutableStateOf("") }
    var formatName by rememberSaveable { mutableStateOf(SongFormat.MP3_192.name) }
    var checking by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf<PlaylistInfo?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    val format = runCatching { SongFormat.valueOf(formatName) }.getOrDefault(SongFormat.MP3_192)
    val saver = remember { SongSaver(context) }

    val check: () -> Unit = {
        val id = PlaylistLinks.listId(link)
        if (id.isFailure) {
            problem = id.exceptionOrNull()?.message
            info = null
        } else {
            problem = null
            checking = true
            scope.launch {
                val loaded = onCheck(id.getOrThrow())
                checking = false
                loaded.fold(
                    onSuccess = { info = it },
                    onFailure = {
                        info = null
                        problem = it.message ?: "Could not read that playlist."
                    }
                )
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 40.dp + navBarBottom())),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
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
            Text("Playlist download", color = colors.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }

        if (!available) {
            PlaylistCard {
                Text("Needs the full edition", color = colors.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(
                    "This is the small edition of Snag. Install the full edition to save YouTube playlists as MP3 or M4A songs.",
                    color = colors.text2,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )
            }
            return@Column
        }

        // 1. The link
        PlaylistCard {
            Text("Playlist link", color = colors.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.elev)
                    .padding(horizontal = 14.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BasicTextField(
                    value = link,
                    onValueChange = {
                        link = it
                        info = null
                        problem = null
                    },
                    singleLine = true,
                    textStyle = TextStyle(color = colors.text, fontSize = 13.5.sp),
                    cursorBrush = SolidColor(colors.pop),
                    decorationBox = { inner ->
                        if (link.isBlank()) Text("Paste a YouTube playlist link", color = colors.text2, fontSize = 13.5.sp)
                        inner()
                    },
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "Paste",
                    color = colors.aiText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.bounceClick(0.9f) {
                        val pasted = clipboard.getText()?.text.orEmpty().trim()
                        if (pasted.isNotEmpty()) {
                            link = pasted
                            info = null
                            problem = null
                        }
                    }
                )
            }
            ActionButton(
                text = if (checking) "Reading the playlist…" else "Check playlist",
                primary = false,
                enabled = link.isNotBlank() && !checking && !job.active,
                onClick = check
            )
            problem?.let { Text(it, color = colors.rec, fontSize = 12.5.sp, lineHeight = 17.sp) }
            info?.let { found ->
                Text(found.title, color = colors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                val skipped = if (found.skipped > 0) " · ${found.skipped} private or missing left out" else ""
                Text(
                    "${found.songs.size} songs$skipped",
                    color = colors.text2,
                    fontSize = 12.5.sp
                )
            }
        }

        // 2. The format
        PlaylistCard {
            Text("Song format", color = colors.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            SongFormat.values().forEach { option ->
                val selected = option == format
                Row(
                    modifier = Modifier
                        .bounceClick(0.98f) { formatName = option.name }
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (selected) colors.pop.copy(alpha = 0.14f) else colors.elev)
                        .border(1.dp, if (selected) colors.pop else colors.border, RoundedCornerShape(14.dp))
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(option.label, color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text(option.hint, color = colors.text2, fontSize = 11.5.sp, lineHeight = 16.sp)
                    }
                    if (selected) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = "Selected", tint = colors.pop, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }

        // 3. Start
        val ready = info
        if (ready != null && !job.active) {
            val where = saver.locationText(SongNames.safe(ready.title, "YouTube playlist"))
            ActionButton(
                text = "Download ${ready.songs.size} songs",
                primary = true,
                onClick = { onStart(ready, format) },
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                "Songs are saved in $where, where your music player finds them. Songs you already saved are skipped.",
                color = colors.text2,
                fontSize = 12.sp,
                lineHeight = 17.sp
            )
        }

        // 4. How it is going
        if (job.phase != PlaylistPhase.IDLE) {
            ProgressCard(job = job, onStop = onStop)
        }

        Text(
            "Only for songs you may keep for yourself. If songs fail again and again, update yt-dlp in Settings › Advanced.",
            color = colors.text2,
            fontSize = 11.5.sp,
            lineHeight = 16.sp
        )
    }
}

@Composable
private fun ProgressCard(job: PlaylistJobState, onStop: () -> Unit) {
    val colors = LocalVaultColors.current
    PlaylistCard {
        when (job.phase) {
            PlaylistPhase.LOADING -> {
                Text("Getting the song list…", color = colors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                    color = colors.pop,
                    trackColor = colors.elev
                )
                ActionButton(text = "Stop", primary = false, onClick = onStop, modifier = Modifier.fillMaxWidth())
            }
            PlaylistPhase.RUNNING -> {
                Text(job.playlistTitle, color = colors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "Song ${job.position} of ${job.total}",
                    color = colors.text2,
                    fontSize = 12.5.sp
                )
                Text(job.songTitle, color = colors.text, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                LinearProgressIndicator(
                    progress = { job.overall },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                    color = colors.pop,
                    trackColor = colors.elev
                )
                Text(PlaylistText.summary(job), color = colors.text2, fontSize = 12.sp)
                Text(
                    "You can leave the app. The download carries on and shows in your notifications.",
                    color = colors.text2,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp
                )
                ActionButton(text = "Stop", primary = false, onClick = onStop, modifier = Modifier.fillMaxWidth())
            }
            PlaylistPhase.DONE, PlaylistPhase.CANCELLED -> {
                val done = job.phase == PlaylistPhase.DONE
                Text(
                    if (done) "Finished" else "Stopped",
                    color = colors.text,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(PlaylistText.summary(job), color = colors.text, fontSize = 13.5.sp)
                if (job.where.isNotBlank()) {
                    Text("In ${job.where}", color = colors.text2, fontSize = 12.sp, lineHeight = 17.sp)
                }
                FailedList(job)
            }
            PlaylistPhase.PROBLEM -> {
                Text("Could not save the playlist", color = colors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text(job.message ?: "Something went wrong.", color = colors.rec, fontSize = 12.5.sp, lineHeight = 17.sp)
            }
            PlaylistPhase.IDLE -> Spacer(modifier = Modifier.height(0.dp))
        }
    }
}

@Composable
private fun ColumnScope.FailedList(job: PlaylistJobState) {
    val colors = LocalVaultColors.current
    if (job.failedNotes.isEmpty()) return
    Text("These did not come:", color = colors.text2, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    job.failedNotes.take(6).forEach {
        Text(it, color = colors.text2, fontSize = 11.5.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
    if (job.failedNotes.size > 6) {
        Text("and ${job.failedNotes.size - 6} more", color = colors.text2, fontSize = 11.5.sp)
    }
}

@Composable
private fun PlaylistCard(content: @Composable ColumnScope.() -> Unit) {
    val colors = LocalVaultColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(colors.card)
            .border(1.dp, colors.border, RoundedCornerShape(24.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content
    )
}

@Composable
private fun ActionButton(
    text: String,
    primary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val colors = LocalVaultColors.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .bounceClick(0.97f, enabled) { onClick() }
            .clip(RoundedCornerShape(14.dp))
            .background(if (enabled && primary) colors.pop else colors.elev)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            color = when {
                !enabled -> colors.text2
                primary -> colors.onPop
                else -> colors.text
            },
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
