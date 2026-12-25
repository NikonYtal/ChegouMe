package io.github.nikonytal.chegoume

import androidx.lifecycle.repeatOnLifecycle
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.material3.Surface
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.absoluteValue
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.layout.PaddingValues
import kotlinx.coroutines.launch
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.SideEffect
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.material3.RadioButton
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.luminance
import androidx.compose.animation.togetherWith
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.animateContentSize
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.nikonytal.chegoume.ui.theme.MyApplicationTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture

private class OwnSpeed(context: android.content.Context) : androidx.compose.ui.MotionDurationScale {
    private val resolver = context.contentResolver
    override val scaleFactor: Float
        get() = if (android.provider.Settings.Global.getFloat(resolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f) 0f else 1f
}

private fun ComponentActivity.ownSpeedRecomposer(): androidx.compose.runtime.Recomposer {
    val ui = androidx.compose.ui.platform.AndroidUiDispatcher.Main
    val clock = androidx.compose.runtime.PausableMonotonicFrameClock(ui[androidx.compose.runtime.MonotonicFrameClock]!!)
    val context = ui + clock + OwnSpeed(this)
    val recomposer = androidx.compose.runtime.Recomposer(context)
    val scope = kotlinx.coroutines.CoroutineScope(context)
    scope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { recomposer.runRecomposeAndApplyChanges() }
    lifecycle.addObserver(androidx.lifecycle.LifecycleEventObserver { _, e ->
        when (e) {
            androidx.lifecycle.Lifecycle.Event.ON_START -> clock.resume()
            androidx.lifecycle.Lifecycle.Event.ON_STOP -> clock.pause()
            androidx.lifecycle.Lifecycle.Event.ON_DESTROY -> { recomposer.cancel(); scope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
            else -> {}
        }
    })
    return recomposer
}

class MainActivity : ComponentActivity() {
    override fun onStart() {
        super.onStart()
        Schedule.refresh(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (android.os.Build.VERSION.SDK_INT >= 31) splashScreen.setOnExitAnimationListener { it.remove() }
        warmWalkGraph(this)
        Notices.start(this)
        applyRefreshRate()
        val stops = loadStops(this)
        val favorites = Favorites(this)
        val settings = Settings(this)
        design = settings.look
        val startDark = when (settings.themeMode) {
            ThemeMode.System -> (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                android.content.res.Configuration.UI_MODE_NIGHT_YES
            ThemeMode.Light -> false
            ThemeMode.Dark -> true
        }
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(groundInt(startDark)))
        setContent(parent = ownSpeedRecomposer()) {
            LaunchedEffect(liteVersion.intValue) { applyRefreshRate() }
            var mode by remember { mutableStateOf(settings.themeMode) }
            val dark = when (mode) {
                ThemeMode.System -> isSystemInDarkTheme()
                ThemeMode.Light -> false
                ThemeMode.Dark -> true
            }
            val view = LocalView.current
            val look = design
            SideEffect {
                val c = WindowCompat.getInsetsController(window, view)
                val pale = !dark && look != Design.Billete
                c.isAppearanceLightStatusBars = pale
                c.isAppearanceLightNavigationBars = pale
                window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(groundInt(dark)))
            }
            MyApplicationTheme(darkTheme = dark) {
                val shift = remember { ThemeShift() }
                val system = isSystemInDarkTheme()
                Box {
                    VigoBusApp(stops, favorites, mode, { m ->
                        val next = when (m) { ThemeMode.System -> system; ThemeMode.Light -> false; ThemeMode.Dark -> true }
                        shift.run(window, next != dark) { mode = m; settings.themeMode = m }
                    }) { d -> shift.run(window, true) { design = d; settings.look = d } }
                    Splash()
                    shift.Overlay()
                }
            }
        }
    }
}

private fun ComponentActivity.applyRefreshRate() {
    val display = (if (android.os.Build.VERSION.SDK_INT >= 30) this.display else @Suppress("DEPRECATION") windowManager.defaultDisplay) ?: return
    val now = display.mode
    val best = display.supportedModes.filter { it.physicalWidth == now.physicalWidth && it.physicalHeight == now.physicalHeight }.maxOfOrNull { it.refreshRate } ?: now.refreshRate
    val hz = if (savingBattery(this)) minOf(60f, best) else best
    screenHz.floatValue = hz
    window.attributes = window.attributes.apply { preferredRefreshRate = hz }
    if (android.os.Build.VERSION.SDK_INT >= 35) window.setFrameRatePowerSavingsBalanced(hz <= 60f)
}

private enum class Tab(val label: String) { Settings("Ajustes"), Favs("Favoritos"), Map("Mapa"), Stops("Paradas") }

@Composable
fun VigoBusApp(stops: List<Stop>, favorites: Favorites, themeMode: ThemeMode, onThemeChange: (ThemeMode) -> Unit, onDesign: (Design) -> Unit) {
    val stopSaver = remember(stops) {
        Saver<Stop?, Int>(
            save = { it?.id },
            restore = { id -> stops.firstOrNull { s -> s.id == id } },
        )
    }
    var tab by rememberSaveable { mutableStateOf(Tab.Map) }
    var selected by rememberSaveable(stateSaver = stopSaver) { mutableStateOf<Stop?>(null) }
    var favIds by remember { mutableStateOf(favorites.all()) }
    var route by remember { mutableStateOf<ActiveRoute?>(null) }
    var scanning by rememberSaveable { mutableStateOf(false) }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val appContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    var mapFocus by rememberSaveable(stateSaver = stopSaver) { mutableStateOf<Stop?>(null) }
    var userLoc by rememberSaveable(
        stateSaver = Saver<Pair<Double, Double>?, DoubleArray>(
            save = { p -> p?.let { doubleArrayOf(it.first, it.second) } },
            restore = { a -> a[0] to a[1] },
        ),
    ) { mutableStateOf<Pair<Double, Double>?>(null) }
    var locateTick by rememberSaveable { mutableStateOf(0) }
    val locate = rememberLocate(onMove = { userLoc = it }) { p, refine ->
        if (refine) locateZoomOverride = lastLocateZoom
        userLoc = p; locateTick++
    }
    var autoLocated by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!autoLocated) { autoLocated = true; locateZoomOverride = AUTO_LOCATE_ZOOM; locate() }
    }
    LaunchedEffect(selected, mapFocus, route) { if (selected != null || mapFocus != null || route != null) stopFollowing() }
    val showRoute: (Stop, Bus) -> Unit = { stop, bus ->
        val r = findRoute(appContext, stop, bus)
        if (r == null) {
            android.widget.Toast.makeText(appContext, "No tengo el recorrido de la línea ${bus.line}", android.widget.Toast.LENGTH_SHORT).show()
        } else {
            Motion.badgeFrom?.let { if (!Motion.calm(appContext) && design != Design.Billete) Motion.flight = Motion.Flight(bus.line, it) }
            RouteLive.full = false
            focusManager.clearFocus(); route = r; mapFocus = stop; selected = null; tab = Tab.Map }
    }
    val showOnMap: (Stop) -> Unit = { stop -> focusManager.clearFocus(); mapFocus = stop; selected = null; tab = Tab.Map }

    BackHandler(enabled = selected != null) { selected = null }

    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var rootH by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val sheetOpen by remember { androidx.compose.runtime.derivedStateOf { sheetProgress.value > 0.5f } }
    val sheetShown by remember { androidx.compose.runtime.derivedStateOf { sheetProgress.value > 0.001f } }
    var sheetStop by remember { mutableStateOf<Stop?>(null) }
    var sheetGoal by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    var sheetTouched by remember { mutableStateOf(false) }
    val closeSheet = { sheetGoal = 0f; scope.launch { sheetProgress.animateTo(0f, tween(750, easing = FastOutSlowInEasing)); sheetStop = null } }
    LaunchedEffect(tab) { if (tab != Tab.Map || sheetStop == null) { sheetGoal = 0f; sheetProgress.snapTo(0f); sheetStop = null } }
    val sheetScroll = remember {
        object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
            var p = -1f
            fun cur() = if (p < 0f) sheetProgress.value else p
            fun move(dy: Float): Float {
                if (sheetGoal == 0f) return 0f
                val r = sheetRisePx.floatValue.coerceAtLeast(1f)
                val old = cur(); val np = (old - dy / r).coerceIn(0f, 1f)
                p = np; scope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { sheetProgress.snapTo(np) }
                return (old - np) * r
            }
            override fun onPreScroll(available: androidx.compose.ui.geometry.Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource) =
                if (available.y < 0f && p >= 0f && cur() < 1f) androidx.compose.ui.geometry.Offset(0f, move(available.y))
                else androidx.compose.ui.geometry.Offset.Zero
            override fun onPostScroll(consumed: androidx.compose.ui.geometry.Offset, available: androidx.compose.ui.geometry.Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource) =
                if (available.y > 0f && source == androidx.compose.ui.input.nestedscroll.NestedScrollSource.UserInput) androidx.compose.ui.geometry.Offset(0f, move(available.y))
                else androidx.compose.ui.geometry.Offset.Zero
            override suspend fun onPreFling(available: androidx.compose.ui.unit.Velocity): androidx.compose.ui.unit.Velocity {
                if (p < 0f) return androidx.compose.ui.unit.Velocity.Zero
                val now = p; p = -1f
                if (now >= 1f) return androidx.compose.ui.unit.Velocity.Zero
                if (available.y > 900f || now < 0.75f) { sheetGoal = 0f; sheetProgress.animateTo(0f, tween(450, easing = FastOutSlowInEasing)); sheetStop = null }
                else sheetProgress.animateTo(1f, tween(300, easing = FastOutSlowInEasing))
                return available
            }
        }
    }
    LaunchedEffect(Unit) {
        androidx.compose.runtime.snapshotFlow {
            !sheetTouched && !sheetProgress.isRunning && (kotlin.math.abs(sheetProgress.value - sheetGoal) > 0.0005f || (sheetGoal == 0f && sheetStop != null))
        }.collectLatest { stuck ->
            if (!stuck) return@collectLatest
            delay(90); sheetScroll.p = -1f
            scope.launch { sheetProgress.animateTo(sheetGoal, tween(300, easing = FastOutSlowInEasing)); if (sheetGoal == 0f) sheetStop = null }
        }
    }
    LaunchedEffect(Unit) {
        androidx.compose.runtime.snapshotFlow { Motion.revealed && !Motion.bar.isRunning && Motion.bar.value != 1f }
            .collectLatest { if (it) { delay(400); scope.launch { Motion.bar.animateTo(1f, tween(300, easing = FastOutSlowInEasing)) } } }
    }
    val openSheetFor: (Stop) -> Unit = { st ->
        focusManager.clearFocus(); sheetStop = st; sheetGoal = 1f; sheetScroll.p = -1f; Notices.open = false; Notices.card = null
        scope.launch { sheetProgress.animateTo(1f, androidx.compose.animation.core.spring(0.92f, 130f, 0.0005f)) }
    }
    val showTrip: (TripOption, Pair<Double, Double>?) -> Unit = { o, endPt ->
        closeSheet()
        focusManager.clearFocus()
        RouteLive.full = design == Design.Ria
        route = ActiveRoute(
            o.pattern, o.board, o.boardDist, o.dest, o.destDist, o.from,
            second = o.transfer?.let { t ->
                ActiveRoute(t.pattern, t.board, t.boardDist, t.dest, t.destDist, Pair(o.dest.lat, o.dest.lon),
                    walkTo = t.target?.let { Pair(it.lat, it.lon) } ?: endPt)
            },
            walkTo = o.target?.let { Pair(it.lat, it.lon) } ?: if (o.transfer == null) endPt else null,
        )
        mapFocus = o.finalDest; selected = null; tab = Tab.Map
    }
    val planner = remember { PlannerState() }
    val pickOnMap: (Int) -> Unit = { i ->
        focusManager.clearFocus(); selected = null
        MapPick.start(
            if (i == 0) "Toca el mapa para elegir el origen" else "Toca el mapa para elegir el destino",
            cancel = { tab = Tab.Stops },
        ) { lat, lon, st -> planner.set(i, placeForPoint(stops, lat, lon, st)); planner.mode = 1; tab = Tab.Stops }
        tab = Tab.Map
    }
    BackHandler(enabled = MapPick.label != null) { MapPick.cancel() }
    LaunchedEffect(tab, selected) { Motion.mapShown = tab == Tab.Map && selected == null; Motion.shown = if (selected != null) -1 else tab.ordinal }
    LaunchedEffect(tab) { Tear.forget() }
    LaunchedEffect(tab) { if (tab != Tab.Map) { Notices.open = false; Notices.card = null } }
    LaunchedEffect(tab) { if (tab != Tab.Map && MapPick.label != null) MapPick.clear() }
    val detailPane: @Composable (Stop, () -> Unit) -> Unit = { st, back ->
                    StopDetail(
                        stop = st,
                        isFavorite = st.id in favIds,
                        onToggleFavorite = { favIds = favorites.toggle(st.id) },
                        onBack = back,
                        showGrabber = sheetStop != null,
                        onShowMap = { closeSheet(); showOnMap(st) },
                        onShowRoute = { bus -> closeSheet(); showRoute(st, bus) },
                        allStops = stops, userLoc = userLoc, onLocate = locate,
                        onShowTrip = { o -> showTrip(o, null) },
                        onShowWalk = { from ->
                            closeSheet()
                            focusManager.clearFocus()
                            route = ActiveRoute(RoutePattern("", "", emptyList(), emptyList()), st, 0, walkFrom = from)
                            mapFocus = st; selected = null; tab = Tab.Map
                        },
                    )
    }
    BackHandler(enabled = sheetOpen && selected == null) { closeSheet() }

    val density = androidx.compose.ui.platform.LocalDensity.current
    val rise = (rootH * 0.60f).toInt().coerceAtLeast(1)
    val barZonePx = with(density) { barZone().toPx() }
    androidx.compose.runtime.SideEffect {
        sheetRisePx.floatValue = rise.toFloat()
        controlsRisePx.floatValue = (rise - barZonePx).coerceAtLeast(0f)
        mapEmptyTap = { if (sheetProgress.value > 0.001f) closeSheet() }
    }

    val backdrop = rememberBackdrop()
    val pager = rememberPagerState(initialPage = tab.ordinal) { Tab.entries.size }
    var navAnim by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val barTab by remember { androidx.compose.runtime.derivedStateOf { if (navAnim == 0) pager.currentPage else tab.ordinal } }
    val barFollow = remember { { if (navAnim == 0 && pager.isScrollInProgress) pager.currentPage + pager.currentPageOffsetFraction else Float.NaN } }
    Box(Modifier.fillMaxSize().onSizeChanged { rootH = it.height }) {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
    ) { _ ->
        val head = headerZone()
        Box(Modifier.fillMaxSize().backdropSource(backdrop).background(MaterialTheme.colorScheme.background)) {
            LaunchedEffect(tab) {
                val target = tab.ordinal
                if (pager.settledPage == target && pager.currentPageOffsetFraction == 0f && !pager.isScrollInProgress) {
                    navAnim = 0; return@LaunchedEffect
                }
                navAnim++
                try {
                    val from = pager.currentPage
                    if (kotlin.math.abs(target - from) > 1) pager.scrollToPage(if (target > from) target - 1 else target + 1)
                    pager.animateScrollToPage(target, animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing))
                    navAnim = 0
                } catch (e: kotlinx.coroutines.CancellationException) {
                    if (coroutineContext[kotlinx.coroutines.Job]?.isActive == true) navAnim = 0
                    throw e
                }
            }
            LaunchedEffect(pager) {
                snapshotFlow { if (navAnim != 0 || pager.isScrollInProgress) -1 else pager.settledPage }.collect { if (it >= 0) tab = Tab.entries[it] }
            }
            HorizontalPager(
                state = pager,
                modifier = Modifier.fillMaxSize().fastFrames(),
                userScrollEnabled = pager.settledPage != Tab.Map.ordinal,
                beyondViewportPageCount = Tab.entries.size,
                key = { it },
            ) { page ->
              Box(
                Modifier.fillMaxSize().graphicsLayer {
                    val off = ((pager.currentPage - page) + pager.currentPageOffsetFraction).absoluteValue.coerceIn(0f, 1f)
                    val s = 1f - 0.06f * off
                    scaleX = s; scaleY = s
                    alpha = 1f - 0.45f * off
                },
              ) {
                when (Tab.entries[page]) {
                    Tab.Map -> Box(Modifier.fillMaxSize()
                    ) { StopMap(stops, mapFocus, userLoc, locateTick, locate, route, { route = null }) { openSheetFor(it) } }
                    Tab.Stops -> Box(Modifier.padding(top = head)) {
                        StopsTab(
                            planner, stops, userLoc, locate, stops.filter { it.id in favIds },
                            onSelect = { focusManager.clearFocus(); selected = it },
                            onPickOnMap = pickOnMap,
                            onTrip = { o, r -> showTrip(o, r.destPoint) },
                            onWalk = { r ->
                                focusManager.clearFocus()
                                val target = r.destPoint?.let { Stop(-1, "Destino", it.first, it.second, emptyList()) } ?: r.destStop
                                route = ActiveRoute(RoutePattern("", "", emptyList(), emptyList()), target, 0, walkFrom = r.from)
                                mapFocus = null; selected = null; tab = Tab.Map
                            },
                        )
                    }
                    Tab.Favs -> Box(Modifier.padding(top = head)) { FavoritesTab(
                        Tab.Favs.ordinal,
                        stops = stops.filter { it.id in favIds },
                        onOpen = { selected = it },
                        onShowMap = showOnMap,
                        onRemove = { if (it.id in favIds) favIds = favorites.toggle(it.id) },
                        onAdd = { Motion.enter(Tab.Stops.ordinal); tab = Tab.Stops },
                    )
                    } 
                    Tab.Settings -> Box(Modifier.padding(top = head)) { SettingsScreen(themeMode, tab == Tab.Settings && selected == null, onThemeChange, onDesign) }
                }
              }
            }
            var leaving by remember { mutableStateOf<Stop?>(null) }
            LaunchedEffect(selected) { if (selected != null) leaving = selected else { delay(200); leaving = null } }
            val current = selected ?: leaving
            if (current != null) {
                var shown by remember(current.id) { mutableStateOf(false) }
                LaunchedEffect(current.id) { shown = true }
                LaunchedEffect(selected) { if (selected == null) Tear.undo(current.id) }
                val enter by animateFloatAsState(if (shown && selected != null) 1f else 0f, tween(if (design == Design.Ria && selected != null) 420 else if (selected != null) 240 else 190, easing = FastOutSlowInEasing), label = "detail")
                Surface(
                    Modifier.fillMaxSize().fastFrames().graphicsLayer { alpha = if (design == Design.Ria) (enter * 2.5f).coerceAtMost(1f) else enter; translationY = (1f - enter) * (if (design == Design.Classic) -48.dp.toPx() else if (design == Design.Ria) size.height * 0.45f else 0f) },
                    color = MaterialTheme.colorScheme.background,
                ) {
                    Box(Modifier.padding(top = head)) { detailPane(current) { selected = null } }
                }
            }
        }
    }

    val st = sheetStop
    if (tab == Tab.Map && st != null) {
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(with(density) { rise.toDp() } + SHEET_SPARE).fastFrames()
                .graphicsLayer { translationY = (1f - sheetProgress.value.coerceIn(0f, 1.04f)) * rise + SHEET_SPARE.toPx() }
                .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .background(MaterialTheme.colorScheme.background)
                .padding(bottom = SHEET_SPARE).navigationBarsPadding()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        try {
                            awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial); sheetTouched = true
                            while (awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial).changes.any { it.pressed }) Unit
                        } finally { sheetTouched = false }
                    }
                }
                .nestedScroll(sheetScroll),
        ) {
                androidx.compose.animation.AnimatedContent(
                    targetState = st,
                    contentKey = { it.id },
                    transitionSpec = {
                        (androidx.compose.animation.fadeIn(tween(380, delayMillis = 140, easing = androidx.compose.animation.core.LinearOutSlowInEasing)) +
                            androidx.compose.animation.slideInVertically(tween(480, delayMillis = 80, easing = FastOutSlowInEasing)) { -it / 12 })
                            .togetherWith(
                                androidx.compose.animation.fadeOut(tween(260, easing = androidx.compose.animation.core.FastOutLinearInEasing)) +
                                    androidx.compose.animation.slideOutVertically(tween(320, easing = FastOutSlowInEasing)) { it / 12 },
                            )
                    },
                    label = "paradaNueva",
                ) { shownStop ->
                    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                        detailPane(shownStop) { closeSheet() }
                    }
                }
        }
    }
    if (design == Design.Billete) TearLayer()
    Row(Modifier.align(Alignment.TopStart)) {
        TopPill(backdrop)
        QrButton(barTab == Tab.Stops.ordinal && selected == null, backdrop) { focusManager.clearFocus(); scanning = true }
    }
    if (!sheetOpen) FloatingBar(
        Tab.entries.map { it.label }, barTab, enabled = !sheetShown, backdrop = backdrop, follow = barFollow,
        modifier = Modifier.align(Alignment.BottomCenter).graphicsLayer {
            val p = sheetProgress.value.coerceIn(0f, 1f)
            alpha = 1f - (p * 2.5f).coerceIn(0f, 1f); translationY = p * 60.dp.toPx() + (1f - Motion.bar.value) * 130.dp.toPx()
        },
    ) { i ->
        val t = Tab.entries[i]
        focusManager.clearFocus()
        if (t != tab) { Motion.enter(t.ordinal); tab = t; selected = null; if (route == null) mapFocus = null }
        else if (pager.isScrollInProgress && navAnim == 0) scope.launch { pager.animateScrollToPage(t.ordinal) }
        else { selected = null; creditsOpen = false }
    }
    FlyingBadge()
    androidx.compose.animation.AnimatedVisibility(scanning, enter = androidx.compose.animation.fadeIn(tween(220)), exit = androidx.compose.animation.fadeOut(tween(200))) {
        QrScreen(stops, onClose = { scanning = false }) { scanning = false; tab = Tab.Stops; selected = it }
    }
    }
}

private val SHEET_SPARE = 40.dp

val sheetProgress = androidx.compose.animation.core.Animatable(0f)

var mapEmptyTap: () -> Unit = {}

val sheetRisePx = androidx.compose.runtime.mutableFloatStateOf(1f)

val controlsRisePx = androidx.compose.runtime.mutableFloatStateOf(0f)

fun Modifier.riseWithSheet(): Modifier = this.graphicsLayer {
    val p = sheetProgress.value.coerceIn(0f, 1f)
    translationY = -p * controlsRisePx.floatValue
}

fun Modifier.fadeWithSheet(dx: Float = 0f, dy: Float = 0f): Modifier = this.graphicsLayer {
    val p = sheetProgress.value.coerceIn(0f, 1f)
    alpha = 1f - p
    translationX = dx * density * p
    translationY = dy * density * p
}

fun colorFor(line: String): Color {
    if (design != Design.Classic) officialColor(line)?.let { return it }
    val hue = ((line.hashCode() and 0x7fffffff) * 137.508f) % 360f
    return Color.hsv(hue, 0.35f, 0.95f)
}

@Composable
fun StopDetail(
    stop: Stop, isFavorite: Boolean, onToggleFavorite: () -> Unit, onBack: () -> Unit, onShowMap: () -> Unit,
    onShowRoute: (Bus) -> Unit = {},
    allStops: List<Stop> = emptyList(), userLoc: Pair<Double, Double>? = null, onLocate: () -> Unit = {},
    onShowTrip: (TripOption) -> Unit = {},
    onShowWalk: (Pair<Double, Double>) -> Unit = {},
    showGrabber: Boolean = false,
) {
    var buses by remember(stop.id) { mutableStateOf<List<Bus>?>(null) }
    val appContext = LocalContext.current.applicationContext
    var theoretical by remember(stop.id) { mutableStateOf(false) }
    var error by remember(stop.id) { mutableStateOf<String?>(null) }
    var updatedAt by remember(stop.id) { mutableStateOf<String?>(null) }
    var stale by remember(stop.id) { mutableStateOf(false) }
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var loading by remember(stop.id) { mutableStateOf(false) }
    var refreshTick by remember(stop.id) { mutableStateOf(0) }
    var trips by remember(stop.id) { mutableStateOf<List<TripOption>?>(null) }
    var directTrips by remember(stop.id) { mutableStateOf<List<TripOption>>(emptyList()) }
    var walkInfo by remember(stop.id) { mutableStateOf<Pair<Int, Int>?>(null) }
    var walkOrigin by remember(stop.id) { mutableStateOf<Pair<Double, Double>?>(null) }
    var travelWalk by remember(stop.id) { mutableStateOf(false) }
    var planning by remember(stop.id) { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    LaunchedEffect(stop.id, refreshTick) {
        owner.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) { while (true) {
            loading = true
            var ok = true
            try {
                val res = fetchBuses(appContext, stop.id)
                buses = res.buses
                theoretical = res.theoretical
                stale = res.stale
                error = null
                updatedAt = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(res.at))
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                ok = false
                android.util.Log.w("VigoBus", "Fallo al consultar la parada ${stop.id}", e)
                error = "Sin conexión. Reintentando…"
            }
            loading = false
            delay(if (ok && !theoretical && !stale) 15_000 else 5_000)
        } }
    }

    val stopNames = remember(allStops) { allStops.associate { it.id to it.name } }
    LaunchedEffect(stop.id) { while (true) { launch { Notices.refreshBus() }; Notices.refreshTraffic(); delay(60_000) } }
    var alerts by remember(stop.id) { mutableStateOf<Map<Pair<String, String>, List<BusAlert>>>(emptyMap()) }
    LaunchedEffect(stop.id, buses, Notices.city.list, Notices.roads.list, Notices.bus.list) {
        val list = buses.orEmpty().sortedBy { it.minutes }.distinctBy { it.line to it.route }
        alerts = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            list.associate { b -> (b.line to b.route) to Affects.of(appContext, stop, b, stopNames, System.currentTimeMillis()) }
        }
    }
    val dead = remember(stop.id, Notices.bus.list) { Affects.deadStops(stopNames).filter { it.id == stop.id } }

    val viewContext = LocalContext.current
    val status = when {
        error != null -> "Sin conexión"
        buses == null -> "Cargando…"
        theoretical -> "Horario programado"
        stale -> "Último dato" + (updatedAt?.let { " · $it" } ?: "")
        else -> "En directo" + (updatedAt?.let { " · $it" } ?: "")
    }
    val street = { openStreetView(viewContext, stop) }
    Column(Modifier.fillMaxSize().then(if (design == Design.Ria) Modifier.background(cardColor()) else Modifier).verticalScroll(rememberScrollState())) {
      when (design) {
          Design.Classic -> StopHeader(stop, status, isFavorite, showGrabber, onToggleFavorite, onBack, street)
          Design.Billete -> BilleteHeader(stop, status, isFavorite, showGrabber, onToggleFavorite, onBack, street)
          Design.Ria -> RiaHeader(stop, status, buses.orEmpty(), isFavorite, showGrabber, onToggleFavorite, onBack, street)
      }
      Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 20.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          ActionPill(
            if (planning) "Buscando…" else "Cómo llegar", primary = true, modifier = Modifier.weight(1f),
            icon = { GoIcon(it) },
            enabled = !planning,
            onClick = {
                val from = userLoc ?: lastLocation(appContext)
                if (from == null) {
                    onLocate()
                    android.widget.Toast.makeText(appContext, "Buscando tu ubicación… vuelve a pulsar en unos segundos", android.widget.Toast.LENGTH_LONG).show()
                } else {
                    planning = true; trips = null; directTrips = emptyList()
                    val walkM = (distanceMeters(from.first, from.second, stop.lat, stop.lon) * 1.3).toInt()
                    walkInfo = walkM to kotlin.math.ceil(walkM / 75.0).toInt().coerceAtLeast(1)
                    walkOrigin = from
                    val near = shortWalk(walkInfo?.second)
                    scope.launch {
                        val plan = if (near) null else try { planTrips(appContext, allStops, stop, from) } catch (e: Exception) { null }
                        val opts = plan?.options ?: emptyList()
                        trips = opts
                        directTrips = plan?.direct ?: emptyList()
                        val bestBus = opts.minOfOrNull { it.totalMin }
                        travelWalk = preferWalk(bestBus, walkInfo?.second)
                        planning = false
                    }
                }
            },
          )
          ActionPill("Mapa", primary = false, icon = { NavIcon(1, it, 19.dp) }, onClick = onShowMap)
        }
        if (dead.isNotEmpty()) {
            val only = dead.mapNotNull { it.line }.distinct()
            Row(
                Modifier.padding(top = 12.dp).fillMaxWidth().background(alertRed().copy(alpha = 0.13f), RoundedCornerShape(18.dp)).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PathIcon(I_WARNING, alertRed(), 24.dp)
                Spacer(Modifier.width(12.dp))
                Text(
                    if (dead.any { it.line == null }) "Vitrasa ha anulado esta parada: los buses no paran aquí."
                    else "Vitrasa ha anulado esta parada para ${if (only.size == 1) "la línea" else "las líneas"} ${only.joinToString(", ")}.",
                    fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium,
                )
            }
        }
        trips?.let { opts ->
            TripResults(
                opts, walkInfo, travelWalk, { travelWalk = it }, "Cómo llegar a esta parada",
                "Ahora mismo no encuentro un bus que te lleve (busco paradas a menos de 900 m andando, con un transbordo como máximo).",
                onWalk = { walkOrigin?.let(onShowWalk) ?: onShowMap() }, onTrip = onShowTrip,
            )
        }
        Column(Modifier.padding(top = 14.dp)) {
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(bottom = 8.dp)) }
            val shut = theoretical && dead.any { it.line == null }
            val list = if (!theoretical || dead.isEmpty()) buses else buses?.filter { b -> dead.none { it.line == null || it.line.equals(b.line.trim(), true) } }
            if (theoretical && error == null && !shut) {
                Text(
                    "Sin tiempo real: mostrando horario programado (minutos aproximados).",
                    color = MaterialTheme.colorScheme.tertiary,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
            if (error != null && list != null && list.isNotEmpty()) {
                Text("Mostrando los últimos datos recibidos: pueden no ser exactos.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 8.dp))
            }
            when {
                list == null && error == null -> Text("Cargando…")
                list == null -> {
                    Text("Información de la parada (no en tiempo real)", fontWeight = FontWeight.Medium)
                    Text("Líneas que pasan por aquí:", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp, bottom = 6.dp))
                    stop.lines.chunked(5).forEach { row ->
                        Row(Modifier.padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { row.forEach { LineBadge(it) } }
                    }
                    Text("Los minutos reales aparecerán cuando vuelva la conexión.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                }
                shut -> {}
                list != null && list.isEmpty() -> Text("No hay buses previstos ahora mismo.")
                list != null -> {
                    val groups = remember(list) { list.sortedBy { it.minutes }.groupBy { it.line to it.route }.values.toList() }
                    if (design == Design.Billete) Column {
                        groups.forEachIndexed { index, g ->
                            val bus = g.first()
                            val fromHere = directTrips.filter { isOnPattern(appContext, stop.id, bus, it.pattern) }.minByOrNull { it.totalMin }
                            androidx.compose.runtime.key(bus.line, bus.route) { BusTicket(stop.id, index, bus, g.getOrNull(1), theoretical, alerts[bus.line to bus.route].orEmpty(), { onShowRoute(bus) }, fromHere?.let { t -> { onShowTrip(t) } }) }
                        }
                    } else Surface(shape = RoundedCornerShape(22.dp), color = sheetCard(), contentColor = MaterialTheme.colorScheme.onSurface, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(vertical = 2.dp)) {
                            groups.forEachIndexed { index, g ->
                                val bus = g.first()
                                val fromHere = directTrips.filter { isOnPattern(appContext, stop.id, bus, it.pattern) }
                                    .minByOrNull { it.totalMin }
                                androidx.compose.runtime.key(bus.line, bus.route) { BusRow(stop.id, index, bus, g.getOrNull(1), theoretical, alerts[bus.line to bus.route].orEmpty(), onClick = { onShowRoute(bus) }, onFromHere = fromHere?.let { t -> { onShowTrip(t) } }) }
                            }
                        }
                    }
                    Text(
                        if (design == Design.Classic) "Toca un bus para ver su ruta en el mapa" else "Toca un bus para ver su recorrido",
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 10.dp).align(Alignment.CenterHorizontally),
                    )
                }
            }
        }
      }
      if (!showGrabber) BarSpacer()
    }
}

@Composable
fun LineBadge(line: String) {
    Text(
        line,
        color = if (design == Design.Classic) Color(0xFF222222) else inkOn(colorFor(line)),
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .background(colorFor(line), RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}


@Composable
fun TravelModeButton(walk: Boolean, minutes: Int?, selected: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val fg = if (selected) Color.White else cs.onSurfaceVariant
    Column(
        Modifier.clip(RoundedCornerShape(9.dp))
            .background(if (selected) brandOr(Color(0xFF2F6FE0)) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (walk) WalkIcon(fg, 20.dp) else NavIcon(0, fg, 20.dp)
        Text(minutes?.let { "$it min" } ?: "—", color = fg, fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun WalkIcon(tint: Color, iconSize: androidx.compose.ui.unit.Dp = 22.dp) {
    androidx.compose.foundation.Canvas(Modifier.size(iconSize)) {
        val w = size.width; val h = size.height
        val st = androidx.compose.ui.graphics.drawscope.Stroke(width = w * 0.09f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        drawCircle(tint, radius = w * 0.10f, center = androidx.compose.ui.geometry.Offset(w * 0.56f, h * 0.13f))
        val p = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.52f, h * 0.30f); lineTo(w * 0.44f, h * 0.58f)
            lineTo(w * 0.30f, h * 0.92f)
            moveTo(w * 0.44f, h * 0.58f); lineTo(w * 0.60f, h * 0.72f); lineTo(w * 0.64f, h * 0.92f)
            moveTo(w * 0.50f, h * 0.36f); lineTo(w * 0.30f, h * 0.50f)
            moveTo(w * 0.51f, h * 0.38f); lineTo(w * 0.64f, h * 0.50f); lineTo(w * 0.76f, h * 0.48f)
        }
        drawPath(p, tint, style = st)
    }
}

@Composable
fun NavIcon(kind: Int, tint: Color, iconSize: androidx.compose.ui.unit.Dp = 26.dp) {
    androidx.compose.foundation.Canvas(Modifier.size(iconSize)) {
        val w = size.width; val h = size.height
        val st = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.2.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)
        when (kind) {
            0 -> {
                drawRoundRect(tint, androidx.compose.ui.geometry.Offset(0.18f * w, 0.10f * h), androidx.compose.ui.geometry.Size(0.64f * w, 0.70f * h), androidx.compose.ui.geometry.CornerRadius(0.12f * w), style = st)
                drawLine(tint, androidx.compose.ui.geometry.Offset(0.18f * w, 0.52f * h), androidx.compose.ui.geometry.Offset(0.82f * w, 0.52f * h), st.width, androidx.compose.ui.graphics.StrokeCap.Round)
                drawLine(tint, androidx.compose.ui.geometry.Offset(0.30f * w, 0.28f * h), androidx.compose.ui.geometry.Offset(0.70f * w, 0.28f * h), st.width, androidx.compose.ui.graphics.StrokeCap.Round)
                drawCircle(tint, 0.05f * w, androidx.compose.ui.geometry.Offset(0.32f * w, 0.66f * h))
                drawCircle(tint, 0.05f * w, androidx.compose.ui.geometry.Offset(0.68f * w, 0.66f * h))
                drawLine(tint, androidx.compose.ui.geometry.Offset(0.30f * w, 0.80f * h), androidx.compose.ui.geometry.Offset(0.30f * w, 0.92f * h), st.width, androidx.compose.ui.graphics.StrokeCap.Round)
                drawLine(tint, androidx.compose.ui.geometry.Offset(0.70f * w, 0.80f * h), androidx.compose.ui.geometry.Offset(0.70f * w, 0.92f * h), st.width, androidx.compose.ui.graphics.StrokeCap.Round)
            }
            1 -> {
                val p = androidx.compose.ui.graphics.Path().apply {
                    moveTo(0.08f * w, 0.20f * h); lineTo(0.36f * w, 0.10f * h); lineTo(0.64f * w, 0.20f * h); lineTo(0.92f * w, 0.10f * h)
                    lineTo(0.92f * w, 0.80f * h); lineTo(0.64f * w, 0.90f * h); lineTo(0.36f * w, 0.80f * h); lineTo(0.08f * w, 0.90f * h); close()
                    moveTo(0.36f * w, 0.10f * h); lineTo(0.36f * w, 0.80f * h)
                    moveTo(0.64f * w, 0.20f * h); lineTo(0.64f * w, 0.90f * h)
                }
                drawPath(p, tint, style = st)
            }
            2 -> drawPath(heartPath(w, h), tint, style = st)
            else -> {
                val off = androidx.compose.ui.geometry.Offset(0f, 0f)
                fun line(x0: Float, x1: Float, y: Float) = drawLine(tint, off.copy(x0 * w, y * h), off.copy(x1 * w, y * h), st.width, androidx.compose.ui.graphics.StrokeCap.Round)
                line(0.12f, 0.53f, 0.30f); line(0.79f, 0.88f, 0.30f); drawCircle(tint, 0.12f * w, off.copy(0.66f * w, 0.30f * h), style = st)
                line(0.12f, 0.21f, 0.70f); line(0.47f, 0.88f, 0.70f); drawCircle(tint, 0.12f * w, off.copy(0.34f * w, 0.70f * h), style = st)
            }
        }
    }
}

@Composable
fun TripResults(
    opts: List<TripOption>, walk: Pair<Int, Int>?, travelWalk: Boolean, onMode: (Boolean) -> Unit,
    title: String, emptyText: String, extraMin: Int = 0, onWalk: () -> Unit, onTrip: (TripOption) -> Unit,
) {
  Column {
            val fmt = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
            val bestBus = opts.minOfOrNull { it.totalMin + extraMin }
            val onlyWalk = shortWalk(walk?.second)
            Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f).padding(start = 4.dp), color = floatInk(), fontSize = 18.sp, fontFamily = JakartaBold, fontWeight = FontWeight.Bold)
                if (!onlyWalk) Row(
                    Modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    TravelModeButton(walk = false, minutes = bestBus, selected = !travelWalk) { onMode(false) }
                    TravelModeButton(walk = true, minutes = walk?.second, selected = travelWalk) { onMode(true) }
                }
            }
            if ((travelWalk || onlyWalk) && walk != null) {
                val arrive = fmt.format(java.util.Date(System.currentTimeMillis() + walk.second * 60_000L))
                val faster = bestBus == null || walk.second <= bestBus
                Card(onClick = onWalk, modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp), shape = corner(24), colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = sheetCard(), contentColor = MaterialTheme.colorScheme.onSurface)) {
                    Column(Modifier.padding(16.dp)) {
                        if (faster && !onlyWalk) Text(
                            "Lo más rápido",
                            color = MaterialTheme.colorScheme.onSecondaryContainer, fontSize = 12.sp,
                            modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.secondaryContainer).padding(horizontal = 6.dp, vertical = 1.dp),
                        )
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = if (faster && !onlyWalk) 6.dp else 0.dp)) {
                            WalkIcon(MaterialTheme.colorScheme.onSurface, 22.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("Andando · ${walk.second} min", fontWeight = FontWeight.Medium, fontSize = 16.sp)
                        }
                        Text(
                            (if (walk.first >= 1000) "%.1f km".format(walk.first / 1000.0) else "${walk.first} m") + " · llegas a las $arrive · toca para ver el camino",
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            } else if (opts.isEmpty()) {
                Text(emptyText, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 8.dp))
            } else {
                opts.forEach { o ->
                    val arrive = fmt.format(java.util.Date(System.currentTimeMillis() + (o.totalMin + extraMin) * 60_000L))
                    Card(onClick = { onTrip(o) }, modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp), shape = corner(24), colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = sheetCard(), contentColor = MaterialTheme.colorScheme.onSurface)) {
                        Column(Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                LinePill(o.pattern.line)
                                o.transfer?.let { t -> Text(" + ", fontWeight = FontWeight.Bold); LinePill(t.pattern.line) }
                                Spacer(Modifier.width(10.dp))
                                Text(if (o.transfer != null) "1 transbordo" else niceHeadsign(o.pattern.headsign), Modifier.weight(1f), fontWeight = FontWeight.Medium, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                Text(spanText(o.totalMin + extraMin), Modifier.padding(start = 10.dp), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            }
                            if (o.savedMin > 0) Text(
                                "Esta parada está algo más lejos, pero llegas ${o.savedMin} min antes",
                                color = Color(0xFFE65100), fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp),
                            )
                            val live = if (o.theoretical) "~" else ""
                            val t = o.transfer
                            Text(if (o.walkMin == 0) "Estás en la parada ${o.board.id} (${o.board.name})" else "A pie ${o.walkMin} min → parada ${o.board.id} (${o.board.name})", Modifier.padding(top = 10.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (t == null) {
                                Text("El ${o.pattern.line} sale en $live${o.busMin} min" +
                                    (if (o.target != null) " · bájate en la ${o.dest.id} y anda ${o.endWalkMin} min" else "") +
                                    (if (extraMin > 0) " · luego $extraMin min a pie" else "") + " · llegas a las $arrive", Modifier.padding(top = 2.dp), fontWeight = FontWeight.Medium)
                            } else {
                                Text(
                                    "El ${o.pattern.line} en $live${o.busMin} min · cambia en la ${o.dest.id}" +
                                        (if (t.walkM < 15) "" else " (+${t.walkMin} min a pie)") + " al ${t.pattern.line}",
                                    Modifier.padding(top = 2.dp),
                                )
                                Text(
                                    (if (t.target != null) "Bájate en la ${t.dest.id} y anda ${t.endWalkMin} min · " else "") + (if (extraMin > 0) "Luego $extraMin min a pie · " else "") + "Llegas a las $arrive (~${o.totalMin + extraMin} min)",
                                    Modifier.padding(top = 2.dp), fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                    }
                }
            }
          }
}

private fun openStreetView(context: android.content.Context, stop: Stop) {
    val v = streetViewToward(context, stop)
    val uri = android.net.Uri.parse(
        if (v == null) "https://www.google.com/maps/@?api=1&map_action=pano&viewpoint=${stop.lat},${stop.lon}"
        else "https://www.google.com/maps/@?api=1&map_action=pano&viewpoint=${v.first},${v.second}&heading=${v.third}&pitch=0&fov=100",
    )
    val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, uri)
    try {
        context.startActivity(android.content.Intent(intent).setPackage("com.google.android.apps.maps"))
    } catch (e: android.content.ActivityNotFoundException) {
        try { context.startActivity(intent) } catch (e2: android.content.ActivityNotFoundException) {
            android.widget.Toast.makeText(context, "No hay ninguna app para ver la calle", android.widget.Toast.LENGTH_SHORT).show()
        }
    }
}

private fun streetViewToward(context: android.content.Context, stop: Stop): Triple<Double, Double, Int>? {
    val kx = Math.cos(Math.toRadians(stop.lat)) * 111_320.0
    val ky = 110_540.0
    var bestD = 60.0
    var best: Triple<Double, Double, Int>? = null
    for (r in loadRoutes(context)) for ((id, d) in r.stops) {
        if (id != stop.id) continue
        for (i in 0 until r.pts.size - 1) {
            val a = r.pts[i]; val b = r.pts[i + 1]
            if (b.third < d - 60 || a.third > d + 60) continue
            val ax = (a.second - stop.lon) * kx; val ay = (a.first - stop.lat) * ky
            val dx = (b.second - a.second) * kx; val dy = (b.first - a.first) * ky
            val len2 = dx * dx + dy * dy
            if (len2 < 1.0) continue
            val t = (-(ax * dx + ay * dy) / len2).coerceIn(0.0, 1.0)
            val px = ax + t * dx; val py = ay + t * dy
            val dist = Math.hypot(px, py)
            if (dist >= bestD) continue
            bestD = dist
            val deg = if (dist >= 4.0) Math.toDegrees(Math.atan2(-px, -py)) else Math.toDegrees(Math.atan2(dx, dy)) + 90.0
            best = Triple(stop.lat + py / ky, stop.lon + px / kx, ((deg % 360 + 360) % 360).toInt())
        }
    }
    return best
}

@Composable
private fun sheetCard() = if (design != Design.Classic) cardColor() else if (MaterialTheme.colorScheme.background.luminance() < 0.5f) Color(0xFF1B2644) else Color.White

@Composable
private fun StopHeader(stop: Stop, status: String, isFavorite: Boolean, showGrabber: Boolean, onToggleFavorite: () -> Unit, onClose: () -> Unit, onStreet: () -> Unit) {
    val glass = Color(0xB80F1830)
    val calm = Motion.calm(LocalContext.current)
    val show = remember(stop.id) { androidx.compose.animation.core.Animatable(if (calm) 1f else 0f) }
    LaunchedEffect(stop.id) { show.animateTo(1f, tween(1000, delayMillis = 130, easing = androidx.compose.animation.core.LinearEasing)) }
    Box(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min).clipToBounds().clickable(onClickLabel = "Ver la calle en Google Maps", onClick = onStreet)) {
        androidx.compose.foundation.Image(
            painter = androidx.compose.ui.res.painterResource(LocalContext.current.let { c -> remember(stop.id) { StreetPhotos.of(c, stop.id) } }), contentDescription = null,
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = Modifier.matchParentSize().fastFrames().graphicsLayer { val v = 1f - FastOutSlowInEasing.transform(show.value); scaleX = 1f + 0.2f * v; scaleY = scaleX; translationY = 26.dp.toPx() * v },
        )
        Box(Modifier.matchParentSize().background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0x300A1122), Color(0x660A1122), Color(0xD90A1122)))))
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 14.dp)) {
            if (showGrabber) Box(Modifier.align(Alignment.CenterHorizontally).size(width = 38.dp, height = 5.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color(0xB3FFFFFF)))
            Row(Modifier.padding(top = if (showGrabber) 10.dp else 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.height(38.dp).clip(androidx.compose.foundation.shape.CircleShape).background(glass).padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PinIcon(Color(0xFF7FA8FF), 15.dp, hole = Color(0xFF0F1830))
                    Spacer(Modifier.width(6.dp))
                    Text("Ver la calle en Maps ↗", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                }
                Spacer(Modifier.weight(1f))
                RoundGlass(if (isFavorite) "Quitar de favoritos" else "Añadir a favoritos", glass, onToggleFavorite) { HeartIcon(isFavorite) }
                Spacer(Modifier.width(8.dp))
                RoundGlass("Cerrar", glass, onClose) {
                    androidx.compose.foundation.Canvas(Modifier.size(14.dp)) {
                        val w = 1.8.dp.toPx(); val e = size.width
                        drawLine(Color.White, androidx.compose.ui.geometry.Offset(0f, 0f), androidx.compose.ui.geometry.Offset(e, e), w, androidx.compose.ui.graphics.StrokeCap.Round)
                        drawLine(Color.White, androidx.compose.ui.geometry.Offset(e, 0f), androidx.compose.ui.geometry.Offset(0f, e), w, androidx.compose.ui.graphics.StrokeCap.Round)
                    }
                }
            }
            Spacer(Modifier.height(22.dp))
            RisingText(
                stop.name, { part(show.value, 0.08f, 0.8f) }, maxLines = 2,
                style = androidx.compose.material3.LocalTextStyle.current.copy(color = Color.White, fontSize = 21.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold),
            )
            Text("Parada ${stop.id} · $status", color = Color(0xFFDBE3F5), fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp).graphicsLayer { alpha = part(show.value, 0.5f, 0.85f) })
        }
    }
}

@Composable
private fun RoundGlass(label: String, bg: Color, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier.size(40.dp).clip(androidx.compose.foundation.shape.CircleShape).background(bg).clickable(onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun ActionPill(text: String, primary: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true, icon: @Composable (Color) -> Unit, onClick: () -> Unit) {
    val fg = if (primary) Color.White else MaterialTheme.colorScheme.onSurface
    Row(
        modifier.height(if (design == Design.Classic) 44.dp else 50.dp).clip(corner(25))
            .background(if (primary) (if (design == Design.Billete) TEAL_DEEP else brandOr(Color(0xFF2F6FE0))) else sheetCard()).clickable(enabled = enabled, onClick = onClick).padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        icon(fg)
        Spacer(Modifier.width(8.dp))
        Text(text, color = fg, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
private fun GoIcon(tint: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(18.dp)) {
        val w = size.width; val h = size.height
        val p = androidx.compose.ui.graphics.Path().apply { moveTo(0.10f * w, 0.46f * h); lineTo(0.90f * w, 0.10f * h); lineTo(0.54f * w, 0.90f * h); lineTo(0.43f * w, 0.57f * h); close() }
        drawPath(p, tint, style = androidx.compose.ui.graphics.drawscope.Stroke(1.8.dp.toPx(), join = androidx.compose.ui.graphics.StrokeJoin.Round))
    }
}

@Composable
private fun BusRow(stopId: Int, index: Int, bus: Bus, next: Bus?, theoretical: Boolean, alerts: List<BusAlert>, onClick: () -> Unit, onFromHere: (() -> Unit)?) {
    val calm = Motion.calm(LocalContext.current)
    var go by remember(stopId) { mutableStateOf(calm) }
    val v = remember(stopId) { androidx.compose.animation.core.Animatable(if (calm) 1f else 0f) }
    val pop = remember(stopId) { androidx.compose.animation.core.Animatable(if (calm) 1f else 0.7f) }
    LaunchedEffect(stopId) {
        if (calm) return@LaunchedEffect
        delay(200)
        launch { delay(60); pop.animateTo(1f, androidx.compose.animation.core.spring(0.6f, 260f)) }
        launch { delay(260); go = true }
        v.animateTo(1f, tween(480, easing = FastOutSlowInEasing))
    }
    val here = bus.minutes < 1 && !theoretical
    val glow = remember(stopId) { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(here, go) { if (!here) glow.snapTo(0f) else if (go) { if (calm) glow.snapTo(1f) else glow.animateTo(1f, tween(950, delayMillis = 120, easing = FastOutSlowInEasing)) } }
    val bounds = remember { arrayOfNulls<androidx.compose.ui.geometry.Rect>(1) }
    var gone by remember(stopId) { mutableStateOf(false) }
    LaunchedEffect(gone) { if (gone) { delay(900); gone = false } }
    val approx = if (theoretical) "~" else ""
    var why by remember(stopId, bus.line, bus.route) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().clickable(onClickLabel = "Ver la ruta en el mapa", onClick = { Motion.badgeFrom = bounds[0]; onClick(); if (Motion.flight != null) gone = true; Motion.badgeFrom = null }).fastFrames()
        .drawBehind {
            val g = glow.value; if (g <= 0f) return@drawBehind
            val green = Color(0xFF3CB473); val x = size.width * (1.3f * g)
            drawRect(androidx.compose.ui.graphics.Brush.horizontalGradient(
                0f to green.copy(alpha = 0.24f), 0.72f to green.copy(alpha = 0.24f), 0.9f to Color(0xFF8CFFBE).copy(alpha = 0.24f + 0.34f * (1f - g)), 1f to green.copy(alpha = 0f),
                startX = 0f, endX = if (g >= 1f) size.width * 10 else x.coerceAtLeast(1f)))
        }
        .graphicsLayer { alpha = v.value.coerceIn(0f, 1f); translationY = (1f - v.value) * 30.dp.toPx() }) {
        if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 14.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f))
        Row(Modifier.padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            LinePill(bus.line, Modifier.onGloballyPositioned { bounds[0] = it.boundsInRoot() }.graphicsLayer { scaleX = pop.value; scaleY = pop.value; alpha = if (gone) 0f else 1f })
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(niceHeadsign(bus.route), fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                if (next != null) Text(
                    "Después, en $approx${spanText(next.minutes)}",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                )
            }
            if (alerts.isNotEmpty()) Box(
                Modifier.size(44.dp).clip(androidx.compose.foundation.shape.CircleShape).background(alertRed().copy(alpha = if (why) 0.16f else 0f))
                    .clickable(onClickLabel = if (why) "Ocultar el aviso" else "Ver qué pasa") { why = !why }
                    .semantics { contentDescription = "Aviso en la línea ${bus.line}: ${alerts.first().title}" },
                contentAlignment = Alignment.Center,
            ) { PathIcon(I_WARNING, alertRed(), 24.dp) }
            Spacer(Modifier.width(10.dp))
            when {
                here -> NowText(if (MaterialTheme.colorScheme.background.luminance() < 0.5f) Color(0xFF5CCB8D) else Color(0xFF1C7F47), androidx.compose.material3.LocalTextStyle.current.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold))
                bus.minutes >= 60 -> Text(approx + spanText(bus.minutes), fontSize = 16.sp, fontWeight = FontWeight.Bold)
                else -> Row(verticalAlignment = Alignment.CenterVertically) {
                    RollingNumber(bus.minutes, approx, go, androidx.compose.material3.LocalTextStyle.current.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold))
                    Text(" min", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.graphicsLayer { translationY = 3.5.sp.toPx() })
                }
            }
        }
        androidx.compose.animation.AnimatedVisibility(why && alerts.isNotEmpty()) {
            Column(
                Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp).fillMaxWidth().background(alertRed().copy(alpha = 0.10f), RoundedCornerShape(16.dp)).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                alerts.forEach { a ->
                    Column {
                        Text(a.title, color = alertRed(), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Text(a.text, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(top = 2.dp))
                        Text("Fuente: ${a.source}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
        }
        if (onFromHere != null) Text(
            "Ir desde mi ubicación",
            color = MaterialTheme.colorScheme.primary, fontSize = 13.sp, fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(start = 66.dp, bottom = 10.dp).clip(androidx.compose.foundation.shape.CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)).clickable(onClick = onFromHere).padding(horizontal = 12.dp, vertical = 7.dp),
        )
    }
}

@Composable
private fun alertRed() = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) Color(0xFFFF7A80) else Color(0xFFC8202E)

fun spanText(min: Int) = if (min < 60) "$min min" else "${min / 60} h ${min % 60} min"
