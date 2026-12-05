package com.aeth.gamebooster.domain.model

enum class BoosterPhase { IDLE, DETECTING, BOOSTING, RESTORING }

data class BoosterState(
    val phase: BoosterPhase = BoosterPhase.IDLE,
    val sessionId: String? = null,
    val generationId: Long = 0L,
    val targetPackage: String? = null,
    val sessionMode: SessionMode? = null,
    val degradedFeatures: Set<FeatureKey> = emptySet(),
) {
    init {
        require(generationId >= 0L)
        if (phase == BoosterPhase.IDLE) {
            require(sessionId == null && targetPackage == null && sessionMode == null && degradedFeatures.isEmpty())
        } else {
            require(!sessionId.isNullOrBlank())
        }
        if (phase == BoosterPhase.DETECTING || phase == BoosterPhase.BOOSTING) {
            require(!targetPackage.isNullOrBlank() && sessionMode != null)
        }
    }
}
