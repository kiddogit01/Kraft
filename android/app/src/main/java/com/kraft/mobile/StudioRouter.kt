package com.kraft.mobile

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.runtime.setValue

/**
 * Navigation contract of the application.
 *
 * The app ALWAYS starts on [Home]: no project is loaded or seeded at startup.
 * The editor becomes reachable only through [openProject] (explicit create or
 * open from the home screen) and always returns to [Home] via [closeEditor].
 */
internal sealed interface StudioRoute {
    data object Home : StudioRoute
    data class Editor(val projectId: String) : StudioRoute
}

internal class StudioRouter(initial: StudioRoute = StudioRoute.Home) {
    var current: StudioRoute by mutableStateOf(initial)
        private set

    val isEditorOpen: Boolean get() = current is StudioRoute.Editor

    fun openProject(projectId: String) {
        require(projectId.isNotBlank()) { "Identifiant de projet vide." }
        current = StudioRoute.Editor(projectId)
    }

    fun closeEditor() {
        if (current is StudioRoute.Editor) current = StudioRoute.Home
    }

    companion object {
        /**
         * Survives activity recreation (rotation): the open project id is kept,
         * so rotating the phone returns to the same editor instead of dropping
         * the user back on the home screen.
         */
        val Saver: Saver<StudioRouter, String> = object : Saver<StudioRouter, String> {
            override fun SaverScope.save(value: StudioRouter): String? =
                (value.current as? StudioRoute.Editor)?.projectId

            override fun restore(value: String): StudioRouter =
                StudioRouter(if (value.isBlank()) StudioRoute.Home else StudioRoute.Editor(value))
        }
    }
}
