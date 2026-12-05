package com.aeth.gamebooster.domain.model

enum class SnapshotTransactionStatus { PREPARING, COMMITTED, APPLYING, RESTORING, COMPLETED, NEEDS_RECOVERY }
enum class SnapshotEntryStatus { PENDING, RESTORED, SKIPPED, FAILED, USER_OVERRIDDEN }
enum class SessionMode { AUTO_DETECTED, MANUAL_LAUNCH }

data class SnapshotEntry(
    val featureKey: FeatureKey,
    val originalValue: String,
    val intendedValue: String,
    val appliedValue: String? = null,
    val status: SnapshotEntryStatus = SnapshotEntryStatus.PENDING,
    val lastError: String? = null,
)

data class SnapshotSession(
    val sessionId: String,
    val generationId: Long,
    val targetPackage: String,
    val mode: SessionMode,
    val createdAtEpochMs: Long,
    val isDirty: Boolean = true,
    val transactionStatus: SnapshotTransactionStatus = SnapshotTransactionStatus.PREPARING,
    val entries: List<SnapshotEntry> = emptyList(),
) {
    init {
        require(sessionId.isNotBlank() && generationId > 0L && targetPackage.isNotBlank())
        require(createdAtEpochMs >= 0L)
        require(entries.map { it.featureKey }.distinct().size == entries.size)
        require(isDirty || entries.all { it.status in setOf(SnapshotEntryStatus.RESTORED, SnapshotEntryStatus.SKIPPED, SnapshotEntryStatus.USER_OVERRIDDEN) }) {
            "A clean snapshot may contain only terminal restoration statuses"
        }
    }
    val hasUnresolvedEntries: Boolean
        get() = entries.any { it.status == SnapshotEntryStatus.PENDING || it.status == SnapshotEntryStatus.FAILED }
}
