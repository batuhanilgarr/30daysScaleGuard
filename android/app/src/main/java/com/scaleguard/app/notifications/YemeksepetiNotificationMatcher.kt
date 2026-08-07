package com.scaleguard.app.notifications

object YemeksepetiNotificationMatcher {
    private const val PACKAGE_NAME = "com.yemeksepeti.android"
    private val ORDER_KEYWORDS = listOf("siparişiniz alındı", "siparişiniz yolda")

    fun isYemeksepetiOrderNotification(packageName: String, title: String?, text: String?): Boolean {
        if (packageName != PACKAGE_NAME) {
            return false
        }
        val combined = ((title ?: "") + " " + (text ?: "")).lowercase()
        return ORDER_KEYWORDS.any { combined.contains(it) }
    }
}
