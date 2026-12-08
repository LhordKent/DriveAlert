package com.lhordkent.drivealert.auth

import android.content.Context
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.platform.app.InstrumentationRegistry
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.lhordkent.drivealert.data.profile.FirestoreUserProfileRepository
import com.lhordkent.drivealert.data.profile.UserProfileUpdate
import com.lhordkent.drivealert.data.profile.UserRole
import com.lhordkent.drivealert.postauth.PostAuthViewModel
import com.lhordkent.drivealert.ui.DriveAlertApp
import com.lhordkent.drivealert.ui.theme.DriveAlertTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

class RegistrationBackendTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun requireEmulators() {
        assumeTrue(
            "Requires the isolated Android and Firebase emulators",
            InstrumentationRegistry.getArguments().getString("auditSerial") == "emulator-5556"
                && Build.HARDWARE == "ranchu",
        )
    }

    @Test
    fun verificationCreatesProfilesWithAndWithoutSuffixAndProfileEditsPreserveIt() = runBlocking {
        requireEmulators()
        val profiles = FirestoreUserProfileRepository(firestore)
        val context = instrumentation.targetContext
        val preferencesName = "registration-backend-test"
        val pending = PendingRegistrationStore(context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE))
        val factory = AuthViewModelFactory(profiles, pendingRegistrationStore = pending)
        val store = ViewModelStore()
        val displayedModel = mutableStateOf<AuthViewModel?>(null)
        val emailClientApp = FirebaseApp.initializeApp(context, FirebaseApp.getInstance().options, "verification-client")
        val emailClient = FirebaseAuth.getInstance(emailClientApp).apply { useEmulator("10.0.2.2", 9195) }
        auth.signOut()

        try {
            composeRule.setContent {
                DriveAlertTheme {
                    displayedModel.value?.let { model ->
                        DriveAlertApp(callbacks = model.callbacks, operationState = model.state, sessionState = model.sessionState)
                    }
                }
            }
            for ((enteredSuffix, savedSuffix) in listOf(" 3rd " to "3rd", " " to null)) {
                val email = "android-signup-${UUID.randomUUID()}@example.test"
                val signup = SignUpInput("Mára", "Anne-Marie", "O'Neil", "12345678901", email, "Safe-drive", "Safe-drive", enteredSuffix)
                val viewModel = withContext(Dispatchers.Main) {
                    ViewModelProvider(store, factory)[AuthViewModel::class.java]
                }
                withContext(Dispatchers.Main) {
                    viewModel.callbacks.onSignUp(signup.copy(password = "safe-drive", confirmPassword = "safe-drive"))
                    assertEquals(AuthValidation.SIGN_UP_PASSWORD_REQUIREMENTS, viewModel.state.errorMessage)
                    assertNull(auth.currentUser)
                    viewModel.callbacks.onSignUp(signup)
                }
                viewModel.awaitState { state.successMessage?.startsWith("Verification email sent") == true }
                val user = checkNotNull(auth.currentUser)
                assertFalse(user.isEmailVerified)
                assertEquals(savedSuffix, checkNotNull(pending.read(user.uid, email)).suffix)

                val restored = withContext(Dispatchers.Main) {
                    store.clear()
                    ViewModelProvider(store, factory)[AuthViewModel::class.java].also { displayedModel.value = it }
                }
                composeRule.onNodeWithText("Verify your email").assertIsDisplayed()
                composeRule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
                emailClient.applyActionCode(emailVerificationCode(email)).await()
                assertFalse(user.isEmailVerified)
                composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
                restored.awaitState { sessionState.user?.uid == user.uid }

                val profileRef = firestore.collection("users").document(user.uid)
                val profile = profileRef.get(Source.SERVER).await()
                assertEquals("O'Neil", profile.getString("lastName"))
                assertEquals(savedSuffix, profile.getString("suffix"))
                assertEquals(savedSuffix != null, profile.contains("suffix"))
                assertNull(pending.read(user.uid, email))
                val code = checkNotNull(profile.getString("connectionCode"))
                val codeRef = firestore.collection("connectionCodes").document(code)
                assertEquals(
                    listOfNotNull("Mára Anne-Marie O'Neil", savedSuffix).joinToString(" "),
                    codeRef.get(Source.SERVER).await().getString("displayName"),
                )

                profiles.update(user.uid, UserProfileUpdate("Mára", "Anne-Marie", "Reyes", "12345678901"))
                assertEquals(savedSuffix, profileRef.get(Source.SERVER).await().getString("suffix"))
                assertEquals(
                    listOfNotNull("Mára Anne-Marie Reyes", savedSuffix).joinToString(" "),
                    codeRef.get(Source.SERVER).await().getString("displayName"),
                )

                // Exercise both adding a suffix to an older profile and changing a saved one.
                val edit = UserProfileUpdate("Mára", "Anne-Marie", "Reyes", "12345678901")
                profiles.update(user.uid, edit.copy(suffix = " Jr. "))
                assertEquals("Jr.", profileRef.get(Source.SERVER).await().getString("suffix"))
                assertEquals("Mára Anne-Marie Reyes Jr.", codeRef.get(Source.SERVER).await().getString("displayName"))

                profiles.update(user.uid, edit.copy(suffix = "   "))
                assertFalse(profileRef.get(Source.SERVER).await().contains("suffix"))
                assertEquals("Mára Anne-Marie Reyes", codeRef.get(Source.SERVER).await().getString("displayName"))
                withContext(Dispatchers.Main) { store.clear() }
                auth.signOut()
            }
        } finally {
            withContext(Dispatchers.Main) { store.clear() }
            emailClientApp.delete()
            auth.signOut()
            context.deleteSharedPreferences(preferencesName)
        }
    }

    @Test
    fun verifiedWebSignupKeepsItsDetailsWhenAndroidSignsInFirst() = runBlocking {
        requireEmulators()
        val browserEmail = InstrumentationRegistry.getArguments().getString("webSignupEmail")
        val email = browserEmail ?: "web-to-android-${UUID.randomUUID()}@example.test"
        val password = "Password123!"
        val profiles = FirestoreUserProfileRepository(firestore)
        auth.signOut()
        try {
            if (browserEmail == null) {
                val pending = checkNotNull(auth.createUserWithEmailAndPassword(email, password).await().user)
                firestore.collection("pendingRegistrations").document(pending.uid).set(mapOf(
                    "firstName" to "Mara", "middleName" to "Luz", "lastName" to "Santos",
                    "suffix" to "III", "phoneNumber" to "09000000000",
                )).await()
                pending.sendEmailVerification().await()
                auth.applyActionCode(emailVerificationCode(email)).await()
                auth.signOut()
            }
            val user = checkNotNull(auth.signInWithEmailAndPassword(email, password).await().user)
            val profileRef = firestore.collection("users").document(user.uid)
            val draftRef = firestore.collection("pendingRegistrations").document(user.uid)
            assertFalse(profileRef.get(Source.SERVER).await().exists())
            assertEquals("III", draftRef.get(Source.SERVER).await().getString("suffix"))

            val model = withContext(Dispatchers.Main) {
                PostAuthViewModel(userProfileRepository = profiles).apply {
                    bindCloudProfile(user.uid, user.displayName.orEmpty(), user.email.orEmpty())
                }
            }
            try {
                withTimeout(15_000) {
                    while (!withContext(Dispatchers.Main) { model.state.userRole == UserRole.TRUSTED_CONTACT }) delay(50)
                }
                val profile = profileRef.get(Source.SERVER).await()
                assertEquals("Mara", profile.getString("firstName"))
                assertEquals("Luz", profile.getString("middleName"))
                assertEquals("Santos", profile.getString("lastName"))
                assertEquals("III", profile.getString("suffix"))
                assertEquals("09000000000", profile.getString("phoneNumber"))
                assertEquals(email, profile.getString("email"))
                assertEquals("TRUSTED_CONTACT", profile.getString("userRole"))
                assertFalse(draftRef.get(Source.SERVER).await().exists())
                val code = checkNotNull(profile.getString("connectionCode"))
                assertEquals("Mara Luz Santos III", firestore.collection("connectionCodes").document(code)
                    .get(Source.SERVER).await().getString("displayName"))
                assertEquals(code, profiles.ensureProfile(user.uid, "Different fallback", email))
            } finally {
                withContext(Dispatchers.Main) { model.clearForSignOut() }
            }
        } finally {
            auth.signOut()
        }
    }

    private suspend fun AuthViewModel.awaitState(isReady: AuthViewModel.() -> Boolean) {
        withTimeout(25_000) {
            while (!withContext(Dispatchers.Main) {
                assertNull(state.errorMessage)
                isReady()
            }) {
                delay(100)
            }
        }
    }

    private fun emailVerificationCode(email: String): String {
        val url = URL("http://10.0.2.2:9195/emulator/v1/projects/drivealert-lhordkent/oobCodes")
        val connection = url.openConnection() as HttpURLConnection
        connection.connectTimeout = 5_000
        connection.readTimeout = 5_000
        try {
            assertEquals(200, connection.responseCode)
            val response = connection.inputStream.bufferedReader().use { it.readText() }
            val codes = JSONObject(response).getJSONArray("oobCodes")
            val code = (0 until codes.length()).map(codes::getJSONObject).lastOrNull {
                it.getString("email") == email && it.getString("requestType") == "VERIFY_EMAIL"
            }
            assertNotNull("Firebase emulator did not generate a verification code", code)
            return checkNotNull(code).getString("oobCode")
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        private val auth by lazy { FirebaseAuth.getInstance().apply { useEmulator("10.0.2.2", 9195) } }
        private val firestore by lazy { FirebaseFirestore.getInstance().apply { useEmulator("10.0.2.2", 8185) } }
    }
}
