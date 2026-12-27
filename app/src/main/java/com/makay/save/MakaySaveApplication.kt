package com.makay.save

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.makay.save.data.AppSettingsStore
import com.makay.save.data.DownloadsRepository
import com.makay.save.data.HistoryRepository
import com.makay.save.data.model.SocialPlatform
import com.makay.save.net.Http
import com.makay.save.net.MemoryCookieJar
import com.makay.save.net.SessionStore
import com.makay.save.util.SoftErrorLogger
import com.makay.save.worker.DownloadManagerEngine

/**
 * Uygulama yaşam döngüsü boyunca tekil nesneleri yönetir.
 * Başlangıçta: ayarlar, oturum çerezleri, indirme kuyruğu, bildirim kanalı.
 */
class MakaySaveApplication : Application() {

    companion object {
        const val NOTIF_CHANNEL_DOWNLOADS = "makay_save_downloads"
        lateinit var instance: MakaySaveApplication
            private set

        /** Platform kimliğine göre oturum çerezi alan adları (alt alan adları dahil eşleşir). */
        private val SESSION_HOSTS: Map<String, List<String>> = mapOf(
            // Instagram oturumu yalnızca Instagram alan adlarına yazılır; facebook/fbcdn
            // çerezleri Facebook oturumuna aittir (kapsam genişletilmez).
            "instagram" to listOf("instagram.com", "cdninstagram.com"),
            "tiktok" to listOf("tiktok.com", "tiktokv.com", "tiktokcdn.com", "byteoversea.com", "ibytedtos.com", "muscdn.com"),
            "facebook" to listOf("facebook.com", "fbcdn.net", "fbcdn.com", "fb.watch"),
            "twitter" to listOf("x.com", "twitter.com", "twimg.com", "t.co"),
            "youtube" to listOf("youtube.com", "youtu.be", "googlevideo.com", "ytimg.com", "google.com"),
            "pinterest" to listOf("pinterest.com", "pinimg.com", "pin.it"),
            "threads" to listOf("threads.net", "threads.com", "instagram.com", "cdninstagram.com"),
            "reddit" to listOf("reddit.com", "redd.it", "reddituploads.com", "redditmedia.com", "i.redd.it", "v.redd.it"),
            "linkedin" to listOf("linkedin.com", "licdn.com"),
            "snapchat" to listOf("snapchat.com", "sc-cdn.net", "snap.com")
        )
    }

    lateinit var settings: AppSettingsStore
        private set
    lateinit var downloadsRepo: DownloadsRepository
        private set
    lateinit var historyRepo: HistoryRepository
        private set
    lateinit var sessionStore: SessionStore
        private set
    lateinit var engine: DownloadManagerEngine
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        // Kalıcı tanılama günlüğü + çökme yakalayıcı (Hata raporu için)
        runCatching { com.makay.save.util.SoftErrorLogger.init(this) }
        // Kayıtlı dil seçimini yükle (soğuk açılışta seçim kaybolmasın)
        runCatching { com.makay.save.util.Lang.init(this) }
        settings = AppSettingsStore.get(this)
        downloadsRepo = DownloadsRepository.get(this)
        historyRepo = HistoryRepository(this)

        // Oturum çerezlerini yükle ve OkHttp istemcisini kur
        sessionStore = SessionStore.get(this)
        sessionStore.init()
        // Girişte kullanılan UA saklandıysa oturumlu isteklerde aynı UA kullanılır.
        // Eski sürümlerde giriş yapıldıysa meta boştur: cihazın WebView varsayılan UA'sına düş
        // (sabit masaüstü UA'sı oturumla uyuşmadığı için API istekleri reddediliyordu).
        val savedIgUa = sessionStore.meta("instagram", "ua").takeIf { it.isNotBlank() }
        val fallbackIgUa = runCatching { android.webkit.WebSettings.getDefaultUserAgent(this) }.getOrNull()
        Http.instagramUserAgent = savedIgUa ?: fallbackIgUa
        if (savedIgUa == null && fallbackIgUa != null && sessionStore.hasSession("instagram")) {
            runCatching { sessionStore.putMeta("instagram", "ua", fallbackIgUa) }
        }
        registerSessionHosts(sessionStore)
        Http.authedClient = Http.client.newBuilder()
            .cookieJar(sessionStore.cookieJar())
            .build()

        engine = DownloadManagerEngine.get(this)
        // Silinmiş kayıtlara ait yetim .part/.meta dosyalarını temizle (resume depoları)
        runCatching { engine.pruneOrphanPartials(downloadsRepo.records.value.map { it.id }.toSet()) }
        // Süresi dolmuş CDN URL'si (403/404/410): kaynağı yeniden çözüp aynı medyanın taze URL'sini dene
        engine.reResolver = { record ->
            val target = record.permalink ?: record.sourceUrl ?: ""
            if (target.isBlank()) null else {
                val result = runCatching {
                    com.makay.save.parser.ScraperRepository().resolve(target, settings.get().quality)
                }.getOrNull()
                val candidates = result?.items?.filter { it.type == record.type } ?: emptyList()
                // 1) Aynı kullanıcı adı + açıklama
                val match = candidates.firstOrNull { it.username == record.username && it.caption == record.caption }
                    ?: candidates.firstOrNull { it.username == record.username }
                    ?: candidates.firstOrNull()
                match?.url
            }
        }
        engine.resume()

        // Kesilen indirmeleri kuyruğa geri al
        runCatching { downloadsRepo.requeueInterrupted() }

        // WorkManager: süreç öldürüldükten sonra bekleyen kuyruk ve düzenli (15 dk) ağ güvenlik ağı
        runCatching { com.makay.save.worker.QueuedDownloadWorker.schedulePeriodic(this) }
        if (downloadsRepo.getActive().isNotEmpty()) {
            runCatching { com.makay.save.worker.QueuedDownloadWorker.schedulePump(this, "startup") }
        }

        // Ağ geri geldiğinde bekleyen kuyruğu otomatik devam ettir (Wi-Fi zorunluluğu dahil)
        networkWatcher = com.makay.save.worker.NetworkWatcher(this).also { watcher ->
            watcher.start { engine.resume() }
        }

        createNotificationChannel()
    }

    private var networkWatcher: com.makay.save.worker.NetworkWatcher? = null

    override fun onTerminate() {
        networkWatcher?.stop()
        super.onTerminate()
    }

    private fun registerSessionHosts(sessions: SessionStore) {
        val jar: MemoryCookieJar = sessions.cookieJar()
        SESSION_HOSTS.forEach { (platformId, list) -> sessions.registerPlatformHosts(platformId, list) }
        SoftErrorLogger.debug("App", "Oturum host eşlemeleri yüklendi: ${SESSION_HOSTS.size}")
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            NOTIF_CHANNEL_DOWNLOADS,
            "İndirilenler",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "MakaySave indirme bildirimleri"
            setShowBadge(true)
        }
        manager.createNotificationChannel(channel)
    }
}
