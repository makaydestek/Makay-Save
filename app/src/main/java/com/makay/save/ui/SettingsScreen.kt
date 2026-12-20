package com.makay.save.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.makay.save.BuildConfig
import com.makay.save.data.model.SaveSettings
import com.makay.save.update.AppUpdateViewModel
import com.makay.save.update.findActivity
import com.makay.save.util.Sanitize

/** Ayarlar sekmesi: indirme tercihleri, güvenlik, güncelleme, hakkında. */
@Composable
fun SettingsScreen(vm: SaveViewModel, onOpenLegal: (() -> Unit)? = null, onBack: (() -> Unit)? = null) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    var confirmClearSessions by remember { mutableStateOf(false) }
    var confirmClearHistory by remember { mutableStateOf(false) }
    var folderDialog by remember { mutableStateOf(false) }

    // Güncelleme yöneticisi (MakayCleaner ile aynı GitHub Releases akışı)
    val context = LocalContext.current
    val lockContext = context
    val activity = remember(context) { context.findActivity() as? FragmentActivity }
    val updateVm: AppUpdateViewModel? = if (activity != null) {
        viewModel(
            viewModelStoreOwner = activity,
            factory = AppUpdateViewModel.Factory(activity.application)
        )
    } else null
    val updateState = updateVm?.state?.collectAsStateWithLifecycle()?.value

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { SectionHeader(loc("Ayarlar", "Settings"), tr("İndirme ve gizlilik tercihleri"), onBack = onBack) }

        item {
            RoundedCard(contentPadding = PaddingValues(14.dp)) {
                Column {
                    Text(tr("İndirme"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    SettingRow(
                        title = tr("Kayıt klasörü"),
                        subtitle = "Pictures/${settings.subFolder} · Movies/${settings.subFolder} · Music/${settings.subFolder}",
                        modifier = Modifier.androidxClickable { folderDialog = true }
                    ) {
                        Text(tr("Değiştir"), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                    }
                    DividerLine()
                    SettingRow(
                        title = tr("Yalnızca Wi-Fi"),
                        subtitle = tr("Mobil veride indirme başlatılmaz")
                    ) {
                        Switch(checked = settings.wifiOnly, onCheckedChange = { v -> vm.updateSettings { it.copy(wifiOnly = v) } })
                    }
                    DividerLine()
                    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(tr("Eşzamanlı indirme"), fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                            Text(loc("${settings.concurrentDownloads} dosya", "${settings.concurrentDownloads} files"), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                        }
                        Slider(
                            value = settings.concurrentDownloads.toFloat(),
                            onValueChange = { v -> vm.updateSettings { it.copy(concurrentDownloads = v.toInt().coerceIn(1, 6)) } },
                            valueRange = 1f..6f,
                            steps = 4
                        )
                    }
                    DividerLine()
                    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        Text(loc("Kalite tercihi", "Quality preference"), fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                SaveSettings.QUALITY_BEST to tr("En yüksek"),
                                SaveSettings.QUALITY_MEDIUM to tr("Orta"),
                                SaveSettings.QUALITY_LOW to tr("Düşük")
                            ).forEach { (value, label) ->
                                Pill(text = label, selected = settings.quality == value, onClick = { vm.updateSettings { it.copy(quality = value) } })
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            tr("Kalite, ayrıştırıcının birden fazla varyant bulduğu içeriklerde (TikTok, video, YouTube) uygulanır."),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    DividerLine()
                    SettingRow(title = tr("Panoyu otomatik algıla"), subtitle = tr("Bağlantıyı yapıştırmayı öner")) {
                        Switch(checked = settings.autoDetectClipboard, onCheckedChange = { v -> vm.updateSettings { it.copy(autoDetectClipboard = v) } })
                    }
                    DividerLine()
                    SettingRow(title = tr("Orijinal dosya adını kullan"), subtitle = tr("Kapalıyken anlamlı ve benzersiz ad üretilir")) {
                        Switch(checked = settings.saveOriginalName, onCheckedChange = { v -> vm.updateSettings { it.copy(saveOriginalName = v) } })
                    }
                    DividerLine()
                    SettingRow(title = loc("Medya bilgilerini kaydet", "Save media info"), subtitle = tr("Açıklama ve bağlantı özeti saklanır")) {
                        Switch(checked = settings.saveMetadata, onCheckedChange = { v -> vm.updateSettings { it.copy(saveMetadata = v) } })
                    }
                }
            }
        }

        item {
            RoundedCard(contentPadding = PaddingValues(14.dp)) {
                Column {
                    Text(tr("Gizlilik ve güvenlik"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    SettingRow(
                        title = tr("Oturum şifreleme"),
                        subtitle = when {
                            !vm.sessionStore.isEncryptionAvailable ->
                                tr("Şifreli depo kullanılamıyor — oturum çerezleri diske yazılmaz, yalnızca bu oturumluk geçerli")
                            vm.sessionStore.hasSession("instagram") || vm.sessionStore.hasSession("tiktok") ||
                                vm.sessionStore.hasSession("twitter") || vm.sessionStore.hasSession("facebook") ->
                                tr("Android Keystore ile şifreli saklama")
                            else -> tr("Oturum bağlandığında etkinleşir")
                        }
                    ) {
                        val encOk = vm.sessionStore.isEncryptionAvailable
                        Text(
                            if (encOk) loc("Etkin", "Enabled") else "Kullanılamıyor",
                            color = if (encOk) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    DividerLine()
                    SettingRow(
                        title = tr("Tüm oturumları sil"),
                        subtitle = tr("Bağlı hesapların çerezleri kaldırılır")
                    ) {
                        TextButton(onClick = { confirmClearSessions = true }) { Text(loc("Sil", "Delete"), color = MaterialTheme.colorScheme.error) }
                    }
                    DividerLine()
                    SettingRow(
                        title = tr("Geçmişi temizle"),
                        subtitle = tr("çözülen bağlantı kayıtları silinir")
                    ) {
                        TextButton(onClick = { confirmClearHistory = true }) { Text(loc("Sil", "Delete"), color = MaterialTheme.colorScheme.error) }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        tr("Giriş bilgileriniz uygulamada saklanmaz. Oturum çerezleri yalnızca cihazınızda, Android Keystore ile şifreli olarak tutulur ve hiçbir sunucuya gönderilmez."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            RoundedCard(contentPadding = PaddingValues(14.dp)) {
                Column {
                    Text(loc("Güncelleme", "Update"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        tr("Yeni sürüm yalnızca resmi GitHub Releases'ten (makaydestek/Makay-Save) indirilir; kurulumdan önce SHA-256, paket adı ve imza doğrulanır."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    PrimaryButton(
                        text = when {
                            updateState?.checking == true -> tr("Kontrol ediliyor…")
                            updateState?.downloading == true -> tr("İndiriliyor…")
                            else -> tr("Güncelleme kontrol et")
                        },
                        icon = AppIcons.Refresh,
                        enabled = updateVm != null && updateState?.checking != true && updateState?.downloading != true,
                        onClick = { updateVm?.checkManual() }
                    )
                    val msg = updateState?.statusMessage ?: updateState?.error
                    if (!msg.isNullOrBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (updateState?.error != null) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }



        item {
            RoundedCard(contentPadding = PaddingValues(14.dp)) {
                Column {
                    Text(loc("Güvenlik", "Security"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    val lockMgr = remember { com.makay.save.security.AppLockManager(lockContext) }
                    var pinEnabled by remember { mutableStateOf(lockMgr.isPinEnabled()) }
                    var pinDialog by remember { mutableStateOf(false) }
                    SettingRow(
                        title = loc("Uygulama kilidi (PIN)", "App lock (PIN)"),
                        subtitle = if (pinEnabled) tr("Etkin — uygulama açılışında PIN/biyometrik istenir") else tr("Kapalı")
                    ) {
                        Switch(checked = pinEnabled, onCheckedChange = { v ->
                            if (v) pinDialog = true else {
                                lockMgr.removePin()
                                pinEnabled = false
                                AppNotice.show(tr("Uygulama kilidi kaldırıldı"))
                            }
                        })
                    }
                    if (pinEnabled) {
                        SettingRow(
                            title = loc("Biyometrik doğrulama", "Biometric verification"),
                            subtitle = loc("PIN yerine parmak izi / yüz tanıma", "Fingerprint / face instead of PIN")
                        ) {
                            var bio by remember { mutableStateOf(lockMgr.isBiometricEnabled()) }
                            Switch(checked = bio, onCheckedChange = { v ->
                                lockMgr.setBiometricEnabled(v)
                                bio = v
                            })
                        }
                    }
                    if (pinDialog) {
                        var pin by remember { mutableStateOf("") }
                        AlertDialog(
                            onDismissRequest = { pinDialog = false },
                            title = { Text(loc("PIN belirle", "Set PIN")) },
                            text = {
                                Column {
                                    Text(loc("En az 4 haneli bir PIN girin. PIN cihazda şifreli saklanır.", "Enter a PIN of at least 4 digits. The PIN is stored encrypted on device."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                }
            }
        }

        item {
            RoundedCard(contentPadding = PaddingValues(14.dp)) {
                Column {
                    Text(loc("Uygulama", "App"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    SettingRow(
                        title = loc("Paylaşımdan otomatik indir", "Auto-download from share"),
                        subtitle = loc("Paylaş menüsünden açıldığında tüm medyayı hemen indir", "Download all media right away when opened from Share")
                    ) {
                        Switch(
                            checked = settings.autoDownloadOnShare,
                            onCheckedChange = { v -> vm.updateSettings { it.copy(autoDownloadOnShare = v) } }
                        )
                    }
                    DividerLine()
                    SettingRow(
                        title = loc("Tema", "Theme"),
                        subtitle = loc("Sistem, açık veya koyu görünüm", "System, light or dark appearance")
                    ) {
                        val themeLabels = mapOf(
                            SaveSettings.THEME_SYSTEM to loc("Sistem", "System"),
                            SaveSettings.THEME_LIGHT to loc("Açık", "Light"),
                            SaveSettings.THEME_DARK to loc("Koyu", "Dark")
                        )
                        SaveSettings.themeOptions.forEach { mode ->
                            Pill(
                                text = themeLabels[mode] ?: mode,
                                selected = settings.themeMode == mode,
                                onClick = { vm.updateSettings { it.copy(themeMode = mode) } }
                            )
                        }
                    }
                    DividerLine()
                    SettingRow(
                        title = tr("Dil"),
                        subtitle = loc("Arayüz dili; değişiklik hemen uygulanır", "Interface language; applied immediately")
                    ) {
                        val ctx = lockContext
                        val effective = com.makay.save.util.Lang.current() ?: if (com.makay.save.util.Lang.isEnglish(ctx)) com.makay.save.util.Lang.Lang.EN else com.makay.save.util.Lang.Lang.TR
                        com.makay.save.util.Lang.Lang.entries.forEach { lang ->
                            Pill(
                                text = lang.display,
                                selected = effective == lang,
                                onClick = {
                                    com.makay.save.util.Lang.set(ctx, lang)
                                    restartForLanguage(ctx)
                                }
                            )
                        }
                    }
                }
            }
        }

        item {
            NotificationPermissionCard(context)
        }

        item {
            RoundedCard(contentPadding = PaddingValues(14.dp), onClick = { onOpenLegal?.invoke() }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(loc("Kullanım koşulları ve gizlilik", "Terms of use & privacy"), fontWeight = FontWeight.SemiBold)
                        Text(loc("Platform bağımsızlığı, lisanslar, gizlilik", "Platform independence, licenses, privacy"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text("→", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                }
            }
        }

        item {
            RoundedCard(
                contentPadding = PaddingValues(14.dp),
                onClick = {
                    val report = com.makay.save.util.SupportBundle.build(
                        context,
                        "İndirme kaydı: ${vm.downloads.value.size} · Bağlı oturum: ${vm.sessions.value.count { it.value }}"
                    )
                    runCatching { context.startActivity(com.makay.save.util.SupportBundle.shareIntent(context, report)) }
                }
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(loc("Hata raporunu paylaş", "Share error report"), fontWeight = FontWeight.SemiBold)
                        Text(
                            loc("Son tanılama günlüklerini paylaş (çerezler ve kişisel veriler hariç)", "Share recent diagnostic logs (cookies and personal data excluded)"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text("→", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                }
            }
        }

        item {
            RoundedCard(contentPadding = PaddingValues(14.dp)) {
                Column {
                    Text(tr("Hakkında"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(loc("MakaySave · Sürüm ${BuildConfig.VERSION_NAME}", "MakaySave · Version ${BuildConfig.VERSION_NAME}"), style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        tr("MakaySave; Instagram, TikTok, Facebook, X (Twitter), YouTube, Pinterest, Threads, Reddit, LinkedIn, Snapchat ve diğer sosyal medya platformlarına bağlı değildir. Yalnızca kendi hesabınızdaki ve telif hakkına saygı gösterdiğiniz içerikleri indirin. İçerikleri nasıl kullandığınızdan geliştirici sorumlu değildir."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        tr("Gizli tarayıcı girişi platformların kendi resmi web arayüzünü kullanır. Platform arayüzleri değiştiğinde ayrıştırma davranışı etkilenebilir; uygulama bu durumda gizli tarayıcı üzerinden medyayı toplamaya devam eder."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item { Spacer(Modifier.height(76.dp)) }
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
                        color = MaterialTheme.colorScheme.onSurfaceVariant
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
                        color = MaterialTheme.colorScheme.onSurfaceVariant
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
                }) { Text(loc("Sil", "Delete"), color = MaterialTheme.colorScheme.error) }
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
                }) { Text(loc("Sil", "Delete"), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmClearHistory = false }) { Text(tr("Vazgeç")) } }
        )
    }
}

@Composable
private fun DividerLine() {
    androidx.compose.material3.HorizontalDivider(
        modifier = Modifier.padding(vertical = 2.dp),
        color = MaterialTheme.colorScheme.surfaceVariant
    )
}

/** Ayarlar satırı tıklanabilirliği için küçük sarmalayıcı. */
private fun Modifier.androidxClickable(onClick: () -> Unit): Modifier = this.clickable(onClick = onClick)





/** Android 13+ bildirim izni reddedildiyse ayarlara yönlendiren kart. */
@Composable
private fun NotificationPermissionCard(context: android.content.Context) {
    if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) return
    val granted = androidx.core.content.ContextCompat.checkSelfPermission(
        context, android.Manifest.permission.POST_NOTIFICATIONS
    ) == android.content.pm.PackageManager.PERMISSION_GRANTED
    if (granted) return
    RoundedCard(contentPadding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(loc("Bildirimler kapalı", "Notifications are off"), fontWeight = FontWeight.SemiBold)
                Text(
                    loc("İndirme tamamlandığında bildirim almak için sistem ayarlarından izin verin.", "Allow notifications in system settings to get download-complete alerts."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(onClick = {
                runCatching {
                    val intent = android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                        putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
                        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                }
            }) { Text(loc("İzin ver", "Allow")) }
        }
    }
}
