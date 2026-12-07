package com.ruko.app

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.ruko.app.core.Rules
import com.ruko.app.core.Strings
import com.ruko.app.core.TargetApp
import com.ruko.app.data.Store
import com.ruko.app.service.BlockerService
import com.ruko.app.ui.HomeScreen
import com.ruko.app.ui.PauseFlow
import com.ruko.app.ui.RukoTheme
import com.ruko.app.ui.RulesScreen
import com.ruko.app.ui.SetupScreen

private enum class Page { HOME, RULES, DEMO }

class MainActivity : ComponentActivity() {

    /** Goes up every time the app comes back to the front, so permissions and numbers are read again. */
    private var resumes by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        val bars = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        super.onCreate(savedInstanceState)
        val store = Store(this)
        setContent { RukoTheme { RukoApp(store, resumes) } }
    }

    override fun onResume() {
        super.onResume()
        resumes++
    }
}

@Composable
private fun RukoApp(store: Store, resumes: Int) {
    val context = LocalContext.current
    var page by rememberSaveable { mutableStateOf(Page.HOME) }
    var language by remember { mutableStateOf(store.language) }
    var settings by remember { mutableStateOf(store.settings()) }
    var setupDone by remember { mutableStateOf(store.setupDone) }
    var blocked by remember { mutableStateOf(TargetApp.entries.associateWith { store.isBlocked(it) }) }
    val strings = Strings.of(language)

    val accessibilityOn = remember(resumes) { isServiceEnabled(context) }
    val overlayAllowed = remember(resumes) { Settings.canDrawOverlays(context) }
    val stats = remember(resumes) { store.today() }
    val lastReason = remember(resumes) { store.lastReason }

    val onLanguage = { choice: com.ruko.app.core.Language ->
        store.language = choice
        language = choice
    }

    if (!setupDone || !accessibilityOn || !overlayAllowed) {
        SetupScreen(
            strings = strings,
            language = language,
            onLanguage = onLanguage,
            accessibilityOn = accessibilityOn,
            overlayAllowed = overlayAllowed,
            onOpenAccessibility = { context.open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
            onOpenAppInfo = {
                context.open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, context.packageUri()))
            },
            onOpenOverlay = {
                context.open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, context.packageUri()))
            },
            onStart = {
                store.setupDone = true
                setupDone = true
            }
        )
        return
    }

    BackHandler(enabled = page != Page.HOME) { page = Page.HOME }

    when (page) {
        Page.HOME -> HomeScreen(
            strings = strings,
            stats = stats,
            dailyPasses = settings.dailyPasses,
            lastReason = lastReason,
            blocked = blocked,
            onToggle = { app, on ->
                store.setBlocked(app, on)
                blocked = blocked + (app to on)
            },
            onRules = { page = Page.RULES },
            onTryPause = { page = Page.DEMO }
        )

        Page.RULES -> RulesScreen(
            strings = strings,
            language = language,
            onLanguage = onLanguage,
            settings = settings,
            onChange = {
                store.save(it)
                settings = it
            },
            onBack = { page = Page.HOME }
        )

        // A practice run: nothing is counted.
        Page.DEMO -> PauseFlow(
            strings = strings,
            app = TargetApp.INSTAGRAM,
            timesToday = stats.shown + 1,
            waitSeconds = Rules.waitSeconds(0, settings.growingWait),
            passesLeft = (settings.dailyPasses - stats.passesUsed).coerceAtLeast(1),
            onGoBack = { page = Page.HOME },
            onWatch = { _, _ -> page = Page.HOME }
        )
    }
}

private fun Context.packageUri(): Uri = Uri.fromParts("package", packageName, null)

private fun Context.open(intent: Intent) {
    try {
        startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        startActivity(Intent(Settings.ACTION_SETTINGS))
    }
}

private fun isServiceEnabled(context: Context): Boolean {
    val ours = ComponentName(context, BlockerService::class.java)
    val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
    return enabled.orEmpty().split(':').any { ComponentName.unflattenFromString(it) == ours }
}
