package com.marinegps.app

import android.os.Build
import android.view.Window
import androidx.activity.compose.LocalActivity
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat

// Use the same muted canvas for the scaffold and full-screen forecast. Lift
// reading cards slightly above it without introducing white or purple surfaces.
private val canvas = Color(0xFFCFDAD9)
private val ink = Color(0xFF20363D)
private val pine = Color(0xFF225856)
private val paper = Color(0xFFE5ECEA)

internal val MarineDay = lightColorScheme(
    primary = pine, onPrimary = paper,
    primaryContainer = Color(0xFFB9CFCA), onPrimaryContainer = Color(0xFF153D3C),
    inversePrimary = Color(0xFFA2D6CF),
    secondary = Color(0xFF365D64), onSecondary = paper,
    secondaryContainer = Color(0xFFABC7C4), onSecondaryContainer = Color(0xFF153B3E),
    tertiary = Color(0xFF435975), onTertiary = paper,
    tertiaryContainer = Color(0xFFC3D1DE), onTertiaryContainer = Color(0xFF263D54),
    background = canvas, onBackground = ink,
    surface = canvas, onSurface = ink, surfaceTint = pine,
    surfaceVariant = Color(0xFFC3D2D1), onSurfaceVariant = Color(0xFF3B5357),
    surfaceDim = Color(0xFFC4D3D2), surfaceBright = paper,
    surfaceContainerLowest = paper, surfaceContainerLow = Color(0xFFE2E9E7),
    surfaceContainer = Color(0xFFDFE7E5), surfaceContainerHigh = Color(0xFFD9E3E1),
    surfaceContainerHighest = Color(0xFFDCE4E2),
    inverseSurface = Color(0xFF30474B), inverseOnSurface = paper,
    error = Color(0xFF8D363C), onError = Color(0xFFF4E8E6),
    errorContainer = Color(0xFFE8CFCA), onErrorContainer = Color(0xFF61292C),
    outline = Color(0xFF566D72), outlineVariant = Color(0xFFA2B4B3)
)

internal val MarineNight = darkColorScheme(
    primary = Color(0xFF65DBC0), secondaryContainer = Color(0xFF204C47)
)

internal val ColorScheme.isDay get() = surface.luminance() > .4f

// Canvas drawings do not inherit Material colors. Keep the existing night
// markers while using deeper, less saturated inks against the daytime canvas.
internal class PlotInks(day: Boolean) {
    val minimum = if (day) Color(0xFF982E38) else Color(0xFFFF8589)
    val maximum = if (day) Color(0xFF205783) else Color(0xFF83C9FF)
    val fish = if (day) Color(0xFF625782) else Color(0xFFC7A5FF)
    val sea = if (day) Color(0xFF3A6280) else Color(0xFF76C1FC)
    val weakSignal = sea.copy(alpha = if (day) .78f else .42f)
    val weakOverlap = sea.copy(alpha = if (day) .78f else .35f)
    val weakCautionAlpha = if (day) .76f else .55f
    val calmer = if (day) Color(0xFF245947) else Color(0xFF70E6B1)
    val caution = if (day) Color(0xFF764611) else Color(0xFFFFCF72)
    val danger = if (day) MarineDay.error else Color(0xFFFF9B98)
    val trail = if (day) Color(0xFF396891) else Color(0xFF42A5F5)
    val goal = if (day) Color(0xFF965019) else Color(0xFFFF9800)
    val start = if (day) Color(0xFF286643) else Color(0xFF22A65A)
    val hazard = if (day) danger else Color.Red
    val anchor = if (day) calmer else Color(0xFF55C9AD)
    val bearing = if (day) pine else Color(0xFF269B80)
    private val glonass = if (day) Color(0xFFA14B33) else Color(0xFFFF7043)
    private val beidou = if (day) Color(0xFF846115) else Color(0xFFEAB308)
    private val galileo = if (day) Color(0xFF226D65) else Color(0xFF26A69A)
    private val qzss = if (day) Color(0xFF70528C) else Color(0xFFAB78E8)
    private val other = if (day) Color(0xFF53666F) else Color(0xFF9CA3AF)

    fun satellite(system: Int) = when (system) {
        1 -> trail
        3 -> glonass
        5 -> beidou
        6 -> galileo
        4 -> qzss
        else -> other
    }
}

private val dayPlots = PlotInks(true)
private val nightPlots = PlotInks(false)
internal val ColorScheme.plots get() = if (isDay) dayPlots else nightPlots

// The forecast uses a separate Android window. Apply the in-app preference
// to that window too, including when it differs from the device setting.
@Composable
internal fun MarineWindowBars(day: Boolean) {
    val view = LocalView.current
    val window = (view.parent as? DialogWindowProvider)?.window ?: LocalActivity.current?.window ?: return
    DisposableEffect(view, window, day) {
        val controller = WindowCompat.getInsetsController(window, view)
        val oldStatus = controller.isAppearanceLightStatusBars
        val oldNav = controller.isAppearanceLightNavigationBars
        val restoreColors = if (day && Build.VERSION.SDK_INT < 35) lightBarColors(window) else null
        controller.isAppearanceLightStatusBars = day
        controller.isAppearanceLightNavigationBars = day
        onDispose {
            controller.isAppearanceLightStatusBars = oldStatus
            controller.isAppearanceLightNavigationBars = oldNav
            restoreColors?.invoke()
        }
    }
}

// Android 15 draws the app background behind system bars for target SDK 35.
@Suppress("DEPRECATION")
private fun lightBarColors(window: Window): () -> Unit {
    val status = window.statusBarColor
    val nav = window.navigationBarColor
    window.statusBarColor = MarineDay.background.toArgb()
    window.navigationBarColor = MarineDay.surfaceDim.toArgb()
    return {
        window.statusBarColor = status
        window.navigationBarColor = nav
    }
}
