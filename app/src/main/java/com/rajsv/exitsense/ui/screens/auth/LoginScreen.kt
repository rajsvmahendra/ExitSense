package com.rajsv.exitsense.ui.screens.auth

import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.EaseOutQuart
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.common.api.ApiException
import com.rajsv.exitsense.R
import com.rajsv.exitsense.data.model.UserDataStore
import com.rajsv.exitsense.data.repository.AuthRepository
import com.rajsv.exitsense.service.NotificationHelper
import com.rajsv.exitsense.ui.components.AmbientHeaderGlow
import com.rajsv.exitsense.ui.components.PremiumButton
import com.rajsv.exitsense.ui.components.SecondaryButton
import com.rajsv.exitsense.ui.components.rememberPrefersReducedMotion
import com.rajsv.exitsense.ui.components.rememberSignalPalette
import com.rajsv.exitsense.ui.theme.AccentPrimary
import com.rajsv.exitsense.ui.theme.ExitSenseTypography
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
fun LoginScreen(
    onLoginSuccess: () -> Unit,
    onNavigateToSignUp: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val reducedMotion = rememberPrefersReducedMotion()
    val palette = rememberSignalPalette()

    val authRepository = remember { AuthRepository(context) }
    val viewModel: LoginViewModel = viewModel(factory = object : androidx.lifecycle.ViewModelProvider.Factory {
        override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
            return LoginViewModel(authRepository) as T
        }
    })

    val uiState by viewModel.uiState.collectAsState()

    var showContent by remember(reducedMotion) { mutableStateOf(reducedMotion) }
    var showTermsDialog by remember { mutableStateOf(false) }
    var showPrivacyDialog by remember { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
            try {
                val account = task.getResult(ApiException::class.java)
                val idToken = account.idToken
                if (idToken != null) {
                    viewModel.signInWithGoogle(idToken)
                } else {
                    Toast.makeText(
                        context,
                        "Sign-in failed: ID token is null. Check Firebase config.",
                        Toast.LENGTH_LONG
                    ).show()
                    viewModel.resetState()
                }
            } catch (e: ApiException) {
                val message = when (e.statusCode) {
                    12500 -> "Sign-in failed. Check SHA-1 fingerprint in Firebase Console."
                    10 -> "Developer error: SHA-1 mismatch or wrong web client ID."
                    else -> "Google sign-in failed (code ${e.statusCode}): ${e.message}"
                }
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                viewModel.resetState()
            }
        } else {
            viewModel.resetState()
        }
    }

    LaunchedEffect(uiState) {
        if (uiState is LoginUiState.Success) {
            scope.launch {
                val userName = UserDataStore.getUserName(context).first()
                NotificationHelper.showWelcomeNotification(context, userName)
                onLoginSuccess()
            }
        } else if (uiState is LoginUiState.Error) {
            Toast.makeText(context, (uiState as LoginUiState.Error).message, Toast.LENGTH_SHORT).show()
            viewModel.resetState()
        }
    }

    LaunchedEffect(reducedMotion) {
        if (!reducedMotion) {
            delay(60)
            showContent = true
        }
    }

    if (showTermsDialog) {
        AlertDialog(
            onDismissRequest = { showTermsDialog = false },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Terms of Service", style = ExitSenseTypography.titleLarge, fontWeight = FontWeight.SemiBold) },
            text = {
                Text(
                    text = "By using ExitSense, you agree to personal non-commercial use. You remain responsible for device permissions and reminder accuracy.",
                    style = ExitSenseTypography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                TextButton(onClick = { showTermsDialog = false }) {
                    Text("Close", color = AccentPrimary)
                }
            }
        )
    }

    if (showPrivacyDialog) {
        AlertDialog(
            onDismissRequest = { showPrivacyDialog = false },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Privacy Policy", style = ExitSenseTypography.titleLarge, fontWeight = FontWeight.SemiBold) },
            text = {
                Text(
                    text = "Your items, places, history, and Digital Tourist ID stay local on your device. Signing in with Google uses Firebase Auth and assigns a masked ExitSense ID (EXT-••XXXX) for Recovery Network. Full details are available anytime in Settings.",
                    style = ExitSenseTypography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                TextButton(onClick = { showPrivacyDialog = false }) {
                    Text("Close", color = AccentPrimary)
                }
            }
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
    ) {
        AmbientHeaderGlow(
            palette = palette,
            modifier = Modifier
                .fillMaxWidth()
                .height(260.dp)
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(36.dp))

            LoginAnimatedBlock(visible = showContent, reducedMotion = reducedMotion, delayMs = 0) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(96.dp)
                            .clip(RoundedCornerShape(28.dp))
                            .background(palette.surfaceElevated)
                            .border(
                                width = 1.dp,
                                brush = Brush.linearGradient(
                                    listOf(
                                        palette.signalTeal.copy(alpha = 0.34f),
                                        palette.signalBlue.copy(alpha = 0.34f)
                                    )
                                ),
                                shape = RoundedCornerShape(28.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_logo),
                            contentDescription = "ExitSense logo",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.size(68.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(22.dp))
                    Text(
                        text = "ExitSense",
                        style = ExitSenseTypography.displaySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary,
                        letterSpacing = (-0.6).sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Smart reminders before you leave.",
                        style = ExitSenseTypography.bodyLarge,
                        color = palette.textSecondary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Sign in to sync Recovery Network, or continue on this device.",
                        style = ExitSenseTypography.bodySmall,
                        color = palette.textMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(36.dp))

            LoginAnimatedBlock(visible = showContent, reducedMotion = reducedMotion, delayMs = 100) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(palette.surface)
                        .border(1.dp, palette.border, RoundedCornerShape(24.dp))
                        .padding(20.dp)
                ) {
                    PremiumButton(
                        text = "Continue with Google",
                        onClick = { launcher.launch(viewModel.getGoogleSignInClient().signInIntent) },
                        enabled = uiState !is LoginUiState.Loading,
                        isLoading = uiState is LoginUiState.Loading,
                        icon = null,
                        customIcon = {
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(Color.White),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "G",
                                    color = Color(0xFF4285F4),
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        HorizontalDivider(modifier = Modifier.weight(1f), color = palette.border)
                        Text(
                            text = "or",
                            style = ExitSenseTypography.bodySmall,
                            color = palette.textMuted,
                            modifier = Modifier.padding(horizontal = 14.dp)
                        )
                        HorizontalDivider(modifier = Modifier.weight(1f), color = palette.border)
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    SecondaryButton(
                        text = "Continue as Guest",
                        onClick = { viewModel.signInAsGuest() },
                        enabled = uiState !is LoginUiState.Loading,
                        icon = Icons.Outlined.PersonOutline
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1f))
            Spacer(modifier = Modifier.height(24.dp))

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp)
            ) {
                Text(
                    text = "By continuing, you agree to our",
                    style = ExitSenseTypography.bodySmall,
                    color = palette.textMuted,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Terms",
                        style = ExitSenseTypography.bodySmall,
                        color = palette.signalBlue,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { showTermsDialog = true }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                    Text(
                        text = "·",
                        style = ExitSenseTypography.bodySmall,
                        color = palette.textMuted
                    )
                    Text(
                        text = "Privacy Policy",
                        style = ExitSenseTypography.bodySmall,
                        color = palette.signalBlue,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { showPrivacyDialog = true }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun LoginAnimatedBlock(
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
                slideInVertically(tween(380, delayMillis = delayMs, easing = EaseOutQuart)) { 18 }
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                content()
            }
        }
    }
}
