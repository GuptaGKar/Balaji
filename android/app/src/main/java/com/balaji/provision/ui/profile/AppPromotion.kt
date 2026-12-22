package com.balaji.provision.ui.profile

/**
 * Play Store listing links and the pre-written "Share app" copy.
 *
 * The application id is passed in rather than read from BuildConfig so the JVM
 * tests can pin the exact URL a customer is sent to, and so a build for a
 * different application id can never point a user at the wrong listing.
 *
 * Testers asked for both a "Rate Your App" and a "Share App" entry in settings
 * (testers_feedback.pdf, items 3 and 4).
 */
object AppPromotion {

    /**
     * English key for the share copy. Resolved with
     * `LocalAppStrings.current.format(SHARE_TEMPLATE, link)` before it leaves
     * the device, so the recipient receives it in the sender's app language.
     * The link is the last thing in the message so a truncating preview still
     * shows what to tap.
     */
    const val SHARE_TEMPLATE: String =
        "I order groceries from my local Balaji Provision Store in this app — " +
            "live prices, real stock and cash on delivery. Install it here: %s"

    /**
     * Referral share copy: the code, then the invite link. The link adds the code by itself; the
     * code is there for a friend who already has the app. Localised like [SHARE_TEMPLATE].
     */
    const val REFERRAL_TEMPLATE: String =
        "Order groceries from Balaji Provision Store and get a coupon after your first order. " +
            "My referral code is %s, and this link adds it for you: %s"

    /** Opens the Play Store app when one is installed. */
    fun marketUri(applicationId: String): String = "market://details?id=$applicationId"

    /** Browser fallback for devices without the Play Store app (sideloaded installs). */
    fun webUrl(applicationId: String): String =
        "https://play.google.com/store/apps/details?id=$applicationId"

    /**
     * Fills [link] into [template]. Kept here so the default copy — and any
     * translated variant — is testable without an Android device.
     */
    fun shareMessage(template: String, link: String): String = String.format(template, link)
}
