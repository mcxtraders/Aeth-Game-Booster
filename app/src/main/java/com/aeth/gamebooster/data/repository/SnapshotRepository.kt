package com.aeth.gamebooster.data.repository

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import com.aeth.gamebooster.core.persistence.SnapshotPersistenceException
import com.aeth.gamebooster.data.local.snapshot.InvalidSnapshotDataException
import com.aeth.gamebooster.data.local.snapshot.SnapshotMapper
import com.aeth.gamebooster.data.local.snapshot.UnsupportedSnapshotSchemaException
import com.aeth.gamebooster.data.local.snapshot.proto.SnapshotProtos.SnapshotProto
import com.aeth.gamebooster.domain.contracts.SystemSnapshotStore
import com.aeth.gamebooster.domain.model.FeatureKey
import com.aeth.gamebooster.domain.model.SnapshotEntryStatus
import com.aeth.gamebooster.domain.model.SnapshotSession
import com.aeth.gamebooster.domain.model.SnapshotTransactionStatus
import kotlinx.coroutines.flow.first
import java.io.IOException

/** Atomic domain-facing repository for the single active Proto DataStore snapshot. */
class SnapshotRepository(
    private val dataStore: DataStore<SnapshotProto>,
) : SystemSnapshotStore {

    override suspend fun findDirtySnapshot(): SnapshotSession? = persistenceCall {
        val proto = dataStore.data.first()
        if (proto == SnapshotProto.getDefaultInstance() || !proto.isDirty) {
            null
        } else {
            decode(proto)
        }
    }

    override suspend fun createSnapshot(snapshot: SnapshotSession) = persistenceCall {
        if (!snapshot.isDirty || snapshot.transactionStatus != SnapshotTransactionStatus.PREPARING) {
            throw SnapshotPersistenceException.InvalidData(
                IllegalArgumentException("New snapshots must be dirty and PREPARING."),
            )
        }
        val newProto = SnapshotMapper.toProto(snapshot)
        dataStore.updateData { current ->
            if (current == SnapshotProto.getDefaultInstance()) {
                newProto
            } else {
                val persisted = decode(current)
                if (persisted.isDirty) {
                    if (persisted.sessionId != snapshot.sessionId ||
                        persisted.generationId != snapshot.generationId
                    ) {
                        throw SnapshotPersistenceException.ActiveSnapshotExists
                    }
                    if (persisted == snapshot) current
                    else throw SnapshotPersistenceException.InvalidData(
                        IllegalStateException("An active transaction cannot be replaced in place."),
                    )
                } else {
                    newProto
                }
            }
        }
        Unit
    }

    override suspend fun markSnapshotCommitted(sessionId: String, generationId: Long) =
        mutate(sessionId, generationId) { current ->
            current.copy(transactionStatus = SnapshotTransactionStatus.COMMITTED)
        }

    override suspend fun markApplying(sessionId: String, generationId: Long) =
        mutate(sessionId, generationId) { current ->
            current.copy(transactionStatus = SnapshotTransactionStatus.APPLYING)
        }

    override suspend fun recordFeatureApplied(
        sessionId: String,
        generationId: Long,
        featureKey: FeatureKey,
        appliedValue: String,
    ) = mutate(sessionId, generationId) { current ->
        val entries = current.entries.map { entry ->
            if (entry.featureKey == featureKey) {
                entry.copy(
                    originalValue = current.entries.first { it.featureKey == featureKey }.originalValue,
                    appliedValue = appliedValue,
                )
            } else entry
        }
        if (entries.none { it.featureKey == featureKey }) {
            throw SnapshotPersistenceException.InvalidData(
                IllegalArgumentException("Feature $featureKey is not part of the active snapshot."),
            )
        }
        current.copy(entries = entries)
    }

    override suspend fun recordRestoreResult(
        sessionId: String,
        generationId: Long,
        featureKey: String,
        status: SnapshotEntryStatus,
        lastError: String?,
    ) = mutate(sessionId, generationId) { current ->
        val key = try {
            enumValueOf<FeatureKey>(featureKey)
        } catch (error: IllegalArgumentException) {
            throw SnapshotPersistenceException.InvalidData(error)
        }
        if (status == SnapshotEntryStatus.PENDING) {
            throw SnapshotPersistenceException.InvalidData(
                IllegalArgumentException("recordRestoreResult requires a result status."),
            )
        }
        var found = false
        val entries = current.entries.map { entry ->
            if (entry.featureKey == key) {
                found = true
                entry.copy(
                    originalValue = current.entries.first { it.featureKey == key }.originalValue,
                    status = status,
                    lastError = lastError,
                )
            } else entry
        }
        if (!found) {
            throw SnapshotPersistenceException.InvalidData(
                IllegalArgumentException("Feature $featureKey is not part of the active snapshot."),
            )
        }
        current.copy(
            entries = entries,
            transactionStatus = SnapshotTransactionStatus.RESTORING,
        )
    }

    override suspend fun markSnapshotCompleted(sessionId: String, generationId: Long) =
        mutate(sessionId, generationId) { current ->
            if (current.hasUnresolvedEntries) throw SnapshotPersistenceException.IncompleteRestore
            current.copy(
                isDirty = false,
                transactionStatus = SnapshotTransactionStatus.COMPLETED,
            )
        }

    private suspend fun mutate(
        sessionId: String,
        generationId: Long,
        transform: (SnapshotSession) -> SnapshotSession,
    ) = persistenceCall {
        dataStore.updateData { proto ->
            if (proto == SnapshotProto.getDefaultInstance()) {
                throw SnapshotPersistenceException.StaleSessionOrGeneration
            }
            val current = decode(proto)
            if (current.sessionId != sessionId || current.generationId != generationId) {
                throw SnapshotPersistenceException.StaleSessionOrGeneration
            }
            SnapshotMapper.toProto(transform(current))
        }
        Unit
    }

    private fun decode(proto: SnapshotProto): SnapshotSession =
        try {
            SnapshotMapper.toDomain(proto)
        } catch (error: UnsupportedSnapshotSchemaException) {
            throw SnapshotPersistenceException.UnsupportedSchema(error)
        } catch (error: InvalidSnapshotDataException) {
            throw SnapshotPersistenceException.InvalidData(error)
        }

    private suspend fun <T> persistenceCall(block: suspend () -> T): T =
        try {
            block()
        } catch (error: SnapshotPersistenceException) {
            throw error
        } catch (error: CorruptionException) {
            throw SnapshotPersistenceException.CorruptedStorage(error)
        } catch (error: IOException) {
            throw SnapshotPersistenceException.IoFailure(error)
        }
}
