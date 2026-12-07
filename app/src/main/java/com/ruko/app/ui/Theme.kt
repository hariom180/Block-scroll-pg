package com.ruko.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ruko.app.core.Language

val Ink = Color(0xFF15211C)
val Paper = Color(0xFFF2F4F1)
val Orange = Color(0xFFFF5A1F)
val OrangeLight = Color(0xFFFF7A45)
val BodyText = Color(0xFF3E4B44)
val Muted = Color(0xFF55635B)
val MutedOnInk = Color(0xFFB9C4BE)
val Line = Color(0xFFE3E8E4)
val EmptySlot = Color(0xFFD5DCD6)
val Green = Color(0xFF1F6B45)

@Composable
fun RukoTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        typography = RukoTypography,
        colorScheme = lightColorScheme(
            primary = Ink,
            onPrimary = Color.White,
            background = Paper,
            onBackground = Ink,
            surface = Color.White,
            onSurface = Ink
        )
    ) {
        Surface(color = Paper, contentColor = Ink, content = content)
    }
}

/** A scrolling screen with one group at the top and one pinned to the bottom. */
@Composable
fun Screen(
    background: Color = Paper,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    bottom: @Composable ColumnScope.() -> Unit = {},
    top: @Composable ColumnScope.() -> Unit
) {
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(background)
            .safeDrawingPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight)
                .padding(24.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = horizontalAlignment,
                content = top
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = bottom
            )
        }
    }
}

@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    background: Color = Ink,
    color: Color = Color.White,
    border: BorderStroke? = null,
    height: Dp = 52.dp,
    fontSize: TextUnit = 18.sp,
    fontWeight: FontWeight = FontWeight.SemiBold,
    textDecoration: TextDecoration? = null,
    enabled: Boolean = true
) {
    val shape = RoundedCornerShape(50)
    var look = modifier
        .alpha(if (enabled) 1f else 0.45f)
        .clip(shape)
        .background(background)
    if (border != null) look = look.border(border, shape)
    Box(
        modifier = look
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = height)
            .padding(horizontal = 18.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            color = color,
            fontSize = fontSize,
            fontWeight = fontWeight,
            textDecoration = textDecoration,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Color.White)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content
    )
}

@Composable
fun LanguagePicker(selected: Language, onSelect: (Language) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Language.entries.forEach { language ->
            val on = language == selected
            val shape = RoundedCornerShape(50)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(shape)
                    .background(if (on) Ink else Color.Transparent)
                    .border(2.dp, Ink, shape)
                    .selectable(selected = on, role = Role.RadioButton) { onSelect(language) }
                    .heightIn(min = 48.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(language.label, color = if (on) Color.White else Ink, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            }
        }
    }
}
