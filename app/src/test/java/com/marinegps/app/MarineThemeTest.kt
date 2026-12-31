package com.marinegps.app

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.*
import org.junit.Test

class MarineThemeTest {
    private fun contrast(fg: Color, bg: Color, minimum: Float = 4.5f) {
        val a = fg.compositeOver(bg).luminance()
        val b = bg.luminance()
        val ratio = (maxOf(a, b) + .05f) / (minOf(a, b) + .05f)
        assertTrue("$fg on $bg has contrast $ratio, expected $minimum or more", ratio >= minimum)
    }

    @Test fun daylightSurfacesAreMutedAndSeparateFromTheText() = with(MarineDay) {
        assertTrue(isDay)
        assertEquals(background, surface)
        assertTrue(background.luminance() in 0.60f..0.75f)
        assertTrue(surfaceContainerHighest.luminance() > background.luminance())
        for (bg in listOf(background, surface, surfaceContainer, surfaceContainerHigh,
            surfaceContainerHighest, surfaceContainerLow, surfaceContainerLowest, surfaceDim, primaryContainer)) {
            assertTrue(bg.luminance() < .86f)
            for (text in listOf(onSurface, onSurfaceVariant, primary, error)) contrast(text, bg)
        }
        contrast(onBackground, background)
        contrast(onPrimaryContainer, primaryContainer)
        contrast(onSecondaryContainer, secondaryContainer)
        contrast(onPrimary, primary)
        contrast(onError, error)
        contrast(onErrorContainer, errorContainer)
        contrast(inverseOnSurface, inverseSurface)
        contrast(inversePrimary, inverseSurface)
        contrast(outline, background, 3f)
    }

    @Test fun riskLabelsAndMarkersStandOutInDaylight() = with(MarineDay) {
        for (risk in listOf(plots.calmer, plots.caution, plots.danger)) {
            contrast(risk, primaryContainer)
            contrast(risk, surfaceContainer)
            contrast(risk, risk.copy(alpha = .12f).compositeOver(surfaceContainer))
        }
        val markers = listOf(plots.trail, plots.goal, plots.start, plots.anchor, plots.bearing,
            plots.hazard, plots.fish, plots.sea) + (1..7).map(plots::satellite)
        for (marker in markers) contrast(marker, background, 3f)
        for (bar in listOf(plots.weakSignal, plots.weakOverlap, plots.caution.copy(alpha = plots.weakCautionAlpha))) {
            contrast(bar, surfaceContainer, 3f)
        }
    }

    @Test fun nightModeKeepsItsOriginalColors() = with(MarineNight) {
        assertFalse(isDay)
        assertEquals(Color(0xFF65DBC0), primary)
        assertEquals(Color(0xFF204C47), secondaryContainer)
        assertEquals(Color(0xFFFF9B98), plots.danger)
        assertEquals(Color(0xFFC7A5FF), plots.fish)
        assertEquals(Color(0xFF42A5F5), plots.satellite(1))
    }

    @Test fun extremeLabelsAreReadableAgainstBothChartThemes() {
        for (theme in listOf(MarineDay,MarineNight)) with(theme) {
            for (color in listOf(plots.minimum,plots.maximum)) {
                for (bg in listOf(surface,surfaceContainer,surfaceContainerHighest)) contrast(color,bg)
            }
        }
    }
}
