package com.aeth.gamebooster.domain.engine

import com.aeth.gamebooster.domain.model.FeatureKey
import com.aeth.gamebooster.domain.model.SessionMode

sealed interface BoosterEffect {
    data class CaptureSnapshotAndApply(val sessionId: String, val generationId: Long, val targetPackage: String, val mode: SessionMode) : BoosterEffect
    data class RestoreSnapshot(val sessionId: String, val generationId: Long, val unresolvedFeatures: Set<FeatureKey> = emptySet()) : BoosterEffect
    data class RecoverDirtySnapshot(val sessionId: String, val generationId: Long) : BoosterEffect
    data class RestoreNeedsAttention(val sessionId: String, val generationId: Long, val unresolvedFeatures: Set<FeatureKey>) : BoosterEffect
}
