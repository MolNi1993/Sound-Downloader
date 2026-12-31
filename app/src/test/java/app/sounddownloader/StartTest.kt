package app.sounddownloader

import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/** Starts the real app and walks through its screens. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 34, 35, 36, 37], qualifiers = "w412dp-h892dp-xhdpi")
class StartTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val app: SoundApp = ApplicationProvider.getApplicationContext()

    private fun text(id: Int, vararg args: Any) = Languages.wrap(app, app.graph.settings.value.language).getString(id, *args)

    /** Waits for work outside of Compose: background threads and what they send back to the main thread. */
    private fun waitFor(condition: () -> Boolean) = compose.waitUntil(10_000) {
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        condition()
    }

    private fun passLanguageScreen() {
        if (BuildConfig.ASK_LANGUAGE) compose.onNodeWithText(text(R.string.continue_button)).performClick()
    }

    @Test
    fun startsAndOpensEveryScreen() {
        ActivityScenario.launch(MainActivity::class.java).use {
            assertEquals(BuildConfig.DEFAULT_LANGUAGE, app.graph.settings.value.language)
            if (BuildConfig.ASK_LANGUAGE) compose.onNodeWithText(text(R.string.choose_language)).assertIsDisplayed()
            passLanguageScreen()
            compose.onNodeWithText(text(R.string.welcome_title)).assertIsDisplayed()
            compose.onNodeWithText(text(R.string.reset)).assertIsDisplayed()
            compose.onNodeWithText(text(R.string.exit)).assertIsDisplayed()
            compose.onNodeWithContentDescription(text(R.string.menu)).performClick()
            compose.onNodeWithText(text(R.string.settings)).performClick()
            // The language list is closed at first.
            assertEquals(0, compose.onAllNodesWithText("Русский").fetchSemanticsNodes().size)
            compose.onNodeWithText(text(R.string.language_open)).performScrollTo().performClick()
            compose.onNodeWithText("Русский").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText(text(R.string.log_open)).performScrollTo().performClick()
            compose.waitUntil(5000) { compose.onAllNodesWithText("debug_", substring = true).fetchSemanticsNodes().isNotEmpty() }
            compose.onAllNodesWithText("debug_", substring = true).onFirst().performClick()
            compose.onNodeWithText(text(R.string.share)).assertIsDisplayed()
        }
    }

    @Test
    fun changesTheLanguage() {
        ActivityScenario.launch(MainActivity::class.java).use {
            passLanguageScreen()
            compose.onNodeWithContentDescription(text(R.string.menu)).performClick()
            compose.onNodeWithText(text(R.string.settings)).performClick()
            compose.onNodeWithText(text(R.string.language_open)).performScrollTo().performClick()
            compose.onNodeWithText("Français").performScrollTo().performClick()
            compose.onNodeWithText("Paramètres").assertIsDisplayed()
        }
    }

    @Test
    fun opensASharedListAndResetsIt() {
        val uri = Uri.parse("content://test/list.html")
        val html = "<html><h1>My list</h1><h3>Bells</h3><a href='https://freesound.org/people/tester/sounds/1/'>Big bell</a></html>"
        Shadows.shadowOf(app.contentResolver).registerInputStreamSupplier(uri) { html.byteInputStream() }
        app.graph.settings.update { it.copy(languageChosen = true) }
        val intent = Intent(Intent.ACTION_VIEW, uri, app, MainActivity::class.java)
        ActivityScenario.launch<MainActivity>(intent).use {
            waitFor { app.graph.store.items.isNotEmpty() }
            compose.onNodeWithText("Big bell").assertIsDisplayed()
            compose.onNodeWithText(text(R.string.reset)).performClick()
            compose.onAllNodesWithText(text(R.string.reset))[1].performClick()
            waitFor { app.graph.store.items.isEmpty() }
            compose.onNodeWithText(text(R.string.welcome_title)).assertIsDisplayed()
        }
        assertTrue(app.graph.store.items.isEmpty())
    }
}
