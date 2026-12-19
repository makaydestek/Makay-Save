# Mağaza Yayın Kontrol Listesi (Google Play)

Bu belge MakaySave'in Google Play'e yüklenmesi için gereken adımları ve mevcut durumu özetler.

## Mevcut durum

| Öğe | Durum |
|---|---|
| İmzalı release APK + SHA-256 | ✅ `APK-Hazirla.bat` / `publishReleaseApk` |
| Gizlilik politikası (metin) | ✅ `PRIVACY.md` (harici URL olarak yayımlanmalı) |
| Lisans metni | ✅ `LICENSE` (tescilli freeware) |
| Üçüncü taraf bildirimleri | ✅ `THIRD_PARTY_NOTICES.md` |
| Uygulama ikonu, TV banner | ✅ `mipmap/ic_launcher`, `drawable/tv_banner` |
| Kaynak kod | ✅ GitHub (makaydestek/Makay-Save) |
| AAB paketi | ❌ Henüz yok — Play için `bundleRelease` gerekli |
| Mağaza görselleri (ekran görüntüsü, tanıtım) | ❌ Hazırlanmalı |
| Harici gizlilik politikası URL'si | ❌ GitHub Pages / basit site olarak yayımlanmalı |
| Data Safety formu | ❌ Play Console'da doldurulmalı |

## Play Console Data Safety özeti (uygulamayla uyumlu)

- Veri toplama: **Yok** (sunucu iletişimi yok; oturum çerezleri yalnızca cihazda şifreli).
- Veri paylaşımı: **Yok**.
- Veriler şifreli olarak taşınıyor: Evet (HTTPS-only, `network_security_config`).
- Kullanıcı verilerini silebilir: Evet (Ayarlar → Tüm oturumları sil / Geçmişi temizle).
- Bağımsız güvenlik incelemesi: Yok.

## Dikkat edilecek politika noktaları

1. **`REQUEST_INSTALL_PACKAGES` izni** Play'de kısıtlıdır (yalnızca uygulama güncelleme / mağaza
   dışı kurulum gerekçesiyle verilir). Play dağıtımı hedefleniyorsa OTA yerine Play In-App Updates
   kullanılması veya bu iznin gerekçesinin Play Console'da açıklanması gerekir.
2. **Platform içerikleri:** Uygulama sosyal medya platformlarından içerik indirir. Play politikası
   gereği kullanıcıya telif hakkı ve platform hizmet şartları uyarısı gösterilir (yasal ekran +
   README). Platform marka adları/neticeleriyle bağlantı olmadığı belirtilir.
3. **Hedef API 36**, `minSdk 26` — Play gereksinimlerine uygundur.
4. **Yedekleme:** `allowBackup=false`, oturum çerezleri Android Keystore ile şifrelidir.
5. **Ağ güvenliği:** `usesCleartextTraffic=false` + HTTPS-only `network_security_config`.
6. **App Links (`autoVerify=false`):** Intent filtreleri instagram.com/tiktok.com gibi üçüncü taraf alan adlarını hedefler; bu alan adlarında `assetlinks.json` barındırılamadığı için otomatik doğrulama kapalıdır. Uygulama yalnızca kullanıcı "MakaySave ile aç" seçtiğinde bağlantıları alır. Kendi alan adınız olursa `/.well-known/assetlinks.json` yayımlanıp `autoVerify="true"` yapılabilir.

## Mağaza metni

Hazır TR/EN açıklamalar ve sürüm notu şablonu: `docs/STORE-LISTING.md`. Zorunlu güncelleme işareti için release notlarına `[ZORUNLU]` eklenir.

## Yayın adımları

1. `PRIVACY.md` içeriğini herkese açık bir URL'de yayımlayın (ör. GitHub Pages).
2. `./gradlew bundleRelease` ile AAB üretin (üretim keystore gerekli — `local.properties`).
3. Play Console → Uygulama oluştur → AAB yükleyin.
4. Mağaza girişi: kısa açıklama, tam açıklama, ekran görüntüleri, 512×512 ikon, 1024×500 tanıtım görseli.
5. Data Safety formunu yukarıdaki özete göre doldurun.
6. İçerik derecelendirme anketini tamamlayın (13+ önerilir).
7. İncelemeye gönderin.

## Yerel yayın (mevcut akış)

`APK-Hazirla.bat /nopause` → sürümü artırır, imzalı APK + SHA-256 üretir, commit + push eder,
GitHub Release oluşturur, eski release/tag'leri temizler. OTA bu release'ten beslenir.
