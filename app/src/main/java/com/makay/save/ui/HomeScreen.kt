package com.makay.save.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.makay.save.data.model.LinkKind
import com.makay.save.data.model.SocialPlatform
import com.makay.save.util.FormatUtils
import com.makay.save.util.LinkUtils

/** Ana sayfa: bağlantı girişi, platform kartları, son geçmiş. */
@Composable
fun HomeScreen(
    vm: SaveViewModel,
    onAnalyze: (String) -> Unit,
    onOpenAccounts: () -> Unit,
    onOpenHistory: () -> Unit,
    onQuickPlatform: (SocialPlatform) -> Unit,
    onOpenWebBrowse: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val state by vm.resolve.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val sessions by vm.sessions.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()

    // Ana sayfa her gösterildiğinde oturum durumunu tazele (WebView oturumu dahil)
    LaunchedEffect(Unit) { vm.refreshSessions() }

    val detected = remember(state.inputUrl) {
        LinkUtils.extractFirstUrl(state.inputUrl)?.let { LinkUtils.parseLink(it) }
    }
    var profileUrl by remember { mutableStateOf("") }

    // Pano otomatik algılama: uygulama öne geldiğinde bağlantıyı otomatik yapıştırır ve çözer
    // (kullanıcı linki kopyalayıp uygulamayı açtığında ek adım gerekmesin).
    // Son otomatik yapıştırılan bağlantı yalnızca bu oturum boyunca hatırlanır; böylece
    // kullanıcı aynı linki yeniden kopyaladığında otomatik yapıştırma yine çalışır.
    var lastAutoFilled by remember { mutableStateOf<String?>(null) }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val clipReader: () -> String? = {
        val cm = context.getSystemService(android.content.ClipboardManager::class.java)
        cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
    }
    fun autoFillFromClipboard() {
        if (!settings.autoDetectClipboard) return
        val clip = clipReader()
        val url = LinkUtils.extractFirstUrl(clip) ?: return
        val link = LinkUtils.parseLink(url)
        if (link.platform == SocialPlatform.GENERIC) return
        // Aynı bağlantıyı üst üste tekrar çözme; kullanıcı zaten başka bir girdiyle çalışıyorsa dokunma
        if (url == lastAutoFilled || url == state.inputUrl) return
        if (state.analyzing) return
        lastAutoFilled = url
        vm.pasteFromClipboard(url)
        vm.analyze(url)
    }
    // İlk açılışta ve uygulama öne her geldiğinde
    LaunchedEffect(settings.autoDetectClipboard) { autoFillFromClipboard() }
    androidx.compose.runtime.DisposableEffect(lifecycleOwner, settings.autoDetectClipboard) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) autoFillFromClipboard()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column {
                Text(
                    "MakaySave",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    tr("Bir bağlantı yapıştırın, fotoğraf ve videoyu tek dokunuşla kaydedin"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            RoundedCard(contentPadding = PaddingValues(14.dp)) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            tr("Bağlantıyı yapıştır"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        if (detected != null && detected.platform != SocialPlatform.GENERIC) {
                            PlatformBadge(
                                emoji = detected.platform.emoji,
                                name = detected.platform.displayName,
                                accent = detected.platform.accentColor
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = state.inputUrl,
                        onValueChange = { vm.setInputUrl(it) },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text(tr("https://www.instagram.com/p/... veya profil bağlantısı"), maxLines = 2, overflow = TextOverflow.Ellipsis) },
                        trailingIcon = {
                            if (state.inputUrl.isNotEmpty()) {
                                IconButton(onClick = { vm.clearInput() }) {
                                    Icon(AppIcons.Search, contentDescription = loc("Temizle", "Clear"), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        maxLines = 3
                    )
                    Spacer(Modifier.height(10.dp))
                    PrimaryButton(
                        text = if (state.analyzing) tr("Medya aranıyor…") else tr("Bağlantıyı çöz"),
                        icon = if (!state.analyzing) AppIcons.Search else null,
                        loading = state.analyzing,
                        enabled = state.inputUrl.isNotBlank(),
                        onClick = { onAnalyze(state.inputUrl) }
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SecondaryButton(
                            text = tr("Yapıştır"),
                            icon = AppIcons.ContentPaste,
                            onClick = {
                                val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                                val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
                                vm.pasteFromClipboard(clip)
                            },
                            modifier = Modifier.weight(1f)
                        )
                        SecondaryButton(
                            text = tr("Hesaplar"),
                            icon = AppIcons.Public,
                            onClick = onOpenAccounts,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (state.error != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(state.error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        item {
            RoundedCard(contentPadding = PaddingValues(14.dp)) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            tr("Bağlantı ile profil aç"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Text(
                        tr("Herkese açık bir profil/gönderi bağlantısını gizli tarayıcıda aç, medyayı topla."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = profileUrl,
                        onValueChange = { profileUrl = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text(tr("instagram.com/kullaniciadi veya tiktok.com/@kullanici"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            keyboardType = androidx.compose.ui.text.input.KeyboardType.Uri,
                            imeAction = androidx.compose.ui.text.input.ImeAction.Go
                        )
                    )
                    Spacer(Modifier.height(8.dp))
                    SecondaryButton(
                        text = tr("Gizli tarayıcıda aç"),
                        icon = AppIcons.Public,
                        enabled = profileUrl.isNotBlank(),
                        onClick = {
                            val url = LinkUtils.extractFirstUrl(profileUrl) ?: profileUrl.trim()
                            if (url.startsWith("http")) onOpenWebBrowse(url)
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        if (history.isNotEmpty()) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        tr("Son bağlantılar"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    SecondaryButton(text = tr("Tümü"), icon = AppIcons.History, onClick = onOpenHistory)
                }
            }
            items(history.take(5)) { record ->
                RecentLinkRow(
                    emoji = SocialPlatform.fromId(record.platformId).emoji,
                    platformName = SocialPlatform.fromId(record.platformId).displayName,
                    title = record.title ?: record.url,
                    subtitle = loc("${record.kind.lowercase()} · ${record.mediaCount} medya · ${FormatUtils.relativeTime(record.timestamp)}", "${record.kind.lowercase()} · ${record.mediaCount} media · ${FormatUtils.relativeTime(record.timestamp)}"),
                    onClick = {
                        vm.pasteFromClipboard(record.url)
                        onAnalyze(record.url)
                    }
                )
            }
        }

        item { Spacer(Modifier.height(72.dp)) }
    }

    // Mesaj bildirimi
    state.infoMessage?.let { message ->
        LaunchedEffect(message) {
            AppNotice.show(message)
            vm.consumeInfoMessage()
        }
    }
}

@Composable
private fun SurfaceSuggestionRow(text: String, action: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f), RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        Text(
            action,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .clickable(onClick = onClick)
                .padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun RecentLinkRow(emoji: String, platformName: String, title: String, subtitle: String, onClick: () -> Unit) {
    RoundedCard(onClick = onClick, contentPadding = PaddingValues(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(emoji, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            Text("→", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        }
    }
}

