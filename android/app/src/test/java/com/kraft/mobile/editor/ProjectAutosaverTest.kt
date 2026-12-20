package com.kraft.mobile.editor

import android.content.Context
import android.os.Looper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.Duration

/**
 * Autosave behaviour: debounced persistence, bounded delay under continuous
 * editing, synchronous flush and failure reporting.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ProjectAutosaverTest {

    private val context: Context
        get() = RuntimeEnvironment.getApplication()

    private lateinit var autosaver: ProjectAutosaver
    private val statuses = mutableListOf<AutosaveStatus>()

    @Before
    fun setUp() {
        statuses.clear()
    }

    @After
    fun tearDown() {
        if (::autosaver.isInitialized) autosaver.shutdown()
    }

    private fun newAutosaver(debounceMillis: Long = 800L, maxDelayMillis: Long = 5_000L): ProjectAutosaver =
        ProjectAutosaver(
            context = context,
            debounceMillis = debounceMillis,
            maxDelayMillis = maxDelayMillis,
            onStatus = { statuses.add(it) },
        ).also { autosaver = it }

    private fun mainIdleFor(duration: Duration) {
        shadowOf(Looper.getMainLooper()).idleFor(duration)
    }

    /** Drains the main looper until [condition] holds, giving the IO thread time. */
    private fun awaitMainThread(timeoutMillis: Long = 5_000, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
            Thread.sleep(15)
        }
        fail("condition non atteinte dans les $timeoutMillis ms")
    }

    private fun documentFile(project: KraftProject): File =
        File(File(context.filesDir, "kraft-projects"), "${project.id}.kraft.json")

    @Test
    fun changeIsDebouncedAndPersistsLatestState() {
        val saver = newAutosaver()
        val project = KraftProject.empty("Debounce")
        val file = documentFile(project)

        saver.noteChange(project)
        assertEquals(AutosavePhase.PENDING, saver.status.phase)
        assertFalse("aucune écriture avant le debounce", file.exists())

        mainIdleFor(Duration.ofMillis(900))
        awaitMainThread { file.exists() }

        assertTrue(file.exists())
        assertEquals(AutosavePhase.IDLE, saver.status.phase)
        assertNotNull(saver.status.lastSavedAtMillis)
        assertEquals("Debounce", ProjectStore.load(context, project.id)?.name)
    }

    @Test
    fun rapidChangesCoalesceIntoOneWrite() {
        val saver = newAutosaver()
        val project = KraftProject.empty("Coalescence")

        repeat(10) {
            project.name = "Coalescence $it"
            saver.noteChange(project)
            mainIdleFor(Duration.ofMillis(50))
        }
        // Still inside the debounce window of the last change: nothing yet.
        val file = documentFile(project)
        assertFalse(file.exists())

        mainIdleFor(Duration.ofMillis(900))
        awaitMainThread { file.exists() }
        assertEquals("Coalescence 9", ProjectStore.load(context, project.id)?.name)
    }

    @Test
    fun continuousEditsStillHitDiskWithinMaxDelay() {
        val saver = newAutosaver(debounceMillis = 800L, maxDelayMillis = 5_000L)
        val project = KraftProject.empty("Continu")
        val file = documentFile(project)

        saver.noteChange(project)
        var saved = false
        // A change every 500 ms would postpone a pure debounce forever; the
        // max-delay bound must force a write around the first change + 5 s.
        for (iteration in 0 until 20) {
            mainIdleFor(Duration.ofMillis(500))
            if (file.exists()) {
                saved = true
                break
            }
            saver.noteChange(project)
        }
        assertTrue("une écriture doit avoir lieu malgré l'édition continue", saved)
        awaitMainThread { file.exists() }
        assertTrue(file.exists())
        // The indicator may already be PENDING again (the loop kept editing);
        // the guarantee tested here is the forced write itself.
        assertTrue(
            saver.status.phase == AutosavePhase.IDLE || saver.status.phase == AutosavePhase.PENDING,
        )
    }

    @Test
    fun flushNowWritesSynchronouslyAndCancelsPending() {
        val saver = newAutosaver()
        val project = KraftProject.empty("Flush")
        val file = documentFile(project)

        saver.noteChange(project)
        assertTrue("flushNow doit écrire de façon synchrone", saver.flushNow(project))
        assertTrue(file.exists())
        assertEquals(AutosavePhase.IDLE, saver.status.phase)

        // The debounced write was cancelled: no further write activity.
        val statusesAfterFlush = statuses.size
        mainIdleFor(Duration.ofSeconds(2))
        assertEquals("aucune écriture différée après flush", statusesAfterFlush, statuses.size)
        assertEquals("Flush", ProjectStore.load(context, project.id)?.name)
    }

    @Test
    fun invalidDocumentReportsFailedStatusInsteadOfCrashing() {
        val saver = newAutosaver()
        val invalid = KraftProject.empty("")

        saver.noteChange(invalid)
        mainIdleFor(Duration.ofMillis(900))
        assertEquals(AutosavePhase.FAILED, saver.status.phase)
        assertNotNull(saver.status.message)

        assertFalse("flush synchrone retourne false sur document invalide", saver.flushNow(invalid))
        assertEquals(AutosavePhase.FAILED, autosaver.status.phase)
    }

    @Test
    fun latestStateWinsWhenFlushFollowsQueuedWrites() {
        val saver = newAutosaver()
        val project = KraftProject.empty("V1")
        saver.noteChange(project)
        mainIdleFor(Duration.ofMillis(900)) // queued/started async write of V1

        project.name = "V2"
        assertTrue(saver.flushNow(project))
        awaitMainThread { ProjectStore.load(context, project.id)?.name == "V2" }

        // Give any older in-flight write a chance to (incorrectly) land last.
        mainIdleFor(Duration.ofSeconds(1))
        Thread.sleep(100)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("l'état le plus récent doit rester sur le disque", "V2", ProjectStore.load(context, project.id)?.name)
    }
}
