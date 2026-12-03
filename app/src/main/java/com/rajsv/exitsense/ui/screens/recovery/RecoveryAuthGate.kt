package com.rajsv.exitsense.ui.screens.recovery

import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LockPerson
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.common.api.ApiException
import com.rajsv.exitsense.data.repository.AuthRepository
import com.rajsv.exitsense.data.repository.recovery.RecoveryIdentity
import com.rajsv.exitsense.ui.components.ExitSenseConnectionArc
import com.rajsv.exitsense.ui.components.PremiumButton
import com.rajsv.exitsense.ui.components.PremiumCard
import com.rajsv.exitsense.ui.components.SecondaryButton
import com.rajsv.exitsense.ui.components.rememberSignalPalette
import com.rajsv.exitsense.ui.theme.AccentPrimary
import com.rajsv.exitsense.ui.theme.ExitSenseTypography
import com.rajsv.exitsense.ui.theme.GradientEnd
import com.rajsv.exitsense.ui.theme.GradientMiddle
import com.rajsv.exitsense.ui.theme.GradientStart

@Composable
fun RecoveryAuthGate(
    onNavigateBack: () -> Unit,
    identityViewModel: RecoveryIdentityViewModel = viewModel(),
    content: @Composable (RecoveryIdentity) -> Unit
) {
    val context = LocalContext.current
    val authRepository = remember { AuthRepository(context) }
    val uiState by identityViewModel.uiState.collectAsState()
    val palette = rememberSignalPalette()

    val googleSignInLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
            try {
                val account = task.getResult(ApiException::class.java)
                val idToken = account.idToken
                if (idToken != null) {
                    identityViewModel.upgradeGuestWithGoogle(context, idToken, authRepository)
                } else {
                    Toast.makeText(
                        context,
                        "Google Sign-In did not return an ID token.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            } catch (e: ApiException) {
                Toast.makeText(
                    context,
                    "Google Sign-In failed (code ${e.statusCode}).",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    LaunchedEffect(Unit) {
        if (uiState is RecoveryIdentityUiState.Idle) {
            identityViewModel.checkAndProvisionIdentity(context)
        }
    }

    when (val state = uiState) {
        is RecoveryIdentityUiState.Idle,
        is RecoveryIdentityUiState.Loading -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    CircularProgressIndicator(color = AccentPrimary)
                    Text(
                        text = "Verifying your ExitSense Public ID...",
                        style = ExitSenseTypography.bodyMedium,
                        color = palette.textSecondary,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        is RecoveryIdentityUiState.UnauthenticatedGuest -> {
            RecoveryGuestSignInPrompt(
                onGoogleSignIn = {
                    googleSignInLauncher.launch(authRepository.getGoogleSignInClient().signInIntent)
                },
                onNavigateBack = onNavigateBack
            )
        }

        is RecoveryIdentityUiState.Error -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                PremiumCard(contentPadding = 24.dp) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "Unable to Verify Identity",
                            style = ExitSenseTypography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onBackground,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = state.message,
                            style = ExitSenseTypography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                        PremiumButton(
                            text = "Retry",
                            icon = Icons.Rounded.Refresh,
                            onClick = { identityViewModel.checkAndProvisionIdentity(context) }
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        SecondaryButton(
                            text = "Go Back",
                            onClick = onNavigateBack
                        )
                    }
                }
            }
        }

        is RecoveryIdentityUiState.Ready -> {
            content(state.identity)
        }
    }
}

@Composable
private fun RecoveryGuestSignInPrompt(
    onGoogleSignIn: () -> Unit,
    onNavigateBack: () -> Unit
) {
    val palette = rememberSignalPalette()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        PremiumCard(contentPadding = 24.dp) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(62.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Brush.linearGradient(listOf(GradientStart, GradientMiddle, GradientEnd))),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.LockPerson,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(28.dp)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                ExitSenseConnectionArc(
                    leftColor = palette.signalBlue,
                    rightColor = palette.signalTeal,
                    connected = true,
                    modifier = Modifier
                        .fillMaxWidth(0.55f)
                        .height(20.dp)
                )

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = "Sign In for Recovery Network",
                    style = ExitSenseTypography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = "You're currently browsing as a Guest. Sign in with Google to post lost or found items, message finders privately, and verify returns using your masked ExitSense Public ID.",
                    style = ExitSenseTypography.bodyMedium,
                    color = palette.textSecondary,
                    textAlign = TextAlign.Center,
                    lineHeight = 20.sp
                )

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = "Your personal reminders, places, and guest tools remain available without signing in.",
                    style = ExitSenseTypography.bodySmall,
                    color = palette.signalTeal,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(22.dp))

                PremiumButton(
                    text = "Continue with Google",
                    icon = Icons.Rounded.VerifiedUser,
                    onClick = onGoogleSignIn
                )

                Spacer(modifier = Modifier.height(12.dp))

                SecondaryButton(
                    text = "Back to Home",
                    onClick = onNavigateBack
                )
            }
        }
    }
}
