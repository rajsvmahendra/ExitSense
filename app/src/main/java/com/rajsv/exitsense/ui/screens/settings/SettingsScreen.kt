package com.rajsv.exitsense.ui.screens.settings

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.EaseOutQuart
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.ExitToApp
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.common.api.ApiException
import com.google.firebase.auth.FirebaseAuth
import com.rajsv.exitsense.data.model.SettingsDataStore
import com.rajsv.exitsense.data.model.UserDataStore
import com.rajsv.exitsense.data.repository.AccountDeletionRepository
import com.rajsv.exitsense.data.repository.AccountDeletionResult
import com.rajsv.exitsense.data.repository.AuthRepository
import com.rajsv.exitsense.data.repository.HistoryRepository
import com.rajsv.exitsense.data.repository.ItemsRepository
import com.rajsv.exitsense.data.repository.LocationsRepository
import com.rajsv.exitsense.navigation.Screen
import com.rajsv.exitsense.ui.components.AmbientHeaderGlow
import com.rajsv.exitsense.ui.components.BottomNavBar
import com.rajsv.exitsense.ui.components.ExitSenseDivider
import com.rajsv.exitsense.ui.components.ExitSenseSectionLabel
import com.rajsv.exitsense.ui.components.PremiumToggle
import com.rajsv.exitsense.ui.components.SignalPalette
import com.rajsv.exitsense.ui.components.rememberPrefersReducedMotion
import com.rajsv.exitsense.ui.components.rememberSignalPalette
import com.rajsv.exitsense.ui.theme.AccentPrimary
import com.rajsv.exitsense.ui.theme.AccentSecondary
import com.rajsv.exitsense.ui.theme.ExitSenseTheme
import com.rajsv.exitsense.ui.theme.ExitSenseTypography
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    navController: NavController
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val reducedMotion = rememberPrefersReducedMotion()
    val palette = rememberSignalPalette()

    var showContent by remember(reducedMotion) { mutableStateOf(reducedMotion) }

    // User data from UserDataStore (normalized so Guest never displays previous Google details)
    val accountProfile by UserDataStore.getAccountProfile(context).collectAsState(
        initial = com.rajsv.exitsense.data.model.AccountProfile(
            displayName = "Guest",
            subtitle = "Local Guest Session",
            photoUrl = null,
            isGuest = true
        )
    )
    val userName = accountProfile.displayName
    val userEmail = accountProfile.subtitle
    val userPhotoUrl = accountProfile.photoUrl
    val isGuestSession = accountProfile.isGuest
    val hasCloudAccount = !isGuestSession && FirebaseAuth.getInstance().currentUser != null

    // Settings states from DataStore
    val isDarkMode by SettingsDataStore.getDarkMode(context).collectAsState(initial = true)
    val notificationsEnabled by SettingsDataStore.getNotifications(context).collectAsState(initial = true)
    val locationEnabled by SettingsDataStore.getLocationServices(context).collectAsState(initial = true)
    val smartReminders by SettingsDataStore.getSmartReminders(context).collectAsState(initial = true)
    val appLockEnabled by SettingsDataStore.getAppLock(context).collectAsState(initial = false)
    val reminderSensitivity by SettingsDataStore.getReminderSensitivity(context).collectAsState(initial = 1)
    val storedLanguage by SettingsDataStore.getLanguage(context).collectAsState(initial = "English")
    val aiConfig by SettingsDataStore.getAiConfig(context).collectAsState(initial = com.rajsv.exitsense.data.assistant.ai.AiApiConfig())

    // Normalize unsupported saved language labels honestly so UI never claims an active translation that doesn't exist
    LaunchedEffect(storedLanguage) {
        if (storedLanguage != "English") {
            SettingsDataStore.setLanguage(context, "English")
        }
    }

    // Permission Launchers
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        scope.launch {
            if (isGranted) {
                SettingsDataStore.setNotifications(context, true)
                Toast.makeText(context, "Notifications Enabled", Toast.LENGTH_SHORT).show()
            } else {
                SettingsDataStore.setNotifications(context, false)
                Toast.makeText(context, "Permission Denied: Notifications", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val fineGranted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true
        val coarseGranted = permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true

        scope.launch {
            if (fineGranted || coarseGranted) {
                SettingsDataStore.setLocationServices(context, true)
                com.rajsv.exitsense.service.GeofenceHelper.registerAllGeofences(context)
                Toast.makeText(context, "Location Services Enabled", Toast.LENGTH_SHORT).show()
            } else {
                SettingsDataStore.setLocationServices(context, false)
                com.rajsv.exitsense.service.GeofenceHelper.removeAllGeofences(context)
                Toast.makeText(context, "Permission Denied: Location", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Dialog states
    var showSensitivityDialog by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showClearDataDialog by remember { mutableStateOf(false) }
    var showClearHistoryDialog by remember { mutableStateOf(false) }
    var showLogoutDialog by remember { mutableStateOf(false) }
    var showDeleteAccountConsequencesDialog by remember { mutableStateOf(false) }
    var showDeleteAccountConfirmDialog by remember { mutableStateOf(false) }
    var showDeleteAccountReauthDialog by remember { mutableStateOf(false) }
    var deleteAccountErrorMessage by remember { mutableStateOf<String?>(null) }
    var isDeletingAccount by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
    var showPrivacyDialog by remember { mutableStateOf(false) }
    var showTermsDialog by remember { mutableStateOf(false) }
    var showRateDialog by remember { mutableStateOf(false) }

    val accountDeletionRepository = remember { AccountDeletionRepository() }

    fun executeAccountDeletion() {
        if (isDeletingAccount) return
        scope.launch {
            isDeletingAccount = true
            when (val res = accountDeletionRepository.deleteAccount(context)) {
                is AccountDeletionResult.Success -> {
                    isDeletingAccount = false
                    showDeleteAccountConfirmDialog = false
                    showDeleteAccountReauthDialog = false
                    Toast.makeText(context, "Account deleted successfully.", Toast.LENGTH_SHORT).show()
                    navController.navigate(Screen.Login.route) {
                        popUpTo(0) { inclusive = true }
                    }
                }
                is AccountDeletionResult.RequiresReauthentication -> {
                    isDeletingAccount = false
                    showDeleteAccountConfirmDialog = false
                    showDeleteAccountReauthDialog = true
                }
                is AccountDeletionResult.NoCloudAccount -> {
                    isDeletingAccount = false
                    showDeleteAccountConfirmDialog = false
                    deleteAccountErrorMessage = "No cloud Firebase account is currently signed in. You can use Clear All Data to remove local device data."
                }
                is AccountDeletionResult.Failure -> {
                    isDeletingAccount = false
                    showDeleteAccountConfirmDialog = false
                    deleteAccountErrorMessage = buildString {
                        append(res.message)
                        if (res.partialCleanupOccurred) {
                            append("\n\nSome active cloud listings were already removed, but full account deletion did not finish. Please retry.")
                        }
                    }
                }
            }
        }
    }

    val reauthLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode != Activity.RESULT_OK) {
            deleteAccountErrorMessage = "Google reauthentication was cancelled. Your account was not deleted."
            return@rememberLauncherForActivityResult
        }
        val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
        try {
            val account = task.getResult(ApiException::class.java)
            val idToken = account.idToken
            if (idToken.isNullOrBlank()) {
                deleteAccountErrorMessage = "Google Sign-In did not return an ID token for reauthentication."
                return@rememberLauncherForActivityResult
            }
            scope.launch {
                isDeletingAccount = true
                val reauthRes = accountDeletionRepository.reauthenticateWithGoogleToken(idToken)
                isDeletingAccount = false
                if (reauthRes.isSuccess) {
                    showDeleteAccountReauthDialog = false
                    executeAccountDeletion()
                } else {
                    deleteAccountErrorMessage = reauthRes.exceptionOrNull()?.localizedMessage
                        ?: "Reauthentication failed. Your account was not deleted."
                }
            }
        } catch (e: ApiException) {
            deleteAccountErrorMessage = "Google reauthentication failed (code ${e.statusCode}). Your account was not deleted."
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
            }
        ) { paddingValues ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp)
            ) {
                item {
                    SettingsAnimatedBlock(visible = showContent, reducedMotion = reducedMotion, delayMs = 0, fromTop = true) {
                        SettingsHeader(palette = palette)
                    }
                }

                item {
                    SettingsAnimatedBlock(visible = showContent, reducedMotion = reducedMotion, delayMs = 40) {
                        UserProfileCard(
                            userName = userName,
                            userEmail = userEmail,
                            userPhotoUrl = userPhotoUrl,
                            isGuest = isGuestSession,
                            palette = palette,
                            onClick = { navController.navigate(Screen.TouristId.route) }
                        )
                    }
                }

                // Preferences
                item {
                    SettingsAnimatedBlock(visible = showContent, reducedMotion = reducedMotion, delayMs = 70) {
                        SectionTitle(title = "Preferences")
                        SettingsCard(palette = palette) {
                            SettingsToggleItem(
                                icon = Icons.Outlined.DarkMode,
                                title = "Dark mode",
                                subtitle = if (isDarkMode) "Dark theme enabled" else "Light theme enabled",
                                isChecked = isDarkMode,
                                palette = palette,
                                iconColor = palette.textSecondary,
                                onCheckedChange = { enabled ->
                                    scope.launch { SettingsDataStore.setDarkMode(context, enabled) }
                                }
                            )

                            SettingsDivider(palette = palette)

                            SettingsToggleItem(
                                icon = Icons.Outlined.Fingerprint,
                                title = "App lock",
                                subtitle = if (appLockEnabled) "Biometric lock active" else "Protect app with fingerprint",
                                isChecked = appLockEnabled,
                                palette = palette,
                                iconColor = palette.textSecondary,
                                onCheckedChange = { enabled ->
                                    val biometricManager = BiometricManager.from(context)
                                    val canAuth = biometricManager.canAuthenticate(
                                        BiometricManager.Authenticators.BIOMETRIC_STRONG or
                                            BiometricManager.Authenticators.DEVICE_CREDENTIAL
                                    )
                                    if (canAuth == BiometricManager.BIOMETRIC_SUCCESS && context is FragmentActivity) {
                                        showBiometricPrompt(
                                            activity = context,
                                            onSuccess = {
                                                scope.launch {
                                                    SettingsDataStore.setAppLock(context, enabled)
                                                    Toast.makeText(
                                                        context,
                                                        if (enabled) "App lock enabled" else "App lock disabled",
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                }
                                            },
                                            onError = { error ->
                                                Toast.makeText(context, error, Toast.LENGTH_SHORT).show()
                                            }
                                        )
                                    } else {
                                        Toast.makeText(context, "Biometrics not available", Toast.LENGTH_LONG).show()
                                    }
                                }
                            )

                            SettingsDivider(palette = palette)

                            SettingsToggleItem(
                                icon = Icons.Outlined.Notifications,
                                title = "Notifications",
                                subtitle = if (notificationsEnabled) "Reminder alerts active" else "Alerts are disabled",
                                isChecked = notificationsEnabled,
                                palette = palette,
                                iconColor = palette.textSecondary,
                                onCheckedChange = { enabled ->
                                    if (enabled) {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        } else {
                                            scope.launch {
                                                SettingsDataStore.setNotifications(context, true)
                                                Toast.makeText(context, "Notifications enabled", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    } else {
                                        scope.launch {
                                            SettingsDataStore.setNotifications(context, false)
                                            Toast.makeText(context, "Notifications disabled", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            )

                            SettingsDivider(palette = palette)

                            SettingsToggleItem(
                                icon = Icons.Outlined.LocationOn,
                                title = "Location services",
                                subtitle = if (locationEnabled) "Place-based reminders active" else "Location alerts paused",
                                isChecked = locationEnabled,
                                palette = palette,
                                iconColor = palette.textSecondary,
                                onCheckedChange = { enabled ->
                                    if (enabled) {
                                        locationPermissionLauncher.launch(
                                            arrayOf(
                                                Manifest.permission.ACCESS_FINE_LOCATION,
                                                Manifest.permission.ACCESS_COARSE_LOCATION
                                            )
                                        )
                                    } else {
                                        scope.launch {
                                            SettingsDataStore.setLocationServices(context, false)
                                            com.rajsv.exitsense.service.GeofenceHelper.removeAllGeofences(context)
                                            Toast.makeText(context, "Location disabled", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            )
                        }
                    }
                }

                // Smart features
                item {
                    SettingsAnimatedBlock(visible = showContent, reducedMotion = reducedMotion, delayMs = 100) {
                        SectionTitle(title = "Smart features")
                        SettingsCard(palette = palette) {
                            SettingsToggleItem(
                                icon = Icons.Outlined.Speed,
                                title = "Smart reminders",
                                subtitle = if (smartReminders) "Prioritizes urgent items" else "Standard reminders",
                                isChecked = smartReminders,
                                palette = palette,
                                iconColor = palette.textSecondary,
                                onCheckedChange = { enabled ->
                                    scope.launch { SettingsDataStore.setSmartReminders(context, enabled) }
                                }
                            )

                            SettingsDivider(palette = palette)

                            SettingsClickItem(
                                icon = Icons.Outlined.Tune,
                                title = "Reminder sensitivity",
                                subtitle = getSensitivityText(reminderSensitivity),
                                palette = palette,
                                iconColor = palette.textSecondary,
                                onClick = { showSensitivityDialog = true }
                            )

                            SettingsDivider(palette = palette)

                            SettingsClickItem(
                                icon = Icons.Outlined.Language,
                                title = "Language",
                                subtitle = "English",
                                palette = palette,
                                iconColor = palette.textSecondary,
                                onClick = { showLanguageDialog = true }
                            )

                            SettingsDivider(palette = palette)

                            SettingsClickItem(
                                icon = Icons.Outlined.Shield,
                                title = "Tourist safety",
                                subtitle = "Safety indicator and zones",
                                palette = palette,
                                iconColor = palette.textSecondary,
                                onClick = { navController.navigate(Screen.TouristSafety.route) }
                            )

                            SettingsDivider(palette = palette)

                            SettingsClickItem(
                                icon = Icons.Outlined.Badge,
                                title = "Digital Tourist ID",
                                subtitle = "Travel pass and QR code",
                                palette = palette,
                                iconColor = palette.textSecondary,
                                onClick = { navController.navigate(Screen.TouristId.route) }
                            )

                            SettingsDivider(palette = palette)

                            SettingsClickItem(
                                icon = Icons.Outlined.Explore,
                                title = "Recovery network",
                                subtitle = "Lost & found community",
                                palette = palette,
                                iconColor = palette.textSecondary,
                                onClick = { navController.navigate(Screen.RecoveryFeed.route) }
                            )

                            SettingsDivider(palette = palette)

                            SettingsClickItem(
                                icon = Icons.Outlined.AutoAwesome,
                                title = "AI assistant gateway",
                                subtitle = if (aiConfig.enabled) "Active (${aiConfig.model})" else "Off — local rules only",
                                palette = palette,
                                iconColor = palette.textSecondary,
                                onClick = { navController.navigate(Screen.AiSettings.route) }
                            )
                        }
                    }
                }

                // Private Debug-Only Developer Tools
                if (com.rajsv.exitsense.BuildConfig.DEBUG) {
                    item {
                        SettingsAnimatedBlock(visible = showContent, reducedMotion = reducedMotion, delayMs = 115) {
                            SectionTitle(title = "Developer tools")
                            SettingsCard(palette = palette) {
                                SettingsClickItem(
                                    icon = Icons.Outlined.BugReport,
                                    title = "Developer tools",
                                    subtitle = "Notification and exit reminder diagnostics",
                                    palette = palette,
                                    iconColor = palette.signalTeal,
                                    onClick = { navController.navigate(Screen.DeveloperTools.route) }
                                )
                            }
                        }
                    }
                }

                // Data management
                item {
                    SettingsAnimatedBlock(visible = showContent, reducedMotion = reducedMotion, delayMs = 130) {
                        SectionTitle(title = "Data management")
                        SettingsCard(palette = palette) {
                            SettingsClickItem(
                                icon = Icons.Outlined.History,
                                title = "Clear history",
                                subtitle = "Remove all activity logs",
                                palette = palette,
                                iconColor = palette.textSecondary,
                                onClick = { showClearHistoryDialog = true }
                            )

                            SettingsDivider(palette = palette)

                            SettingsClickItem(
                                icon = Icons.Outlined.DeleteOutline,
                                title = "Clear all data",
                                subtitle = "Reset items, places, and history",
                                palette = palette,
                                onClick = { showClearDataDialog = true },
                                iconColor = MaterialTheme.colorScheme.error,
                                titleColor = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }

                // Community & legal
                item {
                    SettingsAnimatedBlock(visible = showContent, reducedMotion = reducedMotion, delayMs = 160) {
                        SectionTitle(title = "Community & legal")
                        SettingsCard(palette = palette) {
                            SettingsClickItem(
                                icon = Icons.Outlined.Star,
                                title = "Rate ExitSense",
                                subtitle = "Share your feedback",
                                palette = palette,
                                iconColor = palette.textSecondary,
                                onClick = { showRateDialog = true }
                            )

                            SettingsDivider(palette = palette)

                            SettingsClickItem(
                                icon = Icons.Outlined.Share,
                                title = "Share with friends",
                                subtitle = "Invite others to use ExitSense",
                                palette = palette,
                                iconColor = palette.textSecondary,
                                onClick = {
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, "ExitSense - Smart Exit Reminders")
                                        putExtra(
                                            Intent.EXTRA_TEXT,
                                            "Check out ExitSense - the smart reminder app that helps you never forget important items when leaving a place!\n\nDownload now: https://play.google.com/store/apps/details?id=com.rajsv.exitsense"
                                        )
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, "Share ExitSense"))
                                }
                            )

                            SettingsDivider(palette = palette)

                            SettingsClickItem(
                                icon = Icons.Outlined.PrivacyTip,
                                title = "Privacy policy",
                                subtitle = "How local and cloud data is handled",
                                palette = palette,
                                iconColor = palette.textSecondary,
                                onClick = { showPrivacyDialog = true }
                            )

                            SettingsDivider(palette = palette)

                            SettingsClickItem(
                                icon = Icons.Outlined.Description,
                                title = "Terms of service",
                                subtitle = "Usage guidelines and terms",
                                palette = palette,
                                iconColor = palette.textSecondary,
                                onClick = { showTermsDialog = true }
                            )

                            SettingsDivider(palette = palette)

                            SettingsClickItem(
                                icon = Icons.Outlined.Info,
                                title = "About ExitSense",
                                subtitle = "Version 1.0.0",
                                palette = palette,
                                iconColor = palette.textSecondary,
                                onClick = { showAboutDialog = true }
                            )
                        }
                    }
                }

                // Account
                item {
                    SettingsAnimatedBlock(visible = showContent, reducedMotion = reducedMotion, delayMs = 190) {
                        SectionTitle(title = "Account")
                        SettingsCard(palette = palette) {
                            SettingsClickItem(
                                icon = Icons.Outlined.ExitToApp,
                                title = if (isGuestSession) "Exit guest mode" else "Log out",
                                subtitle = if (isGuestSession) "Guest session · Local data only" else "Signed in as $userName",
                                palette = palette,
                                onClick = { showLogoutDialog = true },
                                iconColor = MaterialTheme.colorScheme.error,
                                titleColor = MaterialTheme.colorScheme.error
                            )

                            SettingsDivider(palette = palette)

                            SettingsClickItem(
                                icon = Icons.Outlined.DeleteOutline,
                                title = "Delete account",
                                subtitle = if (hasCloudAccount) {
                                    "Permanently delete your cloud account and local data"
                                } else {
                                    "Guest mode — clear local data or sign in first"
                                },
                                palette = palette,
                                onClick = { showDeleteAccountConsequencesDialog = true },
                                iconColor = MaterialTheme.colorScheme.error,
                                titleColor = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }

                // Footer with interactive links
                item {
                    SettingsAnimatedBlock(visible = showContent, reducedMotion = reducedMotion, delayMs = 210) {
                        AppInfoFooter(
                            palette = palette,
                            onPrivacyClick = { showPrivacyDialog = true },
                            onTermsClick = { showTermsDialog = true },
                            onAboutClick = { showAboutDialog = true }
                        )
                    }
                }
            }
        }
    }

    // ==================== DIALOGS ====================

    if (showSensitivityDialog) {
        SensitivityDialog(
            currentLevel = reminderSensitivity,
            onDismiss = { showSensitivityDialog = false },
            onSelect = { level ->
                scope.launch {
                    SettingsDataStore.setReminderSensitivity(context, level)
                    Toast.makeText(context, "Sensitivity set to ${getSensitivityText(level)}", Toast.LENGTH_SHORT).show()
                }
                showSensitivityDialog = false
            }
        )
    }

    if (showLanguageDialog) {
        LanguageDialog(
            onDismiss = { showLanguageDialog = false },
            onConfirmEnglish = {
                scope.launch {
                    SettingsDataStore.setLanguage(context, "English")
                    Toast.makeText(context, "Language confirmed: English", Toast.LENGTH_SHORT).show()
                }
                showLanguageDialog = false
            }
        )
    }

    if (showClearHistoryDialog) {
        ClearHistoryDialog(
            onDismiss = { showClearHistoryDialog = false },
            onConfirm = {
                scope.launch {
                    HistoryRepository.clearHistory(context)
                    Toast.makeText(context, "History cleared successfully!", Toast.LENGTH_SHORT).show()
                }
                showClearHistoryDialog = false
            }
        )
    }

    if (showClearDataDialog) {
        ClearDataDialog(
            onDismiss = { showClearDataDialog = false },
            onConfirm = {
                scope.launch {
                    ItemsRepository.clearAllItems(context)
                    LocationsRepository.clearAllLocations(context)
                    HistoryRepository.clearHistory(context)
                    Toast.makeText(context, "All data cleared successfully!", Toast.LENGTH_SHORT).show()
                }
                showClearDataDialog = false
            }
        )
    }

    if (showLogoutDialog) {
        LogoutDialog(
            onDismiss = { showLogoutDialog = false },
            onConfirm = {
                scope.launch {
                    AuthRepository(context).logout()
                    Toast.makeText(context, "Logged out successfully", Toast.LENGTH_SHORT).show()
                    navController.navigate(Screen.Login.route) {
                        popUpTo(0) { inclusive = true }
                    }
                }
                showLogoutDialog = false
            }
        )
    }

    DeleteAccountDialogs(
        hasCloudAccount = hasCloudAccount,
        showConsequencesDialog = showDeleteAccountConsequencesDialog,
        showFinalConfirmDialog = showDeleteAccountConfirmDialog,
        showReauthDialog = showDeleteAccountReauthDialog,
        errorMessage = deleteAccountErrorMessage,
        isBusy = isDeletingAccount,
        onDismissConsequences = { showDeleteAccountConsequencesDialog = false },
        onProceedFromConsequences = {
            showDeleteAccountConsequencesDialog = false
            showDeleteAccountConfirmDialog = true
        },
        onClearLocalGuestData = {
            showDeleteAccountConsequencesDialog = false
            showClearDataDialog = true
        },
        onDismissFinalConfirm = { if (!isDeletingAccount) showDeleteAccountConfirmDialog = false },
        onConfirmPermanentDelete = { executeAccountDeletion() },
        onDismissReauth = { if (!isDeletingAccount) showDeleteAccountReauthDialog = false },
        onStartReauth = {
            val signInIntent = AuthRepository(context).getGoogleSignInClient().signInIntent
            reauthLauncher.launch(signInIntent)
        },
        onDismissError = { deleteAccountErrorMessage = null }
    )

    if (showAboutDialog) {
        AboutDialog(onDismiss = { showAboutDialog = false })
    }

    if (showPrivacyDialog) {
        PrivacyPolicyDialog(onDismiss = { showPrivacyDialog = false })
    }

    if (showTermsDialog) {
        TermsOfServiceDialog(onDismiss = { showTermsDialog = false })
    }

    if (showRateDialog) {
        RateAppDialog(
            onDismiss = { showRateDialog = false },
            onRate = { rating ->
                Toast.makeText(context, "Thank you for rating us $rating stars!", Toast.LENGTH_SHORT).show()
                showRateDialog = false
            }
        )
    }
}

@Composable
private fun SettingsAnimatedBlock(
    visible: Boolean,
    reducedMotion: Boolean,
    delayMs: Int,
    fromTop: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    if (reducedMotion) {
        Column(modifier = Modifier.fillMaxWidth()) {
            content()
        }
    } else {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(380, delayMillis = delayMs, easing = EaseOutQuart)) +
                slideInVertically(tween(380, delayMillis = delayMs, easing = EaseOutQuart)) { if (fromTop) -18 else 20 }
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                content()
            }
        }
    }
}

@Composable
private fun SettingsHeader(palette: SignalPalette) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .padding(top = 10.dp, bottom = 8.dp)
    ) {
        Text(
            text = "Settings",
            style = ExitSenseTypography.displaySmall.copy(fontSize = 28.sp),
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary,
            letterSpacing = (-0.5).sp
        )
    }
}

@Composable
private fun UserProfileCard(
    userName: String,
    userEmail: String,
    userPhotoUrl: String? = null,
    isGuest: Boolean = false,
    palette: SignalPalette,
    onClick: (() -> Unit)? = null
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
                    listOf(palette.signalBlue.copy(alpha = 0.34f), palette.signalTeal.copy(alpha = 0.34f))
                ),
                shape = shape
            )
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(18.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(palette.signalBlue.copy(alpha = if (palette.isDark) 0.18f else 0.10f))
                    .border(1.dp, palette.signalBlue.copy(alpha = 0.30f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (!isGuest && !userPhotoUrl.isNullOrEmpty()) {
                    AsyncImage(
                        model = userPhotoUrl,
                        contentDescription = "Profile Picture",
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    val initial = if (!isGuest && userName.isNotEmpty() && userName != "Guest") {
                        userName.first().uppercase()
                    } else {
                        "G"
                    }
                    Text(
                        text = initial,
                        style = ExitSenseTypography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = palette.signalBlue
                    )
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isGuest) "Guest" else userName.ifEmpty { "User" },
                    style = ExitSenseTypography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (isGuest || userEmail.isEmpty() || userEmail == "guest@exitsense.app") {
                        "Local Guest Session"
                    } else {
                        userEmail
                    },
                    style = ExitSenseTypography.bodySmall,
                    color = palette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Tap to open Digital Tourist ID",
                    style = ExitSenseTypography.labelSmall,
                    color = palette.signalTeal,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(palette.surfaceSubtle)
                    .border(1.dp, palette.border, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = "Digital Tourist ID",
                    tint = palette.signalTeal,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(title: String) {
    val palette = rememberSignalPalette()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 24.dp, top = 22.dp, bottom = 6.dp)
    ) {
        Text(
            text = title,
            style = ExitSenseTypography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = palette.textSecondary
        )
        Spacer(modifier = Modifier.height(8.dp))
        ExitSenseDivider(thickness = 0.6.dp)
    }
}

@Composable
private fun SettingsCard(
    palette: SignalPalette,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp),
        content = content
    )
}

@Composable
private fun SettingsToggleItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isChecked: Boolean,
    palette: SignalPalette,
    onCheckedChange: (Boolean) -> Unit,
    iconColor: Color = AccentPrimary
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 64.dp)
            .clickable { onCheckedChange(!isChecked) }
            .padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconColor,
            modifier = Modifier.size(22.dp)
        )

        Spacer(modifier = Modifier.width(16.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = ExitSenseTypography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = ExitSenseTypography.bodySmall,
                color = palette.textSecondary
            )
        }

        Spacer(modifier = Modifier.width(14.dp))

        PremiumToggle(
            isChecked = isChecked,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
private fun SettingsClickItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    palette: SignalPalette,
    onClick: () -> Unit,
    iconColor: Color = AccentPrimary,
    titleColor: Color? = null
) {
    val interactionSource = remember { MutableInteractionSource() }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 64.dp)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconColor,
            modifier = Modifier.size(22.dp)
        )

        Spacer(modifier = Modifier.width(16.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = ExitSenseTypography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = titleColor ?: palette.textPrimary
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = ExitSenseTypography.bodySmall,
                color = palette.textSecondary
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Icon(
            imageVector = Icons.Outlined.ChevronRight,
            contentDescription = null,
            tint = palette.textMuted,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun SettingsDivider(palette: SignalPalette) {
    ExitSenseDivider(modifier = Modifier.padding(start = 62.dp, end = 24.dp))
}

@Composable
private fun AppInfoFooter(
    palette: SignalPalette,
    onPrivacyClick: () -> Unit,
    onTermsClick: () -> Unit,
    onAboutClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 28.dp, bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "Version 1.0.0",
            style = ExitSenseTypography.labelSmall,
            color = palette.textMuted
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Made with ❤️ by Rajsv",
            style = ExitSenseTypography.bodySmall,
            color = palette.textMuted
        )
        Spacer(modifier = Modifier.height(14.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onPrivacyClick)
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Privacy Policy",
                    style = ExitSenseTypography.labelMedium,
                    color = palette.signalBlue,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    textAlign = TextAlign.Center
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onTermsClick)
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Terms",
                    style = ExitSenseTypography.labelMedium,
                    color = palette.signalBlue,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    textAlign = TextAlign.Center
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onAboutClick)
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "About",
                    style = ExitSenseTypography.labelMedium,
                    color = palette.signalBlue,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

// ==================== DIALOG COMPOSABLES ====================

@Composable
private fun SensitivityDialog(
    currentLevel: Int,
    onDismiss: () -> Unit,
    onSelect: (Int) -> Unit
) {
    val levels = listOf("Low", "Medium", "High")

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = "Reminder Sensitivity",
                style = ExitSenseTypography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                levels.forEachIndexed { index, level ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (currentLevel == index) AccentPrimary.copy(alpha = 0.12f)
                                else Color.Transparent
                            )
                            .clickable { onSelect(index) }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = level,
                            style = ExitSenseTypography.bodyLarge,
                            fontWeight = if (currentLevel == index) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (currentLevel == index) AccentPrimary else MaterialTheme.colorScheme.onSurface
                        )
                        if (currentLevel == index) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = AccentPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    )
}

@Composable
private fun LanguageDialog(
    onDismiss: () -> Unit,
    onConfirmEnglish: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = "App Language",
                style = ExitSenseTypography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(AccentPrimary.copy(alpha = 0.12f))
                        .border(1.dp, AccentPrimary.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
                        .clickable(onClick = onConfirmEnglish)
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "English",
                            style = ExitSenseTypography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = AccentPrimary
                        )
                        Text(
                            text = "Active interface language",
                            style = ExitSenseTypography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = AccentPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Text(
                    text = "Additional translated languages are not yet available in this release. ExitSense displays its full interface in English.",
                    style = ExitSenseTypography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirmEnglish) {
                Text("OK", color = AccentPrimary, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    )
}

@Composable
private fun ClearHistoryDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = "Clear History?",
                style = ExitSenseTypography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            Text(
                text = "This will delete all your reminder history. Your items and locations will not be affected.",
                style = ExitSenseTypography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("Clear History", color = ExitSenseTheme.customColors.statusWarning, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    )
}

@Composable
private fun ClearDataDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = "Clear All Data?",
                style = ExitSenseTypography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            Text(
                text = "This will permanently delete all your items, locations, and history. This action cannot be undone.",
                style = ExitSenseTypography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("Delete All", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    )
}

@Composable
private fun LogoutDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = "Logout?",
                style = ExitSenseTypography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            Text(
                text = "Are you sure you want to logout? Your data will be saved and you can login again anytime.",
                style = ExitSenseTypography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("Logout", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    )
}

@Composable
private fun AboutDialog(
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = "About ExitSense",
                style = ExitSenseTypography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            Column {
                Text(
                    text = "Version 1.0.0",
                    style = ExitSenseTypography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = AccentPrimary
                )

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = "ExitSense is a smart reminder app that helps you never forget important items when leaving a location.\n\n" +
                        "Features:\n" +
                        "• Location-based reminders\n" +
                        "• Time-based reminders\n" +
                        "• Smart learning from your habits\n" +
                        "• Beautiful dark & light themes\n" +
                        "• Easy item management\n\n" +
                        "Built with Jetpack Compose for Android.",
                    style = ExitSenseTypography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = "© 2025 Rajsv. All rights reserved.",
                    style = ExitSenseTypography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = AccentPrimary)
            }
        }
    )
}

@Composable
private fun PrivacyPolicyDialog(
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = "Privacy Policy",
                style = ExitSenseTypography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "Last updated: December 2026\n\n" +
                        "1. Local Device Data\n" +
                        "Items, Saved Places, geofence exit reminders, history, settings, Digital Tourist IDs, and AI Gateway preferences are stored locally on your device. Local backups are excluded via Android backup rules.\n\n" +
                        "2. Location & Background Location\n" +
                        "Location is evaluated for Saved Places leave-behind reminders and Tourist Safety alerts when permitted (including in the background for Saved Places if you explicitly allow it). Recovery Network Lost & Found posts use only an approximate (~1 km) area and never require background location.\n\n" +
                        "3. Firebase & Recovery Network\n" +
                        "If you sign in with Google, Firebase Authentication manages your session. Recovery Network assigns a pseudonymous masked ExitSense ID (EXT-••XXXX) without exposing your email, phone, or Google display name on posts or chats. Your /public_ids mapping is owner-read-only in Cloud Firestore so third parties cannot resolve a masked ID to your account UID. Private 1-on-1 Recovery messages and mutual handover records are restricted strictly to the two thread participants; please avoid sharing phone numbers or personal details inside free-text chat messages because chat text remains visible to the other participant.\n\n" +
                        "4. Optional AI Assistant & Voice\n" +
                        "When you invoke the AI Assistant, prompts/context may be sent to the AI gateway you configure (including OpenAI if enabled). Microphone permission (RECORD_AUDIO) is used only on demand for voice input.\n\n" +
                        "5. Your Rights & Deletion\n" +
                        "You can clear local data or start permanent account deletion from Settings > Account > Delete Account. Account deletion clears local device data including your custom AI Gateway URL and API key, scrubs /users profile PII, deletes unshared listings, cancels your PENDING handovers, and closes/anonymizes ('Deleted User') any shared listings that have active conversations so the other participant can close or archive the thread cleanly. Completed (RETURNED) handover trails remain pseudonymized for peer integrity, and historical pre-update display names or user-typed chat text require server-side Cloud Functions cleanup (a local backend module is prepared in-repo but not yet hosted/deployed).\n\n" +
                        "6. Contact\n" +
                        "Questions: rajasvmahendra@gmail.com",
                    style = ExitSenseTypography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = AccentPrimary)
            }
        }
    )
}

@Composable
private fun TermsOfServiceDialog(
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = "Terms of Service",
                style = ExitSenseTypography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "Last updated: January 2025\n\n" +
                        "1. Acceptance of Terms\n" +
                        "By using ExitSense, you agree to these terms. If you do not agree, please do not use the app.\n\n" +
                        "2. Use of the App\n" +
                        "ExitSense is provided for personal, non-commercial use. You may:\n" +
                        "• Create and manage reminder items\n" +
                        "• Save locations for reminders\n" +
                        "• Customize app settings\n\n" +
                        "3. User Responsibilities\n" +
                        "You are responsible for:\n" +
                        "• Keeping your device secure\n" +
                        "• The accuracy of information you enter\n" +
                        "• Granting necessary permissions for app functionality\n\n" +
                        "4. Disclaimer\n" +
                        "ExitSense is provided \"as is\" without warranties. We are not responsible for:\n" +
                        "• Missed reminders due to device issues\n" +
                        "• Location accuracy problems\n" +
                        "• Data loss due to device failure\n\n" +
                        "5. Limitation of Liability\n" +
                        "We shall not be liable for any damages arising from the use of this app.\n\n" +
                        "6. Changes to Terms\n" +
                        "We may update these terms at any time. Continued use of the app constitutes acceptance of new terms.\n\n" +
                        "7. Contact\n" +
                        "For questions, contact us at rajasvmahendra@gmail.com",
                    style = ExitSenseTypography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = AccentPrimary)
            }
        }
    )
}

@Composable
private fun RateAppDialog(
    onDismiss: () -> Unit,
    onRate: (Int) -> Unit
) {
    var selectedRating by remember { mutableIntStateOf(0) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = "Rate ExitSense",
                style = ExitSenseTypography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "How would you rate your experience?",
                    style = ExitSenseTypography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(20.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (1..5).forEach { star ->
                        Icon(
                            imageVector = if (star <= selectedRating) Icons.Filled.Star else Icons.Outlined.Star,
                            contentDescription = "Star $star",
                            tint = if (star <= selectedRating) AccentSecondary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f),
                            modifier = Modifier
                                .size(40.dp)
                                .clickable { selectedRating = star }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = when (selectedRating) {
                        1 -> "Poor"
                        2 -> "Fair"
                        3 -> "Good"
                        4 -> "Great"
                        5 -> "Amazing!"
                        else -> "Tap to rate"
                    },
                    style = ExitSenseTypography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = if (selectedRating > 0) AccentPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (selectedRating > 0) onRate(selectedRating) },
                enabled = selectedRating > 0
            ) {
                Text(
                    "Submit",
                    color = if (selectedRating > 0) AccentPrimary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                    fontWeight = FontWeight.SemiBold
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Later", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    )
}

private fun showBiometricPrompt(
    activity: FragmentActivity,
    onSuccess: () -> Unit,
    onError: (String) -> Unit
) {
    val executor = ContextCompat.getMainExecutor(activity)
    val biometricPrompt = BiometricPrompt(
        activity,
        executor,
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                super.onAuthenticationError(errorCode, errString)
                onError(errString.toString())
            }

            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                super.onAuthenticationSucceeded(result)
                onSuccess()
            }

            override fun onAuthenticationFailed() {
                super.onAuthenticationFailed()
                onError("Authentication failed")
            }
        }
    )

    val promptInfo = BiometricPrompt.PromptInfo.Builder()
        .setTitle("Biometric Authentication")
        .setSubtitle("Confirm your identity to change App Lock")
        .setNegativeButtonText("Cancel")
        .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        .build()

    biometricPrompt.authenticate(promptInfo)
}

private fun getSensitivityText(level: Int): String {
    return when (level) {
        0 -> "Low - Fewer reminders"
        1 -> "Medium - Balanced"
        2 -> "High - More frequent"
        else -> "Medium - Balanced"
    }
}

/**
 * Multi-step Account Deletion dialogs ensuring consequences disclosure, explicit final confirmation,
 * Firebase reauthentication prompt handling, and clear non-success error reporting.
 */
@Composable
internal fun DeleteAccountDialogs(
    hasCloudAccount: Boolean,
    showConsequencesDialog: Boolean,
    showFinalConfirmDialog: Boolean,
    showReauthDialog: Boolean,
    errorMessage: String?,
    isBusy: Boolean,
    onDismissConsequences: () -> Unit,
    onProceedFromConsequences: () -> Unit,
    onClearLocalGuestData: () -> Unit,
    onDismissFinalConfirm: () -> Unit,
    onConfirmPermanentDelete: () -> Unit,
    onDismissReauth: () -> Unit,
    onStartReauth: () -> Unit,
    onDismissError: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme

    if (showConsequencesDialog) {
        AlertDialog(
            onDismissRequest = onDismissConsequences,
            shape = RoundedCornerShape(24.dp),
            containerColor = colorScheme.surface,
            title = {
                Text(
                    text = "Delete Account & Data?",
                    style = ExitSenseTypography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onSurface
                )
            },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        text = if (hasCloudAccount) {
                            "Deleting your ExitSense account permanently removes your Firebase sign-in and clears all local device items, places, safety zones, history, Digital Tourist ID, and custom AI Gateway credentials/keys.\n\n" +
                                "• Cloud Recovery profile PII (/users) is scrubbed, your PENDING handovers are cancelled, and your unshared Recovery listings are deleted.\n" +
                                "• Any listing with an existing conversation or handover is closed and anonymized ('Deleted User') instead of deleted, so the other participant can still review or close/archive the chat.\n" +
                                "• Completed (RETURNED) handover trails remain pseudonymized, and free-text messages you typed stay visible to the other participant; an external web deletion portal URL is not yet hosted."
                        } else {
                            "You are currently browsing in Guest mode without a signed-in cloud Firebase account.\n\n" +
                                "No cloud account exists to delete. You can clear all local device items, places, reminders, history, and preferences instead."
                        },
                        style = ExitSenseTypography.bodyMedium,
                        color = colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                if (hasCloudAccount) {
                    TextButton(onClick = onProceedFromConsequences) {
                        Text(
                            text = "Continue",
                            color = colorScheme.error,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                } else {
                    TextButton(onClick = onClearLocalGuestData) {
                        Text(
                            text = "Clear Local Data",
                            color = colorScheme.error,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissConsequences) {
                    Text("Cancel", color = colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    if (showFinalConfirmDialog) {
        AlertDialog(
            onDismissRequest = onDismissFinalConfirm,
            shape = RoundedCornerShape(24.dp),
            containerColor = colorScheme.surface,
            title = {
                Text(
                    text = "Final Confirmation",
                    style = ExitSenseTypography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.error
                )
            },
            text = {
                Text(
                    text = if (isBusy) {
                        "Deleting your account and cloud profile data. Please wait..."
                    } else {
                        "This action cannot be undone. Permanently delete your ExitSense Firebase account and wipe local data?"
                    },
                    style = ExitSenseTypography.bodyMedium,
                    color = colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !isBusy,
                    onClick = onConfirmPermanentDelete
                ) {
                    Text(
                        text = if (isBusy) "Deleting..." else "Permanently Delete",
                        color = colorScheme.error,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isBusy,
                    onClick = onDismissFinalConfirm
                ) {
                    Text("Keep Account", color = colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    if (showReauthDialog) {
        AlertDialog(
            onDismissRequest = onDismissReauth,
            shape = RoundedCornerShape(24.dp),
            containerColor = colorScheme.surface,
            title = {
                Text(
                    text = "Reauthentication Required",
                    style = ExitSenseTypography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onSurface
                )
            },
            text = {
                Text(
                    text = "For security, Google Sign-In requires a recent verification before deleting your account. Sign in again to complete permanent deletion.",
                    style = ExitSenseTypography.bodyMedium,
                    color = colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                TextButton(onClick = onStartReauth) {
                    Text(
                        text = "Sign In & Delete",
                        color = colorScheme.error,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissReauth) {
                    Text("Cancel", color = colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    if (!errorMessage.isNullOrBlank()) {
        AlertDialog(
            onDismissRequest = onDismissError,
            shape = RoundedCornerShape(24.dp),
            containerColor = colorScheme.surface,
            title = {
                Text(
                    text = "Account Deletion Incomplete",
                    style = ExitSenseTypography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.error
                )
            },
            text = {
                Text(
                    text = errorMessage,
                    style = ExitSenseTypography.bodyMedium,
                    color = colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                TextButton(onClick = onDismissError) {
                    Text("OK", color = AccentPrimary, fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }
}
