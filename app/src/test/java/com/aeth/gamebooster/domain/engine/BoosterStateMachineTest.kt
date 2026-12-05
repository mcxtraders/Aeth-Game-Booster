package com.aeth.gamebooster.domain.engine

import com.aeth.gamebooster.domain.contracts.SystemSnapshotStore
import com.aeth.gamebooster.domain.model.BoosterPhase
import com.aeth.gamebooster.domain.model.FeatureKey
import com.aeth.gamebooster.domain.model.SessionMode
import com.aeth.gamebooster.domain.model.SnapshotEntry
import com.aeth.gamebooster.domain.model.SnapshotEntryStatus
import com.aeth.gamebooster.domain.model.SnapshotSession
import com.aeth.gamebooster.domain.model.SnapshotTransactionStatus
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BoosterStateMachineTest {
    private class FakeSnapshotStore(var dirty: SnapshotSession? = null) : SystemSnapshotStore {
        override suspend fun findDirtySnapshot(): SnapshotSession? = dirty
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

    @Test fun lateCompletionFromOldGenerationIsIgnored() = runTest {
        val machine = machine(backgroundScope)
        machine.dispatch(BoosterEvent.DetectionStarted("session-new", 8, "com.example.game", SessionMode.AUTO_DETECTED))
        runCurrent()
        machine.dispatch(BoosterEvent.ApplyCompleted("session-old", 7))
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
            ),
        )
        val store = FakeSnapshotStore(dirtySnapshot)
        val machine = BoosterStateMachine(backgroundScope, store)
        val effects = mutableListOf<BoosterEffect>()
        backgroundScope.launch { machine.effects.collect { effects += it } }

        machine.initialize()
        runCurrent()

        assertEquals(BoosterPhase.RESTORING, machine.state.value.phase)
        assertEquals("crashed-session", machine.state.value.sessionId)
        val recovery = effects.filterIsInstance<BoosterEffect.RecoverDirtySnapshot>().single()
        assertEquals("original-120", recovery.snapshot.entries.single().originalValue)

        machine.dispatch(
            BoosterEvent.DetectionStarted("new-game-session", 13, "com.example.newgame", SessionMode.AUTO_DETECTED),
        )
        runCurrent()
        assertEquals(BoosterPhase.RESTORING, machine.state.value.phase)
        assertEquals("crashed-session", machine.state.value.sessionId)

        machine.dispatch(BoosterEvent.RestoreCompleted("crashed-session", 12))
        runCurrent()
        assertEquals(BoosterPhase.IDLE, machine.state.value.phase)

        machine.dispatch(
            BoosterEvent.DetectionStarted("new-game-session", 13, "com.example.newgame", SessionMode.AUTO_DETECTED),
        )
        runCurrent()
        assertEquals(BoosterPhase.DETECTING, machine.state.value.phase)
        assertEquals("new-game-session", machine.state.value.sessionId)
        assertTrue(effects.single() is BoosterEffect.RecoverDirtySnapshot)
        machine.close()
    }
}
