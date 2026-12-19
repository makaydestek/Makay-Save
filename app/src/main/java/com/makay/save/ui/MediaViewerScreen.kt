package com.makay.save.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem as ExoMediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.makay.save.data.model.MediaItem
import com.makay.save.data.model.MediaType
import com.makay.save.net.Http

/**
 * Tek medya önizleme: fotoğraflar için yakınlaştırılabilir AsyncImage, videolar için ExoPlayer.
 * Alt çubukta kalite varyantları arasında geçiş ve anında indirme eylemi.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun MediaViewerScreen(
    vm: SaveViewModel,
    item: MediaItem,
    sourceUrl: String,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val variants = remember(item) { item.allVariants }
    var selectedVariant by remember(item) { mutableIntStateOf(0) }
    val current = variants.getOrElse(selectedVariant) { variants.first() }
    val resolveState by vm.resolve.collectAsStateWithLifecycle()

    var player: ExoPlayer? = null
    DisposableEffect(item, selectedVariant) {
        if (item.type == MediaType.VIDEO) {
            player = ExoPlayer.Builder(context).build().apply {
                setMediaItem(
                    ExoMediaItem.Builder()
                        .setUri(current.url)
                        .setMediaId(item.id)
                        .build()
                )
                prepare()
                playWhenReady = true
                repeatMode = Player.REPEAT_MODE_ONE
            }
        }
        onDispose {
            runCatching { player?.release() }
            player = null
        }
    }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        // Üst çubuk
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            androidx.compose.material3.IconButton(onClick = onBack) {
                androidx.compose.material3.Icon(AppIcons.ArrowBack, contentDescription = loc("Geri", "Back"), tint = Color.White)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    item.caption?.takeIf { it.isNotBlank() } ?: "${item.platform.displayName} · ${item.type.name.lowercase()}",
                    color = Color.White,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (item.username != null) {
                    Text(
                        "@${item.username}",
                        color = Color.White.copy(alpha = 0.7f),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        }

        // Önizleme alanı
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            when (item.type) {
                MediaType.PHOTO, MediaType.GIF -> {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(current.url)
                            .addHeader("User-Agent", Http.MOBILE_UA)
                            .addHeader("Referer", item.permalink ?: item.platform.webOrigin)
                            .crossfade(true)
                            .build(),
                        contentDescription = item.caption,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                MediaType.VIDEO -> {
                    val exo = player
                    if (exo != null) {
                        AndroidView(
                            factory = { ctx ->
                                PlayerView(ctx).apply {
                                    this.player = exo
                                    useController = true
                                    keepScreenOn = true
                                    setShowNextButton(false)
                                    setShowPreviousButton(false)
                                }
                            },
                            update = { view -> view.player = exo },
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Text(tr("Video yükleniyor…"), color = Color.White.copy(alpha = 0.7f))
                    }
                }
                MediaType.AUDIO -> {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("♪", fontSize = MaterialTheme.typography.displayMedium.fontSize, color = Color.White)
                        Spacer(Modifier.height(8.dp))
                        Text(item.caption ?: tr("Ses dosyası"), color = Color.White)
                    }
                    val exo = player
                    if (exo == null && item.type == MediaType.AUDIO) {
                        // Ses için de motor kurulabilir; basit tutmak için başarısızsa indirme önerilir
                    }
                }
            }
        }

        // Alt bilgi / varyant / indirme
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            if (variants.size > 1) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    variants.forEachIndexed { index, variant ->
                        Pill(
                            text = variant.quality.ifBlank { "V${index + 1}" },
                            selected = selectedVariant == index,
                            onClick = { selectedVariant = index }
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PrimaryButton(
                    text = loc("Bu medyayı indir", "Download this media"),
                    icon = AppIcons.Download,
                    onClick = {
                        val record = com.makay.save.data.model.DownloadRecord.newFor(
                            item.copy(url = current.url, type = current.type), sourceUrl
                        )
                        vm.engine.enqueue(listOf(record))
                        AppNotice.show(tr("İndirme başlatıldı"))
                    },
                    modifier = Modifier.weight(1f)
                )
                SecondaryButton(text = loc("Hepsini indir", "Download all"), onClick = { vm.downloadSelected(all = false) })
            }
            if (resolveState.infoMessage != null) {
                Spacer(Modifier.height(6.dp))
                Text(resolveState.infoMessage!!, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
