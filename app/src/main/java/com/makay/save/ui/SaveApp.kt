package com.makay.save.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.makay.save.worker.DownloadForegroundService
import kotlinx.coroutines.launch

/** Uygulamanın kök Compose iskeleti: alt sekme çubuğu + gezinme + bildirim ana makinesi. */
@Composable
fun SaveApp(
    vm: SaveViewModel,
    initialLink: String? = null,
    initialLinkFromShare: Boolean = false,
    onInitialLinkConsumed: () -> Unit = {}
) {
    val nav = remember { AppNavigator(AppScreen.Home) }
    // Sekmeler arası geri geçmişi (menü geçmişi)
    val tabHistory = remember { androidx.compose.runtime.mutableStateListOf<AppScreen>() }
    val current = nav.current
    @Suppress("UNUSED_VARIABLE")
    val depth = nav.depth
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val resolveState by vm.resolve.collectAsStateWithLifecycle()
    var lastLink by remember { mutableStateOf<String?>(null) }
    // Android TV / Leanback tespiti: uygulama genelinde D-pad odak modunu etkinleştirir
    val isTv = remember { TvSystem.detect(context).also { TvSystem.isTv = it } }
    // Uygulama kilidi: PIN/biyometrik etkinse soğuk açılışta kilit ekranı gösterilir
    val appLock = remember { com.makay.save.security.AppLockManager(context) }
    var isLocked by remember { mutableStateOf(appLock.shouldLock()) }
    // Uygulama arka plana alınıp geri gelince (60 sn sonra) yeniden kilitlenir
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME && appLock.isAnyLockEnabled() && !isLocked) {
                if (appLock.shouldLock()) isLocked = true
            }
            // Not: shouldLock() son açılış/kilit açma zamanına göre karar verir; ON_STOP'ta
            // zaman damgasını yenilemiyoruz ki 60 sn sonra ON_RESUME'da kilit devreye girsin.
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalIsTvMode provides isTv) {

    // Dışarıdan gelen paylaşım / bağlantı
    LaunchedEffect(initialLink) {
        if (!initialLink.isNullOrBlank() && initialLink != lastLink) {
            lastLink = initialLink
            // Paylaş menüsünden (ACTION_SEND) geldiyse: analiz sonrası otomatik indirme bayrağı
            if (initialLinkFromShare) vm.markOpenedFromShare()
            vm.pasteFromClipboard(initialLink)
            nav.resetTo(AppScreen.Home)
            nav.navigate(AppScreen.LinkResult(initialLink))
            vm.analyze(initialLink)
            onInitialLinkConsumed()
        }
    }

    // Bildirim izni (Android 13+) — indirmeler başladığında bir kez istenir
    LaunchedEffect(Unit) {
        ensureNotificationPermission(context)
    }

    // Aktif indirme varsa ön plan servisini başlat; yoksa durdur
    val active by vm.active.collectAsStateWithLifecycle()

    // İndirme tamamlanınca / başarısız olunca anlık bildirim (hangi sekmede olursa olsun)
    val completedNotice by vm.completedNotice.collectAsStateWithLifecycle()
    LaunchedEffect(completedNotice) {
        val notice = completedNotice ?: return@LaunchedEffect
        // Sadece görünen ekranın anlık mesajını temizle (resolve.infoMessage), motor bildirimi kaldır
        vm.consumeInfoMessage()
        AppNotice.show(com.makay.save.util.Lang.t("Kaydedildi: ${notice.second}", "Saved: ${notice.second}"))
        vm.engine.clearCompletedNotice()
    }
    val failedNotice by vm.failedNotice.collectAsStateWithLifecycle()
    LaunchedEffect(failedNotice) {
        val notice = failedNotice ?: return@LaunchedEffect
        vm.consumeInfoMessage()
        AppNotice.show(com.makay.save.util.Lang.t("İndirme başarısız: ${notice.second}", "Download failed: ${notice.second}"))
        vm.engine.clearFailedNotice()
    }
    LaunchedEffect(active.isNotEmpty()) {
        runCatching {
            if (active.isNotEmpty()) {
                DownloadForegroundService.start(context)
            } else {
                DownloadForegroundService.stop(context)
            }
        }
    }

    // Tab değişimi: kök sekmelerde geri tuşu çıkış değil, önceki sekmeye/ekrana döner
    fun isTab(screen: AppScreen): Boolean =
        screen is AppScreen.Home || screen is AppScreen.Accounts || screen is AppScreen.Downloads ||
            screen is AppScreen.Settings || screen is AppScreen.Gallery

    fun goBack() {
        if (nav.canPop) {
            nav.pop()
            return
        }
        val prev = if (tabHistory.isNotEmpty()) tabHistory.removeAt(tabHistory.lastIndex) else AppScreen.Home
        nav.resetToTab(prev)
    }

    val onRootTab = isTab(current)
    BackHandler(enabled = nav.canPop || current !is AppScreen.Home) {
        goBack()
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (onRootTab) {
                BottomTabs(
                    current = current,
                    downloadBadge = active.size,
                    onSelect = { tab ->
                        if (current != tab) {
                            if (isTab(current) && tabHistory.lastOrNull() != current) tabHistory.add(current)
                            nav.resetTo(tab)
                        }
                    }
                )
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            // Kilit etkinse içeriği göstermeden önce PIN/biyometrik ekranı
            if (isLocked) {
                AppLockScreen(onSuccess = {
                    isLocked = false
                    appLock.markUnlocked()
                })
                return@Box
            }
            when (current) {
                is AppScreen.Home -> HomeScreen(
                    vm = vm,
                    onAnalyze = { url ->
                        nav.navigate(AppScreen.LinkResult(url))
                        vm.analyze(url)
                    },
                    onOpenAccounts = { nav.navigate(AppScreen.Accounts) },
                    onOpenHistory = { nav.navigate(AppScreen.History) },
                    onQuickPlatform = { platform ->
                        nav.navigate(AppScreen.WebLogin(platform.id))
                    },
                    onOpenWebBrowse = { url ->
                        nav.navigate(AppScreen.WebBrowse(url, com.makay.save.util.LinkUtils.parseLink(url).platform.id))
                    }
                )

                is AppScreen.LinkResult -> {
                    // Hızlı yol medya bulamadıysa (Instagram'da giriş duvarı / logo-only kabuk):
                    // oturum varsa doğrudan gizli tarayıcıda gerçek medyayı topla, oturum yoksa önce giriş ekranı aç.
                    LaunchedEffect(resolveState.webviewUrl, current) {
                        val target = resolveState.webviewUrl ?: return@LaunchedEffect
                        if (current !is AppScreen.LinkResult) return@LaunchedEffect
                        val link = com.makay.save.util.LinkUtils.parseLink(target)
                        val platform = resolveState.result?.platform?.takeIf { !it.isGeneric } ?: link.platform
                        vm.consumeWebviewUrl()
                        if (platform.isGeneric) return@LaunchedEffect
                        val linked = vm.sessions.value[platform.id] == true
                        if (linked) {
                            nav.navigate(AppScreen.WebBrowse(target, platform.id))
                        } else {
                            nav.navigate(AppScreen.WebLogin(platform.id, nextUrl = target))
                        }
                    }
                    LinkResultScreen(
                        vm = vm,
                        onBack = { nav.pop() },
                        onOpenWebBrowse = { url ->
                            val platformId = resolveState.result?.platform?.id
                                ?: com.makay.save.util.LinkUtils.parseLink(url).platform.id
                            nav.navigate(AppScreen.WebBrowse(url, platformId))
                        },
                        onOpenAccounts = { nav.navigate(AppScreen.Accounts) },
                        onOpenViewer = { itemId -> nav.navigate(AppScreen.MediaViewer(itemId)) },
                        onScanProfile = { url, platformId -> nav.navigate(AppScreen.ProfileScan(url, platformId)) }
                    )
                }

                is AppScreen.ProfileScan -> ProfileScanScreen(
                    url = current.url,
                    platformId = current.platformId,
                    onBack = { nav.pop() },
                    onDone = { profileUrl, username, postUrls ->
                        vm.applyProfilePostLinks(profileUrl, current.platformId, username, postUrls)
                        nav.pop()
                    }
                )

                is AppScreen.Lock -> AppLockScreen(onSuccess = { nav.resetTo(AppScreen.Home) })


                is AppScreen.Legal -> LegalScreen(onBack = { nav.pop() })

                is AppScreen.MediaViewer -> {
                    val item = resolveState.result?.items?.firstOrNull { it.id == current.itemId }
                    if (item != null) {
                        MediaViewerScreen(
                            vm = vm,
                            item = item,
                            sourceUrl = resolveState.result?.sourceUrl ?: resolveState.inputUrl,
                            onBack = { nav.pop() }
                        )
                    } else {
                        LaunchedEffect(current) { nav.pop() }
                    }
                }

                is AppScreen.Accounts -> AccountsScreen(
                    vm = vm,
                    onConnect = { platformId -> nav.navigate(AppScreen.WebLogin(platformId)) },
                    onOpenWebBrowse = { url ->
                        nav.navigate(AppScreen.WebBrowse(url, com.makay.save.util.LinkUtils.parseLink(url).platform.id))
                    },
                    onGoHome = { tabHistory.clear(); nav.resetTo(AppScreen.Home) },
                    onBack = { goBack() }
                )

                is AppScreen.Downloads -> DownloadsScreen(vm = vm, onBack = { goBack() })

                is AppScreen.Gallery -> GalleryScreen(vm = vm, onBack = { goBack() })

                is AppScreen.Settings -> SettingsScreen(
                    vm = vm,
                    onOpenLegal = { nav.navigate(AppScreen.Legal) },
                    onBack = { goBack() }
                )

                is AppScreen.History -> HistoryScreen(
                    vm = vm,
                    onBack = { nav.pop() },
                    onOpenLink = { url ->
                        vm.pasteFromClipboard(url)
                        nav.navigate(AppScreen.LinkResult(url))
                        vm.analyze(url)
                    }
                )

                is AppScreen.WebLogin -> WebLoginScreen(
                    platformId = current.platformId,
                    onBack = { nav.pop() },
                    onLoggedIn = { platformId, username, verified ->
                        vm.onWebLoginFinished(platformId, username, verified)
                        val nextUrl = current.nextUrl
                        nav.pop()
                        val platform = com.makay.save.data.model.SocialPlatform.fromId(platformId)
                        val linked = vm.sessions.value[platformId] == true
                        if (linked) {
                            AppNotice.show(com.makay.save.util.Lang.t("${platform.displayName} hesabı bağlandı", "${platform.displayName} account connected"))
                        } else {
                            AppNotice.show(com.makay.save.util.Lang.t("${platform.displayName} oturumu bulunamadı — girişin tamamlandığından emin olun", "${platform.displayName} session not found — make sure the login is completed"))
                        }
                        // giriş bir bağlantıyı çözmek için açıldıysa: oturumla tekrar çöz (gerekirse WebBrowse)
                        if (!nextUrl.isNullOrBlank()) {
                            vm.analyze(nextUrl)
                        }
                    },
                    onGuestBrowse = { url ->
                        // Gizli tarayıcı: asıl bağlantıyı aç (ana sayfayı değil)
                        val target = current.nextUrl ?: url
                        nav.replace(AppScreen.WebBrowse(target, current.platformId))
                    }
                )

                is AppScreen.WebBrowse -> WebBrowseScreen(
                    url = current.url,
                    onBack = { nav.pop() },
                    onMediaFound = { pageUrl, urls, caption, username ->
                        vm.applyCollectedMedia(pageUrl, urls, caption, username)
                        nav.pop()
                    },
                    onPostsFound = { profileUrl, username, postUrls, hasMore ->
                        runCatching {
                            com.makay.save.net.WebCookieBridge.syncForUrl(
                                vm.sessionStore, profileUrl,
                                com.makay.save.util.LinkUtils.parseLink(profileUrl).platform
                            )
                        }
                        vm.applyProfilePostLinks(profileUrl, current.platformId, username, postUrls, hasMore = hasMore)
                        nav.pop()
                    },
                    onEmpty = { pageUrl ->
                        vm.markWebviewEmpty(pageUrl)
                        AppNotice.show(tr("Bu sayfada medya bulunamadı. Giriş yaptıysanız sayfayı yenileyip tekrar deneyin."))
                    }
                )
            }

            Box(Modifier.align(Alignment.BottomCenter)) {
                AppNotice.Host()
            }
        }
    }
    }
}

@Composable
private fun BottomTabs(current: AppScreen, downloadBadge: Int, onSelect: (AppScreen) -> Unit) {
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        windowInsets = WindowInsets(0, 0, 0, 0)
    ) {
        TabItem(tr("Ana Sayfa"), AppIcons.Home, current is AppScreen.Home) { onSelect(AppScreen.Home) }
        TabItem(tr("Hesaplar"), AppIcons.Lock, current is AppScreen.Accounts) { onSelect(AppScreen.Accounts) }
        TabItem(tr("Galeri"), AppIcons.Download, current is AppScreen.Gallery) { onSelect(AppScreen.Gallery) }
        TabItem(
            tr("İndirilenler"),
            AppIcons.Download,
            current is AppScreen.Downloads,
            badge = downloadBadge
        ) { onSelect(AppScreen.Downloads) }
        TabItem(tr("Ayarlar"), AppIcons.Settings, current is AppScreen.Settings) { onSelect(AppScreen.Settings) }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.TabItem(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    badge: Int = 0,
    onClick: () -> Unit
) {
    NavigationBarItem(
        selected = selected,
        onClick = onClick,
        icon = {
            Box {
                Icon(icon, contentDescription = label, modifier = Modifier.size(24.dp))
                if (badge > 0) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(start = 10.dp)
                            .size(16.dp)
                            .padding(1.dp)
                            .then(
                                Modifier
                                    .padding(0.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = androidx.compose.foundation.shape.CircleShape,
                            color = MaterialTheme.colorScheme.error
                        ) {
                            Text(
                                badge.coerceAtMost(99).toString(),
                                color = MaterialTheme.colorScheme.onError,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
            }
        },
        label = { Text(label, maxLines = 1, fontSize = 11.sp) },
        colors = NavigationBarItemDefaults.colors(
            selectedIconColor = MaterialTheme.colorScheme.primary,
            selectedTextColor = MaterialTheme.colorScheme.primary,
            indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
        )
    )
}

/** Android 13+ için bildirim izni ister (reddedilirse sorun yok, bildirim sessiz kalır). */
private fun ensureNotificationPermission(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    if (granted) return
    runCatching {
        val activity = context as? com.makay.save.MainActivity ?: return
        activity.requestNotificationPermissionIfNeeded()
    }
}

