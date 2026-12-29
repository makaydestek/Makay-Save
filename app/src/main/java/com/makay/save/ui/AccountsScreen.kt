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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.makay.save.data.model.SocialPlatform
import com.makay.save.util.FormatUtils

/**
 * Hesaplar sekmesi: yalnızca bağlı hesaplar listelenir. Sağ üstteki "Ekle"
 * butonu ile platform seçilir, gizli WebView girişi yapılır ve bağlı hesap
 * bu sayfaya eklenir. Oturum güvenliği kartı ve temizleme butonları buradadır.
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
    var confirmDisconnect by remember { mutableStateOf<SocialPlatform?>(null) }
    var confirmClearAll by remember { mutableStateOf(false) }
    var showAddDialog by remember { mutableStateOf(false) }

    // Sekmeye her dönüşte oturum durumunu tazele (giriş sonrası 'Bağlı' hemen yansısın)
    LaunchedEffect(Unit) { vm.refreshSessions() }

    val connectedPlatforms = SocialPlatform.loginPlatforms.filter { sessions[it.id] == true }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onBack != null) {
                    IconButton(onClick = onBack, modifier = Modifier.padding(end = 4.dp)) {
                        Icon(AppIcons.ArrowBack, contentDescription = loc("Geri", "Back"))
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(tr("Hesaplar"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        tr("Bağlı hesaplarınız burada görünür. Yeni bir platform eklemek için Ekle butonuna dokunun."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(10.dp))
                Surface(
                    onClick = { showAddDialog = true },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primary
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(AppIcons.Add, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            tr("Ekle"),
                            color = MaterialTheme.colorScheme.onPrimary,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        if (connectedPlatforms.isEmpty()) {
            item {
                RoundedCard(contentPadding = PaddingValues(vertical = 8.dp)) {
                    EmptyState(
                        icon = AppIcons.Lock,
                        title = tr("Henüz bağlı hesap yok"),
                        subtitle = tr("Bir sosyal medya platformu bağlamak için sağ üstteki Ekle butonuna dokunun."),
                        action = {
                            PrimaryButton(
                                text = tr("Hesap ekle"),
                                icon = AppIcons.Add,
                                onClick = { showAddDialog = true },
                                modifier = Modifier.width(220.dp)
                            )
                        }
                    )
                }
            }
        }

        items(connectedPlatforms, key = { it.id }) { platform ->
            ConnectedAccountCard(
                platform = platform,
                username = meta[platform.id],
                lastConnected = vm.sessionStore.lastConnectedAt(platform.id),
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
            SessionSecurityCard(
                staleCount = staleSessions.size,
                onDeleteStale = {
                    if (staleSessions.isEmpty()) {
                        AppNotice.show(tr("Süresi dolmuş oturum yok"))
                    } else {
                        vm.clearStaleSessions()
                        AppNotice.show(tr("Süresi dolmuş oturumlar silindi"))
                    }
                },
                onDeleteAll = { confirmClearAll = true }
            )
        }

        item { Spacer(Modifier.height(72.dp)) }
    }

    if (showAddDialog) {
        AddAccountDialog(
            sessions = sessions,
            onDismiss = { showAddDialog = false },
            onPick = { platform ->
                showAddDialog = false
                onConnect(platform.id)
            }
        )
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

/** Platform seçim diyaloğu: yalnızca henüz bağlı olmayan platformlar listelenir. */
@Composable
private fun AddAccountDialog(
    sessions: Map<String, Boolean>,
    onDismiss: () -> Unit,
    onPick: (SocialPlatform) -> Unit
) {
    val available = SocialPlatform.loginPlatforms.filter { sessions[it.id] != true }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        tr("Hesap ekle"),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(AppIcons.Close, contentDescription = tr("Kapat"))
                    }
                }
                Text(
                    tr("Bağlamak istediğiniz platformu seçin"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(14.dp))
                if (available.isEmpty()) {
                    Text(
                        tr("Tüm platformlar bağlı"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 420.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(available, key = { it.id }) { platform ->
                            Surface(
                                onClick = { onPick(platform) },
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(42.dp)
                                            .background(Color(platform.accentColor).copy(alpha = 0.16f), RoundedCornerShape(12.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(platform.emoji, style = MaterialTheme.typography.titleMedium)
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Text(
                                        platform.displayName,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        tr("Bağlan"),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectedAccountCard(
    platform: SocialPlatform,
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
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.16f)
                        ) {
                            Text(
                                tr("● Bağlı"),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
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
                    text = tr("Yeniden Giriş"),
                    icon = AppIcons.Lock,
                    onClick = onConnect,
                    modifier = Modifier.weight(1f)
                )
                SecondaryButton(text = loc("Profil", "Profile"), onClick = onBrowseProfile)
                SecondaryButton(text = tr("Kaldır"), icon = AppIcons.Delete, onClick = onDisconnect)
            }
        }
    }
}

/** Modern oturum güvenliği kartı: bilgilendirme + iki eylem butonu. */
@Composable
private fun SessionSecurityCard(
    staleCount: Int,
    onDeleteStale: () -> Unit,
    onDeleteAll: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f)) {
                    Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) {
                        Icon(AppIcons.Lock, contentDescription = tr("Oturum güvenliği"), tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(22.dp))
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(tr("Oturum güvenliği"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (staleCount > 0) com.makay.save.util.Lang.t("$staleCount oturumun süresi dolmuş olabilir", "$staleCount session(s) may have expired")
                        else tr("Cihazda şifreli olarak saklanır"),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (staleCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    tr("Giriş bilgileriniz uygulamada saklanmaz. Oturum çerezleri yalnızca cihazınızda, Android Keystore ile şifrelenmiş olarak tutulur ve hiçbir sunucuya gönderilmez. İstediğiniz an tüm oturumları silebilirsiniz."),
                    modifier = Modifier.padding(12.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecurityActionButton(
                    text = tr("Oturumları sil"),
                    icon = AppIcons.Delete,
                    container = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    onClick = onDeleteStale,
                    modifier = Modifier.weight(1f)
                )
                SecurityActionButton(
                    text = tr("Tümünü Sil"),
                    icon = AppIcons.Delete,
                    container = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                    contentColor = MaterialTheme.colorScheme.error,
                    onClick = onDeleteAll,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun SecurityActionButton(
    text: String,
    icon: ImageVector,
    container: Color,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = container
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                text,
                style = MaterialTheme.typography.labelLarge,
                color = contentColor,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}
