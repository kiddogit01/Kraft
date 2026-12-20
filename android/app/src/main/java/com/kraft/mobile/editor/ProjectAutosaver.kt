package com.kraft.mobile.editor

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** UI-facing state of the project autosave, rendered in the editor top bar. */
internal enum class AutosavePhase { PENDING, SAVING, IDLE, FAILED }

internal data class AutosaveStatus(
    val phase: AutosavePhase = AutosavePhase.IDLE,
    val lastSavedAtMillis: Long? = null,
    val message: String? = null,
)

/**
 * True autosave for the project store.
 *
 * - Debounced: a change schedules one write [debounceMillis] after the last
 *   modification, so dragging a slider does not hammer the disk.
 * - Bounded: a change is never postponed more than [maxDelayMillis] after the
 *   FIRST unsaved modification (continuous editing still hits the disk).
 * - Serialized: snapshots are taken on the caller (UI) thread — the document is
 *   mutated in place — and written FIFO on a single background thread, so an
 *   older snapshot can never overwrite a newer one.
 * - Synchronous flush for lifecycle boundaries (ON_STOP, manual save, project
 *   switch): the snapshot is taken and written before returning, which is what
 *   protects against process death right after the activity stops.
 * - Atomic writes and backup/restore are handled by [ProjectStore].
 *
 * Status transitions are reported through [onStatus] on the main thread.
 */
internal class ProjectAutosaver(
    private val context: Context,
    private val debounceMillis: Long = 800L,
    private val maxDelayMillis: Long = 5_000L,
    private val mainHandler: Handler = Handler(Looper.getMainLooper()),
    private val ioExecutor: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "kraft-autosave").apply { isDaemon = true }
    },
    private val now: () -> Long = System::currentTimeMillis,
    private val onStatus: (AutosaveStatus) -> Unit,
) {
    var status: AutosaveStatus = AutosaveStatus()
        private set

    private var pendingProject: KraftProject? = null
    private var firstPendingAtMillis: Long? = null
    private var shutDown = false

    private val writeRunnable = Runnable {
        val project = pendingProject ?: return@Runnable
        pendingProject = null
        firstPendingAtMillis = null
        performAsyncWrite(project)
    }

    /** Records a document modification and (re)arms the debounced write. */
    fun noteChange(project: KraftProject) {
        if (shutDown) return
        pendingProject = project
        val stamp = now()
        if (firstPendingAtMillis == null) firstPendingAtMillis = stamp
        mainHandler.removeCallbacks(writeRunnable)
        val first = firstPendingAtMillis ?: stamp
        // Debounce after the LAST change, but never postpone the first unsaved
        // change beyond maxDelayMillis: continuous editing still hits the disk.
        val delay = debounceMillis
            .coerceAtMost(first + maxDelayMillis - stamp)
            .coerceAtLeast(0L)
        setStatus(AutosaveStatus(AutosavePhase.PENDING, status.lastSavedAtMillis, null))
        mainHandler.postDelayed(writeRunnable, delay)
    }

    /**
     * Writes immediately and blocks the caller until the write (and any older
     * queued write) is on disk. Used on ON_STOP, manual save and project switch.
     */
    fun flushNow(project: KraftProject): Boolean {
        mainHandler.removeCallbacks(writeRunnable)
        pendingProject = null
        firstPendingAtMillis = null
        val snapshot = try {
            ProjectStore.snapshot(project)
        } catch (error: IllegalArgumentException) {
            setStatus(AutosaveStatus(AutosavePhase.FAILED, status.lastSavedAtMillis, error.message))
            return false
        }
        setStatus(AutosaveStatus(AutosavePhase.SAVING, status.lastSavedAtMillis, null))
        return try {
            // FIFO single-thread executor: any older in-flight write lands first,
            // this snapshot is the last writer — disk always ends on the newest state.
            // A write failure surfaces here as ExecutionException -> FAILED status.
            ioExecutor.submit(Callable { ProjectStore.write(context, snapshot) })
                .get(5, TimeUnit.SECONDS)
            setStatus(AutosaveStatus(AutosavePhase.IDLE, now(), null))
            true
        } catch (error: Exception) {
            Log.e("KraftAutosave", "flush impossible", error)
            val cause = (error as? java.util.concurrent.ExecutionException)?.cause ?: error
            setStatus(AutosaveStatus(AutosavePhase.FAILED, status.lastSavedAtMillis, cause.message ?: cause.javaClass.simpleName))
            false
        }
    }

    /** Cancels any pending debounced write (after a successful flush). */
    fun cancelPending() {
        mainHandler.removeCallbacks(writeRunnable)
        pendingProject = null
        firstPendingAtMillis = null
    }

    /** No further writes are accepted; queued writes still drain. */
    fun shutdown() {
        shutDown = true
        mainHandler.removeCallbacks(writeRunnable)
        pendingProject = null
        ioExecutor.shutdown()
    }

    private fun performAsyncWrite(project: KraftProject) {
        setStatus(AutosaveStatus(AutosavePhase.SAVING, status.lastSavedAtMillis, null))
        val snapshot = try {
            ProjectStore.snapshot(project)
        } catch (error: IllegalArgumentException) {
            setStatus(AutosaveStatus(AutosavePhase.FAILED, status.lastSavedAtMillis, error.message))
            return
        }
        ioExecutor.execute {
            val result = runCatching { ProjectStore.write(context, snapshot) }
            mainHandler.post {
                if (shutDown) return@post
                result.fold(
                    onSuccess = {
                        // A newer change may have arrived while writing: stay
                        // PENDING so the indicator never claims "saved" falsely.
                        if (pendingProject == null) {
                            setStatus(AutosaveStatus(AutosavePhase.IDLE, now(), null))
                        } else {
                            setStatus(AutosaveStatus(AutosavePhase.PENDING, status.lastSavedAtMillis, null))
                        }
                    },
                    onFailure = { error ->
                        Log.e("KraftAutosave", "écriture impossible", error)
                        setStatus(
                            AutosaveStatus(
                                AutosavePhase.FAILED,
                                status.lastSavedAtMillis,
                                error.message ?: error.javaClass.simpleName,
                            ),
                        )
                    },
                )
            }
        }
    }

    private fun setStatus(next: AutosaveStatus) {
        status = next
        onStatus(next)
    }
}
