package com.scaleguard.app.notifications

import java.util.Locale

object YemeksepetiNotificationMatcher {
    private const val PACKAGE_NAME = "com.yemeksepeti.android"
    private val TURKISH_LOCALE = Locale.forLanguageTag("tr")
    private val ORDER_KEYWORDS = listOf("siparişiniz alındı", "siparişiniz yolda")

    fun isYemeksepetiOrderNotification(packageName: String, title: String?, text: String?): Boolean {
        if (packageName != PACKAGE_NAME) {
            return false
        }
        val combined = ((title ?: "") + " " + (text ?: "")).lowercase(TURKISH_LOCALE)
        return ORDER_KEYWORDS.any { combined.contains(it) }
    }
}
