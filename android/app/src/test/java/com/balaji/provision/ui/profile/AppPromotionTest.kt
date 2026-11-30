package com.balaji.provision.ui.profile

import com.balaji.provision.ui.i18n.AppLanguage
import com.balaji.provision.ui.i18n.AppStrings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Coverage for the Rate/Share entries the testers asked for
 * (testers_feedback.pdf, items 3 and 4): the listing URL must match the
 * installed application id, and the shared message must stay usable when the
 * app is not on Play yet (sideloaded pilot installs).
 */
class AppPromotionTest {

    private val customerId = "com.balaji.provision"
    private val staffId = "com.balaji.provision.staff"

    @Test
    fun `market uri points at the given application id`() {
        assertEquals("market://details?id=com.balaji.provision", AppPromotion.marketUri(customerId))
        assertEquals(
            "market://details?id=com.balaji.provision.staff",
            AppPromotion.marketUri(staffId)
        )
    }

    @Test
    fun `web url points at the given application id`() {
        assertEquals(
            "https://play.google.com/store/apps/details?id=com.balaji.provision",
            AppPromotion.webUrl(customerId)
        )
        assertEquals(
            "https://play.google.com/store/apps/details?id=com.balaji.provision.staff",
            AppPromotion.webUrl(staffId)
        )
    }

    @Test
    fun `web url is https so it is shareable outside the Play app`() {
        assertTrue(AppPromotion.webUrl(customerId).startsWith("https://"))
        assertFalse(AppPromotion.webUrl(customerId).startsWith("market:"))
    }

    @Test
    fun `share message embeds the link exactly once`() {
        val link = AppPromotion.webUrl(customerId)
        val message = AppPromotion.shareMessage(AppPromotion.SHARE_TEMPLATE, link)
        assertEquals(1, Regex.escape(link).toRegex().findAll(message).count())
        assertTrue(message.endsWith(link))
    }

    @Test
    fun `share template has exactly one format placeholder`() {
        assertEquals(1, Regex("%s").findAll(AppPromotion.SHARE_TEMPLATE).count())
    }

    @Test
    fun `share message is a non-blank promotional sentence`() {
        val message = AppPromotion.shareMessage(
            AppPromotion.SHARE_TEMPLATE,
            AppPromotion.webUrl(customerId)
        )
        assertTrue(message.isNotBlank())
        assertTrue(message.contains("Balaji Provision Store"))
    }

    @Test
    fun `share template resolves through Hindi without losing the link`() {
        val hindi = AppStrings(AppLanguage.HINDI)
        val link = AppPromotion.webUrl(customerId)
        val message = AppPromotion.shareMessage(hindi.text(AppPromotion.SHARE_TEMPLATE), link)
        assertTrue(message.endsWith(link))
        assertTrue(message.contains("बालाजी"))
    }

    @Test
    fun `share template resolves through English unchanged`() {
        val english = AppStrings(AppLanguage.ENGLISH)
        assertEquals(AppPromotion.SHARE_TEMPLATE, english.text(AppPromotion.SHARE_TEMPLATE))
    }
}
