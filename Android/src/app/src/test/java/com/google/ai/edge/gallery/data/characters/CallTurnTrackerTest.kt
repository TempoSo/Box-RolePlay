package com.google.ai.edge.gallery.data.characters

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CallTurnTrackerTest {
    @Test fun unTurnoNuevoInvalidaElAnterior() {
        val tracker = CallTurnTracker()
        val a = tracker.begin("modelo")
        assertTrue(tracker.isCurrent("modelo", a))
        val b = tracker.begin("modelo")
        assertTrue(tracker.isCurrent("modelo", b))
        assertFalse("el watchdog del turno anterior no debe cortar el nuevo", tracker.isCurrent("modelo", a))
        assertFalse("otro modelo no comparte turno", tracker.isCurrent("otro", b))
    }

    @Test fun cancelarImpideQueWatchdogYCallbacksViejosActuen() {
        val tracker = CallTurnTracker()
        val a = tracker.begin("modelo")
        tracker.cancel("modelo")
        assertFalse(tracker.isCurrent("modelo", a))
        // Un turno posterior vuelve a ser válido y no revive los ids anteriores.
        val b = tracker.begin("modelo")
        assertTrue(tracker.isCurrent("modelo", b))
        assertFalse(tracker.isCurrent("modelo", a))
        assertTrue(a != b)
    }
}
