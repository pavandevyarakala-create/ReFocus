package com.reeltrak.app.services

import com.reeltrak.app.services.overlay.OverlayState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * F-012 regression: an available app update must never stop reel counting, and the
 * floating counter must show "UPDATE" instead of the number while counting continues.
 */
class UpdateAvailableCounterRegressionTest {

    private fun findSourceFile(relativePath: String): File {
        val candidates = listOf(File(relativePath), File("app/$relativePath"), File("../$relativePath"))
        return candidates.firstOrNull { it.exists() }
            ?: throw IllegalStateException("Source file not found: $relativePath")
    }

    @Test
    fun `floating counter shows UPDATE when an update is available`() {
        assertEquals("UPDATE", floatingCounterPrimaryText(isUpdateAvailable = true, count = 0))
        assertEquals("UPDATE", floatingCounterPrimaryText(isUpdateAvailable = true, count = 1234))
    }

    @Test
    fun `floating counter shows the numeric count when no update is available`() {
        assertEquals("0", floatingCounterPrimaryText(isUpdateAvailable = false, count = 0))
        assertEquals("57", floatingCounterPrimaryText(isUpdateAvailable = false, count = 57))
        assertEquals("1234", floatingCounterPrimaryText(isUpdateAvailable = false, count = 1234))
    }

    @Test
    fun `overlay count keeps advancing while UPDATE is displayed`() {
        var state = OverlayState(count = 10, isUpdateAvailable = true)
        state = state.copy(count = state.count + 1)
        assertEquals(11, state.count)
        assertTrue(state.isUpdateAvailable)
        assertEquals("UPDATE", floatingCounterPrimaryText(state.isUpdateAvailable, state.count))
        // When the update is installed / no longer pending, the real count is shown.
        state = state.copy(isUpdateAvailable = false)
        assertEquals("11", floatingCounterPrimaryText(state.isUpdateAvailable, state.count))
    }

    @Test
    fun `reel counting is not gated on update state`() {
        val service = findSourceFile("src/main/java/com/reeltrak/app/services/ReelTrackerService.kt").readText()
        val start = service.indexOf("private fun incrementProductionCount(): TransitionAcceptance")
        val end = service.indexOf("private fun applyCommittedTransition", start)
        assertTrue("incrementProductionCount must exist", start >= 0 && end > start)
        val body = service.substring(start, end)
        assertFalse("incrementProductionCount must not consult InAppUpdateManager", body.contains("inAppUpdateManager"))
        assertFalse(body.contains("isUpdateRequired"))
        assertFalse(body.contains("isUpdateAvailable"))
    }

    @Test
    fun `service feeds the overlay from update availability, not the lock`() {
        val service = findSourceFile("src/main/java/com/reeltrak/app/services/ReelTrackerService.kt").readText()
        assertTrue(service.contains("inAppUpdateManager.isUpdateAvailable.collect"))
        assertTrue(service.contains("currentState.copy(isUpdateAvailable = isAvailable)"))
    }

    @Test
    fun `floating counter renders the update label through the shared helper`() {
        val manager = findSourceFile("src/main/java/com/reeltrak/app/services/FloatingCounterManager.kt").readText()
        assertTrue(manager.contains("if (state.isUpdateAvailable) {"))
        assertTrue(manager.contains("floatingCounterPrimaryText(isUpdateAvailable = true, count = state.count)"))
        assertTrue(manager.contains("floatingCounterPrimaryText(isUpdateAvailable = false, count = count)"))
    }
}
