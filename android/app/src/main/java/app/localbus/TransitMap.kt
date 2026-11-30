package uk.hrebeni.transit

import android.animation.ValueAnimator
import android.graphics.Color as AndroidColor
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.location.Location
import android.view.Gravity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleOpacity
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeOpacity
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.circleTranslate
import org.maplibre.android.style.layers.PropertyFactory.iconColor
import org.maplibre.android.style.layers.PropertyFactory.iconOpacity
import org.maplibre.android.style.layers.PropertyFactory.iconRotationAlignment
import org.maplibre.android.style.layers.PropertyFactory.textAllowOverlap
import org.maplibre.android.style.layers.PropertyFactory.textColor
import org.maplibre.android.style.layers.PropertyFactory.textField
import org.maplibre.android.style.layers.PropertyFactory.textFont
import org.maplibre.android.style.layers.PropertyFactory.textIgnorePlacement
import org.maplibre.android.style.layers.PropertyFactory.symbolSortKey
import org.maplibre.android.style.layers.PropertyFactory.textOpacity
import org.maplibre.android.style.layers.PropertyFactory.textSize
import org.maplibre.android.style.layers.Property.ICON_ROTATION_ALIGNMENT_MAP
import org.maplibre.android.style.layers.PropertyFactory.fillColor
import org.maplibre.android.style.layers.PropertyFactory.fillOutlineColor
import org.maplibre.android.style.layers.PropertyFactory.lineCap
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineJoin
import org.maplibre.android.style.layers.PropertyFactory.lineOpacity
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.layers.PropertyFactory.iconAllowOverlap
import org.maplibre.android.style.layers.PropertyFactory.iconIgnorePlacement
import org.maplibre.android.style.layers.PropertyFactory.iconImage
import org.maplibre.android.style.layers.PropertyFactory.iconRotate
import org.maplibre.android.style.layers.Property.LINE_CAP_ROUND
import org.maplibre.android.style.layers.Property.LINE_JOIN_ROUND
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

private const val VEHICLE_MOTION_DURATION_MS = 650L

@Composable
fun TransitMap(
    state: TransitUiState,
    onStopClick: (Stop) -> Unit,
    onVehicleClick: (Vehicle) -> Unit,
    userLocation: Location? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val dark = isSystemInDarkTheme()
    val colors = MaterialTheme.colorScheme
    val newestState by rememberUpdatedState(state)
    val newestStopClick by rememberUpdatedState(onStopClick)
    val newestVehicleClick by rememberUpdatedState(onVehicleClick)
    val newestUserLocation by rememberUpdatedState(userLocation)
    val bearingTracker = remember { VehicleBearingTracker() }
    val renderState = remember { MapRenderState() }
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    val mapView = remember(dark) {
        MapView(context, MapLibreMapOptions.createFromAttributes(context).camera(
            CameraPosition.Builder().target(LatLng(47.16, 27.58)).zoom(12.0).build(),
        ).compassEnabled(false).logoEnabled(false).attributionGravity(Gravity.BOTTOM or Gravity.LEFT)).apply { onCreate(null) }
    }

    LaunchedEffect(map, userLocation) {
        val location = userLocation ?: return@LaunchedEffect
        map?.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(location.latitude, location.longitude), 15.0), 450)
    }

    DisposableEffect(owner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                Lifecycle.Event.ON_DESTROY -> mapView.onDestroy()
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            renderState.stopVehicleMotion()
            mapView.onDestroy()
        }
    }

    AndroidView(
        factory = {
            mapView.apply {
                getMapAsync { readyMap ->
                    map = readyMap
                    readyMap.uiSettings.apply {
                        isCompassEnabled = false
                        isLogoEnabled = false
                        isAttributionEnabled = true
                    }
                    readyMap.setStyle(if (dark) MAP_DARK else MAP_LIGHT) { readyStyle ->
                        style = readyStyle
                        tuneBaseMapContrast(readyStyle, dark, colors)
                        addLayers(readyStyle, colors.primary.toArgb(), dark, context.resources.displayMetrics.density)
                        render(readyStyle, newestState, dark, bearingTracker, renderState, readyMap, newestUserLocation)
                    }
                    readyMap.addOnCameraIdleListener {
                        style?.let { activeStyle -> updateStopFeatures(activeStyle, readyMap, newestState) }
                    }
                    readyMap.addOnMapClickListener { point ->
                        val activeStyle = style ?: return@addOnMapClickListener false
                        val screenPoint = readyMap.projection.toScreenLocation(point)
                        // Vehicles sit above stops, so prefer them when both are under the finger.
                        val feature = readyMap.queryRenderedFeatures(screenPoint, *VEHICLE_HIT_LAYERS).firstOrNull()
                            ?: readyMap.queryRenderedFeatures(screenPoint, STOPS_LAYER, STOPS_HIT_LAYER).firstOrNull()
                            ?: return@addOnMapClickListener false
                        feature.properties()?.get("kind")?.asString?.let { kind ->
                            val id = feature.properties()?.get("id")?.asString?.toLongOrNull()
                            when (kind) {
                                "stop" -> newestState.snapshot.stops.firstOrNull { it.id == id }?.let(newestStopClick)
                                "vehicle" -> newestState.snapshot.vehicles.firstOrNull { it.id == id }?.let(newestVehicleClick)
                            }
                        }
                        activeStyle.isFullyLoaded
                    }
                }
            }
        },
        update = { if (style != null) render(style!!, state, dark, bearingTracker, renderState, map, userLocation) },
        modifier = modifier.fillMaxSize(),
    )
}

private fun tuneBaseMapContrast(style: Style, dark: Boolean, colors: ColorScheme) {
    val background = colors.surface
    fun tone(color: Color, alpha: Float) = color.copy(alpha = alpha).compositeOver(background)
    // OpenFreeMap's dark style uses rgb(10,10,10) buildings on an rgb(12,12,12)
    // background. Keep this independent of dynamic system colours so buildings stay
    // legible on every device, including a very dark wallpaper-derived palette.
    val building = if (dark) Color(0xFF2B2D32) else tone(colors.surfaceContainerHigh, 0.96f)
    val outline = if (dark) Color(0xFF565962) else tone(colors.outlineVariant, 0.82f)
    // Keep the base map quieter than route lines. Dynamic phone colors only lightly tint roads
    // in dark mode, where a saturated primary otherwise competes with dark route colors.
    val minorRoad = tone(colors.onSurfaceVariant, if (dark) 0.16f else 0.24f)
    val majorRoad = tone(colors.primary, if (dark) 0.22f else 0.36f)
    val majorCasing = tone(colors.primary, if (dark) 0.3f else 0.52f)
    (style.getLayer("building") as? FillLayer)?.setProperties(
        fillColor(mapColor(building)),
        fillOutlineColor(mapColor(outline)),
    )
    mapOf(
        "highway_path" to (minorRoad to if (dark) 0.4f else 0.55f),
        "highway_minor" to (minorRoad to if (dark) 0.45f else 0.6f),
        "highway_major_casing" to (majorCasing to if (dark) 0.48f else 0.65f),
        "highway_major_inner" to (majorRoad to if (dark) 0.54f else 0.72f),
        "highway_major_subtle" to (minorRoad to if (dark) 0.4f else 0.55f),
        "highway_motorway_casing" to (majorCasing to if (dark) 0.52f else 0.7f),
        "highway_motorway_inner" to (majorRoad to if (dark) 0.58f else 0.78f),
        "highway_motorway_subtle" to (minorRoad to if (dark) 0.45f else 0.6f),
        "road_pier" to (minorRoad to if (dark) 0.4f else 0.55f),
    ).forEach { (layerId, appearance) ->
        val (color, opacity) = appearance
        (style.getLayer(layerId) as? LineLayer)?.setProperties(lineColor(mapColor(color)), lineOpacity(opacity))
    }
}

private fun mapColor(color: Color): String = "#${(color.toArgb() and 0x00FFFFFF).toString(16).padStart(6, '0')}"

private fun addLayers(style: Style, primary: Int, dark: Boolean, density: Float) {
    val ink = if (dark) "#e5e7eb" else "#1f2430"
    val paper = if (dark) "#26282e" else "#ffffff"
    style.addSource(GeoJsonSource(STOPS_SOURCE, FeatureCollection.fromFeatures(emptyList())))
    // Stops shrink at city scale so the network stays readable, and grow when zoomed in.
    style.addLayer(CircleLayer(STOPS_LAYER, STOPS_SOURCE).withProperties(
        circleRadius(Expression.interpolate(Expression.linear(), Expression.zoom(),
            Expression.stop(11, 1.5f), Expression.stop(13, 2.5f), Expression.stop(14, 3.5f),
            Expression.stop(15, 4.5f), Expression.stop(16, 5.5f), Expression.stop(17, 7f))),
        circleColor(paper),
        circleStrokeColor(ink),
        circleStrokeWidth(Expression.interpolate(Expression.linear(), Expression.zoom(),
            Expression.stop(11, 0.8f), Expression.stop(14, 1.5f), Expression.stop(16, 2f))),
        circleOpacity(1f),
        circleStrokeOpacity(Expression.interpolate(Expression.linear(), Expression.zoom(),
            Expression.stop(11, 0.55f), Expression.stop(14, 0.9f))),
    ))
    style.addLayer(CircleLayer(STOPS_SELECTED_LAYER, STOPS_SOURCE).withProperties(
        circleRadius(9f), circleColor(ink), circleStrokeColor(paper), circleStrokeWidth(3f),
    ).withFilter(Expression.eq(Expression.get("id"), Expression.literal(""))))
    // A generous but visually imperceptible layer makes small stop markers comfortable to tap.
    style.addLayer(CircleLayer(STOPS_HIT_LAYER, STOPS_SOURCE).withProperties(circleRadius(18f), circleColor("#FFFFFF"), circleOpacity(0.01f)))
    style.addSource(GeoJsonSource(USER_LOCATION_SOURCE, FeatureCollection.fromFeatures(emptyList())))
    style.addLayer(CircleLayer(USER_LOCATION_LAYER, USER_LOCATION_SOURCE).withProperties(circleRadius(8f), circleColor("#${Integer.toHexString(primary).takeLast(6)}"), circleStrokeColor("#FFFFFF"), circleStrokeWidth(2.5f)))

    // Vehicles: a route-coloured disc with the route number, plus a heading arrow.
    style.addSource(GeoJsonSource(VEHICLES_SOURCE, FeatureCollection.fromFeatures(emptyList())))
    style.addImage(VEHICLE_ARROW_IMAGE, headingArrowBitmap(density), true)
    style.addLayer(SymbolLayer(VEHICLE_ARROW_LAYER, VEHICLES_SOURCE).withProperties(
        iconImage(VEHICLE_ARROW_IMAGE),
        iconColor(Expression.get("color")),
        iconRotate(Expression.get("bearing")),
        iconRotationAlignment(ICON_ROTATION_ALIGNMENT_MAP),
        iconOpacity(Expression.get("opacity")),
        iconAllowOverlap(true), iconIgnorePlacement(true),
    ).withFilter(Expression.eq(Expression.get("hasBearing"), Expression.literal(true))))
    style.addLayer(CircleLayer(VEHICLE_HALO_LAYER, VEHICLES_SOURCE).withProperties(
        circleRadius(Expression.sum(Expression.get("radius"), Expression.literal(6f))),
        circleColor(Expression.get("color")),
        circleOpacity(0.3f),
    ).withFilter(Expression.eq(Expression.get("selected"), Expression.literal(true))))
    style.addLayer(CircleLayer(VEHICLE_BODY_LAYER, VEHICLES_SOURCE).withProperties(
        circleRadius(Expression.get("radius")),
        circleColor(Expression.get("color")),
        circleStrokeColor(paper),
        circleStrokeWidth(2f),
        circleOpacity(Expression.get("opacity")),
        circleStrokeOpacity(Expression.get("opacity")),
    ))
    style.addLayer(CircleLayer(VEHICLE_AGING_LAYER, VEHICLES_SOURCE).withProperties(
        circleRadius(3.5f),
        circleColor("#f5b52e"),
        circleStrokeColor(paper),
        circleStrokeWidth(1.5f),
        circleTranslate(arrayOf(9f, -9f)),
    ).withFilter(Expression.eq(Expression.get("freshness"), Expression.literal("aging"))))
    style.addLayer(SymbolLayer(VEHICLE_LABEL_LAYER, VEHICLES_SOURCE).withProperties(
        textField(Expression.get("label")),
        textFont(arrayOf("Noto Sans Bold")),
        textSize(Expression.get("textSize")),
        textColor(Expression.get("textColor")),
        textOpacity(Expression.get("opacity")),
        // Stale buses parked at a depot pile up; let labels collide so only the most relevant one shows.
        symbolSortKey(Expression.get("sortKey")),
        textAllowOverlap(false), textIgnorePlacement(false),
    ))
}

private fun render(
    style: Style,
    state: TransitUiState,
    dark: Boolean,
    bearingTracker: VehicleBearingTracker,
    renderState: MapRenderState,
    map: MapLibreMap?,
    userLocation: Location?,
) {
    updateUserLocation(style, userLocation)
    (style.getLayer(STOPS_SELECTED_LAYER) as? CircleLayer)?.setFilter(
        Expression.eq(Expression.get("id"), Expression.literal(state.selectedStop?.id?.toString() ?: "")),
    )
    renderState.setSelectedVehicle(style, state.selectedVehicle?.id)
    if (!renderState.shouldRender(style, state.snapshot, state.selectedRoutes, state.direction, dark)) return
    val selected = state.selectedRoutes
    val routeIds = if (selected.isEmpty()) state.snapshot.routes.map { it.id }.toSet() else selected
    val tripsByRoute = state.snapshot.trips.filter { it.routeId in routeIds && (state.direction == null || it.direction == state.direction) }.groupBy { it.routeId }
    val shapeById = state.snapshot.shapePoints.groupBy { it.shapeId }.mapValues { (_, points) -> points.sortedBy { it.sequence } }
    val routeById = state.snapshot.routes.associateBy { it.id }
    val routes = tripsByRoute.mapNotNull { (routeId, routeTrips) ->
        val features = routeTrips.distinctBy { it.direction }.mapNotNull { trip ->
            shapeById[trip.shapeId]?.takeIf { it.size > 1 }?.let { points ->
                Feature.fromGeometry(LineString.fromLngLats(points.map { Point.fromLngLat(it.longitude, it.latitude) }))
            }
        }
        routeId.takeIf { features.isNotEmpty() }?.let { it to features }
    }
    renderState.replaceRouteLayers(style, routes, routeById, dark, focused = selected.isNotEmpty())
    map?.let { updateStopFeatures(style, it, state) }
    val tripById = state.snapshot.trips.associateBy { it.id }
    val vehicleTargets = state.snapshot.vehicles.filter { it.routeId in routeIds && it.latitude != null && it.longitude != null }.map { vehicle ->
        val routeBearing = vehicle.tripId?.let { tripById[it] }?.let { trip -> shapeById[trip.shapeId]?.let { shape -> bearingFromShape(vehicle.latitude!!, vehicle.longitude!!, shape) } }
        val trackedBearing = if (routeBearing == null) bearingTracker.bearing(vehicle) else null
        val bearing = routeBearing ?: trackedBearing ?: 0.0
        val routeBearingKnown = routeBearing != null || trackedBearing != null
        val freshness = vehicleFreshness(vehicle.timestamp)
        val route = routeById[vehicle.routeId]
        val label = route?.shortName?.takeIf { it.isNotBlank() } ?: vehicle.routeId.toString()
        val color = if (freshness == "stale") (if (dark) "#6b7280" else "#9ca3af") else visibleRouteColor(route?.color, dark)
        VehicleMarkerTarget(
            id = vehicle.id,
            latitude = vehicle.latitude!!,
            longitude = vehicle.longitude!!,
            bearing = bearing,
            hasBearing = routeBearingKnown,
            label = label,
            color = color,
            textColor = readableTextOn(color),
            freshness = freshness,
        )
    }
    renderState.updateVehicleMotion(style, vehicleTargets)
}

private fun updateUserLocation(style: Style, location: Location?) {
    val features = location?.let {
        listOf(Feature.fromGeometry(Point.fromLngLat(it.longitude, it.latitude)))
    }.orEmpty()
    style.getSourceAs<GeoJsonSource>(USER_LOCATION_SOURCE)?.setGeoJson(FeatureCollection.fromFeatures(features))
}

private fun updateStopFeatures(style: Style, map: MapLibreMap, state: TransitUiState) {
    val tripRouteById = state.snapshot.trips.associate { it.id to it.routeId }
    val stopRouteIds = state.snapshot.stopTimes.groupBy { it.stopId }
        .mapValues { (_, times) -> times.mapNotNull { tripRouteById[it.tripId] }.toSet() }
    val selected = state.selectedRoutes
    val visibleStops = state.snapshot.stops.filter { stop ->
        selected.isEmpty() || stopRouteIds[stop.id]?.any(selected::contains) == true
    }
    val stopFeatures = spreadOverlappingStops(visibleStops, map).map { (stop, point) ->
        Feature.fromGeometry(Point.fromLngLat(point.longitude, point.latitude)).also { feature ->
            feature.addStringProperty("kind", "stop")
            feature.addStringProperty("id", stop.id.toString())
        }
    }
    style.getSourceAs<GeoJsonSource>(STOPS_SOURCE)?.setGeoJson(FeatureCollection.fromFeatures(stopFeatures))
}

private fun spreadOverlappingStops(stops: List<Stop>, map: MapLibreMap): List<Pair<Stop, LatLng>> {
    if (stops.size < 2 || map.cameraPosition.zoom < STOP_SPREAD_MIN_ZOOM) {
        return stops.map { it to LatLng(it.latitude, it.longitude) }
    }
    val screenPoints = stops.map { map.projection.toScreenLocation(LatLng(it.latitude, it.longitude)) }
    val groups = IntArray(stops.size) { it }
    fun root(index: Int): Int {
        var current = index
        while (groups[current] != current) {
            groups[current] = groups[groups[current]]
            current = groups[current]
        }
        return current
    }
    fun join(first: Int, second: Int) {
        val firstRoot = root(first)
        val secondRoot = root(second)
        if (firstRoot != secondRoot) groups[secondRoot] = firstRoot
    }
    for (first in 0 until stops.lastIndex) {
        for (second in first + 1 until stops.size) {
            val dx = screenPoints[first].x - screenPoints[second].x
            val dy = screenPoints[first].y - screenPoints[second].y
            if (dx * dx + dy * dy < STOP_OVERLAP_DISTANCE_PX * STOP_OVERLAP_DISTANCE_PX) join(first, second)
        }
    }
    val clusters = stops.indices.groupBy(::root)
    return stops.indices.map { index ->
        val cluster = clusters.getValue(root(index)).sortedBy { stops[it].id }
        val rank = cluster.indexOf(index)
        val point = screenPoints[index]
        val adjusted = if (cluster.size == 1) point else {
            val angle = (Math.PI * 2 * rank / cluster.size) - Math.PI / 2
            PointF(
                point.x + (kotlin.math.cos(angle) * STOP_SPREAD_RADIUS_PX).toFloat(),
                point.y + (kotlin.math.sin(angle) * STOP_SPREAD_RADIUS_PX).toFloat(),
            )
        }
        stops[index] to map.projection.fromScreenLocation(adjusted)
    }
}

/** Exact counterpart of the web app's normalizeHexColor() and ensureVisibleColor(). */
internal fun visibleRouteColor(raw: String?, dark: Boolean): String {
    val fallback = if (dark) "#a0a0b0" else "#0f172a"
    val normalized = normalizeRouteHex(raw?.takeIf { it.isNotBlank() } ?: fallback) ?: return fallback
    val parsed = AndroidColor.parseColor(normalized)
    val (hue, initialSaturation, initialLightness) = rgbToHsl(parsed)
    var saturation = initialSaturation
    var lightness = initialLightness
    if (dark && saturation < 0.15f && lightness < 0.42f) {
        // Colourless (black/dark grey) routes: invert to near-white on the dark map
        // instead of lifting them into a muddy grey.
        return "#eceef2"
    } else if (dark && lightness < 0.42f) {
        lightness = maxOf(lightness, 0.45f + lightness * 0.3f)
    } else if (!dark && lightness > 0.85f) {
        saturation = minOf(saturation * 1.2f, 1f)
        lightness = minOf(lightness, 0.7f)
    } else return normalized
    return hslToHex(hue, saturation, lightness)
}

/** Black or white text for a background colour (WCAG relative luminance), as on the web. */
internal fun readableTextOn(hex: String): String {
    val color = runCatching { AndroidColor.parseColor(hex) }.getOrNull() ?: return "#ffffff"
    fun channel(value: Int): Double {
        val v = value / 255.0
        return if (v <= 0.03928) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
    }
    val luminance = 0.2126 * channel(AndroidColor.red(color)) + 0.7152 * channel(AndroidColor.green(color)) + 0.0722 * channel(AndroidColor.blue(color))
    return if (luminance > 0.45) "#0b0d12" else "#ffffff"
}

private fun normalizeRouteHex(value: String): String? {
    val raw = value.trim().removePrefix("#")
    return when {
        raw.matches(Regex("[0-9a-fA-F]{3}")) -> "#" + raw.lowercase().map { "$it$it" }.joinToString("")
        raw.matches(Regex("[0-9a-fA-F]{6}")) -> "#$raw".lowercase()
        else -> null
    }
}

private fun rgbToHsl(color: Int): Triple<Float, Float, Float> {
    val r = AndroidColor.red(color) / 255f
    val g = AndroidColor.green(color) / 255f
    val b = AndroidColor.blue(color) / 255f
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val lightness = (max + min) / 2f
    if (max == min) return Triple(0f, 0f, lightness)
    val delta = max - min
    val saturation = if (lightness > .5f) delta / (2f - max - min) else delta / (max + min)
    val hue = when (max) {
        r -> ((g - b) / delta + if (g < b) 6f else 0f) / 6f
        g -> ((b - r) / delta + 2f) / 6f
        else -> ((r - g) / delta + 4f) / 6f
    }
    return Triple(hue * 360f, saturation, lightness)
}

private fun hslToHex(hue: Float, saturation: Float, lightness: Float): String {
    if (saturation == 0f) {
        val value = (lightness * 255).toInt().coerceIn(0, 255)
        return "#%02x%02x%02x".format(value, value, value)
    }
    val h = hue / 360f
    val q = if (lightness < .5f) lightness * (1 + saturation) else lightness + saturation - lightness * saturation
    val p = 2 * lightness - q
    fun channel(t: Float): Int {
        var value = t
        if (value < 0) value += 1f
        if (value > 1) value -= 1f
        val rgb = when {
            value < 1f / 6f -> p + (q - p) * 6f * value
            value < .5f -> q
            value < 2f / 3f -> p + (q - p) * (2f / 3f - value) * 6f
            else -> p
        }
        return (rgb * 255).toInt().coerceIn(0, 255)
    }
    return "#%02x%02x%02x".format(channel(h + 1f / 3f), channel(h), channel(h - 1f / 3f))
}

private data class VehiclePosition(val latitude: Double, val longitude: Double, val bearing: Double?)
private data class VehicleMarkerTarget(
    val id: Long,
    val latitude: Double,
    val longitude: Double,
    val bearing: Double,
    val hasBearing: Boolean,
    val label: String,
    val color: String,
    val textColor: String,
    val freshness: String,
)
private data class MovingVehicle(val target: VehicleMarkerTarget, val startLatitude: Double, val startLongitude: Double)

private class VehicleBearingTracker {
    private val positions = mutableMapOf<Long, VehiclePosition>()
    fun bearing(vehicle: Vehicle): Double? {
        val latitude = vehicle.latitude ?: return null
        val longitude = vehicle.longitude ?: return null
        val previous = positions[vehicle.id]
        val nextBearing = if (previous != null && (previous.latitude != latitude || previous.longitude != longitude)) {
            bearing(previous.latitude, previous.longitude, latitude, longitude)
        } else previous?.bearing
        positions[vehicle.id] = VehiclePosition(latitude, longitude, nextBearing)
        return nextBearing
    }
}

private class MapRenderState {
    private val routeLayerIds = mutableListOf<String>()
    private val routeSourceIds = mutableListOf<String>()
    private var lastStyle: Style? = null
    private var lastSnapshot: TransitSnapshot? = null
    private var lastSelectedRoutes: Set<Long>? = null
    private var lastDirection: Int? = null
    private var lastDark: Boolean? = null
    private var selectedVehicleId: Long? = null
    private var vehicleAnimator: ValueAnimator? = null
    private var vehicleProgress = 1f
    private var movingVehicles = emptyList<MovingVehicle>()

    fun shouldRender(style: Style, snapshot: TransitSnapshot, selectedRoutes: Set<Long>, direction: Int?, dark: Boolean): Boolean {
        val unchanged = lastStyle === style && lastSnapshot === snapshot && lastSelectedRoutes == selectedRoutes && lastDirection == direction && lastDark == dark
        if (unchanged) return false
        lastStyle = style
        lastSnapshot = snapshot
        lastSelectedRoutes = selectedRoutes.toSet()
        lastDirection = direction
        lastDark = dark
        return true
    }

    fun setSelectedVehicle(style: Style, id: Long?) {
        if (id == selectedVehicleId) return
        selectedVehicleId = id
        if (movingVehicles.isNotEmpty()) applyVehiclePositions(style)
    }

    fun replaceRouteLayers(style: Style, routes: List<Pair<Long, List<Feature>>>, routeById: Map<Long, Route>, dark: Boolean, focused: Boolean) {
        routeLayerIds.forEach { layerId -> style.getLayer(layerId)?.let { style.removeLayer(layerId) } }
        routeSourceIds.forEach { sourceId -> style.getSourceAs<GeoJsonSource>(sourceId)?.let { style.removeSource(sourceId) } }
        routeLayerIds.clear()
        routeSourceIds.clear()
        // Selected routes are drawn bold; the all-routes overview stays light.
        val lineBase = if (focused) 5f else 2.75f
        val casingBase = if (focused) 8.5f else 5f
        fun widthByZoom(base: Float) = Expression.interpolate(Expression.linear(), Expression.zoom(),
            Expression.stop(11, base * 0.75f), Expression.stop(16, base * 1.4f))
        val casingColor = if (dark) "#111215" else "#ffffff"
        routes.forEach { (routeId, features) ->
            val sourceId = "transit-route-source-$routeId"
            val casingId = "transit-route-casing-$routeId"
            val layerId = "transit-route-layer-$routeId"
            val color = visibleRouteColor(routeById[routeId]?.color, dark)
            style.addSource(GeoJsonSource(sourceId, FeatureCollection.fromFeatures(features)))
            style.addLayerBelow(LineLayer(casingId, sourceId).withProperties(
                lineColor(casingColor),
                lineWidth(widthByZoom(casingBase)), lineOpacity(if (focused) 0.95f else 0.75f),
                lineCap(LINE_CAP_ROUND), lineJoin(LINE_JOIN_ROUND),
            ), STOPS_LAYER)
            style.addLayerBelow(LineLayer(layerId, sourceId).withProperties(
                lineColor(color),
                lineWidth(widthByZoom(lineBase)), lineOpacity(if (focused) 1f else 0.8f),
                lineCap(LINE_CAP_ROUND), lineJoin(LINE_JOIN_ROUND),
            ), STOPS_LAYER)
            routeSourceIds += sourceId
            routeLayerIds += casingId
            routeLayerIds += layerId
        }
    }

    fun updateVehicleMotion(style: Style, targets: List<VehicleMarkerTarget>) {
        val currentPositions = movingVehicles.associate { moving ->
            val fraction = vehicleProgress
            moving.target.id to Pair(
                moving.startLatitude + (moving.target.latitude - moving.startLatitude) * fraction,
                moving.startLongitude + (moving.target.longitude - moving.startLongitude) * fraction,
            )
        }
        vehicleAnimator?.cancel()
        vehicleProgress = 0f
        movingVehicles = targets.map { target ->
            val current = currentPositions[target.id]
            MovingVehicle(target, current?.first ?: target.latitude, current?.second ?: target.longitude)
        }
        applyVehiclePositions(style)
        if (movingVehicles.any { it.startLatitude != it.target.latitude || it.startLongitude != it.target.longitude }) {
            vehicleAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = VEHICLE_MOTION_DURATION_MS
                addUpdateListener { animation ->
                    vehicleProgress = animation.animatedValue as Float
                    applyVehiclePositions(style)
                }
                start()
            }
        }
    }

    fun stopVehicleMotion() {
        vehicleAnimator?.cancel()
        vehicleAnimator = null
    }

    private fun applyVehiclePositions(style: Style) {
        val features = movingVehicles.map { moving ->
            val target = moving.target
            val latitude = moving.startLatitude + (target.latitude - moving.startLatitude) * vehicleProgress
            val longitude = moving.startLongitude + (target.longitude - moving.startLongitude) * vehicleProgress
            val selected = target.id == selectedVehicleId
            val baseRadius = when { target.label.length <= 2 -> 12f; target.label.length == 3 -> 14f; else -> 16f }
            Feature.fromGeometry(Point.fromLngLat(longitude, latitude)).also { feature ->
                feature.addStringProperty("kind", "vehicle")
                feature.addStringProperty("id", target.id.toString())
                feature.addNumberProperty("bearing", target.bearing)
                feature.addBooleanProperty("hasBearing", target.hasBearing)
                feature.addStringProperty("label", target.label)
                feature.addStringProperty("color", target.color)
                feature.addStringProperty("textColor", target.textColor)
                feature.addStringProperty("freshness", target.freshness)
                feature.addBooleanProperty("selected", selected)
                feature.addNumberProperty("sortKey", if (selected) 0 else when (target.freshness) { "live" -> 1; "aging" -> 2; else -> 3 })
                feature.addNumberProperty("radius", if (selected) baseRadius * 1.2f else baseRadius)
                feature.addNumberProperty("textSize", (if (target.label.length >= 4) 10f else 11f) + if (selected) 1f else 0f)
                feature.addNumberProperty("opacity", when (target.freshness) { "aging" -> 0.78f; "stale" -> 0.55f; else -> 1f })
            }
        }
        // Draw the selected vehicle last so it sits on top of its neighbours.
        val ordered = features.sortedBy { it.getBooleanProperty("selected") == true }
        style.getSourceAs<GeoJsonSource>(VEHICLES_SOURCE)?.setGeoJson(FeatureCollection.fromFeatures(ordered))
    }
}

private fun bearingFromShape(latitude: Double, longitude: Double, points: List<ShapePoint>): Double? {
    if (points.size < 2) return null
    val latitudeRadians = Math.toRadians(latitude)
    val cosLatitude = kotlin.math.cos(latitudeRadians)
    val pointX = Math.toRadians(longitude) * cosLatitude
    val pointY = latitudeRadians
    var bestDistance = Double.POSITIVE_INFINITY
    var start: ShapePoint? = null
    var end: ShapePoint? = null
    points.zipWithNext().forEach { (first, second) ->
        val startX = Math.toRadians(first.longitude) * cosLatitude
        val startY = Math.toRadians(first.latitude)
        val endX = Math.toRadians(second.longitude) * cosLatitude
        val endY = Math.toRadians(second.latitude)
        val dx = endX - startX
        val dy = endY - startY
        val fraction = if (dx == 0.0 && dy == 0.0) 0.0 else (((pointX - startX) * dx + (pointY - startY) * dy) / (dx * dx + dy * dy)).coerceIn(0.0, 1.0)
        val distance = (pointX - (startX + fraction * dx)) * (pointX - (startX + fraction * dx)) + (pointY - (startY + fraction * dy)) * (pointY - (startY + fraction * dy))
        if (distance < bestDistance) { bestDistance = distance; start = first; end = second }
    }
    return if (start != null && end != null) bearing(start!!.latitude, start!!.longitude, end!!.latitude, end!!.longitude) else null
}

private fun bearing(fromLatitude: Double, fromLongitude: Double, toLatitude: Double, toLongitude: Double): Double {
    val firstLatitude = Math.toRadians(fromLatitude)
    val secondLatitude = Math.toRadians(toLatitude)
    val deltaLongitude = Math.toRadians(toLongitude - fromLongitude)
    val y = kotlin.math.sin(deltaLongitude) * kotlin.math.cos(secondLatitude)
    val x = kotlin.math.cos(firstLatitude) * kotlin.math.sin(secondLatitude) - kotlin.math.sin(firstLatitude) * kotlin.math.cos(secondLatitude) * kotlin.math.cos(deltaLongitude)
    return (Math.toDegrees(kotlin.math.atan2(y, x)) + 360.0) % 360.0
}

private fun vehicleFreshness(timestamp: String): String {
    val minutes = runCatching { java.time.Duration.between(java.time.Instant.parse(timestamp), java.time.Instant.now()).toMinutes() }.getOrDefault(Long.MAX_VALUE)
    return when { minutes <= 2 -> "live"; minutes <= 15 -> "aging"; else -> "stale" }
}

/**
 * Heading arrow for an SDF icon (tinted per vehicle). The arrow sits above the centre so,
 * once rotated by the bearing, it peeks out from behind the route disc.
 */
private fun headingArrowBitmap(density: Float): Bitmap {
    val size = (48 * density).toInt()
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    bitmap.density = (density * 160).toInt()
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.BLACK; style = Paint.Style.FILL }
    val c = size / 2f
    val d = density
    val arrow = Path().apply {
        moveTo(c, c - 21f * d)
        lineTo(c + 7f * d, c - 10f * d)
        lineTo(c - 7f * d, c - 10f * d)
        close()
    }
    canvas.drawPath(arrow, paint)
    return bitmap
}

private const val MAP_LIGHT = "https://tiles.openfreemap.org/styles/positron"
private const val MAP_DARK = "https://tiles.openfreemap.org/styles/dark"
private const val STOPS_SOURCE = "transit-stops-source"
private const val STOPS_LAYER = "transit-stops-layer"
private const val STOPS_HIT_LAYER = "transit-stops-hit-layer"
private const val STOPS_SELECTED_LAYER = "transit-stops-selected-layer"
private const val USER_LOCATION_SOURCE = "transit-user-location-source"
private const val USER_LOCATION_LAYER = "transit-user-location-layer"
private const val STOP_OVERLAP_DISTANCE_PX = 14f
private const val STOP_SPREAD_RADIUS_PX = 9f
private const val STOP_SPREAD_MIN_ZOOM = 14.0

private const val VEHICLES_SOURCE = "transit-vehicles-source"
private const val VEHICLE_ARROW_IMAGE = "transit-vehicle-arrow"
private const val VEHICLE_ARROW_LAYER = "transit-vehicles-arrows"
private const val VEHICLE_HALO_LAYER = "transit-vehicles-halo"
private const val VEHICLE_BODY_LAYER = "transit-vehicles-body"
private const val VEHICLE_AGING_LAYER = "transit-vehicles-aging"
private const val VEHICLE_LABEL_LAYER = "transit-vehicles-label"
private val VEHICLE_HIT_LAYERS = arrayOf(VEHICLE_BODY_LAYER, VEHICLE_ARROW_LAYER)
