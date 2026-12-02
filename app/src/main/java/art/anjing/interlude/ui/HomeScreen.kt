package art.anjing.interlude.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.icu.text.BreakIterator
import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.tv.material3.*
import art.anjing.interlude.CatalogState
import art.anjing.interlude.FocusTarget
import art.anjing.interlude.HomeState
import art.anjing.interlude.NetworkStatus
import art.anjing.interlude.R
import art.anjing.interlude.data.AppEntry

private const val AppColumns = 5
private val SafeHorizontal = 56.dp
private val GridFadeHeight = 36.dp
private val GridTopInset = GridFadeHeight + 10.dp
private val Ink = Color(0xFFF1F3F8)
private val FocusEasing = CubicBezierEasing(0f, 0f, 0.2f, 1f)
private fun focusMotion(focused: Boolean) = tween<Float>(if (focused) 300 else 500, easing = FocusEasing)

private val Inter = FontFamily(Font(R.font.inter_light, FontWeight.Light), Font(R.font.inter_regular, FontWeight.Normal))
private val InterTextStyle = TextStyle(fontFamily = Inter, platformStyle = PlatformTextStyle(includeFontPadding = false))
private val Grayscale = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })

internal data class HomeActions(
    val onFocus: (FocusTarget) -> Unit = {},
    val onFocusRequestHandled: (Long) -> Unit = {},
    val onInputs: () -> Unit = {},
    val onNetwork: () -> Unit = {},
    val onSettings: () -> Unit = {},
    val onHidden: (String, Boolean) -> Unit = { _, _ -> },
    val onToggleHidden: () -> Unit = {},
    val onOpen: (AppEntry) -> Unit = {},
)

private class ConfirmPress {
    private var down = false
    private var consumed = false

    fun consumeLongPress() { consumed = down }
    fun reset() { down = false; consumed = false }

    fun onPreviewKeyEvent(event: KeyEvent): Boolean {
        val confirm = when (event.nativeKeyEvent.keyCode) {
            AndroidKeyEvent.KEYCODE_DPAD_CENTER, AndroidKeyEvent.KEYCODE_ENTER,
            AndroidKeyEvent.KEYCODE_NUMPAD_ENTER, AndroidKeyEvent.KEYCODE_BUTTON_A -> true
            else -> false
        }
        if (!confirm) return false
        val drop = consumed
        down = event.type == KeyEventType.KeyDown
        if (event.type == KeyEventType.KeyUp) consumed = false
        return drop
    }
}

@Composable
internal fun HomeScreen(
    state: HomeState,
    networkStatus: NetworkStatus,
    actions: HomeActions = HomeActions(),
) {
    MaterialTheme(colorScheme = darkColorScheme(background = Color.Black, surface = GlassPanelColor, onSurface = Ink)) {
        val grid = rememberLazyGridState()
        val requesterPool = remember { mutableMapOf<String, FocusRequester>() }
        val requesters = remember(state.apps) {
            val ids = state.apps.mapTo(HashSet(state.apps.size)) { it.id }
            requesterPool.keys.retainAll(ids)
            ids.forEach { requesterPool.getOrPut(it) { FocusRequester() } }
            requesterPool
        }
        val inputs = remember { FocusRequester() }
        val networkFocus = remember { FocusRequester() }
        val settings = remember { FocusRequester() }
        val confirmPress = remember { ConfirmPress() }
        val windowInfo = LocalWindowInfo.current
        LaunchedEffect(windowInfo) {
            snapshotFlow { windowInfo.isWindowFocused }.collect { focused -> if (!focused) confirmPress.reset() }
        }

        LaunchedEffect(state.focusRequest) {
            val request = state.focusRequest ?: return@LaunchedEffect
            if (!state.isLoaded) return@LaunchedEffect
            when (val target = request.target) {
                FocusTarget.Inputs -> inputs.requestFocus()
                FocusTarget.Network -> networkFocus.requestFocus()
                FocusTarget.Settings -> settings.requestFocus()
                is FocusTarget.App -> {
                    val appIndex = state.displayedApps.indexOfFirst { it.id == target.id }
                    if (appIndex >= 0) {
                        val gridIndex = appIndex + if (state.hasSectionBreak && appIndex >= state.homeApps.size) 1 else 0
                        if (appIndex < AppColumns) grid.scrollToItem(0)
                        else if (grid.layoutInfo.visibleItemsInfo.none { it.index == gridIndex }) grid.scrollToItem(gridIndex)
                        withFrameNanos { }
                        requesters[target.id]?.requestFocus()
                    }
                }
            }
            actions.onFocusRequestHandled(request.id)
        }
        BackHandler {}

        val returnRequester = {
            state.returnAppId
                ?.takeIf { id -> grid.layoutInfo.visibleItemsInfo.any { it.key == id } }
                ?.let { requesters[it] }
                ?: FocusRequester.Default
        }

        Box(Modifier.fillMaxSize().background(Color.Black).onPreviewKeyEvent(confirmPress::onPreviewKeyEvent)) {
            AmbientGlow(Color(state.ambientColor))
            Column(Modifier.fillMaxSize().padding(top = 28.dp)) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = SafeHorizontal),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ClockHeader(Modifier.weight(1f))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        HeaderButton(
                            description = "Inputs",
                            icon = R.drawable.ic_input,
                            modifier = Modifier.focusRequester(inputs)
                                .onFocusChanged { if (it.isFocused) actions.onFocus(FocusTarget.Inputs) }
                                .focusProperties { down = returnRequester() },
                            onClick = actions.onInputs,
                        )
                        HeaderButton(
                            description = "Network",
                            icon = if (networkStatus == NetworkStatus.Ethernet) R.drawable.ic_ethernet else R.drawable.ic_wifi,
                            modifier = Modifier.focusRequester(networkFocus)
                                .onFocusChanged { if (it.isFocused) actions.onFocus(FocusTarget.Network) }
                                .focusProperties { down = returnRequester() },
                            onClick = actions.onNetwork,
                            dimmed = networkStatus == NetworkStatus.Offline,
                        )
                        HeaderButton(
                            description = "Settings",
                            icon = R.drawable.ic_settings,
                            modifier = Modifier.focusRequester(settings)
                                .onFocusChanged { if (it.isFocused) actions.onFocus(FocusTarget.Settings) }
                                .focusProperties { down = returnRequester() },
                            onClick = actions.onSettings,
                            active = state.showHiddenApps,
                            onLongClick = { confirmPress.consumeLongPress(); actions.onToggleHidden() },
                        )
                    }
                }
                if (state.displayedApps.isNotEmpty()) {
                    AppGrid(
                        catalog = state.catalog,
                        grid = grid,
                        requesters = requesters,
                        inputs = inputs,
                        actions = actions,
                        consumeLongPress = confirmPress::consumeLongPress,
                        modifier = Modifier.fillMaxWidth().weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun AppGrid(
    catalog: CatalogState,
    grid: LazyGridState,
    requesters: Map<String, FocusRequester>,
    inputs: FocusRequester,
    actions: HomeActions,
    consumeLongPress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val needsFade = remember(grid) { derivedStateOf { grid.canScrollBackward } }
    LazyVerticalGrid(
        columns = GridCells.Fixed(AppColumns),
        state = grid,
        contentPadding = PaddingValues(start = SafeHorizontal, end = SafeHorizontal, top = GridTopInset, bottom = 28.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        modifier = modifier
            .graphicsLayer { compositingStrategy = if (needsFade.value) CompositingStrategy.Offscreen else CompositingStrategy.Auto }
            .drawWithCache {
                val fade = Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = 0f, endY = GridFadeHeight.toPx())
                onDrawWithContent {
                    drawContent()
                    if (needsFade.value) drawRect(brush = fade, blendMode = BlendMode.DstIn)
                }
            },
    ) {
        val sections = if (catalog.showHiddenApps) listOf(catalog.homeApps, catalog.hiddenApps) else listOf(catalog.homeApps)
        sections.forEachIndexed { section, apps ->
            if (section == 1 && catalog.hasSectionBreak) {
                item(key = "@hidden", span = { GridItemSpan(maxLineSpan) }, contentType = "section") {
                    Box(
                        Modifier.fillMaxWidth()
                            .padding(top = 6.dp, bottom = 2.dp)
                            .height(1.dp)
                            .background(Ink.copy(alpha = 0.12f))
                    )
                }
            }
            itemsIndexed(apps, key = { _, app -> app.id }, contentType = { _, _ -> "app" }) { index, app ->
                val hidden = section == 1
                AppTile(
                    app = app,
                    modifier = Modifier.animateItem(),
                    focusModifier = Modifier.focusRequester(requesters.getValue(app.id))
                        .onFocusChanged { if (it.isFocused) actions.onFocus(FocusTarget.App(app.id)) }
                        .focusProperties { if (index < AppColumns && (!hidden || catalog.homeApps.isEmpty())) up = inputs },
                    hidden = hidden,
                    onClick = { actions.onOpen(app) },
                    onLongClick = { consumeLongPress(); actions.onHidden(app.id, !hidden) },
                )
            }
        }
    }
}

@Composable
private fun AmbientGlow(color: Color) {
    val glow = animateColorAsState(color, tween(650), label = "ambient")
    Canvas(Modifier.fillMaxSize()) {
        val current = glow.value
        drawRect(
            Brush.radialGradient(
                listOf(current.copy(alpha = 0.28f), current.copy(alpha = 0.08f), Color.Transparent),
                center = Offset(size.width * 0.30f, size.height * 0.52f),
                radius = size.width * 0.57f,
            )
        )
    }
}

@Composable
private fun ClockHeader(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var clock by remember { mutableStateOf(clockText()) }
    LifecycleStartEffect(context) {
        clock = clockText()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) { clock = clockText() }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        onStopOrDispose { context.unregisterReceiver(receiver) }
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(
            clock.time, color = Ink, fontSize = 48.sp, fontWeight = FontWeight.Light,
            style = InterTextStyle.copy(fontFeatureSettings = "tnum, case"),
            lineHeight = 60.sp, letterSpacing = (-1.5).sp, maxLines = 1,
        )
        Box(Modifier.padding(horizontal = 16.dp).width(1.dp).height(32.dp).background(Ink.copy(alpha = 0.20f)))
        Column(Modifier.weight(1f)) {
            Text(
                clock.date, color = Ink.copy(alpha = 0.75f), fontSize = 14.sp,
                style = InterTextStyle, lineHeight = 20.sp, letterSpacing = 1.sp, maxLines = 1,
            )
            Text(
                clock.lunar, color = Ink.copy(alpha = 0.6f), fontSize = 14.sp,
                style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
                lineHeight = 20.sp, letterSpacing = 0.5.sp, maxLines = 1, modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun rememberFocusProgress(interactions: MutableInteractionSource): State<Float> {
    val focused by interactions.collectIsFocusedAsState()
    return animateFloatAsState(if (focused) 1f else 0f, focusMotion(focused), label = "focus")
}

@Composable
private fun HeaderButton(
    description: String,
    icon: Int,
    modifier: Modifier,
    onClick: () -> Unit,
    dimmed: Boolean = false,
    active: Boolean = false,
    onLongClick: (() -> Unit)? = null,
) {
    val interactions = remember { MutableInteractionSource() }
    val focusProgress = rememberFocusProgress(interactions)
    Box(contentAlignment = Alignment.Center) {
        FocusSurface(
            onClick = onClick,
            interactions = interactions,
            focusProgress = focusProgress,
            modifier = modifier.size(44.dp),
            onLongClick = onLongClick,
            circle = true,
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Image(
                    painterResource(icon),
                    description,
                    Modifier.size(20.dp).graphicsLayer {
                        val rest = if (dimmed) 0.38f else 0.82f
                        val focused = if (dimmed) 0.62f else 1f
                        alpha = rest + (focused - rest) * focusProgress.value
                    },
                    colorFilter = ColorFilter.tint(Ink),
                )
            }
        }
        if (active) {
            Box(
                Modifier.align(Alignment.BottomCenter)
                    .offset(y = 7.dp)
                    .size(3.dp)
                    .background(Ink.copy(alpha = 0.60f), CircleShape)
            )
        }
    }
}

@Composable
private fun AppTile(
    app: AppEntry,
    modifier: Modifier,
    focusModifier: Modifier,
    hidden: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val focusProgress = rememberFocusProgress(interactions)
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier) {
        FocusSurface(
            onClick = onClick,
            interactions = interactions,
            focusProgress = focusProgress,
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                .then(focusModifier)
                .graphicsLayer { translationY = -3.dp.toPx() * focusProgress.value }
                .semantics { contentDescription = "Open ${app.label}" },
            onLongClick = onLongClick,
        ) {
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    alpha = if (hidden) 0.72f + 0.20f * focusProgress.value else 1f
                },
                contentAlignment = Alignment.Center,
            ) {
                if (app.artwork != null) {
                    Image(
                        app.artwork.asImageBitmap(), null,
                        modifier = if (app.isBanner) Modifier.fillMaxSize() else Modifier.fillMaxSize().padding(16.dp),
                        contentScale = if (app.isBanner) ContentScale.Crop else ContentScale.Fit,
                        colorFilter = if (hidden) Grayscale else null,
                    )
                } else {
                    Text(
                        remember(app.label) { app.label.firstDisplayCharacter() },
                        color = Ink,
                        fontSize = 36.sp,
                        lineHeight = 44.sp,
                    )
                }
            }
        }
        Text(
            app.label, color = Ink, fontSize = 16.sp, maxLines = 1, lineHeight = 24.sp, fontWeight = FontWeight.Normal,
            style = TextStyle(
                platformStyle = PlatformTextStyle(includeFontPadding = false),
                lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
            ),
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.paddingFromBaseline(top = 25.sp, bottom = 5.sp).graphicsLayer {
                val rest = if (hidden) 0.54f else 0.78f
                val focused = if (hidden) 0.92f else 1f
                alpha = rest + (focused - rest) * focusProgress.value
            },
        )
    }
}

@Composable
private fun FocusSurface(
    onClick: () -> Unit,
    interactions: MutableInteractionSource,
    focusProgress: State<Float>,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    circle: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = if (circle) CircleShape else RoundedCornerShape(16.dp)
    val glass = remember(focusProgress, circle) { Modifier.fillMaxSize().glass(focusProgress, circle) }
    Surface(
        onClick = onClick, onLongClick = onLongClick, modifier = modifier, interactionSource = interactions,
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(containerColor = Color.Transparent, focusedContainerColor = Color.Transparent),
        scale = ClickableSurfaceDefaults.scale(focusedScale = if (circle) 1.08f else 1.1f),
        border = ClickableSurfaceDefaults.border(border = Border.None, focusedBorder = Border.None),
    ) {
        Box(glass, content = content)
    }
}

internal fun String.firstDisplayCharacter(): String {
    if (isEmpty()) return ""
    val iterator = BreakIterator.getCharacterInstance().apply { setText(this@firstDisplayCharacter) }
    return substring(0, iterator.next())
}
