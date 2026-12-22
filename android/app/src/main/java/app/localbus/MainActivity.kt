package uk.hrebeni.transit

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.graphics.Color as AndroidColor
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.FloatExponentialDecaySpec
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.outlined.DirectionsBus
import androidx.compose.material.icons.outlined.DirectionsBike
import androidx.compose.material.icons.outlined.Accessible
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.os.CancellationSignal
import java.time.Instant
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Tram
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp

private const val DEBUG_MODE = false

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { TransportTheme { TransportApp() } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TransportApp(viewModel: TransitViewModel = viewModel()) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state by viewModel.state.collectAsState()
    var panel by remember { mutableStateOf<Panel?>(null) }
    var displayedVehicle by remember { mutableStateOf<Vehicle?>(null) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    val sheetScope = rememberCoroutineScope()
    var userLocation by remember { mutableStateOf<Location?>(null) }
    var locationMessage by remember { mutableStateOf<String?>(null) }
    var showLocationRationale by remember { mutableStateOf(false) }
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { permissions ->
        if (permissions.values.any { it }) {
            loadCurrentLocation(context, onLocation = { userLocation = it }, onError = { locationMessage = it })
        } else {
            locationMessage = "Location access is off. You can enable it in Android settings."
        }
    }
    val requestLocation = {
        locationMessage = null
        if (hasLocationPermission(context)) {
            loadCurrentLocation(context, onLocation = { userLocation = it }, onError = { locationMessage = it })
        } else if (context is ComponentActivity && ActivityCompat.shouldShowRequestPermissionRationale(context, Manifest.permission.ACCESS_COARSE_LOCATION)) {
            showLocationRationale = true
        } else {
            locationPermissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
        }
    }
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.onAppForeground()
                Lifecycle.Event.ON_STOP -> viewModel.onAppBackground()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(state.selectedVehicle) {
        state.selectedVehicle?.let { displayedVehicle = it }
    }

    Box(Modifier.fillMaxSize()) {
        TransitMap(state, viewModel::selectStop, viewModel::selectVehicle, userLocation = userLocation)
        if (state.favorites.isNotEmpty()) {
            FavoritesStrip(
                state = state,
                onAll = viewModel::applyFavoriteRoutes,
                onRoute = viewModel::toggleFavoriteRouteVisibility,
                modifier = Modifier.align(Alignment.TopStart).statusBarsPadding().padding(top = 8.dp),
            )
        }
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (DEBUG_MODE) {
                UpdateControl(state = state, onRefresh = viewModel::refreshVehicles, modifier = Modifier.align(Alignment.End))
            }
            (state.error ?: locationMessage)?.let { error ->
                ErrorNotice(error = error, modifier = Modifier.align(Alignment.End))
            }
            AnimatedVisibility(
                visible = state.selectedVehicle != null,
                enter = fadeIn(tween(160)) + slideInVertically(tween(160)) { it / 10 },
                exit = fadeOut(tween(130)) + slideOutVertically(tween(130)) { it / 10 },
            ) {
                displayedVehicle?.let { vehicle ->
                    VehicleCard(vehicle, state, onClose = { viewModel.selectVehicle(null) })
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MapDock(
                    state = state,
                    onRoutes = { panel = Panel.ROUTES },
                    onRefresh = { viewModel.refreshVehicles() },
                    onReset = { panel = null; viewModel.resetMap() },
                    modifier = Modifier.weight(1f),
                )
                LocationAction(onClick = requestLocation)
            }
        }
    }
    when {
        state.selectedStop != null -> ModalBottomSheet(onDismissRequest = { viewModel.selectStop(null) }, sheetState = sheetState) { StopSheet(state, viewModel) }
        panel != null -> ModalBottomSheet(
            onDismissRequest = { panel = null },
            sheetState = sheetState,
            modifier = Modifier.imePadding(),
        ) {
            when (panel) {
                Panel.ROUTES -> RoutesSheet(
                    state = state,
                    viewModel = viewModel,
                    onSearchFocus = { sheetScope.launch { sheetState.expand() } },
                )
                null -> Unit
            }
        }
    }
    if (showLocationRationale) {
        AlertDialog(
            onDismissRequest = { showLocationRationale = false },
            title = { Text("Show your location?") },
            text = { Text("We use your location only while this map is open to centre it on you. It is not stored or shared.") },
            confirmButton = {
                TextButton(onClick = {
                    showLocationRationale = false
                    locationPermissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
                }) { Text("Continue") }
            },
            dismissButton = { TextButton(onClick = { showLocationRationale = false }) { Text("Not now") } },
        )
    }
}

@Composable
private fun UpdateControl(state: TransitUiState, onRefresh: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.96f),
        tonalElevation = 3.dp,
    ) {
        Row(Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                lastUpdatedText(state),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            FilledIconButton(onClick = onRefresh, enabled = !state.refreshing, modifier = Modifier.padding(start = 6.dp).size(40.dp)) {
                if (state.refreshing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else Icon(Icons.Filled.Refresh, contentDescription = "Refresh vehicles")
            }
        }
    }
}

@Composable
private fun LocationAction(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        modifier = modifier.size(60.dp),
        shape = CircleShape,
        color = mapButtonColor(),
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = 6.dp,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.MyLocation, contentDescription = "Show my location", Modifier.size(22.dp))
        }
    }
}

private fun hasLocationPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

private fun loadCurrentLocation(
    context: Context,
    onLocation: (Location) -> Unit,
    onError: (String) -> Unit,
) {
    val manager = context.getSystemService(LocationManager::class.java)
    val provider = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
        .firstOrNull { manager.isProviderEnabled(it) }
    if (provider == null) {
        onError("Turn on Location to centre the map on you.")
        return
    }
    LocationManagerCompat.getCurrentLocation(
        manager,
        provider,
        CancellationSignal(),
        ContextCompat.getMainExecutor(context),
    ) { location ->
        if (location == null) onError("Current location is unavailable. Try again in a moment.") else onLocation(location)
    }
}

@Composable
private fun ErrorNotice(error: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.96f),
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        tonalElevation = 3.dp,
    ) {
        Text(
            text = error,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
            style = MaterialTheme.typography.labelMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private enum class Panel { ROUTES }

private val FavoriteAmber = Color(0xFFF5B52E)

/** Floating map buttons: plain white in light theme (like Google Maps), tonal surface in dark. */
@Composable
private fun mapButtonColor(): Color =
    if (isSystemInDarkTheme()) MaterialTheme.colorScheme.surfaceContainerHigh else Color.White

@Composable
private fun FavoritesStrip(
    state: TransitUiState,
    onAll: () -> Unit,
    onRoute: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = isSystemInDarkTheme()
    val allActive = state.selectedRoutes.isNotEmpty() && state.favorites.all(state.selectedRoutes::contains)
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.width(10.dp))
        Surface(
            onClick = onAll,
            shape = CircleShape,
            color = if (allActive) MaterialTheme.colorScheme.secondaryContainer else mapButtonColor(),
            shadowElevation = 4.dp,
            modifier = Modifier.size(40.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Star, contentDescription = "Show all favourites", Modifier.size(19.dp), tint = FavoriteAmber)
            }
        }
        state.favorites.forEach { id ->
            val route = state.snapshot.routes.firstOrNull { it.id == id }
            val label = route?.shortName ?: id.toString()
            val color = routeUiColor(route?.color, dark)
            val active = id in state.selectedRoutes
            Surface(
                onClick = { onRoute(id) },
                shape = CircleShape,
                color = if (active) color else mapButtonColor(),
                contentColor = if (active) onRouteColor(color) else MaterialTheme.colorScheme.onSurface,
                shadowElevation = 4.dp,
                modifier = Modifier.height(40.dp),
            ) {
                Row(
                    Modifier.padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (!active) Box(Modifier.size(8.dp).background(color, CircleShape))
                    Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                }
            }
        }
        Spacer(Modifier.width(10.dp))
    }
}

@Composable
private fun MapDock(
    state: TransitUiState,
    onRoutes: () -> Unit,
    onRefresh: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val offline = state.error != null && state.snapshot.vehicles.isEmpty()
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(
            onClick = onRoutes,
            shape = RoundedCornerShape(30.dp),
            color = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            shadowElevation = 6.dp,
            modifier = Modifier.height(60.dp),
        ) {
            Row(
                Modifier.padding(horizontal = 22.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icons.Outlined.Route, contentDescription = null, Modifier.size(20.dp))
                Text("Routes", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            }
        }
        if (state.selectedRoutes.isNotEmpty() || state.direction != null) {
            Surface(
                onClick = onReset,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
                shadowElevation = 6.dp,
                modifier = Modifier.size(52.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.RestartAlt, contentDescription = "Show all routes", Modifier.size(22.dp))
                }
            }
        }
        Spacer(Modifier.weight(1f))
        // Only surface connection state when something is wrong; time and counts are noise.
        if (offline) {
            Surface(
                onClick = onRefresh,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shadowElevation = 6.dp,
                modifier = Modifier.height(40.dp),
            ) {
                Row(
                    Modifier.padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (state.refreshing) CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 1.5.dp) else LiveDot(error = true)
                    if (offline) Text("Offline", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

private val LiveGreen = Color(0xFF22B573)

@Composable
private fun LiveDot(error: Boolean = false, modifier: Modifier = Modifier) {
    val color = if (error) MaterialTheme.colorScheme.error else LiveGreen
    val pulse = rememberInfiniteTransition(label = "live-pulse")
    val progress by pulse.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2000, easing = LinearEasing), RepeatMode.Restart),
        label = "live-pulse-progress",
    )
    Box(
        modifier
            .size(8.dp)
            .drawBehind {
                if (!error) {
                    val t = (progress / 0.8f).coerceAtMost(1f)
                    drawCircle(color.copy(alpha = 0.55f * (1f - t)), radius = size.minDimension / 2f * (1f + 1.6f * t))
                }
                drawCircle(color)
            },
    )
}

/** Route number tile, coloured like the route with readable text. */
@Composable
private fun RouteBadge(
    label: String,
    color: Color,
    size: Dp,
    modifier: Modifier = Modifier,
    style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.labelLarge,
) {
    Box(
        modifier
            .height(size)
            .widthIn(min = size)
            .background(color, RoundedCornerShape(size * 0.3f))
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = onRouteColor(color), style = style, fontWeight = FontWeight.ExtraBold, maxLines = 1)
    }
}

@Composable
private fun RoutesSheet(
    state: TransitUiState,
    viewModel: TransitViewModel,
    onSearchFocus: () -> Unit,
) {
    val dark = isSystemInDarkTheme()
    val uriHandler = LocalUriHandler.current
    var query by remember { mutableStateOf("") }
    var favoritesOnly by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }
    if (showAbout) {
        AlertDialog(
            onDismissRequest = { showAbout = false },
            confirmButton = { TextButton(onClick = { showAbout = false }) { Text("Close") } },
            title = { Text("About") },
            text = {
                Column {
                    Text(
                        "Iași Transport is an unofficial, independent app. It is not affiliated with, endorsed by " +
                            "or representing CTP Iași, Primăria Municipiului Iași or any government entity.\n\n" +
                            "Routes, schedules and vehicle positions come from public open data and may be inaccurate. " +
                            "For official information, use the sources below.",
                    )
                    Spacer(Modifier.height(12.dp))
                    listOf(
                        "CTP Iași — sctpiasi.ro" to "https://www.sctpiasi.ro",
                        "Open data — tranzy.ai" to "https://tranzy.ai",
                        "Privacy policy" to "https://hrebeni.uk/transport-privacy.html",
                    ).forEach { (label, url) ->
                        Text(
                            label,
                            color = MaterialTheme.colorScheme.primary,
                            textDecoration = TextDecoration.Underline,
                            modifier = Modifier.clickable { uriHandler.openUri(url) }.padding(vertical = 6.dp),
                        )
                    }
                }
            },
        )
    }
    // Routes selected when the sheet opened are pinned to the top. The set is frozen for the
    // sheet's lifetime so rows never jump under the finger while toggling.
    val pinned = remember { state.selectedRoutes }
    val matching = state.snapshot.routes.filter { route ->
        (!favoritesOnly || route.id in state.favorites) && (query.isBlank() || route.shortName.contains(query, true) || route.longName.contains(query, true))
    }
    val pinnedRoutes = if (query.isBlank()) matching.filter { it.id in pinned } else emptyList()
    val otherRoutes = matching.filter { it !in pinnedRoutes }
    val visibleRoutes = pinnedRoutes + otherRoutes
    Column(Modifier.fillMaxWidth().fillMaxHeight(0.92f).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
        Row(Modifier.defaultMinSize(minHeight = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Routes", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                // Google Play Misleading Claims policy: non-official status must be easy to see.
                Text(
                    "Unofficial · not affiliated with CTP Iași",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            TextButton(onClick = { showAbout = true }) {
                Text("About")
            }
            if (state.selectedRoutes.isNotEmpty()) {
                TextButton(onClick = viewModel::clearRoutes) {
                    Icon(Icons.Outlined.RestartAlt, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Reset")
                }
            }
        }
        // Fixed-height tray: it must not appear/disappear and shove the list under the finger.
        Box(Modifier.fillMaxWidth().padding(top = 4.dp).height(34.dp), contentAlignment = Alignment.CenterStart) {
            if (state.selectedRoutes.isNotEmpty()) {
                val selectedList = state.snapshot.routes.filter { it.id in state.selectedRoutes }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    selectedList.forEach { route ->
                        SelectedRouteChip(route.shortName, routeUiColor(route.color, dark), onRemove = { viewModel.toggleRoute(route.id) })
                    }
                }
            }
        }
        TextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 14.dp)
                .onFocusChanged { if (it.isFocused) onSearchFocus() },
            placeholder = { Text("Search route or destination") },
            leadingIcon = { Icon(Icons.Outlined.Search, null) },
            singleLine = true,
            shape = MaterialTheme.shapes.large,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
            ),
        )
        SegmentedControl(
            labels = listOf("All routes", "Favourites"),
            selectedIndex = if (favoritesOnly) 1 else 0,
            onSelect = { favoritesOnly = it == 1 },
            modifier = Modifier.padding(top = 10.dp),
        )
        SegmentedControl(
            labels = listOf("Both ways", "Way", "Roundway"),
            selectedIndex = when (state.direction) { 0 -> 1; 1 -> 2; else -> 0 },
            onSelect = { viewModel.setDirection(when (it) { 1 -> 0; 2 -> 1; else -> null }) },
            modifier = Modifier.padding(top = 8.dp),
        )
        LazyColumn(Modifier.weight(1f).padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (pinnedRoutes.isNotEmpty()) {
                item(key = "h-selected") { ListSectionHeader("Selected") }
            }
            items(pinnedRoutes, key = { "p${it.id}" }) { route ->
                RouteItem(
                    route = route,
                    color = routeUiColor(route.color, dark),
                    selected = route.id in state.selectedRoutes,
                    favorite = route.id in state.favorites,
                    onToggle = { viewModel.toggleRoute(route.id) },
                    onFavorite = { viewModel.toggleFavorite(route.id) },
                )
            }
            if (pinnedRoutes.isNotEmpty() && otherRoutes.isNotEmpty()) {
                item(key = "h-all") { ListSectionHeader(if (favoritesOnly) "Favourites" else "All routes") }
            }
            items(otherRoutes, key = { it.id }) { route ->
                RouteItem(
                    route = route,
                    color = routeUiColor(route.color, dark),
                    selected = route.id in state.selectedRoutes,
                    favorite = route.id in state.favorites,
                    onToggle = { viewModel.toggleRoute(route.id) },
                    onFavorite = { viewModel.toggleFavorite(route.id) },
                )
            }
            if (visibleRoutes.isEmpty()) item {
                Text(
                    if (favoritesOnly && query.isBlank()) "Tap ☆ on a route to keep it here." else "Nothing matches your search.",
                    Modifier.fillMaxWidth().padding(vertical = 32.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun ListSectionHeader(text: String) {
    Text(
        text.uppercase(),
        Modifier.padding(start = 8.dp, top = 12.dp, bottom = 4.dp),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.8.sp,
    )
}

@Composable
private fun SelectedRouteChip(label: String, color: Color, onRemove: () -> Unit) {
    val content = onRouteColor(color)
    Surface(
        onClick = onRemove,
        shape = CircleShape,
        color = color,
        contentColor = content,
        modifier = Modifier.height(34.dp),
    ) {
        Row(
            Modifier.padding(start = 12.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            Icon(Icons.Filled.Close, contentDescription = "Remove route $label", Modifier.size(16.dp), tint = content.copy(alpha = 0.8f))
        }
    }
}

@Composable
private fun SegmentedControl(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
    ) {
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
            Row(Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                labels.forEachIndexed { index, label ->
                    val selected = index == selectedIndex
                    Surface(
                        onClick = { onSelect(index) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) MaterialTheme.colorScheme.surface else Color.Transparent,
                        contentColor = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        shadowElevation = if (selected) 1.dp else 0.dp,
                    ) {
                        Text(
                            label,
                            modifier = Modifier.padding(vertical = 9.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RouteItem(route: Route, color: Color, selected: Boolean, favorite: Boolean, onToggle: () -> Unit, onFavorite: () -> Unit) {
    Surface(
        onClick = onToggle,
        shape = RoundedCornerShape(16.dp),
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f) else Color.Transparent,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box {
                RouteBadge(route.shortName, color, 44.dp)
                if (selected) {
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .offset(x = 4.dp, y = 4.dp)
                            .size(18.dp)
                            .background(MaterialTheme.colorScheme.primary, CircleShape)
                            .border(2.dp, MaterialTheme.colorScheme.surfaceContainerLow, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Filled.Check, null, Modifier.size(11.dp), tint = MaterialTheme.colorScheme.onPrimary)
                    }
                }
            }
            Text(
                route.longName.ifBlank { route.description.ifBlank { "Route ${route.shortName}" } },
                Modifier.padding(start = 14.dp).weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            IconButton(onClick = onFavorite) {
                Icon(
                    if (favorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                    if (favorite) "Remove from favourites" else "Add to favourites",
                    tint = if (favorite) FavoriteAmber else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                )
            }
        }
    }
}

@Composable
private fun VehicleCard(vehicle: Vehicle, state: TransitUiState, onClose: () -> Unit) {
    val dark = isSystemInDarkTheme()
    val route = state.snapshot.routes.firstOrNull { it.id == vehicle.routeId }
    val trip = vehicle.tripId?.let { id -> state.snapshot.trips.firstOrNull { it.id == id } }
    val color = routeUiColor(route?.color, dark)
    val tram = vehicle.vehicleType == 0
    val age = vehicleAgeMinutes(vehicle.timestamp)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 8.dp,
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                RouteBadge(route?.shortName ?: "?", color, 52.dp, style = MaterialTheme.typography.titleLarge)
                Column(Modifier.padding(start = 14.dp).weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(if (tram) Icons.Outlined.Tram else Icons.Outlined.DirectionsBus, null, Modifier.size(15.dp), tint = muted)
                        Text("${if (tram) "Tram" else "Bus"} ${vehicle.label}", style = MaterialTheme.typography.labelMedium, color = muted)
                    }
                    Text(
                        buildAnnotatedString {
                            val headsign = trip?.headsign?.takeIf { it.isNotBlank() }
                            if (headsign != null) {
                                withStyle(SpanStyle(color = muted, fontWeight = FontWeight.Normal)) { append("to ") }
                                append(headsign)
                            } else {
                                append(route?.longName?.ifBlank { null } ?: "Unknown route")
                            }
                        },
                        modifier = Modifier.padding(top = 2.dp),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onClose, modifier = Modifier.offset(x = 6.dp, y = (-6).dp)) { Icon(Icons.Filled.Close, "Close vehicle") }
            }
            Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile(Icons.Outlined.Speed, "Speed", "${vehicle.speed.roundToInt()} km/h", Modifier.weight(1f))
                StatTile(
                    Icons.Outlined.Schedule,
                    "Last signal",
                    relativeTime(vehicle.timestamp),
                    Modifier.weight(1f),
                    valueColor = when {
                        age > 15 -> MaterialTheme.colorScheme.error
                        age > 2 -> Color(0xFFD08A00)
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                )
            }
            if (trip?.headsign?.isNotBlank() == true && route?.longName?.isNotBlank() == true) {
                Text(route.longName, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodySmall, color = muted)
            }
            val wheelchair = isAccessible(vehicle.wheelchairAccessible)
            val bike = isAccessible(vehicle.bikeAccessible)
            if (wheelchair || bike) {
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (wheelchair) AccessChip(Icons.Outlined.Accessible, "Wheelchair", Color(0xFF3B82F6))
                    if (bike) AccessChip(Icons.Outlined.DirectionsBike, "Bikes allowed", Color(0xFF10B981))
                }
            }
        }
    }
}

@Composable
private fun StatTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
) {
    Column(
        modifier
            .background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Icon(icon, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(value, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = valueColor)
    }
}

@Composable
private fun AccessChip(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, tint: Color) {
    Row(
        Modifier
            .background(tint.copy(alpha = 0.14f), CircleShape)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, null, Modifier.size(15.dp), tint = tint)
        Text(label, style = MaterialTheme.typography.labelMedium, color = tint, fontWeight = FontWeight.Medium)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StopSheet(state: TransitUiState, viewModel: TransitViewModel) {
    val stop = state.selectedStop ?: return
    val dark = isSystemInDarkTheme()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    var routeInfo by remember(stop.id, state.snapshot.trips, state.snapshot.stopTimes) { mutableStateOf<StopRouteInfo?>(null) }
    LaunchedEffect(stop.id, state.snapshot.trips, state.snapshot.stopTimes) {
        routeInfo = withContext(Dispatchers.Default) { stopRouteInfo(state.snapshot, stop.id) }
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(Icons.Outlined.Place, null, Modifier.size(15.dp), tint = muted)
            Text(
                stopLocationType(stop.locationType).uppercase() + (stop.code.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()),
                style = MaterialTheme.typography.labelMedium,
                color = muted,
                letterSpacing = 0.8.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Text(stop.name, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        routeInfo?.let { info ->
            Text(
                "${info.routes.size} ${if (info.routes.size == 1) "route" else "routes"} · ${info.scheduledTrips} scheduled trips",
                style = MaterialTheme.typography.bodySmall,
                color = muted,
            )
        }
        if (DEBUG_MODE) {
            Text("ID ${stop.id} · ${"%.5f".format(stop.latitude)}, ${"%.5f".format(stop.longitude)}", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelSmall, color = muted)
        }
        routeInfo?.let { info ->
            FlowRow(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                StopRouteChip(
                    label = "All",
                    color = null,
                    active = info.routes.all { it in state.selectedRoutes } && state.selectedRoutes.isNotEmpty(),
                    onClick = { viewModel.showOnlyRoutes(info.routes) },
                )
                info.routes.forEach { routeId ->
                    val route = state.snapshot.routes.firstOrNull { it.id == routeId }
                    StopRouteChip(
                        label = route?.shortName ?: routeId.toString(),
                        color = routeUiColor(route?.color, dark),
                        active = routeId in state.selectedRoutes,
                        onClick = { viewModel.toggleRoute(routeId) },
                    )
                }
            }
        }

        val arrivals = state.arrivals
        Row(Modifier.padding(top = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            LiveDot()
            Text("Arriving", Modifier.padding(start = 8.dp).weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            arrivals?.fetchedAt?.let { fetched ->
                runCatching { DateTimeFormatter.ofPattern("HH:mm").format(Instant.parse(fetched).atZone(ZoneId.systemDefault())) }.getOrNull()
            }?.let { Text("updated $it", style = MaterialTheme.typography.labelSmall, color = muted) }
        }
        when {
            arrivals == null -> SectionCard(Modifier.padding(top = 10.dp)) {
                repeat(3) { index ->
                    if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        SkeletonBox(Modifier.size(40.dp))
                        Column(Modifier.padding(start = 12.dp).weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            SkeletonBox(Modifier.width(110.dp).height(12.dp))
                            SkeletonBox(Modifier.width(70.dp).height(10.dp))
                        }
                        SkeletonBox(Modifier.width(44.dp).height(20.dp))
                    }
                }
            }
            arrivals.arrivals.isEmpty() -> Column(
                Modifier
                    .padding(top = 10.dp)
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
                    .padding(vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(Icons.Outlined.DirectionsBus, null, tint = muted.copy(alpha = 0.6f))
                Text("No vehicles heading here right now", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = muted)
            }
            else -> SectionCard(Modifier.padding(top = 10.dp)) {
                arrivals.arrivals.take(8).forEachIndexed { index, arrival ->
                    if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    ArrivalRow(arrival)
                }
            }
        }

        Row(Modifier.padding(top = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("History", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text("When buses actually passed, by day", style = MaterialTheme.typography.labelSmall, color = muted)
            }
            IconButton(onClick = { state.timeline?.takeIf { it.canGoOlder }?.let { viewModel.changeTimeline(it.offset + 1) } }, enabled = state.timeline?.canGoOlder == true) { Icon(Icons.Filled.ChevronLeft, "Show earlier day") }
            IconButton(onClick = { state.timeline?.takeIf { it.canGoNewer }?.let { viewModel.changeTimeline(it.offset - 1) } }, enabled = state.timeline?.canGoNewer == true) { Icon(Icons.Filled.ChevronRight, "Show later day") }
        }
        SectionCard(Modifier.padding(top = 6.dp)) {
            Box(Modifier.padding(12.dp)) { TimelineChart(state.timeline, state.selectedRoutes) }
        }
    }
}

@Composable
private fun SectionCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column { content() }
    }
}

@Composable
private fun SkeletonBox(modifier: Modifier = Modifier) {
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(8.dp)))
}

@Composable
private fun StopRouteChip(label: String, color: Color?, active: Boolean, onClick: () -> Unit) {
    val fill = if (active) color ?: MaterialTheme.colorScheme.primary else Color.Transparent
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = fill,
        contentColor = if (active) (if (color != null) onRouteColor(color) else MaterialTheme.colorScheme.onPrimary) else MaterialTheme.colorScheme.onSurface,
        border = if (active) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            Modifier.defaultMinSize(minHeight = 36.dp).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (!active && color != null) Box(Modifier.size(8.dp).background(color, CircleShape))
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun ArrivalRow(arrival: LiveArrival) {
    val dark = isSystemInDarkTheme()
    val color = routeUiColor(arrival.routeColor, dark)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        RouteBadge(arrival.routeName ?: arrival.routeId.toString(), color, 40.dp)
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            Text(arrivalStatus(arrival), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            arrival.distanceMeters?.let { Text("${distance(it)} away", style = MaterialTheme.typography.labelSmall, color = muted) }
        }
        Column(horizontalAlignment = Alignment.End) {
            val (value, unit) = etaParts(arrival.etaSeconds, arrival.status)
            Text(
                buildAnnotatedString {
                    append(value)
                    if (unit.isNotEmpty()) withStyle(SpanStyle(fontSize = 12.sp, color = muted, fontWeight = FontWeight.Medium)) { append(" $unit") }
                },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = when {
                    arrival.status == "arriving" -> LiveGreen
                    arrival.etaSeconds == null -> muted.copy(alpha = 0.5f)
                    else -> MaterialTheme.colorScheme.onSurface
                },
            )
            ConfidenceBars(arrival.confidence)
        }
    }
}

@Composable
private fun ConfidenceBars(confidence: String) {
    val level = when (confidence) { "high" -> 3; "medium" -> 2; else -> 1 }
    val on = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
    val off = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
    Row(Modifier.padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
        (1..3).forEach { bar ->
            Box(Modifier.width(3.dp).height((3 + bar * 2).dp).background(if (bar <= level) on else off, CircleShape))
        }
    }
}

@Composable
private fun TimelineChart(timeline: StopTimeline?, selectedRoutes: Set<Long>) {
    if (timeline == null) {
        Text("Loading stop history…", Modifier.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    if (timeline.days.isEmpty()) {
        Text("No history for these days.", Modifier.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    val allRouteIds = remember(timeline) { timeline.routes.map { it.id }.toSet() }
    val allowed = if (selectedRoutes.isEmpty()) allRouteIds else selectedRoutes
    val points = remember(timeline, allowed) {
        timeline.days.flatMapIndexed { dayIndex, day ->
            day.points.mapNotNull { point ->
                if (point.routeId !in allowed) return@mapNotNull null
                val time = runCatching { Instant.parse(point.timestamp).atZone(ZoneId.systemDefault()) }.getOrNull()
                    ?: return@mapNotNull null
                PreparedTimelinePoint(dayIndex, point, time.hour * 60f + time.minute + time.second / 60f)
            }
        }
    }
    if (points.isEmpty()) {
        Text("No arrivals for the selected routes in this period.", Modifier.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    val primaryColor = MaterialTheme.colorScheme.primary
    val colors = remember(timeline, primaryColor) {
        timeline.routes.associate { it.id to routeColor(it.color.orEmpty(), primaryColor) }
    }
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val weekendColor = if (isSystemInDarkTheme()) Color(0xFFFB7185) else Color(0xFFF43F5E)
    val nowColor = weekendColor
    val ringColor = MaterialTheme.colorScheme.surfaceContainer
    val todayTint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f)
    val strongLabel = MaterialTheme.colorScheme.onSurface
    val range = remember(points) { timelineRange(points) }
    var selectedPoint by remember(timeline.offset, selectedRoutes) { mutableStateOf<SelectedTimelinePoint?>(null) }
    var zoom by remember(timeline.offset) { mutableFloatStateOf(1f) }
    var clock by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val timelineHeight = 1536f
    val density = LocalDensity.current
    val timelineHeightPx = with(density) { timelineHeight.dp.toPx() }
    var viewportWidth by remember { mutableIntStateOf(0) }
    var viewportHeight by remember { mutableIntStateOf(0) }
    var scrollOffset by remember(timeline.offset) { mutableFloatStateOf(0f) }
    val flingScope = rememberCoroutineScope()
    var flingJob by remember { mutableStateOf<Job?>(null) }
    fun maxScroll(scale: Float = zoom) = (timelineHeightPx * scale - viewportHeight).coerceAtLeast(0f)
    val currentZoom by rememberUpdatedState(zoom)
    val currentScrollOffset by rememberUpdatedState(scrollOffset)
    val pointRadius = with(density) { 6.dp.toPx() }
    val ringWidth = with(density) { 2.dp.toPx() }
    val predictedStroke = remember(density) { Stroke(with(density) { 2.dp.toPx() }) }
    val hourLabelPaint = remember(labelColor) {
        android.graphics.Paint().apply {
            color = labelColor.toArgb()
            textSize = with(density) { 12.dp.toPx() }
        }
    }
    LaunchedEffect(Unit) { while (true) { delay(10_000); clock = System.currentTimeMillis() } }
    LaunchedEffect(selectedPoint) {
        if (selectedPoint != null) {
            delay(3_500)
            selectedPoint = null
        }
    }
    LaunchedEffect(timeline.offset, range.min, range.max) {
        withFrameNanos { }
        val nowRatio = ((minuteOfDay(clock) - range.min) / range.span).coerceIn(0f, 1f)
        scrollOffset = (maxScroll() * nowRatio - with(density) { 96.dp.toPx() }).coerceIn(0f, maxScroll())
    }
    Column(Modifier.padding(top = 8.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 36.dp)) {
            timeline.days.forEach { day ->
                val weekend = isWeekend(day.date)
                Text(
                    if (day.today) "Today" else day.date.takeLast(5),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.labelSmall,
                    color = when { day.today -> strongLabel; weekend -> weekendColor; else -> labelColor },
                    fontWeight = if (day.today || weekend) FontWeight.Bold else FontWeight.Normal,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    maxLines = 1,
                )
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(384.dp)
                .clipToBounds()
                .onSizeChanged { size -> viewportWidth = size.width; viewportHeight = size.height },
        ) {
        Column(
            Modifier
                .fillMaxSize()
                .pointerInput(timeline.offset, range) {
                    awaitEachGesture {
                        val velocityTracker = VelocityTracker()
                        val down = awaitFirstDown(requireUnconsumed = false)
                        flingJob?.cancel()
                        velocityTracker.addPointerInputChange(down)
                        var accumulatedZoom = 1f
                        var accumulatedPan = Offset.Zero
                        var pastTouchSlop = false
                        var multiTouch = false
                        val touchSlop = viewConfiguration.touchSlop

                        do {
                            val event = awaitPointerEvent()
                            if (event.changes.count { it.pressed } > 1) multiTouch = true
                            if (!multiTouch) {
                                event.changes.firstOrNull { it.id == down.id }
                                    ?.let(velocityTracker::addPointerInputChange)
                            }
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            if (!pastTouchSlop) {
                                accumulatedZoom *= zoomChange
                                accumulatedPan += panChange
                                val zoomMotion = abs(1f - accumulatedZoom) * event.calculateCentroidSize(useCurrent = false)
                                if (zoomMotion > touchSlop || accumulatedPan.getDistance() > touchSlop) pastTouchSlop = true
                            }
                            if (pastTouchSlop) {
                                val centroid = event.calculateCentroid(useCurrent = false)
                                if (zoomChange != 1f || panChange != Offset.Zero) {
                                    val previousZoom = currentZoom
                                    val nextZoom = (previousZoom * zoomChange).coerceIn(1f, 6f)
                                    val focalContentY = (currentScrollOffset + centroid.y) / previousZoom
                                    zoom = nextZoom
                                    scrollOffset = (focalContentY * nextZoom - centroid.y - panChange.y)
                                        .coerceIn(0f, maxScroll(nextZoom))
                                }
                                event.changes.filter { it.positionChanged() }.forEach { it.consume() }
                            }
                        } while (event.changes.any { it.pressed })

                        if (!multiTouch && pastTouchSlop) {
                            val velocityY = velocityTracker.calculateVelocity().y
                            if (abs(velocityY) > 100f) {
                                flingJob = flingScope.launch {
                                    animateDecay(
                                        initialValue = currentScrollOffset,
                                        initialVelocity = -velocityY,
                                        animationSpec = FloatExponentialDecaySpec(frictionMultiplier = 1.5f),
                                    ) { value, _ ->
                                        scrollOffset = value.coerceIn(0f, maxScroll(currentZoom))
                                    }
                                }
                            }
                        }
                    }
                },
        ) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .padding(top = 8.dp)
                .pointerInput(points, range, timeline.offset) {
                    detectTapGestures { tap ->
                        val left = 34.dp.toPx()
                        val col = (size.width - left) / timeline.days.size
                        val nearest = points.map { point ->
                            val x = left + col * (point.dayIndex + .5f)
                            val y = timelineHeightPx * currentZoom * ((point.minutes - range.min) / range.span) - currentScrollOffset
                            SelectedTimelinePoint(point.dayIndex, point.point, x, y)
                        }.minByOrNull { candidate -> (candidate.x - tap.x) * (candidate.x - tap.x) + (candidate.y - tap.y) * (candidate.y - tap.y) }
                        selectedPoint = nearest?.takeIf { candidate -> (candidate.x - tap.x) * (candidate.x - tap.x) + (candidate.y - tap.y) * (candidate.y - tap.y) <= 22.dp.toPx() * 22.dp.toPx() }
                    }
                },
        ) {
            val left = 34.dp.toPx()
            val col = (size.width - left) / timeline.days.size
            timeline.days.forEachIndexed { index, day ->
                val tint = when { day.today -> todayTint; isWeekend(day.date) -> weekendColor.copy(alpha = 0.06f); else -> null }
                if (tint != null) drawRect(tint, Offset(left + col * index, 0f), Size(col, size.height))
            }
            for (hour in (range.min.toInt() / 60)..(range.max.toInt() / 60)) {
                val minute = hour * 60f
                val y = timelineHeightPx * zoom * ((minute - range.min) / range.span) - scrollOffset
                drawLine(labelColor.copy(alpha = .2f), Offset(left, y), Offset(size.width, y), 1f)
                drawContext.canvas.nativeCanvas.drawText("${hour.toString().padStart(2, '0')}:00", 0f, y + 10f, hourLabelPaint)
            }
            val nowY = timelineHeightPx * zoom * ((minuteOfDay(clock) - range.min) / range.span) - scrollOffset
            if (nowY in 0f..size.height) {
                drawLine(nowColor, Offset(left, nowY), Offset(size.width, nowY), 1.5.dp.toPx())
                drawCircle(nowColor, 3.5.dp.toPx(), Offset(left, nowY))
            }
            points.forEach { point ->
                val y = timelineHeightPx * zoom * ((point.minutes - range.min) / range.span) - scrollOffset
                if (y < -pointRadius || y > size.height + pointRadius) return@forEach
                val x = left + col * (point.dayIndex + .5f)
                val color = colors[point.point.routeId] ?: Color.Black
                drawCircle(ringColor, pointRadius + ringWidth, Offset(x, y))
                if (point.point.predicted) drawCircle(color.copy(alpha = 0.7f), pointRadius - 1.dp.toPx(), Offset(x, y), style = predictedStroke) else drawCircle(color, pointRadius, Offset(x, y))
            }
        }
        }
        selectedPoint?.let { selected ->
            val route = timeline.routes.firstOrNull { it.id == selected.point.routeId }
            val time = runCatching { Instant.parse(selected.point.timestamp).atZone(ZoneId.systemDefault()).toLocalTime().toString().take(5) }.getOrDefault(selected.point.timestamp)
            val tooltipWidth = with(density) { 206.dp.toPx() }
            val inset = with(density) { 4.dp.toPx() }
            val tooltipHeight = with(density) { 40.dp.toPx() }
            val x = (selected.x - tooltipWidth / 2).coerceIn(inset, (viewportWidth - tooltipWidth - inset).coerceAtLeast(0f))
            val pointY = selected.y
            val below = pointY + with(density) { 14.dp.toPx() }
            val y = if (below + tooltipHeight <= with(density) { 380.dp.toPx() }) below else (pointY - tooltipHeight - with(density) { 14.dp.toPx() }).coerceAtLeast(inset)
            Surface(
                modifier = Modifier.offset { IntOffset(x.roundToInt(), y.roundToInt()) }.width(206.dp),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = .97f),
                tonalElevation = 4.dp,
            ) {
                Row(Modifier.padding(horizontal = 10.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(9.dp).background(colors[selected.point.routeId] ?: MaterialTheme.colorScheme.primary, MaterialTheme.shapes.extraSmall))
                    Text("${route?.shortName ?: selected.point.routeId} · ${if (timeline.days[selected.dayIndex].today) "Today" else timeline.days[selected.dayIndex].date} · ${if (selected.point.predicted) "Predicted " else ""}$time", Modifier.padding(start = 7.dp), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(Modifier.size(8.dp).background(labelColor, CircleShape))
                Text("Actual", style = MaterialTheme.typography.labelSmall, color = labelColor)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(Modifier.size(8.dp).border(1.5.dp, labelColor, CircleShape))
                Text("Predicted today", style = MaterialTheme.typography.labelSmall, color = labelColor)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(Modifier.width(12.dp).height(1.5.dp).background(nowColor))
                Text("Now", style = MaterialTheme.typography.labelSmall, color = labelColor)
            }
        }
}
}

private data class StopRouteInfo(val routes: List<Long>, val scheduledTrips: Int)

private fun stopRouteInfo(snapshot: TransitSnapshot, stopId: Long): StopRouteInfo {
    val routesByTrip = snapshot.trips.associate { it.id to it.routeId }
    val stopTimes = snapshot.stopTimes.filter { it.stopId == stopId }
    return StopRouteInfo(stopTimes.mapNotNull { routesByTrip[it.tripId] }.distinct().sorted(), stopTimes.size)
}

private data class PreparedTimelinePoint(val dayIndex: Int, val point: TimelinePoint, val minutes: Float)
private data class SelectedTimelinePoint(val dayIndex: Int, val point: TimelinePoint, val x: Float, val y: Float)

private data class TimelineRange(val min: Float, val max: Float) { val span: Float get() = (max - min).coerceAtLeast(1f) }

private fun isWeekend(date: String): Boolean = runCatching {
    LocalDate.parse(date).dayOfWeek in setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
}.getOrDefault(false)

private fun timelineRange(points: List<PreparedTimelinePoint>): TimelineRange {
    val values = points.map { it.minutes }
    if (values.isEmpty()) return TimelineRange(0f, 1440f)
    val min = kotlin.math.floor((values.min() - 60f) / 15f).toFloat() * 15f
    val max = kotlin.math.ceil((values.max() + 60f) / 15f).toFloat() * 15f
    return TimelineRange(min.coerceAtLeast(0f), max.coerceAtMost(1440f))
}

private fun minuteOfDay(timeMillis: Long): Float = Instant.ofEpochMilli(timeMillis).atZone(ZoneId.systemDefault()).let { it.hour * 60f + it.minute + it.second / 60f }

private fun lastUpdatedText(state: TransitUiState): String = when {
    state.loading -> "Loading…"
    state.snapshot.fetchedAt == null -> "Waiting for data"
    else -> runCatching {
        "Updated " + DateTimeFormatter.ofPattern("HH:mm").format(Instant.parse(state.snapshot.fetchedAt).atZone(ZoneId.systemDefault()))
    }.getOrDefault("Updated")
}
private fun routeColor(raw: String, fallback: Color): Color = runCatching { Color(AndroidColor.parseColor(if (raw.startsWith("#")) raw else "#$raw")) }.getOrDefault(fallback)
private fun etaParts(seconds: Long?, status: String): Pair<String, String> = when {
    status == "arriving" -> "Now" to ""
    seconds == null -> "—" to ""
    seconds < 60 -> "<1" to "min"
    seconds >= 3600 -> {
        val minutes = (seconds / 60.0).roundToInt()
        "${minutes / 60}h ${minutes % 60}" to "min"
    }
    else -> "${(seconds / 60.0).roundToInt()}" to "min"
}
private fun routeUiColor(raw: String?, dark: Boolean): Color = Color(AndroidColor.parseColor(visibleRouteColor(raw, dark)))
private fun onRouteColor(color: Color): Color = if (color.luminance() > 0.45f) Color(0xFF0B0D12) else Color.White
private fun isAccessible(value: String): Boolean {
    val v = value.trim()
    return v.equals("yes", true) || v == "1" || v.equals("true", true) || Regex("(^|_)ACCESSIBLE$", RegexOption.IGNORE_CASE).containsMatchIn(v)
}
private fun vehicleAgeMinutes(timestamp: String): Long =
    runCatching { java.time.Duration.between(Instant.parse(timestamp), Instant.now()).toMinutes() }.getOrDefault(Long.MAX_VALUE)
private fun distance(meters: Double): String = if (meters < 1000) "${meters.roundToInt()} m" else "%.1f km".format(meters / 1000)
private fun arrivalStatus(arrival: LiveArrival): String {
    if (arrival.status == "waiting_at_terminal") {
        // Fixed-schedule routes: when it usually leaves. Others: how long it has waited.
        arrival.departureAt?.let { at ->
            runCatching { Instant.parse(at).atZone(ZoneId.systemDefault()).toLocalTime() }.getOrNull()?.let {
                return "At terminal · usually leaves %02d:%02d".format(it.hour, it.minute)
            }
        }
        arrival.waitingSince?.let { since ->
            runCatching { java.time.Duration.between(Instant.parse(since), Instant.now()).toMinutes().coerceAtLeast(0) }.getOrNull()?.let {
                return "At terminal · waiting $it min"
            }
        }
    }
    return liveStatus(arrival.status)
}
private fun liveStatus(status: String): String = when (status) {
    "waiting_at_terminal" -> "Waiting at terminal"
    "arrived_terminal" -> "At terminal"
    "stopped_on_route" -> "Stopped"
    "moving" -> "On the way"
    "arriving" -> "Arriving"
    "off_route" -> "Off route"
    "stale" -> "Signal lost"
    else -> status.replace('_', ' ').replaceFirstChar { it.uppercase() }
}
private fun stopLocationType(type: Int): String = when (type) { 0 -> "Stop"; 1 -> "Station"; else -> "Stop type $type" }
private fun relativeTime(value: String): String = runCatching {
    val seconds = java.time.Duration.between(Instant.parse(value), Instant.now()).seconds.coerceAtLeast(0)
    when { seconds < 60 -> "just now"; seconds < 3600 -> "${seconds / 60} min ago"; else -> "${seconds / 3600} h ago" }
}.getOrDefault(value)
