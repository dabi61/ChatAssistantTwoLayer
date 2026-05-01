package com.example.screensemanticscanner.preprocess

import java.security.MessageDigest

class PackageCategoryDetector {
    private val chatPackages = setOf(
        "com.facebook.orca",
        "com.zing.zalo",
        "org.telegram.messenger",
        "com.whatsapp",
        "com.google.android.apps.messaging",
    )
    private val socialPackages = setOf("com.instagram.android", "com.facebook.katana")
    private val videoPackages = setOf("com.ss.android.ugc.trill", "com.zhiliaoapp.musically", "com.google.android.youtube")
    private val browserPackages = setOf(
        "com.android.chrome",
        "org.mozilla.firefox",
        "com.microsoft.emmx",
        "com.brave.browser",
        "com.sec.android.app.sbrowser",
    )
    private val shoppingPackages = setOf(
        "com.shopee.vn",
        "com.lazada.android",
        "com.tiki.app",
        "com.amazon.mShop.android.shopping",
    )

    fun detect(packageName: String?): PackageInfoFeatures {
        val name = packageName?.takeIf { it.isNotBlank() }
        val comparable = name.orEmpty().lowercase()
        val category = when {
            comparable in chatPackages -> PackageCategory.MESSAGING
            comparable in browserPackages -> PackageCategory.BROWSER
            comparable in socialPackages -> PackageCategory.SOCIAL
            comparable in videoPackages -> PackageCategory.VIDEO
            comparable in shoppingPackages -> PackageCategory.SHOPPING
            comparable.contains("bank") ||
                comparable.contains("pay") ||
                comparable.contains("wallet") ||
                comparable.contains("finance") ||
                comparable.contains("momo") ||
                comparable.contains("vietcombank") ||
                comparable.contains("techcombank") ||
                comparable.contains("mbbank") -> PackageCategory.BANKING
            comparable.startsWith("com.android.settings") ||
                comparable.startsWith("com.google.android.permission") -> PackageCategory.SYSTEM
            else -> PackageCategory.UNKNOWN
        }
        return PackageInfoFeatures(
            name = name,
            hash = sha256(name.orEmpty()),
            categoryGuess = category,
            isKnownChatApp = category == PackageCategory.MESSAGING && comparable in chatPackages,
        )
    }

    private fun sha256(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }
}
