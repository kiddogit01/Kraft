package com.kraft.mobile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Navigation contract: the application always starts on the home screen and
 * the editor is reachable only through an explicit open/create action.
 */
class StudioRouterTest {

    @Test
    fun startsOnHomeScreen() {
        val router = StudioRouter()
        assertEquals(StudioRoute.Home, router.current)
        assertFalse(router.isEditorOpen)
    }

    @Test
    fun openProjectEntersEditor() {
        val router = StudioRouter()
        router.openProject("project-abc")
        assertEquals(StudioRoute.Editor("project-abc"), router.current)
        assertTrue(router.isEditorOpen)
    }

    @Test
    fun closeEditorReturnsToHome() {
        val router = StudioRouter()
        router.openProject("project-abc")
        router.closeEditor()
        assertEquals(StudioRoute.Home, router.current)
        assertFalse(router.isEditorOpen)
    }

    @Test
    fun closeOnHomeIsANoOp() {
        val router = StudioRouter()
        router.closeEditor()
        assertEquals(StudioRoute.Home, router.current)
    }

    @Test
    fun switchingProjectReplacesTheEditorRoute() {
        val router = StudioRouter()
        router.openProject("first")
        router.openProject("second")
        assertEquals(StudioRoute.Editor("second"), router.current)
    }

    @Test
    fun blankProjectIdIsRejected() {
        val router = StudioRouter()
        assertThrows(IllegalArgumentException::class.java) { router.openProject("  ") }
        assertEquals(StudioRoute.Home, router.current)
    }
}
