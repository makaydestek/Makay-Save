# MakaySave

Sosyal medya kaydedici (Android). Instagram, TikTok, Facebook, X (Twitter), YouTube, Pinterest,
Threads, Reddit, LinkedIn, Snapchat ve diğer web sayfalarındaki **fotoğraf, video, GIF ve sesleri**
cihaza indirir. Bağlantı yapıştırma, hesapla giriş (gizli tarayıcı), profil listeleme, toplu seçim,
kalite varyantları ve arka plan indirme kuyruğu içerir.

> MakaySave; Instagram, TikTok, Facebook, X, YouTube, Pinterest, Threads, Reddit, LinkedIn,
> Snapchat ve diğer platformlara bağlı değildir. Yalnızca kendi hesabınızdaki ve telif hakkına
> saygı gösterdiğiniz içerikleri indirin.

## Mimari (özet)

| Katman | Konum | Rol |
|---|---|---|
| UI | `ui/` | Jetpack Compose; `AppNavigator` back stack, 5 sekme + detay ekranları; `L10n`/`LangKeys` ile TR/EN metinler |
| Çözümleme | `util/LinkUtils.kt`, `data/model/SocialPlatform.kt` | Paylaşılan metinden URL ayıklama, platform/tür/kullanıcı adı çözme |
| Ayrıştırma | `parser/` | Hızlı yol: HTTP + gömülü JSON/meta etiketleri (`Parsers.kt`) · Yedek: gizli WebView JS çıkarıcısı (`MediaExtractorJs.kt`) |
| Ağ | `net/Http.kt` | OkHttp istemcisi, platform bazlı çerez kavanozu (`MemoryCookieJar`), oturum çerezlerinin şifreli kalıcılığı (`SessionStore`) |
| İndirme | `worker/DownloadManagerEngine.kt` | Eşzamanlılık sınırı, iptal, 3 denemeli tekrar, Wi-Fi kontrolü, yüzde ilerleme |
| Depolama | `util/MediaStoreSaver.kt` | MediaStore (Android 10+) / doğrudan klasör (Android 9–) kaydı; Pictures, Movies, Music altına `MakaySave` klasörü |
| Kalıcılık | `data/AppSettingsStore.kt` | JSON dosya deposu (indirme geçmişi, bağlantı geçmişi) + şifreli ayarlar |
| Güvenlik | `security/SecureStorage.kt` | Android Keystore ile şifreli tercihler (oturum çerezleri dahil) |
| Güncelleme | `update/` | GitHub Releases OTA: URL allowlist → yönlendirme → SHA-256 → paket → versionCode → imza (MakayCleaner ile aynı akış) |

**Teknik:** Kotlin, Compose Material3, minSdk 26, targetSdk 36, AGP 8.7.3, Gradle 8.9,
OkHttp 4.12, Jsoup 1.18, Coil 2.7, Media3 ExoPlayer 1.5.1, Gson 2.10.1, security-crypto 1.1.0.

## Kullanıcı akışı

1. **Ana Sayfa** — Bağlantıyı yapıştır (veya paylaş menüsünden/bağlantıya tıklayarak uygulamayı aç).
   Kaliteli platform rozeti ve öneri görünür. “Bağlantıyı Çöz”e bas.
2. **Bağlantı Sonucu** — Bulunan medya kartları (önizleme, tür, kalite sayısı, kullanıcı adı).
   Tür filtreleri, “Tümünü seç”, tek tek seçme, **Önizle** (tam ekran görüntüleyici + video oynatıcı).
   “Seçilenleri İndir” ya da “Tümü”.
3. **Hesaplar** — Platform kartındaki “Bağlan” gömülü tarayıcıda platformun gerçek giriş sayfasını
   açar. Girişten sonra “Hazırım”a dokunulur; oturum çerezleri şifreli olarak saklanır.
   Profil bağlantısı yapıştırılıp gizli tarayıcıda açılarak hesaptaki gönderiler/Reels bağlantıları
   toplanabilir; sonsuz kaydırma ile “daha fazla yükle” desteklenir.
4. **İndirilenler** — Aktif, tamamlanan ve hatalı kayıtlar; iptal, tekrar dene, aç, sil,
   “Tamamlananları temizle”, kayıt klasörünü aç. Aktif indirme sırasında ön plan bildirimi görünür.
5. **Ayarlar** — Kayıt klasörü adı, yalnızca Wi-Fi, eşzamanlı indirme (1–6), kalite (en yüksek/orta/düşük),
   pano otomatik algılama, orijinal dosya adı, medya bilgileri, oturum/geçmiş temizleme, hakkında.

## Ayrıştırma stratejisi

- **Hızlı yol:** Sayfa kaynağı HTTP ile alınır; gömülü JSON (`shortcode_media`, `__DEFAULT_SCOPE__`,
  `video_info`, `adaptiveFormats`, Reddit `.json`, og etiketleri…) ayrıştırılır. Carousel, çoklu
  kalite varyantları ve video+görsel kombinasyonları desteklenir.
- **Yedek yol (gizli WebView):** Hızlı yol giriş duvarıyla karşılaşırsa veya boş dönerse gizli tarayıcı
  açılır. Sayfa yüklendikten sonra çalışan JS çıkarıcı; meta etiketleri, DOM (`video`, `img`, `srcset`),
  `PerformanceResourceTiming` kaynakları ve gömülü JSON’dan medyayı toplar. Profil sayfalarında
  `a[href]` üzerinden gönderi/Reels bağlantılarını toplar ve sonsuz kaydırma sonrası yeniden taranır.
- **Güvenilirlik notu:** Platform arayüzleri değiştikçe HTML/JSON alan adları değişebilir; bu durumda
  WebView yolu devreye girer, bu yüzden iki yol birlikte korunur.

## Güvenlik notları

- Şifreler uygulamada saklanmaz. Oturum çerezleri Android Keystore (AES-256-GCM, EncryptedSharedPreferences)
  ile şifrelenir; cihaz dışına çıkmaz, üçüncü taraf API kullanılmaz.
- Keystore açılamazsa düz tercih dosyasına düşülür (`SecureStorage.isEncryptionAvailable=false`).
- İndirme URL’leri yalnızca kullanıcının eylemiyle kuyruğa girer; otomatik arka plan çözümlemesi yoktur.
- `allowBackup=false` — indirme geçmişi ve ayarlar sistem yedeğine dahil edilmez.

## İzinler

- `INTERNET`, `ACCESS_NETWORK_STATE` — çözümleme ve indirme
- `WRITE_EXTERNAL_STORAGE` (yalnızca Android 9 ve altı) — doğrudan klasöre kayıt
- `POST_NOTIFICATIONS` — indirme bildirimleri (isteğe bağlı)
- `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC` — aktif indirme sırasında ön plan servisi

## Otomatik güncelleme (OTA)

MakayCleaner ile aynı güncelleme altyapısı kullanılır:

1. Her uygulama açılışında GitHub `releases/latest` kontrol edilir (`makaydestek/Makay-Save`).
2. Yeni sürüm varsa: **bildirim** + **diyalog** (Güncelle / Ertele).
3. Güncelle → APK + `.sha256` indirilir; her yönlendirme adımı allowlist ile doğrulanır, boyut sınırı
   uygulanır, **SHA-256 → paket adı → versionCode → imza** kontrolü yapılır, kurulum açılır.
4. Ertele → bu oturumda diyalog kapanır; **Ayarlar → Güncelleme → Güncelleme kontrol et** ile
   tekrar kontrol edilebilir. İlk yayın için GitHub `releases/latest` henüz boşken kontrol
   "Henüz GitHub Release yok" mesajı ile bilgilendirir.
5. İmza uyuşmazlığında (`INSTALL_FAILED_UPDATE_INCOMPATIBLE`) kurulum iptal edilir; bu yüzden
   release APK'ları her zaman aynı üretim keystore'u ile imzalanmalıdır.

Yeni sürüm, `VERSION.txt`'nin artırılması ve `MakaySave_vX.Y.Z.apk` + `.apk.sha256` asset'lerinin
GitHub Release'e yüklenmesiyle yayınlanır (`APK-Hazirla.bat`).

## Makay Eko sistemi uyumu

- GitHub deposu: https://github.com/makaydestek/Makay-Save (uzak ad `origin`)
- BuildConfig: `UPDATE_GITHUB_OWNER=makaydestek`, `UPDATE_GITHUB_REPO=Makay-Save`
- `tool/git_commit.cmd` + `tool/git_identity.cmd` aynı desenle çalışır (global git config yazılmaz).

## Lisans modeli

MakaySave **tamamen ücretsizdir**; tüm özellikler (toplu ZIP, kalite varyantı, eşzamanlı indirme,
profil tarama, galeri, kilit vb.) herkese açıktır. Pro abonelik/kapı kodu **yoktur** ve ilerleyen
süreçte planlanacaktır — ileride eklenecek olsa bile kod tabanında hazır bir Pro kapısı bulunmaz
(eklenmesi gerekirse ayrı ve opt-in bir modül olarak yapılmalıdır).

## Derleme

```bat
gradlew assembleDebug      :: app\build\outputs\apk\debug\app-debug.apk
```

Release (üretim keystore zorunlu):

```bat
gradlew assembleRelease    :: APK\MakaySave_vX.Y.Z.apk + .sha256 + mapping
```

`local.properties` içinde `RELEASE_STORE_FILE`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_ALIAS`,
`RELEASE_KEY_PASSWORD` alanları doldurulmalıdır. Debug imzalı release yayını engellenir.

## Yayınlama

`APK-Hazirla.bat` tek komutla: açık değişiklikleri commit → `VERSION.txt` artır → `assembleRelease` →
`APK/MakaySave_vX.Y.Z.apk` + `.sha256` → commit + push → GitHub Release (varsa `gh`) → **eski
sürümleri sil** (MakayCleaner ile aynı mantık):

1. `gh api repos/<repo>/tags` ile tüm tag'ler toplanır.
2. `gh release list` → yeni `%TAG%` dışındaki her release `gh release delete <tag> --yes --cleanup-tag`
   ile silinir (asset'ler + tag birlikte).
3. Release'siz kalan tag'ler (`gh api -X DELETE .../git/refs/tags/<tag>`) ayrıca temizlenir.

Böylece GitHub'da her zaman **yalnızca en son sürüm** (release + tag + `APK/` klasörü) kalır.
`publishReleaseApk` görevi yalnızca paket üretildiyse çalışır; temizlik sırasında APK silinmez.

## Testler

```bat
gradlew testDebugUnitTest
```

215 birim testi: bağlantı ayrıştırma (`LinkUtilsTest`), platform ayrıştırıcıları gerçekçi HTML/JSON
örnekleriyle (`ParsersTest`), çoklu platform örnek sağlık kontrolü (`ParserDiagnosticsTest`),
ayrıştırma teşhisi (`ExtractionDiagnosticsTest`), JS çıkarıcı denetimleri (`WebExtractorScriptTest`),
Instagram logo/ikon filtreleri (`InstagramLogoFilterTest`), oturum çerezi tespiti
(`SessionAuthPolicyTest`), Range ile devam politikası ve `.part` deposu (`ResumePolicyTest`),
disk alanı kontrolü (`StoragePolicyTest`), çift indirme engeli (`DownloadDedupePolicyTest`),
profil tarama politikası (`ProfileScanPolicyTest`), JSON şema sürümleme (`JsonStoreSchemaTest`),
hata raporu maskeleme (`SupportBundleTest`), platform düzeltmeleri (`PlatformFixesTest`), kalan platform kalemleri (`RemainingFixesTest`), kayıt saklama (`DownloadRetentionPolicyTest`),
platform sağlığı (`PlatformHealthPolicyTest`), nihai boyut doğrulaması (`MediaContentValidatorTest`), ağ hata senaryoları (`NetworkErrorHandlingTest`),
paralel indirme + HLS (`ParallelAndHlsTest`), sayfalama imleci + oynatma listesi (`CursorAndPlaylistTest`),
giriş WebView kurtarma politikası (`LoginRecoveryPolicyTest`), yerel Instagram girişi (`InstagramNativeLoginTest`), oturumlu API çözümlemesi (`InstagramApiParseTest`),
indirme içerik doğrulaması
(`MediaContentValidatorTest`), indirme tekrar politikası (`DownloadRetryPolicyTest`),
adlandırma/biçim (`FormatUtilsTest`),
PIN/kilit politikası (`AppLockPolicyTest`), dil ve çeviri kapsamı (`LangTest`, `L10nCoverageTest`),
OTA bütünlük/SHA kapısı (`ApkIntegrityVerifierTest`, `AppUpdateShaGateTest`), gezinme yığını
(`AppNavigatorTest`). Cihaz testleri: `app/src/androidTest/.../AppContextInstrumentedTest.kt`
(`gradlew connectedDebugAndroidTest`).

## Geliştirme durumu

Tüm planlı aşamalar tamamlandı: otomatik güncelleme (GitHub Releases OTA), ayrıştırma teşhisi ve
canlı HTML test aracı, indirme güvenilirliği (oturumlu yeniden deneme + ağ izleyici + WorkManager
kuyruk devamı), uygulama içi medya galerisi, toplu ZIP arşivi (ilerleme bildirimli), otomatik
kaydırmalı profil tarama, WebView↔OkHttp çerez köprüsü (her sayfa yüklemesinde senkron),
Android TV D-pad odak modu, tam TR/EN arayüz (`L10n` tablosu + anında dil değişimi),
PIN/biyometrik uygulama kilidi, kullanım koşulları/gizlilik ekranı, GitHub Actions CI ve sürüm
disiplini (`VERSION.txt`, `CHANGELOG.md`, `APK-Hazirla.bat`). Uygulama tamamen ücretsizdir;
Pro özellik ileride ayrı bir planla ele alınacaktır.

### Yeni sürüm yayınlama

```bat
APK-Hazirla.bat /nopause
```

Sırasıyla: açık değişiklikleri commit → `VERSION.txt` artır → imzalı release APK derle
(`APK/MakaySave_vX.Y.Z.apk` + `.sha256` + mapping) → commit + `git push -u origin main` →
GitHub Release + APK/SHA yükle. Uygulama bir sonraki açılışta yeni sürümü bildirir; Ayarlar →
Güncelleme → "Güncelleme kontrol et" ile de kontrol edilir.

### CI

`.github/workflows/ci.yml` her push'ta `testDebugUnitTest`, `lintDebug`, `assembleDebug` ve
`compileReleaseKotlin` çalıştırır; test raporları ve debug APK artifact olarak yüklenir.
(Android SDK, ubuntu-runner imajında hazır bulunur; `gradlew` CRLF satır sonları CI'da düzeltilir.)
