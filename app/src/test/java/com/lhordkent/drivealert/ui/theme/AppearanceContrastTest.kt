package com.lhordkent.drivealert.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceContrastTest {
    @Test
    fun textAndWarningStagesAreReadableInBothAppearances() {
        for (palette in listOf(DarkPalette, LightPalette)) {
            assertReadable("Primary text", palette.textPrimary, palette.ink)
            assertReadable("Supporting text", palette.textMuted, palette.surfaceStrong)
            assertReadable("Primary button", OnDriveRed, palette.action)
            assertReadable("Active monitoring button", palette.ink, palette.success)
            assertReadable("Success", palette.success, palette.successSoft)
            assertReadable("Stage 1", palette.info, palette.infoSoft)
            assertReadable("Stage 2", palette.warning, palette.warningSoft)
            assertReadable("Stage 3", palette.signal, palette.signalSoft)
        }
    }

    private fun assertReadable(label: String, foreground: Color, background: Color) {
        val foregroundLuminance = foreground.luminance()
        val backgroundLuminance = background.luminance()
        val ratio = (maxOf(foregroundLuminance, backgroundLuminance) + 0.05f) /
            (minOf(foregroundLuminance, backgroundLuminance) + 0.05f)
        assertTrue("$label has a contrast ratio of $ratio", ratio >= 4.5f)
    }
}
