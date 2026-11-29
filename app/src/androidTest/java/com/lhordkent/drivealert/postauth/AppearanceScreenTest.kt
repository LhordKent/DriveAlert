package com.lhordkent.drivealert.postauth

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.view.WindowCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.lhordkent.drivealert.MainActivity
import com.lhordkent.drivealert.ui.postauth.ScrollableScreen
import com.lhordkent.drivealert.ui.postauth.SettingsScreen
import com.lhordkent.drivealert.ui.theme.DarkPalette
import com.lhordkent.drivealert.ui.theme.DriveAlertTheme
import com.lhordkent.drivealert.ui.theme.Ink
import com.lhordkent.drivealert.ui.theme.LightPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class AppearanceScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun settingsSwitchesTheScreenAndMaterialColorsInBothViews() {
        var darkTheme by mutableStateOf(true)
        var accountView by mutableStateOf(UserView.DRIVER)
        var background = Color.Unspecified
        var materialBackground = Color.Unspecified
        compose.setContent {
            DriveAlertTheme(darkTheme, onDarkThemeChange = { darkTheme = it }) {
                val screenColor = Ink
                val materialColor = MaterialTheme.colorScheme.background
                SideEffect {
                    background = screenColor
                    materialBackground = materialColor
                }
                ScrollableScreen("Settings", {}) {
                    SettingsScreen(accountView, { accountView = UserView.TRUSTED_CONTACT }, {}, {}, {}, {}, {}, {})
                }
            }
        }
        compose.onNodeWithText("Dark").assertIsSelected()
        compose.runOnIdle { assertEquals(DarkPalette.ink, background) }
        compose.onNodeWithText("Light").performScrollTo().performClick().assertIsSelected()
        compose.runOnIdle {
            assertEquals(LightPalette.ink, background)
            assertEquals(background, materialBackground)
        }
        compose.onNodeWithText("Switch to Trusted Contact view").performScrollTo().performClick()
        compose.onNodeWithText("Light").assertIsSelected()
        compose.onNodeWithText("Dark").performScrollTo().performClick().assertIsSelected()
        compose.runOnIdle { assertEquals(DarkPalette.ink, background) }
    }

    @Test
    fun activityUsesTheSavedLightThemeForSystemBarsAfterRecreation() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val preferences = context.getSharedPreferences("appearance", Context.MODE_PRIVATE)
        val previous = preferences.getBoolean("darkTheme", true).takeIf { preferences.contains("darkTheme") }
        preferences.edit().putBoolean("darkTheme", false).commit()
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.recreate()
                scenario.onActivity { activity ->
                    assertTrue(WindowCompat.getInsetsController(activity.window, activity.window.decorView).isAppearanceLightStatusBars)
                }
            }
        } finally {
            preferences.edit().apply {
                if (previous == null) remove("darkTheme") else putBoolean("darkTheme", previous)
            }.commit()
        }
    }
}
