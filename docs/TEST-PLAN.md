# MakaySave — Test ve Kontrol Planı

Sürüm: v1.0.33 · Tarih: 2026-12-21

Bu belge, otomatik doğrulamalar ve cihaz üzerinde yapılacak manuel test adımlarını içerir.
Her maddeyi cihazda işaretleyin; başarısız olanlar için **Teşhis → Paylaş** raporunu ekleyin.

## 1. Otomatik doğrulamalar (CI + yerel)

| Kontrol | Komut | Son durum |
|---|---|---|
| Birim testleri (215) | `gradlew testDebugUnitTest` | ✅ 215 / 0 hata |
| Kapsam raporu | `gradlew jacocoTestReport` | ✅ üretiliyor (~%21 satır; UI/Android sınıfları hariç mantık katmanı yüksek) |
| Lint kapısı | `gradlew lintDebug` | ✅ 0 hata / baseline dışı 0 yeni uyarı |
| R8 küçültme | `gradlew minifyReleaseWithR8` | ✅ CI'da doğrulanıyor |
| Release APK + SHA-256 | `APK-Hazirla.bat` | ✅ v1.0.33, imzalı, SHA eşleşti |
| CI | GitHub Actions | ✅ main yeşil |
| Emülatör cihaz testi | `gh workflow run ci.yml` (workflow_dispatch) | İsteğe bağlı (manuel) |

## 2. Kurulum & temel akış

- [ ] `APK/MakaySave_v1.0.33.apk` cihaza kurulur (üzerine güncelleme).
- [ ] Uygulama açılır; Ana Sayfa sade görünür (başlık → yapıştır/çöz kartı → son bağlantılar).
- [ ] Android 13+ bildirim izni sorulur; reddedilirse Ayarlar'da "Bildirimler kapalı" kartı çıkar.

## 3. Hesap girişi

- [ ] Hesaplar → Instagram → Bağlan → sade giriş formu açılır.
- [ ] **Google Şifreler'den doldur**: Instagram kayıtlı hesabı önerilir (Gmail/WhatsApp değil);
      alanlar dolar, "Giriş yap" ile oturum açılır.
- [ ] Başarılı girişte "Hesap bağlandı" bildirimi ve listede **● Bağlı** görünür.
- [ ] 2FA açıksa doğrulama kodu adımı gelir.
- [ ] "WebView ile giriş dene" ikincil yol (cihazda siyah ekran olabileceği not edilir).
- [ ] Hesaplar → başka platformlar (TikTok/Facebook/X) için giriş/oturum durumu.

## 4. Instagram — çözümleme & indirme

- [ ] **Tek fotoğraf** gönderisi: Bağlantıyı çöz → 1 medya → indir → Galeri'de görünür.
- [ ] **Carousel (çoklu foto + video)**: örn. `DhDhSKbDZNc` → tüm slaytlar listelenir
      (kartlarda "▶ Video" / "🖼 Fotoğraf" rozetleri), "Seçilenleri İndir" veya "Tümü" →
      fotoğraflar `Pictures/MakaySave`, videolar `Movies/MakaySave` klasörüne **eksiksiz** iner.
- [ ] Aynı açıklamalı slaytlar `_1`, `_2` … sıra ekiyle benzersiz ad alır; dosya çakışması olmaz.
- [ ] **Video kalite seçici**: "N kalite ▾" menüsünden 480p/720p/1080p seçimi çalışır.
- [ ] **HLS video** (varsa): m3u8 segmentleri tek MP4 olarak birleşir.
- [ ] İndirme sırasında duraklat/iptal/tekrar dene; uygulama kapatılıp açıldığında yarım
      indirme **kaldığı yerden** devam eder (`.part` + Range).
- [ ] **Büyük video** (>4 MB): 4 paralel parça ile iner (indirme başarısız olursa tek akışa düşer).
- [ ] Otomatik panoda yapıştırma: Instagram'dan link kopyala → uygulamaya dönünce otomatik çözülür.
- [ ] Son bağlantılar: eski bir kayda dokununca yeniden çözülür ve indirilebilir.

## 5. Instagram — galeri & indirilenler

- [ ] Galeri: platform/tür filtreleri, yenileme, öğeye tıklayınca sistem görüntüleyicisi.
- [ ] Galeri → **Seç** → çoklu seçim → **Sil** → onay → öğeler silinir, liste yenilenir,
      "N medya silindi" bildirimi.
- [ ] İndirilenler: filtreler (Tümü/İndiriliyor/Tamamlandı/Başarısız), ZIP arşivi, "Klasörü aç".
- [ ] **Çift indirme engeli**: aynı gönderi tekrar indirilmek istendiğinde "zaten indirildi" bilgisi.
- [ ] Wifi-only ayarı: mobil veride kuyruk beklemede kalır; Wi-Fi gelince devam eder.

## 6. Diğer platformlar

Her platform için: bağlantı yapıştır → çöz → medya listesi → indir → galeride doğrula.

- [ ] **TikTok**: video (bitrate varyantları), çoklu foto (imagePost), kısa link (`vm.tiktok.com`).
- [ ] **YouTube** (K1): video **sesiyle birlikte** iner (video+ses mux); 1080p/720p seçimi;
      ses dosyası ayrı listelenir; oynatma listesi (`playlist?list=`) → video listesi;
      kanal (`/@handle`) → video listesi; öğeye tıkla → doğrudan çözülür.
- [ ] **X (Twitter)** (Y1): 4 fotoğraflı gönderi → 4 fotoğraf (kapak/video karesi foto sanılmaz);
      video → en yüksek çözünürlük/bitrate; giriş duvarı → "giriş gerekiyor" teşhisi.
- [ ] **Facebook** (Y2): video (HD/SD), çoklu foto; avatar/kapak/önizleme görselleri inmez.
- [ ] **Pinterest** (O1/O2): video (mp4 veya HLS m3u8), tek pin görseli `originals` kalitesinde,
      çoklu görsel/idea pin birden çok fotoğraf.
- [ ] **Reddit** (K2/O6): video **sesiyle** iner (HLS), galeri görselleri, hata durumunda teşhis.
- [ ] **Threads** (O3): video/foto gömülü JSON'dan çözülür; giriş duvarı teşhisi.
- [ ] **LinkedIn**: giriş duvarı → LOGIN_REQUIRED mesajı; açık gönderi medyası.
- [ ] **Snapchat** (O10): "oturumla erişilebilir" net mesajı (yanıltıcı "medya yok" değil).
- [ ] **Genel web** (D4): og:video/og:image; DOM yedeğinde küçük/avatar/logo görseller elenir,
      srcset'te en büyük görsel seçilir.

## 7. Teşhis & hata raporu

- [ ] Giriş formu sağ üst **Teşhis** → rapor görüntülenir → **Paylaş** metin paylaşımı açar.
- [ ] Bağlantı Sonucu üst çubuk **⚠ Teşhis** aynı diyaloğu açar.
- [ ] Ayarlar → **Teşhis ve hata raporu** → görüntüle/paylaş.
- [ ] Raporda: sürüm, cihaz, WebView sürümü, platform oturum durumları (bağlı/ayrı),
      Instagram UA, indirme sayaçları, **son çözümleme özeti** (platform/tür/medya sayısı/
      teşhis/oturum bağlı), günlükler.
- [ ] Gizlilik: `sessionid`/`auth_token` değerleri `***` maskeli; URL'ler host'a kısaltılmış.
- [ ] Uygulama yeniden başlatıldıktan sonra da önceki günlükler raporda görünür (`makay_log.txt`).

## 8. Arayüz, gezinme, ayarlar

- [ ] Sekmeler: Ana Sayfa / Hesaplar / Galeri / İndirilenler / Ayarlar.
- [ ] Hesaplar/Galeri/İndirilenler/Ayarlar'da **geri tuşu veya başlıktaki geri oku** →
      önceki sekmeye, geçmiş yoksa Ana Sayfa'ya döner (uygulamadan çıkmaz).
- [ ] Tema: Sistem / Açık / Koyu anında değişir; koyu temada giriş WebView'ı siyah kalmaz.
- [ ] Dil: TR / EN değişimi tüm ekranlara yansır.
- [ ] PIN + biyometrik kilit; arka plan sonrası yeniden kilitlenme.
- [ ] Tablet/yatay düzende Bağlantı Sonucu kartları ızgarada.
- [ ] Gizlilik/koşullar ekranı, Hakkında, hata raporu.

## 9. OTA & yayın

- [ ] Ayarlar → Güncelleme kontrol et → "Uygulama güncel" (veya yeni sürüm diyaloğu).
- [ ] Release notlarında `[ZORUNLU]` varsa güncelleme diyaloğu kapatılamaz.
- [ ] Yeni sürümde APK indirme → SHA-256/imza/versionCode doğrulaması → kurulum.

## 10. Regresyon senaryoları (önceki hatalar)

- [ ] Instagram logosu/avatarı medya olarak inmez.
- [ ] Giriş sonrası oturum "Bağlı" kalır; uygulama yeniden açılışında korunur.
- [ ] Carousel'de 11 seçim → 11 dosya.
- [ ] Bağlantı sonu `==`, `?igsh=...`, `img_index=2` gibi ekler temizlenir.
- [ ] Gizli tarayıcıda medya yoksa "medya toplanamadı" açık mesajı.
- [ ] İndirme sırasında HTML giriş sayfası dönerse "web sayfası döndü" doğrulama hatası.

## Sonuç kaydı

| Tarih | Cihaz / Android / WebView | Test eden | Sonuç | Notlar |
|---|---|---|---|---|
| | | | | |
