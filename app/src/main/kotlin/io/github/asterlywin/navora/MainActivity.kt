package io.github.asterlywin.navora
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue

import android.app.Activity
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.view.KeyEvent
import android.view.WindowManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.asterlywin.navora.core.ui.rememberReducedMotion
import kotlinx.coroutines.delay
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.asterlywin.navora.core.settingsschema.AppLanguage
import io.github.asterlywin.navora.core.settingsschema.AppearanceLogic
import io.github.asterlywin.navora.core.settingsschema.ButtonAction
import io.github.asterlywin.navora.core.settingsschema.ScreenOrientation
import io.github.asterlywin.navora.core.ui.NightBoundary
import io.github.asterlywin.navora.core.settingsschema.FileTheme
import io.github.asterlywin.navora.player.api.VolumeDoublePressDetector
import io.github.asterlywin.navora.player.service.AppFinisher
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** Language/layout flip transition (Aster-approved mock feel):
 * exit fade + slide toward the old direction ~380ms, content flips
 * via recreate, then slide in from the opposite side with scale
 * 0.985 -> 1, ease-out cubic, ~800ms total. */
internal data class LanguageTransitionSpec(
    val exitOffsetDp: Float,
    val enterOffsetDp: Float,
    val exitMs: Int = 380,
    val enterMs: Int = 420,
    val enterScaleFrom: Float = 0.985f,
)

internal fun languageTransitionSpec(rtl: Boolean): LanguageTransitionSpec =
    if (rtl) {
        LanguageTransitionSpec(exitOffsetDp = -48f, enterOffsetDp = 48f)
    } else {
        LanguageTransitionSpec(exitOffsetDp = 48f, enterOffsetDp = -48f)
    }

@androidx.compose.runtime.Composable
private fun LanguageTransition(
    exiting: Boolean,
    content: @androidx.compose.runtime.Composable () -> Unit,
) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val spec = languageTransitionSpec(rtl)
    val reducedMotion = rememberReducedMotion()
    val progress = remember { Animatable(0f) }
    val density = LocalDensity.current
    LaunchedEffect(exiting, reducedMotion) {
        if (reducedMotion) {
            progress.snapTo(1f)
        } else if (exiting) {
            progress.animateTo(
                2f,
                tween(spec.exitMs, easing = CubicBezierEasing(0.33f, 1f, 0.68f, 1f)),
            )
        } else {
            progress.animateTo(
                1f,
                tween(spec.enterMs, easing = CubicBezierEasing(0.33f, 1f, 0.68f, 1f)),
            )
        }
    }
    Box(
        Modifier.fillMaxSize().graphicsLayer {
            val p = progress.value
            alpha = when {
                p <= 1f -> p
                else -> (2f - p).coerceIn(0f, 1f)
            }
            val offsetDp = when {
                p <= 1f -> spec.enterOffsetDp * (1f - p)
                else -> spec.exitOffsetDp * (p - 1f)
            }
            translationX = with(density) { offsetDp.dp.toPx() }
            val scale = when {
                p <= 1f -> spec.enterScaleFrom +
                    (1f - spec.enterScaleFrom) * p
                else -> 1f - (1f - spec.enterScaleFrom) * (p - 1f)
            }
            scaleX = scale
            scaleY = scale
        },
    ) { content() }
}

class MainActivity : ComponentActivity() {

    private lateinit var container: AppContainer
    private val volumeDoublePress = VolumeDoublePressDetector()
    private var pendingExternalUris by mutableStateOf<List<Uri>>(emptyList())
    private var pendingShortcut by mutableStateOf<String?>(null)
    private var pendingVoiceQuery by mutableStateOf<String?>(null)

    override fun attachBaseContext(newBase: Context) {
        var language = runCatching {
            newBase.getSharedPreferences(SettingsStore.PREFS_NAME, Context.MODE_PRIVATE)
                .getString(SettingsStore.KEY_LANGUAGE, AppLanguage.SYSTEM.name)
        }.getOrNull()
        // Downloaded language pack: "pack:<code>" in the bootstrap
        // mirror. A missing/corrupt/incompatible pack must never
        // crash-loop: disable it in the bootstrap mirror, flag it
        // for one user-visible recovery notice, and fall through
        // to the built-in language.
        if (language?.startsWith("pack:") == true) {
            val code = language.removePrefix("pack:")
            val applied = runCatching {
                LanguagePackFiles.loadSelected(newBase, code)
                    ?.let { newBase.withLanguagePack(it) }
            }.getOrNull()
            if (applied != null) {
                super.attachBaseContext(applied)
                return
            }
            runCatching {
                newBase.getSharedPreferences(
                    SettingsStore.PREFS_NAME,
                    Context.MODE_PRIVATE,
                ).edit()
                    .putString(
                        SettingsStore.KEY_LANGUAGE,
                        AppLanguage.SYSTEM.name,
                    )
                    .putString(SettingsStore.KEY_PACK_RECOVERY, code)
                    .commit()
            }
            language = AppLanguage.SYSTEM.name
        }
        // Following the system language with a matching pack
        // already installed: apply it without asking. An explicit
        // fa/en choice above always wins over the system. A
        // corrupt system pack is flagged for recovery the same
        // way; it is never applied half-broken.
        if (language == null || language == AppLanguage.SYSTEM.name) {
            val systemCode = newBase.resources.configuration
                .locales[0]?.language.orEmpty()
            if (systemCode != "fa" && systemCode != "en" &&
                systemCode.isNotBlank()
            ) {
                val installed = runCatching {
                    LanguagePackFiles.store(newBase)
                        .installedCodes()
                        .contains(systemCode)
                }.getOrDefault(false)
                if (installed) {
                    val applied = runCatching {
                        LanguagePackFiles.loadSelected(newBase, systemCode)
                            ?.let { newBase.withLanguagePack(it) }
                    }.getOrNull()
                    if (applied != null) {
                        super.attachBaseContext(applied)
                        return
                    }
                    runCatching {
                        newBase.getSharedPreferences(
                            SettingsStore.PREFS_NAME,
                            Context.MODE_PRIVATE,
                        ).edit()
                            .putString(
                                SettingsStore.KEY_PACK_RECOVERY,
                                systemCode,
                            )
                            .commit()
                    }
                }
            }
        }
        val locale = when (language) {
            AppLanguage.PERSIAN.name -> Locale("fa")
            AppLanguage.ENGLISH.name -> Locale("en")
            else -> null
        }
        if (locale == null) {
            super.attachBaseContext(newBase)
        } else {
            Locale.setDefault(locale)
            val config = Configuration(newBase.resources.configuration)
            config.setLocale(locale)
            config.setLayoutDirection(locale)
            super.attachBaseContext(newBase.createConfigurationContext(config))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        container = AppContainer(applicationContext)
        // Idle auto-close closes the app, not just the service:
        // the service invokes this while an Activity exists.
        AppFinisher.finishActivity = { finishAndRemoveTask() }
        pendingExternalUris = extractExternalUris(intent)
        pendingShortcut = intent?.getStringExtra(EXTRA_SHORTCUT)
        pendingVoiceQuery = extractVoiceQuery(intent)
        setContent {
            val settings by container.settingsStore.settings.collectAsStateWithLifecycle()
            // W5 window behaviour, re-applied whenever the settings change.
            LaunchedEffect(
                settings.keepScreenOn,
                settings.hideStatusBar,
                settings.orientation,
            ) {
                if (settings.keepScreenOn) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                val insetsController =
                    WindowCompat.getInsetsController(window, window.decorView)
                if (settings.hideStatusBar) {
                    insetsController.systemBarsBehavior =
                        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    insetsController.hide(WindowInsetsCompat.Type.statusBars())
                } else {
                    insetsController.systemBarsBehavior =
                        WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
                    insetsController.show(WindowInsetsCompat.Type.statusBars())
                }
                requestedOrientation = when (settings.orientation) {
                    ScreenOrientation.SYSTEM -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    ScreenOrientation.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    ScreenOrientation.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                }
            }
            // Night schedule: NavoraTheme owns the boundary timer, so the
            // theme flips live at start/end hour while the app sits open.
            // A corrupt/missing installed theme falls back to the ready
            // theme; it can never break the app (phase 7 acceptance).
            // ThemeStore.get reads + decodes a file; doing it in
            // composition blocked the main thread on every theme switch
            // (and first frame). Load on IO; the ready theme shows until
            // it lands, a missing/corrupt file stays null as before.
            val fileTheme by produceState<FileTheme?>(
                initialValue = null,
                settings.activeFileThemeId,
            ) {
                value = withContext(Dispatchers.IO) {
                    container.themeStore.get(settings.activeFileThemeId)
                }
            }
            // Batch E day/night slots: same IO load as the legacy file
            // theme; a missing/corrupt slot theme stays null and the
            // slot's ready theme paints instead.
            val dayFileTheme by produceState<FileTheme?>(
                initialValue = null,
                settings.dayFileThemeId,
            ) {
                value = withContext(Dispatchers.IO) {
                    container.themeStore.get(settings.dayFileThemeId)
                }
            }
            val nightFileTheme by produceState<FileTheme?>(
                initialValue = null,
                settings.nightFileThemeId,
            ) {
                value = withContext(Dispatchers.IO) {
                    container.themeStore.get(settings.nightFileThemeId)
                }
            }
            // Darkness of the palette NavoraTheme will resolve, so the
            // cover tint is normalized for the right background. Same
            // pure resolver the theme paints from.
            val systemDark = isSystemInDarkTheme()
            val coverDark = AppearanceLogic.resolveTheme(
                settings = settings,
                systemDark = systemDark,
                nightNow = settings.nightScheduleEnabled &&
                    NightBoundary.isNightAt(
                        java.time.LocalDateTime.now().hour,
                        settings.nightStartHour,
                        settings.nightEndHour,
                    ),
                legacyFileThemeDark = fileTheme?.dark,
                dayFileThemeDark = dayFileTheme?.dark,
                nightFileThemeDark = nightFileTheme?.dark,
            ).dark
            // Adaptive cover tint: decode the current cover off-main
            // whenever the track (or darkness) changes; position ticks
            // never reach here (distinct on artwork+uri).
            val coverTintArgb by produceState<Long?>(
                initialValue = null,
                settings.adaptiveCoverTint,
                coverDark,
            ) {
                if (!settings.adaptiveCoverTint) {
                    value = null
                    return@produceState
                }
                container.controller.state
                    .map { it.currentTrack }
                    .distinctUntilChanged { a, b ->
                        a?.artworkUri == b?.artworkUri && a?.uri == b?.uri
                    }
                    .collectLatest { track ->
                        // Defer past the track-change transition: the
                        // tint snap recomposes the themed tree, and
                        // doing it mid-carousel was part of the
                        // test6 transition lag. Rapid skips cancel.
                        kotlinx.coroutines.delay(500L)
                        value = if (track == null) {
                            null
                        } else {
                            withContext(Dispatchers.IO) {
                                val bitmap = decodeCoverBitmap(
                                    applicationContext, track,
                                )
                                try {
                                    bitmap?.let {
                                        dominantCoverTint(it, coverDark)
                                    }
                                } finally {
                                    bitmap?.recycle()
                                }
                            }
                        }
                    }
            }
            var languageExiting by remember { mutableStateOf(false) }
            val languageReducedMotion = rememberReducedMotion()
            LaunchedEffect(languageExiting) {
                if (languageExiting) {
                    delay(380)
                    recreate()
                }
            }
            NavoraTheme(
                themeMode = settings.themeMode,
                nightScheduleEnabled = settings.nightScheduleEnabled,
                nightStartHour = settings.nightStartHour,
                nightEndHour = settings.nightEndHour,
                accent = settings.accent,
                readyTheme = settings.readyTheme,
                fontChoice = settings.fontChoice,
                textScalePercent = settings.textScalePercent,
                fileTheme = fileTheme,
                separateDayNightThemes = settings.separateDayNightThemes,
                dayReadyTheme = settings.dayReadyTheme,
                nightReadyTheme = settings.nightReadyTheme,
                dayFileTheme = dayFileTheme,
                nightFileTheme = nightFileTheme,
                adaptiveCoverTint = settings.adaptiveCoverTint,
                coverTintArgb = coverTintArgb,
                uiScalePercent = settings.uiScalePercent,
                layoutForce = settings.layoutForce,
                layoutSkin = settings.layoutSkin,
            ) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                  LanguageTransition(exiting = languageExiting) {
                    NavoraApp(
                        container = container,
                        settings = settings,
                        externalUris = pendingExternalUris,
                        onExternalConsumed = { pendingExternalUris = emptyList() },
                        onLanguageChanged = {
                            if (languageReducedMotion) {
                                recreate()
                            } else if (!languageExiting) {
                                languageExiting = true
                            }
                        },
                        shortcut = pendingShortcut,
                        onShortcutConsumed = { pendingShortcut = null },
                        voiceQuery = pendingVoiceQuery,
                        onVoiceQueryConsumed = { pendingVoiceQuery = null },
                    )
                  }
                }
            }
        }
    }

    override fun onPause() {
        super.onPause()
        // Settings durability: a fast kill after backgrounding must
        // not eat the last change still in its debounce window.
        if (::container.isInitialized) container.settingsStore.flush()
    }

    override fun onDestroy() {
        AppFinisher.finishActivity = null
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        pendingExternalUris = extractExternalUris(intent)
        pendingShortcut = intent.getStringExtra(EXTRA_SHORTCUT)
        pendingVoiceQuery = extractVoiceQuery(intent)
    }

    /**
     * Volume-button double-press inside the app (the reference player): every press
     * still changes the volume exactly as the system would — the key
     * is handed to super first — and a second press of the same
     * direction within the detector window additionally runs the
     * configured action. NONE (the default) leaves behaviour
     * completely unchanged. Long-press repeats only change volume.
     * In-app only by design: with the screen off or another app in
     * front, Android does not deliver volume keys here.
     */
    // ComponentActivity marks its override restricted; Activity's
    // dispatchKeyEvent is public API and super is the only correct
    // way to keep system volume behaviour.
    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val isVolumeKey = event.keyCode == KeyEvent.KEYCODE_VOLUME_UP ||
            event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
        if (!isVolumeKey || !::container.isInitialized) {
            return super.dispatchKeyEvent(event)
        }
        val settings = container.settingsStore.settings.value
        val action = if (event.keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
            settings.volumeUpDoublePress
        } else {
            settings.volumeDownDoublePress
        }
        if (action == ButtonAction.NONE) {
            volumeDoublePress.reset()
            return super.dispatchKeyEvent(event)
        }
        // Volume changes on every press, single or double.
        val handled = super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_DOWN) {
            if (event.repeatCount > 0) {
                // Holding the button is not a double-press.
                volumeDoublePress.reset()
            } else if (volumeDoublePress.onPress(event.keyCode, event.eventTime)) {
                executeVolumeDoublePressAction(action)
            }
        }
        return handled
    }

    /** Mirrors the service's button-action execution via the controller. */
    private fun executeVolumeDoublePressAction(action: ButtonAction) {
        val controller = container.controller
        when (action) {
            ButtonAction.NONE -> Unit
            ButtonAction.PLAY_PAUSE -> controller.togglePlayPause()
            ButtonAction.NEXT -> controller.next()
            // Previous track itself, not restart-if-deep.
            ButtonAction.PREVIOUS -> controller.previousTrack()
            ButtonAction.SEEK_FORWARD -> controller.seekForward()
            ButtonAction.SEEK_BACK -> controller.seekBackward()
            ButtonAction.STOP -> controller.stop()
            ButtonAction.FAVORITE -> controller.toggleFavoriteCurrent()
        }
    }

    /** Assistant/voice search: "play <query>" arrives as MEDIA_PLAY_FROM_SEARCH. */
    private fun extractVoiceQuery(intent: Intent?): String? {
        if (intent?.action != "android.media.action.MEDIA_PLAY_FROM_SEARCH") return null
        return intent.getStringExtra(android.app.SearchManager.QUERY)
            ?.trim()?.takeIf { it.isNotEmpty() }
            ?: intent.getStringExtra("query")?.trim()?.takeIf { it.isNotEmpty() }
            ?: ""
    }

    companion object {
        const val MAX_EXTERNAL_URIS = 500
        const val EXTRA_SHORTCUT = "shortcut"
        const val SHORTCUT_RESUME = "resume"
        const val SHORTCUT_SHUFFLE_ALL = "shuffle_all"
        const val SHORTCUT_FAVORITES = "favorites"
        const val SHORTCUT_NOW_PLAYING = "now_playing"
    }

    /**
     * Audio/playlist URIs from VIEW (one), SEND (one) and SEND_MULTIPLE
     * (many, in sender order). A hostile/buggy sender can put any type in
     * EXTRA_STREAM; the typed getters throw on a mismatch, so cast safely
     * and drop non-Uri entries. Capped so a share bomb cannot queue
     * thousands of tag reads.
     */
    private fun extractExternalUris(intent: Intent?): List<Uri> {
        val uris = when (intent?.action) {
            Intent.ACTION_VIEW -> listOfNotNull(intent.data)
            Intent.ACTION_SEND -> listOfNotNull(
                runCatching {
                    if (Build.VERSION.SDK_INT >= 33) {
                        intent.getParcelableExtra(
                            Intent.EXTRA_STREAM,
                            Uri::class.java,
                        )
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                    }
                }.getOrNull(),
            )
            Intent.ACTION_SEND_MULTIPLE -> runCatching {
                if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableArrayListExtra(
                        Intent.EXTRA_STREAM,
                        Uri::class.java,
                    )
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
                }
            }.getOrNull().orEmpty()
            else -> emptyList()
        }
        return uris.distinct().take(MAX_EXTERNAL_URIS)
    }
}

