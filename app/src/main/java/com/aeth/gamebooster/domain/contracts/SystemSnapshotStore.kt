package com.aeth.gamebooster.domain.contracts

import com.aeth.gamebooster.domain.model.FeatureKey
import com.aeth.gamebooster.domain.model.SnapshotEntryStatus
import com.aeth.gamebooster.domain.model.SnapshotSession

/**
 * Domain boundary for durable snapshot storage.
 *
 * Implementations must enforce a single active dirty snapshot and match every mutation
 * against both sessionId and generationId. Original values are immutable after creation.
 */
interface SystemSnapshotStore {
    /** Returns the active dirty snapshot, or null when no recovery is required. */
    suspend fun findDirtySnapshot(): SnapshotSession?

    /** Persists the complete PREPARING snapshot before any system mutation is allowed. */
    suspend fun createSnapshot(snapshot: SnapshotSession)

    /** Marks the persisted PREPARING snapshot as COMMITTED. */
    suspend fun markSnapshotCommitted(sessionId: String, generationId: Long)

    /** Persists APPLYING before feature adapters begin changing system settings. */
    suspend fun markApplying(sessionId: String, generationId: Long)

    /** Records a successful apply without changing the immutable original value. */
    suspend fun recordFeatureApplied(
        sessionId: String,
        generationId: Long,
        featureKey: FeatureKey,
        appliedValue: String,
    )

    /** Records one terminal or unresolved restore result for a feature. */
    suspend fun recordRestoreResult(
        sessionId: String,
        generationId: Long,
        featureKey: String,
        status: SnapshotEntryStatus,
        lastError: String? = null,
    )

    /** Marks the snapshot clean only after every entry has a terminal restore status. */
    suspend fun markSnapshotCompleted(sessionId: String, generationId: Long)
}
