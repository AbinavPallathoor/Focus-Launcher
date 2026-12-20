package com.focuslauncher.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.focuslauncher.app.AppInfo

private const val SWIPE_DOWN_CLOSE_THRESHOLD_PX = 60f

private fun filterApps(apps: List<AppInfo>, query: String): List<AppInfo> {
    if (query.isBlank()) return apps
    val q = query.trim().lowercase()
    return apps
        .filter { it.label.lowercase().contains(q) }
        .sortedWith(
            compareBy(
                { !it.label.lowercase().startsWith(q) },
                { it.label.lowercase() }
            )
        )
}

/**
 * Full-screen search. In normal mode, tapping a result (or narrowing to a single match, or
 * pressing the keyboard's search action) launches it via [onLaunch]. In pick mode ([onPick]
 * non-null, used when assigning a dot app or gesture), tapping a result calls [onPick]
 * instead and nothing auto-launches.
 */
@OptIn(ExperimentalFoundationApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    apps: List<AppInfo>,
    onLaunch: (AppInfo) -> Unit,
    onClose: () -> Unit,
    onPick: ((AppInfo) -> Unit)? = null,
    onUninstallApp: (AppInfo) -> Unit = {},
    onRenameApp: (AppInfo, String) -> Unit = { _, _ -> },
    onHideApp: (AppInfo) -> Unit = {},
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(query, apps) { filterApps(apps, query) }
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    var contextMenuAppKey by remember { mutableStateOf<String?>(null) }
    var renamingApp by remember { mutableStateOf<AppInfo?>(null) }
    // Rows that are animating out before being hidden.
    var hidingKeys by remember { mutableStateOf(emptySet<String>()) }

    val focusManager = LocalFocusManager.current

    /** Drop the keyboard straight away, before the screen starts animating out. */
    fun dismissKeyboard() {
        keyboardController?.hide()
        focusManager.clearFocus(force = true)
    }

    fun close() {
        dismissKeyboard()
        onClose()
    }

    fun select(app: AppInfo) {
        dismissKeyboard()
        if (onPick != null) onPick(app) else onLaunch(app)
        onClose()
    }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
        keyboardController?.show()
    }

    // Auto-launch the instant *typing* narrows to exactly one match. Keyed on the query only,
    // so hiding or renaming an app (which also changes the list) can never launch something.
    val currentFiltered by rememberUpdatedState(filtered)
    LaunchedEffect(query) {
        contextMenuAppKey = null
        val matches = currentFiltered
        if (onPick == null && query.isNotBlank() && matches.size == 1) {
            select(matches[0])
        }
    }

    BackHandler {
        if (contextMenuAppKey != null) contextMenuAppKey = null else close()
    }

    // One Back closes search: if the keyboard goes away by itself (Back, or the keyboard's
    // own hide key) rather than by scrolling, take search away with it.
    val imeVisibleNow = WindowInsets.isImeVisible
    val imeVisibleState = rememberUpdatedState(imeVisibleNow) // read live from the scroll callback
    var keyboardHiddenByScroll by remember { mutableStateOf(false) }
    var imeWasVisible by remember { mutableStateOf(false) }
    LaunchedEffect(imeVisibleNow) {
        if (imeVisibleNow) {
            imeWasVisible = true
            keyboardHiddenByScroll = false
        } else if (imeWasVisible && !keyboardHiddenByScroll && renamingApp == null) {
            imeWasVisible = false
            onClose()
        }
    }

    // Swipe down to close — via nested scroll so it cooperates with the list's own scrolling:
    // it only sees a delta once the list is already at the top and the drag keeps going.
    var overscrollY by remember { mutableStateOf(0f) }
    var swipeClosed by remember { mutableStateOf(false) }
    val nestedScrollConnection = remember {
        object : NestedScrollConnection {
            // Scrolling the list drops the keyboard (without closing search), like the system.
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.Drag && available.y < 0f && imeVisibleState.value) {
                    keyboardHiddenByScroll = true
                    dismissKeyboard()
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (swipeClosed) return Offset.Zero
                if (source == NestedScrollSource.Drag && available.y > 0f) {
                    overscrollY += available.y
                    if (overscrollY > SWIPE_DOWN_CLOSE_THRESHOLD_PX) {
                        swipeClosed = true
                        close()
                    }
                    return available
                }
                overscrollY = 0f
                return Offset.Zero
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LocalLook.current.overlay)
            .nestedScroll(nestedScrollConnection)
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(horizontal = 20.dp)
            .padding(top = 28.dp)
    ) {
        val pill = MaterialTheme.shapes.extraLarge
        TextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier
                .fillMaxWidth()
                .styledOutline(LocalLook.current, pill)
                .focusRequester(focusRequester),
            shape = pill,
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = SubtextGrey) },
            placeholder = { Text(if (onPick != null) "Pick an app" else "Search apps", style = MaterialTheme.typography.bodyLarge, color = SubtextGrey) },
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = PureWhite),
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { filtered.firstOrNull()?.let { select(it) } }),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                focusedTextColor = PureWhite,
                unfocusedTextColor = PureWhite,
                cursorColor = PureWhite,
            )
        )

        // The list fades and rises in once as a whole: cheap, and smooth while the keyboard
        // is also animating in. Bottom padding lets the last rows scroll above the keyboard
        // without resizing the list on every keyboard frame.
        val listIn = remember { Animatable(0f) }
        LaunchedEffect(Unit) { listIn.animateTo(1f, Motion.soft()) }
        LazyColumn(
            modifier = Modifier
                .padding(top = 16.dp)
                .graphicsLayer {
                    alpha = listIn.value
                    translationY = (1f - listIn.value) * 48.dp.toPx()
                },
            contentPadding = PaddingValues(bottom = 320.dp),
        ) {
            itemsIndexed(filtered, key = { _, app -> app.key }) { index, app ->
                val hiding = app.key in hidingKeys
                val visible = remember { MutableTransitionState(true) }
                visible.targetState = !hiding
                LaunchedEffect(visible.isIdle, visible.currentState) {
                    if (hiding && visible.isIdle && !visible.currentState) {
                        onHideApp(app)
                        hidingKeys = hidingKeys - app.key
                    }
                }
                AnimatedVisibility(
                    visibleState = visible,
                    exit = fadeOut(Motion.quick()) + shrinkVertically(Motion.soft()),
                    modifier = Modifier.animateItemPlacement(Motion.softOffset),
                ) {
                    AppRow(
                            app = app,
                            isTopMatch = index == 0 && query.isNotBlank(),
                            isMenuOpen = contextMenuAppKey == app.key,
                            onSelect = { select(app) },
                            onLongPress = { contextMenuAppKey = app.key },
                            onDismissMenu = { contextMenuAppKey = null },
                            onUninstall = {
                                contextMenuAppKey = null
                                onUninstallApp(app)
                            },
                            onRename = {
                                contextMenuAppKey = null
                                renamingApp = app
                            },
                            onHide = {
                                contextMenuAppKey = null
                                hidingKeys = hidingKeys + app.key
                            },
                        )
                }
            }
        }
    }

    renamingApp?.let { app ->
        RenameDialog(
            initial = app.label,
            onDismiss = { renamingApp = null },
            onSave = { newLabel ->
                onRenameApp(app, newLabel)
                renamingApp = null
            },
        )
    }
}

/** A black dialog with a hairline outline and rounded corners — no tonal surface. */
@Composable
private fun RenameDialog(initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Dialog(onDismissRequest = onDismiss) {
        val shape = MaterialTheme.shapes.extraLarge
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(LocalLook.current.solid)
                .styledOutline(LocalLook.current, shape)
                .padding(24.dp)
        ) {
            Text("Rename", style = MaterialTheme.typography.headlineMedium)
            TextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = PureWhite),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onSave(text) }),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedTextColor = PureWhite,
                    unfocusedTextColor = PureWhite,
                    cursorColor = PureWhite,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
                modifier = Modifier
                    .padding(top = 16.dp)
                    .fillMaxWidth()
                    .styledOutline(LocalLook.current, MaterialTheme.shapes.medium)
                    .focusRequester(focus),
            )
            Text(
                "Leave empty to restore the original name",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 8.dp, start = 4.dp),
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            ) {
                PillButton("Cancel", filled = false, onClick = onDismiss)
                PillButton("Save", filled = true, onClick = { onSave(text) })
            }
        }
    }
}

@Composable
private fun PillButton(label: String, filled: Boolean, onClick: () -> Unit) {
    val shape = MaterialTheme.shapes.extraLarge
    Box(
        modifier = Modifier
            .clip(shape)
            .background(if (filled) PureWhite else Color.Transparent)
            .border(BorderStroke(1.dp, if (filled) PureWhite else LineGrey), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 10.dp),
    ) {
        Text(label, style = MaterialTheme.typography.titleMedium, color = if (filled) PureBlack else PureWhite)
    }
}

/**
 * One search result: a rounded row that softly shrinks while pressed. The top match (while
 * typing) is a white pill. Long-press slides in a panel of round action buttons.
 */
@Composable
private fun AppRow(
    app: AppInfo,
    isTopMatch: Boolean,
    isMenuOpen: Boolean,
    onSelect: () -> Unit,
    onLongPress: () -> Unit,
    onDismissMenu: () -> Unit,
    onUninstall: () -> Unit,
    onRename: () -> Unit,
    onHide: () -> Unit,
) {
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, Motion.bouncy(), label = "rowScale")
    val fill by animateColorAsState(if (isTopMatch) PureWhite else Color.Transparent, Motion.soft(), label = "rowFill")
    val ink by animateColorAsState(if (isTopMatch) PureBlack else PureWhite, Motion.soft(), label = "rowInk")
    val outline by animateColorAsState(
        if (isMenuOpen || pressed) LineGrey else Color.Transparent, Motion.soft(), label = "rowOutline"
    )
    val shape = MaterialTheme.shapes.medium

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(fill)
            .border(BorderStroke(1.dp, outline), shape)
            .pointerInput(app.key, isMenuOpen) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        tryAwaitRelease()
                        pressed = false
                    },
                    onTap = { if (isMenuOpen) onDismissMenu() else onSelect() },
                    onLongPress = { onLongPress() },
                )
            }
            .padding(start = 18.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = app.label,
            style = MaterialTheme.typography.bodyLarge,
            color = ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 14.dp)
        )

        AnimatedVisibility(
            visible = isMenuOpen,
            enter = fadeIn(Motion.soft()) + expandHorizontally(Motion.soft(), expandFrom = Alignment.End),
            exit = fadeOut(Motion.quick()) + shrinkHorizontally(Motion.soft(), shrinkTowards = Alignment.End),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                ActionIcon(Icons.Filled.Delete, "Uninstall", ink, onUninstall)
                ActionIcon(Icons.Filled.Edit, "Rename", ink, onRename)
                ActionIcon(Icons.Filled.VisibilityOff, "Hide", ink, onHide)
                ActionIcon(Icons.Filled.Close, "Close", ink, onDismissMenu)
            }
        }
    }
}

@Composable
private fun ActionIcon(icon: ImageVector, contentDescription: String, tint: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(imageVector = icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(22.dp))
    }
}
