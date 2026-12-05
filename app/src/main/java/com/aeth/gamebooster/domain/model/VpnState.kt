package com.aeth.gamebooster.domain.model

enum class NetworkShieldState {
    VPN_STOPPED, VPN_STARTING, VPN_ACTIVE, VPN_DEGRADED, VPN_REVOKED, VPN_STOPPING, VPN_FAILED
}

data class NetworkShieldSession(
    val sessionId: String,
    val generationId: Long,
    val state: NetworkShieldState,
    val startedAtEpochMs: Long?,
    val routedPackages: Set<String>,
    val excludedPackages: Set<String>,
    val lastError: String? = null,
) {
    init {
        require(sessionId.isNotBlank() && generationId > 0L)
        require(startedAtEpochMs == null || startedAtEpochMs >= 0L)
        require(routedPackages.none(String::isBlank) && excludedPackages.none(String::isBlank))
        require(routedPackages.intersect(excludedPackages).isEmpty())
    }
}
