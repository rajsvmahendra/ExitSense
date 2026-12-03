package com.rajsv.exitsense.ui.screens.safety

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.EaseOutQuart
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Radar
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.rajsv.exitsense.ui.components.AmbientHeaderGlow
import com.rajsv.exitsense.ui.components.ExitSenseSectionLabel
import com.rajsv.exitsense.ui.components.ExitSenseTopBar
import com.rajsv.exitsense.ui.components.rememberPrefersReducedMotion
import com.rajsv.exitsense.ui.components.rememberSignalPalette
import com.rajsv.exitsense.ui.theme.AccentPrimary
import com.rajsv.exitsense.ui.theme.ExitSenseTypography
import kotlinx.coroutines.delay

@Composable
fun SafetyScreen(
    navController: NavController,
    onNavigateBack: () -> Unit,
    viewModel: SafetyViewModel = viewModel()
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()
    val reducedMotion = rememberPrefersReducedMotion()
    val palette = rememberSignalPalette()
    var showContent by remember(reducedMotion) { mutableStateOf(reducedMotion) }

    LaunchedEffect(Unit) {
        viewModel.observeZones(context)
        if (!reducedMotion) {
            delay(60)
            showContent = true
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            ExitSenseTopBar(
                eyebrow = "Protection",
                title = "Tourist Safety",
                subtitle = "Local safety indicator & advisories",
                onBack = onNavigateBack
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            AmbientHeaderGlow(
                palette = palette,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(170.dp)
            )

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    SafetyAnimatedBlock(visible = showContent, reducedMotion = reducedMotion, delayMs = 0) {
                        SafetyScoreDisplayCard(
                            scoreResult = uiState.scoreResult,
                            zone = uiState.selectedZone,
                            hasConfiguredZones = uiState.allZones.isNotEmpty()
                        )
                    }
                }

                item {
                    SafetyAnimatedBlock(visible = showContent, reducedMotion = reducedMotion, delayMs = 60) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ExitSenseSectionLabel(text = "Configured Safety Zones", accent = palette.signalTeal)
                            val count = uiState.allZones.size
                            Text(
                                text = if (count == 1) "1 zone" else "$count zones",
                                style = ExitSenseTypography.labelSmall,
                                color = palette.textSecondary
                            )
                        }
                    }
                }

                if (uiState.allZones.isEmpty()) {
                    item {
                        SafetyAnimatedBlock(visible = showContent, reducedMotion = reducedMotion, delayMs = 100) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(20.dp),
                                color = palette.surface,
                                border = BorderStroke(1.dp, palette.border)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(20.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(AccentPrimary.copy(alpha = if (palette.isDark) 0.16f else 0.10f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Radar,
                                            contentDescription = null,
                                            tint = AccentPrimary,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }

                                    Spacer(modifier = Modifier.width(14.dp))

                                    Column {
                                        Text(
                                            text = "No safety zones configured yet",
                                            style = ExitSenseTypography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = palette.textPrimary
                                        )
                                        Spacer(modifier = Modifier.height(3.dp))
                                        Text(
                                            text = "Configured tourist safety zones appear here with real local indicators and advisories.",
                                            style = ExitSenseTypography.bodySmall,
                                            color = palette.textSecondary,
                                            lineHeight = 18.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    items(uiState.allZones, key = { it.id }) { zone ->
                        SafetyAnimatedBlock(visible = showContent, reducedMotion = reducedMotion, delayMs = 100) {
                            SafetyZoneListItem(
                                zone = zone,
                                isSelected = uiState.selectedZone?.id == zone.id,
                                onClick = { viewModel.selectZoneById(zone.id) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SafetyAnimatedBlock(
    visible: Boolean,
    reducedMotion: Boolean,
    delayMs: Int,
    content: @Composable ColumnScope.() -> Unit
) {
    if (reducedMotion) {
        Column(modifier = Modifier.fillMaxWidth()) { content() }
    } else {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(380, delayMillis = delayMs, easing = EaseOutQuart)) +
                slideInVertically(tween(380, delayMillis = delayMs, easing = EaseOutQuart)) { 16 }
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                content()
            }
        }
    }
}
