package com.vortessence.mahjong.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import com.vortessence.mahjong.ui.theme.TutorialHighlight
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.isOutOfBounds
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vortessence.mahjong.data.model.BoardTile
import com.vortessence.mahjong.data.model.TilePosition
import com.vortessence.mahjong.data.model.GameSettings
import com.vortessence.mahjong.data.model.GameState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.time.Duration.Companion.milliseconds

private class SmashAnimationItem(
    val id: String,
    val tile1: BoardTile,
    val tile2: BoardTile,
    val animatable: Animatable<Float, AnimationVector1D>,
) {
    // Drawn standing and free, whatever the board now says
    val flying1 = tile1.copy(isRemoved = false, isFree = true)
    val flying2 = tile2.copy(isRemoved = false, isFree = true)

    // Click-and-burst at contact, and the flight: an undo cancels both
    var contact: Job? = null
    var flight: Job? = null
}

private data class SmashFrame(
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float,
    val scale: Float,
    val alpha: Float,
    val impactFraction: Float
)

@Composable
fun MahjongBoard(
    gameState: GameState,
    modifier: Modifier = Modifier,
    settings: GameSettings = GameSettings(),
    highlightedTileIds: Set<Int> = emptySet(),
    // Tutorial: ring the zoom-out button
    highlightZoomOut: Boolean = false,
    onZoomedInChange: (Boolean) -> Unit = {},
    onTileClick: (Int) -> Unit,
    onTileMatch: () -> Unit = {},
    // Covered by the toolbar: the table runs on underneath, tiles are fitted above
    bottomOverlap: Dp = 0.dp,
    // A new deal (restart or replay) resets the board, zoom and animations
    deal: Int = 0,
    // This deal's tiles fall onto the board (fresh deals, not ones carried on), clacking as they land
    dealDrop: Boolean = false,
    onDealClack: (DealClack) -> Unit = {},
    // Down (or not to be shown), so coming back to this deal doesn't drop it again
    onDealDone: () -> Unit = {},
) {
    val density = LocalDensity.current
    val paddingPx = with(density) { 16.dp.toPx() }

    var blockedFlashId by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(gameState.blockedTileId) {
        val blockedId = gameState.blockedTileId
        if (blockedId != null) {
            blockedFlashId = blockedId
            try {
                delay(350.milliseconds)
            } finally {
                blockedFlashId = null
            }
        } else {
            blockedFlashId = null
        }
    }

    var boardSize by remember { mutableStateOf(IntSize.Zero) }

    Box(
        modifier = modifier
            .fillMaxSize()
            // Keeps a zoomed-in scene within the board's area
            .clipToBounds()
            .onSizeChanged { boardSize = it }
    ) {
        val canvasW = boardSize.width.toFloat()
        // Laid out, lit and projected above the overlap; it simply continues below
        val canvasH = (boardSize.height - with(density) { bottomOverlap.toPx() }).coerceAtLeast(1f)

        if ((canvasW > 0f) && (canvasH > 0f) && gameState.tiles.isNotEmpty()) {
            key(gameState.constellation.id, deal) {
                BoardContent(
                    gameState = gameState,
                    settings = settings,
                    highlightedTileIds = highlightedTileIds,
                    highlightZoomOut = highlightZoomOut,
                    onZoomedInChange = onZoomedInChange,
                    onTileClick = onTileClick,
                    onTileMatch = onTileMatch,
                    canvasW = canvasW,
                    canvasH = canvasH,
                    paddingPx = paddingPx,
                    density = density,
                    blockedFlashId = blockedFlashId,
                    bottomOverlap = bottomOverlap,
                    dealDrop = dealDrop,
                    onDealClack = onDealClack,
                    onDealDone = onDealDone,
                )
            }
        }
    }
}

@Composable
private fun BoardContent(
    gameState: GameState,
    settings: GameSettings,
    highlightedTileIds: Set<Int>,
    highlightZoomOut: Boolean,
    onZoomedInChange: (Boolean) -> Unit,
    onTileClick: (Int) -> Unit,
    onTileMatch: () -> Unit = {},
    canvasW: Float,
    canvasH: Float,
    paddingPx: Float,
    density: Density,
    blockedFlashId: Int?,
    bottomOverlap: Dp,
    dealDrop: Boolean,
    onDealClack: (DealClack) -> Unit,
    onDealDone: () -> Unit,
) {
    val context = LocalContext.current
    val graphicsLayer = rememberGraphicsLayer()

    // Unzoomed, whole layout
    val baseTransform = remember(gameState.tiles.size, canvasW, canvasH, paddingPx) {
        computeBoardTransform(
            tiles = gameState.tiles,
            availableWidth = canvasW,
            availableHeight = canvasH,
            paddingPx = paddingPx
        )
    }

    // Zooms in on the remaining tiles when autoZoomEnabled
    val targetTransform = remember(
        gameState.tiles,
        canvasW,
        canvasH,
        paddingPx,
        settings.autoZoomEnabled,
        baseTransform,
        density,
    ) {
        if (settings.autoZoomEnabled) {
            val activeTiles = gameState.tiles.filter { !it.isRemoved }
            if (activeTiles.isNotEmpty()) {
                computeBoardTransform(
                    tiles = activeTiles,
                    availableWidth = canvasW,
                    availableHeight = canvasH,
                    paddingPx = paddingPx,
                    // Capped so a big-tiled board's last few tiles don't fill the screen
                    maxZoomFactor = min(AUTO_ZOOM_FACTOR, with(density) { AUTO_ZOOM_MAX_TILE.toPx() } / 2f / baseTransform.unitX)
                        .coerceAtLeast(1.0001f),
                    baseUnitX = baseTransform.unitX
                )
            } else {
                baseTransform
            }
        } else {
            baseTransform
        }
    }

    val zoomAnimSpec = if (settings.animationsEnabled) {
        tween<Float>(durationMillis = 500, easing = FastOutSlowInEasing)
    } else {
        snap()
    }

    val animatedUnitX by animateFloatAsState(
        targetValue = targetTransform.unitX,
        animationSpec = zoomAnimSpec,
        label = "boardUnitX"
    )
    val animatedStartX by animateFloatAsState(
        targetValue = targetTransform.startX,
        animationSpec = zoomAnimSpec,
        label = "boardStartX"
    )
    val animatedStartY by animateFloatAsState(
        targetValue = targetTransform.startY,
        animationSpec = zoomAnimSpec,
        label = "boardStartY"
    )

    val currentTileW = animatedUnitX * 2f
    val currentTileH = currentTileW * BoardTransform.ASPECT_RATIO
    val currentShiftX = currentTileW * BoardTransform.LAYER_SHIFT_FACTOR_X
    val currentShiftY = currentTileH * BoardTransform.LAYER_SHIFT_FACTOR_Y

    val currentTransform = BoardTransform(
        unitX = animatedUnitX,
        tileWidth = currentTileW,
        tileHeight = currentTileH,
        startX = animatedStartX,
        startY = animatedStartY,
        layerShiftX = currentShiftX,
        layerShiftY = currentShiftY,
        depthX = currentShiftX,
        depthY = currentShiftY
    )

    // Each match smash ends in a small burst; low-performance mode's is lite
    val matchBursts = remember(settings.animationsEnabled) { MatchBursts(lite = !settings.animationsEnabled) }
    var activeSmashes by remember { mutableStateOf<List<SmashAnimationItem>>(emptyList()) }
    var prevMoveCount by remember { mutableIntStateOf(gameState.moveHistory.size) }

    // Latest values for the gesture detector (restarting it every zoom frame would drop taps) and
    // the match animations, which run on while the board re-fits
    val latestTiles by rememberUpdatedState(gameState.tiles)
    val latestTransform by rememberUpdatedState(currentTransform)
    val latestOnTileClick by rememberUpdatedState(onTileClick)

    // Not the effect's scope: the next match restarts the effect and must not cut this one short
    val animationScope = rememberCoroutineScope()
    LaunchedEffect(matchBursts) { matchBursts.run() }
    LaunchedEffect(gameState.moveHistory.size, settings.matchSmash) {
        val currentCount = gameState.moveHistory.size
        if (currentCount > prevMoveCount && settings.matchSmash) {
            val latestMove = gameState.moveHistory.last()
            val t1 = gameState.tiles.firstOrNull { it.id == latestMove.tileId1 }
            val t2 = gameState.tiles.firstOrNull { it.id == latestMove.tileId2 }
            if (t1 != null && t2 != null) {
                val animId = "${t1.id}_${t2.id}_${System.currentTimeMillis()}"
                val smashItem = SmashAnimationItem(
                    id = animId,
                    tile1 = t1,
                    tile2 = t2,
                    animatable = Animatable(0f)
                )
                activeSmashes += smashItem
                smashItem.contact = animationScope.launch {
                    // Click and burst as the raised pair's edges touch, at the board's position
                    // by then (it may be re-fitting)
                    delay((SMASH_MILLIS * smashContactFraction(t1, t2, currentTransform)).toLong().milliseconds)
                    onTileMatch()
                    val transform = latestTransform
                    val lift = with(density) { 16.dp.toPx() }
                    matchBursts.burst(
                        x = (transform.tilePixelX(t1.x, t1.z) + transform.tilePixelX(t2.x, t2.z) + transform.tileWidth) / 2f,
                        y = (transform.tilePixelY(t1.y, t1.z) + transform.tilePixelY(t2.y, t2.z) + transform.tileHeight) / 2f - lift,
                        reach = transform.tileWidth * 1.6f,
                        canvasHeight = canvasH,
                        tile = t1.tile,
                    )
                }
                smashItem.flight = animationScope.launch {
                    smashItem.animatable.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = SMASH_MILLIS, easing = LinearEasing)
                    )
                    activeSmashes = activeSmashes.filter { it.id != animId }
                }
            }
        } else if (currentCount < prevMoveCount) {
            // Undo: cancel in-flight animations and pending click-and-bursts
            for (smash in activeSmashes) {
                smash.contact?.cancel()
                smash.flight?.cancel()
            }
            activeSmashes = emptyList()
        }
        prevMoveCount = currentCount
    }

    // Flat layout -> screen via the tilted camera, inverted for taps
    val planeMatrix = remember(canvasW, canvasH) { TableCamera.planeMatrix(canvasW, canvasH) }
    val screenToPlane = remember(planeMatrix) { android.graphics.Matrix().also { planeMatrix.invert(it) } }
    // The area's height changes with the toolbar or tutorial card
    val latestScreenToPlane by rememberUpdatedState(screenToPlane)
    // The hinted pair pulses gold, timed from its appearance (steady with animations off)
    val hinting = (gameState.hintPair != null) && settings.animationsEnabled
    var hintShownAt by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(gameState.hintPair) {
        if (gameState.hintPair != null) hintShownAt = withFrameNanos { FrameClock.seconds(it) }
    }
    // Redrawn at 20 fps for the flicker (looks the same as 30) and the hint pulse; the lamp alone
    // never changes. Remove animations puts the fire out, whatever the setting
    val firelit = settings.fireplaceLit && settings.animationsEnabled
    val ticking = firelit || hinting
    val clockSeconds by produceState(0f, ticking) {
        if (ticking) {
            var last = Long.MIN_VALUE / 2
            val interval = PerfSwitches.fireFps.takeIf { it > 0 }?.let { 1_000_000_000L / it - 2_000_000L } ?: FIRE_FRAME_NANOS
            while (true) withFrameNanos { now ->
                if (now - last >= interval) {
                    last = now
                    value = FrameClock.seconds(now)
                }
            }
        }
    }
    // The deal: the tiles fall onto the board, a fresh deal only and with animations on. A tap
    // hurries it
    val drop = remember {
        if (!dealDrop || !settings.animationsEnabled) return@remember null
        val look = DealDrop.preview ?: DealLook()
        // Out of view: above the screen's top edge, which lies across the table
        val top = floatArrayOf(canvasW / 2f, 0f)
        android.graphics.Matrix().also { TableCamera.planeMatrix(canvasW, canvasH).invert(it) }.mapPoints(top)
        val tileH = baseTransform.tileHeight
        DealDrop(gameState.tiles, DealDrop.seedOf(gameState.tiles), look, tileShare = tileH / canvasH) { tile ->
            val centre = baseTransform.tilePixelY(tile.y, tile.z) + tileH / 2f
            // Its bottom edge, enlarged and turned, clear of the top
            (centre - top[1] + tileH * DEAL_SKY_MARGIN) / (tileH * (1f - look.loom * tileH / canvasH / 2f))
        }
    }
    var dealMs by remember { mutableFloatStateOf(0f) }
    var dealing by remember { mutableStateOf(drop != null) }
    var dealPace by remember { mutableFloatStateOf(1f) }
    // What has landed, for the shadow map and covering, caught up a few times a second
    var landed by remember { mutableStateOf(drop?.landedBy(gameState.tiles, 0f) ?: gameState.tiles) }
    val latestOnDealClack by rememberUpdatedState(onDealClack)
    val latestOnDealDone by rememberUpdatedState(onDealDone)
    LaunchedEffect(drop) {
        if (drop == null) {
            if (dealDrop) latestOnDealDone()
            return@LaunchedEffect
        }
        val clacks = drop.clacks(DealDrop.seedOf(gameState.tiles))
        var next = 0
        var caughtUp = 0f
        delay(drop.look.delayMs.toLong().milliseconds)
        var last = withFrameNanos { it }
        var lastClack = -Float.MAX_VALUE
        while (dealMs < drop.totalMs) {
            withFrameNanos { now ->
                dealMs += (now - last) / 1e6f * dealPace
                last = now
            }
            while (next < clacks.size && clacks[next].atMs <= dealMs) {
                val clack = clacks[next++]
                // Hurried: fewer, so it never rattles
                if (dealPace > 1f && dealMs - lastClack < DEAL_HURRIED_CLACK_MS * dealPace) continue
                lastClack = dealMs
                latestOnDealClack(clack)
            }
            if (dealMs - caughtUp >= DEAL_CATCH_UP_MS) {
                caughtUp = dealMs
                landed = drop.landedBy(latestTiles, dealMs)
            }
        }
        dealing = false
        latestOnDealDone()
    }
    // Shadows and covering follow the tiles as they land
    val shadowTiles = if (dealing) landed else gameState.tiles
    val dealOrder = remember { gameState.tiles.filter { !it.isRemoved }.sortedWith(TileDrawOrder) }
    val dealCovered = remember(landed) {
        if (drop == null) {
            emptySet()
        } else {
            val seen = TileCulling.visibleInDrawOrder(landed).mapTo(HashSet()) { it.id }
            landed.filter { !it.isRemoved && it.id !in seen }.mapTo(HashSet()) { it.id }
        }
    }
    val dealPose = remember { DealPose() }
    val shadowPose = remember { DealPose() }
    val airborne = remember { ArrayList<BoardTile>() }

    // Shadow map rebuilt only when tiles go or the size changes: first at once, later off the main
    // thread, the old map shown meanwhile. Scaling only re-places it
    val tracedShadows = firelit
    val seams = remember(gameState.tiles) { seams(gameState.tiles) }
    // Lower layers are shaded darker from here
    val topLayer = remember(gameState.tiles) { gameState.tiles.filter { !it.isRemoved }.maxOfOrNull { it.z } ?: 0 }
    // Surface map for image sets by the fire, so its light follows the relief (remade once loaded)
    val relief = firelit && !settings.lowPerformance && TileKits.current.stone && ImperialImages.loaded.value
    val shadowMap by produceState<BoardShadowMap?>(null, shadowTiles, canvasW, canvasH, relief) {
        val layout = currentTransform
        value = if (value == null) {
            BoardShadowMap.build(shadowTiles, layout, canvasW, canvasH, relief)
        } else {
            withContext(Dispatchers.Default) { BoardShadowMap.build(shadowTiles, layout, canvasW, canvasH, relief) }
        }
    }
    val placedShadows = shadowMap?.placed(currentTransform, canvasH)
    // Map matches the tiles drawn (not mid-rebuild), so shaders may skip what lies under tiles
    val shadowsFresh = (shadowMap?.tiles === gameState.tiles) && !PerfSwitches.isOff("cullunder")
    // Or tiles only removed since (just after a match): the tiles' light can still skip the rest
    // of their layer, though the table can't skip what was under them
    val tilesWithinMap = remember(shadowMap, gameState.tiles) {
        val then = shadowMap?.tiles
        (then != null) && (then.size == gameState.tiles.size) && gameState.tiles.indices.all { i ->
            val tile = gameState.tiles[i]
            (tile.id == then[i].id) && (tile.position == then[i].position) && (tile.isRemoved || !then[i].isRemoved)
        }
    }
    val tilesCulled = shadowsFresh || (tilesWithinMap && !PerfSwitches.isOff("cullunder"))
    val tableAlbedo = remember(graphicsLayer) { TableSurfaceRenderer.AlbedoCache(graphicsLayer) }
    // Wholly covered tiles are left out
    val visibleTiles = remember(gameState.tiles) {
        if (PerfSwitches.isOff("cull")) gameState.tiles.filter { !it.isRemoved }.sortedWith(TileDrawOrder)
        else TileCulling.visibleInDrawOrder(gameState.tiles)
    }
    // Pinch zoom over the whole scene: screen = scene * zoom + pan, clamped so the table fills the view
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    val zoomedIn by remember { derivedStateOf { zoom > 1.01f } }
    // Once still a moment, the table's colour is redrawn sharp rather than scaled
    var viewSettled by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        snapshotFlow { zoom to pan }.collectLatest {
            viewSettled = false
            delay(VIEW_SETTLE_MILLIS.milliseconds)
            viewSettled = true
        }
    }
    val layerPaint = remember { Paint() }
    // Relief tables' (slate, elm) normal map, so the light catches ridges: drawn on the GPU when
    // the view settles, and kept, re-placed, while it moves
    val surfaceLayer = rememberGraphicsLayer()
    var tableRelief by remember { mutableStateOf<TableSurfaceRenderer.Relief?>(null) }
    val layoutDirection = LocalLayoutDirection.current
    val boardHeight = canvasH + with(density) { bottomOverlap.toPx() }
    LaunchedEffect(settings.tableSurface, canvasW, boardHeight, viewSettled, baseTransform.tileWidth) {
        if (!TableSurfaceRenderer.hasRelief(settings.tableSurface)) {
            tableRelief = null
            return@LaunchedEffect
        }
        if (!viewSettled && (tableRelief?.surface == settings.tableSurface)) return@LaunchedEffect
        TableSurfaceRenderer.bakeRelief(
            settings.tableSurface, surfaceLayer, density, layoutDirection,
            IntSize(canvasW.roundToInt(), boardHeight.roundToInt()), canvasW, canvasH, zoom, pan, baseTransform.tileWidth,
        )?.let { tableRelief = it }
    }
    val tapAt = tapAt@{ offset: Offset ->
        // A tap while dealing hurries the deal and selects nothing
        if (dealing) {
            dealPace = DEAL_HURRY
            return@tapAt
        }
        // Undo zoom and camera
        val p = floatArrayOf((offset.x - pan.x) / zoom, (offset.y - pan.y) / zoom)
        latestScreenToPlane.mapPoints(p)
        val tappedId = findTappedTileId(p[0], p[1], latestTiles, latestTransform)
        if (tappedId != null) {
            latestOnTileClick(tappedId)
        }
    }
    val reportZoom by rememberUpdatedState(onZoomedInChange)
    LaunchedEffect(zoomedIn) { reportZoom(zoomedIn) }
    val scope = rememberCoroutineScope()
    var zoomOutJob by remember { mutableStateOf<Job?>(null) }
    val clampPan = { p: Offset, z: Float ->
        Offset(p.x.coerceIn(canvasW * (1f - z), 0f), p.y.coerceIn(canvasH * (1f - z), 0f))
    }
    val latestClampPan by rememberUpdatedState(clampPan)
    val zoomOut = {
        val fromZoom = zoom
        val fromPan = pan
        zoomOutJob?.cancel()
        zoomOutJob = scope.launch {
            animate(
                0f, 1f,
                animationSpec = if (settings.animationsEnabled) {
                    spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
                } else {
                    snap()
                },
            ) { f, _ ->
                zoom = fromZoom + (1f - fromZoom) * f
                pan = fromPan * (1f - f)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                // Each finger taps separately, so two thumbs can take a pair (the standard
                // detector keeps only the last finger up)
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val pressed = mutableSetOf(down.id)
                    while (pressed.isNotEmpty()) {
                        val event = awaitPointerEvent()
                        for (change in event.changes) {
                            if (change.changedToDownIgnoreConsumed()) {
                                pressed.add(change.id)
                            } else if (change.id in pressed) {
                                // Pinches and drags are consumed by the transform detector
                                if (change.isConsumed || change.isOutOfBounds(size, extendedTouchPadding)) {
                                    pressed.remove(change.id)
                                } else if (change.changedToUpIgnoreConsumed()) {
                                    pressed.remove(change.id)
                                    tapAt(change.position)
                                }
                            }
                        }
                        if (event.changes.none { it.pressed }) break
                    }
                }
            }
            // Inside the tap detector, so a pinch or drag cancels the tap. Unkeyed, so a size change
            // (tutorial card) doesn't drop a pinch
            .pointerInput(Unit) {
                detectTransformGestures { centroid, panChange, zoomChange, _ ->
                    zoomOutJob?.cancel()
                    val newZoom = (zoom * zoomChange).coerceIn(1f, TableCamera.MAX_ZOOM)
                    // Keep the spot under the fingers fixed, then follow them
                    val scenePoint = (centroid - pan) / zoom
                    pan = latestClampPan(centroid - scenePoint * newZoom + panChange, newZoom)
                    zoom = newZoom
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            // Read here, so a change redraws the board
            TileKits.chosen = if (TileKits.OFFERED) TileKits.of(settings.tileSet) else TileKits.IVORY
            // The table's colour never flickers: drawn once in screen pixels, scaled during a pinch
            // or pan, redrawn once the view settles or the size or surface changes
            if (!PerfSwitches.isOff("table")) TableSurfaceRenderer.drawTableAlbedo(
                this, tableAlbedo, settings.tableSurface, canvasW, canvasH, context, zoom, pan, viewSettled,
                tile = baseTransform.tileWidth,
            )
            drawContext.canvas.save()
            drawContext.canvas.translate(pan.x, pan.y)
            drawContext.canvas.scale(zoom, zoom)

            // On its side, the hearth is beyond the far edge
            val flame = FlameLight.at(clockSeconds, settings.lampBrightness, firelit, settings.fireIntensity, hearthAbove = canvasW > canvasH)
            val hintStrength = if (hinting) hintPulse(FrameClock.since(clockSeconds, hintShownAt)) else 1f
            if (!PerfSwitches.isOff("table")) TableSurfaceRenderer.drawTableLight(
                scope = this,
                surface = settings.tableSurface,
                width = canvasW,
                height = canvasH,
                zoom = zoom,
                pan = pan,
                flame = flame,
                shadowMap = placedShadows,
                fireShadows = tracedShadows,
                cullUnder = shadowsFresh,
                relief = tableRelief,
            )
            TileRenderer.TileAtlas.screenScale = zoom * TableCamera.nearEdgeScale()
            // A lit glaze's light this frame, the same for every tile (TileKit.glaze)
            val glazeLook = TileKits.current.glaze
            val lit = glazeLook != null && TileRenderer.TileAtlas.litGlaze(TileKits.current)
            TileRenderer.TileAtlas.glazeShader = if (lit) TableSurfaceRenderer.glaze(canvasW, canvasH, flame, glazeLook!!) else null
            TileRenderer.TileAtlas.micaShader = if (lit && glazeLook!!.twinkle > 0f) {
                TableSurfaceRenderer.mica(canvasW, canvasH, flame, glazeLook)
            } else {
                null
            }

            // While dealing: every tile shown so far, less those the landed ones cover
            val dealNow = if (dealing) drop else null
            val sortedTiles = if (dealNow != null) dealOrder else visibleTiles
            airborne.clear()

            val nativeCanvas = drawContext.canvas.nativeCanvas
            nativeCanvas.save()
            nativeCanvas.concat(planeMatrix)
            // One layer, so the lamp light applies to it whole
            drawContext.canvas.saveLayer(
                Rect(-canvasW * 0.25f, -canvasH * 0.25f, canvasW * 1.25f, canvasH * 1.25f),
                layerPaint,
            )
            // Falling tiles' shadows land on the table too
            var layerShaded = if (dealNow != null) -1 else 0
            if (!PerfSwitches.isOff("tiles")) for (tile in sortedTiles) {
                if (dealNow != null) {
                    if (tile.id in dealCovered) continue
                    dealNow.pose(tile.id, dealMs, dealPose)
                    if (!dealPose.shown) continue
                }
                // Each raised layer's contact shadows go down first, so its own tiles cover any
                // reaching a same-height neighbour
                if (tile.z > layerShaded) {
                    layerShaded = tile.z
                    for (above in sortedTiles) {
                        if (above.z != tile.z) continue
                        val ax = currentTransform.tilePixelX(above.x, above.z)
                        val ay = currentTransform.tilePixelY(above.y, above.z)
                        if (dealNow != null) {
                            if (above.id in dealCovered) continue
                            dealNow.pose(above.id, dealMs, shadowPose)
                            if (!shadowPose.shown) continue
                            if (!shadowPose.landed) {
                                // Nearly down: under its own layer's tiles. Higher ones' come later
                                if (shadowPose.rise <= DEAL_HANDOFF) drawDropShadows(shadowPose, above, ax, ay, currentTransform, canvasW, canvasH, flame)
                                continue
                            }
                        }
                        if (above.z == 0) continue
                        TileRenderer.drawContactShadow(this, ax, ay, currentTransform.tileWidth, currentTransform.tileHeight)
                    }
                }
                val px = currentTransform.tilePixelX(tile.x, tile.z)
                val py = currentTransform.tilePixelY(tile.y, tile.z)
                if (dealNow != null && !dealPose.landed) {
                    // High ones on their own layer, above the board; nearly down, in their place
                    if (dealPose.rise > DEAL_HANDOFF) airborne += tile
                    else drawDealTile(tile, dealPose, px, py, currentTransform, canvasW, canvasH, flame, topLayer)
                    continue
                }
                val isSelected = tile.id == gameState.selectedTileId
                val isHinted = gameState.hintPair?.let { it.first == tile.id || it.second == tile.id } ?: false
                val isBlockedFlash = (blockedFlashId != null) && (tile.id == blockedFlashId)

                TileRenderer.drawTile(
                    scope = this,
                    boardTile = tile,
                    x = px,
                    y = py,
                    width = currentTransform.tileWidth,
                    height = currentTransform.tileHeight,
                    isSelected = isSelected,
                    isHinted = isHinted,
                    isBlockedHighlight = isBlockedFlash,
                    isTutorialHighlight = tile.id in highlightedTileIds,
                    highlightFreeTiles = settings.highlightFreeTiles,
                    glare = tileGlare(px + currentTransform.tileWidth / 2f, py + currentTransform.tileHeight / 2f, canvasW, canvasH, flame),
                    shadows = tileShadows(
                        px + currentTransform.tileWidth / 2f, py + currentTransform.tileHeight / 2f, tile.z,
                        currentTransform.tileWidth, canvasW, canvasH, flame,
                    ),
                    hintStrength = hintStrength,
                    layerShade = ((topLayer - tile.z) * LAYER_SHADE * TileKits.current.layerCue)
                        .coerceAtMost(LAYER_SHADE_MAX * TileKits.current.layerCue.coerceAtLeast(1f)),
                    seams = seams[tile.id],
                    rightAway = sideAway(px + currentTransform.tileWidth, py + currentTransform.tileHeight / 2f, canvasW, canvasH, flame, 1f, 0f),
                    belowAway = sideAway(px + currentTransform.tileWidth / 2f, py + currentTransform.tileHeight, canvasW, canvasH, flame, 0f, -1f),
                )
            }

            // Tiles high in the air are above everything landed: their shadows fall across it all
            if (dealNow != null) for (tile in airborne) {
                dealNow.pose(tile.id, dealMs, shadowPose)
                drawDropShadows(
                    shadowPose, tile, currentTransform.tilePixelX(tile.x, tile.z), currentTransform.tilePixelY(tile.y, tile.z),
                    currentTransform, canvasW, canvasH, flame,
                )
            }

            // Lamp and firelight multiply everything on the table (alpha untouched)
            if (!PerfSwitches.isOff("tilelight")) drawRect(
                brush = TableSurfaceRenderer.tileLight(canvasW, canvasH, flame, placedShadows, tracedShadows, fresh = tilesCulled),
                topLeft = Offset(-canvasW * 0.25f, -canvasH * 0.25f),
                size = Size(canvasW * 1.5f, canvasH * 1.5f),
                blendMode = BlendMode.Modulate,
            )

            // Tiles high in the air, like the smashing pairs: lit, not shadow-mapped; lowest first
            if (dealNow != null && airborne.isNotEmpty()) {
                airborne.sortBy { dealNow.pose(it.id, dealMs, dealPose); dealPose.rise }
                val area = dealBounds(airborne, dealNow, dealMs, dealPose, currentTransform)
                drawContext.canvas.saveLayer(area, layerPaint)
                for (tile in airborne) {
                    dealNow.pose(tile.id, dealMs, dealPose)
                    drawDealTile(
                        tile, dealPose, currentTransform.tilePixelX(tile.x, tile.z), currentTransform.tilePixelY(tile.y, tile.z),
                        currentTransform, canvasW, canvasH, flame, topLayer,
                    )
                }
                if (!PerfSwitches.isOff("tilelight")) drawRect(
                    brush = TableSurfaceRenderer.raisedTileLight(canvasW, canvasH, flame),
                    topLeft = area.topLeft,
                    size = area.size,
                    blendMode = BlendMode.Modulate,
                )
                drawContext.canvas.restore()
            }

            // Smashing pairs on their own small layer, lit but not shadow-mapped (that would show
            // the tiles beneath through them)
            if (activeSmashes.isNotEmpty()) {
                val area = smashBounds(activeSmashes, currentTransform, density)
                drawContext.canvas.saveLayer(area, layerPaint)
                for (smash in activeSmashes) {
                    drawSmashAnimation(
                        smash = smash,
                        transform = currentTransform,
                        density = density,
                    )
                }
                if (!PerfSwitches.isOff("tilelight")) drawRect(
                    brush = TableSurfaceRenderer.raisedTileLight(canvasW, canvasH, flame),
                    topLeft = area.topLeft,
                    size = area.size,
                    blendMode = BlendMode.Modulate,
                )
                drawContext.canvas.restore()
            }
            drawContext.canvas.restore()
            nativeCanvas.restore()
            drawContext.canvas.restore()
        }

        // Own graphics layer, so a burst frame doesn't redraw the whole board; after the lamp's
        // falloff, as firework light is its own
        Canvas(modifier = Modifier.fillMaxSize().graphicsLayer()) {
            if (matchBursts.frame == 0L || matchBursts.idle) return@Canvas
            val nativeCanvas = drawContext.canvas.nativeCanvas
            nativeCanvas.save()
            nativeCanvas.translate(pan.x, pan.y)
            nativeCanvas.scale(zoom, zoom)
            nativeCanvas.concat(planeMatrix)
            matchBursts.draw(this, canvasH)
            nativeCanvas.restore()
        }

        // When zoomed in: one tap back to the whole board
        AnimatedVisibility(
            visible = zoomedIn,
            enter = fadeIn() + scaleIn(initialScale = 0.6f),
            exit = fadeOut() + scaleOut(targetScale = 0.6f),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = 16.dp + bottomOverlap),
        ) {
            FilledTonalIconButton(
                onClick = zoomOut,
                shapes = IconButtonDefaults.shapes(),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
                modifier = Modifier
                    .size(56.dp)
                    .then(if (highlightZoomOut) Modifier.tutorialRing(settings.animationsEnabled) else Modifier),
            ) {
                Icon(Icons.Rounded.ZoomOut, contentDescription = "Zoom out to the whole board", modifier = Modifier.size(28.dp))
            }
        }
    }
}

/** Tutorial pointer: a pulsing sky-blue ring (steady with animations off). */
@Composable
private fun Modifier.tutorialRing(animate: Boolean): Modifier {
    val pulse = if (animate) {
        rememberInfiniteTransition(label = "tutorialRing").animateFloat(
            initialValue = 0.6f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
            label = "tutorialRingAlpha",
        ).value
    } else {
        1f
    }
    return border(4.dp, TutorialHighlight.copy(alpha = pulse), CircleShape)
}

/**
 * The lamp's point-light shadow: offset (centre - light) * zh / (lightHeight - zh), every tile
 * casting as one tile tall (raised tiles' shadows land on the tiles beneath).
 *
 * Darkness is the lamp's share of the light reaching the tile, against the average fire, so it
 * holds still and changes only with the two sliders. The fire's long shadows are in the shaders
 * ([BoardShadowMap]).
 */
private fun tileShadows(cx: Float, cy: Float, z: Int, tileW: Float, w: Float, h: Float, flame: FlameLight): TileShadows {
    // About an eighth of its width tall; light height counts from the surface it rests on
    val top = tileW * 0.12f
    val base = z * tileW * 0.12f
    fun cast(lx: Float, ly: Float, lightHeight: Float, cap: Float): Offset {
        val k = top / (lightHeight - base - top).coerceAtLeast(top)
        val s = Offset((cx - lx) * k, (cy - ly) * k)
        val len = s.getDistance()
        return if (len > cap) s * (cap / len) else s
    }
    val stretch = TableSurfaceRenderer.lampStretch(w, h)
    val lamp = cast(w / 2f + LAMP_U * stretch * h, h / 2f - LAMP_V * h, LAMP_HEIGHT * h, tileW * 0.35f)
    if (flame.power <= 0f) return TileShadows(lamp)
    // Light from each reaching this tile, as the shaders light it
    val u = (cx - w / 2f) / h
    val v = (h / 2f - cy) / h
    val lampHere = flame.lamp * TableSurfaceRenderer.lampLight(u, v, stretch)
    fun fireShare(fu: Float, fv: Float, power: Float): Float {
        val fireHere = flame.falloff(u, v, fu, fv, power) * 0.6f
        return fireHere / (fireHere + lampHere)
    }
    val steady = fireShare(flame.steadyU, flame.steadyV, flame.steadyPower)
    // Partly the tile's contact shadow, which no light fills
    return TileShadows(lamp, lampDarkness = 1f - 0.6f * steady)
}

/** Glossy face's reflection of lamp and fire, by its centre in flat table pixels. */
private fun tileGlare(cx: Float, cy: Float, w: Float, h: Float, flame: FlameLight): Float {
    val u = (cx - w / 2f) / h
    val v = (h / 2f - cy) / h
    return TableSurfaceRenderer.flameGlare(u, v, flame, TableSurfaceRenderer.lampStretch(w, h))
}

/**
 * Per standing tile, the stretches of its right and lower sides against a same-layer neighbour,
 * shaded there: (side, from, to) triples for TileRenderer, from/to 0..1. Left and upper sides
 * aren't seen.
 */
private fun seams(tiles: List<BoardTile>): Map<Int, FloatArray> {
    val out = HashMap<Int, FloatArray>()
    for ((_, layer) in tiles.filter { !it.isRemoved }.groupBy { it.z }) {
        for (a in layer) {
            val right = ArrayList<ClosedFloatingPointRange<Float>>()
            val below = ArrayList<ClosedFloatingPointRange<Float>>()
            for (b in layer) {
                if (b === a) continue
                val dx = b.x - a.x
                val dy = b.y - a.y
                if (abs(dx - 2f) < 0.15f && abs(dy) < 2f) right += max(0f, dy) / 2f..min(2f, dy + 2f) / 2f
                else if (abs(dy - 2f) < 0.15f && abs(dx) < 2f) below += max(0f, dx) / 2f..min(2f, dx + 2f) / 2f
            }
            val spans = ArrayList<Float>()
            for ((side, stretches) in listOf(TileRenderer.SEAM_RIGHT to right, TileRenderer.SEAM_BOTTOM to below)) {
                // Merge meeting stretches, so the shade fades only where the side truly opens
                for (run in merged(stretches)) {
                    spans += side.toFloat()
                    spans += run.start
                    spans += run.endInclusive
                }
            }
            if (spans.isNotEmpty()) out[a.id] = spans.toFloatArray()
        }
    }
    return out
}

private fun merged(stretches: List<ClosedFloatingPointRange<Float>>): List<ClosedFloatingPointRange<Float>> {
    val runs = ArrayList<ClosedFloatingPointRange<Float>>()
    for (s in stretches.sortedBy { it.start }) {
        val last = runs.lastOrNull()
        if (last != null && s.start <= last.endInclusive + 0.01f) runs[runs.size - 1] = last.start..max(last.endInclusive, s.endInclusive)
        else runs += s
    }
    return runs
}

// Per layer below the top, and the cap, so layers read apart without the lowest going murky
private const val LAYER_SHADE = 0.05f
private const val LAYER_SHADE_MAX = 0.21f

/**
 * Darkening of a side at flat pixel ([sx], [sy]) facing ([nu], [nv]) (u right, v up the table),
 * by lamp and fire weighted as the shaders light the table: none facing a light, up to
 * [SIDE_AWAY] facing away.
 */
private fun sideAway(sx: Float, sy: Float, w: Float, h: Float, flame: FlameLight, nu: Float, nv: Float): Float {
    val u = (sx - w / 2f) / h
    val v = (h / 2f - sy) / h
    val stretch = TableSurfaceRenderer.lampStretch(w, h)
    fun facing(lu: Float, lv: Float, lh: Float): Float {
        val du = lu - u
        val dv = lv - v
        val length = sqrt(du * du + dv * dv + lh * lh)
        return (du * nu + dv * nv) / length
    }
    val lampWeight = flame.lamp * TableSurfaceRenderer.lampLight(u, v, stretch)
    val lampFacing = facing(LAMP_U * stretch, LAMP_V, LAMP_HEIGHT)
    var weight = lampWeight
    var facing = lampWeight * lampFacing
    if (flame.power > 0f) {
        val fireWeight = flame.falloff(u, v) * 0.6f
        weight += fireWeight
        facing += fireWeight * facing(flame.u, flame.v, flame.height)
    }
    if (weight <= 0f) return 0f
    return SIDE_AWAY * (0.5f - 1.5f * facing / weight).coerceIn(0f, 1f)
}

private const val SIDE_AWAY = 0.35f

private const val SMASH_MILLIS = 840

// One slow swell and fade per HINT_PULSE_SECONDS, never below HINT_PULSE_LOW
private const val HINT_PULSE_SECONDS = 1.6f
private const val HINT_PULSE_LOW = 0.35f

/** Gold strength [seconds] after the hint appeared: full at first. */
private fun hintPulse(seconds: Float): Float {
    val wave = 0.5f + 0.5f * cos(2f * PI.toFloat() * seconds.coerceAtLeast(0f) / HINT_PULSE_SECONDS)
    return HINT_PULSE_LOW + (1f - HINT_PULSE_LOW) * wave
}

// Stillness before the table's colour is redrawn
private const val VIEW_SETTLE_MILLIS = 150

// Smash phases (fractions of progress): until RUSH_END the pair rises and rushes together,
// accelerating to the clash; then it shrinks into the burst
private const val RUSH_END = 0.70f

// Along that movement (distance 0..1): fully risen by LIFT_END, closing from RUSH_START
private const val LIFT_END = 0.17f
private const val RUSH_START = 0.05f

// Size at the clash, as if nearer the eye
private const val PEAK_SCALE = 1.4f

// Distance grows with time to this power
private const val EASE_IN_POWER = 3.5f

// 20 fps, less a little so 60/120 Hz frames land on it (every 3rd/6th)
private const val FIRE_FRAME_NANOS = 1_000_000_000L / 20 - 2_000_000L

/**
 * Smash progress (0..1) at which the raised pair first touch. Never before the rush is half done,
 * so even neighbours visibly collide.
 */
private fun smashContactFraction(t1: BoardTile, t2: BoardTile, transform: BoardTransform): Float {
    val dx = abs(transform.tilePixelX(t1.x, t1.z) - transform.tilePixelX(t2.x, t2.z))
    val dy = abs(transform.tilePixelY(t1.y, t1.z) - transform.tilePixelY(t2.y, t2.z))
    // Touching once both gaps are within a raised tile's size (near full by then)
    val apart = minOf(
        if (dx > 0f) PEAK_SCALE * transform.tileWidth / dx else 1f,
        if (dy > 0f) PEAK_SCALE * transform.tileHeight / dy else 1f,
    ).coerceIn(0f, 1f)
    // The rush closes the gap by its share squared (see drawSmashAnimation)
    val share = sqrt(1f - apart).coerceAtLeast(0.5f)
    return RUSH_END * (RUSH_START + (1f - RUSH_START) * share).pow(1f / EASE_IN_POWER)
}

/** Reach of the smashes in flight: raised, enlarged tiles with glow and shadows. */
private fun smashBounds(smashes: List<SmashAnimationItem>, transform: BoardTransform, density: Density): Rect {
    val pad = transform.tileWidth * 0.6f + with(density) { 24.dp.toPx() }
    var left = Float.MAX_VALUE
    var top = Float.MAX_VALUE
    var right = -Float.MAX_VALUE
    var bottom = -Float.MAX_VALUE
    for (smash in smashes) for (k in 0..1) {
        val tile = if (k == 0) smash.tile1 else smash.tile2
        val x = transform.tilePixelX(tile.x, tile.z)
        val y = transform.tilePixelY(tile.y, tile.z)
        left = minOf(left, x)
        top = minOf(top, y)
        right = maxOf(right, x + transform.tileWidth)
        bottom = maxOf(bottom, y + transform.tileHeight)
    }
    return Rect(left - pad, top - pad, right + pad, bottom + pad)
}

private fun DrawScope.drawSmashAnimation(
    smash: SmashAnimationItem,
    transform: BoardTransform,
    density: Density
) {
    val p = smash.animatable.value
    val t1 = smash.tile1
    val t2 = smash.tile2

    val start1X = transform.tilePixelX(t1.x, t1.z)
    val start1Y = transform.tilePixelY(t1.y, t1.z)
    val start2X = transform.tilePixelX(t2.x, t2.z)
    val start2Y = transform.tilePixelY(t2.y, t2.z)

    val midX = (start1X + start2X) / 2f
    val midY = (start1Y + start2Y) / 2f

    val maxLift = with(density) { 16.dp.toPx() }

    // One accelerating movement from lift to clash: rising first, then closing ever faster
    val travelled = (p / RUSH_END).coerceIn(0f, 1f).pow(EASE_IN_POWER)
    val liftT = (travelled / LIFT_END).coerceIn(0f, 1f)
    val liftFraction = 1f - (1f - liftT) * (1f - liftT)
    val liftY = -maxLift * liftFraction
    val share = ((travelled - RUSH_START) / (1f - RUSH_START)).coerceIn(0f, 1f)
    val rushEased = share * share
    // Apparent height: keeps growing as it arches in, the shadow falling further away
    val height = 0.6f * liftFraction + 0.4f * rushEased

    val frame = if (p < RUSH_END) {
        SmashFrame(
            x1 = start1X + (midX - start1X) * rushEased,
            y1 = start1Y + (midY - start1Y) * rushEased + liftY,
            x2 = start2X + (midX - start2X) * rushEased,
            y2 = start2Y + (midY - start2Y) * rushEased + liftY,
            scale = 1f + (PEAK_SCALE - 1f) * height,
            alpha = 1f,
            impactFraction = 0f
        )
    } else {
        // Shrinking into the burst, fading after halfway
        val impact = (p - RUSH_END) / (1f - RUSH_END)
        SmashFrame(
            x1 = midX,
            y1 = midY + liftY,
            x2 = midX,
            y2 = midY + liftY,
            scale = PEAK_SCALE * (1f - impact * 0.7f),
            alpha = (2f - 2f * impact).coerceIn(0f, 1f),
            impactFraction = impact
        )
    }

    // Shadow on the table during lift and rush
    if (frame.alpha > 0.05f && p < RUSH_END) {
        val shadowAlpha = 0.35f * liftFraction
        val shadowCorner = CornerRadius(transform.tileWidth * 0.085f)
        val shadowW = transform.tileWidth * frame.scale
        val shadowH = transform.tileHeight * frame.scale
        val shadowOffset = with(density) { (6.dp + 16.dp * height).toPx() }

        drawRoundRect(
            color = Color.Black.copy(alpha = shadowAlpha),
            topLeft = Offset(frame.x1 + shadowOffset, frame.y1 - liftY + shadowOffset * 0.7f),
            size = Size(shadowW, shadowH),
            cornerRadius = shadowCorner
        )
        drawRoundRect(
            color = Color.Black.copy(alpha = shadowAlpha),
            topLeft = Offset(frame.x2 + shadowOffset, frame.y2 - liftY + shadowOffset * 0.7f),
            size = Size(shadowW, shadowH),
            cornerRadius = shadowCorner
        )
    }

    // Lower tile first (then left, then upper); when fading, both on one layer
    if (frame.alpha > 0.01f) {
        val fading = frame.alpha < 0.99f
        if (fading) {
            // Met by now: a tile's size around them covers their glow
            val w = transform.tileWidth
            val h = transform.tileHeight
            fadePaint.alpha = frame.alpha
            drawContext.canvas.saveLayer(Rect(frame.x1 - w, frame.y1 - h, frame.x1 + 2f * w, frame.y1 + 2f * h), fadePaint)
        }
        val oneFirst = (t1.z < t2.z) || ((t1.z == t2.z) &&
            ((frame.x1 < frame.x2) || ((frame.x1 == frame.x2) && (frame.y1 <= frame.y2))))
        if (oneFirst) {
            drawSingleAnimatingTile(smash.flying1, frame.x1, frame.y1, frame.scale, transform)
            drawSingleAnimatingTile(smash.flying2, frame.x2, frame.y2, frame.scale, transform)
        } else {
            drawSingleAnimatingTile(smash.flying2, frame.x2, frame.y2, frame.scale, transform)
            drawSingleAnimatingTile(smash.flying1, frame.x1, frame.y1, frame.scale, transform)
        }
        if (fading) drawContext.canvas.restore()
    }
}

private val fadePaint = Paint()

// Deal: a falling tile leaves the air for its place in the board below this height (tile heights:
// half a layer)
private const val DEAL_HANDOFF = 0.065f
// Room above the view's top edge when a tile starts (tile heights), for its size and turn
private const val DEAL_SKY_MARGIN = 0.8f
// The landed tiles' shadow map and covering are caught up this often
private const val DEAL_CATCH_UP_MS = 120f
// A tap speeds the deal by this, its clacks no closer than this (ms of the hurried clock / pace)
private const val DEAL_HURRY = 4f
private const val DEAL_HURRIED_CLACK_MS = 90f
// A falling tile's height above its place for its shadows, per pixel it is drawn up the screen: the
// fall is drawn larger than life, the light's geometry isn't. Lower for the fire, which is low
// itself, so its shadow is on the table for most of the fall rather than a flash at the end
private const val DEAL_LIFT = 0.244f
private const val DEAL_FIRE_LIFT = 0.061f
// A tile's thickness in tile widths, as tileShadows has it
private const val DEAL_THICKNESS = 0.12f
// The fire's shadow shows once thrown no more than this many times the tile's distance from the hearth
private const val DEAL_FIRE_REACH = 3f

/**
 * A falling tile's shadows, cast from where the lights are. The lamp's leans away from the lamp,
 * further the higher the tile, broad and soft, and closes in, sharpening into its resting shadow, as
 * it lands. By the fire, once the tile is below the flames, a long streak thrown away from the hearth
 * sweeps in towards it, ending as its resting fire shadow; it flickers with the flames.
 */
private fun DrawScope.drawDropShadows(
    pose: DealPose, tile: BoardTile, x: Float, y: Float, transform: BoardTransform, w: Float, h: Float, flame: FlameLight,
) {
    val tileW = transform.tileWidth
    val tileH = transform.tileHeight
    val cx = x + tileW / 2f
    val cy = y + tileH / 2f
    val rest = tileShadows(cx, cy, tile.z, tileW, w, h, flame)
    val near = pose.shadow
    val lift = pose.rise * tileH * DEAL_LIFT
    val top = tileW * DEAL_THICKNESS
    val base = tile.z * top
    // The lamp: beyond its resting cast by the extra height
    val stretch = TableSurfaceRenderer.lampStretch(w, h)
    val lampH = LAMP_HEIGHT * h - base
    val extra = (lift + top) / (lampH - lift - top).coerceAtLeast(top) - top / (lampH - top)
    val lampAway = rest.lamp + Offset(cx - (w / 2f + LAMP_U * stretch * h), cy - (h / 2f - LAMP_V * h)) * extra
    TileRenderer.drawRestingShadowsAt(this, tile.z, x, y, tileW, tileH, rest.copy(lamp = lampAway, lampDarkness = rest.lampDarkness * near * near))
    // Its soft part fades as the sharp one comes in
    TileRenderer.drawDropShadow(
        this, x, y, tileW, tileH, strength = rest.lampDarkness * near * (1f - near) * 2f, spread = 0.3f * (1f - near), away = lampAway,
        softness = 1f - near,
    )
    // The fire: from its underside to its top, so a streak, only once below the flames
    val fireShare = (1f - rest.lampDarkness) / 0.6f
    val fireH = flame.flameHeight * h - base
    val fireLift = pose.rise * tileH * DEAL_FIRE_LIFT
    if (flame.power <= 0f || fireShare < 0.02f || fireLift >= fireH) return
    val k0 = fireLift / (fireH - fireLift)
    if (k0 >= DEAL_FIRE_REACH) return
    val k1 = if (fireLift + top < fireH) min((fireLift + top) / (fireH - fireLift - top), DEAL_FIRE_REACH) else DEAL_FIRE_REACH
    val away = Offset(cx - (w / 2f + flame.u * h), cy - (h / 2f - flame.v * h))
    val fade = 1f - k0 / DEAL_FIRE_REACH
    val strength = (fireShare * fade * fade).coerceAtMost(1f)
    val from = away * k0
    val to = away * k1
    val stamps = ((to - from).getDistance() / (tileW * 0.3f)).toInt().coerceIn(1, 8)
    // Overlapping stamps make up the streak's strength
    val each = 1f - (1f - strength).pow(1f / stamps)
    for (k in 0 until stamps) {
        val along = if (stamps == 1) 0.5f else k / (stamps - 1f)
        TileRenderer.drawDropShadow(
            this, x, y, tileW, tileH, strength = each, spread = 0.08f + 0.2f * (1f - near), away = from + (to - from) * along,
            softness = 0.4f + 0.6f * (1f - near),
        )
    }
}

/** A tile of the deal in the air or settling: raised, nearer, turned. */
private fun DrawScope.drawDealTile(
    tile: BoardTile, pose: DealPose, px: Float, py: Float, transform: BoardTransform, w: Float, h: Float, flame: FlameLight, topLayer: Int,
) {
    val tileW = transform.tileWidth
    val tileH = transform.tileHeight
    val x = px + pose.shiftX * tileW
    val y = py - pose.rise * tileH
    val pivot = Offset(x + tileW / 2f, y + tileH / 2f)
    withTransform({
        rotate(pose.rotation, pivot)
        scale(pose.scale, pose.scale, pivot)
    }) {
        TileRenderer.drawTile(
            scope = this,
            boardTile = tile,
            x = x,
            y = y,
            width = tileW,
            height = tileH,
            glare = tileGlare(px + tileW / 2f, py + tileH / 2f, w, h, flame),
            // Its shadows are drawn where it will rest
            shadows = TileShadows(Offset.Zero, lampDarkness = 0f),
            layerShade = ((topLayer - tile.z) * LAYER_SHADE * TileKits.current.layerCue)
                .coerceAtMost(LAYER_SHADE_MAX * TileKits.current.layerCue.coerceAtLeast(1f)),
            rightAway = sideAway(px + tileW, py + tileH / 2f, w, h, flame, 1f, 0f),
            belowAway = sideAway(px + tileW / 2f, py + tileH, w, h, flame, 0f, -1f),
        )
    }
}

/** Reach of the tiles in the air: raised, enlarged and turned. */
private fun dealBounds(tiles: List<BoardTile>, drop: DealDrop, ms: Float, pose: DealPose, transform: BoardTransform): Rect {
    var left = Float.MAX_VALUE
    var top = Float.MAX_VALUE
    var right = -Float.MAX_VALUE
    var bottom = -Float.MAX_VALUE
    val w = transform.tileWidth
    val h = transform.tileHeight
    for (tile in tiles) {
        drop.pose(tile.id, ms, pose)
        // Centre, and half the diagonal of the enlarged tile (any turn stays within it)
        val cx = transform.tilePixelX(tile.x, tile.z) + w / 2f + pose.shiftX * w
        val cy = transform.tilePixelY(tile.y, tile.z) + h / 2f - pose.rise * h
        val reach = pose.scale * 0.5f * sqrt(w * w + h * h) * 1.15f
        left = minOf(left, cx - reach)
        top = minOf(top, cy - reach)
        right = maxOf(right, cx + reach)
        bottom = maxOf(bottom, cy + reach)
    }
    return Rect(left, top, right, bottom)
}

private fun DrawScope.drawSingleAnimatingTile(
    tile: BoardTile,
    posX: Float,
    posY: Float,
    scale: Float,
    transform: BoardTransform,
) {
    val pivot = Offset(posX + transform.tileWidth / 2f, posY + transform.tileHeight / 2f)
    withTransform({
        scale(scale, scale, pivot = pivot)
    }) {
        // From shapes: the pair outgrows the atlas's images
        TileRenderer.drawTile(
            scope = this,
            boardTile = tile,
            x = posX,
            y = posY,
            width = transform.tileWidth,
            height = transform.tileHeight,
            isSelected = true,
            live = true,
        )
    }
}

/** Tile positions and sizes that fit the constellation in the viewport. */
data class BoardTransform(
    val unitX: Float,
    val tileWidth: Float,
    val tileHeight: Float,
    val startX: Float,
    val startY: Float,
    val layerShiftX: Float,
    val layerShiftY: Float,
    val depthX: Float,
    val depthY: Float
) {
    fun tilePixelX(gridX: Float, layerZ: Int): Float {
        return startX + gridX * unitX - layerZ * layerShiftX
    }

    fun tilePixelY(gridY: Float, layerZ: Int): Float {
        return startY + gridY * (unitX * ASPECT_RATIO) - layerZ * layerShiftY
    }

    companion object {
        const val ASPECT_RATIO = 1.333f // width : height = 3 : 4
        // The camera looks slightly up the table: thickness shows mostly on the lower edge, a
        // sliver on the right; stacked tiles shift the same way
        const val LAYER_SHIFT_FACTOR_X = 0.03f
        const val LAYER_SHIFT_FACTOR_Y = 0.13f
    }
}

/**
 * Tile extent in board units (a tile is 2 x 2 * [BoardTransform.ASPECT_RATIO]), layers shifted up
 * and left as drawn; a 10-unit square when empty.
 */
internal class BoardBounds(val minX: Float, val maxX: Float, val minY: Float, val maxY: Float) {
    val width get() = max(1f, maxX - minX)
    val height get() = max(1f, maxY - minY)

    companion object {
        fun of(positions: Iterable<TilePosition>): BoardBounds {
            val aspectRatio = BoardTransform.ASPECT_RATIO
            val shiftX = 2f * BoardTransform.LAYER_SHIFT_FACTOR_X
            val shiftY = 2f * aspectRatio * BoardTransform.LAYER_SHIFT_FACTOR_Y
            var minX = Float.MAX_VALUE
            var maxX = -Float.MAX_VALUE
            var minY = Float.MAX_VALUE
            var maxY = -Float.MAX_VALUE
            for (p in positions) {
                minX = min(minX, p.x - p.z * shiftX)
                maxX = max(maxX, p.x + 2f - p.z * shiftX + shiftX)
                minY = min(minY, p.y * aspectRatio - p.z * shiftY)
                maxY = max(maxY, (p.y + 2f) * aspectRatio - p.z * shiftY + shiftY)
            }
            return if (minX == Float.MAX_VALUE) BoardBounds(0f, 10f, 0f, 10f) else BoardBounds(minX, maxX, minY, maxY)
        }
    }
}

internal fun computeBoardTransform(
    tiles: List<BoardTile>,
    availableWidth: Float,
    availableHeight: Float,
    paddingPx: Float,
    maxZoomFactor: Float = 1f,
    baseUnitX: Float = 0f,
): BoardTransform {
    val aspectRatio = BoardTransform.ASPECT_RATIO

    val bounds = BoardBounds.of(tiles.map { it.position })
    val minNormX = bounds.minX
    val minNormY = bounds.minY
    val totalNormW = bounds.width
    val totalNormH = bounds.height

    // Centred on the screen, the board's near rows are widened and lengthened by the camera as
    // far as they reach towards the viewer: the largest board whose near edge, so magnified, fits
    // within the padding (found by halving; it grows steadily with the tiles' size)
    val roomW = max(10f, availableWidth - paddingPx * 2f)
    val roomH = max(10f, availableHeight - paddingPx * 2f)
    val tilt = Math.toRadians(TableCamera.TILT_DEGREES.toDouble()).toFloat()
    val distance = TableCamera.DISTANCE
    fun fits(unit: Float): Boolean {
        val halfH = (totalNormH * unit * 0.5f / availableHeight).coerceAtMost(0.5f)
        val near = distance / (distance - halfH * kotlin.math.sin(tilt))
        return totalNormW * unit * near <= roomW && totalNormH * unit * kotlin.math.cos(tilt) * near <= roomH
    }
    var low = 0f
    var high = min(roomW / totalNormW, roomH / (totalNormH * kotlin.math.cos(tilt)))
    repeat(24) {
        val mid = (low + high) * 0.5f
        if (fits(mid)) low = mid else high = mid
    }
    var unitX = low
    if (baseUnitX > 0f && maxZoomFactor > 1f) {
        unitX = min(unitX, baseUnitX * maxZoomFactor)
    }

    val tileW = unitX * 2f
    val tileH = tileW * aspectRatio

    val layerShiftX = tileW * BoardTransform.LAYER_SHIFT_FACTOR_X
    val layerShiftY = tileH * BoardTransform.LAYER_SHIFT_FACTOR_Y

    val boardPixelW = totalNormW * unitX
    val boardPixelH = totalNormH * unitX

    val startX = (availableWidth - boardPixelW) * 0.5f - minNormX * unitX
    val startY = (availableHeight - boardPixelH) * 0.5f - minNormY * unitX

    return BoardTransform(
        unitX = unitX,
        tileWidth = tileW,
        tileHeight = tileH,
        startX = startX,
        startY = startY,
        layerShiftX = layerShiftX,
        layerShiftY = layerShiftY,
        depthX = layerShiftX,
        depthY = layerShiftY
    )
}

/** The top-most active tile at a touch. */
private fun findTappedTileId(
    touchX: Float,
    touchY: Float,
    tiles: List<BoardTile>,
    transform: BoardTransform
): Int? {
    // Reverse draw order: top-most first
    val sorted = tiles
        .filter { !it.isRemoved }
        .sortedWith(TileDrawOrder.reversed())

    for (tile in sorted) {
        val px = transform.tilePixelX(tile.x, tile.z)
        val py = transform.tilePixelY(tile.y, tile.z)
        val right = px + transform.tileWidth + transform.depthX
        val bottom = py + transform.tileHeight + transform.depthY

        if (touchX in px..right && touchY in py..bottom) {
            return tile.id
        }
    }
    return null
}

// Auto-zoom caps: times the whole board's size, and tile width (~1.3x the gentlest levels' tiles)
private const val AUTO_ZOOM_FACTOR = 1.8f
private val AUTO_ZOOM_MAX_TILE = 62.dp
