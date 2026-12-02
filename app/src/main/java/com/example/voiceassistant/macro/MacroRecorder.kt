package com.example.voiceassistant.macro

import android.view.accessibility.AccessibilityEvent
import com.example.voiceassistant.service.AutomationAccessibilityService
import com.example.voiceassistant.service.UiEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

data class RecordedSession(
    val startedAtMs: Long,
    val endedAtMs: Long,
    val packages: List<String>,
    val events: List<UiEvent>
)

class MacroRecorder {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var collectorJob: Job? = null
    private val recorded = ArrayList<UiEvent>()
    private val seenPackages = LinkedHashSet<String>()
    private var startedAtMs = 0L

    @Volatile
    var isRecording: Boolean = false
        private set

    fun start(): Boolean {
        if (AutomationAccessibilityService.instance == null) return false
        synchronized(recorded) {
            recorded.clear()
            seenPackages.clear()
        }
        startedAtMs = System.currentTimeMillis()
        isRecording = true
        collectorJob?.cancel()
        collectorJob = scope.launch {
            AutomationAccessibilityService.events.collect { ev ->
                if (!isRecording) return@collect
                if (ev.type == AccessibilityEvent.TYPE_VIEW_CLICKED ||
                    ev.type == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED ||
                    ev.type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                ) {
                    synchronized(recorded) {
                        if (recorded.size < 120) {
                            recorded.add(ev)
                            ev.pkg?.takeIf { it.isNotBlank() }?.let { seenPackages.add(it) }
                        }
                    }
                }
            }
        }
        return true
    }

    fun stop(): RecordedSession {
        isRecording = false
        collectorJob?.cancel()
        collectorJob = null
        val snapshotEvents: List<UiEvent>
        val snapshotPkgs: List<String>
        synchronized(recorded) {
            snapshotEvents = recorded.toList()
            snapshotPkgs = seenPackages.toList()
            recorded.clear()
            seenPackages.clear()
        }
        return RecordedSession(
            startedAtMs = startedAtMs,
            endedAtMs = System.currentTimeMillis(),
            packages = snapshotPkgs,
            events = snapshotEvents
        )
    }
}
