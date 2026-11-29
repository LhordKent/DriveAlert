package com.lhordkent.drivealert.postauth

import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.lhordkent.drivealert.data.profile.UserProfileUpdate
import com.lhordkent.drivealert.ui.postauth.AccountScreen
import com.lhordkent.drivealert.ui.theme.DriveAlertTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class AccountScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun editProfilePrefillsSuffixAndSubmitsTheEditedValue() {
        var captured: UserProfileUpdate? = null
        compose.setContent {
            DriveAlertTheme {
                AccountScreen(
                    firstName = "Mara",
                    middleName = "",
                    lastName = "Santos",
                    suffix = "Jr.",
                    phoneNumber = "12345678901",
                    displayName = "Mara Santos Jr.",
                    email = "mara@example.test",
                    connectionCode = "",
                    profileErrorMessage = null,
                    isProfileUpdating = false,
                    profileUpdateSuccessMessage = null,
                    profileUpdateErrorMessage = null,
                    onUpdateProfile = { captured = it },
                    onBack = {},
                )
            }
        }

        compose.onNodeWithText("Edit profile").performScrollTo().performClick()
        val suffix = compose.onNodeWithText("Suffix (optional)")
        suffix.performScrollTo().assertTextContains("Jr.").performTextReplacement("Sr.")
        compose.onNodeWithText("Cancel").performScrollTo().performClick()
        compose.runOnIdle { assertNull(captured) }

        compose.onNodeWithText("Edit profile").performScrollTo().performClick()
        suffix.performScrollTo().assertTextContains("Jr.").performTextReplacement("3rd")
        compose.onNodeWithText("Save changes").performScrollTo().performClick()
        compose.runOnIdle { assertEquals("3rd", captured?.suffix) }
    }
}
