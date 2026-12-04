package com.example.spotifywidgets.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.spotifywidgets.R

val GoogleSansFamily = FontFamily(
  Font(R.font.google_sans_regular, FontWeight.Normal),
  Font(R.font.google_sans_medium, FontWeight.Medium),
  Font(R.font.google_sans_medium, FontWeight.SemiBold),
  Font(R.font.google_sans_medium, FontWeight.Bold),
)

private val BaseTypography = Typography()

val Typography =
  Typography(
    displayLarge = BaseTypography.displayLarge.copy(fontFamily = GoogleSansFamily),
    displayMedium = BaseTypography.displayMedium.copy(fontFamily = GoogleSansFamily),
    displaySmall = BaseTypography.displaySmall.copy(fontFamily = GoogleSansFamily),
    headlineLarge = BaseTypography.headlineLarge.copy(fontFamily = GoogleSansFamily),
    headlineMedium = BaseTypography.headlineMedium.copy(fontFamily = GoogleSansFamily),
    headlineSmall = BaseTypography.headlineSmall.copy(fontFamily = GoogleSansFamily),
    titleLarge = BaseTypography.titleLarge.copy(fontFamily = GoogleSansFamily),
    titleMedium = BaseTypography.titleMedium.copy(fontFamily = GoogleSansFamily),
    titleSmall = BaseTypography.titleSmall.copy(fontFamily = GoogleSansFamily),
    bodyLarge =
      TextStyle(
        fontFamily = GoogleSansFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.25.sp,
      ),
    bodyMedium = BaseTypography.bodyMedium.copy(fontFamily = GoogleSansFamily),
    bodySmall = BaseTypography.bodySmall.copy(fontFamily = GoogleSansFamily),
    labelLarge = BaseTypography.labelLarge.copy(fontFamily = GoogleSansFamily),
    labelMedium = BaseTypography.labelMedium.copy(fontFamily = GoogleSansFamily),
    labelSmall = BaseTypography.labelSmall.copy(fontFamily = GoogleSansFamily),
  )
