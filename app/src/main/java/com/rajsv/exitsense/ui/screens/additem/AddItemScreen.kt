package com.rajsv.exitsense.ui.screens.additem

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ExitToApp
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.BatteryAlert
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.WbCloudy
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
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
import com.rajsv.exitsense.data.model.DayOfWeek
import com.rajsv.exitsense.data.model.ImportanceLevel
import com.rajsv.exitsense.data.model.ItemIcon
import com.rajsv.exitsense.data.model.Location
import com.rajsv.exitsense.data.model.ReminderCondition
import com.rajsv.exitsense.data.model.ReminderItem
import com.rajsv.exitsense.data.repository.ItemsRepository
import com.rajsv.exitsense.data.repository.LocationsRepository
import com.rajsv.exitsense.ui.components.CompactLocationCard
import com.rajsv.exitsense.ui.components.DayChip
import com.rajsv.exitsense.ui.components.ExitSenseDivider
import com.rajsv.exitsense.ui.components.ExitSenseSectionLabel
import com.rajsv.exitsense.ui.components.ExitSenseTopBar
import com.rajsv.exitsense.ui.components.ImportanceSelector
import com.rajsv.exitsense.ui.components.PremiumButton
import com.rajsv.exitsense.ui.components.PremiumCard
import com.rajsv.exitsense.ui.components.PremiumChip
import com.rajsv.exitsense.ui.components.PremiumTextField
import com.rajsv.exitsense.ui.components.SecondaryButton
import com.rajsv.exitsense.ui.components.SignalPalette
import com.rajsv.exitsense.ui.components.TimePickerDialog
import com.rajsv.exitsense.ui.components.rememberPrefersReducedMotion
import com.rajsv.exitsense.ui.components.rememberSignalPalette
import com.rajsv.exitsense.ui.theme.ExitSenseTypography
import com.rajsv.exitsense.ui.theme.GradientEnd
import com.rajsv.exitsense.ui.theme.GradientStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.UUID

@Composable
fun AddItemScreen(
    onNavigateBack: () -> Unit,
    onItemAdded: () -> Unit,
    initialName: String = "",
    editItemId: String? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val reducedMotion = rememberPrefersReducedMotion()
    val palette = rememberSignalPalette()

    var showContent by remember(reducedMotion) { mutableStateOf(reducedMotion) }
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }

    // Get saved items and locations from repository
    val savedItems by ItemsRepository.getItems(context).collectAsState(initial = emptyList())
    val savedLocations by LocationsRepository.getLocations(context).collectAsState(initial = emptyList())

    val isEditMode = !editItemId.isNullOrBlank()
    val existingItem = remember(savedItems, editItemId) {
        if (!editItemId.isNullOrBlank()) savedItems.firstOrNull { it.id == editItemId } else null
    }

    val cleanInitial = remember(initialName) {
        if (initialName.isNotBlank() && !initialName.startsWith("{") && !initialName.endsWith("}")) {
            com.rajsv.exitsense.data.assistant.AssistantTools.normalizeCanonicalItem(initialName)
        } else {
            Pair("", ItemIcon.OTHER)
        }
    }

    // Form states
    var itemName by remember(initialName) { mutableStateOf(cleanInitial.first) }
    var selectedIcon by remember(initialName) { mutableStateOf(cleanInitial.second) }
    var selectedLocation by remember { mutableStateOf<Location?>(null) }
    val selectedDays = remember { mutableStateListOf<DayOfWeek>() }
    var reminderTime by remember { mutableStateOf("") }
    var selectedCondition by remember { mutableStateOf(ReminderCondition.LEAVING_LOCATION) }
    var importanceLevel by remember { mutableIntStateOf(1) }

    var isInitializedFromExisting by remember { mutableStateOf(false) }

    LaunchedEffect(existingItem, savedLocations) {
        if (existingItem != null && !isInitializedFromExisting) {
            itemName = existingItem.name
            selectedIcon = existingItem.icon
            selectedLocation = savedLocations.firstOrNull { it.id == existingItem.locationId }
            selectedDays.clear()
            selectedDays.addAll(existingItem.daysNeeded)
            reminderTime = existingItem.reminderTime ?: ""
            selectedCondition = existingItem.condition
            importanceLevel = ImportanceLevel.entries.indexOf(existingItem.importance).coerceAtLeast(0)
            isInitializedFromExisting = true
        }
    }

    var showIconPicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }

    val days = DayOfWeek.entries
    val conditions = ReminderCondition.entries

    LaunchedEffect(reducedMotion) {
        if (!reducedMotion) {
            delay(60)
            showContent = true
        }
    }

    // Delete Confirmation Dialog
    if (showDeleteConfirmDialog && existingItem != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmDialog = false },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Text(
                    text = "Delete Item",
                    style = ExitSenseTypography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Text(
                    text = "Are you sure you want to delete '${existingItem.name}'? This action cannot be undone.",
                    style = ExitSenseTypography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirmDialog = false
                        scope.launch {
                            ItemsRepository.deleteItem(context, existingItem.id)
                            Toast.makeText(context, "Item '${existingItem.name}' deleted", Toast.LENGTH_SHORT).show()
                            onNavigateBack()
                        }
                    }
                ) {
                    Text(
                        text = "Delete",
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirmDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Time Picker Dialog
    if (showTimePicker) {
        TimePickerDialog(
            initialHour = 8,
            initialMinute = 30,
            onDismiss = { showTimePicker = false },
            onTimeSelected = { hour, minute, amPm ->
                reminderTime = String.format("%02d:%02d %s", hour, minute, amPm)
                showTimePicker = false
            }
        )
    }

    val canSave = itemName.isNotBlank() && !itemName.trim().startsWith("{") && !isSaving

    val handleSave = {
        val trimmedName = itemName.trim()
        if (trimmedName.isNotBlank() && !trimmedName.startsWith("{") && !isSaving) {
            isSaving = true
            scope.launch {
                val (canonicalName, iconFromType) = com.rajsv.exitsense.data.assistant.AssistantTools.normalizeCanonicalItem(trimmedName)
                val finalName = if (canonicalName.isNotBlank()) canonicalName else trimmedName
                val finalIcon = if (selectedIcon != ItemIcon.OTHER) selectedIcon else iconFromType

                if (isEditMode && existingItem != null) {
                    val updated = existingItem.copy(
                        name = finalName,
                        icon = finalIcon,
                        locationId = selectedLocation?.id,
                        locationName = selectedLocation?.name,
                        daysNeeded = selectedDays.toList(),
                        reminderTime = reminderTime.takeIf { it.isNotEmpty() },
                        condition = selectedCondition,
                        importance = ImportanceLevel.entries[importanceLevel]
                    )
                    ItemsRepository.updateItem(context, updated)
                    Toast.makeText(context, "Item '$finalName' updated!", Toast.LENGTH_SHORT).show()
                } else {
                    val newItem = ReminderItem(
                        id = UUID.randomUUID().toString(),
                        name = finalName,
                        icon = finalIcon,
                        locationId = selectedLocation?.id,
                        locationName = selectedLocation?.name,
                        daysNeeded = selectedDays.toList(),
                        reminderTime = reminderTime.takeIf { it.isNotEmpty() },
                        condition = selectedCondition,
                        importance = ImportanceLevel.entries[importanceLevel],
                        isActive = true,
                        createdAt = System.currentTimeMillis()
                    )
                    ItemsRepository.addItem(context, newItem)
                    Toast.makeText(context, "Item '$finalName' added!", Toast.LENGTH_SHORT).show()
                }
                onItemAdded()
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            ExitSenseTopBar(
                title = if (isEditMode) "Edit item" else "Add new item",
                onBack = onNavigateBack,
                trailing = {
                    if (canSave) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(Brush.horizontalGradient(listOf(GradientStart, GradientEnd)))
                                .clickable(onClick = handleSave)
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (isEditMode) "Update" else "Save",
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
                    Spacer(modifier = Modifier.height(10.dp))

                    PremiumTextField(
                        value = itemName,
                        onValueChange = { itemName = it },
                        label = "Item name *",
                        placeholder = "e.g., ID Card, Laptop, Keys...",
                        leadingIcon = Icons.Outlined.Edit,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    IconSelector(
                        selectedIcon = selectedIcon,
                        onIconSelected = { selectedIcon = it },
                        showAll = showIconPicker,
                        onToggleShowAll = { showIconPicker = !showIconPicker },
                        palette = palette
                    )

                    SectionTitle(title = "Place association", accent = palette.signalTeal)
                    if (savedLocations.isEmpty()) {
                        NoLocationsMessage(palette = palette)
                    } else {
                        LocationSelector(
                            locations = savedLocations,
                            selectedLocation = selectedLocation,
                            onLocationSelected = { selectedLocation = it }
                        )
                    }

                    SectionTitle(title = "Days needed (optional)", accent = palette.signalBlue)
                    DaysSelector(
                        days = days,
                        selectedDays = selectedDays,
                        onDayToggle = { day ->
                            if (selectedDays.contains(day)) {
                                selectedDays.remove(day)
                            } else {
                                selectedDays.add(day)
                            }
                        }
                    )

                    SectionTitle(title = "Remind me when", accent = palette.signalTeal)
                    ConditionSelector(
                        conditions = conditions,
                        selectedCondition = selectedCondition,
                        onConditionSelected = { selectedCondition = it }
                    )

                    AnimatedVisibility(
                        visible = selectedCondition == ReminderCondition.TIME_BASED,
                        enter = fadeIn(tween(260)) + expandVertically(tween(260)),
                        exit = fadeOut(tween(260)) + shrinkVertically(tween(260))
                    ) {
                        TimeSelector(
                            selectedTime = reminderTime,
                            onTimeClick = { showTimePicker = true },
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                        )
                    }

                    SectionTitle(title = "Importance level", accent = palette.signalBlue)
                    ImportanceSelector(
                        selectedLevel = importanceLevel,
                        onLevelSelected = { importanceLevel = it },
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
                    )

                    Column(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 22.dp)
                    ) {
                        PremiumButton(
                            text = if (isSaving) "Saving..." else if (isEditMode) "Save changes" else "Add item",
                            onClick = handleSave,
                            enabled = canSave,
                            icon = Icons.Rounded.Check,
                            isLoading = isSaving
                        )

                        if (isEditMode && existingItem != null) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.error.copy(alpha = 0.08f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.3f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { showDeleteConfirmDialog = true }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Delete,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Delete item",
                                        style = ExitSenseTypography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }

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
private fun SectionTitle(title: String, accent: Color) {
    ExitSenseSectionLabel(
        text = title,
        accent = accent,
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp)
    )
}

@Composable
private fun IconSelector(
    selectedIcon: ItemIcon,
    onIconSelected: (ItemIcon) -> Unit,
    showAll: Boolean,
    onToggleShowAll: () -> Unit,
    palette: SignalPalette
) {
    val allIcons = ItemIcon.entries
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
                IconItemWithLabel(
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
                color = palette.signalBlue
            )
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = if (showAll) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = null,
                tint = palette.signalBlue,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun IconItemWithLabel(
    icon: ItemIcon,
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

    val backgroundColor = if (isSelected) palette.signalBlue else palette.surfaceSubtle
    val iconColor = if (isSelected) Color.White else palette.textSecondary
    val borderColor = if (isSelected) palette.signalBlue else palette.border
    val textColor = if (isSelected) palette.signalBlue else palette.textSecondary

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
private fun NoLocationsMessage(palette: SignalPalette) {
    PremiumCard(
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
        cornerRadius = 16.dp,
        contentPadding = 16.dp
    ) {
        Text(
            text = "No places saved yet. Add places in the Places tab to link reminders by location.",
            style = ExitSenseTypography.bodyMedium,
            color = palette.textSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LocationSelector(
    locations: List<Location>,
    selectedLocation: Location?,
    onLocationSelected: (Location?) -> Unit
) {
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        PremiumChip(
            text = "None",
            isSelected = selectedLocation == null,
            onClick = { onLocationSelected(null) },
            icon = Icons.Outlined.Close
        )

        locations.forEach { location ->
            CompactLocationCard(
                location = location,
                isSelected = selectedLocation?.id == location.id,
                onClick = { onLocationSelected(location) }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DaysSelector(
    days: List<DayOfWeek>,
    selectedDays: List<DayOfWeek>,
    onDayToggle: (DayOfWeek) -> Unit
) {
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        days.forEach { day ->
            DayChip(
                day = day.shortName,
                isSelected = selectedDays.contains(day),
                onClick = { onDayToggle(day) }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConditionSelector(
    conditions: List<ReminderCondition>,
    selectedCondition: ReminderCondition,
    onConditionSelected: (ReminderCondition) -> Unit
) {
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        conditions.forEach { condition ->
            PremiumChip(
                text = condition.label,
                isSelected = selectedCondition == condition,
                onClick = { onConditionSelected(condition) },
                icon = when (condition) {
                    ReminderCondition.LEAVING_LOCATION -> Icons.AutoMirrored.Outlined.ExitToApp
                    ReminderCondition.TIME_BASED -> Icons.Outlined.Schedule
                    ReminderCondition.LOW_BATTERY -> Icons.Outlined.BatteryAlert
                    ReminderCondition.WEATHER_BASED -> Icons.Outlined.WbCloudy
                    ReminderCondition.ALWAYS -> Icons.Outlined.NotificationsActive
                }
            )
        }
    }
}

@Composable
private fun TimeSelector(
    selectedTime: String,
    onTimeClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    PremiumCard(
        modifier = modifier,
        onClick = onTimeClick,
        cornerRadius = 16.dp,
        contentPadding = 16.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.AccessTime,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(22.dp)
                )
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Reminder time",
                    style = ExitSenseTypography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground
                )

                Text(
                    text = if (selectedTime.isNotEmpty()) selectedTime else "Tap to select time",
                    style = ExitSenseTypography.bodySmall,
                    color = if (selectedTime.isNotEmpty()) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f))
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(
                    text = if (selectedTime.isNotEmpty()) "Change" else "Set",
                    style = ExitSenseTypography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
        }
    }
}
