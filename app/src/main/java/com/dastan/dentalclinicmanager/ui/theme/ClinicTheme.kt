package com.dastan.dentalclinicmanager.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Navy = Color(0xFF163B63)
val Teal = Color(0xFF36AFA3)
val Sage = Color(0xFF91AA91)
val Ivory = Color(0xFFF6F7F2)
val StatusPaidBg = Color(0xFFE4F4EA)
val StatusPaidText = Color(0xFF167447)
val StatusUnpaidBg = Color(0xFFF3F0E9)
val StatusUnpaidText = Color(0xFF665C4E)
val DangerRed = Color(0xFFB3261E)
val WarningAmber = Color(0xFFB26A00)
val CarrierKorekBlue = Color(0xFF477FB8)
val CarrierAsiacellRed = Color(0xFFE56B70)
val WhatsAppGreen = Color(0xFF25D366)

private val ClinicColorScheme = lightColorScheme(
    primary = Navy,
    secondary = Teal,
    tertiary = Sage,
    background = Ivory,
    surface = Color.White,
    onPrimary = Color.White,
    onSecondary = Color.White,
    onBackground = Navy,
    onSurface = Navy
)

@Composable
fun DentalClinicTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ClinicColorScheme,
        typography = Typography(),
        content = content
    )
}
