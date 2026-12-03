package com.rajsv.exitsense.ui.screens.tourist

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.EaseOutQuart
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.rajsv.exitsense.data.model.UserDataStore
import com.rajsv.exitsense.ui.components.AmbientHeaderGlow
import com.rajsv.exitsense.ui.components.ExitSenseTopBar
import com.rajsv.exitsense.ui.components.rememberPrefersReducedMotion
import com.rajsv.exitsense.ui.components.rememberSignalPalette
import kotlinx.coroutines.delay

@Composable
fun TouristIdScreen(
    navController: NavController,
    onNavigateBack: () -> Unit,
    viewModel: TouristIdViewModel = viewModel()
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()
    val userName by UserDataStore.getUserName(context).collectAsState(initial = "Tourist")
    val reducedMotion = rememberPrefersReducedMotion()
    val palette = rememberSignalPalette()
    var showContent by remember(reducedMotion) { mutableStateOf(reducedMotion) }

    LaunchedEffect(Unit) {
        viewModel.observeTouristId(context)
        if (!reducedMotion) {
            delay(60)
            showContent = true
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            ExitSenseTopBar(
                eyebrow = "Travel Pass",
                title = "Digital Tourist ID",
                subtitle = "Offline identity pass & QR presentation",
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
                    if (reducedMotion || showContent) {
                        AnimatedVisibility(
                            visible = showContent,
                            enter = fadeIn(tween(if (reducedMotion) 0 else 400, easing = EaseOutQuart)) +
                                slideInVertically(tween(if (reducedMotion) 0 else 400, easing = EaseOutQuart)) { 14 }
                        ) {
                            if (uiState.touristId != null) {
                                DigitalTouristIdCard(
                                    touristId = uiState.touristId!!,
                                    qrBitmap = uiState.qrBitmap
                                )
                            } else if (!uiState.isLoading) {
                                TouristIdEmptyState(
                                    onCreateId = {
                                        val name = if (userName.isNotBlank() && userName != "Guest") userName else "Tourist"
                                        viewModel.createTouristId(context, name)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
