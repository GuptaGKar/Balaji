package com.balaji.provision.ui.theme

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The two-stage theme change, as a state machine.
 *
 * The visual side is a device check; this pins the part that can rot silently: the theme is
 * applied exactly once per toggle and masked by the overlay, the Home stage is armed by the
 * toggle and consumed exactly once, a rapid second toggle restarts rather than queues, and
 * visits to Home without a pending change animate nothing.
 */
class ThemeTransitionControllerTest {

    private class Recorder {
        var state: ThemeTransition.State = ThemeTransition.State.Idle
        val reveals = mutableListOf<ThemeTransition.State.Revealing>()
        val controller = ThemeTransitionController { newState ->
            state = newState
            (newState as? ThemeTransition.State.Revealing)?.let { reveals += it }
        }
    }

    @Test
    fun `toggle applies the theme immediately and starts the profile reveal`() {
        val recorder = Recorder()
        var applied = 0
        recorder.controller.trigger(Offset(10f, 20f), Color.Red) { applied += 1 }

        // Masked, not delayed: the switch happens now, behind the overlay that covers the
        // screen in the same frame.
        assertEquals(1, applied)
        val reveal = recorder.state as ThemeTransition.State.Revealing
        assertEquals(Offset(10f, 20f), reveal.origin)
        assertEquals(Color.Red, reveal.coverColor)
        assertFalse(reveal.isHomeStage)
    }

    @Test
    fun `the home stage is armed by the toggle and plays once when home shows`() {
        val recorder = Recorder()
        recorder.controller.trigger(Offset(1f, 2f), Color.Blue) {}
        assertTrue("toggle arms the home stage", recorder.controller.hasPendingHomeReveal)

        recorder.controller.finishReveal()
        assertEquals(ThemeTransition.State.Idle, recorder.state)

        recorder.controller.onHomeVisible()
        val homeReveal = recorder.state as ThemeTransition.State.Revealing
        assertTrue(homeReveal.isHomeStage)
        assertEquals(Offset(1f, 2f), homeReveal.origin)
        assertFalse("consumed once", recorder.controller.hasPendingHomeReveal)

        recorder.controller.finishReveal()

        // A later visit to Home must not replay anything.
        recorder.controller.onHomeVisible()
        assertEquals(ThemeTransition.State.Idle, recorder.state)
        assertEquals(2, recorder.reveals.size)
    }

    @Test
    fun `a second toggle supersedes the pending home stage and restarts the reveal`() {
        val recorder = Recorder()
        recorder.controller.trigger(Offset(1f, 1f), Color.Red) {}
        val firstId = (recorder.state as ThemeTransition.State.Revealing).id

        // Second toggle before the first reveal finishes.
        recorder.controller.trigger(Offset(5f, 5f), Color.Green) {}
        val second = recorder.state as ThemeTransition.State.Revealing
        assertTrue("restarted rather than resumed", second.id > firstId)
        assertEquals(Color.Green, second.coverColor)

        // Only the latest change continues to Home.
        recorder.controller.onHomeVisible()
        val homeReveal = recorder.state as ThemeTransition.State.Revealing
        assertTrue(homeReveal.isHomeStage)
        assertEquals(Color.Green, homeReveal.coverColor)
    }

    @Test
    fun `home visible without a pending toggle is a no-op`() {
        val recorder = Recorder()
        recorder.controller.onHomeVisible()
        assertEquals(ThemeTransition.State.Idle, recorder.state)
        assertTrue(recorder.reveals.isEmpty())
    }

    @Test
    fun `the home stage spreads from the profile button when home has reported it`() {
        val recorder = Recorder()
        recorder.controller.homeOrigin = Offset(900f, 200f)
        recorder.controller.trigger(Offset(1f, 2f), Color.Blue) {}
        assertEquals(
            "the profile stage still starts at the switch",
            Offset(1f, 2f),
            (recorder.state as ThemeTransition.State.Revealing).origin
        )

        recorder.controller.onHomeVisible()

        assertEquals(
            Offset(900f, 200f),
            (recorder.state as ThemeTransition.State.Revealing).origin
        )
    }

    @Test
    fun `the ink edge is uneven but always ends past the farthest corner`() {
        val full = (2 * Math.PI).toFloat()
        val factors = (0 until 360).map { ThemeTransition.inkEdgeFactor(full * it / 360, 1f) }
        assertTrue("not a plain circle", factors.max() - factors.min() > 0.05f)
        assertTrue(factors.min() * ThemeTransition.Config().maxRadiusFactor > 1f)
        assertEquals(
            "the outline closes without a step",
            ThemeTransition.inkEdgeFactor(0f, 0.5f),
            ThemeTransition.inkEdgeFactor(full, 0.5f),
            0.001f
        )
    }
}
