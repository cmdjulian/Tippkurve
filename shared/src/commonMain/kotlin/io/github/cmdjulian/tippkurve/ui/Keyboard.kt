package io.github.cmdjulian.tippkurve.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.FocusTargetModifierNode
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.getFocusedRect
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** What to print before the key of a shortcut, or null where people rarely have a keyboard. */
internal expect val shortcutPrefix: String?

/** Command on a Mac and Ctrl elsewhere. Ctrl with Alt is AltGr on Windows, which types characters. */
internal val KeyEvent.isShortcut: Boolean get() = (isCtrlPressed || isMetaPressed) && !isAltPressed

private val digits = listOf(Key.One, Key.Two, Key.Three, Key.Four, Key.Five, Key.Six, Key.Seven, Key.Eight, Key.Nine)

/** 0 for the key "1", or null for all keys but digits. */
internal val KeyEvent.digitIndex: Int? get() = digits.indexOf(key).takeIf { it >= 0 }

/** The content that the keyboard scrolls on the current screen. */
internal class KeyboardScroll {
    var content: ScrollableState? = null

    /** True during a click into a text field, which then keeps the focus. */
    var isTextFieldClick = false

    /** The keys of the page on screen, for what the screen around it does not use itself. True for the keys it used. */
    var onPageKey: (KeyEvent) -> Boolean = { false }

    /** True while the user writes text, in which spaces and arrows have another meaning. */
    var isTyping = false

    /** Leaves something within the page, such as an open chat, before the page itself. Returns false if there is nothing to leave. */
    var onBack: (() -> Boolean)? = null

    /** For a text field, which keeps these keys to itself otherwise. */
    suspend fun scrollPage(down: Boolean) {
        content?.scrollPages(if (down) PAGE else -PAGE)
    }
}

internal val LocalKeyboardScroll = staticCompositionLocalOf<KeyboardScroll?> { null }

/** The state for the main list of a screen, which makes it scroll with the keyboard. */
@Composable
internal fun rememberKeyboardListState(): LazyListState = rememberLazyListState().also { ScrollWithKeyboard(it) }

/** The same for content that is not a list. */
@Composable
internal fun rememberKeyboardScrollState(): ScrollState = rememberScrollState().also { ScrollWithKeyboard(it) }

/** Handles keys as long as the calling page is on screen, wherever the focus is. */
@Composable
internal fun PageKeys(onKey: (KeyEvent) -> Boolean) {
    val scroll = LocalKeyboardScroll.current ?: return
    val current by rememberUpdatedState(onKey)
    DisposableEffect(scroll) {
        val handler: (KeyEvent) -> Boolean = { current(it) }
        scroll.onPageKey = handler
        onDispose { if (scroll.onPageKey === handler) scroll.onPageKey = { false } }
    }
}

@Composable
private fun ScrollWithKeyboard(content: ScrollableState) {
    val scroll = LocalKeyboardScroll.current
    DisposableEffect(content, scroll) {
        scroll?.content = content
        onDispose { if (scroll?.content === content) scroll.content = null }
    }
}

private val ScrollableState.viewportHeight: Int
    get() = when (this) {
        is LazyListState -> layoutInfo.viewportSize.height
        is ScrollState -> viewportSize
        else -> 0
    }

/** A chat starts at the bottom. */
private val ScrollableState.isReversed: Boolean get() = this is LazyListState && layoutInfo.reverseLayout

private suspend fun ScrollableState.scrollPages(pages: Float) = animateScrollBy(viewportHeight * if (isReversed) -pages else pages)

private suspend fun ScrollableState.scrollToEdge(end: Boolean) {
    when (this) {
        is LazyListState -> animateScrollToItem(if (end) layoutInfo.totalItemsCount else 0)
        is ScrollState -> animateScrollTo(if (end) maxValue else 0)
    }
}

/**
 * Makes a whole screen usable with the keyboard: arrows move between everything clickable, and the usual keys scroll
 * [scroll]. [onKey] comes first and returns true for the keys it used. Something on the screen always has the focus,
 * because otherwise no key would arrive. A negative [frameGap] keeps the frame of the focus inside of the element.
 */
@Composable
internal fun Modifier.keyNavigation(scroll: KeyboardScroll, enabled: Boolean = true, frameGap: Dp = 2.dp, onKey: (KeyEvent) -> Boolean): Modifier {
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    var hasFocus by remember { mutableStateOf(false) }
    var isFocused by remember { mutableStateOf(false) }
    var changes by remember { mutableIntStateOf(0) }
    val area = remember { FocusArea() }
    LaunchedEffect(enabled, hasFocus) { if (enabled && !hasFocus) focus.requestFocus() }

    fun scrollBy(pages: Float): Boolean {
        val content = scroll.content ?: return false
        scope.launch { content.scrollPages(pages) }
        return true
    }

    fun scrollToEdge(end: Boolean): Boolean {
        val content = scroll.content ?: return false
        scope.launch { content.scrollToEdge(end != content.isReversed) }
        return true
    }

    fun move(direction: FocusDirection): Boolean = // Nothing is selected yet, so there is no position to start from.
        focusManager.moveFocus(if (isFocused) FocusDirection.Next else direction)

    fun navigate(event: KeyEvent): Boolean = when (event.key) {
        Key.DirectionDown -> move(FocusDirection.Down) || scrollBy(LINE)
        Key.DirectionUp -> move(FocusDirection.Up) || scrollBy(-LINE)
        Key.DirectionLeft -> move(FocusDirection.Left)
        Key.DirectionRight -> move(FocusDirection.Right)
        Key.PageDown -> scrollBy(PAGE)
        Key.PageUp -> scrollBy(-PAGE)
        Key.Spacebar -> scrollBy(if (event.isShiftPressed) -PAGE else PAGE)
        Key.MoveHome -> scrollToEdge(end = false)
        Key.MoveEnd -> scrollToEdge(end = true)
        else -> false
    }

    return onPreviewKeyEvent {
        changes++
        // Text fields would use some of the shortcuts themselves.
        enabled && it.type == KeyEventType.KeyDown && it.isShortcut && (onKey(it) || scroll.onPageKey(it))
    }.onKeyEvent { event ->
        enabled && event.type == KeyEventType.KeyDown &&
            (onKey(event) || scroll.onPageKey(event) || (!event.isShortcut && !event.isAltPressed && !scroll.isTyping && navigate(event)))
    }
        .pointerInput(enabled) {
            // A click would leave the frame for the keyboard focus behind.
            awaitPointerEventScope {
                while (enabled) {
                    val type = awaitPointerEvent(PointerEventPass.Final).type
                    if (type == PointerEventType.Release) {
                        if (!scroll.isTextFieldClick) focus.requestFocus()
                        scroll.isTextFieldClick = false
                    }
                    if (type == PointerEventType.Release || type == PointerEventType.Scroll) changes++
                }
            }
        }
        .onFocusChanged {
            hasFocus = it.hasFocus
            isFocused = it.isFocused
            changes++
        }
        .then(if (enabled) Modifier.focusFrame(area, changes, frameGap) else Modifier)
        .focusRequester(focus)
        .then(FocusAreaElement(area))
}

/** Holds the focus target of a screen, which knows where the focused element inside is. */
private class FocusArea {
    var target: FocusTargetModifierNode? = null

    /** Null while only the screen itself has the focus, or a text field, which reports its narrow cursor. */
    fun focusedRect(minWidth: Float): Rect? = target?.takeUnless { it.focusState.isFocused }?.getFocusedRect()?.takeIf { it.width >= minWidth && !it.isEmpty }
}

private data class FocusAreaElement(val area: FocusArea) : ModifierNodeElement<FocusAreaNode>() {
    override fun create() = FocusAreaNode(area)

    override fun update(node: FocusAreaNode) {
        node.area = area
        area.target = node.target
    }
}

private class FocusAreaNode(var area: FocusArea) : DelegatingNode() {
    val target = delegate(FocusTargetModifierNode())

    override fun onAttach() {
        area.target = target
    }

    override fun onDetach() {
        area.target = null
    }
}

/**
 * Frames whatever has the keyboard focus in [area]. Material only tints it, which is hard to see on the cards.
 * [changes] counts everything that may move the focus. After that, the frame follows until nothing moves anymore.
 */
@Composable
private fun Modifier.focusFrame(area: FocusArea, changes: Int, gap: Dp): Modifier {
    val color = MaterialTheme.colorScheme.onSurface
    var frame by remember { mutableStateOf<Rect?>(null) }
    val minWidth = with(LocalDensity.current) { 8.dp.toPx() }
    LaunchedEffect(changes) {
        var unchanged = 0
        while (unchanged < SETTLED_FRAMES) {
            withFrameNanos { }
            val current = area.focusedRect(minWidth)
            unchanged = if (current == frame) unchanged + 1 else 0
            frame = current
        }
    }
    return drawWithContent {
        drawContent()
        frame?.inflate(gap.toPx())?.let {
            drawRoundRect(color, it.topLeft, it.size, CornerRadius(minOf(20.dp.toPx(), it.height / 2)), Stroke(2.dp.toPx()))
        }
    }
}

private const val SETTLED_FRAMES = 20
private const val LINE = 0.15f
private const val PAGE = 0.85f
