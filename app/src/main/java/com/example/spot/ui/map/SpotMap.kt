package com.example.spot.ui.map

import android.graphics.PointF
import android.util.Log
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.spot.data.model.GeoPoint
import com.example.spot.location.SpotArea
import com.example.spot.ui.theme.Burgundy
import com.example.spot.ui.theme.BurgundyDeep
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import kotlinx.coroutines.suspendCancellableCoroutine
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.Layer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import org.maplibre.geojson.Polygon

/*
 * Every map in SPOT: MapLibre (open source) drawing OpenStreetMap data from OpenFreeMap's free tiles: no API
 * key, no billing. The look is assets/map/spot-style.json: light and muted, with place labels but no food
 * places, since SPOT's own pins are the food. Pins, names and the user's dot are ordinary composables
 * placed over the map with [mapAnchor], so they look exactly as SPOT draws them.
 *
 * Zoom levels are MapLibre's: one less than Google's for the same scale (MapLibre's tiles are 512 px).
 */

internal const val MapLogTag = "SPOT/Map"
private const val StyleUri = "asset://map/spot-style.json"
private const val AnimationMs = 300
private const val RepaintDelayMs = 250L

/** The camera of one map, and where things on it are on the screen. Survives rotation. */
@Stable
class SpotMapState internal constructor(target: GeoPoint, zoom: Double) {
    var target: GeoPoint by mutableStateOf(target)
        private set
    var zoom: Double by mutableDoubleStateOf(zoom)
        private set

    /** True while the camera moves, by a finger or by the app. */
    var isMoving: Boolean by mutableStateOf(false)
        private set

    /** The latest camera movement was started by the user's finger (not by the app). */
    var movedByGesture: Boolean by mutableStateOf(false)
        private set

    /** Changes on every camera frame. Read it in layout or drawing to follow the map without recomposing. */
    internal var frame: Int by mutableIntStateOf(0)
        private set

    private var map: MapLibreMap? by mutableStateOf(null)

    val isReady: Boolean get() = map != null

    /** Where [point] is on the screen, in the map's pixels; null before the map is ready. */
    fun screenPoint(point: GeoPoint): PointF? = map?.projection?.toScreenLocation(point.toLatLng())

    /** The place under a screen position, in the map's pixels. */
    fun pointAt(x: Float, y: Float): GeoPoint? = map?.projection?.fromScreenLocation(PointF(x, y))?.toGeoPoint()

    fun metersPerPixel(latitude: Double): Double? = map?.projection?.getMetersPerPixelAtLatitude(latitude)

    /** Centres the map on [target]. Jumps when [animate] is false (the system's animations are off). */
    suspend fun moveTo(target: GeoPoint, zoom: Double = this.zoom, animate: Boolean) {
        val map = map
        if (map == null) { // not drawn yet: it starts there
            this.target = target
            this.zoom = zoom
            return
        }
        run(map, CameraUpdateFactory.newLatLngZoom(target.toLatLng(), zoom), animate)
    }

    /** Fits every point on the screen, [paddingPx] from the edges. Needs two different points. */
    suspend fun showAll(points: List<GeoPoint>, paddingPx: Int, animate: Boolean) {
        val map = map ?: return
        val distinct = points.distinct()
        if (distinct.size < 2) return
        val bounds = LatLngBounds.Builder().includes(distinct.map { it.toLatLng() }).build()
        run(map, CameraUpdateFactory.newLatLngBounds(bounds, paddingPx), animate)
    }

    private suspend fun run(map: MapLibreMap, update: org.maplibre.android.camera.CameraUpdate, animate: Boolean) {
        if (!animate) {
            map.moveCamera(update)
            return
        }
        suspendCancellableCoroutine { cont ->
            map.animateCamera(update, AnimationMs, object : MapLibreMap.CancelableCallback {
                override fun onCancel() { if (cont.isActive) cont.resume(Unit) }
                override fun onFinish() { if (cont.isActive) cont.resume(Unit) }
            })
        }
    }

    internal fun attach(map: MapLibreMap) {
        map.moveCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder().target(target.toLatLng()).zoom(zoom).build()))
        map.addOnCameraMoveStartedListener { reason ->
            isMoving = true
            movedByGesture = reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE
            sync(map)
        }
        map.addOnCameraMoveListener { sync(map) }
        map.addOnCameraIdleListener {
            isMoving = false
            sync(map)
        }
        this.map = map
        sync(map)
    }

    internal fun detach() {
        map = null
    }

    private fun sync(map: MapLibreMap) {
        val position = map.cameraPosition
        position.target?.let { target = it.toGeoPoint() }
        zoom = position.zoom
        frame++
    }

    companion object {
        val Saver = listSaver<SpotMapState, Double>(
            save = { listOf(it.target.latitude, it.target.longitude, it.zoom) },
            restore = { SpotMapState(GeoPoint(it[0], it[1]), it[2]) },
        )
    }
}

/** A map camera that starts at [target] and survives rotation. A new [key] starts it over. */
@Composable
fun rememberSpotMapState(target: GeoPoint, zoom: Double, key: Any? = null): SpotMapState =
    rememberSaveable(key, saver = SpotMapState.Saver) { SpotMapState(target, zoom) }

/** A route line: a dark casing under a burgundy line; dotted with no casing when [dotted] (walking). */
data class MapRoute(val points: List<GeoPoint>, val dotted: Boolean)

/**
 * The map, with [overlay] drawn over it (use [mapAnchor] and [MapCircle] there).
 *
 * @param lockToArea keeps the camera on [SpotArea] (it can't be panned away or zoomed out past it) and
 *   fades everything outside its outline.
 * @param interactive false: a picture of the map that ignores fingers.
 * @param contentPadding the parts the app covers: the camera centres in what is left, and the
 *   OpenStreetMap credit stays visible.
 */
@Composable
fun SpotMap(
    state: SpotMapState,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    lockToArea: Boolean = false,
    route: MapRoute? = null,
    interactive: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(),
    onMapClick: ((GeoPoint) -> Unit)? = null,
    onMapLongClick: ((GeoPoint) -> Unit)? = null,
    onMapLoaded: () -> Unit = {},
    overlay: @Composable BoxScope.() -> Unit = {},
) {
    if (LocalInspectionMode.current) { // previews can't draw MapLibre
        Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh)) { overlay() }
        return
    }
    val context = LocalContext.current
    val mapView = remember {
        MapLibre.getInstance(context)
        // Texture mode: the map clips, fades and slides with the rest of the Compose UI.
        MapView(context, MapLibreMapOptions.createFromAttributes(context).textureMode(true)).also { it.onCreate(null) }
    }
    MapViewLifecycle(mapView)

    val latestClick by rememberUpdatedState(onMapClick)
    val latestLongClick by rememberUpdatedState(onMapLongClick)
    val latestLoaded by rememberUpdatedState(onMapLoaded)
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }

    DisposableEffect(mapView) {
        mapView.addOnDidFailLoadingMapListener { message ->
            Log.e(MapLogTag, "The map didn't load: $message. Check the internet connection; tiles come from tiles.openfreemap.org.")
        }
        mapView.getMapAsync { m ->
            m.uiSettings.apply {
                isRotateGesturesEnabled = false
                isTiltGesturesEnabled = false
                isCompassEnabled = false
                isLogoEnabled = false
                isAttributionEnabled = true // OpenStreetMap's data licence asks for the credit
            }
            m.addOnMapClickListener { latestClick?.invoke(it.toGeoPoint()); latestClick != null }
            m.addOnMapLongClickListener { latestLongClick?.invoke(it.toGeoPoint()); latestLongClick != null }
            state.attach(m)
            map = m
            m.setStyle(Style.Builder().fromUri(StyleUri)) { loaded ->
                style = loaded
                latestLoaded()
                // In texture mode a style that comes from the cache can finish before the first frame is
                // drawn, leaving the map blank until it moves: ask for frames once it's ready and on screen.
                m.triggerRepaint()
                mapView.postDelayed({ m.triggerRepaint() }, RepaintDelayMs)
            }
        }
        onDispose { state.detach() }
    }

    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    LaunchedEffect(map, contentPadding, interactive) {
        val m = map ?: return@LaunchedEffect
        with(density) {
            val left = contentPadding.calculateStartPadding(direction).toPx()
            val top = contentPadding.calculateTopPadding().toPx()
            val right = contentPadding.calculateEndPadding(direction).toPx()
            val bottom = contentPadding.calculateBottomPadding().toPx()
            m.moveCamera(CameraUpdateFactory.paddingTo(left.toDouble(), top.toDouble(), right.toDouble(), bottom.toDouble()))
            val margin = 8.dp.toPx().roundToInt()
            m.uiSettings.setAttributionMargins(left.roundToInt() + margin, 0, 0, bottom.roundToInt() + margin)
        }
        m.uiSettings.setAllGesturesEnabled(interactive)
        if (interactive) {
            m.uiSettings.isRotateGesturesEnabled = false
            m.uiSettings.isTiltGesturesEnabled = false
        }
    }

    LaunchedEffect(map, style, lockToArea) {
        val m = map ?: return@LaunchedEffect
        val s = style ?: return@LaunchedEffect
        if (lockToArea) lockTo(mapView, m, s, with(density) { AreaFitPadding.toPx().roundToInt() })
    }

    LaunchedEffect(style, route) {
        val s = style ?: return@LaunchedEffect
        showRoute(s, route)
    }

    Box(modifier.semantics { contentDescription?.let { this.contentDescription = it } }) {
        AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().clipToBounds()) {
            if (state.isReady) overlay()
        }
    }
}

/**
 * Places this composable on the map at [point], following the camera. [anchor] is the spot of the composable
 * that sits on the point: (0.5, 1) the bottom centre, a pin's tip; (0.5, 0.5) the centre, a dot.
 */
fun Modifier.mapAnchor(
    state: SpotMapState,
    point: GeoPoint,
    anchor: Offset = Offset(0.5f, 1f),
    offset: IntOffset = IntOffset.Zero,
): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
    layout(constraints.maxWidth, constraints.maxHeight) {
        state.frame // read: placed again on every camera frame (layout only, no recomposition)
        val p = state.screenPoint(point) ?: return@layout
        placeable.place(
            p.x.roundToInt() - (anchor.x * placeable.width).roundToInt() + offset.x,
            p.y.roundToInt() - (anchor.y * placeable.height).roundToInt() + offset.y,
        )
    }
}

/** A circle on the map, [radiusMeters] around [center]: a location's accuracy. */
@Composable
fun MapCircle(state: SpotMapState, center: GeoPoint, radiusMeters: Float, fill: Color, stroke: Color) {
    Canvas(Modifier.fillMaxSize()) {
        state.frame // read: drawn again on every camera frame
        val p = state.screenPoint(center) ?: return@Canvas
        val metersPerPixel = state.metersPerPixel(center.latitude)?.takeIf { it > 0 } ?: return@Canvas
        val radius = (radiusMeters / metersPerPixel).toFloat()
        if (radius < 1f) return@Canvas
        drawCircle(fill, radius, Offset(p.x, p.y))
        drawCircle(stroke, radius, Offset(p.x, p.y), style = Stroke(width = 1.dp.toPx()))
    }
}

internal fun GeoPoint.toLatLng() = LatLng(latitude, longitude)
internal fun LatLng.toGeoPoint() = GeoPoint(latitude, longitude)

private val AreaFitPadding = 16.dp

/**
 * Keeps the camera on [SpotArea]: its centre can't leave the area, and it can't zoom out further than the
 * whole area on screen. Outside the outline the map is faded, inside it is clear, with a thin burgundy edge.
 */
private fun lockTo(mapView: MapView, map: MapLibreMap, style: Style, paddingPx: Int) {
    val bounds = LatLngBounds.Builder()
        .include(LatLng(SpotArea.north, SpotArea.east))
        .include(LatLng(SpotArea.south, SpotArea.west))
        .build()
    map.setLatLngBoundsForCameraTarget(bounds)
    fun fitMinZoom() {
        map.getCameraForLatLngBounds(bounds, intArrayOf(paddingPx, paddingPx, paddingPx, paddingPx))
            ?.zoom?.let(map::setMinZoomPreference)
    }
    if (mapView.width > 0) fitMinZoom()
    mapView.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
        if (r - l != or - ol || b - t != ob - ot) fitMinZoom()
    }

    if (style.getSource(AreaSource) != null) return
    val edge = SpotArea.Boundary.map { Point.fromLngLat(it.longitude, it.latitude) }.let { it + it.first() }
    val world = listOf(
        Point.fromLngLat(-180.0, -85.0), Point.fromLngLat(180.0, -85.0),
        Point.fromLngLat(180.0, 85.0), Point.fromLngLat(-180.0, 85.0), Point.fromLngLat(-180.0, -85.0),
    )
    style.addSource(GeoJsonSource(AreaSource, Feature.fromGeometry(Polygon.fromLngLats(listOf(world, edge)))))
    style.addSource(GeoJsonSource(AreaEdgeSource, Feature.fromGeometry(LineString.fromLngLats(edge))))
    style.addLayer(
        FillLayer(AreaFadeLayer, AreaSource).withProperties(
            PropertyFactory.fillColor(AreaFade.toArgb()),
            PropertyFactory.fillOpacity(AreaFadeOpacity),
        ),
    )
    style.addLayer(
        LineLayer(AreaEdgeLayer, AreaEdgeSource).withProperties(
            PropertyFactory.lineColor(Burgundy.toArgb()),
            PropertyFactory.lineWidth(2f),
            PropertyFactory.lineOpacity(0.7f),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
        ),
    )
}

/** Draws [route], or clears it when null. Under the map's labels, so street names stay readable. */
private fun showRoute(style: Style, route: MapRoute?) {
    if (style.getSource(RouteSource) == null) {
        style.addSource(GeoJsonSource(RouteSource))
        val casing = LineLayer(RouteCasingLayer, RouteSource).withProperties(
            PropertyFactory.lineColor(BurgundyDeep.toArgb()),
            PropertyFactory.lineWidth(9f),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
        )
        val line = LineLayer(RouteLineLayer, RouteSource).withProperties(
            PropertyFactory.lineColor(Burgundy.toArgb()),
            PropertyFactory.lineWidth(6f),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
        )
        // Walking: round dots, a little over two line widths apart (dashes in line widths).
        val dots = LineLayer(RouteDotsLayer, RouteSource).withProperties(
            PropertyFactory.lineColor(Burgundy.toArgb()),
            PropertyFactory.lineWidth(6f),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            PropertyFactory.lineDasharray(arrayOf(0.1f, 2.2f)),
            PropertyFactory.visibility(Property.NONE),
        )
        style.addBelowLabels(casing)
        style.addBelowLabels(line)
        style.addBelowLabels(dots)
    }
    val source = style.getSourceAs<GeoJsonSource>(RouteSource) ?: return
    if (route == null || route.points.size < 2) {
        source.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
        return
    }
    source.setGeoJson(Feature.fromGeometry(LineString.fromLngLats(route.points.map { Point.fromLngLat(it.longitude, it.latitude) })))
    val solid = if (route.dotted) Property.NONE else Property.VISIBLE
    style.getLayer(RouteCasingLayer)?.setProperties(PropertyFactory.visibility(solid))
    style.getLayer(RouteLineLayer)?.setProperties(PropertyFactory.visibility(solid))
    style.getLayer(RouteDotsLayer)?.setProperties(PropertyFactory.visibility(if (route.dotted) Property.VISIBLE else Property.NONE))
}

private fun Style.addBelowLabels(layer: Layer) {
    if (getLayer(FirstLabelLayer) != null) addLayerBelow(layer, FirstLabelLayer) else addLayer(layer)
}

/** The lowest label layer in spot-style.json: the route goes under it. */
private const val FirstLabelLayer = "poi_r20"
private const val AreaSource = "spot-area"
private const val AreaEdgeSource = "spot-area-edge"
private const val AreaFadeLayer = "spot-area-fade"
private const val AreaEdgeLayer = "spot-area-edge"
private const val RouteSource = "spot-route"
private const val RouteCasingLayer = "spot-route-casing"
private const val RouteLineLayer = "spot-route-line"
private const val RouteDotsLayer = "spot-route-dots"
/** A soft grey veil: the map is already near-white, so fading towards white would not show. */
private val AreaFade = Color(0xFF6F6863)
private const val AreaFadeOpacity = 0.28f

/** MapView needs the screen's lifecycle passed on to it. */
@Composable
private fun MapViewLifecycle(mapView: MapView) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) mapView.onPause()
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) mapView.onStop()
            mapView.onDestroy()
        }
    }
}
