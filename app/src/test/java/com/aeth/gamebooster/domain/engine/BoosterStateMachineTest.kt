package com.aeth.gamebooster.domain.engine

import com.aeth.gamebooster.domain.model.BoosterPhase
import com.aeth.gamebooster.domain.model.FeatureKey
import com.aeth.gamebooster.domain.model.SessionMode
import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BoosterStateMachineTest {
    @Test fun duplicateStartEventsOnlyCreateOneDetectionSession() = runTest {
        val machine = BoosterStateMachine(backgroundScope)
        val event = BoosterEvent.DetectionStarted("session-1", 1, "com.example.game", SessionMode.AUTO_DETECTED)
        machine.dispatch(event); runCurrent()
        machine.dispatch(event); runCurrent()
        assertEquals(BoosterPhase.DETECTING, machine.state.value.phase)
        assertEquals("session-1", machine.state.value.sessionId)
        assertEquals(1L, machine.state.value.generationId)
        machine.close()
    }

    @Test fun concurrentDuplicateEventsAreSerializedBySingleWriter() = runTest {
        val machine = BoosterStateMachine(backgroundScope)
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
        val machine = BoosterStateMachine(backgroundScope)
        machine.dispatch(BoosterEvent.DetectionStarted("session-new", 8, "com.example.game", SessionMode.AUTO_DETECTED))
        runCurrent()
        machine.dispatch(BoosterEvent.ApplyCompleted("session-old", 7))
        runCurrent()
        assertEquals(BoosterPhase.DETECTING, machine.state.value.phase)
        assertEquals("session-new", machine.state.value.sessionId)
        assertEquals(8L, machine.state.value.generationId)
        machine.close()
    }

    @Test fun dirtySnapshotRecoveryCanRetryAndFinish() = runTest {
        val machine = BoosterStateMachine(backgroundScope)
        machine.dispatch(BoosterEvent.RecoveryRequested("recovery-session", 2))
        runCurrent()
        assertEquals(BoosterPhase.RESTORING, machine.state.value.phase)
        machine.dispatch(BoosterEvent.RestoreCompleted("recovery-session", 2, setOf(FeatureKey.DISPLAY_BRIGHTNESS)))
        runCurrent()
        assertEquals(BoosterPhase.RESTORING, machine.state.value.phase)
        assertEquals(setOf(FeatureKey.DISPLAY_BRIGHTNESS), machine.state.value.degradedFeatures)
        machine.dispatch(BoosterEvent.RetryRestoreRequested("recovery-session", 2))
        machine.dispatch(BoosterEvent.RestoreCompleted("recovery-session", 2))
        advanceUntilIdle()
        assertEquals(BoosterPhase.IDLE, machine.state.value.phase)
        assertNull(machine.state.value.sessionId)
        assertEquals(2L, machine.state.value.generationId)
        machine.close()
    }
}
