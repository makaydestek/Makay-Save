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
fun SettingsScreen(vm: SaveViewModel, onOpenLegal: (() -> Unit)? = null, onOpenPro: (() -> Unit)? = null) {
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
        item { SectionHeader("Ayarlar", "Ä°ndirme ve gizlilik tercihleri") }

        item {
            RoundedCard(contentPadding = PaddingValues(14.dp)) {
                Column {
                    Text("Ä°ndirme", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    SettingRow(
                        title = "KayÄ±t klasÃ¶rÃ¼",
                        subtitle = "Pictures/${settings.subFolder} Â· Movies/${settings.subFolder} Â· Music/${settings.subFolder}",
                        modifier = Modifier.androidxClickable { folderDialog = true }
                    ) {
                        Text("DeÄŸiÅŸtir", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                    }
                    DividerLine()
                    SettingRow(
                        title = "YalnÄ±zca Wi-Fi",
                        subtitle = "Mobil veride indirme baÅŸlatÄ±lmaz"
                    ) {
                        Switch(checked = settings.wifiOnly, onCheckedChange = { v -> vm.updateSettings { it.copy(wifiOnly = v) } })
                    }
                    DividerLine()
                    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("EÅŸzamanlÄ± indirme", fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                            Text("${settings.concurrentDownloads} dosya", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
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
                        Text("Kalite tercihi", fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                SaveSettings.QUALITY_BEST to "En yÃ¼ksek",
                                SaveSettings.QUALITY_MEDIUM to "Orta",
                                SaveSettings.QUALITY_LOW to "DÃ¼ÅŸÃ¼k"
                            ).forEach { (value, label) ->
                                Pill(text = label, selected = settings.quality == value, onClick = { vm.updateSettings { it.copy(quality = value) } })
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Kalite, ayrÄ±ÅŸtÄ±rÄ±cÄ±nÄ±n birden fazla varyant bulduÄŸu iÃ§eriklerde (TikTok, video, YouTube) uygulanÄ±r.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    DividerLine()
                    SettingRow(title = "Panoyu otomatik algÄ±la", subtitle = "BaÄŸlantÄ±yÄ± yapÄ±ÅŸtÄ±rmayÄ± Ã¶ner") {
                        Switch(checked = settings.autoDetectClipboard, onCheckedChange = { v -> vm.updateSettings { it.copy(autoDetectClipboard = v) } })
                    }
                    DividerLine()
                    SettingRow(title = "Orijinal dosya adÄ±nÄ± kullan", subtitle = "KapalÄ±yken anlamlÄ± ve benzersiz ad Ã¼retilir") {
                        Switch(checked = settings.saveOriginalName, onCheckedChange = { v -> vm.updateSettings { it.copy(saveOriginalName = v) } })
                    }
                    DividerLine()
                    SettingRow(title = "Medya bilgilerini kaydet", subtitle = "AÃ§Ä±klama ve baÄŸlantÄ± Ã¶zeti saklanÄ±r") {
                        Switch(checked = settings.saveMetadata, onCheckedChange = { v -> vm.updateSettings { it.copy(saveMetadata = v) } })
                    }
                }
            }
        }

        item {
            RoundedCard(contentPadding = PaddingValues(14.dp)) {
                Column {
                    Text("Gizlilik ve gÃ¼venlik", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    SettingRow(
                        title = "Oturum ÅŸifreleme",
                        subtitle = if (vm.sessionStore.hasSession("instagram")) "Android Keystore ile ÅŸifreli saklama" else "Oturum baÄŸlandÄ±ÄŸÄ±nda etkinleÅŸir"
                    ) {
                        Text("Etkin", color = MaterialTheme.colorScheme.secondary, fontWeight = FontWeight.SemiBold)
                    }
                    DividerLine()
                    SettingRow(
                        title = "TÃ¼m oturumlarÄ± sil",
                        subtitle = "BaÄŸlÄ± hesaplarÄ±n Ã§erezleri kaldÄ±rÄ±lÄ±r"
                    ) {
                        TextButton(onClick = { confirmClearSessions = true }) { Text("Sil", color = MaterialTheme.colorScheme.error) }
                    }
                    DividerLine()
                    SettingRow(
                        title = "GeÃ§miÅŸi temizle",
                        subtitle = "Ã‡Ã¶zÃ¼len baÄŸlantÄ± kayÄ±tlarÄ± silinir"
                    ) {
                        TextButton(onClick = { confirmClearHistory = true }) { Text("Sil", color = MaterialTheme.colorScheme.error) }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "GiriÅŸ bilgileriniz uygulamada saklanmaz. Oturum Ã§erezleri yalnÄ±zca cihazÄ±nÄ±zda, Android Keystore ile ÅŸifreli olarak tutulur ve hiÃ§bir sunucuya gÃ¶nderilmez.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            RoundedCard(contentPadding = PaddingValues(14.dp)) {
                Column {
                    Text("Güncelleme", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Yeni sürüm yalnızca resmi GitHub Releases'ten (makaydestek/Makay-Save) indirilir; kurulumdan önce SHA-256, paket adı ve imza doğrulanır.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    PrimaryButton(
                        text = when {
                            updateState?.checking == true -> "Kontrol ediliyor…"
                            updateState?.downloading == true -> "İndiriliyor…"
                            else -> "Güncelleme kontrol et"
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
                    Text("Güvenlik", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    val lockMgr = remember { com.makay.save.security.AppLockManager(lockContext) }
                    var pinEnabled by remember { mutableStateOf(lockMgr.isPinEnabled()) }
                    var pinDialog by remember { mutableStateOf(false) }
                    SettingRow(
                        title = "Uygulama kilidi (PIN)",
                        subtitle = if (pinEnabled) "Etkin — uygulama açılışında PIN/biyometrik istenir" else "Kapalı"
                    ) {
                        Switch(checked = pinEnabled, onCheckedChange = { v ->
                            if (v) pinDialog = true else {
                                lockMgr.removePin()
                                pinEnabled = false
                                AppNotice.show("Uygulama kilidi kaldırıldı")
                            }
                        })
                    }
                    if (pinEnabled) {
                        SettingRow(
                            title = "Biyometrik doğrulama",
                            subtitle = "PIN yerine parmak izi / yüz tanıma"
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
                            title = { Text("PIN belirle") },
                            text = {
                                Column {
                                    Text("En az 4 haneli bir PIN girin. PIN cihazda şifreli saklanır.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Spacer(Modifier.height(8.dp))
                                    OutlinedTextField(
                                        value = pin,
                                        onValueChange = { v -> if (v.length <= 12 && v.all { it.isDigit() }) pin = v },
                                        singleLine = true,
                                        label = { Text("PIN") },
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
                                            AppNotice.show("Uygulama kilidi etkinleştirildi")
                                        }
                                    }
                                ) { Text("Kaydet") }
                            },
                            dismissButton = { TextButton(onClick = { pinDialog = false }) { Text("İptal") } }
                        )
                    }
                }
            }
        }

        item {
            RoundedCard(contentPadding = PaddingValues(14.dp)) {
                Column {
                    Text("Uygulama", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    SettingRow(
                        title = "Paylaşımdan otomatik indir",
                        subtitle = "Paylaş menüsünden açıldığında tüm medyayı hemen indir"
                    ) {
                        Switch(
                            checked = settings.autoDownloadOnShare,
                            onCheckedChange = { v -> vm.updateSettings { it.copy(autoDownloadOnShare = v) } }
                        )
                    }
                    DividerLine()
                    SettingRow(
                        title = "Dil",
                        subtitle = "İngilizce arayüz için İngilizce'yi seçin (yeniden başlatmada uygulanır)"
                    ) {
                        val ctx = lockContext
                        com.makay.save.util.Lang.Lang.entries.forEach { lang ->
                            Pill(
                                text = lang.display,
                                selected = com.makay.save.util.Lang.current() == lang,
                                onClick = { com.makay.save.util.Lang.set(ctx, lang) }
                            )
                        }
                    }
                }
            }
        }

        item {
            RoundedCard(contentPadding = PaddingValues(14.dp), onClick = { onOpenLegal?.invoke() }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Kullanım koşulları ve gizlilik", fontWeight = FontWeight.SemiBold)
                        Text("Platform bağımsızlığı, lisanslar, gizlilik", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text("→", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                }
            }
        }

        if (com.makay.save.util.ProManager.isGatingEnabled()) {
            item {
                RoundedCard(contentPadding = PaddingValues(14.dp), onClick = { onOpenPro?.invoke() }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("MakaySave Pro", fontWeight = FontWeight.SemiBold)
                            Text("Pro özellikler ve kod doğrulama", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text("→", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        item {
            RoundedCard(contentPadding = PaddingValues(14.dp)) {
                Column {
                    Text("HakkÄ±nda", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text("MakaySave Â· SÃ¼rÃ¼m ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "MakaySave; Instagram, TikTok, Facebook, X (Twitter), YouTube, Pinterest, Threads, Reddit, LinkedIn, Snapchat ve diÄŸer sosyal medya platformlarÄ±na baÄŸlÄ± deÄŸildir. YalnÄ±zca kendi hesabÄ±nÄ±zdaki ve telif hakkÄ±na saygÄ± gÃ¶sterdiÄŸiniz iÃ§erikleri indirin. Ä°Ã§erikleri nasÄ±l kullandÄ±ÄŸÄ±nÄ±zdan geliÅŸtirici sorumlu deÄŸildir.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Gizli tarayÄ±cÄ± giriÅŸi platformlarÄ±n kendi resmi web arayÃ¼zÃ¼nÃ¼ kullanÄ±r. Platform arayÃ¼zleri deÄŸiÅŸtiÄŸinde ayrÄ±ÅŸtÄ±rma davranÄ±ÅŸÄ± etkilenebilir; uygulama bu durumda gizli tarayÄ±cÄ± Ã¼zerinden medyayÄ± toplamaya devam eder.",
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
            title = { Text("KayÄ±t klasÃ¶rÃ¼") },
            text = {
                Column {
                    Text(
                        "Pictures, Movies ve Music altÄ±nda oluÅŸturulacak klasÃ¶r adÄ±:",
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
                        "Ã–nizleme: Pictures/${Sanitize.folder(text)}",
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
                }) { Text("Kaydet") }
            },
            dismissButton = { TextButton(onClick = { folderDialog = false }) { Text("Ä°ptal") } }
        )
    }

    if (confirmClearSessions) {
        AlertDialog(
            onDismissRequest = { confirmClearSessions = false },
            title = { Text("TÃ¼m oturumlar silinsin mi?") },
            text = { Text("BaÄŸlÄ± hesaplarÄ±n Ã§erezleri silinir. Bu iÅŸlem geri alÄ±namaz.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.clearAllSessions()
                    confirmClearSessions = false
                    AppNotice.show("Oturumlar silindi")
                }) { Text("Sil", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmClearSessions = false }) { Text("VazgeÃ§") } }
        )
    }
    if (confirmClearHistory) {
        AlertDialog(
            onDismissRequest = { confirmClearHistory = false },
            title = { Text("GeÃ§miÅŸ silinsin mi?") },
            text = { Text("Ã‡Ã¶zÃ¼len tÃ¼m baÄŸlantÄ± kayÄ±tlarÄ± silinir.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.clearHistory()
                    confirmClearHistory = false
                    AppNotice.show("GeÃ§miÅŸ temizlendi")
                }) { Text("Sil", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmClearHistory = false }) { Text("VazgeÃ§") } }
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

/** Ayarlar satÄ±rÄ± tÄ±klanabilirliÄŸi iÃ§in kÃ¼Ã§Ã¼k sarmalayÄ±cÄ±. */
private fun Modifier.androidxClickable(onClick: () -> Unit): Modifier = this.clickable(onClick = onClick)



