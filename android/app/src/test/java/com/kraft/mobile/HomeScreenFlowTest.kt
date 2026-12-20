package com.kraft.mobile

import androidx.compose.ui.test.assertExists
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.kraft.mobile.editor.KraftProject
import com.kraft.mobile.editor.ProjectStore
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * End-to-end UI flow (Robolectric + Compose test): the application opens on
 * the home screen with NO auto-loaded project, the editor is reached only via
 * an explicit creation or open, and the home button returns there.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class HomeScreenFlowTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun setAppContent() {
        composeTestRule.setContent {
            androidx.compose.material3.MaterialTheme(colorScheme = kraftStudioColorScheme()) {
                KraftApp(
                    viewportController = FilamentSceneController(),
                    orientationMode = StudioOrientationMode.AUTOMATIC,
                    onOrientationModeChange = {},
                )
            }
        }
    }

    private fun editorVisible(): Boolean =
        composeTestRule.onAllNodes(hasText("+ Cube")).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun appStartsOnHomeScreenWithoutAutoLoadedProject() {
        setAppContent()

        // Home screen is present…
        composeTestRule.onNodeWithText("KRAFT STUDIO").assertIsDisplayed()
        composeTestRule.onNodeWithText("Nouveau projet", substring = true).assertIsDisplayed()
        // …and the editor (toolbar controls) is NOT.
        assertFalse("l'éditeur ne doit pas s'ouvrir automatiquement", editorVisible())
    }

    @Test
    fun createProjectOpensEditorAndHomeButtonReturns() {
        val context = RuntimeEnvironment.getApplication()
        assertFalse("aucun projet de départ", ProjectStore.list(context).isNotEmpty())

        setAppContent()

        composeTestRule.onNodeWithText("Nouveau projet", substring = true).performClick()
        composeTestRule.onNodeWithText("Créer un projet").assertIsDisplayed()
        composeTestRule.onNodeWithText("Créer").performClick()

        // Editor reached only after the explicit creation.
        assertTrue("l'éditeur doit s'ouvrir après la création", editorVisible())
        composeTestRule.onNodeWithText("Objets & inspecteur ▴").assertIsDisplayed()

        // The created project exists in the store.
        assertTrue(
            "le projet créé doit être persisté",
            ProjectStore.list(context).any { it.name == "Mon jeu" },
        )

        // Back to home through the dedicated button.
        composeTestRule.onNodeWithText("‹ Accueil").performClick()
        composeTestRule.onNodeWithText("Nouveau projet", substring = true).assertIsDisplayed()
        assertFalse("retour à l'accueil : l'éditeur est fermé", editorVisible())
        composeTestRule.onNodeWithText("Mon jeu").assertExists()
    }

    @Test
    fun existingProjectOpensFromHomeList() {
        val context = RuntimeEnvironment.getApplication()
        ProjectStore.save(context, KraftProject.empty("Projet existant"))

        setAppContent()

        composeTestRule.onNodeWithText("Projet existant").performClick()
        assertTrue("le projet existant doit s'ouvrir dans l'éditeur", editorVisible())
    }
}
