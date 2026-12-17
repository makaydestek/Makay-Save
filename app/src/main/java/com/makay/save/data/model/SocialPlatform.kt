package com.makay.save.data.model

import android.net.Uri

/**
 * Desteklenen sosyal medya platformları.
 * Her platform bir giriş (hesap bağlama) akışı ve medya ayrıştırma profili taşır.
 */
enum class SocialPlatform(
    val id: String,
    val displayName: String,
    val emoji: String,
    val webOrigin: String,
    val loginUrl: String,
    val packageName: String,
    val accentColor: Long,
    /** Hesabın "profil" sayfasında gösterilen listeleme yolu; null ise profil listeleme yoktur. */
    val profileListing: Boolean = true
) {
    INSTAGRAM(
        id = "instagram",
        displayName = "Instagram",
        emoji = "📸",
        webOrigin = "https://www.instagram.com",
        loginUrl = "https://www.instagram.com/accounts/login/",
        packageName = "com.instagram.android",
        accentColor = 0xFFE1306C
    ),
    TIKTOK(
        id = "tiktok",
        displayName = "TikTok",
        emoji = "🎵",
        webOrigin = "https://www.tiktok.com",
        loginUrl = "https://www.tiktok.com/login",
        packageName = "com.zhiliaoapp.musically",
        accentColor = 0xFF25F4EE
    ),
    FACEBOOK(
        id = "facebook",
        displayName = "Facebook",
        emoji = "👥",
        webOrigin = "https://www.facebook.com",
        loginUrl = "https://www.facebook.com/login/",
        packageName = "com.facebook.katana",
        accentColor = 0xFF1877F2
    ),
    TWITTER(
        id = "twitter",
        displayName = "X (Twitter)",
        emoji = "🐦",
        webOrigin = "https://x.com",
        loginUrl = "https://x.com/login",
        packageName = "com.twitter.android",
        accentColor = 0xFF1D9BF0
    ),
    YOUTUBE(
        id = "youtube",
        displayName = "YouTube",
        emoji = "▶️",
        webOrigin = "https://www.youtube.com",
        loginUrl = "https://www.youtube.com/signin",
        packageName = "com.google.android.youtube",
        accentColor = 0xFFFF0000,
        profileListing = false
    ),
    PINTEREST(
        id = "pinterest",
        displayName = "Pinterest",
        emoji = "📌",
        webOrigin = "https://www.pinterest.com",
        loginUrl = "https://www.pinterest.com/login/",
        packageName = "com.pinterest",
        accentColor = 0xFFE60023
    ),
    THREADS(
        id = "threads",
        displayName = "Threads",
        emoji = "🧵",
        webOrigin = "https://www.threads.net",
        loginUrl = "https://www.threads.net/login",
        packageName = "com.instagram.barcelona",
        accentColor = 0xFF101010
    ),
    REDDIT(
        id = "reddit",
        displayName = "Reddit",
        emoji = "👽",
        webOrigin = "https://www.reddit.com",
        loginUrl = "https://www.reddit.com/login/",
        packageName = "com.reddit.frontpage",
        accentColor = 0xFFFF4500
    ),
    LINKEDIN(
        id = "linkedin",
        displayName = "LinkedIn",
        emoji = "💼",
        webOrigin = "https://www.linkedin.com",
        loginUrl = "https://www.linkedin.com/login",
        packageName = "com.linkedin.android",
        accentColor = 0xFF0A66C2
    ),
    SNAPCHAT(
        id = "snapchat",
        displayName = "Snapchat",
        emoji = "👻",
        webOrigin = "https://www.snapchat.com",
        loginUrl = "https://accounts.snapchat.com/accounts/login",
        packageName = "com.snapchat.android",
        accentColor = 0xFFFFFC00,
        profileListing = false
    ),
    GENERIC(
        id = "generic",
        displayName = "Web",
        emoji = "🌐",
        webOrigin = "",
        loginUrl = "",
        packageName = "",
        accentColor = 0xFF3F8CFF,
        profileListing = false
    );

    val isGeneric: Boolean get() = this == GENERIC

    /** Platformun hesap bağlama ekranında gösterilen giriş URL'si. */
    val hasLogin: Boolean get() = loginUrl.isNotEmpty()

    companion object {
        fun fromId(id: String?): SocialPlatform =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: GENERIC

        val loginPlatforms: List<SocialPlatform> = entries.filter { it.hasLogin }
    }
}

/** Bağlantıda sezgisel olarak bulunan URL satırı (ön izleme için). */
data class DetectedLink(
    val raw: String,
    val platform: SocialPlatform,
    val kind: LinkKind
)

enum class LinkKind(val label: String) {
    POST("Gönderi"),
    REEL("Reels"),
    STORY("Hikâye"),
    PROFILE("Profil"),
    VIDEO("Video"),
    SHORT("Kısa video"),
    PIN("Pin"),
    HIGHLIGHT("Öne Çıkan"),
    UNKNOWN("Bağlantı")
}

/** Kullanıcının paylaştığı veya pano yoluyla gelen bağlantıdan türetilen bilgiler. */
data class ParsedLink(
    val url: String,
    val platform: SocialPlatform,
    val kind: LinkKind,
    val username: String? = null,
    /** Aşağıdaki "posts/<id>/" gibi parçalardan çıkarılan içerik kimliği (varsa). */
    val shortcode: String? = null
) {
    /** Profil sayfasındaki tüm gönderiler gibi bir listeleme isteği mi? */
    val isProfileListing: Boolean
        get() = platform.profileListing && username != null &&
            (kind == LinkKind.PROFILE || kind == LinkKind.REEL)
}
