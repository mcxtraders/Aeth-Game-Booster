package com.aeth.gamebooster.domain.model

enum class MetricAccuracy { EXACT, SYSTEM_PROXY, ESTIMATED, UNAVAILABLE }
enum class MetricAvailability { AVAILABLE, STALE, UNAVAILABLE }

data class TelemetryMetric(
    val name: String,
    val value: Double?,
    val unit: String?,
    val accuracy: MetricAccuracy,
    val availability: MetricAvailability,
    val source: String?,
    val timestampEpochMs: Long?,
    val staleAfterMs: Long?,
) {
    init {
        require(name.isNotBlank())
        require(timestampEpochMs == null || timestampEpochMs >= 0L)
        require(staleAfterMs == null || staleAfterMs >= 0L)
        if (availability == MetricAvailability.UNAVAILABLE) require(value == null)
    }
}
