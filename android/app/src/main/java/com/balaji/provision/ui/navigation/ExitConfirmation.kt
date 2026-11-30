package com.balaji.provision.ui.navigation

/**
 * Whether the system Back gesture on [currentRoute] should ask before closing
 * the app instead of finishing the activity immediately.
 *
 * Home is the nav graph's start destination, so Back there has nothing to pop
 * and would otherwise close the app on the first press. Every other route has
 * an entry beneath it and pops normally, so only home confirms. Testers
 * reported accidental exits from the home screen (testers_feedback.pdf, item 2).
 *
 * Kept as a pure function so the rule is covered by JVM tests rather than only
 * by an on-device press.
 */
fun shouldConfirmExitBeforeClosing(currentRoute: String?): Boolean = currentRoute == "home"
