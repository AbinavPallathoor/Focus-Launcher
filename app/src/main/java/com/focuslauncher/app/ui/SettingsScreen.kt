package com.focuslauncher.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import com.focuslauncher.app.AppInfo
import com.focuslauncher.app.Appearance
import com.focuslauncher.app.BackgroundChoice
import com.focuslauncher.app.LauncherStyle
import com.focuslauncher.app.RingMode
import com.focuslauncher.app.MAX_DOT_APPS
import com.focuslauncher.app.RADIAL_OFFSET_MAX_DP
import com.focuslauncher.app.RADIAL_OFFSET_MIN_DP
import com.focuslauncher.app.SwipeGesture

/**
 * Gesture overrides, the home dot's apps (one ordered list of up to [MAX_DOT_APPS]) and its
 * height, and hidden apps. [dotApps] pairs each app with its index in the stored list.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SettingsScreen(
    appearance: Appearance,
    onAppearanceChange: (Appearance) -> Unit,
    dotApps: List<IndexedValue<AppInfo>>,
    onAddDotApp: () -> Unit,
    onReplaceDotApp: (index: Int) -> Unit,
    onRemoveDotApp: (index: Int) -> Unit,
    onMoveDotAppUp: (index: Int) -> Unit,
    resolveGesture: (gesture: SwipeGesture) -> AppInfo?,
    onPickGesture: (gesture: SwipeGesture) -> Unit,
    onClearGesture: (gesture: SwipeGesture) -> Unit,
    hiddenApps: List<AppInfo>,
    onUnhideApp: (AppInfo) -> Unit,
    dialVerticalOffsetDp: Float,
    onDialVerticalOffsetChange: (Float) -> Unit,
    onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(LocalLook.current.overlay)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 20.dp),
    ) {
        item {
            Text(
                text = "Settings",
                style = MaterialTheme.typography.headlineLarge,
                modifier = Modifier.padding(start = 8.dp, top = 40.dp, bottom = 8.dp),
            )
        }

        item { SectionHeader("Style") }
        item {
            Group {
                // Live preview of the home clock in the selected style.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    androidx.compose.animation.Crossfade(appearance.style, label = "stylePreview") {
                        Box(
                            modifier = Modifier.graphicsLayer {
                                scaleX = 0.5f
                                scaleY = 0.5f
                            },
                        ) { StyledClock(time = rememberCurrentTime()) }
                    }
                }
                ChoiceRow(
                    options = LauncherStyle.values().toList(),
                    selected = appearance.style,
                    label = { it.title },
                    onSelect = { onAppearanceChange(appearance.copy(style = it)) },
                )
            }
        }

        item { SectionHeader("Background") }
        item {
            Group {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    BackgroundChoice.values().forEach { choice ->
                        BackgroundSwatch(
                            choice = choice,
                            selected = appearance.background == choice,
                            onClick = { onAppearanceChange(appearance.copy(background = choice)) },
                        )
                    }
                }
            }
        }

        item { SectionHeader("Ring shows") }
        item {
            Group {
                ChoiceRow(
                    options = RingMode.values().toList(),
                    selected = appearance.ringMode,
                    label = { it.title },
                    onSelect = { onAppearanceChange(appearance.copy(ringMode = it)) },
                )
            }
        }

        item { SectionHeader("Dot apps · ${dotApps.size}/$MAX_DOT_APPS") }
        item {
            Group {
                DotLayoutPreview(
                    apps = dotApps.map { it.value },
                    selectedIndex = null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp)
                        .padding(vertical = 8.dp),
                )
                dotApps.forEachIndexed { position, (storeIndex, app) ->
                    SettingsRow(
                        title = app.label,
                        leading = "${position + 1}",
                        onClick = { onReplaceDotApp(storeIndex) },
                        actions = {
                            if (position > 0) RowIcon(Icons.Filled.KeyboardArrowUp, "Move up") { onMoveDotAppUp(storeIndex) }
                            RowIcon(Icons.Filled.Close, "Remove") { onRemoveDotApp(storeIndex) }
                        },
                    )
                }
                if (dotApps.size < MAX_DOT_APPS) {
                    SettingsRow(title = "Add app", leading = "+", muted = true, onClick = onAddDotApp)
                }
            }
        }

        item { SectionHeader("Dot height") }
        item { Group { DialPositionRow(offsetDp = dialVerticalOffsetDp, onCommit = onDialVerticalOffsetChange) } }

        item { SectionHeader("Gestures") }
        item {
            Group {
                GestureRow("Swipe left", "Camera", resolveGesture(SwipeGesture.LEFT),
                    { onPickGesture(SwipeGesture.LEFT) }, { onClearGesture(SwipeGesture.LEFT) })
                GestureRow("Swipe right", "Contacts", resolveGesture(SwipeGesture.RIGHT),
                    { onPickGesture(SwipeGesture.RIGHT) }, { onClearGesture(SwipeGesture.RIGHT) })
            }
        }

        if (hiddenApps.isNotEmpty()) {
            item { SectionHeader("Hidden apps · tap to unhide") }
            items(hiddenApps, key = { it.key }) { app ->
                // Collapses out softly before the app is actually unhidden.
                val visible = remember { MutableTransitionState(true) }
                LaunchedEffect(visible.isIdle, visible.currentState) {
                    if (visible.isIdle && !visible.currentState) onUnhideApp(app)
                }
                AnimatedVisibility(
                    visibleState = visible,
                    enter = fadeIn() + expandVertically(Motion.soft()),
                    exit = fadeOut(Motion.quick()) + shrinkVertically(Motion.soft()),
                ) {
                    SettingsRow(title = app.label, muted = true, onClick = { visible.targetState = false })
                }
            }
        }

        item { Box(Modifier.height(48.dp)) }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        modifier = Modifier.padding(start = 8.dp, top = 28.dp, bottom = 10.dp),
    )
}

/** A rounded hairline outline on black that holds a few rows. */
@Composable
private fun Group(content: @Composable () -> Unit) {
    val shape = MaterialTheme.shapes.large
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .styledOutline(LocalLook.current, shape)
            .clip(shape)
            .animateContentSize(Motion.soft())
            .padding(6.dp),
    ) { content() }
}

@Composable
private fun SettingsRow(
    title: String,
    onClick: () -> Unit,
    leading: String? = null,
    subtitle: String? = null,
    muted: Boolean = false,
    actions: @Composable () -> Unit = {},
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            Box(
                modifier = Modifier
                    .padding(end = 14.dp)
                    .size(28.dp)
                    .border(BorderStroke(1.dp, LineGrey), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(leading, style = MaterialTheme.typography.bodySmall)
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (muted) SubtextGrey else PureWhite,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, maxLines = 1)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { actions() }
    }
}

@Composable
private fun RowIcon(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, tint = SubtextGrey, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun GestureRow(
    title: String,
    defaultApp: String,
    app: AppInfo?,
    onPick: () -> Unit,
    onClear: () -> Unit,
) {
    SettingsRow(
        title = title,
        subtitle = app?.label ?: "$defaultApp (default)",
        onClick = onPick,
        actions = { if (app != null) RowIcon(Icons.Filled.Close, "Reset") { onClear() } },
    )
}

/**
 * Dragging updates the shown value immediately for a smooth thumb, but only persists (and
 * moves the real dot) once released.
 */
@Composable
private fun DialPositionRow(offsetDp: Float, onCommit: (Float) -> Unit) {
    var value by remember(offsetDp) { mutableStateOf(offsetDp) }
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(text = "Raise the dot", style = MaterialTheme.typography.bodyLarge)
            Box(modifier = Modifier.weight(1f))
            Text(
                text = if (value <= 0f) "Lowest" else "+${value.toInt()} dp",
                style = MaterialTheme.typography.bodyLarge,
                color = SubtextGrey,
            )
        }
        Slider(
            value = value,
            onValueChange = { value = it },
            onValueChangeFinished = { onCommit(value) },
            valueRange = RADIAL_OFFSET_MIN_DP..RADIAL_OFFSET_MAX_DP,
            colors = SliderDefaults.colors(
                thumbColor = PureWhite,
                activeTrackColor = PureWhite,
                inactiveTrackColor = LineGrey,
            ),
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        )
    }
}

/** Pill chips in a wrapping row; the selected one is a white pill. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> ChoiceRow(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            val fill by animateColorAsState(if (isSelected) PureWhite else Color.Transparent, Motion.soft(), label = "chipFill")
            val ink by animateColorAsState(if (isSelected) PureBlack else PureWhite, Motion.soft(), label = "chipInk")
            val shape = MaterialTheme.shapes.extraLarge
            Box(
                modifier = Modifier
                    .clip(shape)
                    .background(fill)
                    .styledOutline(LocalLook.current, shape, if (isSelected) PureWhite else LineGrey)
                    .clickable { onSelect(option) }
                    .padding(horizontal = 18.dp, vertical = 10.dp),
            ) {
                Text(label(option), style = MaterialTheme.typography.titleMedium, color = ink)
            }
        }
    }
}

@Composable
private fun BackgroundSwatch(choice: BackgroundChoice, selected: Boolean, onClick: () -> Unit) {
    val ring by animateColorAsState(if (selected) PureWhite else LineGrey, Motion.soft(), label = "swatchRing")
    val scale by animateFloatAsState(if (selected) 1.08f else 1f, Motion.bouncy(), label = "swatchScale")
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(CircleShape)
                .background(Color(choice.argb))
                .border(BorderStroke(if (selected) 2.dp else 1.dp, ring), CircleShape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            if (choice == BackgroundChoice.WALLPAPER) {
                Icon(Icons.Filled.Wallpaper, contentDescription = null, tint = SubtextGrey, modifier = Modifier.size(22.dp))
            }
        }
        Text(
            text = choice.title,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) PureWhite else SubtextGrey,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}
