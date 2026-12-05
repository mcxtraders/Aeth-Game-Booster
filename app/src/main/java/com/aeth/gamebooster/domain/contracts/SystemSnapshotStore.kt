package com.aeth.gamebooster.domain.contracts

import com.aeth.gamebooster.domain.model.SnapshotSession

/**
 * Domain boundary for durable snapshot storage.
 * Implementations must return the oldest/current dirty session without replacing its originals.
 */
interface SystemSnapshotStore {
    suspend fun findDirtySnapshot(): SnapshotSession?
}
