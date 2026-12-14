package `in`.balmitra.ai

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DemoJourneyTest {
    @get:Rule val compose = createEmptyComposeRule()
    private lateinit var scenario: ActivityScenario<MainActivity>

    @Before
    fun resetData() {
        runBlocking {
            val app = ApplicationProvider.getApplicationContext<BalMitraApp>()
            app.parentAuth.logout()
            app.repository.clearAll(false)
            app.repository.setPref("language", "en")
        }
        scenario = ActivityScenario.launch(MainActivity::class.java)
        compose.waitForIdle()
    }

    @After
    fun close() {
        scenario.close()
    }

    @Test
    fun languageChoicePersistsBeforeLoginAndShowsGoogleSignIn() {
        compose.waitUntil(10000) { compose.onAllNodesWithText("मराठी").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("मराठी").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("तुमची भाषा निवडा").assertExists()
        scenario.recreate()
        compose.waitForIdle()
        compose.onNodeWithText("तुमची भाषा निवडा").assertExists()
        compose.onNodeWithText("हिन्दी").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("अपनी भाषा चुनें").assertExists()
        compose.onNodeWithText("English").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Continue").performScrollTo().performClick()
        compose.waitUntil(10000) { compose.onAllNodesWithText("Continue with Google").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Continue with Google").assertIsEnabled()
    }
}
