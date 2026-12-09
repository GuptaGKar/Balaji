package com.balaji.provision.ui.coachmarks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The session rules behind the on-page coach marks.
 *
 * These are the parts a device pass cannot pin down cheaply: that a cold start
 * never shows the tips, that every page shows them once after a real login,
 * and that Profile's "How to use" brings them back without signing out.
 */
class CoachMarksViewModelTest {

    @Test
    fun `a restored session starts with the tour disarmed`() {
        val viewModel = CoachMarksViewModel()

        assertFalse(viewModel.state.value.armed)
        assertFalse(viewModel.shouldShow("home"))
        assertFalse(viewModel.shouldShow("cart"))
    }

    @Test
    fun `a successful login arms every page`() {
        val viewModel = CoachMarksViewModel()

        viewModel.armForLogin()

        assertTrue(viewModel.state.value.armed)
        assertTrue(viewModel.state.value.seenPages.isEmpty())
        CoachTipCatalog.pages.forEach { page ->
            assertTrue("$page should show after login", viewModel.shouldShow(page))
        }
    }

    @Test
    fun `dismissing a page only hides that page`() {
        val viewModel = CoachMarksViewModel()
        viewModel.armForLogin()

        viewModel.markSeen("home")

        assertFalse(viewModel.shouldShow("home"))
        assertTrue(viewModel.shouldShow("listing"))
        assertEquals(setOf("home"), viewModel.state.value.seenPages)
    }

    @Test
    fun `marking the same page twice keeps one entry`() {
        val viewModel = CoachMarksViewModel()
        viewModel.armForLogin()

        viewModel.markSeen("cart")
        viewModel.markSeen("cart")

        assertEquals(setOf("cart"), viewModel.state.value.seenPages)
    }

    @Test
    fun `a second login starts the tour again`() {
        val viewModel = CoachMarksViewModel()
        viewModel.armForLogin()
        viewModel.markSeen("home")
        viewModel.markSeen("cart")

        viewModel.armForLogin()

        assertTrue(viewModel.shouldShow("home"))
        assertTrue(viewModel.shouldShow("cart"))
    }

    @Test
    fun `how to use replays every page without changing the armed state`() {
        val viewModel = CoachMarksViewModel()
        viewModel.armForLogin()
        viewModel.markSeen("home")
        viewModel.markSeen("account")

        viewModel.rearmAll()

        assertTrue(viewModel.state.value.armed)
        assertTrue(viewModel.state.value.seenPages.isEmpty())
        CoachTipCatalog.pages.forEach { page ->
            assertTrue("$page should replay", viewModel.shouldShow(page))
        }
    }

    @Test
    fun `how to use arms a restored session so replay still works`() {
        val viewModel = CoachMarksViewModel()

        viewModel.rearmAll()

        assertTrue(viewModel.state.value.armed)
        assertTrue(viewModel.state.value.seenPages.isEmpty())
        CoachTipCatalog.pages.forEach { page ->
            assertTrue("$page should replay", viewModel.shouldShow(page))
        }
    }
}
