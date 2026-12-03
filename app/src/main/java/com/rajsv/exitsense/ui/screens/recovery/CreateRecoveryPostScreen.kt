package com.rajsv.exitsense.ui.screens.recovery

import android.Manifest
import android.annotation.SuppressLint
import android.app.DatePickerDialog
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddAPhoto
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.rounded.Check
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.rajsv.exitsense.data.model.recovery.PostType
import com.rajsv.exitsense.ui.components.ExitSenseSectionLabel
import com.rajsv.exitsense.ui.components.ExitSenseTopBar
import com.rajsv.exitsense.ui.components.PremiumButton
import com.rajsv.exitsense.ui.components.PremiumCard
import com.rajsv.exitsense.ui.components.PremiumChip
import com.rajsv.exitsense.ui.components.PremiumTextField
import com.rajsv.exitsense.ui.components.SecondaryButton
import com.rajsv.exitsense.ui.components.SignalPalette
import com.rajsv.exitsense.ui.components.TimePickerDialog
import com.rajsv.exitsense.ui.components.rememberSignalPalette
import com.rajsv.exitsense.ui.theme.AccentPrimary
import com.rajsv.exitsense.ui.theme.AccentTertiary
import com.rajsv.exitsense.ui.theme.ExitSenseTypography
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreateRecoveryPostScreen(
    postId: String? = null,
    onNavigateBack: () -> Unit,
    onPostSaved: (String) -> Unit,
    createViewModel: CreatePostViewModel = viewModel(),
    identityViewModel: RecoveryIdentityViewModel = viewModel()
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colorScheme = MaterialTheme.colorScheme
    val palette = rememberSignalPalette()
    val uiState by createViewModel.uiState.collectAsState()

    var showTimePicker by remember { mutableStateOf(false) }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val granted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            scope.launch {
                detectApproximateArea(context, createViewModel)
            }
        } else {
            createViewModel.onAreaDetectionFailed(
                "Location permission denied. You can type an approximate area name manually."
            )
        }
    }

    LaunchedEffect(uiState.savedPostId) {
        val savedId = uiState.savedPostId
        if (!savedId.isNullOrBlank()) {
            val toastText = if (uiState.isEditMode) "Post updated" else "Post published to Recovery Network"
            Toast.makeText(context, toastText, Toast.LENGTH_SHORT).show()
            onPostSaved(savedId)
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            ExitSenseTopBar(
                eyebrow = if (postId.isNullOrBlank()) "Community Report" else "Update Report",
                title = if (postId.isNullOrBlank()) "Report Lost / Found" else "Edit Post",
                subtitle = "Only approximate area & masked Public ID are shared",
                onBack = onNavigateBack
            )
        },
        containerColor = colorScheme.background
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .consumeWindowInsets(paddingValues)
                .imePadding()
        ) {
            RecoveryAuthGate(
                onNavigateBack = onNavigateBack,
                identityViewModel = identityViewModel
            ) { identity ->
                LaunchedEffect(identity.uid, postId) {
                    createViewModel.observeSavedPlaces(context)
                    createViewModel.loadPostForEdit(postId, identity.uid)
                }

                if (uiState.isLoadingInitial) {
                    RecoveryLoadingState(message = "Loading post details...")
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        if (!uiState.errorMessage.isNullOrBlank()) {
                            RecoveryErrorBanner(
                                message = uiState.errorMessage!!,
                                isOffline = uiState.isOfflineError
                            )
                        }

                        // 1. Distinct LOST / FOUND Selector
                        Column {
                            ExitSenseSectionLabel(text = "Report Type", accent = palette.signalBlue)
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                PostTypeOptionCard(
                                    label = "Lost Item",
                                    subtitle = "I lost this",
                                    isSelected = uiState.postType == PostType.LOST,
                                    accent = colorScheme.error,
                                    palette = palette,
                                    onClick = { createViewModel.onPostTypeSelected(PostType.LOST) },
                                    modifier = Modifier.weight(1f)
                                )
                                PostTypeOptionCard(
                                    label = "Found Item",
                                    subtitle = "I found this",
                                    isSelected = uiState.postType == PostType.FOUND,
                                    accent = palette.signalTeal,
                                    palette = palette,
                                    onClick = { createViewModel.onPostTypeSelected(PostType.FOUND) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (uiState.isEditMode) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Post type cannot be changed after publishing.",
                                    style = ExitSenseTypography.caption,
                                    color = palette.textSecondary,
                                    modifier = Modifier.padding(start = 4.dp)
                                )
                            }
                        }

                        // 2. Title & Description
                        PremiumTextField(
                            value = uiState.title,
                            onValueChange = createViewModel::onTitleChanged,
                            label = "Item Title *",
                            placeholder = "e.g., Black Leather Wallet, Silver Keys",
                            isError = uiState.titleError != null,
                            errorMessage = uiState.titleError,
                            imeAction = ImeAction.Next
                        )

                        PremiumTextField(
                            value = uiState.description,
                            onValueChange = createViewModel::onDescriptionChanged,
                            label = "Description",
                            placeholder = "Color, distinctive marks, or handover notes (avoid personal PII)",
                            singleLine = false,
                            maxLines = 4,
                            imeAction = ImeAction.Default
                        )

                        // 3. Category Selection
                        Column {
                            ExitSenseSectionLabel(text = "Category *", accent = palette.signalTeal)
                            Spacer(modifier = Modifier.height(8.dp))
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                RecoveryCategories.items.forEach { category ->
                                    PremiumChip(
                                        text = category,
                                        isSelected = uiState.category == category,
                                        onClick = { createViewModel.onCategorySelected(category) }
                                    )
                                }
                            }
                            if (uiState.categoryError != null) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = uiState.categoryError!!,
                                    style = ExitSenseTypography.bodySmall,
                                    color = colorScheme.error
                                )
                            }
                        }

                        // 4. Approximate Location Picker
                        PremiumCard(contentPadding = 16.dp) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Outlined.Place,
                                        contentDescription = null,
                                        tint = AccentPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Approximate Location",
                                        style = ExitSenseTypography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.textPrimary
                                    )
                                }

                                PremiumTextField(
                                    value = uiState.locationDisplayName,
                                    onValueChange = createViewModel::onLocationDisplayNameChanged,
                                    placeholder = "e.g., Central Station, Downtown Square",
                                    leadingIcon = Icons.Outlined.Place,
                                    isError = uiState.locationError != null,
                                    errorMessage = uiState.locationError,
                                    imeAction = ImeAction.Done
                                )

                                SecondaryButton(
                                    text = if (uiState.isDetectingArea) "Detecting Area..." else "Use Current Area",
                                    icon = Icons.Outlined.MyLocation,
                                    enabled = !uiState.isDetectingArea,
                                    onClick = {
                                        val fineOk = ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.ACCESS_FINE_LOCATION
                                        ) == PackageManager.PERMISSION_GRANTED
                                        val coarseOk = ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.ACCESS_COARSE_LOCATION
                                        ) == PackageManager.PERMISSION_GRANTED
                                        if (fineOk || coarseOk) {
                                            scope.launch {
                                                detectApproximateArea(context, createViewModel)
                                            }
                                        } else {
                                            locationPermissionLauncher.launch(
                                                arrayOf(
                                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                                )
                                            )
                                        }
                                    }
                                )

                                if (uiState.savedPlaces.isNotEmpty()) {
                                    Text(
                                        text = "Or choose from your saved places:",
                                        style = ExitSenseTypography.caption,
                                        color = palette.textSecondary
                                    )
                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        uiState.savedPlaces.forEach { place ->
                                            PremiumChip(
                                                text = place.name,
                                                isSelected = uiState.locationDisplayName.equals(
                                                    place.name,
                                                    ignoreCase = true
                                                ),
                                                onClick = { createViewModel.onSavedPlaceSelected(place) }
                                            )
                                        }
                                    }
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(AccentTertiary.copy(alpha = if (palette.isDark) 0.12f else 0.08f))
                                        .border(1.dp, AccentTertiary.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
                                        .padding(11.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Shield,
                                        contentDescription = null,
                                        tint = AccentTertiary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Only a rounded approximate area (~1 km) is stored; precise GPS coordinates are never shown.",
                                        style = ExitSenseTypography.caption,
                                        color = palette.textSecondary
                                    )
                                }
                            }
                        }

                        // 5. Event Date & Time
                        PremiumCard(contentPadding = 16.dp) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "When was it ${if (uiState.postType == PostType.LOST) "lost" else "found"}?",
                                    style = ExitSenseTypography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.textPrimary
                                )

                                Text(
                                    text = formatRecoveryTimestamp(uiState.eventTimeMs),
                                    style = ExitSenseTypography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.signalBlue
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    SecondaryButton(
                                        text = "Change Date",
                                        icon = Icons.Outlined.CalendarToday,
                                        onClick = {
                                            val cal = Calendar.getInstance().apply {
                                                timeInMillis = uiState.eventTimeMs
                                            }
                                            DatePickerDialog(
                                                context,
                                                { _, year, month, day ->
                                                    val updated = Calendar.getInstance().apply {
                                                        timeInMillis = uiState.eventTimeMs
                                                        set(year, month, day)
                                                    }
                                                    createViewModel.onEventTimeSelected(updated.timeInMillis)
                                                },
                                                cal.get(Calendar.YEAR),
                                                cal.get(Calendar.MONTH),
                                                cal.get(Calendar.DAY_OF_MONTH)
                                            ).apply {
                                                datePicker.maxDate = System.currentTimeMillis()
                                            }.show()
                                        },
                                        modifier = Modifier.weight(1f)
                                    )

                                    SecondaryButton(
                                        text = "Change Time",
                                        icon = Icons.Outlined.Schedule,
                                        onClick = { showTimePicker = true },
                                        modifier = Modifier.weight(1f)
                                    )
                                }

                                if (uiState.eventTimeError != null) {
                                    Text(
                                        text = uiState.eventTimeError!!,
                                        style = ExitSenseTypography.bodySmall,
                                        color = colorScheme.error
                                    )
                                }
                            }
                        }

                        // 6. Deferred Photo Notice (clearly labeled as unavailable, non-clickable)
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            color = palette.surfaceSubtle,
                            border = BorderStroke(1.dp, palette.border)
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.AddAPhoto,
                                    contentDescription = null,
                                    tint = palette.textMuted,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = "Item Photograph (Not Available)",
                                        style = ExitSenseTypography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.textSecondary
                                    )
                                    Text(
                                        text = "Photo uploads are currently disabled until cloud media storage is provisioned.",
                                        style = ExitSenseTypography.caption,
                                        color = palette.textMuted
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        // 7. Submit Button
                        PremiumButton(
                            text = if (uiState.isEditMode) "Save Changes" else "Publish Post",
                            icon = Icons.Rounded.Check,
                            isLoading = uiState.isSaving,
                            enabled = !uiState.isSaving,
                            onClick = { createViewModel.submitPost(identity) }
                        )

                        Spacer(modifier = Modifier.height(24.dp))
                    }
                }
            }
        }
    }

    if (showTimePicker) {
        val cal = Calendar.getInstance().apply { timeInMillis = uiState.eventTimeMs }
        TimePickerDialog(
            initialHour = cal.get(Calendar.HOUR_OF_DAY),
            initialMinute = cal.get(Calendar.MINUTE),
            onDismiss = { showTimePicker = false },
            onTimeSelected = { hour12, minute, amPm ->
                val hour24 = when {
                    amPm == "AM" && hour12 == 12 -> 0
                    amPm == "PM" && hour12 != 12 -> hour12 + 12
                    else -> hour12
                }
                val updated = Calendar.getInstance().apply {
                    timeInMillis = uiState.eventTimeMs
                    set(Calendar.HOUR_OF_DAY, hour24)
                    set(Calendar.MINUTE, minute)
                    set(Calendar.SECOND, 0)
                }
                createViewModel.onEventTimeSelected(updated.timeInMillis)
                showTimePicker = false
            }
        )
    }
}

@Composable
private fun PostTypeOptionCard(
    label: String,
    subtitle: String,
    isSelected: Boolean,
    accent: androidx.compose.ui.graphics.Color,
    palette: SignalPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = if (isSelected) accent.copy(alpha = if (palette.isDark) 0.16f else 0.09f) else palette.surface
    val border = if (isSelected) accent else palette.border

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .border(if (isSelected) 1.5.dp else 1.dp, border, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Text(
            text = label,
            style = ExitSenseTypography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (isSelected) accent else palette.textPrimary
        )
        Text(
            text = subtitle,
            style = ExitSenseTypography.caption,
            color = palette.textSecondary
        )
    }
}

@SuppressLint("MissingPermission")
private suspend fun detectApproximateArea(
    context: Context,
    viewModel: CreatePostViewModel
) {
    viewModel.onAreaDetectionStarted()
    try {
        val client = LocationServices.getFusedLocationProviderClient(context)
        val tokenSource = CancellationTokenSource()
        val loc = client.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, tokenSource.token)
            .await() ?: client.lastLocation.await()

        if (loc == null) {
            viewModel.onAreaDetectionFailed(
                "Could not determine current area. Enter an approximate neighborhood manually."
            )
            return
        }

        val areaLabel = withContext(Dispatchers.IO) {
            runCatching {
                @Suppress("DEPRECATION")
                val addresses = Geocoder(context, Locale.getDefault())
                    .getFromLocation(loc.latitude, loc.longitude, 1)
                val first = addresses?.firstOrNull()
                listOfNotNull(
                    first?.subLocality?.takeIf { it.isNotBlank() },
                    first?.locality?.takeIf { it.isNotBlank() },
                    first?.adminArea?.takeIf { it.isNotBlank() }
                ).distinct().take(2).joinToString(", ")
            }.getOrNull().orEmpty().ifBlank { "Current Neighborhood" }
        }

        viewModel.onAreaDetected(
            latitude = loc.latitude,
            longitude = loc.longitude,
            areaName = areaLabel
        )
    } catch (e: Exception) {
        viewModel.onAreaDetectionFailed(
            "Unable to fetch approximate area. Please enter the area name manually."
        )
    }
}
