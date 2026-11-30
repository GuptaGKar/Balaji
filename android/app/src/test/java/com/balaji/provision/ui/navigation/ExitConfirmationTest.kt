package com.balaji.provision.ui.navigation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The tester's report says Back on the main/home screen closes the app with no
 * confirmation (testers_feedback.pdf, item 2). Only the start destination may
 * intercept Back; every other route must keep popping normally, or the user
 * would be unable to leave a screen at all.
 */
class ExitConfirmationTest {

    @Test
    fun `home asks before closing`() {
        assertTrue(shouldConfirmExitBeforeClosing("home"))
    }

    @Test
    fun `every other route pops instead of asking`() {
        listOf(
            "categories",
            "orders",
            "cart",
            "account",
            "requests",
            "favourites",
            "listing/all",
            "listing/abc?focusSearch=false",
            "product/123",
            "order/456",
            "legal/privacy"
        ).forEach { route ->
            assertFalse("route should pop normally: $route", shouldConfirmExitBeforeClosing(route))
        }
    }

    @Test
    fun `an unresolved route does not ask`() {
        assertFalse(shouldConfirmExitBeforeClosing(""))
        assertFalse(shouldConfirmExitBeforeClosing(null))
    }

    @Test
    fun `a route that merely starts with home still pops`() {
        assertFalse(shouldConfirmExitBeforeClosing("home/details"))
        assertFalse(shouldConfirmExitBeforeClosing("homepage"))
    }
}
