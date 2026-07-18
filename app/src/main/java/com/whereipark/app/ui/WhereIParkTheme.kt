package com.whereipark.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.googlefonts.Font
import androidx.compose.ui.text.googlefonts.GoogleFont
import com.whereipark.app.R

private val fontProvider = GoogleFont.Provider(
    providerAuthority = "com.google.android.gms.fonts",
    providerPackage = "com.google.android.gms",
    certificates = R.array.com_google_android_gms_fonts_certs
)

private val dmSans = GoogleFont("DM Sans")

private val DmSansFontFamily = FontFamily(
    Font(googleFont = dmSans, fontProvider = fontProvider, weight = FontWeight.Normal),
    Font(googleFont = dmSans, fontProvider = fontProvider, weight = FontWeight.Medium),
    Font(googleFont = dmSans, fontProvider = fontProvider, weight = FontWeight.SemiBold),
    Font(googleFont = dmSans, fontProvider = fontProvider, weight = FontWeight.Bold),
)

private val defaultTypography = Typography()

private val AppTypography = Typography(
    displayLarge = defaultTypography.displayLarge.copy(fontFamily = DmSansFontFamily),
    displayMedium = defaultTypography.displayMedium.copy(fontFamily = DmSansFontFamily),
    displaySmall = defaultTypography.displaySmall.copy(fontFamily = DmSansFontFamily),
    headlineLarge = defaultTypography.headlineLarge.copy(fontFamily = DmSansFontFamily),
    headlineMedium = defaultTypography.headlineMedium.copy(fontFamily = DmSansFontFamily),
    headlineSmall = defaultTypography.headlineSmall.copy(fontFamily = DmSansFontFamily),
    titleLarge = defaultTypography.titleLarge.copy(fontFamily = DmSansFontFamily),
    titleMedium = defaultTypography.titleMedium.copy(fontFamily = DmSansFontFamily),
    titleSmall = defaultTypography.titleSmall.copy(fontFamily = DmSansFontFamily),
    bodyLarge = defaultTypography.bodyLarge.copy(fontFamily = DmSansFontFamily),
    bodyMedium = defaultTypography.bodyMedium.copy(fontFamily = DmSansFontFamily),
    bodySmall = defaultTypography.bodySmall.copy(fontFamily = DmSansFontFamily),
    labelLarge = defaultTypography.labelLarge.copy(fontFamily = DmSansFontFamily),
    labelMedium = defaultTypography.labelMedium.copy(fontFamily = DmSansFontFamily),
    labelSmall = defaultTypography.labelSmall.copy(fontFamily = DmSansFontFamily),
)

private val WhereIParkLightColors = lightColorScheme(
    primary = Color(0xFF156C5B),
    onPrimary = Color.White,
    secondary = Color(0xFF6F5B9A),
    onSecondary = Color.White,
    tertiary = Color(0xFFB65F2A),
    onTertiary = Color.White,
    background = Color(0xFFF7F4ED),
    onBackground = Color(0xFF1B1E1C),
    surface = Color(0xFFFDFBF8),
    onSurface = Color(0xFF1B1E1C),
    surfaceVariant = Color(0xFFE4E0D8),
    onSurfaceVariant = Color(0xFF464A45),
    error = Color(0xFFB3261E),
    onError = Color.White
)

private val WhereIParkDarkColors = darkColorScheme(
    primary = Color(0xFF7FCFBB),
    onPrimary = Color(0xFF00382E),
    secondary = Color(0xFFCBB9FF),
    onSecondary = Color(0xFF362868),
    tertiary = Color(0xFFFFB68C),
    onTertiary = Color(0xFF5A2900),
    background = Color(0xFF1B1E1C),
    onBackground = Color(0xFFE4E3DE),
    surface = Color(0xFF24272A),
    onSurface = Color(0xFFE4E3DE),
    surfaceVariant = Color(0xFF464A45),
    onSurfaceVariant = Color(0xFFC5C8C2),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005)
)

@Composable
fun WhereIParkTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) WhereIParkDarkColors else WhereIParkLightColors,
        typography = AppTypography,
        content = content
    )
}
