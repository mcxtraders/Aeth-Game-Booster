package com.aeth.gamebooster.domain.engine

import com.aeth.gamebooster.domain.contracts.SystemSnapshotStore
import com.aeth.gamebooster.domain.model.BoosterPhase
import com.aeth.gamebooster.domain.model.FeatureKey
import com.aeth.gamebooster.domain.model.SessionMode
import com.aeth.gamebooster.domain.model.SnapshotEntry
import com.aeth.gamebooster.domain.model.SnapshotEntryStatus
import com.aeth.gamebooster.domain.model.SnapshotSession
import com.aeth.gamebooster.domain.model.SnapshotTransactionStatus
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BoosterStateMachineTest {
    private class FakeSnapshotStore(var dirty: SnapshotSession? = null) : SystemSnapshotStore {
        override suspend fun findDirtySnapshot(): SnapshotSession? = dirty
        override suspend fun createSnapshot(snapshot: SnapshotSession) = error("Not used by M1 tests")
        override suspend fun markSnapshotCommitted(sessionId: String, generationId: Long) = error("Not used by M1 tests")
        override suspend fun markApplying(sessionId: String, generationId: Long) = error("Not used by M1 tests")
        override suspend fun recordFeatureApplied(
            sessionId: String,
            generationId: Long,
            featureKey: FeatureKey,
            appliedValue: String,
        ) = error("Not used by M1 tests")
        override suspend fun recordRestoreResult(
            sessionId: String,
            generationId: Long,
            featureKey: String,
            status: SnapshotEntryStatus,
            lastError: String?,
        ) = error("Not used by M1 tests")
        override suspend fun markSnapshotCompleted(sessionId: String, generationId: Long) = error("Not used by M1 tests")
    }

    private fun machine(scope: kotlinx.coroutines.CoroutineScope) =
        BoosterStateMachine(scope, FakeSnapshotStore())

    @Test fun duplicateStartEventsOnlyCreateOneDetectionSession() = runTest {
        val machine = machine(backgroundScope)
        val event = BoosterEvent.DetectionStarted("session-1", 1, "com.example.game", SessionMode.AUTO_DETECTED)
        machine.dispatch(event); runCurrent()
        machine.dispatch(event); runCurrent()
        assertEquals(BoosterPhase.DETECTING, machine.state.value.phase)
        assertEquals("session-1", machine.state.value.sessionId)
        assertEquals(1L, machine.state.value.generationId)
        machine.close()
    }

    @Test fun concurrentDuplicateEventsAreSerializedBySingleWriter() = runTest {
        val machine = machine(backgroundScope)
        val event = BoosterEvent.DetectionStarted("session-concurrent", 4, "com.example.game", SessionMode.MANUAL_LAUNCH)
        val sends = List(20) { async { machine.dispatch(event) } }
        sends.forEach { it.await() }
        advanceUntilIdle()
        assertEquals(BoosterPhase.DETECTING, machine.state.value.phase)
        assertEquals("session-concurrent", machine.state.value.sessionId)
        assertEquals(4L, machine.state.value.generationId)
        machine.close()
    }

    @Test fun duplicateGameConfirmedEmitsCaptureEffectOnlyOnce() = runTest {
        val machine = machine(backgroundScope)
        val effects = mutableListOf<BoosterEffect>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { machine.effects.collect { effects += it } }
        machine.dispatch(BoosterEvent.DetectionStarted("session-dup", 5, "com.example.game", SessionMode.AUTO_DETECTED))
        runCurrent()
        machine.dispatch(BoosterEvent.GameConfirmed("session-dup", 5)); runCurrent()
        machine.dispatch(BoosterEvent.GameConfirmed("session-dup", 5)); runCurrent()
        assertEquals(1, effects.filterIsInstance<BoosterEffect.CaptureSnapshotAndApply>().size)
        machine.close()
    }

    @Test fun lateCompletionFromOldSessionOrGenerationIsIgnored() = runTest {
        val machine = machine(backgroundScope)
        machine.dispatch(BoosterEvent.DetectionStarted("session-new", 8, "com.example.game", SessionMode.AUTO_DETECTED))
        runCurrent()
        machine.dispatch(BoosterEvent.ApplyCompleted("session-new", 7))
        runCurrent()
        assertEquals(BoosterPhase.DETECTING, machine.state.value.phase)
        machine.dispatch(BoosterEvent.ApplyCompleted("session-old", 8))
        runCurrent()
        assertEquals(BoosterPhase.DETECTING, machine.state.value.phase)
        assertEquals("session-new", machine.state.value.sessionId)
        assertEquals(8L, machine.state.value.generationId)
        machine.close()
    }

    @Test fun startupAutomaticallyRecoversDirtySnapshotAndBlocksNewGameUntilRestored() = runTest {
        val dirtySnapshot = SnapshotSession(
            sessionId = "crashed-session",
            generationId = 12,
            targetPackage = "com.example.previousgame",
            mode = SessionMode.AUTO_DETECTED,
            createdAtEpochMs = 1234,
            isDirty = true,
            transactionStatus = SnapshotTransactionStatus.APPLYING,
            entries = listOf(
                SnapshotEntry(
                    featureKey = FeatureKey.DISPLAY_BRIGHTNESS,
                    originalValue = "original-120",
                    intendedValue = "boosted-220",
                    status = SnapshotEntryStatus.PENDING,
                ),
                SnapshotEntry(
                    featureKey = FeatureKey.MEDIA_VOLUME,
                    originalValue = "original-4",
                    intendedValue = "boosted-8",
                    status = SnapshotEntryStatus.FAILED,
                    lastError = "simulated process interruption",
                ),
            ),
        )
        val store = FakeSnapshotStore(dirtySnapshot)
        val machine = BoosterStateMachine(backgroundScope, store)
        val effects = mutableListOf<BoosterEffect>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { machine.effects.collect { effects += it } }

        machine.initialize()
        runCurrent()
        assertEquals(BoosterPhase.RESTORING, machine.state.value.phase)
        assertEquals("crashed-session", machine.state.value.sessionId)
        val recovery = effects.filterIsInstance<BoosterEffect.RecoverDirtySnapshot>().single()
        assertEquals(listOf("original-120", "original-4"), recovery.snapshot.entries.map { it.originalValue })
        assertEquals(listOf("PENDING", "FAILED"), recovery.snapshot.entries.map { it.status.name })

        machine.dispatch(BoosterEvent.DetectionStarted("new-game-session", 13, "com.example.newgame", SessionMode.AUTO_DETECTED))
        runCurrent()
        assertEquals(BoosterPhase.RESTORING, machine.state.value.phase)
        assertEquals("crashed-session", machine.state.value.sessionId)

        machine.dispatch(BoosterEvent.RestoreCompleted("crashed-session", 12))
        runCurrent()
        assertEquals(BoosterPhase.IDLE, machine.state.value.phase)

        machine.dispatch(BoosterEvent.DetectionStarted("new-game-session", 13, "com.example.newgame", SessionMode.AUTO_DETECTED))
        runCurrent()
        assertEquals(BoosterPhase.DETECTING, machine.state.value.phase)
        assertEquals("new-game-session", machine.state.value.sessionId)
        assertEquals(1, effects.filterIsInstance<BoosterEffect.RecoverDirtySnapshot>().size)
        machine.close()
    }
}
