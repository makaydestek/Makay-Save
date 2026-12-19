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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.makay.save.data.model.SocialPlatform
import com.makay.save.net.Http
import com.makay.save.util.FormatUtils
import java.util.Locale

/** Geçmiş ekranı: çözülen bağlantılar, arama ve tekrar açma. */
@Composable
fun HistoryScreen(
    vm: SaveViewModel,
    onBack: () -> Unit,
    onOpenLink: (url: String) -> Unit
) {
    val history by vm.history.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    val filtered = remember(history, query) {
        val q = query.trim().lowercase(Locale.getDefault())
        if (q.isEmpty()) history
        else history.filter {
            it.url.lowercase().contains(q) ||
                (it.title ?: "").lowercase().contains(q) ||
                SocialPlatform.fromId(it.platformId).displayName.lowercase().contains(q)
        }
    }
    val context = LocalContext.current

    Column(Modifier.fillMaxSize()) {
        TopBarTitle(
            title = tr("Geçmiş"),
            onBack = onBack,
            actions = {
                if (history.isNotEmpty()) {
                    SecondaryButton(text = loc("Temizle", "Clear"), icon = AppIcons.Delete, onClick = { vm.clearHistory() })
                }
            }
        )
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            placeholder = { Text(tr("Bağlantı, açıklama veya kullanıcı adı ara…")) },
            leadingIcon = { Icon(AppIcons.Search, contentDescription = tr("Ara")) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp)
        )
        Spacer(Modifier.height(8.dp))
        if (filtered.isEmpty()) {
            EmptyState(
                icon = AppIcons.History,
                title = if (history.isEmpty()) tr("Geçmiş boş") else tr("Eşleşen bağlantı yok"),
                subtitle = if (history.isEmpty()) tr("çözdüğünüz bağlantılar burada saklanır.") else null
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filtered, key = { it.id }) { record ->
                    val platform = SocialPlatform.fromId(record.platformId)
                    RoundedCard(onClick = { onOpenLink(record.url) }, contentPadding = PaddingValues(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(platform.accentColor).copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (record.thumbnailUrl != null) {
                                    AsyncImage(
                                        model = ImageRequest.Builder(context).data(record.thumbnailUrl)
                                            .addHeader("User-Agent", Http.MOBILE_UA)
                                            .crossfade(true).build(),
                                        contentDescription = tr("Önizleme"),
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Text(platform.emoji, style = MaterialTheme.typography.titleLarge)
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    record.title?.takeIf { it.isNotBlank() } ?: record.url,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    loc("${platform.displayName} · ${record.kind.lowercase()} · ${record.mediaCount} medya", "${platform.displayName} · ${record.kind.lowercase()} · ${record.mediaCount} media"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                                Text(
                                    FormatUtils.relativeTime(record.timestamp),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { vm.removeHistory(record.id) }) {
                                Icon(AppIcons.Delete, contentDescription = loc("Sil", "Delete"), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}

