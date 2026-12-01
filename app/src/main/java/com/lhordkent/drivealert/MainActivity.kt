package com.lhordkent.drivealert

import android.content.Intent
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
    private var checkoutReturnOrder by mutableStateOf<String?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureCheckoutReturn(intent)
    }

    private fun captureCheckoutReturn(intent: Intent) {
        val data = intent.data ?: return
        if (intent.action != Intent.ACTION_VIEW || data.scheme != "drivealert" || data.encodedAuthority != "payments" ||
            data.pathSegments.size != 2 || data.pathSegments[0] != "return") return
        checkoutReturnOrder = data.pathSegments[1].takeIf {
            it.matches(Regex("[a-f0-9]{8}-(?:[a-f0-9]{4}-){3}[a-f0-9]{12}"))
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        captureCheckoutReturn(intent)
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
                DriveAlertApp(checkoutReturnOrder) {
                    checkoutReturnOrder = null
                    setIntent(Intent(intent).setData(null))
                }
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
