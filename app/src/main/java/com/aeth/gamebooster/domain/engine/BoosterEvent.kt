package com.aeth.gamebooster.domain.engine

import com.aeth.gamebooster.domain.model.FeatureKey
import com.aeth.gamebooster.domain.model.SessionMode
import com.aeth.gamebooster.domain.model.SnapshotSession

sealed interface BoosterEvent {
    data class EngineStarted(val dirtySnapshot: SnapshotSession?) : BoosterEvent
    data class DetectionStarted(val sessionId: String, val generationId: Long, val targetPackage: String, val mode: SessionMode) : BoosterEvent
    data class GameConfirmed(val sessionId: String, val generationId: Long) : BoosterEvent
    data class ApplyCompleted(val sessionId: String, val generationId: Long, val degradedFeatures: Set<FeatureKey> = emptySet()) : BoosterEvent
    data class StopRequested(val sessionId: String, val generationId: Long) : BoosterEvent
    data class RestoreCompleted(val sessionId: String, val generationId: Long, val unresolvedFeatures: Set<FeatureKey> = emptySet()) : BoosterEvent
    data class RecoveryRequested(val sessionId: String, val generationId: Long) : BoosterEvent
    data class RetryRestoreRequested(val sessionId: String, val generationId: Long) : BoosterEvent
}
