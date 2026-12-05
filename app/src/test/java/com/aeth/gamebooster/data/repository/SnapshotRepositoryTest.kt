package com.aeth.gamebooster.data.repository

import com.aeth.gamebooster.core.persistence.SnapshotPersistenceException
import com.aeth.gamebooster.data.local.snapshot.SnapshotDataStore
import com.aeth.gamebooster.data.local.snapshot.SnapshotMapper
import com.aeth.gamebooster.data.local.snapshot.proto.SnapshotProtos.SnapshotProto
import com.aeth.gamebooster.domain.model.FeatureKey
import com.aeth.gamebooster.domain.model.SessionMode
import com.aeth.gamebooster.domain.model.SnapshotEntry
import com.aeth.gamebooster.domain.model.SnapshotEntryStatus
import com.aeth.gamebooster.domain.model.SnapshotSession
import com.aeth.gamebooster.domain.model.SnapshotTransactionStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SnapshotRepositoryTest {
    @get:Rule
    val tmpFolder = TemporaryFolder()

    @Test
    fun m2T01_createSnapshotRoundTripsCompleteSession() = runTest {
        val file = snapshotFile()
        val (store, repository) = newRepository(file)
        val expected = snapshot()
        repository.createSnapshot(expected)

        assertEquals(expected, repository.findDirtySnapshot())
        store.close()
    }

    @Test
    fun m2T02_roundTripsAllEntryValuesAndStatuses() = runTest {
        val file = snapshotFile()
        val (store, repository) = newRepository(file)
        val expected = snapshot(
            entries = listOf(
                entry(FeatureKey.DISPLAY_BRIGHTNESS, SnapshotEntryStatus.PENDING),
                entry(FeatureKey.BRIGHTNESS_MODE, SnapshotEntryStatus.RESTORED),
                entry(FeatureKey.SCREEN_ORIENTATION, SnapshotEntryStatus.SKIPPED),
                entry(FeatureKey.DND_FILTER, SnapshotEntryStatus.FAILED),
                entry(FeatureKey.MEDIA_VOLUME, SnapshotEntryStatus.USER_OVERRIDDEN),
            ),
        )
        repository.createSnapshot(expected)

        assertEquals(expected, repository.findDirtySnapshot())
        store.close()
    }

    @Test
    fun m2T03_newRepositoryInstanceRecoversDirtySnapshotAfterRestart() = runTest {
        val file = snapshotFile()
        val (oldStore, oldRepository) = newRepository(file)
        val duplicateScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val duplicateError = try {
            SnapshotDataStore.create(produceFile = { file }, scope = duplicateScope)
            null
        } catch (caught: IllegalStateException) {
            caught
        }
        assertNotNull(duplicateError)
        duplicateScope.cancel()

        val expected = snapshot()
        oldRepository.createSnapshot(expected)
        oldStore.close()

        val (newStore, newRepository) = newRepository(file)
        assertEquals(expected, newRepository.findDirtySnapshot())
        newStore.close()
    }

    @Test
    fun m2T05_originalValueNeverChangesAcrossApplyAndRestoreUpdates() = runTest {
        val file = snapshotFile()
        val (store, repository) = newRepository(file)
        repository.createSnapshot(snapshot())
        repeat(3) { repository.recordFeatureApplied("session-1", 1L, FeatureKey.DISPLAY_BRIGHTNESS, "75") }
        repository.recordRestoreResult(
            "session-1", 1L, FeatureKey.DISPLAY_BRIGHTNESS.name, SnapshotEntryStatus.FAILED,
            "temporary restore failure",
        )
        repository.recordRestoreResult(
            "session-1", 1L, FeatureKey.DISPLAY_BRIGHTNESS.name, SnapshotEntryStatus.RESTORED,
        )
        val result = repository.findDirtySnapshot()!!
        assertEquals("20", result.entries.single().originalValue)
        assertEquals("75", result.entries.single().appliedValue)
        assertEquals(SnapshotEntryStatus.RESTORED, result.entries.single().status)
        store.close()
    }

    @Test
    fun m2T06_staleSessionOrGenerationDoesNotMutateDiskBytes() = runTest {
        val file = snapshotFile()
        val (store, repository) = newRepository(file)
        repository.createSnapshot(snapshot())
        val before = file.readBytes()

        val error = try {
            repository.markApplying("session-old", 1L)
            null
        } catch (caught: SnapshotPersistenceException) {
            caught
        }
        assertTrue(error is SnapshotPersistenceException.StaleSessionOrGeneration)
        assertTrue(before.contentEquals(file.readBytes()))

        val generationError = try {
            repository.markApplying("session-1", 99L)
            null
        } catch (caught: SnapshotPersistenceException) {
            caught
        }
        assertTrue(generationError is SnapshotPersistenceException.StaleSessionOrGeneration)
        assertTrue(before.contentEquals(file.readBytes()))
        store.close()
    }

    @Test
    fun m2T07_markCompletedRejectsPendingAndFailedEntries() = runTest {
        val file = snapshotFile()
        val (store, repository) = newRepository(file)
        repository.createSnapshot(
            snapshot(
                entries = listOf(
                    entry(FeatureKey.DISPLAY_BRIGHTNESS, SnapshotEntryStatus.PENDING),
                    entry(FeatureKey.BRIGHTNESS_MODE, SnapshotEntryStatus.FAILED),
                ),
            ),
        )
        val error = try {
            repository.markSnapshotCompleted("session-1", 1L)
            null
        } catch (caught: SnapshotPersistenceException) {
            caught
        }
        assertTrue(error is SnapshotPersistenceException.IncompleteRestore)
        assertTrue(repository.findDirtySnapshot()!!.isDirty)
        store.close()
    }

    @Test
    fun m2T08_markCompletedSucceedsOnlyWhenAllEntriesAreTerminal() = runTest {
        val file = snapshotFile()
        val (store, repository) = newRepository(file)
        repository.createSnapshot(
            snapshot(
                entries = listOf(
                    entry(FeatureKey.DISPLAY_BRIGHTNESS, SnapshotEntryStatus.PENDING),
                    entry(FeatureKey.BRIGHTNESS_MODE, SnapshotEntryStatus.FAILED),
                ),
            ),
        )
        repository.recordRestoreResult(
            "session-1", 1L, FeatureKey.DISPLAY_BRIGHTNESS.name, SnapshotEntryStatus.RESTORED,
        )
        repository.recordRestoreResult(
            "session-1", 1L, FeatureKey.BRIGHTNESS_MODE.name, SnapshotEntryStatus.SKIPPED,
        )
        repository.markSnapshotCompleted("session-1", 1L)

        assertNull(repository.findDirtySnapshot())
        store.close()
    }

    @Test
    fun m2T09_concurrentCreatesAllowOnlyOneDirtyTransaction() = runTest {
        val file = snapshotFile()
        val (store, repository) = newRepository(file)
        val outcomes = listOf(
            async(Dispatchers.Default) { runCatching { repository.createSnapshot(snapshot("same-session", 1L)) } },
            async(Dispatchers.Default) { runCatching { repository.createSnapshot(snapshot("same-session", 2L)) } },
        ).awaitAll()

        assertEquals(1, outcomes.count { it.isSuccess })
        val failure = outcomes.single { it.isFailure }.exceptionOrNull()
        assertTrue(failure is SnapshotPersistenceException.ActiveSnapshotExists)
        assertNotNull(repository.findDirtySnapshot())
        store.close()
    }

    @Test
    fun m2T10_corruptBinaryFileRaisesCorruptedStorageInsteadOfCleanNull() = runTest {
        val file = snapshotFile()
        val (oldStore, _) = newRepository(file)
        oldStore.close()
        file.writeBytes(byteArrayOf(0x0A, 0x80.toByte()))

        val (newStore, repository) = newRepository(file)
        val error = try {
            repository.findDirtySnapshot()
            null
        } catch (caught: SnapshotPersistenceException) {
            caught
        }
        assertTrue(error is SnapshotPersistenceException.CorruptedStorage)
        assertFalse(error is SnapshotPersistenceException.IoFailure)
        newStore.close()
    }


    @Test
    fun unsupportedSchemaIsMappedToExplicitPersistenceException() = runTest {
        val (store, repository) = newRepository(snapshotFile())
        val unsupported = SnapshotProto.newBuilder()
            .setSchemaVersion(SnapshotMapper.CURRENT_SCHEMA_VERSION + 1)
            .setSessionId("future-session")
            .setGenerationId(1L)
            .setTargetPackage("com.example.game")
            .setSessionMode(SessionMode.MANUAL_LAUNCH.name)
            .setCreatedAtEpochMs(1L)
            .setIsDirty(true)
            .setTransactionStatus(SnapshotTransactionStatus.PREPARING.name)
            .build()
        store.data.updateData { unsupported }

        val error = try {
            repository.findDirtySnapshot()
            null
        } catch (caught: SnapshotPersistenceException) {
            caught
        }
        assertTrue(error is SnapshotPersistenceException.UnsupportedSchema)
        store.close()
    }

    @Test
    fun invalidEnumValueIsMappedToInvalidDataNotCorruption() = runTest {
        val (store, repository) = newRepository(snapshotFile())
        val invalid = SnapshotMapper.toProto(snapshot()).toBuilder()
            .setSessionMode("UNKNOWN_MODE")
            .build()
        store.data.updateData { invalid }

        val error = try {
            repository.findDirtySnapshot()
            null
        } catch (caught: SnapshotPersistenceException) {
            caught
        }
        assertTrue(error is SnapshotPersistenceException.InvalidData)
        store.close()
    }

    private fun snapshotFile(): File = File(tmpFolder.root, "snapshot-${System.nanoTime()}.pb")

    private suspend fun newRepository(file: File): Pair<SnapshotDataStore, SnapshotRepository> {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dataStore = SnapshotDataStore.create(produceFile = { file }, scope = scope)
        return dataStore to SnapshotRepository(dataStore.data)
    }

    private fun snapshot(
        sessionId: String = "session-1",
        generationId: Long = 1L,
        entries: List<SnapshotEntry> = listOf(entry(FeatureKey.DISPLAY_BRIGHTNESS)),
    ) = SnapshotSession(
        sessionId = sessionId,
        generationId = generationId,
        targetPackage = "com.example.game",
        mode = SessionMode.MANUAL_LAUNCH,
        createdAtEpochMs = 1_735_689_600_000L,
        isDirty = true,
        transactionStatus = SnapshotTransactionStatus.PREPARING,
        entries = entries,
    )

    private fun entry(
        key: FeatureKey,
        status: SnapshotEntryStatus = SnapshotEntryStatus.PENDING,
    ) = SnapshotEntry(
        featureKey = key,
        originalValue = "20",
        intendedValue = "80",
        appliedValue = if (status == SnapshotEntryStatus.PENDING) null else "75",
        status = status,
        lastError = if (status == SnapshotEntryStatus.FAILED) "restore failed" else null,
    )
}
