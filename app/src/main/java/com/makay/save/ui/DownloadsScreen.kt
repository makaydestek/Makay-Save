package com.makay.save.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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

/** Ä°ndirilenler sekmesi: aktif kuyruk, tamamlananlar, hatalÄ±lar; iptal/tekrar dene/aÃ§. */
@Composable
fun DownloadsScreen(vm: SaveViewModel) {
    val records by vm.downloads.collectAsStateWithLifecycle()
    val active by vm.active.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var zipBusy by remember { mutableStateOf(false) }

    var filter by remember { mutableStateOf("all") }
    val filtered = remember(records, filter) {
        when (filter) {
            DownloadRecord.STATUS_RUNNING, DownloadRecord.STATUS_QUEUED ->
                records.filter { it.status == DownloadRecord.STATUS_RUNNING || it.status == DownloadRecord.STATUS_QUEUED }
            DownloadRecord.STATUS_DONE -> records.filter { it.status == DownloadRecord.STATUS_DONE }
            DownloadRecord.STATUS_FAILED -> records.filter { it.status == DownloadRecord.STATUS_FAILED }
            else -> records
        }
    }
    val activeCount = records.count { it.status == DownloadRecord.STATUS_RUNNING || it.status == DownloadRecord.STATUS_QUEUED }
    val doneCount = records.count { it.status == DownloadRecord.STATUS_DONE }
    val failedCount = records.count { it.status == DownloadRecord.STATUS_FAILED }

    Column(Modifier.fillMaxSize()) {
        TopBarTitle(
            title = "Ä°ndirilenler",
            actions = {
                if (doneCount > 0) {
                    SecondaryButton(text = "ZIP", icon = AppIcons.Download, onClick = {
                        zipBusy = true
                        scope.launch {
                            val zipResult = com.makay.save.worker.ZipAssistant.archiveDone(context, vm.downloadsRepo)
                            zipBusy = false
                            AppNotice.show(zipResult.message)
                        }
                    })
                    SecondaryButton(text = "Temizle", icon = AppIcons.Delete, onClick = { vm.clearCompleted() })
                }
            }
        )
        RoundedCard(
            modifier = Modifier.padding(horizontal = 16.dp),
            contentPadding = PaddingValues(14.dp),
            onClick = { openFolder(context, settings.subFolder, logger = { AppNotice.show(it) }) }
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(AppIcons.FolderOpen, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("KayÄ±t klasÃ¶rÃ¼", fontWeight = FontWeight.SemiBold)
                    Text(
                        "Pictures/${settings.subFolder} Â· Movies/${settings.subFolder} Â· Music/${settings.subFolder}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2
                    )
                }
                Text("AÃ§", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(10.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item { Pill(text = "Tümü (${records.size})", selected = filter == "all", onClick = { filter = "all" }) }
            item { Pill(text = "İndiriliyor ($activeCount)", selected = filter == DownloadRecord.STATUS_RUNNING, onClick = { filter = DownloadRecord.STATUS_RUNNING }) }
            item { Pill(text = "Tamamlandı ($doneCount)", selected = filter == DownloadRecord.STATUS_DONE, onClick = { filter = DownloadRecord.STATUS_DONE }) }
            item { Pill(text = "Başarısız ($failedCount)", selected = filter == DownloadRecord.STATUS_FAILED, onClick = { filter = DownloadRecord.STATUS_FAILED }) }
        }
        Spacer(Modifier.height(8.dp))

        if (recordIdsIsEmpty(filtered)) {
            EmptyState(
                icon = AppIcons.Download,
                title = "HenÃ¼z indirilen medya yok",
                subtitle = "Ana sayfadan bir baÄŸlantÄ± Ã§Ã¶zÃ¼p medya seÃ§in; indirilenler burada listelenir."
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filtered, key = { it.id }) { record ->
                    DownloadRow(
                        record = record,
                        activeProgress = active[record.id]?.progress ?: record.progress,
                        onCancel = { vm.cancelDownload(record.id) },
                        onRetry = { vm.retryDownload(record) },
                        onRemove = { vm.removeDownload(record.id) },
                        onOpen = { openDownloaded(context, record, logger = { AppNotice.show(it) }) }
                    )
                }
                item { Spacer(Modifier.height(72.dp)) }
            }
        }
    }
}

private fun recordIdsIsEmpty(list: List<DownloadRecord>): Boolean = list.isEmpty()

@Composable
private fun DownloadRow(
    record: DownloadRecord,
    activeProgress: Int,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onRemove: () -> Unit,
    onOpen: () -> Unit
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
                // KÃ¼Ã§Ã¼k Ã¶nizleme (fotoÄŸraf ise)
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
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Text(
                            when {
                                record.type == MediaType.VIDEO -> "â–¶"
                                record.type == MediaType.AUDIO -> "â™ª"
                                record.type == MediaType.GIF -> "GIF"
                                else -> "ğŸ–¼"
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
                                done -> "TamamlandÄ± Â· ${FormatUtils.bytes(record.sizeBytes)}"
                                running && record.status == DownloadRecord.STATUS_QUEUED -> "SÄ±rada bekliyorâ€¦"
                                running -> "Ä°ndiriliyor Â· %$progress"
                                record.status == DownloadRecord.STATUS_CANCELLED -> "Ä°ptal edildi"
                                else -> "Hata: ${record.error?.take(60) ?: "bilinmiyor"}"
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
                    running -> IconButtonCompact(AppIcons.Cancel, "Ä°ptal", onCancel, MaterialTheme.colorScheme.error)
                    done -> IconButtonCompact(AppIcons.CheckCircle, "AÃ§", onOpen, MaterialTheme.colorScheme.secondary)
                    else -> {
                        IconButtonCompact(AppIcons.Refresh, "Tekrar dene", onRetry, MaterialTheme.colorScheme.primary)
                        IconButtonCompact(AppIcons.Delete, "Sil", onRemove, MaterialTheme.colorScheme.onSurfaceVariant)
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

/** Ä°ndirilen medyayÄ± sistem gÃ¶rÃ¼ntÃ¼leyicisi ile aÃ§ar. */
fun openDownloaded(context: Context, record: DownloadRecord, logger: (String) -> Unit) {
    val path = record.localPath
    if (path.isNullOrBlank()) {
        logger("Dosya yolu kayÄ±tlÄ± deÄŸil")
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
        // Eski yollarÄ± doÄŸrudan dosya URI'sine Ã§evirmeyi dene
        if (path.startsWith("/")) {
            val file = java.io.File(path)
            if (!file.exists()) {
                logger("Dosya bulunamadÄ±: $path")
                return
            }
            uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
        } else {
            // MediaStore gÃ¶reli yol: .../MakaySave/ad.ext â†’ gÃ¶rÃ¼ntÃ¼leyiciye iÃ§erik URI'si gerekir.
            // Bu durumda MediaStore'dan isimle ara
            val found = findMediaStoreUri(context, file = java.io.File(path).name, type = record.type)
            if (found == null) {
                logger("Dosya aÃ§Ä±lamadÄ±")
                return
            }
            uri = found
        }
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "AÃ§"))
    }.onFailure { logger("AÃ§Ä±lamadÄ±: ${it.message}") }
}

/** MediaStore koleksiyonunda dosya adÄ±na gÃ¶re iÃ§erik URI'si arar. */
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

/** KayÄ±t klasÃ¶rÃ¼nÃ¼ sistem dosya yÃ¶neticisinde aÃ§ar. */
fun openFolder(context: Context, folder: String, logger: (String) -> Unit) {
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            val uri = Uri.parse("content://com.android.externalstorage.documents/document/primary%3APictures%2F${Uri.encode(folder)}")
            setDataAndType(uri, "resource/folder")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "KlasÃ¶rÃ¼ aÃ§"))
    }.onFailure {
        // Alternatif: Pictures dizinini galeride aÃ§
        runCatching {
            val uri = android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { e -> logger("KlasÃ¶r aÃ§Ä±lamadÄ±: ${e.message}") }
    }
}




