package com.secondmind.app.share

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import com.secondmind.app.ui.components.Motion
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.AnimatedVisibility
import androidx.activity.compose.BackHandler
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.lifecycleScope
import com.secondmind.app.SecondMindApp
import com.secondmind.app.ui.theme.SecondMindTheme
import kotlinx.coroutines.launch

class ShareReceiverActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val app = application as SecondMindApp
        val sharedText = intent?.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        val sharedImage: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(Intent.EXTRA_STREAM)
        }

        setContent {
            val settings by app.container.preferences.settings.collectAsState()
            // Starts hidden and flips to visible, so the sheet slides in; dismissing slides it out first.
            val sheetState = remember { MutableTransitionState(false).apply { targetState = true } }
            val dismiss = { sheetState.targetState = false }
            LaunchedEffect(sheetState.currentState, sheetState.targetState) {
                if (!sheetState.currentState && !sheetState.targetState) finish()
            }
            BackHandler { dismiss() }

            SecondMindTheme(themePreference = settings.theme) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    AnimatedVisibility(
                        visibleState = sheetState,
                        enter = fadeIn(tween(Motion.Medium)),
                        exit = fadeOut(tween(Motion.Short))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.45f))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) { dismiss() }
                        )
                    }
                    AnimatedVisibility(
                        visibleState = sheetState,
                        enter = slideInVertically(tween(Motion.Long, easing = Motion.Emphasized)) { it } +
                            fadeIn(tween(Motion.Short)),
                        exit = slideOutVertically(tween(Motion.Medium, easing = Motion.EmphasizedAccelerate)) { it } +
                            fadeOut(tween(Motion.Medium))
                    ) {
                        Box(
                            modifier = Modifier.clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { /* consume clicks inside sheet */ }
                        ) {
                            CompoundCaptureSheet(
                                initialUrlOrText = sharedText,
                                initialImageUri = sharedImage,
                                isShareOverlay = true,
                                enableYoutubeAutoCountdown = settings.autoSaveCountdown,
                                onDismiss = { dismiss() },
                                onSave = { url, summary, guidance, imgUri ->
                                    lifecycleScope.launch {
                                        app.container.repository.saveCompoundCapture(url, summary, guidance, imgUri)
                                        Toast.makeText(
                                            this@ShareReceiverActivity,
                                            "Saved — AI researching direct link...",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                        dismiss()
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
