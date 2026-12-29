package com.makay.save.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.makay.save.MakaySaveApplication
import com.makay.save.data.model.DownloadRecord
import com.makay.save.data.model.LinkKind
import com.makay.save.data.model.MediaExtractionResult
import com.makay.save.data.model.MediaItem
import com.makay.save.data.model.MediaType
import com.makay.save.data.model.ParsedLink
import com.makay.save.data.model.ResolvedLinkRecord
import com.makay.save.data.model.SaveSettings
import com.makay.save.data.model.SocialPlatform
import com.makay.save.net.SessionStore
import com.makay.save.parser.ScraperRepository
import com.makay.save.util.FormatUtils
import com.makay.save.util.LinkUtils
import com.makay.save.worker.DownloadManagerEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Bağlantı çözme/indirme durumu (Ana Sayfa + Bağlantı Sonucu ekranı ortak kullanır). */
data class ResolveUiState(
    val inputUrl: String = "",
    val analyzing: Boolean = false,
    val result: MediaExtractionResult? = null,
    val selectedIds: Set<String> = emptySet(),
    val error: String? = null,
    val filterType: MediaType? = null,
    val infoMessage: String? = null,
    val webviewUrl: String? = null
)

/** İndirme listesi görünüm durumu. */
data class DownloadUiState(
    val records: List<DownloadRecord> = emptyList(),
    val filter: String = "all"
)

class SaveViewModel(app: Application) : AndroidViewModel(app) {

    private val graph = app as MakaySaveApplication
    private val scraper = ScraperRepository()
    private val healthStore = com.makay.save.worker.PlatformHealthStore(app)
    val settingsStore = graph.settings
    val downloadsRepo = graph.downloadsRepo
    val historyRepo = graph.historyRepo
    val sessionStore: SessionStore = graph.sessionStore
    val engine: DownloadManagerEngine = graph.engine

    val settings: StateFlow<SaveSettings> = settingsStore.settings
    val downloads: StateFlow<List<DownloadRecord>> = downloadsRepo.records
    val history: StateFlow<List<ResolvedLinkRecord>> = historyRepo.items
    val active: StateFlow<Map<String, DownloadManagerEngine.ActiveDownload>> = engine.active
    val completedNotice: StateFlow<Pair<String, String>?> = engine.completedNotice
    val failedNotice: StateFlow<Pair<String, String>?> = engine.failedNotice

    private val _resolve = MutableStateFlow(ResolveUiState())
    val resolve: StateFlow<ResolveUiState> = _resolve.asStateFlow()

    /** Oturum durumları (platformId -> bağlı mı). */
    private val _sessions = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val sessions: StateFlow<Map<String, Boolean>> = _sessions.asStateFlow()

    private val _sessionMeta = MutableStateFlow<Map<String, String>>(emptyMap())
    val sessionMeta: StateFlow<Map<String, String>> = _sessionMeta.asStateFlow()

    /** Oturumu bağlı görünmesine rağmen giriş duvarı alınan (bayatlamış) platformlar. */
    private val _staleSessions = MutableStateFlow<Set<String>>(emptySet())
    val staleSessions: StateFlow<Set<String>> = _staleSessions.asStateFlow()

    /** Üst üste başarısız çözümlemeler nedeniyle sorunlu görünen platformlar. */
    private val _degradedPlatforms = MutableStateFlow(healthStore.degradedPlatforms())
    val degradedPlatforms: StateFlow<Set<String>> = _degradedPlatforms.asStateFlow()

    private fun markSessionStale(platformId: String) {
        if (_sessions.value[platformId] == true) _staleSessions.update { it + platformId }
    }

    private fun clearSessionStale(platformId: String) {
        if (platformId in _staleSessions.value) _staleSessions.update { it - platformId }
    }

    private val knownIds = HashSet<String>()
    private var pendingShareAutoDownload = false

    init {
        viewModelScope.launch {
            downloads.collect { list ->
                val newDone = list.filter { it.status == DownloadRecord.STATUS_DONE && knownIds.add(it.id) }
                if (newDone.isNotEmpty()) {
                    _resolve.update { it.copy(infoMessage = com.makay.save.util.Lang.t("${newDone.size} medya kaydedildi", "${newDone.size} media saved")) }
                }
            }
        }
        refreshSessions()
    }

    // ---------------------------------------------------------------------
    // Ayarlar
    // ---------------------------------------------------------------------

    fun updateSettings(transform: (SaveSettings) -> SaveSettings) = settingsStore.update(transform)

    // ---------------------------------------------------------------------
    // Bağlantı çözme
    // ---------------------------------------------------------------------

    fun setInputUrl(value: String) {
        _resolve.update { it.copy(inputUrl = value, error = null) }
    }

    /** Panodaki bağlantıyı girdi alanına yapıştırır. */
    fun pasteFromClipboard(text: String?) {
        val url = LinkUtils.extractFirstUrl(text) ?: text?.trim().orEmpty()
        if (url.isNotEmpty()) _resolve.update { it.copy(inputUrl = url, error = null) }
    }

    fun clearInput() {
        _resolve.value = ResolveUiState()
    }

    fun setFilter(type: MediaType?) {
        _resolve.update { it.copy(filterType = type) }
    }

    /** Otomatik gizli tarayıcı açılışı tetiklendikten sonra tekrar tetiklenmemesi için temizlenir. */
    fun consumeWebviewUrl() {
        _resolve.update { it.copy(webviewUrl = null) }
    }

    /** Kullanıcı girdisini normalleştirip çözer. */
    fun analyze(rawInput: String = _resolve.value.inputUrl) {
        // Sondaki "==" / takip parametreleri temizlenir; link platforma göre normalize edilir
        val cleaned = LinkUtils.extractFirstUrl(rawInput) ?: LinkUtils.cleanUrl(rawInput)
        val url = cleaned.trim().takeIf { it.startsWith("http", ignoreCase = true) }?.let { LinkUtils.parseLink(LinkUtils.normalizeForFetch(it)) }
        if (url == null) {
            _resolve.update { it.copy(error = tr("Geçerli bir bağlantı bulunamadı")) }
            return
        }
        analyzeParsed(url)
    }

    private fun analyzeParsed(link: ParsedLink) {
        _resolve.update {
            it.copy(
                inputUrl = link.url,
                analyzing = true,
                result = null,
                selectedIds = emptySet(),
                error = null,
                webviewUrl = null,
                filterType = null
            )
        }
        viewModelScope.launch {
            val quality = settingsStore.get().quality
            val result = withContext(Dispatchers.IO) {
                runCatching { scraper.resolve(link.url, quality) }.fold(
                    onSuccess = { scraper.applyQualitySelection(it, quality) },
                    onFailure = { e ->
                        MediaExtractionResult(
                            sourceUrl = link.url,
                            platform = link.platform,
                            kind = link.kind,
                            items = emptyList(),
                            username = link.username,
                            errorMessage = e.message ?: tr("Ayrıştırma hatası")
                        )
                    }
                )
            }
            // Oturum zaten bağlıysa gizli tarayıcıyı otomatik açma (bazı cihazlarda WebView
            // sayfayı çizemez → siyah ekran). Bunun yerine sonucu/hata mesajını göster;
            // kullanıcı isterse "Gizli tarayıcıda aç" düğmesiyle elle açabilir.
            val sessionLinked = sessions.value[link.platform.id] == true
            val needsWebLogin = result.items.isEmpty() &&
                result.platform != SocialPlatform.GENERIC && !sessionLinked
            // Platform sağlığı: üst üste başarısız çözümlemeler geri bildirim için izlenir
            if (!link.platform.isGeneric) {
                healthStore.record(link.platform.id, result.items.isNotEmpty())
                _degradedPlatforms.value = healthStore.degradedPlatforms()
            }
            // Oturum bağlı görünüyor ama platform giriş istediyse oturum bayatlamış olabilir
            if (result.items.isNotEmpty()) clearSessionStale(link.platform.id)
            else if (result.requiresLogin || result.problemCode in setOf("LOGIN_REQUIRED", "PRIVATE_ACCOUNT", "BOT_CHECK")) {
                markSessionStale(link.platform.id)
            }
            val emptyMessage = when {
                result.items.isNotEmpty() -> null
                needsWebLogin -> null
                sessionLinked -> {
                    val platformName = link.platform.displayName
                    val generic = com.makay.save.util.Lang.t(
                        "Bağlantıdan medya alınamadı. $platformName bağlantısının herkese açık olduğundan emin olun ya da Teşhis raporunu paylaşın.",
                        "Could not get media from the link. Make sure the $platformName post is public or share the diagnostics report.",
                        getApplication()
                    )
                    val diag = Regex("""\[.*]""").find(result.errorMessage.orEmpty())?.value.orEmpty()
                    if (diag.isNotBlank()) generic + "\n" + diag else generic
                }
                else -> result.errorMessage ?: tr("Medya bulunamadı")
            }
            // Teşhis raporu için son çözümleme özeti
            runCatching {
                com.makay.save.util.SupportBundle.lastResolve = com.makay.save.util.SupportBundle.ResolveInfo(
                    platformId = link.platform.id,
                    kind = link.kind.name,
                    itemCount = result.items.size,
                    problemCode = result.problemCode,
                    errorMessage = result.errorMessage,
                    requiresLogin = result.requiresLogin,
                    sessionLinked = sessionLinked
                )
            }
            _resolve.update {
                it.copy(
                    analyzing = false,
                    result = result,
                    selectedIds = result.items.map { item -> item.id }.toSet(),
                    webviewUrl = if (needsWebLogin) link.url else null,
                    error = emptyMessage
                )
            }
            if (result.items.isNotEmpty()) {
                recordHistory(result)
                // Paylaşımdan açılışta otomatik indirme (ayar açıksa)
                val openFromShare = pendingShareAutoDownload
                pendingShareAutoDownload = false
                if (openFromShare && settingsStore.get().autoDownloadOnShare) {
                    downloadSelected(all = true)
                }
            } else {
                // Giriş gerekiyorsa (webviewUrl açılacak) paylaşımdan otomatik indirme bayrağını koru;
                // giriş/gizli tarayıcı sonrası medya toplandığında tetiklenir.
                if (!needsWebLogin) pendingShareAutoDownload = false
            }
        }
    }

    /** Paylaş menüsünden açıldıysa ve "otomatik indir" ayarı açıksa analiz sonrası indir. */
    fun markOpenedFromShare() {
        pendingShareAutoDownload = true
    }

    /**
     * Gizli WebView'da çalışan JS çıkarıcısının gönderdiği medya listesini uygular.
     * Hızlı yol sonucuyla birleştirir; çoğunlukla giriş gerektiren içeriklerde gerekir.
     */
    fun applyCollectedMedia(pageUrl: String, urls: List<String>, caption: String? = null, username: String? = null) {
        val link = LinkUtils.parseLink(pageUrl)
        // WebView oturumundaki çerezleri HTTP/indirme motoru için kavanoza kopyala
        if (!link.platform.isGeneric) {
            runCatching { com.makay.save.net.WebCookieBridge.syncForUrl(sessionStore, pageUrl, link.platform) }
        }
        val quality = settingsStore.get().quality
        val base = _resolve.value.result ?: MediaExtractionResult(
            sourceUrl = pageUrl,
            platform = link.platform,
            kind = link.kind,
            items = emptyList(),
            username = link.username,
            caption = null
        )
        val collected = ScraperRepository.CollectedMedia(urls, pageUrl)
        val merged = scraper.applyQualitySelection(scraper.mergeWithCollected(base, collected, quality), quality)
        val fixedItems = if (caption != null || username != null) {
            merged.items.map { it.copy(caption = it.caption ?: caption, username = it.username ?: username) }
        } else merged.items
        val final = merged.copy(
            sourceUrl = pageUrl,
            items = fixedItems,
            caption = merged.caption ?: caption,
            username = merged.username ?: username,
            requiresLogin = false,
            errorMessage = null,
            fetchedAt = System.currentTimeMillis()
        )
        _resolve.update {
            it.copy(
                analyzing = false,
                result = final,
                selectedIds = final.items.map { item -> item.id }.toSet(),
                webviewUrl = null,
                error = if (final.items.isEmpty()) {
                    // Toplanan tüm URL'ler logo/ikon asset'i olarak elendiyse sessiz boş sonuç gösterme
                    tr("Sayfadan medya toplanamadı. Giriş yaptıysanız sayfanın tamamen yüklenmesini bekleyip tekrar deneyin.")
                } else null
            )
        }
        if (!link.platform.isGeneric) {
            healthStore.record(link.platform.id, final.items.isNotEmpty())
            _degradedPlatforms.value = healthStore.degradedPlatforms()
        }
        if (final.items.isNotEmpty()) {
            clearSessionStale(link.platform.id)
            recordHistory(final)
            // Paylaş menüsünden gelindiyse ve ayar açıksa: giriş/gizli tarayıcı sonrası hemen indir
            val openFromShare = pendingShareAutoDownload
            pendingShareAutoDownload = false
            if (openFromShare && settingsStore.get().autoDownloadOnShare) {
                downloadSelected(all = true)
            }
        } else {
            pendingShareAutoDownload = false
        }
    }

    /** WebView medya bulamadıysa gösterilecek mesajı ayarlar. */
    fun markWebviewEmpty(pageUrl: String) {
        _resolve.update { state ->
            if (state.result?.items?.isNotEmpty() == true) state
            else state.copy(analyzing = false, error = com.makay.save.util.Lang.t("Bu sayfada medya bulunamadı. Giriş yaptıktan sonra tekrar deneyin.", "No media found on this page. Try again after signing in.", getApplication()))
        }
    }

    /** Kart üzerindeki kalite varyantı seçimi: medyanın ana URL'sini varyantla değiştirir. */
    fun selectVariantFor(itemId: String, variant: com.makay.save.data.model.MediaVariant) {
        _resolve.update { state ->
            val result = state.result ?: return@update state
            val updatedItems = result.items.map { item ->
                if (item.id == itemId && variant.url != item.url) {
                    item.copy(url = variant.url, type = variant.type, width = variant.width ?: item.width, height = variant.height ?: item.height)
                } else item
            }
            state.copy(result = result.copy(items = updatedItems))
        }
    }

    fun toggleSelect(itemId: String) {
        _resolve.update { state ->
            val next = state.selectedIds.toMutableSet()
            if (!next.add(itemId)) next.remove(itemId)
            state.copy(selectedIds = next)
        }
    }

    fun selectAll() {
        _resolve.update { state ->
            val visible = visibleItems(state)
            state.copy(selectedIds = state.selectedIds + visible.map { it.id })
        }
    }

    fun clearSelection() {
        _resolve.update { it.copy(selectedIds = emptySet()) }
    }

    /** Görünen (filtrelenmiş) öğeleri seçime ekler/ayarlar. */
    fun setSelectionForVisible(ids: Set<String>) {
        _resolve.update { it.copy(selectedIds = it.selectedIds + ids) }
    }

    fun visibleItems(state: ResolveUiState): List<MediaItem> {
        val items = state.result?.items ?: return emptyList()
        val filter = state.filterType ?: return items
        return items.filter { it.type == filter }
    }

    /** Seçilen (veya tüm) medyayı indirme kuyruğuna ekler. */
    fun downloadSelected(all: Boolean = false) {
        val state = _resolve.value
        val items = visibleItems(state).filter { all || it.id in state.selectedIds }
        if (items.isEmpty()) {
            _resolve.update { it.copy(infoMessage = tr("İndirilecek medya seçilmedi")) }
            return
        }
        val sourceUrl = state.result?.sourceUrl ?: state.inputUrl
        // Profil listelemesi (veya oynatma listesi): her öğe bir gönderi bağlantısıdır —
        // önce gönderiler çözülür, sonra medyaları kuyruğa eklenir.
        if (state.result?.kind == LinkKind.PROFILE) {
            downloadProfilePosts(items, sourceUrl)
            return
        }
        enqueueMediaItems(items, sourceUrl)
    }

    /** Medya öğelerini çift indirme denetiminden geçirip kuyruğa ekler. */
    private fun enqueueMediaItems(items: List<MediaItem>, sourceUrl: String) {
        val (freshItems, skipped) = com.makay.save.worker.DownloadDedupePolicy.partition(
            items.map { it.url },
            downloadsRepo.records.value
        )
        if (freshItems.isEmpty()) {
            _resolve.update { it.copy(infoMessage = com.makay.save.util.Lang.t("Bu medya zaten indirildi veya kuyrukta ($skipped dosya atlandı)", "This media is already downloaded or queued ($skipped skipped)")) }
            return
        }
        val freshSet = freshItems.toSet()
        val chosen = items.filter { it.url in freshSet }
        // Aynı gönderinin birden çok medyası (carousel) aynı açıklamayı paylaşır → dosya adı
        // çakışmasın diye sıra numarası verilir (_1, _2 ...).
        val records = chosen.mapIndexed { idx, item ->
            DownloadRecord.newFor(item, sourceUrl, orderIndex = if (chosen.size > 1) idx + 1 else 0)
        }
        engine.enqueue(records)
        val suffix = if (skipped > 0) com.makay.save.util.Lang.t(" ($skipped zaten indirildi, atlandı)", " ($skipped already downloaded, skipped)") else ""
        _resolve.update { it.copy(infoMessage = com.makay.save.util.Lang.t("İndirme başlatıldı: ${records.size} dosya$suffix", "Download started: ${records.size} file(s)$suffix")) }
    }

    /**
     * Profil / oynatma listesi gönderilerini çözer ve medyalarını kuyruğa ekler.
     * Toplu profil indirme bu yol üzerinden çalışır.
     */
    private fun downloadProfilePosts(posts: List<MediaItem>, sourceUrl: String) {
        val targets = posts.mapNotNull { it.permalink ?: it.url }.distinct()
        if (targets.isEmpty()) {
            _resolve.update { it.copy(infoMessage = tr("İndirilecek medya seçilmedi")) }
            return
        }
        _resolve.update {
            it.copy(infoMessage = com.makay.save.util.Lang.t(
                "Gönderiler çözülüyor (${targets.size})…", "Resolving posts (${targets.size})…", getApplication()
            ))
        }
        viewModelScope.launch {
            val quality = settingsStore.get().quality
            val resolvedItems = withContext(Dispatchers.IO) {
                val out = mutableListOf<MediaItem>()
                targets.forEach { postUrl ->
                    val result = runCatching { scraper.resolve(postUrl, quality) }.getOrNull() ?: return@forEach
                    if (result.items.isNotEmpty()) {
                        out.addAll(scraper.applyQualitySelection(result, quality).items)
                    }
                }
                out
            }
            if (resolvedItems.isEmpty()) {
                _resolve.update {
                    it.copy(infoMessage = com.makay.save.util.Lang.t(
                        "Seçilen gönderilerden medya çözülemedi", "No media could be resolved from the selected posts", getApplication()
                    ))
                }
                return@launch
            }
            enqueueMediaItems(resolvedItems, sourceUrl)
        }
    }

    fun consumeInfoMessage() {
        _resolve.update { it.copy(infoMessage = null) }
    }

    // ---------------------------------------------------------------------
    // Profil listeleme (WebView'dan toplanan gönderi bağlantıları)
    // ---------------------------------------------------------------------

    /**
     * WebView'da profil sayfasından toplanan gönderi bağlantılarını listeleme sonucuna çevirir.
     * Her gönderi bir MediaItem'dir; tek seçimle gönderi bağlantısı çözülebilir.
     */
    fun applyProfilePostLinks(
        profileUrl: String,
        platformId: String,
        username: String?,
        postUrls: List<String>,
        nextCursor: String? = null,
        hasMore: Boolean = false,
        replace: Boolean = true
    ) {
        val platform = SocialPlatform.fromId(platformId)
        val link = LinkUtils.parseLink(profileUrl)
        val quality = settingsStore.get().quality
        val newItems = postUrls.distinct().mapIndexed { idx, postUrl ->
            val postLink = LinkUtils.parseLink(postUrl)
            val shortcode = postLink.shortcode ?: postUrl.hashCode().toString()
            MediaItem(
                id = "${platform.id}_post_$shortcode",
                platform = platform,
                type = if (postLink.kind == LinkKind.REEL || postLink.kind == LinkKind.SHORT) MediaType.VIDEO else MediaType.PHOTO,
                url = postUrl,
                thumbnailUrl = null,
                caption = null,
                username = username ?: postLink.username,
                shortcode = shortcode,
                permalink = postUrl,
                variants = emptyList(),
                isCarouselChild = false
            )
        }
        _resolve.update { state ->
            val previous = if (replace) emptyList() else (state.result?.items ?: emptyList())
            val merged = (previous + newItems).distinctBy { it.id }
            val result = MediaExtractionResult(
                sourceUrl = profileUrl,
                platform = platform,
                kind = LinkKind.PROFILE,
                items = merged,
                username = username ?: link.username,
                nextCursor = nextCursor,
                hasMore = hasMore,
                fetchedAt = System.currentTimeMillis()
            )
            state.copy(
                inputUrl = profileUrl,
                result = result,
                analyzing = false,
                selectedIds = state.selectedIds + newItems.map { it.id }.filter { nid -> state.selectedIds.isEmpty() || replace }.toSet(),
                webviewUrl = null,
                error = null
            )
        }
    }

    // ---------------------------------------------------------------------
    // İndirme işlemleri
    // ---------------------------------------------------------------------

    fun cancelDownload(id: String) = engine.cancel(id)

    fun retryDownload(record: DownloadRecord) = engine.retry(record)

    fun removeDownload(id: String) = downloadsRepo.remove(id)

    fun clearCompleted() = downloadsRepo.clearCompleted()

    fun cancelAllDownloads() = engine.cancelAll()

    // ---------------------------------------------------------------------
    // Oturum / hesap işlemleri
    // ---------------------------------------------------------------------

    fun refreshSessions() {
        val map = mutableMapOf<String, Boolean>()
        val meta = mutableMapOf<String, String>()
        SocialPlatform.loginPlatforms.forEach { p ->
            // Bağlı sayılmak için ya OkHttp çerez kavanozu ya da WebView'de etkin oturum gerekir.
            val hasJar = sessionStore.hasSession(p.id)
            val hasWeb = com.makay.save.net.WebCookieBridge.hasWebSession(p)
            map[p.id] = hasJar || hasWeb
            val user = sessionStore.username(p.id)
            if (user.isNotBlank()) meta[p.id] = user
        }
        _sessions.value = map
        _sessionMeta.value = meta
    }

    /** WebView girişinden sonra çağrılır; çerezleri kalıcı hale getirir.
     *  [verified]: WebView içinden JS ile (kimlik doğrulamalı istek) oturum doğrulandı mı? */
    fun onWebLoginFinished(platformId: String, username: String? = null, verified: Boolean = false) {
        val platform = SocialPlatform.fromId(platformId)
        // 1) WebView çerezlerini OkHttp kavanozuna aktar (HTTP ayrıştırma + indirme motoru kullanabilsin)
        val imported = runCatching { com.makay.save.net.WebCookieBridge.syncWebViewToStore(sessionStore, platform) }.getOrDefault(0)
        // 2) Kavanoza çerez geldiyse diske yaz; gelmediyse boş kavanoz yazma (bağlı göstergesi yanlış olmasın)
        if (imported > 0) sessionStore.persist(platformId)
        // 3) WebView oturumu sürüyor mu? (gerçek kimlik doğrulama çerezi aranır; anonim csrftoken sayılmaz)
        val hasJar = sessionStore.hasSession(platformId)
        val hasWeb = com.makay.save.net.WebCookieBridge.hasWebSession(platform)
        val linked = hasJar || hasWeb || verified
        if (linked) clearSessionStale(platformId)
        if (!username.isNullOrBlank()) sessionStore.setUsername(platformId, username)
        refreshSessions()
        val msg = when {
            !linked -> com.makay.save.util.Lang.t("${platform.displayName} oturumu bulunamadı — girişi tamamladıktan sonra 'Hazırım'a dokunun", "${platform.displayName} session not found — complete the login, then tap 'I'm ready'")
            !hasJar && !hasWeb && verified ->
                com.makay.save.util.Lang.t("${platform.displayName} oturumu doğrulandı; çerezler aktarılamadı — sayfayı yenileyip 'Hazırım'a tekrar dokunun", "${platform.displayName} session verified; cookies could not be transferred — refresh the page and tap 'I'm ready' again")
            !sessionStore.isEncryptionAvailable ->
                com.makay.save.util.Lang.t("${platform.displayName} hesabı bağlandı (şifreli depo kullanılamıyor; oturum yalnızca bu oturumluk geçerli)", "${platform.displayName} account connected (encrypted storage unavailable; session lasts this run only)")
            else -> com.makay.save.util.Lang.t("${platform.displayName} hesabı bağlandı", "${platform.displayName} account connected")
        }
        _resolve.update { it.copy(infoMessage = msg) }
    }

    fun disconnectAccount(platformId: String) {
        clearSessionStale(platformId)
        sessionStore.clearPlatform(platformId)
        runCatching { com.makay.save.net.WebCookieBridge.clearWebViewSession(SocialPlatform.fromId(platformId)) }
        refreshSessions()
    }

    /** Yalnızca süresi dolmuş (stale) oturumları siler; bağlı diğer hesaplar korunur. */
    fun clearStaleSessions() {
        val stale = _staleSessions.value
        if (stale.isEmpty()) return
        stale.forEach { id ->
            sessionStore.clearPlatform(id)
            runCatching { com.makay.save.net.WebCookieBridge.clearWebViewSession(SocialPlatform.fromId(id)) }
        }
        _staleSessions.value = emptySet()
        refreshSessions()
    }

    fun clearAllSessions() {
        _staleSessions.value = emptySet()
        sessionStore.clearAll()
        SocialPlatform.loginPlatforms.forEach { p ->
            runCatching { com.makay.save.net.WebCookieBridge.clearWebViewSession(p) }
        }
        refreshSessions()
    }

    fun clearHistory() = historyRepo.clear()

    fun removeHistory(id: String) = historyRepo.remove(id)

    private fun recordHistory(result: MediaExtractionResult) {
        historyRepo.add(
            ResolvedLinkRecord(
                id = result.sourceUrl.hashCode().toString() + "_" + result.fetchedAt,
                url = result.sourceUrl,
                platformId = result.platform.id,
                kind = result.kind.name,
                title = result.caption ?: result.items.firstOrNull()?.caption,
                thumbnailUrl = result.items.firstOrNull()?.thumbnailUrl ?: result.items.firstOrNull()?.url,
                mediaCount = result.items.size,
                timestamp = result.fetchedAt
            )
        )
    }

    fun formatTime(millis: Long): String = FormatUtils.relativeTime(millis)

    class Factory(private val application: Application) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(SaveViewModel::class.java)) return SaveViewModel(application) as T
            throw IllegalArgumentException("Unknown ViewModel: ${modelClass.name}")
        }
    }
}
