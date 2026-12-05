package com.aeth.gamebooster.data.local.snapshot

import com.aeth.gamebooster.data.local.snapshot.proto.SnapshotProtos.SnapshotProto
import com.aeth.gamebooster.domain.model.FeatureKey
import com.aeth.gamebooster.domain.model.SessionMode
import com.aeth.gamebooster.domain.model.SnapshotEntry
import com.aeth.gamebooster.domain.model.SnapshotEntryStatus
import com.aeth.gamebooster.domain.model.SnapshotSession
import com.aeth.gamebooster.domain.model.SnapshotTransactionStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class SnapshotMapperTest {
    @Test
    fun dirtySnapshotRoundTripsWithoutLosingOriginalOrRecoveryState() {
        val snapshot = SnapshotSession(
            sessionId = "mapper-session",
            generationId = 3L,
            targetPackage = "com.example.game",
            mode = SessionMode.AUTO_DETECTED,
            createdAtEpochMs = 456L,
            isDirty = true,
            transactionStatus = SnapshotTransactionStatus.RESTORING,
            entries = listOf(
                SnapshotEntry(
                    featureKey = FeatureKey.DISPLAY_BRIGHTNESS,
                    originalValue = "original",
                    intendedValue = "boosted",
                    appliedValue = "boosted",
                    status = SnapshotEntryStatus.FAILED,
                    lastError = "restore interrupted",
                ),
                SnapshotEntry(
                    featureKey = FeatureKey.MEDIA_VOLUME,
                    originalValue = "volume-3",
                    intendedValue = "volume-7",
                    status = SnapshotEntryStatus.PENDING,
                ),
            ),
        )

        assertEquals(snapshot, SnapshotMapper.toDomain(SnapshotMapper.toProto(snapshot)))
    }

    @Test
    fun unsupportedSchemaVersionFailsClosed() {
        val proto = SnapshotProto.newBuilder()
            .setSchemaVersion(SnapshotMapper.CURRENT_SCHEMA_VERSION + 1)
            .build()

        assertThrows(UnsupportedSnapshotSchemaException::class.java) {
            SnapshotMapper.toDomain(proto)
        }
    }
}
