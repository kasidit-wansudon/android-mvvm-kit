package com.oakstack.mvvmkit

import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import com.oakstack.mvvmkit.data.ApiUrl
import com.oakstack.mvvmkit.server.DevServer
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The whole app as it is, with only the address of the server exchanged. */
@HiltAndroidTest
@UninstallModules(ApiUrlModule::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, qualifiers = "w411dp-h891dp")
class AppTest {
    init {
        FakeAndroidKeyStore.install()
    }

    private val server = DevServer().apply {
        addAccount("Mali", "mali@example.com", "pw")
        addAccount("Somchai", "somchai@example.com", "pw")
    }

    @BindValue @ApiUrl @JvmField val apiUrl: String = server.url

    @get:Rule(order = 0) val hilt = HiltAndroidRule(this)
    @get:Rule(order = 1) val ui = createAndroidComposeRule<MainActivity>()

    @AfterTest fun stop() = server.close()

    private fun waitFor(text: String) =
        ui.waitUntil("\"$text\" is on the screen", 10_000) { ui.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }
    private fun input(label: String) = ui.onNode(hasText(label) and hasSetTextAction())
    private fun tap(text: String) {
        ui.waitUntil("\"$text\" can be tapped", 10_000) { ui.onAllNodes(hasText(text) and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText(text).performClick()
    }

    private fun pullDown() = ui.onNodeWithText("Appearance").performTouchInput { swipeDown(startY = 0f, endY = 1000f) }

    private fun signIn() {
        waitFor("Sign in")
        input("E-mail").performTextInput("mali@example.com")
        input("Password").performTextInput("pw")
        tap("Sign in")
        waitFor("Mali")
    }

    @Test fun `sign in, change the profile, get signed out`() {
        waitFor("Sign in")
        input("E-mail").performTextInput("mali@example.com")
        tap("Sign in")
        waitFor("Must not be empty")
        input("Password").performTextInput("wrong")
        tap("Sign in")
        waitFor("E-mail or password is wrong.")
        input("Password").performTextReplacement("pw")
        tap("Sign in")
        waitFor("Mali")

        tap("Change")
        waitFor("Change profile")
        input("Name").performTextReplacement("Mali Srisuk")
        input("E-mail").performTextReplacement("somchai@example.com")
        tap("Save")
        waitFor("Used by another account")
        ui.activityRule.scenario.recreate() // the phone is turned
        waitFor("Used by another account")
        input("E-mail").performTextReplacement("mali.s@example.com")
        tap("Save")
        waitFor("Profile")
        waitFor("Mali Srisuk")
        waitFor("mali.s@example.com")

        server.endAllSessions()
        pullDown()
        waitFor("Your session has ended. Please sign in again.")
        ui.onNodeWithText("Mali Srisuk").assertDoesNotExist()
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
        assertTrue(ui.activity.isFinishing, "there is nothing behind the login screen")
    }

    @Test fun `a damaged key does not lock the user out`() {
        FakeAndroidKeyStore.damaged = true
        signIn()
    }

    @Test fun `the profile is shown without a network`() {
        signIn()
        server.close()
        pullDown()
        waitFor("No connection. This is what the device knows.")
        ui.onNodeWithText("mali@example.com").assertExists()
        tap("Sign out")
        waitFor("Sign in")
        ui.onNodeWithText("Your session has ended. Please sign in again.").assertDoesNotExist()
    }
}
