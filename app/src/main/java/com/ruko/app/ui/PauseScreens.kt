package com.ruko.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ruko.app.core.Rules
import com.ruko.app.core.Strings
import com.ruko.app.core.TargetApp
import kotlinx.coroutines.delay

/** The pause screen, then (if the user insists) the reason screen. */
@Composable
fun PauseFlow(
    strings: Strings,
    app: TargetApp,
    timesToday: Int,
    waitSeconds: Int,
    passesLeft: Int,
    onGoBack: () -> Unit,
    onWatch: (minutes: Int, reason: String) -> Unit
) {
    var secondsLeft by remember { mutableIntStateOf(waitSeconds) }
    var askingReason by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (secondsLeft > 0) {
            delay(1000)
            secondsLeft--
        }
    }

    if (askingReason) {
        ReasonScreen(strings, passesLeft, onGoBack, onWatch)
    } else {
        PauseScreen(strings, app, timesToday, secondsLeft, passesLeft, onGoBack) { askingReason = true }
    }
}

@Composable
private fun PauseScreen(
    strings: Strings,
    app: TargetApp,
    timesToday: Int,
    secondsLeft: Int,
    passesLeft: Int,
    onGoBack: () -> Unit,
    onStillWatch: () -> Unit
) {
    Screen(
        background = Orange,
        horizontalAlignment = Alignment.CenterHorizontally,
        bottom = {
            PillButton(
                strings.goBack, onGoBack, Modifier.fillMaxWidth(),
                height = 60.dp, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold
            )
            if (passesLeft > 0) {
                PillButton(
                    text = strings.stillWatch,
                    onClick = onStillWatch,
                    modifier = Modifier.fillMaxWidth(),
                    background = Color.Transparent,
                    color = Ink,
                    fontSize = 17.sp,
                    textDecoration = TextDecoration.Underline,
                    enabled = secondsLeft == 0
                )
            }
        }
    ) {
        Text(strings.stop, fontSize = 112.sp, lineHeight = 134.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
        Text(strings.breathe, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = Ink, textAlign = TextAlign.Center)
        Row(
            modifier = Modifier
                .border(2.dp, Ink, RoundedCornerShape(50))
                .padding(start = 8.dp, top = 8.dp, end = 16.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AppBadge(app)
            Text(strings.opened(app.label), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Ink)
        }
        if (passesLeft > 0) {
            Box(
                modifier = Modifier
                    .size(220.dp)
                    .border(14.dp, Ink, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("$secondsLeft", fontSize = 80.sp, lineHeight = 88.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
                    Text(strings.seconds, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Ink)
                }
            }
        } else {
            Text(strings.noPasses, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Ink, textAlign = TextAlign.Center)
        }
        Text(strings.nthTime(timesToday), fontSize = 18.sp, color = Ink, textAlign = TextAlign.Center)
    }
}

@Composable
private fun ReasonScreen(
    strings: Strings,
    passesLeft: Int,
    onGoBack: () -> Unit,
    onWatch: (minutes: Int, reason: String) -> Unit
) {
    var reason by remember { mutableStateOf("") }
    var minutes by remember { mutableIntStateOf(2) }

    Screen(
        bottom = {
            PillButton(
                strings.neverMind, onGoBack, Modifier.fillMaxWidth(),
                height = 60.dp, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold
            )
            PillButton(
                text = strings.letMeWatch,
                onClick = { onWatch(minutes, reason) },
                modifier = Modifier.fillMaxWidth(),
                background = Color.Transparent,
                color = Ink,
                border = BorderStroke(2.dp, Ink),
                fontSize = 17.sp,
                enabled = Rules.isReasonValid(reason)
            )
        }
    ) {
        Text(strings.why, fontSize = 36.sp, lineHeight = 45.sp, fontWeight = FontWeight.ExtraBold)
        Text(strings.reasonHint, fontWeight = FontWeight.SemiBold)
        BasicTextField(
            value = reason,
            onValueChange = { reason = it.take(200) },
            textStyle = TextStyle(fontFamily = Anek, color = Ink, fontSize = 19.sp),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = strings.reasonHint },
            decorationBox = { field ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.White, RoundedCornerShape(20.dp))
                        .border(2.dp, Ink, RoundedCornerShape(20.dp))
                        .heightIn(min = 120.dp)
                        .padding(16.dp)
                ) {
                    if (reason.isEmpty()) Text(strings.reasonExample, color = Muted, fontSize = 19.sp)
                    field()
                }
            }
        )
        Text(strings.howLong, fontWeight = FontWeight.SemiBold)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Rules.PASS_MINUTES.forEach { choice ->
                PillButton(
                    text = "$choice ${strings.minute}",
                    onClick = { minutes = choice },
                    modifier = Modifier.weight(1f),
                    background = if (choice == minutes) Orange else Color.White,
                    color = Ink,
                    border = BorderStroke(2.dp, Ink),
                    height = 56.dp,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
        Text(strings.passesAfter((passesLeft - 1).coerceAtLeast(0)), color = BodyText)
    }
}
