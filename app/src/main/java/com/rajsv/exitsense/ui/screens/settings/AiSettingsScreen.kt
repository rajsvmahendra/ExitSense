package com.rajsv.exitsense.ui.screens.settings

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.rajsv.exitsense.data.assistant.ai.AiApiConfig
import com.rajsv.exitsense.data.assistant.ai.AiConnectionResult
import com.rajsv.exitsense.data.assistant.ai.AiConnectionTester
import com.rajsv.exitsense.data.model.SettingsDataStore
import com.rajsv.exitsense.ui.components.ExitSenseSectionLabel
import com.rajsv.exitsense.ui.components.ExitSenseTopBar
import com.rajsv.exitsense.ui.components.PremiumButton
import com.rajsv.exitsense.ui.components.PremiumToggle
import com.rajsv.exitsense.ui.components.SecondaryButton
import com.rajsv.exitsense.ui.components.SignalPalette
import com.rajsv.exitsense.ui.components.rememberSignalPalette
import com.rajsv.exitsense.ui.theme.AccentPrimary
import com.rajsv.exitsense.ui.theme.ExitSenseTheme
import com.rajsv.exitsense.ui.theme.ExitSenseTypography
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiSettingsScreen(
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val palette = rememberSignalPalette()

    val persistedConfig by SettingsDataStore.getAiConfig(context).collectAsState(initial = AiApiConfig())

    var enabled by remember { mutableStateOf(persistedConfig.enabled) }
    var baseUrl by remember { mutableStateOf(persistedConfig.baseUrl) }
    var apiKey by remember { mutableStateOf(persistedConfig.apiKey) }
    var model by remember { mutableStateOf(persistedConfig.model) }
    var timeoutSeconds by remember { mutableFloatStateOf(persistedConfig.timeoutSeconds.toFloat()) }

    var apiKeyVisible by remember { mutableStateOf(false) }
    var isTestingConnection by remember { mutableStateOf(false) }
    var connectionTestResult by remember { mutableStateOf<AiConnectionResult?>(null) }

    LaunchedEffect(persistedConfig) {
        enabled = persistedConfig.enabled
        baseUrl = persistedConfig.baseUrl
        apiKey = persistedConfig.apiKey
        model = persistedConfig.model
        timeoutSeconds = persistedConfig.timeoutSeconds.toFloat()
    }

    val popularModels = listOf("auto", "gemini-1.5-flash", "llama-3.3-70b-versatile", "gpt-4o-mini")

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            ExitSenseTopBar(
                title = "AI gateway",
                subtitle = "Endpoint, model, and fallback behavior",
                onBack = onNavigateBack
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .consumeWindowInsets(paddingValues)
                .imePadding(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                GatewayStatusCard(
                    enabled = enabled,
                    baseUrl = baseUrl,
                    model = model,
                    palette = palette
                )
            }

            item {
                AiSettingCard(palette = palette) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(palette.signalBlue.copy(alpha = if (palette.isDark) 0.16f else 0.10f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.AutoAwesome,
                                    contentDescription = null,
                                    tint = palette.signalBlue,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = "Enable FreeLLMAPI Gateway",
                                    style = ExitSenseTypography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.textPrimary
                                )
                                Text(
                                    text = if (enabled) "External AI active with local fallback" else "Local on-device engine only",
                                    style = ExitSenseTypography.bodySmall,
                                    color = palette.textSecondary
                                )
                            }
                        }

                        PremiumToggle(
                            isChecked = enabled,
                            onCheckedChange = { enabled = it }
                        )
                    }
                }
            }

            item {
                ExitSenseSectionLabel(text = "Endpoint & credentials")
            }

            item {
                AiSettingCard(palette = palette) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Outlined.Link,
                                contentDescription = null,
                                tint = palette.signalBlue,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Gateway Base URL",
                                style = ExitSenseTypography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.textPrimary
                            )
                        }

                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Supports LAN IP, Android Emulator (10.0.2.2), or HTTPS endpoint.",
                            style = ExitSenseTypography.bodySmall,
                            color = palette.textSecondary
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        OutlinedTextField(
                            value = baseUrl,
                            onValueChange = {
                                baseUrl = it
                                connectionTestResult = null
                            },
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text("http://10.0.2.2:3001") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Next
                            ),
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = palette.signalBlue,
                                unfocusedBorderColor = palette.border
                            )
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PresetChip(
                                text = "Emulator (10.0.2.2)",
                                isSelected = baseUrl.trim() == "http://10.0.2.2:3001",
                                palette = palette
                            ) {
                                baseUrl = "http://10.0.2.2:3001"
                                connectionTestResult = null
                            }
                            PresetChip(
                                text = "Localhost",
                                isSelected = baseUrl.trim() == "http://localhost:3001",
                                palette = palette
                            ) {
                                baseUrl = "http://localhost:3001"
                                connectionTestResult = null
                            }
                        }
                    }
                }
            }

            item {
                AiSettingCard(palette = palette) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Outlined.Key,
                                contentDescription = null,
                                tint = palette.signalBlue,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Unified API Key",
                                style = ExitSenseTypography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.textPrimary
                            )
                        }

                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Stored locally on device. Optional when local gateway auth is disabled.",
                            style = ExitSenseTypography.bodySmall,
                            color = palette.textSecondary
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        OutlinedTextField(
                            value = apiKey,
                            onValueChange = {
                                apiKey = it
                                connectionTestResult = null
                            },
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text("Enter key (optional)") },
                            singleLine = true,
                            visualTransformation = if (apiKeyVisible) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { apiKeyVisible = !apiKeyVisible }) {
                                    Icon(
                                        imageVector = if (apiKeyVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                        contentDescription = if (apiKeyVisible) "Hide Key" else "Show Key",
                                        tint = palette.textSecondary
                                    )
                                }
                            },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Next
                            ),
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = palette.signalBlue,
                                unfocusedBorderColor = palette.border
                            )
                        )
                    }
                }
            }

            item {
                ExitSenseSectionLabel(text = "Routing & timeout")
            }

            item {
                AiSettingCard(palette = palette) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Outlined.Language,
                                contentDescription = null,
                                tint = palette.signalBlue,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "LLM Model",
                                style = ExitSenseTypography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.textPrimary
                            )
                        }

                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Use 'auto' for automatic provider routing or enter a specific model ID.",
                            style = ExitSenseTypography.bodySmall,
                            color = palette.textSecondary
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        OutlinedTextField(
                            value = model,
                            onValueChange = {
                                model = it
                                connectionTestResult = null
                            },
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text("auto") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = palette.signalBlue,
                                unfocusedBorderColor = palette.border
                            )
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            popularModels.forEach { modelOption ->
                                PresetChip(
                                    text = modelOption,
                                    isSelected = model.equals(modelOption, ignoreCase = true),
                                    palette = palette
                                ) {
                                    model = modelOption
                                    connectionTestResult = null
                                }
                            }
                        }
                    }
                }
            }

            item {
                AiSettingCard(palette = palette) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Outlined.Timer,
                                    contentDescription = null,
                                    tint = palette.signalBlue,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Request Timeout",
                                    style = ExitSenseTypography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.textPrimary
                                )
                            }

                            Text(
                                text = "${timeoutSeconds.toInt()}s",
                                style = ExitSenseTypography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = palette.signalBlue
                            )
                        }

                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Wait limit before falling back to on-device rules.",
                            style = ExitSenseTypography.bodySmall,
                            color = palette.textSecondary
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        Slider(
                            value = timeoutSeconds,
                            onValueChange = { timeoutSeconds = it },
                            valueRange = 5f..60f,
                            steps = 10,
                            colors = SliderDefaults.colors(
                                thumbColor = palette.signalBlue,
                                activeTrackColor = palette.signalBlue,
                                inactiveTrackColor = palette.border
                            )
                        )
                    }
                }
            }

            item {
                AiSettingCard(palette = palette) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Connection Ping",
                                    style = ExitSenseTypography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.textPrimary
                                )
                                Text(
                                    text = "Verify endpoint reachability with current settings.",
                                    style = ExitSenseTypography.bodySmall,
                                    color = palette.textSecondary
                                )
                            }

                            OutlinedButton(
                                onClick = {
                                    focusManager.clearFocus()
                                    isTestingConnection = true
                                    connectionTestResult = null

                                    val testConfig = AiApiConfig(
                                        baseUrl = baseUrl.trim(),
                                        apiKey = apiKey.trim(),
                                        model = model.trim().ifBlank { "auto" },
                                        timeoutSeconds = timeoutSeconds.toLong(),
                                        enabled = true
                                    )

                                    scope.launch {
                                        val result = AiConnectionTester.testConnection(testConfig)
                                        connectionTestResult = result
                                        isTestingConnection = false
                                    }
                                },
                                enabled = !isTestingConnection && baseUrl.isNotBlank(),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, palette.border)
                            ) {
                                if (isTestingConnection) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = AccentPrimary
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Testing...")
                                } else {
                                    Text("Test Ping")
                                }
                            }
                        }

                        connectionTestResult?.let { result ->
                            Spacer(modifier = Modifier.height(12.dp))
                            ConnectionResultBadge(result = result)
                        }
                    }
                }
            }

            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    PremiumButton(
                        text = "Save Configuration",
                        icon = Icons.Outlined.Save,
                        onClick = {
                            focusManager.clearFocus()
                            val newConfig = AiApiConfig(
                                baseUrl = baseUrl.trim(),
                                apiKey = apiKey.trim(),
                                model = model.trim().ifBlank { "auto" },
                                timeoutSeconds = timeoutSeconds.toLong(),
                                enabled = enabled
                            )
                            scope.launch {
                                SettingsDataStore.setAiConfig(context, newConfig)
                                Toast.makeText(context, "AI Gateway settings saved!", Toast.LENGTH_SHORT).show()
                            }
                        }
                    )

                    SecondaryButton(
                        text = "Restore Defaults",
                        icon = Icons.Outlined.Restore,
                        onClick = {
                            focusManager.clearFocus()
                            scope.launch {
                                SettingsDataStore.resetAiConfig(context)
                                connectionTestResult = null
                                Toast.makeText(context, "Reset to default settings", Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun GatewayStatusCard(
    enabled: Boolean,
    baseUrl: String,
    model: String,
    palette: SignalPalette
) {
    val statusColor = if (enabled) ExitSenseTheme.customColors.statusSuccess else palette.textMuted
    val statusTitle = if (enabled) "FreeLLMAPI Active" else "AI Gateway Disabled"
    val statusSubtitle = if (enabled) {
        "Target: $baseUrl (Model: $model)"
    } else {
        "ExitSense Assistant will operate using the local on-device engine."
    }

    AiSettingCard(palette = palette) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(statusColor)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(
                    text = statusTitle,
                    style = ExitSenseTypography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary
                )
                Text(
                    text = statusSubtitle,
                    style = ExitSenseTypography.bodySmall,
                    color = palette.textSecondary
                )
            }
        }
    }
}

@Composable
private fun ConnectionResultBadge(result: AiConnectionResult) {
    val isSuccess = result is AiConnectionResult.Success
    val contentColor = if (isSuccess) ExitSenseTheme.customColors.statusSuccess else MaterialTheme.colorScheme.error
    val backgroundColor = contentColor.copy(alpha = 0.12f)
    val icon = if (isSuccess) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline
    val text = when (result) {
        is AiConnectionResult.Success -> result.message
        is AiConnectionResult.Error -> result.message
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(backgroundColor)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = text,
            style = ExitSenseTypography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = contentColor
        )
    }
}

@Composable
private fun PresetChip(
    text: String,
    isSelected: Boolean = false,
    palette: SignalPalette,
    onClick: () -> Unit
) {
    val backgroundColor = if (isSelected) palette.signalBlue.copy(alpha = 0.14f) else palette.surfaceSubtle
    val textColor = if (isSelected) palette.signalBlue else palette.textSecondary
    val borderColor = if (isSelected) palette.signalBlue.copy(alpha = 0.45f) else palette.border

    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(9.dp))
            .background(backgroundColor)
            .border(1.dp, borderColor, RoundedCornerShape(9.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text = text,
            style = ExitSenseTypography.labelSmall,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
            color = textColor
        )
    }
}

@Composable
private fun AiSettingCard(
    palette: SignalPalette,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = palette.surfaceSubtle.copy(alpha = if (palette.isDark) 0.55f else 0.72f),
        content = content
    )
}
