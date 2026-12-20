package com.focuslauncher.app

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideOutVertically
import androidx.compose.ui.unit.IntOffset
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.focuslauncher.app.ui.FocusLauncherTheme
import com.focuslauncher.app.ui.HomeScreen
import com.focuslauncher.app.ui.SearchScreen
import com.focuslauncher.app.ui.SettingsScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        hideStatusBar()
        setContent {
            var appearance by remember { mutableStateOf(AppearanceStore.get(this)) }
            LaunchedEffect(appearance.background) { applyWindowBackground(appearance.background) }
            FocusLauncherTheme(appearance) {
                LauncherRoot(
                    appearance = appearance,
                    onAppearanceChange = {
                        AppearanceStore.set(this, it)
                        appearance = it
                    },
                )
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideStatusBar()
    }

    @Suppress("DEPRECATION")
    override fun onResume() {
        super.onResume()
        // Belt-and-suspenders alongside the no-animation window style in themes.xml —
        // returning to the home screen should feel like the OS surfacing again, not like
        // an app opening, even on OEM skins that don't fully honor the theme attribute.
        overridePendingTransition(0, 0)
    }

    /**
     * Wallpaper mode lets the system wallpaper show through a transparent window; every other
     * background is painted by the launcher on an opaque black window.
     */
    private fun applyWindowBackground(background: BackgroundChoice) {
        if (background == BackgroundChoice.WALLPAPER) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
            window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
            window.setBackgroundDrawable(ColorDrawable(Color.BLACK))
        }
    }

    private fun hideStatusBar() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.statusBars())
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }
}

private sealed class Screen {
    data object Home : Screen()
    data object Settings : Screen()
    data class Search(
        val onPicked: ((AppInfo) -> Unit)? = null,
        val returnTo: Screen = Home,
    ) : Screen()
}

/**
 * Soft, springy screen changes: search rises from below and sinks back; settings scales
 * gently in and out. Everything stays on black, so only shapes and text move.
 */
private fun screenTransition(from: Screen, to: Screen): ContentTransform {
    val rise = spring<IntOffset>(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)
    val fade = spring<Float>(dampingRatio = 1f, stiffness = Spring.StiffnessMedium)
    return when {
        to is Screen.Search ->
            fadeIn(fade) togetherWith fadeOut(fade)
        from is Screen.Search ->
            fadeIn(fade) togetherWith (slideOutVertically(rise) { it / 12 } + fadeOut(fade))
        else ->
            (scaleIn(fade, initialScale = 0.96f) + fadeIn(fade)) togetherWith
                (scaleOut(fade, targetScale = 0.96f) + fadeOut(fade))
    }
}

@OptIn(ExperimentalAnimationApi::class)
@Composable
private fun LauncherRoot(appearance: Appearance, onAppearanceChange: (Appearance) -> Unit) {
    val context = LocalContext.current
    // allApps is unfiltered (label overrides applied) so dial/gesture assignments keep
    // resolving even if the app gets hidden later; visibleApps/hiddenAppsList derive from it.
    // Querying + label-loading every installed app is the slowest thing the launcher does, so
    // it never runs on the main thread — the home screen draws immediately and the list fills in.
    var allApps by remember { mutableStateOf(emptyList<AppInfo>()) }
    var hiddenKeys by remember { mutableStateOf(HiddenAppsStore.getHiddenKeys(context)) }
    val visibleApps = remember(allApps, hiddenKeys) { allApps.filter { it.key !in hiddenKeys } }
    val hiddenAppsList = remember(allApps, hiddenKeys) { allApps.filter { it.key in hiddenKeys } }
    var dotKeys by remember { mutableStateOf(RadialMenuStore.getDotAppKeys(context)) }
    var dialVerticalOffsetDp by remember { mutableStateOf(RadialMenuStore.getVerticalOffsetDp(context)) }
    var gestureApps by remember {
        mutableStateOf(
            mapOf(
                SwipeGesture.LEFT to GestureAppStore.getAppKey(context, SwipeGesture.LEFT),
                SwipeGesture.RIGHT to GestureAppStore.getAppKey(context, SwipeGesture.RIGHT),
            )
        )
    }
    var screen by remember { mutableStateOf<Screen>(Screen.Home) }
    // Set when the launcher resets itself back to Home while hidden, so pressing Home lands
    // on the finished home screen instead of watching a crossfade play out.
    // Plain (non-snapshot) flag: it's consumed inside transitionSpec, which mustn't trigger recomposition.
    val skipNextTransition = remember { AtomicBoolean(false) }
    val coroutineScope = rememberCoroutineScope()

    fun refreshApps() {
        coroutineScope.launch {
            allApps = withContext(Dispatchers.Default) { AppRepository.getInstalledApps(context) }
        }
    }

    fun setDialVerticalOffset(offsetDp: Float) {
        RadialMenuStore.setVerticalOffsetDp(context, offsetDp)
        dialVerticalOffsetDp = RadialMenuStore.getVerticalOffsetDp(context)
    }

    fun refreshHidden() {
        hiddenKeys = HiddenAppsStore.getHiddenKeys(context)
    }

    fun refreshDotApps() {
        dotKeys = RadialMenuStore.getDotAppKeys(context)
    }

    fun refreshGestureApps() {
        gestureApps = mapOf(
            SwipeGesture.LEFT to GestureAppStore.getAppKey(context, SwipeGesture.LEFT),
            SwipeGesture.RIGHT to GestureAppStore.getAppKey(context, SwipeGesture.RIGHT),
        )
    }

    /** Dot apps that still resolve, each with its index in the stored list. */
    fun resolveDotApps(): List<IndexedValue<AppInfo>> =
        dotKeys.withIndex().mapNotNull { (i, key) -> AppRepository.findByKey(allApps, key)?.let { IndexedValue(i, it) } }

    fun resolveGestureApp(gesture: SwipeGesture): AppInfo? =
        gestureApps[gesture]?.let { key -> AppRepository.findByKey(allApps, key) }

    LaunchedEffect(Unit) { refreshApps() }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                // Reset while we're off-screen rather than on resume, so the switch back to
                // Home has already happened by the time the launcher is visible again.
                Lifecycle.Event.ON_STOP -> if (screen != Screen.Home) {
                    skipNextTransition.set(true)
                    screen = Screen.Home
                }
                Lifecycle.Event.ON_RESUME -> {
                    refreshApps()
                    refreshDotApps()
                    refreshGestureApps()
                    if (screen != Screen.Home) {
                        skipNextTransition.set(true)
                        screen = Screen.Home
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    DisposableEffect(Unit) {
        val receiver = PackageChangeReceiver.register(context) {
            refreshApps()
        }
        onDispose { context.unregisterReceiver(receiver) }
    }

    AnimatedContent(
        targetState = screen,
        // A quick crossfade rather than a sliding "sheet" — screens should read as the
        // same persistent OS surface changing state, not as separate apps opening on top.
        transitionSpec = {
            if (skipNextTransition.getAndSet(false)) {
                EnterTransition.None togetherWith ExitTransition.None
            } else {
                screenTransition(initialState, targetState)
            }
        },
        label = "screenTransition"
    ) { currentScreen ->
        when (currentScreen) {
            is Screen.Home -> {
                // A launcher's home screen shouldn't be dismissible with back.
                BackHandler(enabled = true) {}
                HomeScreen(
                    dotApps = resolveDotApps().map { it.value },
                    onLaunch = { AppRepository.launchApp(context, it) },
                    onOpenSearch = { screen = Screen.Search(returnTo = Screen.Home) },
                    onOpenSettings = { screen = Screen.Settings },
                    onSwipeLeft = {
                        val override = resolveGestureApp(SwipeGesture.LEFT)
                        if (override != null) AppRepository.launchApp(context, override) else AppRepository.launchCamera(context)
                    },
                    onSwipeRight = {
                        val override = resolveGestureApp(SwipeGesture.RIGHT)
                        if (override != null) AppRepository.launchApp(context, override) else AppRepository.launchContacts(context)
                    },
                    onSwipeDown = { AppRepository.expandNotifications(context) },
                    dialVerticalOffset = dialVerticalOffsetDp.dp,
                )
            }
            is Screen.Settings -> {
                SettingsScreen(
                    appearance = appearance,
                    onAppearanceChange = onAppearanceChange,
                    dotApps = resolveDotApps(),
                    onAddDotApp = {
                        screen = Screen.Search(
                            onPicked = { app ->
                                RadialMenuStore.addApp(context, app.key)
                                refreshDotApps()
                            },
                            returnTo = Screen.Settings,
                        )
                    },
                    onReplaceDotApp = { index ->
                        screen = Screen.Search(
                            onPicked = { app ->
                                RadialMenuStore.replaceAt(context, index, app.key)
                                refreshDotApps()
                            },
                            returnTo = Screen.Settings,
                        )
                    },
                    onRemoveDotApp = { index ->
                        RadialMenuStore.removeAt(context, index)
                        refreshDotApps()
                    },
                    onMoveDotAppUp = { index ->
                        // Move above the previous app that still resolves (skipping uninstalled ones).
                        val visible = resolveDotApps().map { it.index }
                        val pos = visible.indexOf(index)
                        if (pos > 0) {
                            RadialMenuStore.move(context, index, visible[pos - 1])
                            refreshDotApps()
                        }
                    },
                    resolveGesture = { gesture -> resolveGestureApp(gesture) },
                    onPickGesture = { gesture ->
                        screen = Screen.Search(
                            onPicked = { app ->
                                GestureAppStore.setAppKey(context, gesture, app.key)
                                refreshGestureApps()
                            },
                            returnTo = Screen.Settings,
                        )
                    },
                    onClearGesture = { gesture ->
                        GestureAppStore.setAppKey(context, gesture, null)
                        refreshGestureApps()
                    },
                    hiddenApps = hiddenAppsList,
                    dialVerticalOffsetDp = dialVerticalOffsetDp,
                    onDialVerticalOffsetChange = { offsetDp -> setDialVerticalOffset(offsetDp) },
                    onUnhideApp = { app ->
                        HiddenAppsStore.setHidden(context, app.key, false)
                        refreshHidden()
                    },
                    onClose = { screen = Screen.Home },
                )
            }
            is Screen.Search -> {
                SearchScreen(
                    apps = visibleApps,
                    onLaunch = { AppRepository.launchApp(context, it) },
                    onClose = { screen = currentScreen.returnTo },
                    onPick = currentScreen.onPicked,
                    onUninstallApp = { app -> AppRepository.requestUninstall(context, app) },
                    onRenameApp = { app, newLabel ->
                        AppLabelStore.setCustomLabel(context, app.key, newLabel)
                        refreshApps()
                    },
                    onHideApp = { app ->
                        HiddenAppsStore.setHidden(context, app.key, true)
                        refreshHidden()
                    },
                )
            }
        }
    }
}
