package com.ruko.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ruko.app.core.Strings
import com.ruko.app.core.TargetApp
import com.ruko.app.data.DayStats

@Composable
fun HomeScreen(
    strings: Strings,
    stats: DayStats,
    dailyPasses: Int,
    lastReason: String,
    blocked: Map<TargetApp, Boolean>,
    onToggle: (TargetApp, Boolean) -> Unit,
    onRules: () -> Unit,
    onTryPause: () -> Unit
) {
    Screen(
        bottom = {
            PillButton(
                text = strings.tryPause,
                onClick = onTryPause,
                modifier = Modifier.fillMaxWidth(),
                background = Orange,
                color = Ink,
                height = 56.dp,
                fontSize = 19.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(strings.brand, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
            PillButton(
                text = strings.rules,
                onClick = onRules,
                background = Color.Transparent,
                color = Ink,
                border = BorderStroke(2.dp, Ink),
                height = 48.dp,
                fontSize = 16.sp
            )
        }

        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(Ink)
                .padding(28.dp)
        ) {
            Text(strings.youStopped, fontSize = 17.sp, color = MutedOnInk)
            val count = strings.times(stats.wentBack)
            Text(
                count,
                // Longer text, such as "10 times", must still fit on one line.
                fontSize = if (count.length > 7) 64.sp else 88.sp,
                lineHeight = 97.sp,
                fontWeight = FontWeight.ExtraBold,
                color = OrangeLight
            )
            Text(strings.wentAhead(stats.passesUsed), fontSize = 17.sp, color = Paper)
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val left = (dailyPasses - stats.passesUsed).coerceAtLeast(0)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(strings.passesToday, fontWeight = FontWeight.SemiBold)
                Text(strings.passesLeft(left, dailyPasses))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(dailyPasses) { index ->
                    Box(
                        Modifier
                            .weight(1f)
                            .height(14.dp)
                            .clip(RoundedCornerShape(50))
                            .background(if (index < stats.passesUsed) Orange else EmptySlot)
                    )
                }
            }
        }

        Card {
            TargetApp.entries.forEachIndexed { index, app ->
                val on = blocked[app] == true
                if (index > 0) HorizontalDivider(color = Line)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(value = on, role = Role.Switch) { onToggle(app, it) }
                        .heightIn(min = 52.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AppBadge(app)
                    Text(app.label, Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (on) strings.blocking else strings.off,
                        fontSize = 15.sp,
                        color = if (on) Green else Muted,
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            }
        }

        if (lastReason.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(strings.lastReason, fontWeight = FontWeight.SemiBold)
                Text("“$lastReason”", fontSize = 18.sp, color = BodyText)
            }
        }
    }
}
