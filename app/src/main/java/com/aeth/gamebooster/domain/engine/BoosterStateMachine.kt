package com.aeth.gamebooster.domain.engine

import com.aeth.gamebooster.domain.contracts.SystemSnapshotStore
import com.aeth.gamebooster.domain.model.BoosterPhase
import com.aeth.gamebooster.domain.model.BoosterState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Single-writer actor. Async side effects must return session/generation-bound events. */
class BoosterStateMachine(
    scope: CoroutineScope,
    private val snapshotStore: SystemSnapshotStore,
) {
    private val events = Channel<BoosterEvent>(Channel.UNLIMITED)
    private val mutableState = MutableStateFlow(BoosterState())
    private val mutableEffects = MutableSharedFlow<BoosterEffect>(extraBufferCapacity = 32)
    val state: StateFlow<BoosterState> = mutableState.asStateFlow()
    val effects: SharedFlow<BoosterEffect> = mutableEffects.asSharedFlow()

    private val worker: Job = scope.launch { for (event in events) reduce(event) }

    /**
     * Must be called before detection is enabled. A dirty durable snapshot takes precedence
     * over every new game candidate and is forwarded unchanged to the restore coordinator.
     */
    suspend fun initialize() {
        dispatch(BoosterEvent.EngineStarted(snapshotStore.findDirtySnapshot()))
    }

    suspend fun dispatch(event: BoosterEvent) = events.send(event)
    fun close() { events.close(); worker.cancel() }

    private suspend fun reduce(event: BoosterEvent) {
        val current = mutableState.value
        when (event) {
            is BoosterEvent.EngineStarted -> {
                val snapshot = event.dirtySnapshot ?: return
                if (!snapshot.isDirty || snapshot.entries.isEmpty()) return
                if (current.phase != BoosterPhase.IDLE) return
                mutableState.value = BoosterState(
                    phase = BoosterPhase.RESTORING,
                    sessionId = snapshot.sessionId,
                    generationId = snapshot.generationId,
                )
                mutableEffects.emit(BoosterEffect.RecoverDirtySnapshot(snapshot))
            }
            is BoosterEvent.DetectionStarted -> {
                if (current.phase != BoosterPhase.IDLE || event.sessionId.isBlank() ||
                    event.targetPackage.isBlank() || event.generationId <= current.generationId
                ) return
                mutableState.value = BoosterState(
                    phase = BoosterPhase.DETECTING, sessionId = event.sessionId,
                    generationId = event.generationId, targetPackage = event.targetPackage,
                    sessionMode = event.mode,
                )
            }
            is BoosterEvent.GameConfirmed -> {
                if (!current.matches(event.sessionId, event.generationId) || current.phase != BoosterPhase.DETECTING) return
                mutableEffects.emit(
                    BoosterEffect.CaptureSnapshotAndApply(
                        event.sessionId, event.generationId, current.targetPackage ?: return,
                        current.sessionMode ?: return,
                    ),
                )
            }
            is BoosterEvent.ApplyCompleted -> {
                if (!current.matches(event.sessionId, event.generationId) || current.phase != BoosterPhase.DETECTING) return
                mutableState.value = current.copy(phase = BoosterPhase.BOOSTING, degradedFeatures = event.degradedFeatures)
            }
            is BoosterEvent.StopRequested -> {
                if (!current.matches(event.sessionId, event.generationId) || current.phase != BoosterPhase.BOOSTING) return
                mutableState.value = current.copy(phase = BoosterPhase.RESTORING)
                mutableEffects.emit(BoosterEffect.RestoreSnapshot(event.sessionId, event.generationId))
            }
            is BoosterEvent.RestoreCompleted -> {
                if (!current.matches(event.sessionId, event.generationId) || current.phase != BoosterPhase.RESTORING) return
                if (event.unresolvedFeatures.isEmpty()) {
                    mutableState.value = BoosterState(generationId = current.generationId)
                } else {
                    mutableState.value = current.copy(degradedFeatures = event.unresolvedFeatures)
                    mutableEffects.emit(BoosterEffect.RestoreNeedsAttention(event.sessionId, event.generationId, event.unresolvedFeatures))
                }
            }
            is BoosterEvent.RecoveryRequested -> {
                if (current.phase != BoosterPhase.IDLE || event.sessionId.isBlank() || event.generationId <= current.generationId) return
                mutableState.value = BoosterState(phase = BoosterPhase.RESTORING, sessionId = event.sessionId, generationId = event.generationId)
                // Kept for explicit recovery requests; automatic startup recovery uses EngineStarted.
            }
            is BoosterEvent.RetryRestoreRequested -> {
                if (!current.matches(event.sessionId, event.generationId) || current.phase != BoosterPhase.RESTORING) return
                mutableEffects.emit(BoosterEffect.RestoreSnapshot(event.sessionId, event.generationId, current.degradedFeatures))
            }
        }
    }

    private fun BoosterState.matches(sessionId: String, generationId: Long): Boolean =
        this.sessionId == sessionId && this.generationId == generationId
}
