package com.aeth.gamebooster.data.local.snapshot

import com.aeth.gamebooster.data.local.snapshot.proto.SnapshotProtos.SnapshotEntryProto
import com.aeth.gamebooster.data.local.snapshot.proto.SnapshotProtos.SnapshotProto
import com.aeth.gamebooster.domain.model.FeatureKey
import com.aeth.gamebooster.domain.model.SessionMode
import com.aeth.gamebooster.domain.model.SnapshotEntry
import com.aeth.gamebooster.domain.model.SnapshotEntryStatus
import com.aeth.gamebooster.domain.model.SnapshotSession
import com.aeth.gamebooster.domain.model.SnapshotTransactionStatus

class UnsupportedSnapshotSchemaException(val version: Int) :
    Exception("Unsupported snapshot schema version: $version")

class InvalidSnapshotDataException(message: String, cause: Throwable? = null) :
    Exception(message, cause)

/** Converts between domain snapshots and the versioned protobuf persistence model. */
object SnapshotMapper {
    const val CURRENT_SCHEMA_VERSION: Int = 1

    fun toProto(snapshot: SnapshotSession): SnapshotProto {
        val builder = SnapshotProto.newBuilder()
            .setSchemaVersion(CURRENT_SCHEMA_VERSION)
            .setSessionId(snapshot.sessionId)
            .setGenerationId(snapshot.generationId)
            .setTargetPackage(snapshot.targetPackage)
            .setSessionMode(snapshot.mode.name)
            .setCreatedAtEpochMs(snapshot.createdAtEpochMs)
            .setIsDirty(snapshot.isDirty)
            .setTransactionStatus(snapshot.transactionStatus.name)

        snapshot.entries.forEach { entry ->
            builder.addEntries(
                SnapshotEntryProto.newBuilder()
                    .setFeatureKey(entry.featureKey.name)
                    .setOriginalValue(entry.originalValue)
                    .setIntendedValue(entry.intendedValue)
                    .apply { entry.appliedValue?.let(::setAppliedValue) }
                    .setStatus(entry.status.name)
                    .apply { entry.lastError?.let(::setLastError) }
                    .build(),
            )
        }
        return builder.build()
    }

    fun toDomain(proto: SnapshotProto): SnapshotSession {
        if (proto.schemaVersion != CURRENT_SCHEMA_VERSION) {
            throw UnsupportedSnapshotSchemaException(proto.schemaVersion)
        }
        return try {
            SnapshotSession(
                sessionId = proto.sessionId,
                generationId = proto.generationId,
                targetPackage = proto.targetPackage,
                mode = enumValueOf<SessionMode>(proto.sessionMode),
                createdAtEpochMs = proto.createdAtEpochMs,
                isDirty = proto.isDirty,
                transactionStatus = enumValueOf<SnapshotTransactionStatus>(proto.transactionStatus),
                entries = proto.entriesList.map(::entryToDomain),
            )
        } catch (error: IllegalArgumentException) {
            throw InvalidSnapshotDataException("Snapshot contains invalid fields or enum values.", error)
        }
    }

    private fun entryToDomain(proto: SnapshotEntryProto): SnapshotEntry =
        SnapshotEntry(
            featureKey = enumValueOf<FeatureKey>(proto.featureKey),
            originalValue = proto.originalValue,
            intendedValue = proto.intendedValue,
            appliedValue = if (proto.hasAppliedValue()) proto.appliedValue else null,
            status = enumValueOf<SnapshotEntryStatus>(proto.status),
            lastError = if (proto.hasLastError()) proto.lastError else null,
        )
}
