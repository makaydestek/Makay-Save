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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.Color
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

/**
 * Ayarlar sekmesi — Makay ekosistemi (MakayCleaner) düzeniyle sadeleştirildi:
 * büyük bölüm başlıkları + gruplu kartlar:
 *  Görünüm → İndirme → Uygulama → Gizlilik ve Güvenlik → Güncelleme → ℹ️ Hakkında
 */
@Composable
fun SettingsScreen(vm: SaveViewModel, onOpenLegal: (() -> Unit)? = null, onBack: (() -> Unit)? = null) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var confirmClearSessions by remember { mutableStateOf(false) }
    var confirmClearHistory by remember { mutableStateOf(false) }
    var folderDialog by remember { mutableStateOf(false) }
    var showDiagDialog by remember { mutableStateOf(false) }

    // Güncelleme yöneticisi (MakayCleaner ile aynı GitHub Releases akışı)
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
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            TopBarTitle(title = loc("Ayarlar", "Settings"), onBack = onBack)
        }

        // ---------------- Görünüm ----------------
        item { SettingsSection(loc("Görünüm", "Appearance")) }
        item {
            RoundedCard(contentPadding = PaddingValues(14.dp)) {
                Column {
                    Text(
                        loc("Tema Modu", "Theme Mode"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        loc("Sistem, açık veya koyu görünüm", "System, light or dark appearance"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    val themeLabels = mapOf(
                        SaveSettings.THEME_SYSTEM to loc("Sistem", "System"),
                        SaveSettings.THEME_LIGHT to loc("Açık", "Light"),
                        SaveSettings.THEME_DARK to loc("Koyu", "Dark")
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SaveSettings.themeOptions.forEach { mode ->
                            Pill(
                                text = themeLabels[mode] ?: mode,
                                selected = settings.themeMode == mode,
                                onClick = { vm.updateSettings { it.copy(themeMode = mode) } }
                            )
                        }
                    }
                    DividerLine()
                    Text(
                        tr("Dil"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                    Text(
                        loc("Arayüz dili; değişiklik hemen uygulanır", "Interface language; applied immediately"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    val effective = com.makay.save.util.Lang.current()
                        ?: if (com.makay.save.util.Lang.isEnglish(context)) com.makay.save.util.Lang.Lang.EN else com.makay.save.util.Lang.Lang.TR
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        com.makay.save.util.Lang.Lang.entries.forEach { lang ->
                            Pill(
                                text = lang.display,
                                selected = effective == lang,
                                onClick = {
                                    com.makay.save.util.Lang.set(context, lang)
                                    restartForLanguage(context)
                                }
                            )
                        }
                    }
                }
            }
        }

        // ---------------- İndirme ----------------
        item { SettingsSection(tr("İndirme")) }
        item {
            RoundedCard(contentPadding = PaddingValues(14.dp)) {
                Column {
                    SettingRow(
                        title = tr("Kayıt klasörü"),
                        subtitle = "Pictures/${settings.subFolder} · Movies/${settings.subFolder} · Music/${settings.subFolder}",
                        modifier = Modifier.clickable { folderDialog = true }
                    ) {
                        Text(tr("Değiştir"), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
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
                                Pill(
                                    text = label,
                                    selected = settings.quality == value,
                                    onClick = { vm.updateSettings { it.copy(quality = value) } }
                                )
                            }
                        }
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
                            Text(
                                loc("${settings.concurrentDownloads} dosya", "${settings.concurrentDownloads} files"),
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Slider(
                            value = settings.concurrentDownloads.toFloat(),
                            onValueChange = { v -> vm.updateSettings { it.copy(concurrentDownloads = v.toInt().coerceIn(1, 6)) } },
                            valueRange = 1f..6f,
                            steps = 4
                        )
                    }
                    DividerLine()
                    SettingRow(
                        title = tr("Orijinal dosya adını kullan"),
                        subtitle = tr("Kapalıyken anlamlı ve benzersiz ad üretilir")
                    ) {
                        Switch(checked = settings.saveOriginalName, onCheckedChange = { v -> vm.updateSettings { it.copy(saveOriginalName = v) } })
                    }
                    DividerLine()
                    SettingRow(
                        title = loc("Medya bilgilerini kaydet", "Save media info"),
                        subtitle = tr("Açıklama ve bağlantı özeti saklanır")
                    ) {
                        Switch(checked = settings.saveMetadata, onCheckedChange = { v -> vm.updateSettings { it.copy(saveMetadata = v) } })
                    }
                }
            }
        }

        // ---------------- Uygulama ----------------
        item { SettingsSection(tr("Uygulama")) }
        item {
            RoundedCard(contentPadding = PaddingValues(14.dp)) {
                Column {
                    SettingRow(
                        title = tr("Panoyu otomatik algıla"),
                        subtitle = tr("Bağlantıyı yapıştırmayı öner")
                    ) {
                        Switch(checked = settings.autoDetectClipboard, onCheckedChange = { v -> vm.updateSettings { it.copy(autoDetectClipboard = v) } })
                    }
                    DividerLine()
                    SettingRow(
                        title = loc("Paylaşımdan otomatik indir", "Auto-download from share"),
                        subtitle = loc("Paylaş menüsünden açıldığında tüm medyayı hemen indir", "Download all media right away when opened from Share")
                    ) {
                        Switch(
                            checked = settings.autoDownloadOnShare,
                            onCheckedChange = { v -> vm.updateSettings { it.copy(autoDownloadOnShare = v) } }
                        )
                    }
                }
            }
        }
        item { NotificationPermissionCard(context) }

        // ---------------- Gizlilik ve Güvenlik ----------------
        item { SettingsSection(tr("Gizlilik ve güvenlik")) }
        item {
            RoundedCard(contentPadding = PaddingValues(14.dp)) {
                Column {
                    val lockMgr = remember { com.makay.save.security.AppLockManager(context) }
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
                                    Text(
                                        loc("En az 4 haneli bir PIN girin. PIN cihazda şifreli saklanır.", "Enter a PIN of at least 4 digits. The PIN is stored encrypted on device."),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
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
                    DividerLine()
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
                    Spacer(Modifier.height(4.dp))
                    Text(
                        tr("Giriş bilgileriniz uygulamada saklanmaz. Oturum çerezleri yalnızca cihazınızda, Android Keystore ile şifreli olarak tutulur ve hiçbir sunucuya gönderilmez."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // ---------------- Güncelleme (MakayCleaner ile aynı düzen) ----------------
        item { SettingsSection(loc("Güncelleme", "Update")) }
        item {
            Button(
                onClick = { updateVm?.checkManual() },
                enabled = updateVm != null && updateState?.checking != true && updateState?.downloading != true,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF1565C0),
                    contentColor = Color.White
                )
            ) {
                Text(
                    when {
                        updateState?.checking == true -> tr("Kontrol ediliyor…")
                        updateState?.downloading == true -> tr("İndiriliyor…")
                        else -> "🔄 " + tr("Güncelleme kontrol et")
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
            val msg = updateState?.statusMessage ?: updateState?.error
            if (!msg.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (updateState?.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // ---------------- Hakkında (MakayCleaner ile aynı düzen) ----------------
        item { SettingsSection("ℹ️ " + loc("Hakkında", "About")) }
        item {
            RoundedCard(contentPadding = PaddingValues(16.dp)) {
                Column {
                    Text(
                        "MakaySave",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        loc("Sürüm: ${BuildConfig.VERSION_NAME}", "Version: ${BuildConfig.VERSION_NAME}"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(12.dp))
                    Text(
                        loc("Geliştirici", "Developer"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        loc(
                            "Bu uygulamanın tasarımı ve geliştirmesi Murat AKAY tarafından yapılmıştır.",
                            "This app was designed and developed by Murat AKAY."
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(12.dp))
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
        }
        item {
            RoundedCard(contentPadding = PaddingValues(14.dp)) {
                Column {
                    SettingsNavRow(
                        title = loc("Kullanım koşulları ve gizlilik", "Terms of use & privacy"),
                        subtitle = loc("Platform bağımsızlığı, lisanslar, gizlilik", "Platform independence, licenses, privacy"),
                        onClick = { onOpenLegal?.invoke() }
                    )
                    DividerLine()
                    SettingsNavRow(
                        title = loc("Teşhis ve hata raporu", "Diagnostics & error report"),
                        subtitle = loc("Oturum, son çözümleme ve günlükleri görüntüle / paylaş (çerezler ve kişisel veriler hariç)", "View / share sessions, last resolve and logs (cookies and personal data excluded)"),
                        onClick = { showDiagDialog = true }
                    )
                }
            }
        }

        item { Spacer(Modifier.height(76.dp)) }
    }

    if (showDiagDialog) {
        DiagnosticsDialog(onDismiss = { showDiagDialog = false })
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

/** MakayCleaner ile aynı bölüm başlığı (büyük, kalın). */
@Composable
private fun SettingsSection(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 6.dp)
    )
}

/** Tıklanabilir ayar satırı (→ oklu). */
@Composable
private fun SettingsNavRow(title: String, subtitle: String?, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyLarge)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.width(8.dp))
        Text("→", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun DividerLine() {
    HorizontalDivider(
        modifier = Modifier.padding(vertical = 2.dp),
        color = MaterialTheme.colorScheme.surfaceVariant
    )
}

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
