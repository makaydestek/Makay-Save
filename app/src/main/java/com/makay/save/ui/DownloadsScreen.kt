package com.makay.save.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.makay.save.data.model.DownloadRecord
import com.makay.save.data.model.MediaType
import com.makay.save.data.model.SocialPlatform
import com.makay.save.net.Http
import com.makay.save.util.FormatUtils

/** İndirilenler sekmesi: aktif kuyruk, tamamlananlar, hatalılar; iptal/tekrar dene/aç. */
@Composable
fun DownloadsScreen(vm: SaveViewModel, onBack: (() -> Unit)? = null) {
    val records by vm.downloads.collectAsStateWithLifecycle()
    val active by vm.active.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var zipBusy by remember { mutableStateOf(false) }

    var filter by remember { mutableStateOf("all") }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(emptySet<String>()) }
    var searchQuery by remember { mutableStateOf("") }
    var showSearch by remember { mutableStateOf(false) }
    val searchFocus = remember { FocusRequester() }
    LaunchedEffect(showSearch) {
        if (showSearch) runCatching { searchFocus.requestFocus() }
    }
    val filtered = remember(records, filter, searchQuery) {
        var list = when (filter) {
            DownloadRecord.STATUS_RUNNING, DownloadRecord.STATUS_QUEUED ->
                records.filter { it.status == DownloadRecord.STATUS_RUNNING || it.status == DownloadRecord.STATUS_QUEUED }
            DownloadRecord.STATUS_DONE -> records.filter { it.status == DownloadRecord.STATUS_DONE }
            DownloadRecord.STATUS_FAILED -> records.filter { it.status == DownloadRecord.STATUS_FAILED }
            else -> records
        }
        if (searchQuery.isNotBlank()) {
            val q = searchQuery.lowercase()
            list = list.filter { r ->
                (r.fileName ?: "").lowercase().contains(q) ||
                    (r.caption ?: "").lowercase().contains(q) ||
                    r.platformId.lowercase().contains(q)
            }
        }
        list
    }
    val activeCount = records.count { it.status == DownloadRecord.STATUS_RUNNING || it.status == DownloadRecord.STATUS_QUEUED }
    val doneCount = records.count { it.status == DownloadRecord.STATUS_DONE }
    val failedCount = records.count { it.status == DownloadRecord.STATUS_FAILED }

    Column(Modifier.fillMaxSize()) {
        TopBarTitle(
            title = tr("İndirilenler"),
            onBack = onBack,
            actions = {
                if (selectionMode) {
                    SecondaryButton(text = tr("Tümünü seç"), icon = AppIcons.CheckCircle, onClick = {
                        val allIds = filtered.map { it.id }.toSet()
                        selectedIds = allIds
                    })
                    SecondaryButton(text = tr("Sil"), icon = AppIcons.Delete, onClick = {
                        val toDelete = selectedIds.toList()
                        toDelete.forEach { vm.removeDownload(it) }
                        selectedIds = emptySet()
                        selectionMode = false
                    })
                    SecondaryButton(text = tr("Tekrar dene"), icon = AppIcons.Refresh, onClick = {
                        val toRetry = selectedIds.toList()
                        toRetry.forEach { id ->
                            records.firstOrNull { r -> r.id == id }?.let { vm.retryDownload(it) }
                        }
                        selectedIds = emptySet()
                        selectionMode = false
                    })
                    SecondaryButton(text = tr("İptal"), icon = AppIcons.Close, onClick = {
                        selectedIds = emptySet()
                        selectionMode = false
                    })
                } else {
                    SearchToggleButton(active = showSearch, onClick = {
                        showSearch = !showSearch
                        if (!showSearch) searchQuery = ""
                    })
                    if (doneCount > 0) {
                    SecondaryButton(text = tr("ZIP"), icon = AppIcons.Download, onClick = {
                        zipBusy = true
                        scope.launch {
                            val zipResult = com.makay.save.worker.ZipAssistant.archiveDone(context, vm.downloadsRepo) { total, done ->
                                AppNotice.show(com.makay.save.util.Lang.t("ZIP arşivleniyor: $done/$total", "Archiving ZIP: $done/$total"))
                            }
                            zipBusy = false
                            AppNotice.show(zipResult.message)
                        }
                    })
                    SecondaryButton(text = loc("Temizle", "Clear"), icon = AppIcons.Delete, onClick = { vm.clearCompleted() })
                    }
                }
            }
        )
        RoundedCard(
            modifier = Modifier.padding(horizontal = 16.dp),
            contentPadding = PaddingValues(14.dp),
            onClick = { openFolder(context, settings.subFolder, logger = { AppNotice.show(it) }) }
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(AppIcons.FolderOpen, contentDescription = tr("Klasörü aç"), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(tr("Kayıt klasörü"), fontWeight = FontWeight.SemiBold)
                    Text(
                        "Pictures/${settings.subFolder} · Movies/${settings.subFolder} · Music/${settings.subFolder}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2
                    )
                }
                Text(tr("Aç"), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(10.dp))
        DownloadFilterTabs(
            selected = filter,
            totalCount = records.size,
            activeCount = activeCount,
            doneCount = doneCount,
            failedCount = failedCount,
            onSelect = { filter = it }
        )
        Spacer(Modifier.height(8.dp))

        // Arama bölümü: yalnızca "Ara" butonuna dokununca açılır
        if (showSearch) {
            RoundedCard(contentPadding = PaddingValues(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(AppIcons.Search, contentDescription = tr("Ara"), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        modifier = Modifier.weight(1f).focusRequester(searchFocus),
                        placeholder = { Text(tr("Dosya adı, açıklama veya platforma göre ara"), maxLines = 1) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        shape = RoundedCornerShape(12.dp)
                    )
                    IconButton(onClick = {
                        if (searchQuery.isNotEmpty()) searchQuery = "" else showSearch = false
                    }) {
                        Icon(AppIcons.Close, contentDescription = if (searchQuery.isNotEmpty()) tr("Temizle") else tr("Kapat"), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (searchQuery.isNotBlank()) {
                Text(
                    com.makay.save.util.Lang.t("Arama sonuçları: ${filtered.size}", "Search results: ${filtered.size}"),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                )
            }
        }

        if (records.isEmpty()) {
            EmptyState(
                icon = AppIcons.Download,
                title = tr("Henüz indirilen medya yok"),
                subtitle = tr("Ana sayfadan bir bağlantı çözüp medya seçin; indirilenler burada listelenir.")
            )
        } else if (filtered.isEmpty()) {
            EmptyState(
                icon = AppIcons.Search,
                title = tr("Sonuç bulunamadı"),
                subtitle = if (searchQuery.isNotBlank()) tr("Aramayla eşleşen indirme yok.") else tr("Bu filtreye uygun indirme yok.")
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filtered, key = { it.id }) { record ->
                    val isSelected = selectedIds.contains(record.id)
                    val selectable = record.status != DownloadRecord.STATUS_RUNNING && record.status != DownloadRecord.STATUS_QUEUED
                    DownloadRow(
                        record = record,
                        activeProgress = active[record.id]?.progress ?: record.progress,
                        onCancel = { vm.cancelDownload(record.id) },
                        onRetry = { vm.retryDownload(record) },
                        onRemove = { vm.removeDownload(record.id) },
                        onOpen = { openDownloaded(context, record, logger = { AppNotice.show(it) }) },
                        onSelect = {
                            if (isSelected) selectedIds = selectedIds - record.id
                            else selectedIds = selectedIds + record.id
                            if (selectedIds.isNotEmpty()) selectionMode = true
                            else selectionMode = false
                        },
                        isSelected = isSelected,
                        selectionMode = selectionMode
                    )
                }
                item { Spacer(Modifier.height(72.dp)) }
            }
        }
    }
}

/** Üst çubuktaki büyüteç "Ara" butonu: arama bölümünü açar/kapatır. */
@Composable
private fun SearchToggleButton(active: Boolean, onClick: () -> Unit) {
    val container by animateColorAsState(
        if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceVariant,
        label = "searchToggleBg"
    )
    val content by animateColorAsState(
        if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "searchToggleFg"
    )
    Surface(onClick = onClick, shape = RoundedCornerShape(12.dp), color = container) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(AppIcons.Search, contentDescription = null, tint = content, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text(tr("Ara"), style = MaterialTheme.typography.labelLarge, color = content, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

/** Modern segmentli filtre çubuğu: Tümü / İndiriliyor / Tamamlandı / Başarısız. */
@Composable
private fun DownloadFilterTabs(
    selected: String,
    totalCount: Int,
    activeCount: Int,
    doneCount: Int,
    failedCount: Int,
    onSelect: (String) -> Unit
) {
    Surface(
        modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        LazyRow(
            modifier = Modifier.padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            item { DownloadFilterTab(loc("Tümü", "All"), totalCount, selected == "all") { onSelect("all") } }
            item { DownloadFilterTab(loc("İndiriliyor", "Downloading"), activeCount, selected == DownloadRecord.STATUS_RUNNING) { onSelect(DownloadRecord.STATUS_RUNNING) } }
            item { DownloadFilterTab(loc("Tamamlandı", "Completed"), doneCount, selected == DownloadRecord.STATUS_DONE) { onSelect(DownloadRecord.STATUS_DONE) } }
            item { DownloadFilterTab(loc("Başarısız", "Failed"), failedCount, selected == DownloadRecord.STATUS_FAILED) { onSelect(DownloadRecord.STATUS_FAILED) } }
        }
    }
}

@Composable
private fun DownloadFilterTab(label: String, count: Int, selected: Boolean, onClick: () -> Unit) {
    val container by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        label = "filterTabBg"
    )
    val content by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "filterTabFg"
    )
    Surface(onClick = onClick, shape = RoundedCornerShape(12.dp), color = container) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                color = content,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.width(6.dp))
            Surface(
                shape = RoundedCornerShape(50),
                color = content.copy(alpha = if (selected) 0.22f else 0.12f)
            ) {
                Text(
                    count.toString(),
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = content,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun DownloadRow(
    record: DownloadRecord,
    activeProgress: Int,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onRemove: () -> Unit,
    onOpen: () -> Unit,
    onSelect: (() -> Unit)? = null,
    isSelected: Boolean = false,
    selectionMode: Boolean = false
) {
    val context = LocalContext.current
    val running = record.status == DownloadRecord.STATUS_RUNNING || record.status == DownloadRecord.STATUS_QUEUED
    val done = record.status == DownloadRecord.STATUS_DONE
    val failed = record.status == DownloadRecord.STATUS_FAILED || record.status == DownloadRecord.STATUS_CANCELLED
    val progress = if (running) activeProgress.coerceIn(0, 100) else record.progress.coerceIn(0, 100)
    val platform = SocialPlatform.fromId(record.platformId)

    RoundedCard(contentPadding = PaddingValues(12.dp)) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (selectionMode) {
                    androidx.compose.material3.Checkbox(
                        checked = isSelected,
                        onCheckedChange = { _ -> onSelect?.invoke() },
                        colors = androidx.compose.material3.CheckboxDefaults.colors(
                            checkedColor = MaterialTheme.colorScheme.primary
                        )
                    )
                    Spacer(Modifier.width(8.dp))
                }
                // Küçük önizleme (fotoğraf ise)
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(platform.accentColor).copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    val thumb = record.thumbnailUrl ?: if (record.type == MediaType.PHOTO || record.type == MediaType.GIF) record.url else null
                    if (thumb != null && (done || running)) {
                        AsyncImage(
                            model = ImageRequest.Builder(context).data(thumb)
                                .addHeader("User-Agent", Http.MOBILE_UA)
                                .addHeader("Referer", record.permalink ?: platform.webOrigin)
                                .crossfade(true).build(),
                            contentDescription = tr("Önizleme"),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Text(
                            when {
                                record.type == MediaType.VIDEO -> "▶"
                                record.type == MediaType.AUDIO -> "♪"
                                record.type == MediaType.GIF -> tr("GIF")
                                else -> "🖼"
                            },
                            style = MaterialTheme.typography.titleLarge
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        record.fileName ?: record.caption?.take(50) ?: record.url.substringAfterLast('/').take(40),
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(platform.emoji, style = MaterialTheme.typography.labelSmall)
                        Text(
                            when {
                                done -> loc("Tamamlandı · ${FormatUtils.bytes(record.sizeBytes)}", "Completed · ${FormatUtils.bytes(record.sizeBytes)}")
                                running && record.status == DownloadRecord.STATUS_QUEUED -> tr("Sırada bekliyor…")
                                running -> loc("İndiriliyor · %$progress", "Downloading · %$progress")
                                record.status == DownloadRecord.STATUS_CANCELLED -> tr("İptal edildi")
                                else -> loc("Hata: ${record.error?.take(60) ?: "bilinmiyor"}", "Error: ${record.error?.take(60) ?: "unknown"}")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = when {
                                done -> MaterialTheme.colorScheme.secondary
                                failed -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                // Eylemler
                when {
                    running -> IconButtonCompact(AppIcons.Cancel, tr("İptal"), onCancel, MaterialTheme.colorScheme.error)
                    done -> IconButtonCompact(AppIcons.CheckCircle, tr("Aç"), onOpen, MaterialTheme.colorScheme.secondary)
                    else -> {
                        IconButtonCompact(AppIcons.Refresh, tr("Tekrar dene"), onRetry, MaterialTheme.colorScheme.primary)
                        IconButtonCompact(AppIcons.Delete, tr("Sil"), onRemove, MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (running) {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { if (progress <= 0) 0.02f else progress / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(50)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    buildString {
                        if (record.downloadedBytes > 0) append(FormatUtils.bytes(record.downloadedBytes))
                        if (record.sizeBytes > 0) append(" / ${FormatUtils.bytes(record.sizeBytes)}")
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun IconButtonCompact(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    onClick: () -> Unit,
    tint: Color
) {
    androidx.compose.material3.IconButton(onClick = onClick) {
        Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(22.dp))
    }
}

/** İndirilen medyayı sistem görüntüleyicisi ile açar. */
fun openDownloaded(context: Context, record: DownloadRecord, logger: (String) -> Unit) {
    val path = record.localPath
    if (path.isNullOrBlank()) {
        logger(tr("Dosya yolu kayıtlı değil"))
        return
    }
    runCatching {
        val uri: Uri
        val mime = record.mime ?: when (record.type) {
            MediaType.PHOTO -> "image/*"
            MediaType.VIDEO -> "video/*"
            MediaType.AUDIO -> "audio/*"
            MediaType.GIF -> "image/gif"
        }
        // Eski yolları doğrudan dosya URI'sine çevirmeyi dene
        if (path.startsWith("/")) {
            val file = java.io.File(path)
            if (!file.exists()) {
                logger(com.makay.save.util.Lang.t("Dosya bulunamadı: $path", "File not found: $path"))
                return
            }
            uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
        } else {
            // MediaStore göreli yol: .../MakaySave/ad.ext → görüntüleyiciye içerik URI'si gerekir.
            // Bu durumda MediaStore'dan isimle ara
            val found = findMediaStoreUri(context, file = java.io.File(path).name, type = record.type)
            if (found == null) {
                logger(tr("Dosya açılamadı"))
                return
            }
            uri = found
        }
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, tr("Aç")))
    }.onFailure { logger(com.makay.save.util.Lang.t("Açılamadı: ${it.message}", "Could not open: ${it.message}")) }
}

/** MediaStore koleksiyonunda dosya adına göre içerik URI'si arar. */
private fun findMediaStoreUri(context: Context, file: String, type: MediaType): Uri? {
    val collection = when (type) {
        MediaType.PHOTO, MediaType.GIF -> android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        MediaType.VIDEO -> android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        MediaType.AUDIO -> android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
    }
    return runCatching {
        context.contentResolver.query(
            collection,
            arrayOf(android.provider.MediaStore.MediaColumns._ID),
            "${android.provider.MediaStore.MediaColumns.DISPLAY_NAME}=?",
            arrayOf(file),
            "${android.provider.MediaStore.MediaColumns.DATE_ADDED} DESC"
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val id = cursor.getLong(0)
                Uri.withAppendedPath(collection, id.toString())
            } else null
        }
    }.getOrNull()
}

/** Kayıt klasörünü sistem dosya yöneticisinde açar. */
fun openFolder(context: Context, folder: String, logger: (String) -> Unit) {
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            val uri = Uri.parse("content://com.android.externalstorage.documents/document/primary%3APictures%2F${Uri.encode(folder)}")
            setDataAndType(uri, "resource/folder")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, tr("Klasörü aç")))
    }.onFailure {
        // Alternatif: Pictures dizinini galeride aç
        runCatching {
            val uri = android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { e -> logger(com.makay.save.util.Lang.t("Klasör açılamadı: ${e.message}", "Could not open folder: ${e.message}")) }
    }
}




