package com.focuslauncher.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.focuslauncher.app.LauncherStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.TextStyle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Large, light text clock. Each character animates on its own, so only the digits that
 * actually change roll softly upward while the rest stay still.
 */
@Composable
fun SoftClock(
    time: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.displayLarge,
) {
    // Tabular figures keep every digit the same width, so the clock never shifts sideways
    // when a minute changes.
    val digitStyle = remember(style) { style.copy(fontFeatureSettings = "tnum") }
    Row(
        modifier = modifier.animateContentSize(Motion.soft()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Keyed from the right, so "9:59" -> "10:00" keeps the minute digits in place and
        // only the new leading hour digit appears.
        time.forEachIndexed { index, ch ->
            key(time.length - index) {
                AnimatedContent(
                    targetState = ch,
                    transitionSpec = {
                        (slideInVertically(Motion.softOffset) { it / 2 } + fadeIn(Motion.soft())) togetherWith
                            (slideOutVertically(Motion.softOffset) { -it / 2 } + fadeOut(Motion.quick())) using
                            SizeTransform(clip = false)
                    },
                    label = "clockChar",
                ) { c ->
                    Text(
                        text = c.toString(),
                        style = digitStyle,
                        color = if (c == ':') SubtextGrey else PureWhite,
                    )
                }
            }
        }
    }
}

/** The home clock in the current style. */
@Composable
fun StyledClock(time: String, modifier: Modifier = Modifier) {
    when (LocalLook.current.style) {
        LauncherStyle.DOT_MATRIX -> DotMatrixClock(time, modifier)
        LauncherStyle.STACK -> StackedClock(time, modifier)
        else -> SoftClock(time, modifier)
    }
}

/** Hours stacked over minutes, like the lock-screen clock. */
@Composable
private fun StackedClock(time: String, modifier: Modifier = Modifier) {
    val parts = time.split(":")
    val style = MaterialTheme.typography.displayLarge
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        SoftClock(parts.getOrElse(0) { "" }, style = style.copy(lineHeight = style.fontSize * 0.9f))
        SoftClock(
            parts.getOrElse(1) { "" },
            style = style.copy(lineHeight = style.fontSize * 0.9f),
        )
    }
}

/** 5 rows x 3 columns per digit, 1 column for the colon. '1' = lit. */
private val DIGIT_PATTERNS: Map<Char, List<String>> = mapOf(
    '0' to listOf("111", "101", "101", "101", "111"),
    '1' to listOf("010", "110", "010", "010", "111"),
    '2' to listOf("111", "001", "111", "100", "111"),
    '3' to listOf("111", "001", "111", "001", "111"),
    '4' to listOf("101", "101", "111", "001", "001"),
    '5' to listOf("111", "100", "111", "001", "111"),
    '6' to listOf("111", "100", "111", "101", "111"),
    '7' to listOf("111", "001", "001", "001", "001"),
    '8' to listOf("111", "101", "111", "101", "111"),
    '9' to listOf("111", "101", "111", "001", "111"),
    ':' to listOf("0", "1", "0", "1", "0"),
)

/**
 * Round-dot matrix clock. Unlit dots stay faintly visible so the grid reads as a display;
 * when the minute changes, dots swell or shrink into their new state with a soft spring.
 */
@Composable
fun DotMatrixClock(
    time: String,
    modifier: Modifier = Modifier,
    dot: Dp = 15.dp,
    gap: Dp = 5.dp,
    charGap: Dp = 15.dp,
) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(charGap)) {
        time.forEachIndexed { index, ch ->
            val pattern = DIGIT_PATTERNS[ch] ?: return@forEachIndexed
            key(time.length - index) {
                Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                    pattern.forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                            row.forEach { bit ->
                                val lit = bit == '1'
                                val p by animateFloatAsState(if (lit) 1f else 0f, Motion.bouncy(), label = "dot")
                                Box(
                                    modifier = Modifier
                                        .size(dot)
                                        .graphicsLayer {
                                            val s = 0.42f + 0.58f * p
                                            scaleX = s
                                            scaleY = s
                                        }
                                        .background(lerp(LineGrey, if (ch == ':') SubtextGrey else PureWhite, p.coerceIn(0f, 1f)), CircleShape)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Ticking 12-hour hh:mm clock (zero-padded, no AM/PM), re-rendered on each minute boundary. */
@Composable
fun rememberCurrentTime(): String {
    val formatter = remember { SimpleDateFormat("hh:mm", Locale.getDefault()) }
    var time by remember { mutableStateOf(formatter.format(Date())) }

    LaunchedEffect(Unit) {
        while (true) {
            time = formatter.format(Date())
            val now = Calendar.getInstance()
            val millisToNextMinute = 60_000L - (now.get(Calendar.SECOND) * 1000L + now.get(Calendar.MILLISECOND))
            delay(millisToNextMinute.coerceAtLeast(1_000L))
        }
    }

    // The delay() above only fires on its own schedule, which Android can push back once the
    // screen is off (Doze/background throttling) — without this, waking the device could show
    // a stale minute for a while until that delayed tick finally catches up on its own. Resync
    // immediately the moment the launcher is actually seen again instead of waiting for it.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                time = formatter.format(Date())
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    return time
}
