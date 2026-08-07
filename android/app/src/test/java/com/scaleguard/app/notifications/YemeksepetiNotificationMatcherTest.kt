package com.scaleguard.app.notifications

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YemeksepetiNotificationMatcherTest {
    @Test
    fun `matches when package is Yemeksepeti and text confirms an order`() {
        val result = YemeksepetiNotificationMatcher.isYemeksepetiOrderNotification(
            packageName = "com.yemeksepeti.android",
            title = "Siparişiniz Alındı!",
            text = "Restoranın siparişini hazırlıyor."
        )
        assertTrue(result)
    }

    @Test
    fun `does not match when package is not Yemeksepeti`() {
        val result = YemeksepetiNotificationMatcher.isYemeksepetiOrderNotification(
            packageName = "com.some.other.app",
            title = "Siparişiniz Alındı!",
            text = "Restoranın siparişini hazırlıyor."
        )
        assertFalse(result)
    }

    @Test
    fun `does not match a Yemeksepeti promo notification without order keywords`() {
        val result = YemeksepetiNotificationMatcher.isYemeksepetiOrderNotification(
            packageName = "com.yemeksepeti.android",
            title = "Bu haftaya özel indirimler!",
            text = "Kaçırma, yüzde 20 indirim seni bekliyor."
        )
        assertFalse(result)
    }

    @Test
    fun `matches an order-on-the-way notification with a null title`() {
        val result = YemeksepetiNotificationMatcher.isYemeksepetiOrderNotification(
            packageName = "com.yemeksepeti.android",
            title = null,
            text = "Siparişiniz yolda, afiyet olsun!"
        )
        assertTrue(result)
    }

    @Test
    fun `matches an all-caps Turkish title using dotted and dotless I correctly`() {
        val result = YemeksepetiNotificationMatcher.isYemeksepetiOrderNotification(
            packageName = "com.yemeksepeti.android",
            title = "SİPARİŞİNİZ ALINDI",
            text = null
        )
        assertTrue(result)
    }
}
