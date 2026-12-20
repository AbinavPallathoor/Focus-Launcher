package com.focuslauncher.app.ui

import android.Manifest
import android.graphics.Rect
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.key
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.focuslauncher.app.AppInfo
import com.focuslauncher.app.CalendarRepository
import com.focuslauncher.app.DeviceUsage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

private const val SWIPE_UP_OPEN_THRESHOLD_PX = -60f
private const val SWIPE_DOWN_OPEN_THRESHOLD_PX = 60f
private const val SWIPE_HORIZONTAL_THRESHOLD_PX = 90f
private const val SCREEN_TIME_POLL_MS = 60_000L

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    dotApps: List<AppInfo>,
    onLaunch: (AppInfo) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onSwipeLeft: () -> Unit,
    onSwipeRight: () -> Unit,
    onSwipeDown: () -> Unit,
    dialVerticalOffset: Dp,
) {
    val context = LocalContext.current
    val time = rememberCurrentTime()
    val dateText = remember(time) { SimpleDateFormat("EEE, d MMM", Locale.getDefault()).format(Date()) }
    var accumulatedDx by remember { mutableStateOf(0f) }
    var accumulatedDy by remember { mutableStateOf(0f) }
    var gestureResolved by remember { mutableStateOf(false) }
    val view = LocalView.current

    // Usage stats and calendar queries are binder/content-provider round trips — they run off the
    // main thread so the home screen's first frame never waits on them.
    var hasUsageAccess by remember { mutableStateOf(true) }
    var screenTimeMillis by remember { mutableStateOf<Long?>(null) }

    var hasCalendarPermission by remember { mutableStateOf(CalendarRepository.hasPermission(context)) }
    var upcomingEvents by remember { mutableStateOf(emptyList<CalendarRepository.UpcomingEvent>()) }
    val calendarPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasCalendarPermission = granted }

    LaunchedEffect(Unit) {
        while (true) {
            withContext(Dispatchers.IO) {
                val usageAccess = DeviceUsage.hasUsageAccess(context)
                val millis = if (usageAccess) DeviceUsage.todayScreenTimeMillis(context) else null
                val calendarPermission = CalendarRepository.hasPermission(context)
                val events = if (calendarPermission) CalendarRepository.getUpcomingEvents(context, limit = 3) else emptyList()
                withContext(Dispatchers.Main) {
                    hasUsageAccess = usageAccess
                    screenTimeMillis = millis
                    hasCalendarPermission = calendarPermission
                    upcomingEvents = events
                }
            }
            delay(SCREEN_TIME_POLL_MS)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(LocalLook.current.screen)
            .onGloballyPositioned { coordinates ->
                // Claim the bottom strip from the system's edge gesture nav so a swipe
                // starting near the bottom still reaches our own drag detector below.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val bounds = coordinates.boundsInWindow()
                    val exclusionHeightPx = 48 * view.resources.displayMetrics.density
                    view.systemGestureExclusionRects = listOf(
                        Rect(
                            bounds.left.toInt(),
                            (bounds.bottom - exclusionHeightPx).toInt(),
                            bounds.right.toInt(),
                            bounds.bottom.toInt()
                        )
                    )
                }
            }
            // Swipe up anywhere on the home screen opens search; swipe left/right trigger
            // their own quick actions. A plain tap is unaffected since no drag occurs.
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = {
                        accumulatedDx = 0f
                        accumulatedDy = 0f
                        gestureResolved = false
                    },
                    onDrag = dragHandler@{ change, amount ->
                        if (gestureResolved) return@dragHandler
                        accumulatedDx += amount.x
                        accumulatedDy += amount.y
                        val absDx = abs(accumulatedDx)
                        val absDy = abs(accumulatedDy)
                        when {
                            accumulatedDy < SWIPE_UP_OPEN_THRESHOLD_PX && absDy > absDx -> {
                                change.consume()
                                gestureResolved = true
                                onOpenSearch()
                            }
                            accumulatedDy > SWIPE_DOWN_OPEN_THRESHOLD_PX && absDy > absDx -> {
                                change.consume()
                                gestureResolved = true
                                onSwipeDown()
                            }
                            absDx > SWIPE_HORIZONTAL_THRESHOLD_PX && absDx > absDy -> {
                                change.consume()
                                gestureResolved = true
                                if (accumulatedDx < 0) onSwipeLeft() else onSwipeRight()
                            }
                        }
                    }
                )
            }
    ) {
        val entered = remember { MutableTransitionState(false).apply { targetState = true } }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Clock + date: long-press opens settings.
            Column(
                modifier = Modifier
                    .padding(top = 84.dp)
                    .combinedClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                        onLongClick = onOpenSettings,
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                StaggeredEnter(entered, index = 0) { StyledClock(time = time) }
                StaggeredEnter(entered, index = 1) {
                    Row(
                        modifier = Modifier.padding(top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(text = dateText, style = MaterialTheme.typography.bodyLarge, color = SubtextGrey)
                        val usageText = when {
                            !hasUsageAccess -> "Enable screen time"
                            else -> screenTimeMillis?.let { DeviceUsage.formatDuration(it) }
                        }
                        if (usageText != null) {
                            Box(
                                modifier = Modifier
                                    .padding(horizontal = 10.dp)
                                    .size(4.dp)
                                    .background(LineGrey, CircleShape)
                            )
                            Text(
                                text = usageText,
                                style = MaterialTheme.typography.bodyLarge,
                                color = SubtextGrey,
                                maxLines = 1,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable(enabled = !hasUsageAccess) {
                                        DeviceUsage.openUsageAccessSettings(context)
                                    }
                            )
                        }
                    }
                }
            }

            StaggeredEnter(entered, index = 2) {
                EventsCard(
                    hasPermission = hasCalendarPermission,
                    events = upcomingEvents,
                    onRequestPermission = {
                        calendarPermissionLauncher.launch(Manifest.permission.READ_CALENDAR)
                    },
                    modifier = Modifier
                        .padding(top = 40.dp)
                        .widthIn(max = 420.dp)
                        .fillMaxWidth(),
                )
            }
        }

        DotLauncher(
            apps = dotApps,
            onLaunch = onLaunch,
            verticalOffset = dialVerticalOffset,
        )
    }
}

/** Fades and floats a home element up into place, each [index] a beat after the previous. */
@Composable
private fun StaggeredEnter(
    state: MutableTransitionState<Boolean>,
    index: Int,
    content: @Composable () -> Unit,
) {
    val delayMs = index * 60
    AnimatedVisibility(
        visibleState = state,
        enter = fadeIn(tween(420, delayMillis = delayMs)) +
            slideInVertically(tween(520, delayMillis = delayMs, easing = FastOutSlowInEasing)) { it / 3 },
    ) { content() }
}

/** Up to three upcoming events in a rounded hairline outline on black. */
@Composable
private fun EventsCard(
    hasPermission: Boolean,
    events: List<CalendarRepository.UpcomingEvent>,
    onRequestPermission: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = MaterialTheme.shapes.large
    Column(
        modifier = modifier
            .clip(shape)
            .styledOutline(LocalLook.current, shape)
            .clickable(enabled = !hasPermission, onClick = onRequestPermission)
            .animateContentSize(Motion.soft())
            .padding(horizontal = 22.dp, vertical = 18.dp),
    ) {
        when {
            !hasPermission -> Text("Enable calendar", style = MaterialTheme.typography.bodyMedium)
            events.isEmpty() -> Text("No upcoming events", style = MaterialTheme.typography.bodyMedium)
            else -> events.forEachIndexed { index, event ->
                // Keyed per event so a newly arriving event animates in on its own.
                key(event.title, event.startMillis) {
                    val shown = remember { MutableTransitionState(false).apply { targetState = true } }
                    AnimatedVisibility(
                        visibleState = shown,
                        enter = fadeIn(tween(360, delayMillis = 80 * index)) +
                            expandVertically(Motion.soft()),
                    ) {
                        Row(
                            modifier = Modifier.padding(top = if (index == 0) 0.dp else 14.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 7.dp, end = 14.dp)
                                    .size(6.dp)
                                    .background(if (index == 0) PureWhite else SubtextGrey, CircleShape)
                            )
                            Column {
                                Text(
                                    text = event.title,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = PureWhite,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = CalendarRepository.formatEventWhen(event),
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
