package com.makay.save.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.makay.save.BuildConfig
import com.makay.save.data.model.SaveSettings
import com.makay.save.update.AppUpdateViewModel
import com.makay.save.update.findActivity
import com.makay.save.util.Sanitize
import kotlinx.coroutines.launch

/**
 * Arama yapılabilir, ikonlu ve gruplu Ayarlar ekranı.
 * Üstteki arama alanı tüm ayarları canlı süzer; hızlı erişim kartları ilgili bölüme kaydırır.
 */

/** Tek bir ayar satırı/bloğu: arama, gruplama ve sıralama için tek kaynak. */
private class SettingEntry(
    val section: String,
    val title: String,
    val subtitle: String? = null,
    val keywords: String = "",
    val icon: ImageVector? = null,
    val iconTint: Color = Color.Unspecified,
    val trailing: (@Composable () -> Unit)? = null,
    val block: (@Composable () -> Unit)? = null,
    val onClick: (() -> Unit)? = null
)

@Composable
fun SettingsScreen(vm: SaveViewModel, onOpenLegal: (() -> Unit)? = null, onBack: (() -> Unit)? = null) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var confirmClearSessions by remember { mutableStateOf(false) }
    var confirmClearHistory by remember { mutableStateOf(false) }
    var folderDialog by remember { mutableStateOf(false) }
    var showDiagDialog by remember { mutableStateOf(false) }
    val lockMgr = remember { com.makay.save.security.AppLockManager(context) }
    var pinEnabled by remember { mutableStateOf(lockMgr.isPinEnabled()) }
    var pinDialog by remember { mutableStateOf(false) }
    var bioEnabled by remember { mutableStateOf(lockMgr.isBiometricEnabled()) }

    // Güncelleme yöneticisi (MakayCleaner ile aynı GitHub Releases akışı)
    val activity = remember(context) { context.findActivity() as? FragmentActivity }
    val updateVm: AppUpdateViewModel? = if (activity != null) {
        viewModel(
            viewModelStoreOwner = activity,
            factory = AppUpdateViewModel.Factory(activity.application)
        )
    } else null
    val updateState = updateVm?.state?.collectAsStateWithLifecycle()?.value

    val colors = MaterialTheme.colorScheme
    val secAppearance = loc("Görünüm", "Appearance")
    val secDownload = tr("İndirme")
    val secApp = tr("Uygulama")
    val secPrivacy = tr("Gizlilik ve güvenlik")
    val secUpdate = loc("Güncelleme", "Update")
    val secAbout = loc("Hakkında", "About")

    val sectionNames = listOf(secAppearance, secDownload, secApp, secPrivacy, secUpdate, secAbout)

    val entries = buildList {
        // ---------------- Görünüm ----------------
        add(SettingEntry(
            section = secAppearance,
            title = loc("Tema Modu", "Theme Mode"),
            subtitle = loc("Sistem, açık veya koyu görünüm", "System, light or dark appearance"),
            keywords = "tema theme görünüm dark light koyu açık sistem",
            icon = AppIcons.Settings,
            iconTint = colors.primary,
            block = {
                val labels = listOf(
                    SaveSettings.THEME_SYSTEM to loc("Sistem", "System"),
                    SaveSettings.THEME_LIGHT to loc("Açık", "Light"),
                    SaveSettings.THEME_DARK to loc("Koyu", "Dark")
                )
                SegmentedChoice(
                    options = labels.map { it.second },
                    selectedIndex = labels.indexOfFirst { it.first == settings.themeMode }.coerceAtLeast(0),
                    onSelect = { i -> vm.updateSettings { it.copy(themeMode = labels[i].first) } }
                )
            }
        ))
        add(SettingEntry(
            section = secAppearance,
            title = tr("Dil"),
            subtitle = loc("Arayüz dili; değişiklik hemen uygulanır", "Interface language; applied immediately"),
            keywords = "dil language türkçe english türkçe ingilizce",
            icon = AppIcons.Public,
            iconTint = colors.tertiary,
            block = {
                val effective = com.makay.save.util.Lang.current()
                    ?: if (com.makay.save.util.Lang.isEnglish(context)) com.makay.save.util.Lang.Lang.EN else com.makay.save.util.Lang.Lang.TR
                val options = com.makay.save.util.Lang.Lang.entries
                SegmentedChoice(
                    options = options.map { it.display },
                    selectedIndex = options.indexOf(effective).coerceAtLeast(0),
                    onSelect = { i ->
                        com.makay.save.util.Lang.set(context, options[i])
                        restartForLanguage(context)
                    }
                )
            }
        ))

        // ---------------- İndirme ----------------
        add(SettingEntry(
            section = secDownload,
            title = tr("Kayıt klasörü"),
            subtitle = "Pictures/${settings.subFolder} · Movies/${settings.subFolder} · Music/${settings.subFolder}",
            keywords = "kayıt klasörü klasor folder pictures movies music klasör",
            icon = AppIcons.FolderOpen,
            iconTint = colors.primary,
            onClick = { folderDialog = true },
            trailing = { TrailingLink(tr("Değiştir")) }
        ))
        add(SettingEntry(
            section = secDownload,
            title = loc("Kalite tercihi", "Quality preference"),
            subtitle = loc("İndirilecek medyanın varsayılan kalitesi", "Default quality of downloaded media"),
            keywords = "kalite quality best orta düşük en yüksek",
            icon = AppIcons.CheckCircle,
            iconTint = colors.secondary,
            block = {
                val options = listOf(
                    SaveSettings.QUALITY_BEST to tr("En yüksek"),
                    SaveSettings.QUALITY_MEDIUM to tr("Orta"),
                    SaveSettings.QUALITY_LOW to tr("Düşük")
                )
                SegmentedChoice(
                    options = options.map { it.second },
                    selectedIndex = options.indexOfFirst { it.first == settings.quality }.coerceAtLeast(0),
                    onSelect = { i -> vm.updateSettings { it.copy(quality = options[i].first) } }
                )
            }
        ))
        add(SettingEntry(
            section = secDownload,
            title = tr("Yalnızca Wi-Fi"),
            subtitle = tr("Mobil veride indirme başlatılmaz"),
            keywords = "wifi wi-fi mobil veri internet",
            icon = AppIcons.Public,
            iconTint = colors.secondary,
            trailing = {
                Switch(checked = settings.wifiOnly, onCheckedChange = { v -> vm.updateSettings { it.copy(wifiOnly = v) } })
            }
        ))
        add(SettingEntry(
            section = secDownload,
            title = tr("Eşzamanlı indirme"),
            subtitle = loc("Aynı anda indirilecek dosya sayısı", "Number of files downloaded at once"),
            keywords = "eşzamanlı paralel concurrent indirme sayısı",
            icon = AppIcons.Download,
            iconTint = colors.primary,
            block = {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Slider(
                            value = settings.concurrentDownloads.toFloat(),
                            onValueChange = { v -> vm.updateSettings { it.copy(concurrentDownloads = v.toInt().coerceIn(1, 6)) } },
                            valueRange = 1f..6f,
                            steps = 4,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(10.dp))
                        Surface(shape = RoundedCornerShape(50), color = colors.primary.copy(alpha = 0.14f)) {
                            Text(
                                loc("${settings.concurrentDownloads} dosya", "${settings.concurrentDownloads} files"),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                color = colors.primary,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        ))
        add(SettingEntry(
            section = secDownload,
            title = tr("Orijinal dosya adını kullan"),
            subtitle = tr("Kapalıyken anlamlı ve benzersiz ad üretilir"),
            keywords = "dosya adı orijinal isim file name",
            icon = AppIcons.CheckCircle,
            iconTint = colors.tertiary,
            trailing = {
                Switch(checked = settings.saveOriginalName, onCheckedChange = { v -> vm.updateSettings { it.copy(saveOriginalName = v) } })
            }
        ))
        add(SettingEntry(
            section = secDownload,
            title = loc("Medya bilgilerini kaydet", "Save media info"),
            subtitle = tr("Açıklama ve bağlantı özeti saklanır"),
            keywords = "medya bilgileri metadata açıklama caption",
            icon = AppIcons.History,
            iconTint = colors.tertiary,
            trailing = {
                Switch(checked = settings.saveMetadata, onCheckedChange = { v -> vm.updateSettings { it.copy(saveMetadata = v) } })
            }
        ))

        // ---------------- Uygulama ----------------
        add(SettingEntry(
            section = secApp,
            title = tr("Panoyu otomatik algıla"),
            subtitle = tr("Bağlantıyı yapıştırmayı öner"),
            keywords = "pano clipboard kopyala yapıştır",
            icon = AppIcons.ContentPaste,
            iconTint = colors.primary,
            trailing = {
                Switch(checked = settings.autoDetectClipboard, onCheckedChange = { v -> vm.updateSettings { it.copy(autoDetectClipboard = v) } })
            }
        ))
        add(SettingEntry(
            section = secApp,
            title = loc("Paylaşımdan otomatik indir", "Auto-download from share"),
            subtitle = loc("Paylaş menüsünden açıldığında tüm medyayı hemen indir", "Download all media right away when opened from Share"),
            keywords = "paylaşım share otomatik indir",
            icon = AppIcons.Download,
            iconTint = colors.secondary,
            trailing = {
                Switch(
                    checked = settings.autoDownloadOnShare,
                    onCheckedChange = { v -> vm.updateSettings { it.copy(autoDownloadOnShare = v) } }
                )
            }
        ))
        if (notificationsMissing(context)) {
            add(SettingEntry(
                section = secApp,
                title = loc("Bildirimler kapalı", "Notifications are off"),
                subtitle = loc("İndirme tamamlandığında bildirim almak için izin verin.", "Allow notifications to get download-complete alerts."),
                keywords = "bildirim notification izin permission",
                icon = AppIcons.Warning,
                iconTint = colors.tertiary,
                onClick = { openNotificationSettings(context) },
                trailing = { TrailingLink(loc("İzin ver", "Allow")) }
            ))
        }

        // ---------------- Gizlilik ve güvenlik ----------------
        add(SettingEntry(
            section = secPrivacy,
            title = loc("Uygulama kilidi (PIN)", "App lock (PIN)"),
            subtitle = if (pinEnabled) tr("Etkin — uygulama açılışında PIN/biyometrik istenir") else tr("Kapalı"),
            keywords = "kilit pin şifre uygulama kilidi lock",
            icon = AppIcons.Lock,
            iconTint = colors.secondary,
            trailing = {
                Switch(checked = pinEnabled, onCheckedChange = { v ->
                    if (v) pinDialog = true else {
                        lockMgr.removePin()
                        pinEnabled = false
                        AppNotice.show(tr("Uygulama kilidi kaldırıldı"))
                    }
                })
            }
        ))
        if (pinEnabled) {
            add(SettingEntry(
                section = secPrivacy,
                title = loc("Biyometrik doğrulama", "Biometric verification"),
                subtitle = loc("PIN yerine parmak izi / yüz tanıma", "Fingerprint / face instead of PIN"),
                keywords = "biyometrik parmak izi yüz tanıma biometric",
                icon = AppIcons.CheckCircle,
                iconTint = colors.secondary,
                trailing = {
                    Switch(checked = bioEnabled, onCheckedChange = { v ->
                        lockMgr.setBiometricEnabled(v)
                        bioEnabled = v
                    })
                }
            ))
        }
        add(SettingEntry(
            section = secPrivacy,
            title = tr("Oturum şifreleme"),
            subtitle = when {
                !vm.sessionStore.isEncryptionAvailable ->
                    tr("Şifreli depo kullanılamıyor — oturum çerezleri diske yazılmaz, yalnızca bu oturumluk geçerli")
                vm.sessionStore.hasSession("instagram") || vm.sessionStore.hasSession("tiktok") ||
                    vm.sessionStore.hasSession("twitter") || vm.sessionStore.hasSession("facebook") ->
                    tr("Android Keystore ile şifreli saklama")
                else -> tr("Oturum bağlandığında etkinleşir")
            },
            keywords = "oturum şifreleme encryption keystore güvenlik",
            icon = AppIcons.Lock,
            iconTint = colors.primary,
            trailing = {
                val encOk = vm.sessionStore.isEncryptionAvailable
                StatusPill(
                    text = if (encOk) loc("Etkin", "Enabled") else loc("Kullanılamıyor", "Unavailable"),
                    color = if (encOk) colors.secondary else colors.error
                )
            }
        ))
        add(SettingEntry(
            section = secPrivacy,
            title = tr("Tüm oturumları sil"),
            subtitle = tr("Bağlı hesapların çerezleri kaldırılır"),
            keywords = "oturum sil hesap çerez logout",
            icon = AppIcons.Delete,
            iconTint = colors.error,
            trailing = {
                TextButton(onClick = { confirmClearSessions = true }) { Text(loc("Sil", "Delete"), color = colors.error) }
            }
        ))
        add(SettingEntry(
            section = secPrivacy,
            title = tr("Geçmişi temizle"),
            subtitle = tr("çözülen bağlantı kayıtları silinir"),
            keywords = "geçmiş history temizle sil",
            icon = AppIcons.History,
            iconTint = colors.error,
            trailing = {
                TextButton(onClick = { confirmClearHistory = true }) { Text(loc("Sil", "Delete"), color = colors.error) }
            }
        ))

        // ---------------- Güncelleme ----------------
        add(SettingEntry(
            section = secUpdate,
            title = tr("Güncelleme kontrol et"),
            subtitle = loc("Yeni sürümü GitHub Releases'ten denetle", "Check GitHub Releases for a new version"),
            keywords = "güncelleme update sürüm version yenile",
            icon = AppIcons.Refresh,
            iconTint = colors.primary,
            block = {
                val checking = updateState?.checking == true
                val downloading = updateState?.downloading == true
                Column {
                    PrimaryButton(
                        text = when {
                            checking -> tr("Kontrol ediliyor…")
                            downloading -> tr("İndiriliyor…")
                            else -> tr("Güncelleme kontrol et")
                        },
                        icon = AppIcons.Refresh,
                        loading = checking || downloading,
                        enabled = updateVm != null,
                        onClick = { updateVm?.checkManual() },
                        modifier = Modifier.fillMaxWidth()
                    )
                    val msg = updateState?.statusMessage ?: updateState?.error
                    if (!msg.isNullOrBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (updateState?.error != null) colors.error else colors.onSurfaceVariant
                        )
                    }
                }
            }
        ))

        // ---------------- Hakkında ----------------
        add(SettingEntry(
            section = secAbout,
            title = loc("Uygulama bilgisi", "App info"),
            subtitle = loc("Sürüm: ${BuildConfig.VERSION_NAME}", "Version: ${BuildConfig.VERSION_NAME}"),
            keywords = "hakkında about sürüm version geliştirici makaysave",
            icon = AppIcons.Public,
            iconTint = colors.primary,
            block = { AboutBlock() }
        ))
        add(SettingEntry(
            section = secAbout,
            title = loc("Kullanım koşulları ve gizlilik", "Terms of use & privacy"),
            subtitle = loc("Platform bağımsızlığı, lisanslar, gizlilik", "Platform independence, licenses, privacy"),
            keywords = "koşullar gizlilik lisans legal terms privacy",
            icon = AppIcons.Public,
            iconTint = colors.secondary,
            onClick = { onOpenLegal?.invoke() },
            trailing = { TrailingLink("→") }
        ))
        add(SettingEntry(
            section = secAbout,
            title = loc("Teşhis ve hata raporu", "Diagnostics & error report"),
            subtitle = loc("Oturum, son çözümleme ve günlükleri görüntüle / paylaş (çerezler ve kişisel veriler hariç)", "View / share sessions, last resolve and logs (cookies and personal data excluded)"),
            keywords = "teşhis tanılama hata rapor log diagnostics",
            icon = AppIcons.Warning,
            iconTint = colors.tertiary,
            onClick = { showDiagDialog = true },
            trailing = { TrailingLink("→") }
        ))
    }

    val trimmed = query.trim()
    val searching = trimmed.isNotEmpty()
    val needle = trimmed.lowercase()
    val matched = if (!searching) entries else entries.filter {
        it.title.lowercase().contains(needle) ||
            (it.subtitle ?: "").lowercase().contains(needle) ||
            it.section.lowercase().contains(needle) ||
            it.keywords.lowercase().contains(needle)
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            TopBarTitle(title = loc("Ayarlar", "Settings"), onBack = onBack)
        }

        // Arama alanı
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(tr("Ayar ara (ör. klasör, tema, PIN)"), maxLines = 1) },
                leadingIcon = { Icon(AppIcons.Search, contentDescription = tr("Ara"), tint = colors.onSurfaceVariant) },
                trailingIcon = {
                    if (searching) {
                        IconButton(onClick = { query = "" }) {
                            Icon(AppIcons.Close, contentDescription = tr("Temizle"), tint = colors.onSurfaceVariant)
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp)
            )
        }

        if (!searching) {
            // Hızlı erişim kartları: ilgili bölüme kaydırır
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        QuickAccessCard(
                            title = secAppearance,
                            icon = AppIcons.Settings,
                            tint = colors.primary,
                            modifier = Modifier.weight(1f),
                            onClick = { scope.launch { listState.animateScrollToItem(3) } }
                        )
                        QuickAccessCard(
                            title = secDownload,
                            icon = AppIcons.Download,
                            tint = colors.tertiary,
                            modifier = Modifier.weight(1f),
                            onClick = { scope.launch { listState.animateScrollToItem(5) } }
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        QuickAccessCard(
                            title = loc("Gizlilik", "Privacy"),
                            icon = AppIcons.Lock,
                            tint = colors.secondary,
                            modifier = Modifier.weight(1f),
                            onClick = { scope.launch { listState.animateScrollToItem(9) } }
                        )
                        QuickAccessCard(
                            title = secApp,
                            icon = AppIcons.CheckCircle,
                            tint = colors.primary,
                            modifier = Modifier.weight(1f),
                            onClick = { scope.launch { listState.animateScrollToItem(7) } }
                        )
                    }
                }
            }
        }

        if (searching) {
            item {
                Text(
                    loc("Arama sonuçları (${matched.size})", "Search results (${matched.size})"),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            if (matched.isEmpty()) {
                item {
                    EmptyState(
                        icon = AppIcons.Search,
                        title = tr("Eşleşen ayar yok"),
                        subtitle = tr("Farklı bir kelime deneyin (ör. tema, klasör, PIN).")
                    )
                }
            } else {
                sectionNames.forEach { section ->
                    val sectionItems = matched.filter { it.section == section }
                    if (sectionItems.isNotEmpty()) {
                        item { SectionHeaderRow(title = section, icon = sectionIcon(section, secAppearance, secDownload, secApp, secPrivacy, secUpdate, secAbout), tint = sectionTint(section, secAppearance, secDownload, secApp, secPrivacy, secUpdate, secAbout, colors)) }
                        item { SettingCard(sectionItems) }
                    }
                }
            }
        } else {
            sectionNames.forEachIndexed { index, section ->
                val sectionItems = entries.filter { it.section == section }
                item { SectionHeaderRow(title = section, icon = sectionIcon(section, secAppearance, secDownload, secApp, secPrivacy, secUpdate, secAbout), tint = sectionTint(section, secAppearance, secDownload, secApp, secPrivacy, secUpdate, secAbout, colors)) }
                item {
                    Column {
                        SettingCard(sectionItems)
                        if (section == secPrivacy) {
                            Spacer(Modifier.height(10.dp))
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = colors.secondary.copy(alpha = 0.10f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
                                    Icon(AppIcons.Lock, contentDescription = null, tint = colors.secondary, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        tr("Giriş bilgileriniz uygulamada saklanmaz. Oturum çerezleri yalnızca cihazınızda, Android Keystore ile şifreli olarak tutulur ve hiçbir sunucuya gönderilmez."),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(76.dp)) }
    }

    // ---------------- Diyaloglar ----------------
    if (showDiagDialog) {
        DiagnosticsDialog(onDismiss = { showDiagDialog = false })
    }

    if (pinDialog) {
        var pin by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { pinDialog = false },
            title = { Text(loc("PIN belirle", "Set PIN")) },
            text = {
                Column {
                    Text(
                        loc("En az 4 haneli bir PIN girin. PIN cihazda şifreli saklanır.", "Enter a PIN of at least 4 digits. The PIN is stored encrypted on device."),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = pin,
                        onValueChange = { v -> if (v.length <= 12 && v.all { it.isDigit() }) pin = v },
                        singleLine = true,
                        label = { Text(tr("PIN")) },
                        shape = RoundedCornerShape(12.dp)
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = pin.length >= 4,
                    onClick = {
                        if (lockMgr.setPin(pin)) {
                            pinEnabled = true
                            pinDialog = false
                            AppNotice.show(tr("Uygulama kilidi etkinleştirildi"))
                        }
                    }
                ) { Text(loc("Kaydet", "Save")) }
            },
            dismissButton = { TextButton(onClick = { pinDialog = false }) { Text(loc("İptal", "Cancel")) } }
        )
    }

    if (folderDialog) {
        var text by remember { mutableStateOf(settings.subFolder) }
        AlertDialog(
            onDismissRequest = { folderDialog = false },
            title = { Text(tr("Kayıt klasörü")) },
            text = {
                Column {
                    Text(
                        tr("Pictures, Movies ve Music altında oluşturulacak klasör adı:"),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp)
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        loc("Önizleme: Pictures/${Sanitize.folder(text)}", "Preview: Pictures/${Sanitize.folder(text)}"),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val clean = Sanitize.folder(text)
                    vm.updateSettings { it.copy(subFolder = clean) }
                    folderDialog = false
                }) { Text(loc("Kaydet", "Save")) }
            },
            dismissButton = { TextButton(onClick = { folderDialog = false }) { Text(tr("İptal")) } }
        )
    }

    if (confirmClearSessions) {
        AlertDialog(
            onDismissRequest = { confirmClearSessions = false },
            title = { Text(tr("Tüm oturumlar silinsin mi?")) },
            text = { Text(tr("Bağlı hesapların çerezleri silinir. Bu işlem geri alınamaz.")) },
            confirmButton = {
                TextButton(onClick = {
                    vm.clearAllSessions()
                    confirmClearSessions = false
                    AppNotice.show(tr("Oturumlar silindi"))
                }) { Text(loc("Sil", "Delete"), color = colors.error) }
            },
            dismissButton = { TextButton(onClick = { confirmClearSessions = false }) { Text(tr("Vazgeç")) } }
        )
    }
    if (confirmClearHistory) {
        AlertDialog(
            onDismissRequest = { confirmClearHistory = false },
            title = { Text(tr("Geçmiş silinsin mi?")) },
            text = { Text(tr("çözülen tüm bağlantı kayıtları silinir.")) },
            confirmButton = {
                TextButton(onClick = {
                    vm.clearHistory()
                    confirmClearHistory = false
                    AppNotice.show(tr("Geçmiş temizlendi"))
                }) { Text(loc("Sil", "Delete"), color = colors.error) }
            },
            dismissButton = { TextButton(onClick = { confirmClearHistory = false }) { Text(tr("Vazgeç")) } }
        )
    }
}

/** Bölüm başlığı: renkli ikon rozeti + kalın başlık. */
@Composable
private fun SectionHeaderRow(title: String, icon: ImageVector, tint: Color) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(28.dp).background(tint.copy(alpha = 0.16f), RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(8.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SettingCard(items: List<SettingEntry>) {
    RoundedCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)) {
        Column {
            items.forEachIndexed { index, entry ->
                if (index > 0) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp), color = MaterialTheme.colorScheme.surfaceVariant)
                }
                SettingEntryView(entry)
            }
        }
    }
}

@Composable
private fun SettingEntryView(entry: SettingEntry) {
    if (entry.block != null) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp)
        ) {
            SettingTexts(title = entry.title, subtitle = entry.subtitle, icon = entry.icon, tint = entry.iconTint)
            Spacer(Modifier.height(8.dp))
            Column(Modifier.padding(start = if (entry.icon != null) 44.dp else 0.dp)) {
                entry.block.invoke()
            }
        }
        return
    }
    val base = Modifier.fillMaxWidth()
    Row(
        modifier = (if (entry.onClick != null) base.clickable { entry.onClick.invoke() } else base).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingTexts(title = entry.title, subtitle = entry.subtitle, icon = entry.icon, tint = entry.iconTint, modifier = Modifier.weight(1f))
        if (entry.trailing != null) {
            Spacer(Modifier.width(8.dp))
            entry.trailing.invoke()
        }
    }
}

@Composable
private fun SettingTexts(
    title: String,
    subtitle: String?,
    icon: ImageVector?,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            val c = if (tint == Color.Unspecified) MaterialTheme.colorScheme.primary else tint
            Box(
                modifier = Modifier.size(36.dp).background(c.copy(alpha = 0.14f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = c, modifier = Modifier.size(19.dp))
            }
            Spacer(Modifier.width(10.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** Segmentli seçim (tema, dil, kalite): tek çubukta eşit seçenekler. */
@Composable
private fun SegmentedChoice(options: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Row(
            modifier = Modifier.padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            options.forEachIndexed { index, label ->
                val selected = index == selectedIndex
                val container by animateColorAsState(
                    if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                    label = "segBg"
                )
                val content by animateColorAsState(
                    if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    label = "segFg"
                )
                Surface(
                    onClick = { onSelect(index) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    color = container
                ) {
                    Text(
                        label,
                        modifier = Modifier.padding(vertical = 9.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        style = MaterialTheme.typography.labelLarge,
                        color = content,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickAccessCard(title: String, icon: ImageVector, tint: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    RoundedCard(modifier = modifier, onClick = onClick, contentPadding = PaddingValues(12.dp)) {
        Column {
            Box(
                modifier = Modifier.size(36.dp).background(tint.copy(alpha = 0.16f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(19.dp))
            }
            Spacer(Modifier.height(8.dp))
            Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

@Composable
private fun TrailingLink(text: String) {
    Text(text, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun StatusPill(text: String, color: Color) {
    Surface(shape = CircleShape, color = color.copy(alpha = 0.14f)) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium,
            color = color,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun AboutBlock() {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("MakaySave", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(8.dp))
            StatusPill(text = "v${BuildConfig.VERSION_NAME}", color = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            loc("Geliştirici", "Developer"),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(2.dp))
        Text(
            loc(
                "Bu uygulamanın tasarımı ve geliştirmesi Murat AKAY tarafından yapılmıştır.",
                "This app was designed and developed by Murat AKAY."
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(10.dp))
        HorizontalDivider()
        Spacer(Modifier.height(10.dp))
        Text(
            loc(
                "© 2026 Tüm hakları saklıdır. Sideload / yerel dağıtım için hazırlanmıştır.",
                "© 2026 All rights reserved. Prepared for sideload / local distribution."
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun sectionIcon(
    section: String, appearance: String, download: String, app: String, privacy: String, update: String, about: String
): ImageVector = when (section) {
    appearance -> AppIcons.Settings
    download -> AppIcons.Download
    app -> AppIcons.CheckCircle
    privacy -> AppIcons.Lock
    update -> AppIcons.Refresh
    about -> AppIcons.Public
    else -> AppIcons.Settings
}

private fun sectionTint(
    section: String, appearance: String, download: String, app: String, privacy: String, update: String, about: String,
    colors: androidx.compose.material3.ColorScheme
): Color = when (section) {
    appearance -> colors.primary
    download -> colors.tertiary
    app -> colors.secondary
    privacy -> colors.secondary
    update -> colors.primary
    about -> colors.tertiary
    else -> colors.primary
}

private fun notificationsMissing(context: android.content.Context): Boolean {
    if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) return false
    return androidx.core.content.ContextCompat.checkSelfPermission(
        context, android.Manifest.permission.POST_NOTIFICATIONS
    ) != android.content.pm.PackageManager.PERMISSION_GRANTED
}

private fun openNotificationSettings(context: android.content.Context) {
    runCatching {
        val intent = android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
            addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
