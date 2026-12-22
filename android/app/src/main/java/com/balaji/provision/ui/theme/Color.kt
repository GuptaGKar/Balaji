package com.balaji.provision.ui.theme

import androidx.compose.ui.graphics.Color

// Quick-commerce palette: energetic orange primary with an amber accent and a
// fresh green reserved for in-stock / success states. Product surfaces stay
// white or soft grey so the orange only marks actions and highlights.
val BrandOrange = Color(0xFFFF6B00)
val BrandOrangeDeep = Color(0xFFD95400)
val BrandOrangeContainer = Color(0xFFFFE9D9)
val BrandOrangeOnContainer = Color(0xFF3A1500)
val BrandOrangeLight = Color(0xFFFFB547)

/**
 * The brand orange for words. [BrandOrange] is 2.9:1 on white, too faint for small text; this is
 * 5.4:1 on white, 5.0:1 on the page and 4.6:1 on the peach panels. Buttons, icons and borders
 * keep the bright brand colour.
 */
val BrandOrangeText = Color(0xFFB84600)

val BrandAmber = Color(0xFFFFB547)

val BrandAmberDeep = Color(0xFF6B4E00)
val BrandAmberContainer = Color(0xFFFFF7DB)
val BrandAmberOnContainer = Color(0xFF241A00)

val BrandGreen = Color(0xFF218838)
val BrandGreenDeep = Color(0xFF17662A)
val BrandGreenContainer = Color(0xFFDCFCE7)
val BrandGreenOnContainer = Color(0xFF052E16)

// Light neutrals: the warm peach page the reference board shows behind everything, with white
// cards on top of it. `surface` stays white so a card, a sheet or a dialog is still paper-bright;
// only the page background is tinted. #FFF4EC is brand.softPeach from the brief.
val LightBackground = Color(0xFFFFF4EC)
val LightSurface = Color(0xFFF7F7F5)
val LightSurfaceVariant = Color(0xFFF1F1EE)
val LightOnSurface = Color(0xFF252525)
val LightOnSurfaceVariant = Color(0xFF757575)
val LightOutline = Color(0xFFE3E3E0)
val LightOutlineVariant = Color(0xFFEFEFEC)

// Dark neutrals: warm brown-black, so the orange still reads as the store's colour at night.
// Cool blue-grey made every orange accent look out of place.
val DarkBackground = Color(0xFF14100D)
val DarkSurface = Color(0xFF1E1915)
val DarkSurfaceVariant = Color(0xFF2B241E)
val DarkOnSurface = Color(0xFFF3EAE3)
val DarkOnSurfaceVariant = Color(0xFFC9B9AC)
val DarkOutline = Color(0xFF4A3F36)
val DarkOutlineVariant = Color(0xFF352D26)

/** Brand orange lifted for dark surfaces: 6.7:1 on [DarkSurface], with dark text on top. */
val BrandOrangeOnDark = Color(0xFFFF7A1A)

/**
 * Semantic colours for states that Material's roles do not cover
 * (stock, order status, delivery promise). Kept beside the Material scheme so
 * every screen reads from one source of truth in both light and dark mode.
 */
data class AppColors(
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val onWarning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val info: Color,
    val onInfo: Color,
    val infoContainer: Color,
    val onInfoContainer: Color,
    /** Orange words: links, text buttons, highlighted amounts. Never a fill. */
    val accentText: Color,
    /**
     * The square every product photo sits on. Photos are multiplied by it, so a white background
     * becomes this colour and, in the dark theme, no photo is brighter than it.
     */
    val photoPlate: Color,
    val onPhotoPlate: Color
)

val LightAppColors = AppColors(
    success = BrandGreen,
    onSuccess = Color.White,
    successContainer = BrandGreenContainer,
    onSuccessContainer = BrandGreenOnContainer,
    warning = Color(0xFFB45309),
    onWarning = Color.White,
    warningContainer = Color(0xFFFEF3C7),
    onWarningContainer = Color(0xFF78350F),
    info = Color(0xFF1D4ED8),
    onInfo = Color.White,
    infoContainer = Color(0xFFDBEAFE),
    onInfoContainer = Color(0xFF1E3A8A),
    accentText = BrandOrangeText,
    photoPlate = Color(0xFFF5F2EE),
    onPhotoPlate = Color(0xFF6B5F56)
)

val DarkAppColors = AppColors(
    success = Color(0xFF4ADE80),
    onSuccess = Color(0xFF052E16),
    successContainer = Color(0xFF14532D),
    onSuccessContainer = Color(0xFFBBF7D0),
    warning = Color(0xFFFBBF24),
    onWarning = Color(0xFF3B2500),
    warningContainer = Color(0xFF453100),
    onWarningContainer = Color(0xFFFDE68A),
    info = Color(0xFF93C5FD),
    onInfo = Color(0xFF0B1F45),
    infoContainer = Color(0xFF1E3A8A),
    onInfoContainer = Color(0xFFDBEAFE),
    accentText = BrandOrangeOnDark,
    photoPlate = Color(0xFFD9D0C8),
    onPhotoPlate = Color(0xFF5A4F47)
)
