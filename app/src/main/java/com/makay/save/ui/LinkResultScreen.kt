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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.request.videoFrameMillis
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import com.makay.save.data.model.MediaItem
import com.makay.save.data.model.MediaType
import com.makay.save.data.model.SocialPlatform
import com.makay.save.net.Http
import com.makay.save.parser.ScraperRepository

/**
 * Bağlantı sonucu ekranı: ayrıştırılan medya listesi, tür filtreleri, toplu seçim,
 * kalite seçenekleri ve indirme başlatma. Profil listelemesinde her öğe bir gönderi bağlantısıdır.
 */
@Composable
fun LinkResultScreen(
    vm: SaveViewModel,
    onBack: () -> Unit,
    onOpenWebBrowse: (url: String) -> Unit,
    onOpenAccounts: () -> Unit,
    onOpenViewer: (itemId: String) -> Unit = {},
    onScanProfile: (url: String, platformId: String) -> Unit = { _, _ -> }
) {
    val state by vm.resolve.collectAsStateWithLifecycle()
    val result = state.result
    val context = LocalContext.current
    var showDiagDialog by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        TopBarTitle(
            title = result?.username?.let { "@$it" } ?: result?.platform?.displayName ?: loc("Sonuç", "Result"),
            onBack = onBack,
            actions = {
                if (result != null) {
                    IconButton(onClick = { onOpenWebBrowse(result.sourceUrl) }) {
                        Icon(AppIcons.Public, contentDescription = tr("Gizli tarayıcıda aç"))
                    }
                }
                IconButton(onClick = { showDiagDialog = true }) {
                    Icon(AppIcons.Warning, contentDescription = loc("Teşhis", "Diagnostics"))
                }
            }
        )

        when {
            state.analyzing -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(12.dp))
                        Text(tr("Medya aranıyor…"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            result == null -> {
                EmptyState(
                    icon = AppIcons.Download,
                    title = tr("Sonuç yok"),
                    subtitle = tr("Ana sayfadan bir bağlantı çözün.")
                )
            }

            result.items.isEmpty() -> {
                Column(Modifier.fillMaxSize().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.height(24.dp))
                    CircleIcon(AppIcons.Lock, tint = MaterialTheme.colorScheme.tertiary, size = 72.dp)
                    Spacer(Modifier.height(14.dp))
                    Text(
                        if (result.requiresLogin) tr("Bu içerik giriş gerektiriyor") else (result.errorMessage ?: tr("Medya bulunamadı")),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        result.problemHint ?: loc("Gizli tarayıcıda hesabınızla giriş yapıp sayfayı açabilir ya da Hesaplar sekmesinden hesabınızı bağlayabilirsiniz.", "Sign in with your account in the private browser and open the page, or connect your account from the Accounts tab."),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )

                    PrimaryButton(
                        text = tr("Gizli tarayıcıda aç (giriş yap → medyayı topla)"),
                        icon = AppIcons.Public,
                        onClick = { onOpenWebBrowse(result.sourceUrl) }
                    )
                    Spacer(Modifier.height(8.dp))
                    if (result.kind == com.makay.save.data.model.LinkKind.PROFILE) {
                        SecondaryButton(
                            text = loc("Profili tara (gönderileri listele)", "Scan profile (list posts)"),
                            icon = AppIcons.Refresh,
                            onClick = { onScanProfile(result.sourceUrl, result.platform.id) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    SecondaryButton(
                        text = tr("Hesap bağla"),
                        icon = AppIcons.Lock,
                        onClick = onOpenAccounts,
                        modifier = Modifier.fillMaxWidth()
                    )
                    val problem = com.makay.save.parser.ExtractionProblem.entries.firstOrNull { it.name == result.problemCode }
                    if (problem != null) {
                        Spacer(Modifier.height(10.dp))
                        Text(loc("Teşhis: ${problem.name}", "Diagnosis: ${problem.name}"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            else -> {
                val visible = remember(state.result, state.filterType) {
                    val items = result.items
                    val f = state.filterType
                    if (f == null) items else items.filter { it.type == f }
                }
                val availableTypes = remember(result) { result.items.map { it.type }.distinct() }
                val isProfileListing = result.kind == com.makay.save.data.model.LinkKind.PROFILE || result.items.any { it.url.contains("/p/") || it.url.contains("/reel/") }

                Column(Modifier.fillMaxSize()) {
                    // Özet çubuğu
                    Column(Modifier.padding(horizontal = 16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            PlatformBadge(result.platform.emoji, result.platform.displayName, result.platform.accentColor)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                loc("${result.items.size} medya bulundu", "${result.items.size} media found") + if (result.requiresLogin) loc(" · giriş gerekebilir", " · login may be required") else "",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (!result.caption.isNullOrBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                result.caption!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        // Tür filtreleri
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item {
                                Pill(text = loc("Tümü (${result.items.size})", "All (${result.items.size})"), selected = state.filterType == null, onClick = { vm.setFilter(null) })
                            }
                            items(availableTypes) { type ->
                                Pill(text = typeFilterLabel(type), selected = state.filterType == type, onClick = { vm.setFilter(type) })
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        // Seçim eylemleri
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SecondaryButton(text = loc("Tümünü seç (filtreli)", "Select all (filtered)"), onClick = { vm.setSelectionForVisible(visible.map { it.id }.toSet()) })
                            SecondaryButton(text = loc("Seçimi temizle", "Clear selection"), onClick = { vm.clearSelection() })
                            Spacer(Modifier.weight(1f))
                            Text(
                                loc("${state.selectedIds.count { id -> visible.any { it.id == id } }} seçili", "${state.selectedIds.count { id -> visible.any { it.id == id } }} selected"),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    val wideScreen = LocalConfiguration.current.screenWidthDp >= 600
                    if (wideScreen && !isProfileListing) {
                        // Geniş ekran (tablet / yatay telefon): medya kartları uyarlanabilir ızgarada
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(260.dp),
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            gridItems(visible, key = { it.id }) { item ->
                                MediaItemCard(
                                    item = item,
                                    selected = item.id in state.selectedIds,
                                    onToggleSelect = { vm.toggleSelect(item.id) },
                                    onOpen = { onOpenViewer(item.id) },
                                    onSelectVariant = { variant ->
                                        vm.selectVariantFor(item.id, variant)
                                    }
                                )
                            }
                            item(span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.height(80.dp)) }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (isProfileListing) {
                                item {
                                    RoundedCard(contentPadding = PaddingValues(10.dp)) {
                                        Text(
                                            loc("Her öğe bir gönderi bağlantısıdır. İndirmek için gönderinin içinde \"medyayı seç\" adımına geçeceksiniz — tek tek ya da toplu seçim yapabilirsiniz.", "Each item is a post link. To download, open the post and pick media — one by one or in bulk."),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            items(visible, key = { it.id }) { item ->
                                if (isProfileListing) {
                                    ProfilePostCard(
                                        item = item,
                                        selected = item.id in state.selectedIds,
                                        onClick = {
                                        val target = item.permalink ?: item.url
                                        if (result.platform == SocialPlatform.YOUTUBE) {
                                            // Oynatma listesi/kanal öğesi doğrudan videoya çözülür
                                            vm.analyze(target)
                                        } else {
                                            onOpenWebBrowse(target)
                                        }
                                    }
                                    )
                                } else {
                                    MediaItemCard(
                                        item = item,
                                        selected = item.id in state.selectedIds,
                                        onToggleSelect = { vm.toggleSelect(item.id) },
                                        onOpen = { onOpenViewer(item.id) },
                                        onSelectVariant = { variant ->
                                            vm.selectVariantFor(item.id, variant)
                                        }
                                    )
                                }
                            }
                            if (isProfileListing && result.platform != SocialPlatform.YOUTUBE) {
                                item {
                                    SecondaryButton(
                                        text = loc("Profili tara (otomatik kaydır → tüm gönderiler)", "Scan profile (auto-scroll → all posts)"),
                                        icon = AppIcons.Public,
                                        onClick = { onScanProfile(result.sourceUrl, result.platform.id) },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                            item { Spacer(Modifier.height(80.dp)) }
                        }
                    }

                    // Alt indirme çubuğu
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        PrimaryButton(
                            text = loc("Seçilenleri İndir (${state.selectedIds.count { id -> visible.any { it.id == id } }})", "Download selected (${state.selectedIds.count { id -> visible.any { it.id == id } }})"),
                            icon = AppIcons.Download,
                            enabled = state.selectedIds.any { id -> visible.any { it.id == id } },
                            onClick = { vm.downloadSelected(all = false) },
                            modifier = Modifier.weight(1f)
                        )
                        SecondaryButton(
                            text = tr("Tümü"),
                            onClick = { vm.downloadSelected(all = true) }
                        )
                    }
                }
            }
        }
    }

    state.infoMessage?.let { message ->
        androidx.compose.runtime.LaunchedEffect(message) {
            AppNotice.show(message)
            vm.consumeInfoMessage()
        }
    }

    if (showDiagDialog) {
        DiagnosticsDialog(onDismiss = { showDiagDialog = false })
    }
}

private fun typeFilterLabel(type: MediaType): String = when (type) {
    MediaType.PHOTO -> tr("Fotoğraf")
    MediaType.VIDEO -> tr("Video")
    MediaType.GIF -> tr("GIF")
    MediaType.AUDIO -> tr("Ses")
}

/** Tek medya öğesi kartı (fotoğraf/video önizleme + seçim). */
@Composable
private fun MediaItemCard(item: MediaItem, selected: Boolean, onToggleSelect: () -> Unit, onOpen: () -> Unit = {}, onSelectVariant: ((com.makay.save.data.model.MediaVariant) -> Unit)? = null) {
    val context = LocalContext.current
    val preview = item.thumbnailUrl ?: item.url
    val request = remember(item.url, item.type) {
        ImageRequest.Builder(context)
            .data(preview)
            .crossfade(true)
            .apply {
                if (item.type == MediaType.VIDEO) videoFrameMillis(1500)
            }
            .addHeader("User-Agent", Http.MOBILE_UA)
            .addHeader("Referer", item.permalink ?: item.platform.webOrigin)
            .build()
    }
    RoundedCard(
        onClick = onToggleSelect,
        contentPadding = PaddingValues(10.dp)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.25f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                AsyncImage(
                    model = request,
                    contentDescription = item.caption ?: "medya",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(onClick = onOpen)
                )
                // Önizleme (büyüt) rozeti
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(8.dp)
                        .background(Color(0xCC000000), RoundedCornerShape(8.dp))
                        .clickable(onClick = onOpen)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(loc("⤢ Önizle", "⤢ Preview"), color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                }
                // Tür rozeti
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .background(Color(0xCC000000), RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        when (item.type) {
                            MediaType.VIDEO -> "▶  Video"
                            MediaType.GIF -> tr("GIF")
                            MediaType.AUDIO -> "♪ Ses"
                            MediaType.PHOTO -> loc("🖼 Fotoğraf", "🖼 Photo")
                        },
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                // Seçim işareti
                Icon(
                    imageVector = if (selected) AppIcons.CheckCircle else AppIcons.RadioButtonUnchecked,
                    contentDescription = if (selected) tr("Seçili") else tr("Seç"),
                    tint = if (selected) MaterialTheme.colorScheme.primary else Color.White,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(30.dp)
                        .background(Color(0x99000000), CircleShape)
                        .padding(3.dp)
                )
                // Kalite varyantı sayısı
                // Kalite varyantı seçici
                val variantCount = item.allVariants.size
                if (variantCount > 1) {
                    var showVariants by remember(item.id) { mutableStateOf(false) }
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                            .background(Color(0xCC000000), RoundedCornerShape(8.dp))
                            .clickable { showVariants = !showVariants }
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(loc("$variantCount kalite ▾", "$variantCount quality ▾"), color = Color.White, style = MaterialTheme.typography.labelSmall)
                    }
                    if (showVariants) {
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(bottom = 36.dp, end = 8.dp)
                                .background(Color(0xE6000000), RoundedCornerShape(10.dp))
                                .padding(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            item.allVariants.forEachIndexed { idx, variant ->
                                Text(
                                    variant.quality.ifBlank { "V${idx + 1}" },
                                    color = if (variant.url == item.url) Color(0xFF68D6A3) else Color.White,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier
                                        .clickable {
                                            onSelectVariant?.invoke(variant)
                                            showVariants = false
                                        }
                                        .padding(horizontal = 6.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
            if (!item.caption.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    item.caption!!,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!item.username.isNullOrBlank()) {
                    Text(
                        "@${item.username}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    when {
                        item.width != null && item.height != null -> "${item.width}×${item.height}"
                        else -> item.type.name.lowercase()
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** Profil listelemesinde gönderi bağlantısı kartı (içeriği açmak için tıklanır). */
@Composable
private fun ProfilePostCard(item: MediaItem, selected: Boolean, onClick: () -> Unit) {
    RoundedCard(onClick = onClick, contentPadding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .background(
                        if (item.type == MediaType.VIDEO) Color(0x33FF9F0A) else Color(0x333F8CFF),
                        RoundedCornerShape(12.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(if (item.type == MediaType.VIDEO) "🎬" else "🖼", style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (item.type == MediaType.VIDEO) tr("Reels / Video gönderisi") else tr("Gönderi"),
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    item.permalink ?: item.url,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(tr("Aç"), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        }
    }
}



