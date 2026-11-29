package com.lhordkent.drivealert

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import com.lhordkent.drivealert.ui.DriveAlertApp
import com.lhordkent.drivealert.ui.theme.DarkPalette
import com.lhordkent.drivealert.ui.theme.DriveAlertTheme
import com.lhordkent.drivealert.ui.theme.LightPalette

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val appearance = getSharedPreferences("appearance", MODE_PRIVATE)
        var darkTheme by mutableStateOf(appearance.getBoolean("darkTheme", true))
        applyWindowAppearance(darkTheme)
        setContent {
            DriveAlertTheme(
                darkTheme = darkTheme,
                onDarkThemeChange = { dark ->
                    appearance.edit().putBoolean("darkTheme", dark).apply()
                    applyWindowAppearance(dark)
                    darkTheme = dark
                },
            ) {
                DriveAlertApp()
            }
        }
    }

    private fun applyWindowAppearance(darkTheme: Boolean) {
        val background = (if (darkTheme) DarkPalette else LightPalette).ink.toArgb()
        val bars = if (darkTheme) {
            SystemBarStyle.dark(Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(Color.TRANSPARENT, DarkPalette.ink.toArgb())
        }
        window.setBackgroundDrawable(ColorDrawable(background))
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
    }
}
