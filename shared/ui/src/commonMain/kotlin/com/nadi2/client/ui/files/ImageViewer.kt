package com.nadi2.client.ui.files

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.thread.FileSource
import com.nadi2.client.ui.PlaceAction
import com.nadi2.client.ui.SystemBack
import com.nadi2.client.ui.chat.markUnsent
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.files_open_failed
import com.nadi2.client.ui.resources.files_picture_failed
import com.nadi2.client.ui.resources.viewer_close
import com.nadi2.client.ui.resources.viewer_count
import com.nadi2.client.ui.resources.viewer_double_tap_fit
import com.nadi2.client.ui.resources.viewer_next
import com.nadi2.client.ui.resources.viewer_open
import com.nadi2.client.ui.resources.viewer_previous
import com.nadi2.client.ui.resources.picture_copy
import com.nadi2.client.ui.resources.picture_download
import com.nadi2.client.ui.resources.viewer_share
import com.nadi2.client.ui.resources.viewer_show_picture
import com.nadi2.client.ui.resources.viewer_zoom_in
import com.nadi2.client.ui.resources.viewer_zoom_level
import com.nadi2.client.ui.resources.viewer_zoom_out
import com.nadi2.client.ui.theme.LocalReduceMotion
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

/** A picture the viewer can show: its file (by its id in the composer when it is not sent yet), its name, and who sent it when ("You, today 09:30"). */
@Immutable
data class ViewerImage(val artifactId: String, val name: String, val caption: String? = null, val messageId: String? = null)

/**
 * The pictures of one chat, opened at [start]; a null [target] for a file of the Space's Artifacts.
 * With [unsent] they are the ones waiting in a composer, and the viewer follows what is there.
 * [more] is what else can be done with the one that shows.
 */
@Immutable
data class ViewerRequest(val images: List<ViewerImage>, val start: Int, val source: FileSource?, val unsent: UnsentPictures? = null, val more: (@Composable (ViewerImage) -> List<PlaceAction>)? = null)

/** Where a chat asks for the viewer: it is drawn over the whole window, above the panes. */
@Stable
class ImageViewerHost {
    var request: ViewerRequest? by mutableStateOf(null)
        private set

    fun open(request: ViewerRequest) {
        if (request.images.isNotEmpty()) this.request = request.copy(start = request.start.coerceIn(0, request.images.lastIndex))
    }

    fun close() {
        request = null
    }
}

/** The window's viewer; null where there is none, and a chat then draws it in its own pane. */
val LocalImageViewerHost = staticCompositionLocalOf<ImageViewerHost?> { null }

/** Draws [host]'s viewer when one is open. */
@Composable
fun ImageViewerLayer(host: ImageViewerHost) {
    val request = host.request ?: return
    ImageViewer(request, onClose = host::close)
}

/**
 * The picture viewer of mockup 07. On a phone: black, with close, "2 of 6", copy, download and share, the
 * sender and time, and a strip of the chat's pictures. On a computer: a dark layer over the window
 * with the name, the count, zoom buttons, Copy image, Download, Share (or Open), close, side arrows and the strip.
 * A picture opens at its own size, one of its pixels to a point, or smaller to fit; 100% is its own size.
 * Pinch, double tap, the mouse wheel or a trackpad scroll (around the pointer), the buttons and the +
 * and - keys zoom; zoomed in, the picture fills the whole window and moves with a drag; sideways
 * swipes, the arrows and the arrow keys go between pictures. Escape, the close button and the
 * system's back close, and so does, while the picture is not zoomed, on a computer one click on the
 * empty space around it ([clicksClosed]) and on a phone a swipe up or down, which the picture
 * follows while the black and the controls fade ([swipesClosed]). Pictures not sent yet have no
 * Copy image, Download, Share or Open.
 */
@Composable
fun ImageViewer(request: ViewerRequest, onClose: () -> Unit) {
    val touch = Nadi2Theme.formFactor == Nadi2FormFactor.TOUCH
    val files = LocalChatFiles.current
    val actions = rememberFileActions()
    val scope = rememberCoroutineScope()
    val unsent = request.unsent
    val images = if (unsent == null) request.images else unsent.files.state.collectAsState().value.viewerImages()
    if (images.isEmpty()) {
        // The last one was taken out of the composer, or sent.
        LaunchedEffect(Unit) { onClose() }
        return
    }
    val pictures = remember(request, files) { unsent ?: files?.let { SentPictures(it, request.source) } }
    // A chat can have the same file twice; the composer has each once, and its place changes.
    val keyOf = { page: Int -> images[page].artifactId + if (unsent == null) "#$page" else "" }
    val pager = rememberPagerState(initialPage = request.start) { images.size }
    val transforms = remember(request) { mutableStateMapOf<String, ViewerTransform>() }
    val frames = remember(request) { mutableStateMapOf<String, ViewerFrame>() }
    val current = pager.currentPage.coerceIn(0, images.lastIndex)
    val shown = keyOf(current)
    val transform = transforms[shown] ?: ViewerTransform()
    val zoomed = transform.zoomed
    var notice by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    val swipe = remember(request) { ViewerSwipe(scope) }
    swipe.still = LocalReduceMotion.current

    DarkSystemBars()
    SystemBack(enabled = true, onClose)
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    // Leaving a picture puts it back to fit.
    LaunchedEffect(shown) { transforms.keys.filter { it != shown }.forEach { transforms.remove(it) } }
    LaunchedEffect(notice) {
        if (notice != null) {
            delay(3_500)
            notice = null
        }
    }

    fun go(page: Int) {
        if (page in images.indices) scope.launch { pager.animateScrollToPage(page) }
    }

    fun zoomTo(zoom: Float) {
        val frame = frames[shown] ?: return
        transforms[shown] = frame.zoomAt(transform, zoom, frame.area.center)
    }

    fun zoomIn() { frames[shown]?.let { zoomTo(it.stepIn(transform.zoom)) } }

    fun zoomOut() { frames[shown]?.let { zoomTo(it.stepOut(transform.zoom)) } }

    /** Reads the current picture's file to this device, then runs [then] with its path. */
    fun withFile(then: (String, ViewerImage) -> Unit) {
        val image = images[current]
        val chatFiles = files ?: return
        scope.launch {
            when (val result = chatFiles.path(image.artifactId, request.source)) {
                is Nadi2Result.Success -> then(result.value, image)
                is Nadi2Result.Failure -> notice = getString(Res.string.files_open_failed, image.name)
            }
        }
    }

    val save = {
        withFile { path, image ->
            actions.save(path, safeFileName(image.name, "picture"), picture = true) { result ->
                scope.launch { notice = saveNotice(result, image.name) }
            }
        }
    }
    val copier = rememberPictureCopier { notice = it }
    val copy = copier?.let { { images[current].let { image -> it(image.artifactId, image.name, request.source) } } }
    // Where the computer's Share button is, in dp in the window, for the share menu to open below it.
    var shareAnchor by remember { mutableStateOf<Rect?>(null) }
    val share = { withFile { path, image -> actions.share(path, safeFileName(image.name, "picture"), shareAnchor) } }
    val open = {
        withFile { path, image ->
            actions.open(path, safeFileName(image.name, "picture")) {
                scope.launch { notice = getString(Res.string.files_open_failed, image.name) }
            }
        }
    }

    val insets = WindowInsets.safeDrawing.asPaddingValues()
    val topBar = if (touch) insets.calculateTopPadding() + 56.dp else 76.dp
    val bottomBar = if (touch) insets.calculateBottomPadding() + 112.dp else 96.dp
    val sides = if (touch) 0.dp else 96.dp

    Box(
        Modifier
            .fillMaxSize()
            .drawBehind { drawRect(if (touch || zoomed) Color.Black else Color(0xE6141414), alpha = swipe.black(size.height)) }
            // Pointer events stop here, so nothing under the viewer reacts; no click semantics, so
            // a screen reader still reads each button on its own.
            // A press anywhere also takes keyboard focus back, for example after Preview had the window.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.type == PointerEventType.Press) runCatching { focus.requestFocus() }
                    }
                }
            }
            .focusRequester(focus)
            .focusable()
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (event.key) {
                    Key.Escape -> onClose()
                    Key.DirectionLeft -> go(current - 1)
                    Key.DirectionRight -> go(current + 1)
                    Key.Equals, Key.Plus, Key.NumPadAdd, Key.NumPadEquals -> zoomIn()
                    Key.Minus, Key.NumPadSubtract -> zoomOut()
                    Key.Zero, Key.NumPad0 -> transforms[shown] = ViewerTransform()
                    else -> return@onKeyEvent false
                }
                true
            },
    ) {
        HorizontalPager(
            state = pager,
            modifier = Modifier.fillMaxSize(),
            userScrollEnabled = !zoomed,
            key = keyOf,
            beyondViewportPageCount = 1,
        ) { page ->
            val key = keyOf(page)
            ViewerPage(
                image = images[page],
                pictures = pictures,
                transform = { transforms[key] ?: ViewerTransform() },
                onTransform = { transforms[key] = it },
                onFrame = { frames[key] = it },
                current = page == current,
                swipe = swipe,
                // A page still on its way to its place is the pager's.
                settled = { !pager.isScrollInProgress },
                onClose = onClose,
                insets = PaddingValues(start = sides, end = sides, top = topBar, bottom = bottomBar),
            )
        }

        val shade = zoomed
        val more = if (unsent != null) listOfNotNull(markUnsent(unsent, images[current].artifactId, onKept = onClose)) else request.more?.invoke(images[current]).orEmpty()
        val count = stringResource(Res.string.viewer_count, current + 1, images.size)
        // The top bar.
        Box(
            Modifier
                .fillMaxWidth()
                .graphicsLayer { alpha = swipe.controls(this) }
                .then(if (shade) Modifier.background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent))) else Modifier)
                .padding(top = if (touch) insets.calculateTopPadding() else 0.dp)
                .height(if (touch) 56.dp else 68.dp),
        ) {
            if (touch) {
                // The count is between the buttons, which leave no room for it in the middle of the screen.
                Row(Modifier.fillMaxSize().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    ViewerIconButton(Nadi2Icons.X, stringResource(Res.string.viewer_close), onClose, plain = true)
                    Text(count, Modifier.weight(1f), color = Color.White, style = Nadi2Theme.type.body.copy(fontWeight = FontWeight.SemiBold), textAlign = TextAlign.Center, maxLines = 1)
                    for (action in more) ViewerIconButton(action.icon, action.label, action.onClick, plain = true)
                    if (unsent == null && copy != null) ViewerIconButton(Nadi2Icons.Copy, stringResource(Res.string.picture_copy), copy, plain = true)
                    if (unsent == null) ViewerIconButton(Nadi2Icons.Download, stringResource(Res.string.picture_download), save, plain = true)
                    if (unsent == null && actions.canShare) ViewerIconButton(Nadi2Icons.Share, stringResource(Res.string.viewer_share), share, plain = true)
                }
            } else Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).padding(start = 84.dp, end = 24.dp)) { Row(Modifier.keepsPresses(), verticalAlignment = Alignment.CenterVertically) {
                    Text(images[current].name, color = Color.White, style = Nadi2Theme.type.body.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    Spacer(Modifier.width(12.dp))
                    Text(count, color = Color.White.copy(alpha = 0.6f), style = Nadi2Theme.type.body, maxLines = 1)
                } }
                Row(Modifier.fillMaxHeight().keepsPresses().padding(end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    ViewerIconButton(Nadi2Icons.ZoomOut, stringResource(Res.string.viewer_zoom_out), ::zoomOut, enabled = zoomed)
                    // Of the picture's own size, also for a large one that opened smaller to fit.
                    val frame = frames[shown]
                    val percent = ((frame?.scale(transform.zoom) ?: 1f) * 100).roundToInt()
                    val zoomLabel = stringResource(Res.string.viewer_zoom_level, percent)
                    Text(
                        "$percent%",
                        Modifier.width(64.dp).semantics { contentDescription = zoomLabel },
                        color = Color.White,
                        style = Nadi2Theme.type.body.copy(fontWeight = FontWeight.Medium),
                        textAlign = TextAlign.Center,
                    )
                    ViewerIconButton(Nadi2Icons.ZoomIn, stringResource(Res.string.viewer_zoom_in), ::zoomIn, enabled = frame == null || transform.zoom < frame.maxZoom)
                    if (more.isNotEmpty()) Spacer(Modifier.width(24.dp))
                    more.forEachIndexed { i, action ->
                        if (i > 0) Spacer(Modifier.width(8.dp))
                        ViewerPillButton(action.icon, action.label, action.onClick)
                    }
                    if (unsent == null) {
                        Spacer(Modifier.width(if (more.isEmpty()) 24.dp else 8.dp))
                        if (copy != null) {
                            ViewerPillButton(Nadi2Icons.Copy, stringResource(Res.string.picture_copy), copy)
                            Spacer(Modifier.width(8.dp))
                        }
                        ViewerPillButton(Nadi2Icons.Download, stringResource(Res.string.picture_download), save)
                        Spacer(Modifier.width(8.dp))
                        // Where the computer has no share menu (Windows,
                        // Linux), Open takes Share's place.
                        if (actions.canShare) {
                            val density = LocalDensity.current.density
                            ViewerPillButton(
                                Nadi2Icons.Share,
                                stringResource(Res.string.viewer_share),
                                share,
                                Modifier.onGloballyPositioned { coordinates ->
                                    val px = coordinates.boundsInWindow()
                                    shareAnchor = Rect(px.left / density, px.top / density, px.right / density, px.bottom / density)
                                },
                            )
                        } else {
                            ViewerPillButton(Nadi2Icons.ExternalLink, stringResource(Res.string.viewer_open), open)
                        }
                    }
                    Spacer(Modifier.width(20.dp))
                    ViewerIconButton(Nadi2Icons.X, stringResource(Res.string.viewer_close), onClose)
                }
            }
        }

        // The side arrows, on a computer.
        if (!touch && images.size > 1 && !zoomed) {
            if (current > 0) {
                ViewerRoundButton(Nadi2Icons.ChevronLeft, stringResource(Res.string.viewer_previous), { go(current - 1) }, Modifier.align(Alignment.CenterStart).padding(start = 22.dp))
            }
            if (current < images.lastIndex) {
                ViewerRoundButton(Nadi2Icons.ChevronRight, stringResource(Res.string.viewer_next), { go(current + 1) }, Modifier.align(Alignment.CenterEnd).padding(end = 22.dp))
            }
        }

        // The caption and the strip of pictures.
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .graphicsLayer { alpha = swipe.controls(this) }
                .then(if (shade) Modifier.background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f)))) else Modifier)
                .padding(bottom = if (touch) insets.calculateBottomPadding() + 12.dp else 14.dp, top = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            notice?.let {
                Text(
                    it,
                    Modifier
                        .padding(bottom = 12.dp)
                        .keepsPresses()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xE6202124))
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                    color = Color.White,
                    style = Nadi2Theme.type.secondary.copy(fontWeight = FontWeight.Medium),
                    textAlign = TextAlign.Center,
                )
            }
            if (touch) {
                val caption = if (zoomed) stringResource(Res.string.viewer_double_tap_fit) else images[current].caption
                Text(caption.orEmpty(), Modifier.padding(bottom = 14.dp).heightIn(min = 20.dp), color = Color.White.copy(alpha = 0.72f), style = Nadi2Theme.type.secondary)
            }
            if (images.size > 1) ThumbnailStrip(images, pictures, keyOf, current, onPick = ::go, tile = if (touch) 36.dp else 38.dp)
        }
    }
}

/** How much one step of a mouse wheel zooms: the picture grows by this power of e. */
private const val SCROLL_ZOOM = 0.12f

/** One picture of the viewer, at its own size or fitted to [insets], zoomed by [transform] and moved by [swipe]. [settled] is false while the pages move. */
@Composable
private fun ViewerPage(
    image: ViewerImage,
    pictures: ViewerPictures?,
    transform: () -> ViewerTransform,
    onTransform: (ViewerTransform) -> Unit,
    onFrame: (ViewerFrame) -> Unit,
    current: Boolean,
    swipe: ViewerSwipe,
    settled: () -> Boolean,
    onClose: () -> Unit,
    insets: PaddingValues,
) {
    val touch = Nadi2Theme.formFactor == Nadi2FormFactor.TOUCH
    val zoomed by rememberUpdatedState { transform().zoomed }
    val close by rememberUpdatedState(onClose)
    val moved = if (current) Modifier.graphicsLayer { translationY = swipe.offset } else Modifier
    var attempt by remember(image.artifactId) { mutableIntStateOf(0) }
    // A picture that does not load shows a retry in its place.
    var failed by remember(image.artifactId) { mutableStateOf(false) }
    val bitmap by produceState(pictures?.cachedImage(image.artifactId), image.artifactId, attempt) {
        if (value != null || pictures == null) return@produceState
        failed = false
        value = pictures.image(image.artifactId)
        failed = value == null
    }
    val density = LocalDensity.current
    // Read here, not inside BoxWithConstraints, so the page redraws when the picture arrives.
    val picture = bitmap
    val failedNow = failed
    val closing = if (touch) Modifier.swipesClosed(swipe, ready = { settled() && !zoomed() }, onClose = { close() }) else Modifier
    BoxWithConstraints(Modifier.fillMaxSize().then(closing), contentAlignment = Alignment.Center) {
        if (picture == null) {
            Box(Modifier.fillMaxSize().then(if (touch) moved else Modifier.clicksClosed({ true }) { close() }), contentAlignment = Alignment.Center) {
                if (failedNow) {
                    ViewerIconButton(Nadi2Icons.RefreshCw, stringResource(Res.string.files_picture_failed), { attempt++ })
                } else {
                    CircularProgressIndicator(Modifier.size(28.dp), color = Color.White.copy(alpha = 0.7f), strokeWidth = 2.5.dp)
                }
            }
            return@BoxWithConstraints
        }
        val frame = with(density) {
            val window = Size(maxWidth.toPx(), maxHeight.toPx())
            val area = Rect(
                insets.calculateLeftPadding(LayoutDirection.Ltr).toPx(),
                insets.calculateTopPadding().toPx(),
                window.width - insets.calculateRightPadding(LayoutDirection.Ltr).toPx(),
                window.height - insets.calculateBottomPadding().toPx(),
            )
            val own = pictures?.ownSize(image.artifactId) ?: IntSize(picture.width, picture.height)
            ViewerFrame(window, area, Size(own.width.toFloat(), own.height.toFloat()), point = density.density)
        }
        LaunchedEffect(frame) { onFrame(frame) }
        // Read at each event, not once a frame: several steps of a scroll can come between two frames.
        val latest by rememberUpdatedState(transform)
        val latestFrame by rememberUpdatedState(frame)
        // Where the pointer last was, for a trackpad pinch, which does not say. Not read while drawing.
        val pointer = remember { mutableStateOf(frame.area.center) }
        val steps = remember { StepZoom() }
        val pinch = LocalTrackpadPinch.current
        if (current && pinch != null) {
            LaunchedEffect(pinch) { pinch.factors.collect { factor -> onTransform(steps.zoom(latestFrame, latest(), factor, pointer.value)) } }
        }
        Canvas(
            Modifier
                .fillMaxSize()
                .semantics { contentDescription = image.name }
                .pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = { at ->
                        val t = latest()
                        onTransform(if (t.zoomed) ViewerTransform() else latestFrame.zoomAt(t, ViewerFrame.DOUBLE_TAP_ZOOM, at))
                    })
                }
                .pointerInput(Unit) {
                    // Pinch zooms; a drag moves a zoomed picture. At fit, one finger is left to the pager.
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        // Nothing moves until the fingers travel past the slop, so a tap or double
                        // tap with a little wobble still reaches the tap detector.
                        var moving = false
                        var travelled = 0f
                        do {
                            val event = awaitPointerEvent()
                            val fingers = event.changes.count { it.pressed }
                            val t = latest()
                            if (fingers >= 2 || t.zoomed) {
                                val change = event.calculateZoom()
                                val pan = event.calculatePan()
                                if (!moving) {
                                    travelled += pan.getDistance()
                                    moving = travelled > viewConfiguration.touchSlop || (fingers >= 2 && change != 1f)
                                }
                                if (moving) {
                                    var next = if (change != 1f) latestFrame.zoomAt(t, t.zoom * change, event.calculateCentroid()) else t
                                    next = latestFrame.pan(next, pan)
                                    if (next != t) onTransform(next)
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                }
                .pointerInput(Unit) {
                    // On a computer, scrolling zooms around the pointer. A sideways scroll goes between
                    // pictures at fit, which the pager does, and moves a zoomed picture.
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull() ?: continue
                            pointer.value = change.position
                            if (event.type != PointerEventType.Scroll) continue
                            val delta = change.scrollDelta
                            val t = latest()
                            if (abs(delta.x) > abs(delta.y)) {
                                if (!t.zoomed) continue
                                onTransform(latestFrame.pan(t, Offset(-delta.x * 40f, 0f)))
                            } else {
                                onTransform(steps.zoom(latestFrame, t, exp(-delta.y * SCROLL_ZOOM), change.position))
                            }
                            change.consume()
                        }
                    }
                }
                // Innermost, so it sees a press before the tap detector, which waits for a second one.
                .then(if (touch) Modifier else Modifier.clicksClosed({ at -> latest().let { !it.zoomed && at !in latestFrame.bounds(it) } }) { close() })
                .then(moved),
        ) {
            val bounds = frame.bounds(transform())
            drawImage(
                picture,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(picture.width, picture.height),
                dstOffset = IntOffset(bounds.left.roundToInt(), bounds.top.roundToInt()),
                dstSize = IntSize(bounds.width.roundToInt().coerceAtLeast(1), bounds.height.roundToInt().coerceAtLeast(1)),
                filterQuality = FilterQuality.High,
            )
        }
    }
}

/** The chat's pictures in a row; the one showing has a white ring. */
@Composable
private fun ThumbnailStrip(images: List<ViewerImage>, pictures: ViewerPictures?, keyOf: (Int) -> String, current: Int, onPick: (Int) -> Unit, tile: Dp) {
    val list = rememberLazyListState(initialFirstVisibleItemIndex = (current - 3).coerceAtLeast(0))
    LaunchedEffect(current) {
        val visible = list.layoutInfo.visibleItemsInfo.map { it.index }
        if (current !in visible.drop(1).dropLast(1)) list.animateScrollToItem((current - 3).coerceAtLeast(0))
    }
    LazyRow(
        state = list,
        // Only as wide as its pictures, so the space beside them is empty.
        modifier = Modifier.keepsPresses(),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        contentPadding = PaddingValues(horizontal = 16.dp),
    ) {
        itemsIndexed(images, key = { i, _ -> keyOf(i) }) { i, image ->
            val thumb by produceState(pictures?.cachedThumbnail(image.artifactId), image.artifactId) {
                if (value == null && pictures != null) value = pictures.thumbnail(image.artifactId)
            }
            val selected = i == current
            val label = stringResource(Res.string.viewer_show_picture, i + 1)
            Box(
                Modifier
                    .size(tile + if (selected) 4.dp else 0.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .then(if (selected) Modifier.border(2.dp, Color.White, RoundedCornerShape(8.dp)) else Modifier)
                    .padding(if (selected) 2.dp else 0.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.White.copy(alpha = 0.12f))
                    .clickable(onClickLabel = label, role = Role.Button) { onPick(i) }
                    .semantics { contentDescription = label },
            ) {
                thumb?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            }
        }
    }
}

/** A white icon button for the viewer's bars; [plain] drops the soft square behind it, as on a phone. */
@Composable
private fun ViewerIconButton(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, plain: Boolean = false, enabled: Boolean = true) {
    Box(
        modifier
            .size(if (plain) 44.dp else 32.dp)
            .clip(RoundedCornerShape(if (plain) 22.dp else 8.dp))
            .then(if (plain) Modifier else Modifier.background(Color.White.copy(alpha = 0.12f)))
            .clickable(enabled = enabled, onClickLabel = label, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Nadi2Icon(icon, if (plain) 24.dp else 18.dp, Color.White.copy(alpha = if (enabled) 1f else 0.4f))
    }
}

/** A white labelled button for the computer's bar: Save, Share, Open. */
@Composable
private fun ViewerPillButton(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .height(32.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color.White.copy(alpha = 0.12f))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Nadi2Icon(icon, 16.dp, Color.White)
        Text(label, color = Color.White, style = Nadi2Theme.type.secondary.copy(fontWeight = FontWeight.Medium))
    }
}

/** A round arrow at the side of the computer's viewer. */
@Composable
private fun ViewerRoundButton(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier) {
    Box(
        modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.14f))
            .clickable(onClickLabel = label, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Nadi2Icon(icon, 22.dp, Color.White)
    }
}

