package com.rajsv.exitsense.ui.screens.addlocation

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.GpsFixed
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.rajsv.exitsense.data.model.Location
import com.rajsv.exitsense.data.model.LocationIcon
import com.rajsv.exitsense.data.model.SettingsDataStore
import com.rajsv.exitsense.data.repository.LocationsRepository
import com.rajsv.exitsense.ui.components.BackgroundLocationDisclosureDialog
import com.rajsv.exitsense.ui.components.ExitSenseDivider
import com.rajsv.exitsense.ui.components.ExitSenseSectionLabel
import com.rajsv.exitsense.ui.components.ExitSenseTopBar
import com.rajsv.exitsense.ui.components.GeofenceSignalGraphic
import com.rajsv.exitsense.ui.components.PremiumButton
import com.rajsv.exitsense.ui.components.PremiumCard
import com.rajsv.exitsense.ui.components.PremiumTextField
import com.rajsv.exitsense.ui.components.PremiumToggle
import com.rajsv.exitsense.ui.components.SecondaryButton
import com.rajsv.exitsense.ui.components.SignalPalette
import com.rajsv.exitsense.ui.components.rememberPrefersReducedMotion
import com.rajsv.exitsense.ui.components.rememberSignalPalette
import com.rajsv.exitsense.ui.theme.ExitSenseTypography
import com.rajsv.exitsense.ui.theme.GradientEnd
import com.rajsv.exitsense.ui.theme.GradientStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID

@Composable
fun AddLocationScreen(
    onNavigateBack: () -> Unit,
    onLocationAdded: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val reducedMotion = rememberPrefersReducedMotion()
    val palette = rememberSignalPalette()

    var showContent by remember(reducedMotion) { mutableStateOf(reducedMotion) }

    // Form states
    var locationName by remember { mutableStateOf("") }
    var locationAddress by remember { mutableStateOf("") }
    var selectedIcon by remember { mutableStateOf(LocationIcon.OTHER) }
    var radiusInMeters by remember { mutableFloatStateOf(100f) }
    var isActive by remember { mutableStateOf(true) }

    // GPS states
    var latitude by remember { mutableStateOf<Double?>(null) }
    var longitude by remember { mutableStateOf<Double?>(null) }
    var isDetectingLocation by remember { mutableStateOf(false) }
    var locationDetected by remember { mutableStateOf(false) }
    var locationStatusMessage by remember { mutableStateOf<String?>(null) }
    var locationUnavailable by remember { mutableStateOf(false) }
    var hasAutoAttemptedLocation by remember { mutableStateOf(false) }

    val locationEnabled by SettingsDataStore.getLocationServices(context).collectAsState(initial = true)

    var showIconPicker by remember { mutableStateOf(false) }
    var showBackgroundDisclosureDialog by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }

    val backgroundLocationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (!isGranted) {
            Toast.makeText(
                context,
                "Background location declined. You can enable it later in Settings for leave-behind alerts.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    if (showBackgroundDisclosureDialog) {
        BackgroundLocationDisclosureDialog(
            onConfirm = {
                showBackgroundDisclosureDialog = false
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                    backgroundLocationLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                }
            },
            onDismiss = {
                showBackgroundDisclosureDialog = false
                Toast.makeText(
                    context,
                    "Background location declined. Manual location & foreground detection still work.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val fineLocationGranted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] ?: false
        val coarseLocationGranted = permissions[Manifest.permission.ACCESS_COARSE_LOCATION] ?: false

        if (fineLocationGranted || coarseLocationGranted) {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                if (ContextCompat.checkSelfPermission(
                        context, Manifest.permission.ACCESS_BACKGROUND_LOCATION
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    showBackgroundDisclosureDialog = true
                }
            }
            detectCurrentLocation(
                context = context,
                onLocationDetected = { lat, lng, resolvedAddress ->
                    latitude = lat
                    longitude = lng
                    if (!resolvedAddress.isNullOrBlank()) {
                        locationAddress = resolvedAddress
                        locationStatusMessage = resolvedAddress
                    } else {
                        locationStatusMessage = "Coordinates saved, but the street address could not be resolved. You can enter an address manually."
                    }
                    isDetectingLocation = false
                    locationDetected = true
                    locationUnavailable = false
                },
                onError = { error ->
                    isDetectingLocation = false
                    locationUnavailable = true
                    locationStatusMessage = "$error You can still enter the address or coordinates manually."
                }
            )
        } else {
            isDetectingLocation = false
            locationUnavailable = true
            locationStatusMessage = "Location permission was denied. Enter the address or coordinates manually."
        }
    }

    fun handleDetectLocation(promptBackgroundIfMissing: Boolean = true) {
        if (!locationEnabled) {
            locationUnavailable = true
            locationStatusMessage = "Location services are turned off in Settings. You can enter the address or coordinates manually."
            return
        }

        isDetectingLocation = true
        locationUnavailable = false

        val fineLocationPermission = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        )
        val coarseLocationPermission = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        )

        if (fineLocationPermission == PackageManager.PERMISSION_GRANTED ||
            coarseLocationPermission == PackageManager.PERMISSION_GRANTED
        ) {
            if (promptBackgroundIfMissing && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                if (ContextCompat.checkSelfPermission(
                        context, Manifest.permission.ACCESS_BACKGROUND_LOCATION
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    showBackgroundDisclosureDialog = true
                }
            }
            detectCurrentLocation(
                context = context,
                onLocationDetected = { lat, lng, resolvedAddress ->
                    latitude = lat
                    longitude = lng
                    if (!resolvedAddress.isNullOrBlank()) {
                        locationAddress = resolvedAddress
                        locationStatusMessage = resolvedAddress
                    } else {
                        locationStatusMessage = "Coordinates saved, but the street address could not be resolved. You can enter an address manually."
                    }
                    isDetectingLocation = false
                    locationDetected = true
                    locationUnavailable = false
                },
                onError = { error ->
                    isDetectingLocation = false
                    locationUnavailable = true
                    locationStatusMessage = "$error You can still enter the address or coordinates manually."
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

    fun saveLocation() {
        if (locationName.isNotBlank() && !isSaving) {
            isSaving = true
            scope.launch {
                val newLocation = Location(
                    id = UUID.randomUUID().toString(),
                    name = locationName.trim(),
                    icon = selectedIcon,
                    address = locationAddress,
                    latitude = latitude ?: 0.0,
                    longitude = longitude ?: 0.0,
                    radiusInMeters = radiusInMeters.toInt(),
                    isActive = isActive,
                    createdAt = System.currentTimeMillis()
                )

                LocationsRepository.addLocation(context, newLocation)
                Toast.makeText(context, "Location '${locationName}' saved!", Toast.LENGTH_SHORT).show()
                onLocationAdded()
            }
        }
    }

    LaunchedEffect(reducedMotion) {
        if (!reducedMotion) {
            delay(60)
            showContent = true
        }
    }

    LaunchedEffect(locationEnabled) {
        if (!hasAutoAttemptedLocation && locationEnabled) {
            hasAutoAttemptedLocation = true
            val fineGranted = ContextCompat.checkSelfPermission(
                context, Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
            val coarseGranted = ContextCompat.checkSelfPermission(
                context, Manifest.permission.ACCESS_COARSE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
            if (fineGranted || coarseGranted) {
                handleDetectLocation(promptBackgroundIfMissing = false)
            }
        }
    }

    val canSave = locationName.isNotBlank() && !isSaving

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            ExitSenseTopBar(
                title = "Add new place",
                onBack = onNavigateBack,
                trailing = {
                    if (canSave) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(Brush.horizontalGradient(listOf(GradientStart, GradientEnd)))
                                .clickable(onClick = { saveLocation() })
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Save",
                                style = ExitSenseTypography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White
                            )
                        }
                    }
                }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(paddingValues)
                .consumeWindowInsets(paddingValues)
                .imePadding()
                .verticalScroll(rememberScrollState())
        ) {
            AnimatedVisibility(
                visible = showContent,
                enter = fadeIn(tween(380)) + slideInVertically(tween(380)) { 18 }
            ) {
                Column {
                    CurrentLocationCard(
                        isDetecting = isDetectingLocation,
                        locationDetected = locationDetected,
                        locationUnavailable = locationUnavailable,
                        statusMessage = locationStatusMessage,
                        palette = palette,
                        onDetectLocation = { handleDetectLocation(promptBackgroundIfMissing = true) }
                    )

                    AnimatedVisibility(
                        visible = locationDetected && latitude != null && longitude != null,
                        enter = fadeIn(tween(260)) + expandVertically(tween(260)),
                        exit = fadeOut(tween(260)) + shrinkVertically(tween(260))
                    ) {
                        CoordinatesCard(
                            latitude = latitude ?: 0.0,
                            longitude = longitude ?: 0.0,
                            palette = palette
                        )
                    }

                    SectionTitle(title = "Place", accent = palette.signalBlue)
                    PremiumTextField(
                        value = locationName,
                        onValueChange = { locationName = it },
                        label = "Place name *",
                        placeholder = "e.g., Home, Office, Campus",
                        leadingIcon = Icons.Outlined.Edit,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
                    )
                    PremiumTextField(
                        value = locationAddress,
                        onValueChange = { locationAddress = it },
                        label = "Address",
                        placeholder = "Street address or area",
                        leadingIcon = Icons.Outlined.LocationOn,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
                    )

                    SectionTitle(title = "Location coordinates (optional)", accent = palette.signalTeal)
                    ManualCoordinatesEntry(
                        latitude = latitude,
                        longitude = longitude,
                        onLatitudeChange = {
                            latitude = it
                            if (it != null) locationDetected = true
                        },
                        onLongitudeChange = {
                            longitude = it
                            if (it != null) locationDetected = true
                        }
                    )

                    SectionTitle(title = "Icon", accent = palette.signalBlue)
                    LocationIconSelector(
                        selectedIcon = selectedIcon,
                        onIconSelected = { selectedIcon = it },
                        showAll = showIconPicker,
                        onToggleShowAll = { showIconPicker = !showIconPicker },
                        palette = palette
                    )

                    SectionTitle(title = "Geofence radius", accent = palette.signalTeal)
                    RadiusSelector(
                        radius = radiusInMeters,
                        isActive = isActive,
                        palette = palette,
                        onRadiusChange = { radiusInMeters = it }
                    )

                    ActiveToggleCard(
                        isActive = isActive,
                        palette = palette,
                        onToggle = { isActive = it }
                    )

                    Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 22.dp)) {
                        PremiumButton(
                            text = if (isSaving) "Saving..." else "Save place",
                            onClick = { saveLocation() },
                            enabled = canSave,
                            icon = Icons.Rounded.Check,
                            isLoading = isSaving
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        SecondaryButton(
                            text = "Cancel",
                            onClick = onNavigateBack,
                            icon = Icons.Outlined.Close
                        )
                    }

                    Spacer(modifier = Modifier.height(24.dp))
                }
            }
        }
    }
}

@Composable
private fun CurrentLocationCard(
    isDetecting: Boolean,
    locationDetected: Boolean,
    locationUnavailable: Boolean,
    statusMessage: String?,
    palette: SignalPalette,
    onDetectLocation: () -> Unit
) {
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 10.dp)
            .clip(shape)
            .background(palette.surface)
            .border(
                width = 1.dp,
                brush = Brush.horizontalGradient(
                    listOf(palette.signalBlue.copy(alpha = 0.35f), palette.signalTeal.copy(alpha = 0.35f))
                ),
                shape = shape
            )
            .clickable(enabled = !isDetecting, onClick = onDetectLocation)
            .padding(18.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.signalBlue.copy(alpha = if (palette.isDark) 0.18f else 0.10f)),
                contentAlignment = Alignment.Center
            ) {
                if (isDetecting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        color = palette.signalBlue,
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(
                        imageVector = if (locationDetected) Icons.Outlined.GpsFixed else Icons.Outlined.MyLocation,
                        contentDescription = null,
                        tint = if (locationDetected) palette.signalTeal else palette.signalBlue,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (locationDetected) "Location" else "Use current location",
                    style = ExitSenseTypography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = when {
                        isDetecting -> "Finding your current location..."
                        !statusMessage.isNullOrBlank() -> statusMessage
                        locationDetected -> "Location ready"
                        else -> "Tap to fetch your current address"
                    },
                    style = ExitSenseTypography.bodySmall,
                    color = if (locationUnavailable) MaterialTheme.colorScheme.error else palette.textSecondary,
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
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = if (locationDetected) "Refresh" else "Use GPS",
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
private fun CoordinatesCard(
    latitude: Double,
    longitude: Double,
    palette: SignalPalette
) {
    PremiumCard(
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
        cornerRadius = 16.dp,
        contentPadding = 16.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "Latitude",
                    style = ExitSenseTypography.labelSmall,
                    color = palette.textSecondary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = String.format(Locale.US, "%.6f", latitude),
                    style = ExitSenseTypography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.signalBlue
                )
            }

            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(36.dp)
                    .background(palette.border)
            )

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "Longitude",
                    style = ExitSenseTypography.labelSmall,
                    color = palette.textSecondary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = String.format(Locale.US, "%.6f", longitude),
                    style = ExitSenseTypography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.signalTeal
                )
            }
        }
    }
}

@Composable
private fun ManualCoordinatesEntry(
    latitude: Double?,
    longitude: Double?,
    onLatitudeChange: (Double?) -> Unit,
    onLongitudeChange: (Double?) -> Unit
) {
    var latText by remember(latitude) { mutableStateOf(latitude?.toString() ?: "") }
    var lngText by remember(longitude) { mutableStateOf(longitude?.toString() ?: "") }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        PremiumTextField(
            value = latText,
            onValueChange = {
                latText = it
                onLatitudeChange(it.toDoubleOrNull())
            },
            label = "Latitude",
            placeholder = "e.g., 28.6139",
            modifier = Modifier.weight(1f)
        )

        PremiumTextField(
            value = lngText,
            onValueChange = {
                lngText = it
                onLongitudeChange(it.toDoubleOrNull())
            },
            label = "Longitude",
            placeholder = "e.g., 77.2090",
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun SectionTitle(title: String, accent: Color) {
    ExitSenseSectionLabel(
        text = title,
        accent = accent,
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp)
    )
}

@Composable
private fun LocationIconSelector(
    selectedIcon: LocationIcon,
    onIconSelected: (LocationIcon) -> Unit,
    showAll: Boolean,
    onToggleShowAll: () -> Unit,
    palette: SignalPalette
) {
    val allIcons = LocationIcon.entries
    val displayedIcons = if (showAll) allIcons else allIcons.take(8)
    val rows = (displayedIcons.size + 3) / 4
    val gridHeight = (rows * 88).dp

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(palette.surfaceSubtle.copy(alpha = if (palette.isDark) 0.55f else 0.70f))
            .padding(14.dp)
    ) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            modifier = Modifier
                .fillMaxWidth()
                .height(gridHeight),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            userScrollEnabled = false
        ) {
            items(displayedIcons) { icon ->
                LocationIconItemWithLabel(
                    icon = icon,
                    isSelected = selectedIcon == icon,
                    palette = palette,
                    onClick = { onIconSelected(icon) },
                    modifier = Modifier.animateItem()
                )
            }
        }

        ExitSenseDivider(modifier = Modifier.padding(vertical = 10.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(palette.surface)
                .clickable(onClick = onToggleShowAll)
                .padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (showAll) "Show less" else "Show all icons (${allIcons.size})",
                style = ExitSenseTypography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = palette.signalTeal
            )
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = if (showAll) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = null,
                tint = palette.signalTeal,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun LocationIconItemWithLabel(
    icon: LocationIcon,
    isSelected: Boolean,
    palette: SignalPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scale by animateFloatAsState(
        targetValue = if (isSelected) 1.04f else 1f,
        animationSpec = tween(140),
        label = "icon_scale"
    )

    val backgroundColor = if (isSelected) palette.signalTeal else palette.surfaceSubtle
    val iconColor = if (isSelected) Color.White else palette.textSecondary
    val borderColor = if (isSelected) palette.signalTeal else palette.border
    val textColor = if (isSelected) palette.signalTeal else palette.textSecondary

    Column(
        modifier = modifier
            .scale(scale)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(backgroundColor)
                .border(1.dp, borderColor, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon.icon,
                contentDescription = icon.label,
                tint = iconColor,
                modifier = Modifier.size(22.dp)
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = icon.label,
            style = ExitSenseTypography.labelSmall,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(60.dp)
        )
    }
}

@Composable
private fun RadiusSelector(
    radius: Float,
    isActive: Boolean,
    palette: SignalPalette,
    onRadiusChange: (Float) -> Unit
) {
    PremiumCard(
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
        cornerRadius = 20.dp,
        contentPadding = 18.dp
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    GeofenceSignalGraphic(
                        radiusMeters = radius,
                        isActive = isActive,
                        modifier = Modifier.size(54.dp)
                    )

                    Spacer(modifier = Modifier.width(12.dp))

                    Column {
                        Text(
                            text = "Alert radius",
                            style = ExitSenseTypography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textPrimary
                        )
                        Text(
                            text = "Trigger reminders within this distance",
                            style = ExitSenseTypography.bodySmall,
                            color = palette.textSecondary
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.signalBlue.copy(alpha = if (palette.isDark) 0.18f else 0.10f))
                        .border(1.dp, palette.signalBlue.copy(alpha = 0.25f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "${radius.toInt()}m",
                        style = ExitSenseTypography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = palette.signalBlue
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Slider(
                value = radius,
                onValueChange = onRadiusChange,
                valueRange = 25f..500f,
                steps = 18,
                colors = SliderDefaults.colors(
                    thumbColor = palette.signalBlue,
                    activeTrackColor = palette.signalBlue,
                    inactiveTrackColor = palette.border
                )
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "25m",
                    style = ExitSenseTypography.labelSmall,
                    color = palette.textSecondary
                )
                Text(
                    text = "500m",
                    style = ExitSenseTypography.labelSmall,
                    color = palette.textSecondary
                )
            }
        }
    }
}

@Composable
private fun ActiveToggleCard(
    isActive: Boolean,
    palette: SignalPalette,
    onToggle: (Boolean) -> Unit
) {
    PremiumCard(
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
        cornerRadius = 20.dp,
        contentPadding = 18.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.signalTeal.copy(alpha = if (palette.isDark) 0.18f else 0.10f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.LocationOn,
                        contentDescription = null,
                        tint = palette.signalTeal,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column {
                    Text(
                        text = "Active place",
                        style = ExitSenseTypography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary
                    )
                    Text(
                        text = if (isActive) "Leave-behind reminders enabled" else "Reminders paused",
                        style = ExitSenseTypography.bodySmall,
                        color = if (isActive) palette.signalTeal else palette.textSecondary
                    )
                }
            }

            PremiumToggle(
                isChecked = isActive,
                onCheckedChange = onToggle
            )
        }
    }
}

@SuppressLint("MissingPermission")
private fun detectCurrentLocation(
    context: Context,
    onLocationDetected: (Double, Double, String?) -> Unit,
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

            val resolvedAddress = try {
                val geocoder = Geocoder(context, Locale.getDefault())
                @Suppress("DEPRECATION")
                val addresses = geocoder.getFromLocation(latitude, longitude, 1)
                addresses?.firstOrNull()?.getAddressLine(0)?.takeIf { it.isNotBlank() }
            } catch (_: Exception) {
                null
            }
            onLocationDetected(latitude, longitude, resolvedAddress)
        } else {
            onError("Could not detect current location.")
        }
    }.addOnFailureListener { exception ->
        onError("Location unavailable: ${exception.message ?: "check GPS settings"}")
    }
}
