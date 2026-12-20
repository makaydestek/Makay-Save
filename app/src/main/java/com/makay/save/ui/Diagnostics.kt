package com.makay.save.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.makay.save.util.SupportBundle

/**
 * Teşhis / hata raporu diyaloğu: cihaz + oturum + son çözümleme + günlük kayıtlarını gösterir,
 * "Paylaş" ile metin olarak dışa aktarır. Giriş formu, Bağlantı Sonucu ve Ayarlar'dan açılır.
 */
@Composable
fun DiagnosticsDialog(
    onDismiss: () -> Unit,
    extra: String = "",
    title: String? = null
) {
    val context = LocalContext.current
    val report = remember(extra) { SupportBundle.build(context, extra) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title ?: loc("Teşhis ve hata raporu", "Diagnostics & error report")) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(report, style = MaterialTheme.typography.labelSmall)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                runCatching { context.startActivity(SupportBundle.shareIntent(context, report)) }
            }) { Text(loc("Paylaş", "Share")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr("Kapat")) }
        }
    )
}
