package com.makay.save.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Lisans, kullanım koşulları ve platform bağımsızlığı bildirimi. */
@Composable
fun LegalScreen(onBack: () -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { TopBarTitle(tr("Kullanım Koşulları ve Gizlilik"), onBack = onBack) }

        item {
            RoundedCard(contentPadding = PaddingValues(16.dp)) {
                Column {
                    Text(loc("Platform bağımsızlığı", "Platform independence"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        tr("MakaySave; Instagram, TikTok, Facebook, X (Twitter), YouTube, Pinterest, Threads, Reddit, LinkedIn, Snapchat ve diğer sosyal medya platformlarına bağlı, ortaklık içinde ya da onlar tarafından onaylanmış bir uygulama değildir. Platform adları ve logoları ilgili sahiplerinin ticari markalarıdır."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            RoundedCard(contentPadding = PaddingValues(16.dp)) {
                Column {
                    Text(loc("Kullanım koşulları", "Terms of use"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    listOf(
                        tr("Yalnızca kendi hesabınızdaki veya indirme iznine sahip olduğunuz kamuya açık içerikleri kaydedin."),
                        tr("Telif hakkı, kişisel veri ve platform hizmet şartlarına uymak kullanıcının sorumluluğundadır."),
                        tr("Uygulama, içerikleri yalnızca kullanıcının bağlantı yapıştırması veya hesap bağlaması sonrası işler; arka planda otomatik içerik taraması yapmaz."),
                        tr("Kaydedilen içeriklerin üçüncü kişilerle paylaşılmasından veya yeniden yayınlanmasından geliştirici sorumlu değildir."),
                        tr("Platformlar hizmet şartlarını değiştirdiğinde bazı ayrıştırma yöntemleri çalışmayabilir; uygulama çökmez, hata mesajı gösterir.")
                    ).forEach { line ->
                        Text("• $line", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 2.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        item {
            RoundedCard(contentPadding = PaddingValues(16.dp)) {
                Column {
                    Text(loc("Gizlilik", "Privacy"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        tr("MakaySave hesap bilgilerinizi (kullanıcı adı/şifre) saklamaz. Giriş, uygulamanın içindeki gizli tarayıcıda platformun kendi sayfasında yapılır. Oturum çerezleri yalnızca cihazınızda Android Keystore ile şifrelenmiş olarak tutulur ve hiçbir sunucuya gönderilmez. İndirme geçmişi ve ayarlar cihazda kalır; Android yedeği devre dışıdır."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            RoundedCard(contentPadding = PaddingValues(16.dp)) {
                Column {
                    Text(loc("Açık kaynak ve lisanslar", "Open source & licenses"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        tr("Bu uygulama Jetpack Compose, AndroidX, OkHttp, Jsoup, Coil, Media3 ExoPlayer, Gson ve Android Keystore gibi açık kaynak kütüphaneleri kullanmaktadır. Kütüphaneler kendi lisanslarına (Apache 2.0, MIT, BSD) tabidir."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        tr("MakaySave, Makay ekosistemi içinde geliştirilen ücretsiz bir uygulamadır. Kaynak kodu GitHub üzerinde makaydestek/Makay-Save adresindedir."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
