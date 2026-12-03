package com.rajsv.exitsense.ui.screens.locations

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FabPosition
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.navigation.NavController
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.rajsv.exitsense.data.model.Location
import com.rajsv.exitsense.data.model.SettingsDataStore
import com.rajsv.exitsense.data.repository.LocationsRepository
import com.rajsv.exitsense.navigation.Screen
import com.rajsv.exitsense.ui.components.AmbientHeaderGlow
import com.rajsv.exitsense.ui.components.BackgroundLocationDisclosureDialog
import com.rajsv.exitsense.ui.components.BottomNavBar
import com.rajsv.exitsense.ui.components.ExitSenseBadgePill
import com.rajsv.exitsense.ui.components.ExitSenseDivider
import com.rajsv.exitsense.ui.components.ExitSenseSectionLabel
import com.rajsv.exitsense.ui.components.GeofenceSignalGraphic
import com.rajsv.exitsense.ui.components.LocationCard
import com.rajsv.exitsense.ui.components.PremiumChip
import com.rajsv.exitsense.ui.components.PremiumFAB
import com.rajsv.exitsense.ui.components.SearchBar
import com.rajsv.exitsense.ui.components.SignalPalette
import com.rajsv.exitsense.ui.components.rememberPrefersReducedMotion
import com.rajsv.exitsense.ui.components.rememberSignalPalette
import com.rajsv.exitsense.ui.theme.AccentPrimary
import com.rajsv.exitsense.ui.theme.AccentSecondary
import com.rajsv.exitsense.ui.theme.ExitSenseTypography
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun LocationsScreen(
    navController: NavController
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val reducedMotion = rememberPrefersReducedMotion()
    val palette = rememberSignalPalette()

    var showContent by remember(reducedMotion) { mutableStateOf(reducedMotion) }
    var searchQuery by remember { mutableStateOf("") }

    // GPS states
    var isDetectingLocation by remember { mutableStateOf(false) }
    var currentLocationText by remember { mutableStateOf<String?>(null) }
    var showBackgroundPermissionDialog by remember { mutableStateOf(false) }

    // Source of truth from DataStore
    val locationEnabled by SettingsDataStore.getLocationServices(context).collectAsState(initial = true)

    // Get real locations from repository
    val locations by LocationsRepository.getLocations(context).collectAsState(initial = emptyList())
    val filteredLocations = remember(searchQuery, locations) {
        locations.filter { location ->
            location.name.contains(searchQuery, ignoreCase = true) ||
                location.address.contains(searchQuery, ignoreCase = true)
        }.sortedWith(compareByDescending<Location> { it.isPinned }.thenByDescending { it.createdAt })
    }
    val activeLocationsCount = remember(locations) { locations.count { it.isActive } }

    // Background Permission Launcher
    val backgroundPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            Toast.makeText(context, "Background location access granted", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "Background location access denied. Some features may not work.", Toast.LENGTH_LONG).show()
        }
    }

    // Permission launcher
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val fineLocationGranted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] ?: false
        val coarseLocationGranted = permissions[Manifest.permission.ACCESS_COARSE_LOCATION] ?: false

        if (fineLocationGranted || coarseLocationGranted) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val backgroundGranted = ContextCompat.checkSelfPermission(
                    context, Manifest.permission.ACCESS_BACKGROUND_LOCATION
                ) == PackageManager.PERMISSION_GRANTED

                if (!backgroundGranted) {
                    showBackgroundPermissionDialog = true
                }
            }

            detectCurrentLocation(
                context = context,
                onLocationDetected = { _, _, address ->
                    isDetectingLocation = false
                    currentLocationText = address
                    Toast.makeText(context, "Location: $address", Toast.LENGTH_LONG).show()
                },
                onError = { error ->
                    isDetectingLocation = false
                    Toast.makeText(context, error, Toast.LENGTH_SHORT).show()
                }
            )
        } else {
            isDetectingLocation = false
            Toast.makeText(context, "Location permission denied", Toast.LENGTH_SHORT).show()
        }
    }

    if (showBackgroundPermissionDialog) {
        BackgroundLocationDisclosureDialog(
            onConfirm = {
                showBackgroundPermissionDialog = false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    backgroundPermissionLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                }
            },
            onDismiss = {
                showBackgroundPermissionDialog = false
                Toast.makeText(
                    context,
                    "Background location declined. Foreground detection and manual places remain active.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
    }

    fun handleDetectLocation() {
        if (!locationEnabled) {
            Toast.makeText(context, "Location services disabled in Settings", Toast.LENGTH_SHORT).show()
            return
        }

        isDetectingLocation = true

        val fineLocationPermission = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        )
        val coarseLocationPermission = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        )

        if (fineLocationPermission == PackageManager.PERMISSION_GRANTED ||
            coarseLocationPermission == PackageManager.PERMISSION_GRANTED
        ) {
            detectCurrentLocation(
                context = context,
                onLocationDetected = { _, _, address ->
                    isDetectingLocation = false
                    currentLocationText = address
                    Toast.makeText(context, "Location: $address", Toast.LENGTH_LONG).show()
                },
                onError = { error ->
                    isDetectingLocation = false
                    Toast.makeText(context, error, Toast.LENGTH_SHORT).show()
                }
            )
        } else {
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    LaunchedEffect(reducedMotion) {
        if (!reducedMotion) {
            delay(60)
            showContent = true
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        AmbientHeaderGlow(
            palette = palette,
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
        )

        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                BottomNavBar(navController = navController)
            },
            floatingActionButton = {
                PremiumFAB(
                    onClick = { navController.navigate(Screen.AddLocation.route) },
                    icon = Icons.Rounded.Add,
                    size = 56.dp,
                    iconSize = 26.dp
                )
            },
            floatingActionButtonPosition = FabPosition.End
        ) { paddingValues ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentPadding = PaddingValues(top = 4.dp, bottom = 88.dp)
            ) {
                item {
                    PlacesAnimatedBlock(visible = showContent, reducedMotion = reducedMotion, delayMs = 0, fromTop = true) {
                        LocationsHeader(
                            totalCount = locations.size,
                            activeCount = activeLocationsCount,
                            palette = palette
                        )
                    }
                }

                if (!locationEnabled) {
                    item {
                        PlacesAnimatedBlock(visible = showContent, reducedMotion = reducedMotion, delayMs = 40) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.error.copy(alpha = 0.08f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.25f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = "Location services are disabled in Settings",
                                    style = ExitSenseTypography.bodyMedium,
                                    color = MaterialTheme.colorScheme.error,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                        }
                    }
                }

                if (locations.isNotEmpty()) {
                    item {
                        PlacesAnimatedBlock(visible = showContent, reducedMotion = reducedMotion, delayMs = 60) {
                            SearchBar(
                                query = searchQuery,
                                onQueryChange = { searchQuery = it },
                                placeholder = "Search places or addresses...",
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                // Spatial Current Location Card
                item {
                    PlacesAnimatedBlock(visible = showContent, reducedMotion = reducedMotion, delayMs = 90) {
                        CurrentLocationCard(
                            isDetecting = isDetectingLocation,
                            currentLocationText = currentLocationText,
                            palette = palette,
                            onDetectLocation = { handleDetectLocation() }
                        )
                    }
                }

                // Section Header
                item {
                    PlacesAnimatedBlock(visible = showContent, reducedMotion = reducedMotion, delayMs = 120) {
                        val headerText = when {
                            locations.isEmpty() -> "No saved places"
                            searchQuery.isNotEmpty() -> "Search results (${filteredLocations.size})"
                            else -> "Saved places (${locations.size})"
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp)
                                .padding(top = 10.dp, bottom = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = headerText,
                                style = ExitSenseTypography.titleLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.textPrimary
                            )
                            if (locations.isNotEmpty()) {
                                Text(
                                    text = "Swipe for actions",
                                    style = ExitSenseTypography.labelSmall,
                                    color = palette.textMuted
                                )
                            }
                        }
                    }
                }

                if (locations.isEmpty()) {
                    item {
                        PlacesAnimatedBlock(visible = showContent, reducedMotion = reducedMotion, delayMs = 150) {
                            EmptyLocationsState(
                                palette = palette,
                                onAddLocation = { navController.navigate(Screen.AddLocation.route) }
                            )
                        }
                    }
                } else if (filteredLocations.isEmpty() && searchQuery.isNotEmpty()) {
                    item {
                        PlacesAnimatedBlock(visible = showContent, reducedMotion = reducedMotion, delayMs = 150) {
                            NoMatchingLocationsState(palette = palette)
                        }
                    }
                }

                itemsIndexed(
                    items = filteredLocations,
                    key = { _, location -> location.id }
                ) { index, location ->
                    PlacesAnimatedBlock(
                        visible = showContent,
                        reducedMotion = reducedMotion,
                        delayMs = 160 + (index.coerceAtMost(8) * 35),
                        modifier = Modifier.animateItem()
                    ) {
                        LocationCard(
                            location = location,
                            onClick = {
                                Toast.makeText(
                                    context,
                                    "${location.name} · ${location.radiusInMeters}m zone",
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            onDelete = {
                                scope.launch {
                                    LocationsRepository.deleteLocation(context, location.id)
                                    Toast.makeText(context, "${location.name} deleted", Toast.LENGTH_SHORT).show()
                                }
                            },
                            onEdit = {
                                Toast.makeText(context, "Swipe actions or toggle active for ${location.name}", Toast.LENGTH_SHORT).show()
                            },
                            onPin = {
                                scope.launch {
                                    LocationsRepository.updateLocation(context, location.copy(isPinned = !location.isPinned))
                                    val message = if (location.isPinned) "${location.name} unpinned" else "${location.name} pinned"
                                    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                                }
                            },
                            onToggleActive = {
                                scope.launch {
                                    val updated = location.copy(isActive = !location.isActive)
                                    LocationsRepository.updateLocation(context, updated)
                                    val message = if (updated.isActive) "${location.name} activated" else "${location.name} deactivated"
                                    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                                }
                            },
                            enableSwipe = true,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
                        )
                    }
                }

                    if (locations.isNotEmpty()) {
                        item {
                            PlacesAnimatedBlock(visible = showContent, reducedMotion = reducedMotion, delayMs = 240) {
                                LocationsInfoSection(palette = palette)
                            }
                        }
                    }
                }
            }
        }
    }

@Composable
private fun PlacesAnimatedBlock(
    visible: Boolean,
    reducedMotion: Boolean,
    delayMs: Int,
    fromTop: Boolean = false,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    if (reducedMotion) {
        Column(modifier = modifier.fillMaxWidth()) { content() }
    } else {
        AnimatedVisibility(
            visible = visible,
            modifier = modifier,
            enter = fadeIn(tween(380, delayMillis = delayMs)) +
                slideInVertically(tween(380, delayMillis = delayMs)) { if (fromTop) -20 else 20 }
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                content()
            }
        }
    }
}

@Composable
private fun LocationsHeader(
    totalCount: Int,
    activeCount: Int,
    palette: SignalPalette
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .padding(top = 10.dp, bottom = 6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "My Places",
                    style = ExitSenseTypography.displaySmall.copy(fontSize = 28.sp),
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    letterSpacing = (-0.5).sp
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = when (totalCount) {
                        0 -> "Configure geofence reminder zones"
                        1 -> "$activeCount of 1 place active"
                        else -> "$activeCount of $totalCount places active"
                    },
                    style = ExitSenseTypography.bodyMedium,
                    color = palette.textSecondary
                )
            }

            if (activeCount > 0) {
                ExitSenseBadgePill(
                    text = "$activeCount Active",
                    color = palette.signalTeal
                )
            }
        }
    }
}

@Composable
private fun CurrentLocationCard(
    isDetecting: Boolean,
    currentLocationText: String?,
    palette: SignalPalette,
    onDetectLocation: () -> Unit
) {
    val shape = RoundedCornerShape(22.dp)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .shadow(
                elevation = if (palette.isDark) 0.dp else 2.dp,
                shape = shape,
                ambientColor = palette.signalBlue.copy(alpha = 0.08f)
            )
            .clip(shape)
            .background(palette.surface)
            .border(
                width = 1.dp,
                brush = Brush.horizontalGradient(
                    listOf(
                        palette.signalBlue.copy(alpha = 0.30f),
                        palette.signalTeal.copy(alpha = 0.30f)
                    )
                ),
                shape = shape
            )
            .clickable(enabled = !isDetecting, onClick = onDetectLocation)
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(52.dp),
                contentAlignment = Alignment.Center
            ) {
                GeofenceSignalGraphic(
                    radiusMeters = 150f,
                    isActive = isDetecting || currentLocationText != null,
                    modifier = Modifier.fillMaxSize()
                )
                if (isDetecting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        color = palette.signalTeal,
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.MyLocation,
                        contentDescription = null,
                        tint = palette.signalBlue,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Current location",
                    style = ExitSenseTypography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = when {
                        isDetecting -> "Checking your current address..."
                        currentLocationText != null -> currentLocationText
                        else -> "Tap to check your current address"
                    },
                    style = ExitSenseTypography.bodySmall,
                    color = palette.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (!isDetecting) {
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.signalBlue.copy(alpha = if (palette.isDark) 0.16f else 0.10f))
                        .border(1.dp, palette.signalBlue.copy(alpha = 0.25f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = if (currentLocationText != null) "Refresh" else "Detect",
                        style = ExitSenseTypography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.signalBlue
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyLocationsState(
    palette: SignalPalette,
    onAddLocation: () -> Unit
) {
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 14.dp)
            .clip(shape)
            .background(palette.surface)
            .border(1.dp, palette.border, shape)
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.size(64.dp),
            contentAlignment = Alignment.Center
        ) {
            GeofenceSignalGraphic(
                radiusMeters = 200f,
                isActive = false,
                modifier = Modifier.fillMaxSize()
            )
            Icon(
                imageVector = Icons.Rounded.Place,
                contentDescription = null,
                tint = AccentSecondary,
                modifier = Modifier.size(26.dp)
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = "No places saved",
            style = ExitSenseTypography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = "Add places like Home, Campus, or Office to receive leave-behind reminders.",
            style = ExitSenseTypography.bodyMedium,
            color = palette.textSecondary,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(20.dp))

        PremiumChip(
            text = "Add New Place",
            isSelected = true,
            onClick = onAddLocation,
            icon = Icons.Rounded.Add
        )
    }
}

@Composable
private fun NoMatchingLocationsState(palette: SignalPalette) {
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 14.dp)
            .clip(shape)
            .background(palette.surface)
            .border(1.dp, palette.border, shape)
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(AccentPrimary.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = null,
                tint = AccentPrimary,
                modifier = Modifier.size(26.dp)
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = "No matching places",
            style = ExitSenseTypography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = "Try adjusting your search query.",
            style = ExitSenseTypography.bodyMedium,
            color = palette.textSecondary,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun LocationsInfoSection(palette: SignalPalette) {
    Text(
        text = "When you arrive at or leave a saved place, ExitSense can remind you about the items linked to it.",
        style = ExitSenseTypography.bodySmall,
        color = palette.textSecondary,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 88.dp, top = 12.dp, bottom = 12.dp)
    )
}

@SuppressLint("MissingPermission")
private fun detectCurrentLocation(
    context: Context,
    onLocationDetected: (Double, Double, String) -> Unit,
    onError: (String) -> Unit
) {
    val fusedLocationClient = LocationServices.getFusedLocationProviderClient(context)
    val cancellationTokenSource = CancellationTokenSource()

    fusedLocationClient.getCurrentLocation(
        Priority.PRIORITY_HIGH_ACCURACY,
        cancellationTokenSource.token
    ).addOnSuccessListener { location: android.location.Location? ->
        if (location != null) {
            val latitude = location.latitude
            val longitude = location.longitude

            try {
                val geocoder = Geocoder(context, Locale.getDefault())
                @Suppress("DEPRECATION")
                val addresses = geocoder.getFromLocation(latitude, longitude, 1)
                val address = if (!addresses.isNullOrEmpty()) {
                    addresses[0].getAddressLine(0) ?: "Unknown address"
                } else {
                    "Lat: %.4f, Lng: %.4f".format(latitude, longitude)
                }
                onLocationDetected(latitude, longitude, address)
            } catch (e: Exception) {
                onLocationDetected(latitude, longitude, "Lat: %.4f, Lng: %.4f".format(latitude, longitude))
            }
        } else {
            onError("Could not get location. Try again.")
        }
    }.addOnFailureListener { exception ->
        onError("Location error: ${exception.message}")
    }
}
