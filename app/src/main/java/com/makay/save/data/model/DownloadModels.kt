package com.makay.save.data.model

/** İndirme durumu. Benzersiz id'li kalıcı kayıt. */
data class DownloadRecord(
    val id: String,
    val url: String,
    val platformId: String,
    val typeId: String,
    val username: String? = null,
    val caption: String? = null,
    val thumbnailUrl: String? = null,
    val permalink: String? = null,
    val sourceUrl: String? = null,
    /** Sunucudan/CDN URL'sinden gelen orijinal dosya adı (varsa) — kayıt adı olarak tercih edilir. */
    val originalName: String? = null,
    val fileName: String? = null,
    val localPath: String? = null,
    val mime: String? = null,
    val sizeBytes: Long = 0L,
    val downloadedBytes: Long = 0L,
    val progress: Int = 0,
    val status: String = STATUS_QUEUED,
    val error: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null,
    val retryCount: Int = 0,
    /** Çoklu (carousel/toplu) indirmede sıra numarası (1'den başlar); dosya adını benzersizleştirir. */
    val orderIndex: Int = 0,
    /** Video only akışlarda ayrı ses akışı URL'si; indirme sonrası MediaMuxer ile birleştirilir. */
    val audioUrl: String? = null
) {
    val platform: SocialPlatform get() = SocialPlatform.fromId(platformId)
    val type: MediaType get() = MediaType.fromId(typeId)

    companion object {
        const val STATUS_QUEUED = "queued"
        const val STATUS_RUNNING = "running"
        const val STATUS_DONE = "done"
        const val STATUS_FAILED = "failed"
        const val STATUS_CANCELLED = "cancelled"
        const val STATUS_PAUSED = "paused"

        fun newFor(item: MediaItem, sourceUrl: String, id: String = newId(), orderIndex: Int = 0): DownloadRecord =
            DownloadRecord(
                id = id,
                url = item.url,
                platformId = item.platform.id,
                typeId = item.type.id,
                username = item.username,
                caption = item.caption,
                thumbnailUrl = item.thumbnailUrl,
                permalink = item.permalink,
                sourceUrl = sourceUrl,
                originalName = com.makay.save.worker.FileNaming.originalNameFromUrl(item.url),
                progress = 0,
                status = STATUS_QUEUED,
                orderIndex = orderIndex,
                audioUrl = item.audioUrl
            )

        fun newId(): String = java.util.UUID.randomUUID().toString()
    }
}

/** Uygulama ayarları (DataStore ile saklanır). */
data class SaveSettings(
    val subFolder: String = "MakaySave",
    val wifiOnly: Boolean = false,
    val concurrentDownloads: Int = 3,
    val quality: String = QUALITY_BEST,
    val autoDetectClipboard: Boolean = true,
    val saveOriginalName: Boolean = true,
    val saveMetadata: Boolean = true,
    val firstLaunchDone: Boolean = false,
    /** Paylaşılan linkle uygulama açıldığında analizden hemen sonra tüm medyayı indir. */
    val autoDownloadOnShare: Boolean = false,
    /** Tema tercihi: "system" (sistem), "light" (açık), "dark" (koyu). */
    val themeMode: String = THEME_SYSTEM,
    /** İndirme hızı sınırı (KB/sn). 0 = sınırsız. */
    val downloadSpeedLimitKbps: Int = 0,
    /** Gece saati indirmeyi etkinleştir (0-23 arası başlangıç saati, -1 = kapalı). */
    val scheduledDownloadStartHour: Int = -1,
    /** Gece saati indirme bitiş saati (0-23 arası). */
    val scheduledDownloadEndHour: Int = 8
) {
    companion object {
        const val QUALITY_BEST = "best"
        const val QUALITY_MEDIUM = "medium"
        const val QUALITY_LOW = "low"
        val qualityOptions = listOf(QUALITY_BEST, QUALITY_MEDIUM, QUALITY_LOW)

        const val THEME_SYSTEM = "system"
        const val THEME_LIGHT = "light"
        const val THEME_DARK = "dark"
        val themeOptions = listOf(THEME_SYSTEM, THEME_LIGHT, THEME_DARK)
    }
}
