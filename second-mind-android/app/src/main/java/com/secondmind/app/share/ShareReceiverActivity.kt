package com.secondmind.app.share

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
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
            SecondMindTheme(themePreference = settings.theme) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.45f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { finish() },
                    contentAlignment = Alignment.BottomCenter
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
                            onDismiss = { finish() },
                            onSave = { url, summary, guidance, imgUri ->
                                lifecycleScope.launch {
                                    app.container.repository.saveCompoundCapture(url, summary, guidance, imgUri)
                                    Toast.makeText(
                                        this@ShareReceiverActivity,
                                        "Saved — AI researching direct link...",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    finish()
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}
