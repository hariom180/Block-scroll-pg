package com.secondmind.app.ui.search

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.NorthEast
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.secondmind.app.data.remote.WebHit
import com.secondmind.app.share.ShareReceiverActivity
import com.secondmind.app.ui.components.bounceClick
import com.secondmind.app.ui.components.openExternalUrl
import com.secondmind.app.ui.theme.LocalVaultColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private sealed interface WebUi {
    data object Idle : WebUi
    data object Loading : WebUi
    data class Done(val hits: List<WebHit>) : WebUi
    data class Failed(val message: String) : WebUi
}

/**
 * "Search the web" at the bottom of normal results. Costs one Tavily credit per tap, only on tap.
 * Every address shown comes from the search engine; tapping opens it, "Save" sends it to the Save sheet.
 */
@Composable
fun WebSearchSection(
    query: String,
    hasKey: Boolean,
    onSearch: suspend (String) -> Result<List<WebHit>>,
    onOpenSettings: () -> Unit
) {
    val colors = LocalVaultColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var state by remember(query) { mutableStateOf<WebUi>(WebUi.Idle) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(colors.card)
            .border(1.dp, colors.border, RoundedCornerShape(22.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Rounded.Language, contentDescription = null, tint = colors.aiText, modifier = Modifier.size(20.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("वेब पर खोजें", color = colors.text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text(
                    "Not in your saves? Look it up on the web.",
                    color = colors.text2,
                    fontSize = 12.sp
                )
            }
        }

        when (val s = state) {
            WebUi.Idle, is WebUi.Failed -> {
                if (s is WebUi.Failed) {
                    Text(s.message, color = colors.rec, fontSize = 12.5.sp, lineHeight = 17.sp)
                }
                if (hasKey) {
                    WebPill("Search the web for “${query.trim().take(40)}”") {
                        state = WebUi.Loading
                        scope.launch {
                            val res = withContext(Dispatchers.IO) { onSearch(query.trim()) }
                            state = res.fold(
                                onSuccess = { WebUi.Done(it) },
                                onFailure = { WebUi.Failed(it.message ?: "Web search failed.") }
                            )
                        }
                    }
                    Text(
                        "Sends only what you typed to Tavily. Uses 1 of your 1,000 free searches a month.",
                        color = colors.text2,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )
                } else {
                    Text(
                        "Web search needs a free Tavily key. It takes a minute, no card.",
                        color = colors.text,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )
                    WebPill("Open Settings") { onOpenSettings() }
                }
            }

            WebUi.Loading -> Text("Searching the web…", color = colors.text2, fontSize = 13.sp)

            is WebUi.Done -> {
                if (s.hits.isEmpty()) {
                    Text("Nothing found on the web for that.", color = colors.text2, fontSize = 13.sp)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        s.hits.forEach { hit ->
                            WebHitRow(
                                hit = hit,
                                onOpen = { openExternalUrl(context, hit.url) },
                                onSave = {
                                    val send = Intent(context, ShareReceiverActivity::class.java).apply {
                                        action = Intent.ACTION_SEND
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, hit.url)
                                    }
                                    runCatching { context.startActivity(send) }.onFailure {
                                        Toast.makeText(context, "Could not open the Save sheet", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            )
                        }
                    }
                    Text("Results come from Tavily web search.", color = colors.text2, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun WebPill(label: String, onClick: () -> Unit) {
    val colors = LocalVaultColors.current
    Box(
        modifier = Modifier
            .bounceClick(0.95f) { onClick() }
            .clip(RoundedCornerShape(999.dp))
            .background(colors.ai)
            .padding(horizontal = 18.dp, vertical = 10.dp)
    ) {
        Text(label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun WebHitRow(hit: WebHit, onOpen: () -> Unit, onSave: () -> Unit) {
    val colors = LocalVaultColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.elev)
            .padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .bounceClick(0.98f) { onOpen() },
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(hit.title.ifBlank { hit.host }, color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(hit.host, color = colors.aiText, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Icon(Icons.Rounded.NorthEast, contentDescription = null, tint = colors.aiText, modifier = Modifier.size(12.dp))
            }
            if (hit.snippet.isNotBlank()) {
                Text(hit.snippet, color = colors.text2, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Box(
            modifier = Modifier
                .bounceClick(0.92f) { onSave() }
                .clip(RoundedCornerShape(999.dp))
                .background(colors.card)
                .border(1.dp, colors.border, RoundedCornerShape(999.dp))
                .padding(horizontal = 12.dp, vertical = 7.dp)
        ) {
            Text("Save", color = colors.text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
