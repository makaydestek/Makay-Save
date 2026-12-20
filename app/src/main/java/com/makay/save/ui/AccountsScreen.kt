package com.makay.save.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import com.makay.save.data.model.SocialPlatform
import com.makay.save.util.FormatUtils
import com.makay.save.util.LinkUtils

/**
 * Hesaplar sekmesi: platform başına hesap bağlama (gizli WebView girişi),
 * oturum durumu, oturum temizleme ve bağlantı adresiyle hızlı profil açma.
 */
@Composable
fun AccountsScreen(
    vm: SaveViewModel,
    onConnect: (platformId: String) -> Unit,
    onOpenWebBrowse: (url: String) -> Unit,
    onGoHome: () -> Unit,
    onBack: (() -> Unit)? = null
) {
    val sessions by vm.sessions.collectAsStateWithLifecycle()
    val meta by vm.sessionMeta.collectAsStateWithLifecycle()
    val staleSessions by vm.staleSessions.collectAsStateWithLifecycle()
    val degradedPlatforms by vm.degradedPlatforms.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    var confirmDisconnect by remember { mutableStateOf<SocialPlatform?>(null) }
    var confirmClearAll by remember { mutableStateOf(false) }
    var profileUrl by remember { mutableStateOf("") }

    // Sekmeye her dönüşte oturum durumunu tazele (giriş sonrası 'Bağlı' hemen yansısın)
    LaunchedEffect(Unit) { vm.refreshSessions() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(
                tr("Hesaplar"),
                tr("Kendi hesabınızla giriş yapın; gizli tarayıcı oturumu cihazda şifreli saklanır."),
                onBack = onBack
            )
        }

        item {
            RoundedCard(contentPadding = PaddingValues(14.dp)) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("🔗", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(tr("Bağlantı ile profil aç"), fontWeight = FontWeight.SemiBold)
                            Text(
                                tr("Herkese açık bir profil/gönderi bağlantısını gizli tarayıcıda aç, medyayı topla."),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = profileUrl,
                        onValueChange = { profileUrl = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text(tr("instagram.com/kullaniciadi veya tiktok.com/@kullanici")) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go)
                    )
                    Spacer(Modifier.height(8.dp))
                    PrimaryButton(
                        text = tr("Gizli tarayıcıda aç"),
                        enabled = profileUrl.isNotBlank(),
                        onClick = {
                            val url = LinkUtils.extractFirstUrl(profileUrl) ?: profileUrl.trim()
                            if (url.startsWith("http")) onOpenWebBrowse(url)
                        }
                    )
                }
            }
        }

        items(SocialPlatform.loginPlatforms) { platform ->
            val connected = sessions[platform.id] == true
            PlatformSessionCard(
                platform = platform,
                connected = connected,
                username = meta[platform.id],
                lastConnected = vm.sessionStore.lastConnectedAt(platform.id),
                hasWebSession = com.makay.save.net.WebCookieBridge.hasWebSession(platform),
                stale = platform.id in staleSessions,
                degraded = platform.id in degradedPlatforms,
                onConnect = { onConnect(platform.id) },
                onBrowseProfile = {
                    if (platform.webOrigin.isNotEmpty()) onOpenWebBrowse(platform.webOrigin)
                },
                onDisconnect = { confirmDisconnect = platform }
            )
        }

        item {
            RoundedCard(contentPadding = PaddingValues(14.dp)) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(AppIcons.Lock, contentDescription = tr("Oturum güvenliği"), tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(tr("Oturum güvenliği"), fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        tr("Giriş bilgileriniz uygulamada saklanmaz. Oturum çerezleri yalnızca cihazınızda, Android Keystore ile şifrelenmiş olarak tutulur ve hiçbir sunucuya gönderilmez. İstediğiniz an tüm oturumları silebilirsiniz."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(tr("Oturumları sil"), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        TextButton(onClick = { confirmClearAll = true }) { Text(tr("Tümünü Sil")) }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(72.dp)) }
    }

    confirmDisconnect?.let { platform ->
        AlertDialog(
            onDismissRequest = { confirmDisconnect = null },
            title = { Text(com.makay.save.util.Lang.t("${platform.displayName} bağlantısını kaldır?", "Remove ${platform.displayName} connection?")) },
            text = { Text(tr("Bu hesabın oturum çerezleri cihazdan silinir. Yeniden bağlanmak için tekrar giriş yapmanız gerekir.")) },
            confirmButton = {
                TextButton(onClick = {
                    vm.disconnectAccount(platform.id)
                    confirmDisconnect = null
                    AppNotice.show(com.makay.save.util.Lang.t("${platform.displayName} oturumu silindi", "${platform.displayName} session deleted"))
                }) { Text(tr("Kaldır"), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDisconnect = null }) { Text(tr("Vazgeç")) } }
        )
    }

    if (confirmClearAll) {
        AlertDialog(
            onDismissRequest = { confirmClearAll = false },
            title = { Text(tr("Tüm oturumlar silinsin mi?")) },
            text = { Text(tr("Bağlı tüm hesapların çerezleri silinir. Bu işlem geri alınamaz.")) },
            confirmButton = {
                TextButton(onClick = {
                    vm.clearAllSessions()
                    confirmClearAll = false
                    AppNotice.show(tr("Oturumlar silindi"))
                }) { Text(loc("Sil", "Delete"), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmClearAll = false }) { Text(tr("Vazgeç")) } }
        )
    }
}

@Composable
private fun PlatformSessionCard(
    platform: SocialPlatform,
    connected: Boolean,
    username: String?,
    lastConnected: Long,
    hasWebSession: Boolean = false,
    stale: Boolean = false,
    degraded: Boolean = false,
    onConnect: () -> Unit,
    onBrowseProfile: () -> Unit,
    onDisconnect: () -> Unit
) {
    RoundedCard(contentPadding = PaddingValues(14.dp)) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .background(Color(platform.accentColor).copy(alpha = 0.16f), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(platform.emoji, style = MaterialTheme.typography.headlineSmall)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(platform.displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (connected) tr("● Bağlı") else tr("○ Bağlı değil"),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (connected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    if (connected) {
                        Text(
                            buildString {
                                if (!username.isNullOrBlank()) append("@$username · ")
                                if (lastConnected > 0) append(com.makay.save.util.Lang.t("Son: ${FormatUtils.relativeTime(lastConnected)}", "Last: ${FormatUtils.relativeTime(lastConnected)}")) else append(tr("Oturum kayıtlı"))
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (stale) {
                            Text(
                                tr("Oturum süresi dolmuş olabilir — yeniden giriş yapın"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    } else {
                        Text(
                            tr("Giriş yaparak gizli tarayıcı oturumu aç"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (degraded) {
                        Text(
                            tr("Çözümleme son zamanlarda başarısız — platform değişmiş olabilir, güncelleme gerekebilir"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                PrimaryButton(
                    text = if (connected) tr("Yeniden Giriş") else tr("Bağlan"),
                    icon = AppIcons.Lock,
                    onClick = onConnect,
                    modifier = Modifier.weight(1f)
                )
                SecondaryButton(text = loc("Profil", "Profile"), onClick = onBrowseProfile)
                if (connected) {
                    SecondaryButton(text = tr("Kaldır"), icon = AppIcons.Delete, onClick = onDisconnect)
                }
            }
        }
    }
}

