package com.ruko.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ruko.app.core.TargetApp

/**
 * The icon of the installed app, taken from this phone. Ruko ships no logos of other companies.
 * If the app is not installed, its first letter is shown instead.
 */
@Composable
fun AppBadge(app: TargetApp) {
    val context = LocalContext.current
    val icon = remember(app) { installedIcon(context, app.packageName) }
    if (icon != null) {
        Image(bitmap = icon.asImageBitmap(), contentDescription = null, modifier = Modifier.size(36.dp))
    } else {
        Box(
            modifier = Modifier
                .size(36.dp)
                .border(2.dp, Muted, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(app.letter, color = Muted, fontWeight = FontWeight.ExtraBold)
        }
    }
}

private fun installedIcon(context: Context, packageName: String): Bitmap? = runCatching {
    val drawable = context.packageManager.getApplicationIcon(packageName)
    val bitmap = Bitmap.createBitmap(144, 144, Bitmap.Config.ARGB_8888)
    drawable.setBounds(0, 0, bitmap.width, bitmap.height)
    drawable.draw(Canvas(bitmap))
    bitmap
}.getOrNull()
