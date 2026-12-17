package com.makay.save.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.makay.save.util.ProManager

/** Pro ekranı: kapı açıksa kod girişi, kapalıysa her şeyin ücretsiz olduğunu açıklar ve özellik listesi gösterir. */
@Composable
fun ProScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var code by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    val unlocked = ProManager.isPro(context)
    val gating = ProManager.isGatingEnabled()

    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { TopBarTitle("MakaySave Pro", onBack = onBack) }
        item {
            RoundedCard(contentPadding = PaddingValues(16.dp)) {
                Column {
                    Text("✨ Pro özellikler", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (!gating) "Pro kapısı şu anda kapalı — tüm özellikler ücretsiz."
                        else if (unlocked) "Pro etkin — teşekkürler!"
                        else "Kodunuzu girerek Pro özellikleri açabilirsiniz.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    listOf(
                        "Toplu ZIP arşivi ile tüm indirilenleri tek dosyada saklama",
                        "Yüksek kalite varyant önceliği (en yüksek çözünürlük)",
                        "Sınırsız eşzamanlı indirme (6'ya kadar)",
                        "Gelecek: bulut yedekleme ve otomatik katalog senkronu"
                    ).forEach { line ->
                        Text("• $line", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 2.dp))
                    }
                }
            }
        }
        if (gating && !unlocked) {
            item {
                RoundedCard(contentPadding = PaddingValues(16.dp)) {
                    Column {
                        Text("Pro kodu", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = code,
                            onValueChange = { code = it.uppercase() },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            placeholder = { Text("PRO-XXXX-XXXX") }
                        )
                        Spacer(Modifier.height(10.dp))
                        PrimaryButton(
                            text = if (unlocked) "Açıldı" else "Kodu Doğrula",
                            enabled = code.isNotBlank() && !unlocked,
                            onClick = {
                                if (ProManager.unlock(context, code)) {
                                    message = "Pro etkinleştirildi"
                                } else {
                                    message = "Kod geçersiz"
                                }
                            }
                        )
                        if (message != null) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                message!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (message!!.contains("etkin")) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }
        item {
            RoundedCard(contentPadding = PaddingValues(16.dp)) {
                Column {
                    Text("Açık kaynak ve ücretsiz", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "MakaySave, Makay ekosistemi içinde geliştirilen ücretsiz bir araçtır. Destek olmak için proje deposuna yıldız verebilir veya hata bildirebilirsiniz.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
