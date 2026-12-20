package com.focuslauncher.app.ui

import android.provider.Settings
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.focuslauncher.app.AppInfo
import com.focuslauncher.app.RingMode
import kotlinx.coroutines.delay
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** "Google Photos" -> "GP", "Chrome" -> "CH". */
internal fun abbreviate(label: String): String {
    val words = label.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    return when {
        words.size >= 2 -> (words[0].take(1) + words[1].take(1)).uppercase()
        words.size == 1 -> words[0].take(2).uppercase()
        else -> ""
    }
}

internal val DOT_NODE_DIAMETER = 52.dp
private val NODE_SPACING = 62.dp           // distance along the ring between neighbouring node centres
private val NAMED_NODE_SPACING = 84.dp     // wider, so names under the circles don't collide
private val MIN_RADIUS = 96.dp
private val DOT_SIZE = 12.dp
private val DOT_HIT_DIAMETER = 88.dp
private val DEAD_ZONE = 34.dp
private val LABEL_ICON_SIZE = 64.dp
private val LABEL_BLOCK_HEIGHT = 120.dp              // finger this close to the centre selects nothing

/** Ring radius for [count] apps: constant spacing, never tighter than [MIN_RADIUS]. */
internal fun dotRingRadius(count: Int, named: Boolean = false): Dp {
    val spacing = if (named) NAMED_NODE_SPACING else NODE_SPACING
    return maxOf(MIN_RADIUS.value, spacing.value * count / (2f * Math.PI.toFloat())).dp
}

/** The biggest ring (12 apps) plus a node and a margin: the dot sits this far above the nav bar. */
internal fun dotLift(named: Boolean): Dp =
    dotRingRadius(12, named) + DOT_NODE_DIAMETER / 2 + 44.dp + (if (named) 24.dp else 0.dp)

/** Angle of node [index] of [count], starting straight up and going clockwise (radians). */
private fun nodeAngle(index: Int, count: Int): Float =
    (-Math.PI / 2 + 2 * Math.PI * index / count).toFloat()

/**
 * Where each of [count] nodes sits, relative to the dot's centre (negative y is up): a full
 * ring, evenly spaced, first app at the top, clockwise. The radius grows with the count so
 * spacing stays constant: compact with a few apps, wider with twelve.
 */
internal fun dotLayout(count: Int, named: Boolean = false): List<DpOffset> {
    if (count <= 0) return emptyList()
    val r = dotRingRadius(count, named).value
    return List(count) { i ->
        val a = nodeAngle(i, count)
        DpOffset((r * cos(a)).dp, (r * sin(a)).dp)
    }
}

/** The system animator scale, so staggers follow the phone's animation speed like springs do. */
@Composable
private fun rememberAnimatorScale(): Float {
    val context = LocalContext.current
    return remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }
}

/**
 * The home screen's single app dot, centred near the bottom. Hold it and slide onto an app
 * (a haptic tick marks each one), release to launch; or tap it to leave it open and tap an
 * app. Fills the whole screen so its open state can dim everything behind it to black.
 */
@Composable
fun DotLauncher(
    apps: List<AppInfo>,
    onLaunch: (AppInfo) -> Unit,
    modifier: Modifier = Modifier,
    verticalOffset: Dp = 0.dp,
) {
    var open by remember { mutableStateOf(false) }
    var sticky by remember { mutableStateOf(false) }
    var selectedKey by remember { mutableStateOf<String?>(null) }
    val view = LocalView.current
    val density = LocalDensity.current
    val animatorScale = rememberAnimatorScale()

    fun close() {
        open = false
        sticky = false
        selectedKey = null
    }

    fun launch(app: AppInfo) {
        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        onLaunch(app)
        close()
    }

    BackHandler(enabled = open) { close() }

    val look = LocalLook.current
    // Icons are decoded ahead of time so nothing pops in empty when the ring opens.
    PreloadAppIcons(apps, LABEL_ICON_SIZE)
    if (look.ringMode != RingMode.LETTERS) PreloadAppIcons(apps, nodeIconSize(DOT_NODE_DIAMETER))

    val scrim by animateFloatAsState(if (open) 1f else 0f, Motion.quick(), label = "dotScrim")
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val named = look.ringMode == RingMode.ICONS_AND_NAMES
        val layout = remember(apps.size, named) { dotLayout(apps.size, named) }
        val dotCenterX = maxWidth / 2
        val dotCenterY = maxHeight - navBottom - dotLift(named) - verticalOffset
        val topOfArc = layout.minOfOrNull { it.y } ?: (-MIN_RADIUS)

        /** Radial selection: past the dead zone, the app in the finger's direction. */
        fun nearest(offsetPx: Offset): String? {
            if (apps.isEmpty()) return null
            if (offsetPx.getDistance() < with(density) { DEAD_ZONE.toPx() }) return null
            val n = apps.size
            // Angle from straight up, clockwise, in [0, 2π).
            var a = atan2(offsetPx.y, offsetPx.x) + (Math.PI / 2).toFloat()
            val twoPi = (2 * Math.PI).toFloat()
            a = ((a % twoPi) + twoPi) % twoPi
            val index = ((a / twoPi) * n + 0.5f).toInt() % n
            return apps[index].key
        }

        // Black scrim + outside-tap catcher while open.
        if (scrim > 0.001f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = scrim }
                    .background(look.solid.copy(alpha = 0.92f))
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown().consume()
                            do {
                                val event = awaitPointerEvent()
                                event.changes.forEach { it.consume() }
                            } while (event.changes.any { it.pressed })
                            close()
                        }
                    }
            )

            // Greyscale icon + name of the app under the finger, floating above the ring.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .offset(y = dotCenterY + topOfArc - DOT_NODE_DIAMETER / 2 - 28.dp - LABEL_BLOCK_HEIGHT)
                    .size(width = maxWidth, height = LABEL_BLOCK_HEIGHT)
                    .graphicsLayer { alpha = scrim },
                contentAlignment = Alignment.BottomCenter,
            ) {
                val selectedApp = apps.firstOrNull { it.key == selectedKey }
                AnimatedContent(
                    targetState = selectedApp,
                    contentKey = { it?.key },
                    transitionSpec = {
                        (fadeIn(Motion.soft()) + scaleIn(Motion.bouncy(), initialScale = 0.85f) +
                            slideInVertically(Motion.softOffset) { it / 4 }) togetherWith
                            (fadeOut(Motion.quick()) + scaleOut(Motion.quick(), targetScale = 0.9f))
                    },
                    contentAlignment = Alignment.BottomCenter,
                    label = "dotLabel",
                ) { app ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        when {
                            apps.isEmpty() -> Text(
                                text = "Long-press the clock to add apps",
                                style = MaterialTheme.typography.bodyMedium,
                                textAlign = TextAlign.Center,
                            )
                            app != null -> {
                                GreyscaleAppIcon(app, LABEL_ICON_SIZE, Modifier.size(LABEL_ICON_SIZE))
                                Text(
                                    text = app.label,
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = PureWhite,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = 12.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // App nodes, springing out of the dot one after another.
        apps.forEachIndexed { index, app ->
            key(app.key) {
                val target = layout.getOrElse(index) { DpOffset.Zero }
                val progress = remember { Animatable(0f) }
                LaunchedEffect(open) {
                    if (open) {
                        delay((index * 24 * animatorScale).toLong())
                        progress.animateTo(1f, Motion.bouncy())
                    } else {
                        delay(((apps.size - 1 - index) * 10 * animatorScale).toLong())
                        progress.animateTo(0f, Motion.quick())
                    }
                }
                // Positions spring to their new place when apps are added or removed.
                val tx by animateFloatAsState(target.x.value, Motion.soft(), label = "nodeX")
                val ty by animateFloatAsState(target.y.value, Motion.soft(), label = "nodeY")
                val p = progress.value
                if (p > 0.001f) {
                    DotNode(
                        app = app,
                        selected = selectedKey == app.key,
                        modifier = Modifier
                            .offset {
                                IntOffset(
                                    ((dotCenterX + (tx * p).dp - DOT_NODE_DIAMETER / 2).toPx()).roundToInt(),
                                    ((dotCenterY + (ty * p).dp - DOT_NODE_DIAMETER / 2).toPx()).roundToInt(),
                                )
                            }
                            .graphicsLayer {
                                val s = 0.35f + 0.65f * p
                                scaleX = s
                                scaleY = s
                                alpha = p.coerceIn(0f, 1f)
                            }
                            .pointerInput(app.key, sticky) {
                                if (!sticky) return@pointerInput
                                awaitEachGesture {
                                    awaitFirstDown().consume()
                                    selectedKey = app.key
                                    var up = false
                                    do {
                                        val event = awaitPointerEvent()
                                        event.changes.forEach { it.consume() }
                                        up = event.changes.none { it.pressed }
                                    } while (!up)
                                    launch(app)
                                }
                            },
                    )
                }
            }
        }

        // The dot itself: still at rest, swells while open.
        val openScale by animateFloatAsState(if (open) 1.7f else 1f, Motion.bouncy(), label = "dotOpenScale")
        val dotColor by animateColorAsState(if (open) PureWhite else SubtextGrey, Motion.soft(), label = "dotColor")

        Box(
            modifier = Modifier
                .offset(x = dotCenterX - DOT_HIT_DIAMETER / 2, y = dotCenterY - DOT_HIT_DIAMETER / 2)
                .size(DOT_HIT_DIAMETER)
                .pointerInput(apps) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        val wasSticky = sticky
                        val center = Offset(size.width / 2f, size.height / 2f)
                        open = true
                        sticky = false
                        selectedKey = null
                        var moved = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            change.consume()
                            if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
                            val hit = nearest(change.position - center)
                            if (hit != selectedKey) {
                                if (hit != null) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                selectedKey = hit
                            }
                            if (!change.pressed) break
                        }
                        val chosen = apps.firstOrNull { it.key == selectedKey }
                        when {
                            chosen != null -> launch(chosen)
                            !moved && !wasSticky -> sticky = true   // a tap: stay open
                            else -> close()
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(DOT_SIZE)
                    .graphicsLayer {
                        scaleX = openScale
                        scaleY = openScale
                        alpha = if (open) 1f else 0.75f
                    }
                    .background(dotColor, CircleShape)
            )
        }
    }
}

internal fun nodeIconSize(diameter: Dp): Dp = diameter * 0.74f

@Composable
internal fun DotNode(
    app: AppInfo?,
    selected: Boolean,
    modifier: Modifier = Modifier,
    diameter: Dp = DOT_NODE_DIAMETER,
    showName: Boolean = LocalLook.current.ringMode == RingMode.ICONS_AND_NAMES,
) {
    val look = LocalLook.current
    val scale by animateFloatAsState(if (selected) 1.18f else 1f, Motion.bouncy(), label = "nodeScale")
    val ring by animateColorAsState(if (selected) PureWhite else LineGrey, Motion.soft(), label = "nodeRing")
    val ringWidth by animateFloatAsState(if (selected) 2.5f else 1f, Motion.soft(), label = "nodeRingWidth")
    val letters = look.ringMode == RingMode.LETTERS || app == null
    val fill by animateColorAsState(if (selected && letters) PureWhite else look.solid, Motion.soft(), label = "nodeFill")
    val ink by animateColorAsState(if (selected && letters) PureBlack else PureWhite, Motion.soft(), label = "nodeInk")
    Box(
        modifier = modifier
            .size(diameter)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(diameter)
                .background(fill, CircleShape)
                .border(BorderStroke(ringWidth.dp, ring), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (letters) {
                Text(
                    text = app?.let { abbreviate(it.label) } ?: "+",
                    style = if (diameter < 40.dp) MaterialTheme.typography.labelMedium else MaterialTheme.typography.titleMedium,
                    color = if (app == null) SubtextGrey else ink,
                    maxLines = 1,
                )
            } else {
                val iconSize = nodeIconSize(diameter)
                GreyscaleAppIcon(app!!, iconSize, Modifier.size(iconSize).clip(CircleShape))
            }
        }
        if (showName && app != null) {
            Text(
                text = app.label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) PureWhite else SubtextGrey,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .requiredWidth(diameter + 26.dp)
                    .offset(y = diameter / 2 + 12.dp),
            )
        }
    }
}

/**
 * Settings preview of the dot's real layout, scaled down. Nodes spring to their new spots
 * as apps are added or removed. [selectedIndex] highlights one node.
 */
@Composable
fun DotLayoutPreview(
    apps: List<AppInfo>,
    selectedIndex: Int?,
    modifier: Modifier = Modifier,
    scale: Float = 0.62f,
) {
    BoxWithConstraints(modifier = modifier) {
        val layout = dotLayout(apps.size)
        val node = DOT_NODE_DIAMETER * scale
        val cx = maxWidth / 2
        val cy = maxHeight / 2
        Box(
            modifier = Modifier
                .offset(x = cx - 5.dp, y = cy - 5.dp)
                .size(10.dp)
                .background(PureWhite, CircleShape)
        )
        apps.forEachIndexed { index, app ->
            key(app.key) {
                val t = layout.getOrElse(index) { DpOffset.Zero }
                val tx by animateFloatAsState(t.x.value * scale, Motion.bouncy(), label = "pvX")
                val ty by animateFloatAsState(t.y.value * scale, Motion.bouncy(), label = "pvY")
                val appear = remember { Animatable(0f) }
                LaunchedEffect(Unit) { appear.animateTo(1f, Motion.bouncy()) }
                DotNode(
                    app = app,
                    selected = selectedIndex == index,
                    diameter = node,
                    showName = false,
                    modifier = Modifier
                        .offset(x = cx + tx.dp - node / 2, y = cy + ty.dp - node / 2)
                        .graphicsLayer {
                            scaleX = appear.value
                            scaleY = appear.value
                            alpha = appear.value.coerceIn(0f, 1f)
                        },
                )
            }
        }
    }
}
