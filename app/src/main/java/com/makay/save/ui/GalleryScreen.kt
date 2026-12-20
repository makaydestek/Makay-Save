package com.makay.save.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.makay.save.data.model.MediaType
import com.makay.save.util.FormatUtils
import com.makay.save.util.MediaGalleryLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Uygulama içi medya galerisi: kayıt klasöründeki (Pictures/MakaySave vb.) medyayı
 * platform ve tür filtreleriyle bir ızgarada gösterir. Öğeye tıklayınca sistem görüntüleyicisi açılır.
 */
@Composable
fun GalleryScreen(vm: SaveViewModel, onBack: (() -> Unit)? = null) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var media by remember { mutableStateOf<List<MediaGalleryLoader.GalleryMedia>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var platformFilter by remember { mutableStateOf<String?>(null) }
    var typeFilter by remember { mutableStateOf<MediaType?>(null) }
    // Seçim modu + çoklu silme
    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var confirmDelete by remember { mutableStateOf(false) }
    var deleteBusy by remember { mutableStateOf(false) }

    suspend fun reload() {
        loading = true
        media = withContext(Dispatchers.IO) {
            runCatching { MediaGalleryLoader.load(context, settings.subFolder) }.getOrDefault(emptyList())
        }
        loading = false
    }

    LaunchedEffect(settings.subFolder) { reload() }

    val platforms = remember(media) { media.map { it.platform.id }.distinct() }
    val types = remember(media) { media.map { it.type }.distinct() }
    val filtered = remember(media, platformFilter, typeFilter) {
        media.filter { m ->
            (platformFilter == null || m.platform.id == platformFilter) &&
                (typeFilter == null || m.type == typeFilter)
        }
    }
    val totalBytes = remember(filtered) { filtered.sumOf { it.sizeBytes } }

    Column(Modifier.fillMaxSize()) {
        TopBarTitle(
            title = if (selectionMode) loc("Seçili: ${selectedIds.size}", "Selected: ${selectedIds.size}") else loc("Galeri", "Gallery"),
            onBack = onBack,
            actions = {
                if (selectionMode) {
                    SecondaryButton(
                        text = loc("Sil", "Delete"),
                        icon = AppIcons.Delete,
                        enabled = selectedIds.isNotEmpty() && !deleteBusy,
                        onClick = { confirmDelete = true }
                    )
                    SecondaryButton(
                        text = loc("İptal", "Cancel"),
                        onClick = {
                            selectionMode = false
                            selectedIds = emptySet()
                        }
                    )
                } else {
                    if (filtered.isNotEmpty()) {
                        SecondaryButton(
                            text = loc("Seç", "Select"),
                            icon = AppIcons.Check,
                            onClick = {
                                selectionMode = true
                                selectedIds = emptySet()
                            }
                        )
                    }
                    SecondaryButton(text = loc("Yenile", "Refresh"), icon = AppIcons.Refresh, onClick = { scope.launch { reload() } })
                }
            }
        )
        Column(Modifier.padding(horizontal = 16.dp)) {
            Text(
                loc("${filtered.size} medya · ${FormatUtils.bytes(totalBytes)} · ${settings.subFolder}", "${filtered.size} media · ${FormatUtils.bytes(totalBytes)} · ${settings.subFolder}"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            if (platforms.size > 1) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { Pill(text = loc("Tüm platformlar", "All platforms"), selected = platformFilter == null, onClick = { platformFilter = null }) }
                    items(platforms) { pid ->
                        val p = com.makay.save.data.model.SocialPlatform.fromId(pid)
                        Pill(text = "${p.emoji} ${p.displayName}", selected = platformFilter == pid) {
                            platformFilter = if (platformFilter == pid) null else pid
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
            if (types.size > 1) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { Pill(text = loc("Tüm türler", "All types"), selected = typeFilter == null, onClick = { typeFilter = null }) }
                    items(types) { t ->
                        Pill(
                            text = when (t) {
                                MediaType.PHOTO -> loc("🖼 Fotoğraf", "🖼 Photo")
                                MediaType.VIDEO -> "▶ Video"
                                MediaType.AUDIO -> "♪ Ses"
                                MediaType.GIF -> tr("GIF")
                            },
                            selected = typeFilter == t
                        ) { typeFilter = if (typeFilter == t) null else t }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        when {
            loading -> EmptyState(icon = AppIcons.Download, title = loc("Galeri yükleniyor…", "Loading gallery…"))
            filtered.isEmpty() -> EmptyState(
                icon = AppIcons.Download,
                title = if (media.isEmpty()) tr("Henüz kaydedilen medya yok") else tr("Bu filtreye uygun medya yok"),
                subtitle = if (media.isEmpty()) tr("Ana sayfadan bir bağlantı çözüp indirin; kaydedilen medya burada görünür.") else null
            )
            else -> LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(filtered, key = { it.id }) { item ->
                    GalleryCell(
                        item = item,
                        selectionMode = selectionMode,
                        selected = item.id in selectedIds
                    ) {
                        if (selectionMode) {
                            selectedIds = if (item.id in selectedIds) selectedIds - item.id else selectedIds + item.id
                        } else {
                            openGalleryItem(context, item)
                        }
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { if (!deleteBusy) confirmDelete = false },
            title = { Text(loc("${selectedIds.size} medya silinsin mi?", "Delete ${selectedIds.size} media items?")) },
            text = { Text(loc("Seçilen dosyalar cihazdan ve galeriden kalıcı olarak silinir. Bu işlem geri alınamaz.", "Selected files are permanently deleted from the device and gallery. This cannot be undone.")) },
            confirmButton = {
                TextButton(
                    enabled = !deleteBusy,
                    onClick = {
                        deleteBusy = true
                        scope.launch {
                            val targets = media.filter { it.id in selectedIds }
                            val deleted = withContext(Dispatchers.IO) {
                                var ok = 0
                                targets.forEach { item ->
                                    val res = runCatching { context.contentResolver.delete(item.uri, null, null) }.getOrDefault(0)
                                    if (res > 0) ok++
                                }
                                ok
                            }
                            deleteBusy = false
                            confirmDelete = false
                            selectionMode = false
                            selectedIds = emptySet()
                            AppNotice.show(
                                com.makay.save.util.Lang.t(
                                    "$deleted medya silindi", "$deleted media item(s) deleted", context
                                )
                            )
                            reload()
                        }
                    }
                ) { Text(tr("Sil"), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }, enabled = !deleteBusy) { Text(tr("İptal")) }
            }
        )
    }
}

@Composable
private fun GalleryCell(
    item: MediaGalleryLoader.GalleryMedia,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
    ) {
        when (item.type) {
            MediaType.PHOTO, MediaType.GIF -> AsyncImage(
                model = ImageRequest.Builder(context).data(item.uri).crossfade(true).build(),
                contentDescription = item.displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            MediaType.VIDEO -> {
                AsyncImage(
                    model = ImageRequest.Builder(context).data(item.uri).crossfade(true).build(),
                    contentDescription = item.displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(34.dp)
                        .background(Color(0x99000000), androidx.compose.foundation.shape.CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text("▶", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
            MediaType.AUDIO -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("♪", style = MaterialTheme.typography.headlineMedium)
            }
        }
        // Platform emojisi + süre etiketi
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(5.dp)
                .background(Color(0xAA000000), RoundedCornerShape(6.dp))
                .padding(horizontal = 5.dp, vertical = 2.dp)
        ) {
            Text(item.platform.emoji, style = MaterialTheme.typography.labelSmall, color = Color.White)
        }
        // Seçim modunda onay rozeti
        if (selectionMode) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(5.dp)
                    .size(24.dp)
                    .background(
                        if (selected) MaterialTheme.colorScheme.primary else Color(0x99000000),
                        androidx.compose.foundation.shape.CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (selected) {
                    Text("✓", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
        if (item.type == MediaType.VIDEO && item.durationMs > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(5.dp)
                    .background(Color(0xAA000000), RoundedCornerShape(6.dp))
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            ) {
                Text(formatDuration(item.durationMs), color = Color.White, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

private fun formatDuration(ms: Long): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val m = totalSec / 60
    val s = totalSec % 60
    return "%d:%02d".format(m, s)
}

private fun openGalleryItem(context: android.content.Context, item: MediaGalleryLoader.GalleryMedia) {
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(item.uri, item.mime.ifBlank { when (item.type) {
                MediaType.PHOTO -> "image/*"
                MediaType.VIDEO -> "video/*"
                MediaType.AUDIO -> "audio/*"
                MediaType.GIF -> "image/gif"
            } })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, tr("Aç")))
    }.onFailure { AppNotice.show(com.makay.save.util.Lang.t("Açılamadı: ${it.message}", "Could not open: ${it.message}")) }
}
