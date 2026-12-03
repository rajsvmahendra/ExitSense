package com.rajsv.exitsense.ui.screens.tourist

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GppGood
import androidx.compose.material.icons.rounded.GppMaybe
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rajsv.exitsense.data.model.tourist.DigitalTouristId
import com.rajsv.exitsense.data.model.tourist.TouristIdStatus
import com.rajsv.exitsense.ui.components.ExitSenseDivider
import com.rajsv.exitsense.ui.components.PremiumButton
import com.rajsv.exitsense.ui.components.rememberSignalPalette
import com.rajsv.exitsense.ui.theme.AccentPrimary
import com.rajsv.exitsense.ui.theme.ExitSenseTypography
import com.rajsv.exitsense.ui.theme.GradientEnd
import com.rajsv.exitsense.ui.theme.GradientStart
import com.rajsv.exitsense.ui.theme.StatusError
import com.rajsv.exitsense.ui.theme.StatusSuccess
import com.rajsv.exitsense.ui.theme.StatusWarning
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun TouristIdStatusBadge(
    status: TouristIdStatus,
    modifier: Modifier = Modifier
) {
    val (label, color, icon) = when (status) {
        TouristIdStatus.ACTIVE -> Triple("Active", StatusSuccess, Icons.Rounded.GppGood)
        TouristIdStatus.EXPIRED -> Triple("Expired", StatusError, Icons.Rounded.ErrorOutline)
        TouristIdStatus.SUSPENDED -> Triple("Suspended", StatusWarning, Icons.Rounded.GppMaybe)
        TouristIdStatus.PENDING_VERIFICATION -> Triple("Pending", AccentPrimary, Icons.Rounded.HourglassEmpty)
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(color.copy(alpha = 0.12f))
            .border(1.dp, color.copy(alpha = 0.28f), RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = label,
                style = ExitSenseTypography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = color
            )
        }
    }
}

@Composable
fun DigitalTouristIdCard(
    touristId: DigitalTouristId,
    qrBitmap: Bitmap?,
    modifier: Modifier = Modifier
) {
    val palette = rememberSignalPalette()
    val dateFormatter = SimpleDateFormat("MMM dd, yyyy", Locale.getDefault())
    val issuedFormatted = dateFormatter.format(Date(touristId.issuedAtEpochMs))
    val expiresFormatted = touristId.expiresAtEpochMs?.let { dateFormatter.format(Date(it)) } ?: "No expiry set"

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = palette.surface,
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.horizontalGradient(
                listOf(palette.signalBlue.copy(alpha = 0.38f), palette.signalTeal.copy(alpha = 0.38f))
            )
        )
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Subtle architectural top pass accent strip
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .background(Brush.horizontalGradient(listOf(GradientStart, GradientEnd)))
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(22.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(palette.signalBlue.copy(alpha = if (palette.isDark) 0.16f else 0.10f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Shield,
                                contentDescription = null,
                                tint = palette.signalBlue,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "EXITSENSE TRAVEL PASS",
                                style = ExitSenseTypography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.signalTeal,
                                letterSpacing = 0.9.sp
                            )
                            Text(
                                text = "Digital Tourist ID",
                                style = ExitSenseTypography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.textPrimary
                            )
                        }
                    }

                    TouristIdStatusBadge(status = touristId.status)
                }

                ExitSenseDivider(modifier = Modifier.padding(vertical = 18.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.surfaceSubtle)
                        .border(1.dp, palette.border, RoundedCornerShape(16.dp))
                        .padding(16.dp)
                ) {
                    Text(
                        text = "HOLDER",
                        style = ExitSenseTypography.labelSmall,
                        color = palette.textMuted,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.8.sp
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = touristId.fullName,
                        style = ExitSenseTypography.headlineMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "PUBLIC ID",
                                style = ExitSenseTypography.labelSmall,
                                color = palette.textMuted,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.8.sp
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = touristId.publicId,
                                style = ExitSenseTypography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                color = palette.signalBlue
                            )
                        }

                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "ISSUED",
                                style = ExitSenseTypography.labelSmall,
                                color = palette.textMuted,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.8.sp
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = issuedFormatted,
                                style = ExitSenseTypography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = palette.textPrimary
                            )
                        }
                    }

                    if (touristId.expiresAtEpochMs != null) {
                        ExitSenseDivider(modifier = Modifier.padding(vertical = 10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "VALID UNTIL",
                                style = ExitSenseTypography.labelSmall,
                                color = palette.textMuted,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = expiresFormatted,
                                style = ExitSenseTypography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = if (touristId.status == TouristIdStatus.EXPIRED) StatusError else palette.textPrimary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(22.dp))

                // Pure white crisp QR presentation frame to guarantee scan contrast in Dark & Light Mode
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = Color.White,
                        border = BorderStroke(1.dp, Color(0xFFE2E8F0))
                    ) {
                        Box(
                            modifier = Modifier.padding(16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (qrBitmap != null) {
                                Image(
                                    bitmap = qrBitmap.asImageBitmap(),
                                    contentDescription = "Digital Tourist ID QR code",
                                    modifier = Modifier.size(192.dp)
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(192.dp)
                                        .background(Color.White),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.QrCode2,
                                        contentDescription = "Loading QR code",
                                        tint = Color.Gray,
                                        modifier = Modifier.size(48.dp)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = palette.signalTeal,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Offline QR presentation · Scan to view ID details",
                            style = ExitSenseTypography.bodySmall,
                            color = palette.textSecondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun TouristIdEmptyState(
    onCreateId: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = rememberSignalPalette()

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.border)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(palette.signalBlue.copy(alpha = if (palette.isDark) 0.16f else 0.10f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Badge,
                    contentDescription = null,
                    tint = palette.signalBlue,
                    modifier = Modifier.size(30.dp)
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            Text(
                text = "Digital Tourist ID",
                style = ExitSenseTypography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Create your offline-ready tourist identity pass and QR presentation card for quick travel verification.",
                style = ExitSenseTypography.bodyMedium,
                color = palette.textSecondary,
                textAlign = TextAlign.Center,
                lineHeight = 20.sp
            )

            Spacer(modifier = Modifier.height(22.dp))

            PremiumButton(
                text = "Create Digital Tourist ID",
                icon = Icons.Rounded.Add,
                onClick = onCreateId
            )
        }
    }
}
