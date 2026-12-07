package com.ruko.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ruko.app.core.Language
import com.ruko.app.core.RuleSettings
import com.ruko.app.core.Rules
import com.ruko.app.core.Strings

@Composable
fun RulesScreen(
    strings: Strings,
    language: Language,
    onLanguage: (Language) -> Unit,
    settings: RuleSettings,
    onChange: (RuleSettings) -> Unit,
    onBack: () -> Unit
) {
    Screen {
        PillButton(
            text = "← ${strings.back}",
            onClick = onBack,
            background = Color.Transparent,
            color = Ink,
            height = 48.dp,
            fontSize = 17.sp
        )
        Text(strings.yourRules, fontSize = 36.sp, lineHeight = 45.sp, fontWeight = FontWeight.ExtraBold)

        Card {
            Text(strings.language, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
            LanguagePicker(language, onLanguage)
        }

        Card {
            Text(strings.dailyPasses, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(strings.dailyPassesSub, Modifier.weight(1f), fontSize = 15.sp, color = Muted)
                Stepper("−", strings.fewer, settings.dailyPasses > Rules.MIN_PASSES) {
                    onChange(settings.copy(dailyPasses = settings.dailyPasses - 1))
                }
                Text(
                    "${settings.dailyPasses}",
                    Modifier.widthIn(min = 44.dp),
                    fontSize = 28.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center
                )
                Stepper("+", strings.more, settings.dailyPasses < Rules.MAX_PASSES) {
                    onChange(settings.copy(dailyPasses = settings.dailyPasses + 1))
                }
            }
        }

        Card {
            Toggle(strings.growingWait, strings.growingWaitSub, settings.growingWait) {
                onChange(settings.copy(growingWait = it))
            }
            HorizontalDivider(color = Line)
            Toggle(strings.nightBlock, strings.nightBlockSub, settings.nightBlock) {
                onChange(settings.copy(nightBlock = it))
            }
            HorizontalDivider(color = Line)
            Toggle(strings.swipeStop, strings.swipeStopSub, settings.swipeStop) {
                onChange(settings.copy(swipeStop = it))
            }
            HorizontalDivider(color = Line)
            Toggle(strings.strict, strings.strictSub, settings.strict) {
                onChange(settings.copy(strict = it))
            }
        }
    }
}

@Composable
private fun Stepper(symbol: String, label: String, enabled: Boolean, onClick: () -> Unit) {
    PillButton(
        text = symbol,
        onClick = onClick,
        modifier = Modifier.semantics { contentDescription = label },
        background = Color.White,
        color = Ink,
        border = BorderStroke(2.dp, Ink),
        height = 48.dp,
        fontSize = 22.sp,
        enabled = enabled
    )
}

@Composable
private fun Toggle(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = onChange)
            .heightIn(min = 60.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, fontSize = 15.sp, color = Muted)
        }
        Checkbox(checked = checked, onCheckedChange = null)
    }
}
