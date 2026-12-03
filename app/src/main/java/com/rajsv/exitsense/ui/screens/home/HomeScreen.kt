package com.rajsv.exitsense.ui.screens.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.EaseOutQuart
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.FabPosition
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.rajsv.exitsense.data.model.ImportanceLevel
import com.rajsv.exitsense.data.repository.HistoryRepository
import com.rajsv.exitsense.data.repository.ItemsRepository
import com.rajsv.exitsense.data.repository.safety.SafetyZonesRepository
import com.rajsv.exitsense.navigation.Screen
import com.rajsv.exitsense.service.safety.SafetyScoreCalculator
import com.rajsv.exitsense.ui.components.AmbientHeaderGlow
import com.rajsv.exitsense.ui.components.BottomNavBar
import com.rajsv.exitsense.ui.components.ExitSenseDivider
import com.rajsv.exitsense.ui.components.PremiumFAB
import com.rajsv.exitsense.ui.components.rememberPrefersReducedMotion
import com.rajsv.exitsense.ui.components.rememberSignalPalette
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

@Composable
fun HomeScreen(
    navController: NavController
) {
    val context = LocalContext.current
    val reducedMotion = rememberPrefersReducedMotion()
    var showContent by remember(reducedMotion) { mutableStateOf(reducedMotion) }
    val colorScheme = MaterialTheme.colorScheme
    val palette = rememberSignalPalette()

    val allItems by ItemsRepository.getItems(context).collectAsState(initial = emptyList())
    val historyStats by HistoryRepository.getHistoryStats(context).collectAsState(initial = null)
    val allSafetyZones by SafetyZonesRepository.getAllSafetyZones(context).collectAsState(initial = emptyList())
    val activeSafetyZone = remember(allSafetyZones) { allSafetyZones.firstOrNull { it.isActive } }
    val safetyScoreResult = remember(activeSafetyZone) { SafetyScoreCalculator.calculate(activeSafetyZone) }

    val dynamicSuggestions = remember(allItems) {
        val activeItemNames = allItems.map {
            val (canonical, _) = com.rajsv.exitsense.data.assistant.AssistantTools.normalizeCanonicalItem(it.name)
            canonical.lowercase(Locale.getDefault())
        }.toSet()

        val defaultEssentials = listOf("College ID", "Laptop", "Phone")
        val suggestions = mutableListOf<String>()
        for (fallback in defaultEssentials) {
            val (canonicalFallback, _) = com.rajsv.exitsense.data.assistant.AssistantTools.normalizeCanonicalItem(fallback)
            if (canonicalFallback.lowercase(Locale.getDefault()) !in activeItemNames &&
                suggestions.none { it.equals(canonicalFallback, ignoreCase = true) }
            ) {
                suggestions.add(canonicalFallback)
            }
        }
        suggestions
    }

    val todayEssentials = remember(allItems) {
        allItems.filter {
            it.importance == ImportanceLevel.CRITICAL || it.importance == ImportanceLevel.HIGH
        }.take(3)
    }

    val quickReminders = remember(allItems) {
        allItems.take(4)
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
            .background(colorScheme.background)
    ) {
        // Soft atmospheric haze behind status bar and elevated greeting
        AmbientHeaderGlow(
            palette = palette,
            modifier = Modifier
                .fillMaxWidth()
                .height(260.dp)
        )

        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                BottomNavBar(navController = navController)
            },
            floatingActionButton = {
                PremiumFAB(
                    onClick = { navController.navigate(Screen.AddItem.route) },
                    size = 56.dp,
                    iconSize = 26.dp
                )
            },
            floatingActionButtonPosition = FabPosition.End
        ) { paddingValues ->
            val previewItems = remember(allItems) { allItems.take(4) }

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentPadding = PaddingValues(top = 4.dp, bottom = 92.dp)
            ) {
                // 1. Atmospheric Editorial Header (elevated placement over soft ambient haze)
                item {
                    HomeAnimatedSection(visible = showContent, reducedMotion = reducedMotion, delayMs = 0, fromTop = true) {
                        HomeEditorialHeader(
                            greeting = getGreeting(),
                            currentDate = getCurrentDate(),
                            streak = historyStats?.streak ?: 0,
                            palette = palette
                        )
                    }
                }

                // 2. Signature Hero: Today's Essentials
                item {
                    HomeAnimatedSection(visible = showContent, reducedMotion = reducedMotion, delayMs = 40) {
                        when {
                            allItems.isEmpty() -> EmptyItemsSignalPanel(
                                palette = palette,
                                onAddItem = { navController.navigate(Screen.AddItem.route) }
                            )
                            todayEssentials.isNotEmpty() -> TodayEssentialsSignalPanel(
                                items = todayEssentials,
                                palette = palette,
                                onViewAll = { navController.navigate(Screen.Items.route) },
                                onItemClick = { item ->
                                    navController.navigate(Screen.EditItem.createRoute(item.id))
                                }
                            )
                            else -> NoPriorityEssentialsPanel(
                                palette = palette,
                                onManageItems = { navController.navigate(Screen.Items.route) }
                            )
                        }
                    }
                }

                // 3. Companion Feature Access (Assistant + unified Safety / Recovery strip)
                item {
                    HomeAnimatedSection(visible = showContent, reducedMotion = reducedMotion, delayMs = 80) {
                        FeatureAccessBento(
                            palette = palette,
                            reducedMotion = reducedMotion,
                            scoreResult = safetyScoreResult,
                            activeZone = activeSafetyZone,
                            onOpenAssistant = { navController.navigate(Screen.Assistant.route) },
                            onOpenSafety = { navController.navigate(Screen.TouristSafety.route) },
                            onOpenRecovery = { navController.navigate(Screen.RecoveryFeed.route) }
                        )
                    }
                }

                // 4. Open Quick-Add Suggestions
                if (dynamicSuggestions.isNotEmpty()) {
                    item {
                        HomeAnimatedSection(visible = showContent, reducedMotion = reducedMotion, delayMs = 120) {
                            QuickAddSection(
                                suggestions = dynamicSuggestions,
                                palette = palette,
                                onItemClick = { itemName ->
                                    navController.navigate(Screen.AddItem.createRoute(itemName))
                                }
                            )
                        }
                    }
                }

                // 5. Quick Reminders (grouped editorial list with inline status)
                if (quickReminders.isNotEmpty()) {
                    item {
                        HomeAnimatedSection(visible = showContent, reducedMotion = reducedMotion, delayMs = 150) {
                            HomeSectionHeader(
                                title = "Quick reminders",
                                palette = palette,
                                onViewAll = { navController.navigate(Screen.Items.route) }
                            )
                        }
                    }

                    item {
                        HomeAnimatedSection(visible = showContent, reducedMotion = reducedMotion, delayMs = 180) {
                            QuickRemindersGroup(
                                items = quickReminders,
                                palette = palette,
                                onItemClick = { item ->
                                    navController.navigate(Screen.EditItem.createRoute(item.id))
                                }
                            )
                        }
                    }
                }

                // 6. All Items Preview
                if (previewItems.isNotEmpty()) {
                    item {
                        HomeAnimatedSection(visible = showContent, reducedMotion = reducedMotion, delayMs = 210) {
                            HomeSectionHeader(
                                title = "All items (${allItems.size})",
                                palette = palette,
                                onViewAll = { navController.navigate(Screen.Items.route) }
                            )
                        }
                    }

                    itemsIndexed(
                        items = previewItems,
                        key = { _, item -> item.id }
                    ) { index, item ->
                        HomeAnimatedSection(
                            visible = showContent,
                            reducedMotion = reducedMotion,
                            delayMs = 230 + (index * 35),
                            modifier = Modifier.animateItem()
                        ) {
                            HomeItemRow(
                                item = item,
                                palette = palette,
                                onClick = {
                                    navController.navigate(Screen.EditItem.createRoute(item.id))
                                },
                                modifier = Modifier.padding(horizontal = 24.dp)
                            )
                            if (index < previewItems.lastIndex) {
                                ExitSenseDivider(modifier = Modifier.padding(horizontal = 24.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeAnimatedSection(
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
            enter = fadeIn(tween(420, delayMillis = delayMs, easing = EaseOutQuart)) +
                slideInVertically(tween(420, delayMillis = delayMs, easing = EaseOutQuart)) {
                    if (fromTop) -18 else 20
                }
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                content()
            }
        }
    }
}

private fun getGreeting(): String {
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    return when {
        hour < 12 -> "Good Morning"
        hour < 17 -> "Good Afternoon"
        hour < 21 -> "Good Evening"
        else -> "Good Night"
    }
}

private fun getCurrentDate(): String {
    val dateFormat = SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault())
    return dateFormat.format(Calendar.getInstance().time)
}
