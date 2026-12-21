# Değişiklik Günlüğü

Tüm önemli değişiklikler bu dosyada sürüm bazında listelenir.
Biçim: [Keep a Changelog](https://keepachangelog.com/tr/1.1.0/) · Sürümleme: SemVer (`VERSION.txt`).

## [1.0.34] - 2026-12-21

### Değişen
- **Ayarlar ekranı sadeleştirildi (Makay ekosistemi düzeni)**: Tek uzun kart yığını yerine büyük
  bölüm başlıkları ve gruplu kartlar: **Görünüm** (Tema Modu + Dil) → **İndirme** (klasör, kalite,
  Wi-Fi, eşzamanlılık, dosya adı, medya bilgisi) → **Uygulama** (pano, paylaşımdan otomatik indir)
  → **Gizlilik ve güvenlik** (PIN/biyometrik, oturum şifreleme, oturum/geçmiş silme) →
  **Güncelleme** → **ℹ️ Hakkında**.
- **Güncelleme ve Hakkında MakayCleaner ile aynı düzene getirildi**:
  - Güncelleme: tam genişlik mavi **"🔄 Güncelleme kontrol et"** düğmesi + durum mesajı
    (uzun açıklama metni kaldırıldı; güvenlik açıklaması yasal ekranda).
  - ℹ️ Hakkında: MakaySave başlığı, "Sürüm: x.y.z", ayraç, **Geliştirici** — "Bu uygulamanın
    tasarımı ve geliştirmesi Murat AKAY tarafından yapılmıştır.", ayraç, "© 2026 Tüm hakları
    saklıdır. Sideload / yerel dağıtım için hazırlanmıştır." (TR/EN).
  - Uzun yasal metinler Hakkında kartından çıkarıldı; "Kullanım koşulları ve gizlilik" ile
    "Teşhis ve hata raporu" tek kartta iki satır olarak düzenlendi.
- **"Bağlantı ile profil aç" Hesaplar'dan Ana Sayfa'ya taşındı**: Herkese açık profil/gönderi
  bağlantısını gizli tarayıcıda açma alanı artık Ana Sayfa'da (bağlantı yapıştır kartının hemen
  altında); Hesaplar sekmesi yalnızca hesap bağlama/oturum yönetimine odaklanır.

## [1.0.33] - 2026-12-21

### Düzeltilen — kalan platform kalemleri
- **O2 — Pinterest çoklu görsel / idea pin**: Sayfadaki tüm `i.pinimg.com` görselleri toplanır
  (`236x`/`474x`/`736x`/`564x` → `originals`), avatarlar elenir, en fazla 12 öğe listelenir.
- **O10 — Snapchat**: `og:` meta medya bulamadığında artık "medya bulunamadı" yerine
  `LOGIN_REQUIRED` + "Snapchat içerikleri yalnızca oturumla ve platform API'si üzerinden
  erişilebilir" mesajı verilir (yanıltıcı hata kaldırıldı).
- **D3 — TikTok teşhisi**: Özel hesap (`PRIVATE_ACCOUNT`), "something went wrong"/"couldn't
  load" (`NETWORK`) ve sayfa yapısı değişimi (beklenen JSON işaretleri yoksa `PARSE_FAILED` +
  günlükte "sayfa yapısı değişmiş olabilir" uyarısı) ayrıştırılır.
- **D4 — Generic DOM görsel yedeği**: `<img>` fallback'inde küçük görseller (`width/height`
  < 120), logo/ikon/avatar/placeholder URL'leri ve `data:` URL'leri elenir; `srcset` /
  `data-srcset` varsa en yüksek çözünürlüklü aday seçilir.
- **D5 — Platforma özel CDN başlıkları**: İndirme istekleri artık `mediaRequestBuilder` üzerinden
  tek noktadan üretilir: Instagram (giriş UA'sı + `X-IG-App-ID`/`X-ASBD-ID`/`X-IG-WWW-Claim`),
  YouTube (masaüstü UA), TikTok (`X-Requested-With`), X/Reddit (`Sec-Fetch-Dest: video`) ve
  her platformun kendi `Referer`/`User-Agent` değeri. Paralel parça, HLS, resume ve normal
  indirme yollarının tümü aynı başlıkları kullanır.

### Testler
- `RemainingFixesTest` eklendi (Pinterest çoklu görsel, generic DOM boyut/srcset filtresi,
  TikTok private/yapı değişimi, Snapchat giriş duvarı) — toplam **215 birim testi**.

## [1.0.32] - 2026-12-21

### Düzeltilen — platform analiz raporundaki sorunlar
- **K1 — YouTube sessiz video**: `adaptiveFormats` video-only akışları artık **ayrı ses akışıyla
  birleştiriliyor** (`MediaMuxerHelper`, MediaMuxer ile yeniden kodlama yapmadan MP4 mux). En
  yüksek çözünürlüklü video + en yüksek bitrate'li ses seçilir; `formats` (muxed) varsa ses
  zaten videoda olduğu için mux atlanır. Ses seçimi etiket uzunluğu yerine gerçek **bitrate**'e
  göre yapılır (O4).
- **K2 — Reddit sessiz video**: `hls_url` (ses+video) artık `fallback_url` (video-only DASH)
  önünde tercih edilir; HLS segmentleri motor tarafından tek dosyada birleştirilir.
- **K3 — Yanıltıcı hata metni**: Oturum bağlıyken medya bulunamazsa gösterilen mesaj artık
  platforma göre ("TikTok bağlantısının…", "X bağlantısının…") yazılır (Instagram'a özel değil).
- **Y1 / O5 — X (Twitter) çoklu fotoğraf & video kalitesi**: Fotoğraflar güncel
  `extended_entities.media[type=photo]` yükünden tümüyle çıkarılır (video kapak görselleri
  fotoğraf sanılmaz); video seçimi çözünürlük × bitrate'e göre yapılır.
- **Y2 — Facebook fotoğrafları**: JSON içindeki gerçek gönderi fotoğrafları
  (`photo_image.url`, `image.uri`) çıkarılır; profil/avatar/küçük önizleme URL'leri
  (`s40x40`, `s160x160`, `CdpProfile`, `t39.30808-1/` …) elenir.
- **Y3 — TikTok yedek ayrıştırıcı**: İlk JSON uymazsa HTML'i JSON sanmak yerine tüm JSON
  blokları taranır (**O7**: `imageURL.urlList` içinden en yüksek çözünürlük seçilir).
- **Y4 / D1 — Giriş duvarı teşhisi**: Facebook, Pinterest, Threads, LinkedIn, Snapchat için
  giriş gerektiren sayfalar artık `LOGIN_REQUIRED` olarak sınıflandırılır (önceki: "medya
  bulunamadı").
- **Y5 / D2 — YouTube kanal & oynatma listesi**: `/@handle`, `/channel/...` bağlantıları video
  listesine çözülür; oynatma listesi/kanal öğesine tıklamak gizli tarayıcı yerine videoyu
  doğrudan çözer.
- **Y6 — Profil tarama erişimi**: Boş sonuç dönen profil bağlantılarında "Profili tara" düğmesi
  gösterilir.
- **O1 — Pinterest**: HLS (m3u8) video artık atılmaz (motor birleştirir); mp4 varsa tercih edilir.
- **O3 — Threads**: `og:` meta yanında Instagram benzeri gömülü JSON (`image_versions2`,
  `video_versions`, `carousel_media`) ayrıştırılır.
- **O6 — Reddit `.json`**: İstek mobil UA ile yapılır (anonim 403 riski azaltıldı).
- **O8 / O9**: Logo/ikon/avatar filtresi artık tüm platformlarda uygulanır; Instagram indirme
  istekleri giriş UA'sıyla yapılır.

### Testler
- `PlatformFixesTest` eklendi (YouTube video+ses mux seçimi, progressive mux yok, X 4 foto,
  Pinterest mp4/HLS seçimi, muxer eksik dosya reddi) — toplam **210 birim testi**.

## [1.0.31] - 2026-12-20

### Düzeltilen
- **Seçilen 11 medyadan eksik indirme (10 dosya)**: Carousel'deki tüm öğeler aynı açıklamayı
  (caption) paylaştığı için hepsi **aynı dosya adıyla** kaydediliyordu (`Gün batımı.jpg`);
  MediaStore'da aynı adlı kayıtlar çakışıp bazıları eziliyor/başarısız oluyordu. Düzeltmeler:
  - `DownloadRecord.orderIndex` eklendi; çoklu indirmede dosya adına sıra eki gelir
    (`Gün batımı_1.jpg`, `..._2.jpg` ...).
  - `MediaStoreSaver.uniqueDisplayName`: hedef klasörde aynı adlı dosya varsa otomatik
    `ad (1).jpg` biçiminde benzersiz ad üretir (eski sürümlerden kalan çakışmalar için de güvenli).
- **Galeri ekranında silme özelliği**: üst çubukta **Seç** → medyalara dokunarak çoklu seçim →
  **Sil** → onay diyaloğu → seçilenler cihazdan ve galeriden kalıcı olarak silinir (MediaStore
  `delete`), liste yenilenir ve silinen sayısı bildirilir. Seçim modunda "İptal" çıkar; seçili
  sayısı başlıkta gösterilir.

### Testler
- `FileNamingOrderTest` eklendi (11 carousel öğesi → 11 benzersiz ad, tek öğe eki yok, video
  uzantısıyla sıra eki) — toplam **204 birim testi**.

## [1.0.30] - 2026-12-20

### Düzeltilen
- **Carousel'de halen 1 medya geliyordu — iki neden**:
  - `InstagramParser.parse(html)` yalnızca **ilk JSON nesnesini** tarıyordu; gönderi verisi
    sayfadaki başka bir script bloğunda olduğunda carousel kaçıp `og:image` tek görseli kalıyordu.
    Artık **tüm JSON blokları** taranır ve `edge_sidecar_to_children.edges[].node` biçimi de
    ayrıştırılır (foto + video slaytlar birlikte).
  - Eski sürümde (v1.0.28 öncesi) giriş yapan kullanıcılarda oturum UA'sı kayıtlı değildi ve
    API istekleri sabit masaüstü UA'sıyla gidip reddediliyordu. Artık kayıtlı UA yoksa cihazın
    **WebView varsayılan UA'sına** düşülür ve bu UA saklanır. `X-ASBD-ID` güncel değere (129477)
    çekildi, `X-Instagram-AJAX: 1` eklendi.
  - Çözümleme kaynağı ve medya sayısı günlüğe yazılır (`IG çözümü: API → N medya` / `HTML → N medya`).
- **"Teşhis → Paylaş" kaybolmuştu**: sade giriş formuna geçilince teşhis yalnızca WebView
  girişinde kalmıştı. Artık:
  - **Instagram giriş formunun** sağ üstünde **Teşhis** düğmesi,
  - **Bağlantı Sonucu** ekranının üst çubuğunda **Teşhis** (uyarı) simgesi,
  - **Ayarlar → Teşhis ve hata raporu** kartı (aç-kapat yerine görüntüle → Paylaş) bulunur.
  - Rapor içeriği genişletildi: WebView sürümü, platform oturum durumları (yalnızca bağlı/ayrı),
    Instagram UA'sı, indirme sayaçları, son çözümleme özeti (platform, tür, medya sayısı,
    problem kodu, hata, oturum bağlı mı) ve günlükler.
  - Tanılama günlüğü artık **kalıcı** (`makay_log.txt`): süreç ölse / uygulama çökse bile son
    400 kayıt korunur; yakalanmamış çökmeler `CRASH` satırıyla rapora eklenir.

### Testler
- `htmlParserScansAllJsonBlocksForCarousel` eklendi — toplam **201 birim testi**.

## [1.0.29] - 2026-12-20

### Düzeltilen
- **Carousel (çoklu fotoğraf/video) gönderilerde yalnızca 1 medya geliyordu**: Oturumlu
  sayfa HTML'i, linkteki `img_index` slaytına göre tek görsel döndürdüğü için `resolveInstagram`
  HTML sonucunu kullanıp API'ye hiç gitmiyordu. Artık oturum varsa ve kısa kodlu gönderi/Reels
  ise **önce API** denenir (carousel'in tüm slaytlarını döner), HTML yalnızca yedek kalır.
  Ayrıca `InstagramParser.parseJson` eski GraphQL/web carousel biçimini
  (`edge_sidecar_to_children.edges[].node`) da ayrıştırır; fotoğraf + video slaytlar birlikte
  listelenir.
- **Google Şifreler doğru platformun hesabını otomatik önermiyordu**: Autofill alanlarına
  `ViewStructure.setWebDomain` eklendi (`WebDomainEditText`): Instagram giriş alanları
  `instagram.com`, diğer platformlar kendi alan adlarıyla (`facebook.com`, `tiktok.com`,
  `x.com`...) işaretlenir. Google Şifreler artık Gmail/WhatsApp kayıtları yerine ilgili
  platformun kayıtlı hesabını otomatik eşleştirir; "Google Şifreler'den doldur" düğmesi
  doğrudan doğru hesabı getirir.

### Testler
- `sidecarGraphQlChildrenYieldAllCarouselItems` testi eklendi — toplam **200 birim testi**.

## [1.0.28] - 2026-12-20

### Düzeltilen
- **Oturum bağlı görünüyor ama bağlantı "giriş gerektiriyor" diyordu (indirme yok)**:
  Giriş başarılı olsa da oturumlu API/HTML istekleri `LOGIN_REQUIRED` dönüyordu. Kök neden:
  oturum, giriş sırasında kullanılan **User-Agent / cihaz parmak izine bağlı**; API isteklerinde
  farklı (sabit mobil) UA ve eksik başlıklar kullanılıyordu. Düzeltmeler:
  - Girişte kullanılan UA (`WebSettings.getDefaultUserAgent`) artık oturumla birlikte saklanır
    (`SessionStore.putMeta("instagram","ua")`) ve **tüm Instagram isteklerinde (HTML + API)
    aynı UA** kullanılır.
  - Oturumlu isteklere tam tarayıcı başlık seti eklendi: açık `Cookie`, `X-CSRFToken`,
    `X-Mid`, `X-IG-App-ID`, `X-ASBD-ID`, `X-IG-WWW-Claim: 0`, `X-Requested-With`,
    `Referer` (gönderi URL'si), `Origin`, `Sec-Fetch-*` başlıkları.
  - Yeni yedek çözüm yolu: **GraphQL** (`doc_id=8845758582119845`) ve oturumlu sayfa JSON
    (`/p/{shortcode}/?__a=1&__d=dis`) denemeleri; mobil API (`i.instagram.com`) önce.
  - Her API denemesi Teşhis günlüğüne yazılır (`IG API yanıtı: HTTP kod len=.. json=..`) ve
    başarısızsa Bağlantı Sonucu mesajında `[HTTP 401 ...]` gibi özet gösterilir.
- "Son bağlantılar" akışı da aynı oturumlu çözümlemeden geçer.

### Testler
- GraphQL yanıtı ayrıştırma testi eklendi — toplam **199 birim testi**.

## [1.0.27] - 2026-12-20

### Düzeltilen
- **Oturum bağlıyken bağlantı çözümleme/indirme halen çalışmıyordu**:
  - Oturumlu Instagram API isteği güçlendirildi: kavanozdaki tüm çerezler açık `Cookie`
    başlığıyla gönderilir, `X-CSRFToken` + `X-Mid` + `X-IG-WWW-Claim` eklenir; uç noktalar
    sırası mobil API (`i.instagram.com/api/v1/media/{pk}/info/`) → web API → `?__a=1` olarak
    değişti.
  - Her API denemesi artık **Teşhis** raporuna yazılır (`IG API yanıtı: HTTP kod len=.. json=..`,
    HTML döndüyse ilk 80 karakter, "oturum çerezi yok" / "medya çözülemedi" uyarıları).
  - Oturum bağlıyken medya bulunamazsa siyah WebView otomatik açılmaz; Bağlantı Sonucu
    ekranında açıklayıcı mesaj gösterilir (kullanıcı isterse "Gizli tarayıcıda aç" der).
- **Google Şifreler / autofill**:
  - Instagram giriş akışı için sade, tam ekran **yerel giriş formu** birincil yapıldı
    (WebView siyah ekranına düşmeden): kullanıcı adı (son kullanıcı adı hatırlanır) + şifre +
    2FA kodu alanları, autofill ipuçları (`AUTOFILL_HINT_USERNAME`/`EMAIL_ADDRESS`/`PASSWORD`).
  - **"Google Şifreler'den doldur"** düğmesi eklendi: `AutofillManager.requestAutofill` ile
    öneri ekranını doğrudan açar. *(Google Şifreler'in yalnızca Instagram kayıtlarını listelemesi
    için instagram.com ile uygulama arasında Digital Asset Links gerekir; bu sunucu tarafı
    doğrulama olmadan diğer uygulama kayıtları da listelenebilir.)*
  - "WebView ile giriş dene" ikincil seçenek olarak korunur; "Giriş gerektirmeyen bağlantıyı
    gizli tarayıcıda aç" seçeneği durur.
- **Ana Sayfa sadeleştirildi**: büyük platform şeridi ve hesap tanıtım kartı kaldırıldı;
  odak sırası: başlık → yapıştır/çöz kartı (Yapıştır + Hesaplar kısayolu) → son 5 bağlantı.
  Uygulama artık doğrudan "bağlantı yapıştır → çöz → indir" akışına yönlendirir.

## [1.0.26] - 2026-12-20

### Düzeltilen
- **Oturum bağlıyken Instagram bağlantıları çözülemiyor/indirilemiyordu**: Giriş başarılı olsa
  bile hızlı yol girişsiz kabuk döndürdüğü ve cihazda WebView sayfayı çizemediği için medya
  toplanamıyordu. `ScraperRepository.resolveInstagram` artık oturum çerezi (`sessionid`)
  varsa **Instagram API üzerinden** (WebView'sız) çözer: shortcode → medya kimliği çevrimi
  (`mediaIdFromShortcode`), `api/v1/media/{id}/info/` ve `?__a=1` uç noktaları, yanıt
  `InstagramParser.parseJson` ile carousel/video/foto olarak ayrıştırılır. Böylece "Bağlantıyı
  çöz" ve "Son bağlantılar" akışları oturumla doğrudan medya listesini döndürür.
- **Pano otomatik yapıştırma çalışmıyordu**: Son otomatik yapıştırılan bağlantı önceki
  sürümlerde kalıcı saklandığı için aynı link yeniden kopyalandığında atlanıyordu. Artık
  yalnızca oturum içinde hatırlanır; kopyalanan Instagram bağlantısı otomatik yapıştırılıp çözülür.
- **Sekmeler arası geri gezinme**: Alt sekmelerde (Hesaplar, Galeri, İndirilenler, Ayarlar)
  geri tuşu uygulamadan çıkarıyordu. Artık sekmeler arası geçmiş tutulur; geri tuşu veya
  başlıktaki geri oku önceki sekmeye, geçmiş yoksa Ana Sayfa'ya döner.
  - `Galeri` sekmesi de kök sekme olarak tanındı (alt çubuk artık orada da görünür).
  - Hesaplar, Galeri, İndirilenler, Ayarlar başlıklarına **geri oku** eklendi.
- "Son bağlantılar"dan açılan bağlantılar da oturumlu API çözümlemesiyle medya listesine döner.

### Testler
- `InstagramApiParseTest` eklendi (shortcode→pk, API JSON carousel/tek medya, junk filtre) —
  toplam **198 birim testi**.

## [1.0.25] - 2026-12-20

### Eklenen
- **Google Şifreler / sistem autofill desteği**:
  - Yerel giriş dialogundaki **kullanıcı adı** (`AUTOFILL_HINT_USERNAME` /
    `AUTOFILL_HINT_EMAIL_ADDRESS`) ve **şifre** (`AUTOFILL_HINT_PASSWORD`) alanları Android
    autofill'e uygun `EditText` tabanlı `AutofillField` bileşenine geçirildi. Alana
    dokununca Google Şifreler öneri ekranı açılır, kayıtlı hesap seçilince alanlar otomatik
    dolar (hatalı/yanlış şifre denemelerini azaltır).
  - WebView giriş sayfasında `importantForAutofill = IMPORTANT_FOR_AUTOFILL_YES` etkinleştirildi
    — sayfadaki Instagram giriş formu da Google Şifreler önerilerini alır.
  - 2FA doğrulama kodu alanı sayısal klavyeye ayarlandı.

## [1.0.24] - 2026-12-20

### Düzeltilen
- **Yerel Instagram girişi başarılı olmasına rağmen "oturum bulunamadı" diyordu**: Giriş
  yanıtı `{"authenticated":true,...}` (HTTP 200) dönüyor ancak yanıttaki `Set-Cookie`
  çerezleri (`sessionid`, `ds_user_id`, `csrftoken`...) oturum kavanozuna aktarılmıyordu →
  `hasSession=false` → "Instagram oturumu bulunamadı" mesajı. Artık giriş ve 2FA yanıtlarının
  `Set-Cookie` başlıkları kavanoza aktarılıp diske (Keystore) yazılır.
- **`"user": true` boolean değeri kullanıcı adı sanılıyordu**: Instagram giriş yanıtı bazen
  `"user": true` (boolean) döndürür; artık bu değer kullanıcı adı olarak kullanılmaz, girilen
  kullanıcı adına geri düşülür.
- Giriş sayfası isteğinde `Set-Cookie` gelmese bile kavanozdaki çerezler (`mid`, `ig_did`...)
  giriş POST'una `Cookie` başlığı olarak eklenir.

### Testler
- Boolean `user` yanıtı için test eklendi — toplam **194 birim testi**.

## [1.0.23] - 2026-12-20

### Düzeltilen
- **Yerel Instagram girişi "çerez alınamadı" hatası veriyordu**: Giriş sayfası isteği başarılı
  olmasına rağmen `csrftoken` çerez kavanozuna düşmeyince giriş yapılamıyordu. Artık çerezler
  **kavanoza güvenmeden doğrudan yanıt başlıklarından (`Set-Cookie`) ve HTML'den
  (`csrf_token`) okunur**; giriş isteğine açık `Cookie` başlığı eklenir; okunan çerezler
  kavanoza da aktarılır. Hata durumunda HTTP kodu ve yanıt özeti gösterilir.
- Giriş/2FA yanıtı JSON değilse (ör. Instagram HTML hata sayfası döndürdüyse) kullanıcıya
  "Giriş sunucusu beklenmeyen yanıt döndürdü (HTTP ...)" mesajı ve yanıt özeti gösterilir.
- 2FA adımında da kavanozdaki tüm çerezler `Cookie` başlığı olarak gönderilir.
- Teşhis panelinde yerel giriş denemeleri de görünür ("nativelogin success/2fa/fail/challenge").

### Testler
- `extractCsrfFromHtml` ve `parseSetCookiePairs` testleri eklendi — toplam **193 birim testi**.

## [1.0.22] - 2026-12-20

### Eklenen
- **WebView'dan bağımsız yerel Instagram girişi** (`InstagramNativeLogin`): WebView'da Instagram
  giriş sayfası çizilmediğinde (siyah ekran; DOM'da içerik olsa bile) giriş ekranındaki
  **"Kullanıcı adı ve şifre ile giriş"** düğmesiyle uygulama kendi içinden
  `accounts/login/ajax/` uç noktasına giriş yapar (diğer indirici uygulamaların kullandığı yol).
  - Oturum çerezleri otomatik olarak SessionStore/Android Keystore'a yazılır.
  - İki adımlı doğrulama (2FA) kodu ayrı adımda istenir; güvenlik doğrulaması (challenge)
    gerekiyorsa bağlantı mesaj olarak gösterilir; hatalı şifre / istek sınırı Türkçe mesajlarla
    bildirilir (`parseResponse` saf fonksiyonu ile test edilir).
  - Şifre cihazda saklanmaz; yalnızca giriş isteği için kullanılır.
- **WebView içerik ortaya çıkarma**: Sayfa DOM'unda içerik olduğu hâlde ekranda görünmüyorsa
  `#splash-screen` katmanı kaldırılır ve gövde görünür kılınır (`LoginRecoveryPolicy.REVEAL_JS`).
- **Teşhis paneli genişletildi**: Sayfa içeriği görünür olduğunda artık görünür metin özeti,
  gövde arka plan rengi, splash katmanı ve giriş alanı placeholder/türü de teşhis raporuna yazılır
  (`DOM_INFO_JS`) — siyah ekran sorununun kaynağı ekrandan görülebilir.

### Testler
- `InstagramNativeLoginTest` eklendi (başarı, 2FA, challenge, hatalı şifre, istek sınırı, bozuk
  JSON) — toplam **191 birim testi**.

## [1.0.21] - 2026-12-20

### Düzeltilen
- **Giriş sayfası WebView 159'da da açılmıyordu — sahte User-Agent**. Uygulama tüm sürümlerde
  sabit `Chrome/124.0.0.0` UA'sı gönderiyor; cihazdaki WebView 159 iken bu tutarsızlık
  Instagram'ın boş/bozuk sayfa döndürmesine yol açabiliyor. Artık **WebView'ın kendi gerçek
  varsayılan UA'sı** (`WebSettings.getDefaultUserAgent`, ör. `Chrome/159.0.8154.58`) ilk
  denemede kullanılır; geri düşüş UA'ları korunur.
- **Canlı tanılama**: Giriş ekranındaki `WebView: ...` satırının yanına **"Teşhis"** düğmesi
  eklendi. Dokununca WebView sürümü, kullanılan UA, yükleme durumu, son olaylar (sayfa
  başlangıç/bitiş, HTTP/JS hataları, boş-sayfa kontrolleri) ve "Paylaş" (hata raporu) gösterilir.
  Böylece sayfa açılmazsa sorunun tam aşaması ekrandan görülebilir.
- `onReceivedError` / `onRenderProcessGone` / JS konsol hataları artık ekran içi olay
  günlüğüne de yazılır.

## [1.0.20] - 2026-12-20

### Düzeltilen
- **Giriş sayfası siyah kalıyordu — sonsuz yeniden yükleme döngüsü**: WebView 159 gibi yeni
  motorlarda sorun UA değildi. v1.0.17+ boş-sayfa kontrolü sayfa yüklendikten **3.5 saniye**
  sonra "boş" sayıp sayfayı yeniden yüklüyordu; Instagram giriş sayfası ağır bir React
  uygulaması olduğundan yavaş bağlantıda bu sürede çizilemiyor, her seferinde sıfırlanıyor
  ve hiçbir zaman tamamlanamıyordu (siyah ekran).
  - Kontrol artık sabit 3.5 sn yerine **kademeli**: ilk kontrol 6 sn sonra; sayfa hâlâ
    yükleniyorsa 2 sn aralıkla **20 saniyeye kadar** izlenir (`readyState` dahil); ancak
    süre sonunda hâlâ boşsa UA/yazılımsal çizim kurtarma denemeleri başlar.
  - Yükleme sırasında siyah alan yerine "Giriş sayfası yükleniyor…" göstergesi görünür.
  - Kurtarma öncesi sayfa her seferinde sıfırlanmaz; yalnızca gerçekten boş kaldığında
    yeniden yüklenir.

## [1.0.19] - 2026-12-20

### Düzeltilen
- **Giriş sayfası hâlâ siyah kalıyordu — asıl neden: UA / WebView motoru uyumsuzluğu.**
  Instagram giriş sayfası saf React SPA'dır (siyah splash). Cihazın WebView motoru eskiyken
  (ör. Chrome 90) uygulama "Chrome/124" UA'sı gönderiyordu; Instagram modern JS paketini
  döndürüyor, motor ayrıştıramıyor ve sayfa sonsuza dek siyah splash'te kalıyordu.
  - İlk denemede artık **cihazın gerçek Android System WebView sürümüne uygun User-Agent**
    üretilir (`LoginRecoveryPolicy.uaForVersion`: "124.0.6367.82" → `Chrome/124.0.0.0`).
  - Sonra sırayla: standart mobil UA → masaüstü Chrome → reduced Android UA.
- **JS hiç çalışmadığında kurtarma tetiklenmiyordu**: `evaluateJavascript` yanıt vermezse
  (null) sayfa "boş" sayılmıyordu. Artık yanıt gelmemesi de boş sayılır → otomatik yeniden
  deneme devreye girer.
- **Yazılımsal çizim yedeği**: tüm UA denemeleri boş dönerse bir kez `LAYER_TYPE_SOFTWARE`
  ile yeniden yüklenir (donanım hızlandırmalı siyah WebView sorunlarına karşı).
- WebView zemini beyaza ayarlandı (siyah zemin yerine ayırt edilebilir).
- Giriş ekranının altında tanılama için cihazın **WebView sürümü** yazılır
  ("WebView: 124.0.6367.82"); hata kartındaki "WebView'ı güncelle" düğmesi korunur.
- Bozuk "Şifreniz" karakteri düzeltildi.

### Testler
- `LoginRecoveryPolicyTest` güncellendi (gerçek sürüm UA'sı, JS'siz null yanıt kararı) —
  toplam 183 birim testi.

## [1.0.18] - 2026-12-20

### Düzeltilen
- **Giriş WebView'ının tamamen siyah kalması (asıl neden)**: Uygulama koyu temadayken
  Android 13+ WebView, Instagram sayfasını zorla karartıyor ("algorithmic darkening"); sitenin
  kendi koyu CSS'iyle birleşince siyah üzerine siyah → hiçbir içerik görünmüyordu. Giriş, gizli
  tarayıcı ve profil WebView'larında zorunlu koyu tema dönüşümü kapatıldı (`disableForceDark`:
  API 33+ `isAlgorithmicDarkeningAllowed=false`, API 29–32 `FORCE_DARK_OFF`).
- **Boş sayfa tespiti sıkılaştırıldı**: Siyah ekranda React kökü DOM'da bulunabildiği için
  "kök var → sayfa çizildi" varsayımı kurtarma denemelerini engelliyordu. Artık görünür metin
  yok VE giriş alanı yoksa sayfa boş sayılır; çerez/önbellek temizlenip farklı User-Agent'larla
  otomatik yeniden deneme devreye girer.
- v1.0.17'deki tanılama ve hata kartı (WebView sürümü, "WebView'ı güncelle", "Tarayıcıda aç")
  korunuyor.

## [1.0.17] - 2026-12-20

### Düzeltilen
- **Instagram giriş sayfası siyah/boş kalıyordu (hesap bağlanamıyordu)**: Bazı cihazlarda
  Instagram'ın React tabanlı giriş sayfası WebView'da hiç çizilmiyor, tamamen siyah ekran
  görünüyordu. Giriş ekranına kurtarma ve tanılama eklendi:
  - Sayfa yüklendikten sonra gerçekten içerik çizilip çizilmediği JS ile ölçülür
    (`LoginRecoveryPolicy`). Boş/siyah kaldıysa çerezler + önbellek temizlenip sıradaki
    **User-Agent** ile otomatik yeniden denenir (mobil → masaüstü Chrome → reduced Android →
    iOS Safari).
  - Tüm denemeler başarısız olursa siyah ekran yerine açık hata kartı gösterilir: hata nedeni,
    cihazdaki **Android System WebView sürümü**, eski sürüm uyarısı, "Tekrar dene",
    "WebView'ı güncelle" (Play Store) ve "Tarayıcıda aç" düğmeleri.
  - WebView hataları artık yakalanır ve gösterilir: ana çerçeve `onReceivedError`,
    `onReceivedHttpError`, `onRenderProcessGone` (işlem çökmesi) ve JS konsol hataları
    (`onConsoleMessage`) tanılama günlüğüne yazılır.
  - WebView sürümü çok eskiyse (< 100) giriş ekranında önceden uyarı gösterilir.
- Giriş ekranı "Tarayıcıda aç" seçeneği ve hata kartındaki metinler TR/EN çevrili.

### Testler
- `LoginRecoveryPolicyTest` eklendi (boş sayfa kararı, UA sırası, WebView yaş kontrolü) —
  toplam 181 birim testi.

## [1.0.16] - 2026-12-19

### Eklenen
- **HLS (m3u8) akış desteği**: `HlsPlaylist` master/medya listelerini ayrıştırır (en yüksek
  bant genişlikli varyant, `EXT-X-MAP` init bölümü, segment listesi). İndirme motoru m3u8
  URL'lerini segment segment indirip tek dosyada birleştirir; canlı yayınlar (ENDLIST yok)
  "desteklenmiyor" olarak reddedilir. Reddit'te `fallback_url` yoksa `hls_url` yeniden kullanılır.
- **Çoklu bağlantılı (paralel) parça indirme**: `ParallelDownloadPolicy` — 4 MB üzeri dosyalar
  sunucu Range/206 destekliyorsa 4 parçaya bölünüp eşzamanlı indirilir; herhangi bir sorunda
  tek akışa düşülür. Kalan parça sayımı, boyut ve magic-byte doğrulaması korunur.
- **Profil / oynatma listesi toplu indirme**: Profil listesinde "İndir"/"Tümü" artık gönderi
  bağlantılarını çözer ve medyalarını kuyruğa ekler (`downloadProfilePosts`).
- **YouTube oynatma listeleri**: `playlist?list=...` bağlantıları videoların listesine çözülür;
  seçilen/tüm videolar toplu indirilebilir.
- **Zorunlu güncelleme kanalı**: GitHub Release notlarında `[ZORUNLU]` / `[CRITICAL]` işareti
  varsa güncelleme diyaloğu kapatılamaz (`AvailableUpdate.critical`).
- **Çoklu paylaşım (`ACTION_SEND_MULTIPLE`)**: Birden fazla metin paylaşıldığında ilk bağlantı işlenir.
- **Geniş ekran (tablet / yatay) düzeni**: Bağlantı sonucu medya kartları 600dp+ genişlikte
  uyarlanabilir ızgarada (LazyVerticalGrid) gösterilir.
- **`nextCursor()` gerçek uygulama**: `ScraperRepository.extractNextCursor` sayfa kaynağından
  `end_cursor` / `next_max_id` / `max_id` imlecini çıkarır; `nextCursor(url)` sayfayı çekip imleci döner.

### Test / CI sertleştirme
- **Dependabot** yapılandırması (Gradle + GitHub Actions, haftalık).
- **Jacoco kapsam raporu** (`jacocoTestReport`) ve CI'da kapsam + **R8 küçültme doğrulaması**
  (`minifyReleaseWithR8`) adımları.
- **Lint kapısı**: mevcut uyarılar `app/lint-baseline.xml` ile kabul edilir; yeni uyarılar
  `warningsAsErrors=true` ile derlemeyi kırar.
- Yeni testler: `NetworkErrorHandlingTest` (HTTP 401/407/410/500/503, boş/bozuk gövdeler,
  platform teşhisleri, JSON kaçışları), `ParallelAndHlsTest`, `CursorAndPlaylistTest`,
  zorunlu güncelleme işareti testi — toplam **177 birim testi**.
- `docs/STORE-LISTING.md` (TR/EN mağaza metinleri, sürüm notu şablonu, görsel gereksinimleri).

## [1.0.15] - 2026-12-19

### Eklenen (P3 — sıradaki tur)
- **Tema seçimi**: Ayarlar → Uygulama → Tema (Sistem / Açık / Koyu); anında uygulanır,
  tercih şifreli ayar deposunda saklanır (`SaveSettings.themeMode`).
- **Bildirim izni yönlendirmesi**: Android 13+ bildirim izni verilmediyse Ayarlar'da
  "Bildirimler kapalı" kartı çıkar ve sistem bildirim ayarlarına götürür.
- **Chunked yanıt nihai boyut doğrulaması**: `Content-Length` olmayan yanıtlarda indirme
  sonrası dosya boyutu alt sınırı denetlenir (`MediaContentValidator.validateFinalSize`);
  logo/ikon boyutundaki küçük görseller medya olarak kaydedilmez.
- **Pano tekrarı kalıcılığı**: Son otomatik yapıştırılan bağlantı `ui_state` tercihlerinde
  tutulur; süreç yeniden başlasa da aynı eski pano içeriği tekrar çözülmez.
- **Keystore kurtarma**: Şifreli depo açılamazsa (anahtar geçersizleşmesi / bozuk dosya)
  şifreli dosya sıfırlanıp bir kez yeniden denenir; yine olmazsa düz depo + kullanıcı uyarısı.
- **Oturum çerezi kapsamı daraltıldı**: Instagram oturum çerezleri yalnızca `instagram.com` /
  `cdninstagram.com` alan adlarına yazılır (facebook/fbcdn kapsam dışı).
- **Compose UI smoke testi** (`ComposeSmokeTest`, cihaz/emülatör) ve CI'da **elle tetiklenen
  emülatör cihaz testi** işi (`workflow_dispatch` → `connectedDebugAndroidTest`).
- Yeni testler: `validateFinalSize` senaryoları — toplam 155 birim testi.

## [1.0.14] - 2026-12-19

### Düzeltilen
- **Kalan çevrilmemiş arayüz metinleri**: Koşullu `if/else` içindeki metinler (ör. "● Bağlı",
  "Yeniden Giriş", "Bağlan", "Geçmiş boş", "Medya aranıyor…", "Ses dosyası", Ayarlar kalite/durum
  açıklamaları, yasal ekran metinleri) `tr(...)` çağrılarına taşındı; EN modu artık tüm ekranlarda
  tutarlı. Kalan 17 tarama satırının tamamı `loc("TR","EN")` ikinci argümanı/yorum/JS koduydu.
- **"Medya bilgilerini kaydet" ayarı artık etkili**: İndirme kaydedilirken MediaStore açıklama
  alanına medya başlığı + kaynak bağlantı yazılır (`MediaStoreSaver.buildDescription`).
- **`encryptSessions` ölü alanı kaldırıldı**; oturumlar her zaman Android Keystore ile şifrelenir.

### Eklenen (P3)
- **WebView indirme dinleyicisi**: Giriş/gizli tarayıcı/profil ekranlarındaki WebView'larda bir
  indirme bağlantısı tıklanırsa sessiz kalınmaz; bağlantı sistem tarayıcısında açılır ve bilgi
  gösterilir (`attachDownloadHandler`).
- **Oturum bayatlığı uyarısı**: Bağlı görünen bir platform giriş duvarı döndürürse (LOGIN_REQUIRED/
  PRIVATE_ACCOUNT/BOT_CHECK) Hesaplar ekranında "Oturum süresi dolmuş olabilir — yeniden giriş yapın"
  uyarısı gösterilir; başarılı çözüm/giriş sonrası temizlenir.
- **Platform sağlık izleme** (`PlatformHealthPolicy` + `PlatformHealthStore`): Üst üste 3 başarısız
  çözümlemede platform "sorunlu" işaretlenir; Hesaplar ekranında "platform değişmiş olabilir,
  güncelleme gerekebilir" uyarısı çıkar. Başarılı çözüm sayacı sıfırlar.
- **İndirme kaydı saklama politikası** (`DownloadRetentionPolicy`): Aktif kayıtlar korunur,
  tamamlanan/başarısız/iptal kayıtlarından en yeni 400 tanesi tutulur; liste sınırsız büyümez.
- Yeni testler: `DownloadRetentionPolicyTest`, `PlatformHealthPolicyTest` — toplam 152 birim testi.

## [1.0.13] - 2026-12-19

### Düzeltilen
- **Instagram hesap girişinde "oturum bulunamadı" sorunu**: Giriş sonrası "Hazırım" butonu artık
  oturumu hem çerezlerden hem de WebView içinden kimlik doğrulamalı bir API isteğiyle (`fetch` +
  `@JavascriptInterface` köprüsü, HttpOnly `sessionid` erişimi için) doğrular. Doğrulama
  başarısızsa giriş ekranından çıkılmaz; açık hata mesajı gösterilir. Çerez senkronizasyonu
  sonrası "Oturum algılandı ✓" göstergesi eklendi.
- Çerez köprüsü (`WebCookieBridge`) artık `flush()` sonrası tüm alan adı varyantlarını
  (`www/çıplak/m/i.instagram.com`, giriş yolu) tarar; kurumsal/alt alan adı çerezleri kaçmaz.
- WebView giriş ekranı sertleştirildi: `javaScriptCanOpenWindowsAutomatically`, `mixedContentMode`,
  `allowFileAccess=false`, `allowContentAccess=false`.
- Instagram `oturum doğrulaması` sonrası çerezlerin aktarılamadığı durum için ayrı bilgilendirme.

### Eklenen (P2)
- **Yerelleştirme**: ~70 hardcoded Türkçe arayüz metni `tr(...)` / `loc(...)` çağrılarına taşındı;
  `L10n.en` tablosuna eksik çeviriler eklendi (Ayarlar, Hesaplar, İndirilenler, Bağlantı Sonucu,
  Ana Sayfa, Galeri, Geçmiş, Profil Tarama, SaveViewModel bildirimleri). EN modu artık tutarlı.
- **Erişilebilirlik**: Klasör/kapak/önizleme/sil/ara ikonlarına `contentDescription` eklendi;
  `CircleIcon` tıklanabilir olduğunda açıklama parametresi alıyor; dekoratif ikonlar belgelendi.
- **Hata raporu dışa aktarma**: `SoftErrorLogger` son 200 tanılama kaydını halka tamponda tutar;
  Ayarlar → "Hata raporunu paylaş" sürüm/cihaz bilgisi + günlükleri paylaşır. `SupportBundle`
  URL'leri kısaltır, `sessionid`/`auth_token` gibi değerleri maskeler.
- **TV odak desteği**: `tvFocusFrame` artık gerçek odak durumunu izliyor (eski interaction
  kaynağı bağlı değildi); tıklanabilir kartlar, birincil/ikincil düğmeler D-pad odada mavi
  çerçeve veya vurgu alır.
- **Mağaza/lisans belgeleri**: `LICENSE`, `PRIVACY.md`, `THIRD_PARTY_NOTICES.md`,
  `docs/PLAY-STORE.md` (Play Console kontrol listesi, Data Safety özeti, izin notları).
- Bozuk emoji karakterleri (`LinkResultScreen`) düzeltildi; `AppSettingsStore` yorumlarındaki
  mojibake giderildi.

### Testler
- `SupportBundleTest` eklendi — toplam 145 birim testi.

## [1.0.12] - 2026-12-19

### Eklenen
- **Disk alanı / kota ön kontrolü** (`StoragePolicy`): İndirme başlamadan önce cihazda en az
  20 MB boş alan yoksa kullanıcıya "Depolama alanı yetersiz" mesajı verilir (boşuna deneme yapılmaz).
  Yazma sırasında Content-Length biliniyorsa kalan bayt + 32 MB pay için yer denetlenir; bilinmiyorsa
  sert alt sınır uygulanır. Disk dolduğunda `.part` dosyası korunur, kullanıcı yer açıp devam ettirebilir.
  İç (geçici `.part`) ve dış (MediaStore hedefi) depolamanın ikisinden küçük olan boş alan esas alınır.
- **Çift indirme engeli** (`DownloadDedupePolicy`): Aynı medya URL'si zaten kuyrukta, indiriliyor
  veya tamamlandıysa tekrar kuyruğa eklenmez; kullanıcıya "zaten indirildi, atlandı" bilgisi verilir.
  Başarısız/iptal kayıtlar engellemez (tekrar denenebilir). Tam URL karşılaştırılır (carousel
  fotoğrafları farklı URL olduğundan birbirini engellemez).
- **Profil taraması artık sabit 18 kaydırmayla sınırlı değil** (`ProfileScanPolicy`): en fazla
  60 kaydırma, üst üste 4 kaydırmada yeni gönderi gelmezse "Sayfa sonu" duruşu, 1000 gönderi
  üst sınırı. Durum metninde duruş nedeni gösterilir; yenilemede durgunluk sayacı sıfırlanır.
- **JSON şema sürümleme / migration** (`JsonStoreSchema`): depo dosyaları artık
  `{"version": 1, "data": ...}` zarfıyla yazılır. Eski ham biçim (v0) okunur, `migrate` çağrılır
  ve başarılı okumadan sonra zarf biçimine yükseltilir. Daha yeni sürüm (version > mevcut) dosyasına
  dokunulmaz (veri kaybı önlenir). Bozuk JSON `.corrupt` olarak saklanır, yedekten kurtarılır.

### Testler
- `StoragePolicyTest`, `DownloadDedupePolicyTest`, `ProfileScanPolicyTest`, `JsonStoreSchemaTest`
  eklendi — toplam 142 birim testi.

## [1.0.11] - 2026-12-19

### Eklenen
- **HTTP Range ile kaldığı yerden devam (resume)**: İndirmeler artık `.part` dosyasına yazılır;
  ağ kesintisi, uygulama kapanması veya tekrar denemede `Range: bytes=<offset>-` +
  `If-Range: <ETag|Last-Modified>` ile kaldığı bayttan devam eder. Sunucu aralığı yok sayarsa
  (200) dosya baştan yazılır; 416'da kısmi dosya silinip baştan başlanır. Tamamlanınca `.part`
  MediaStore'a kopyalanır ve temizlenir; hata durumunda `.part` korunur.
  Yarım kalan indirmelerin ilerlemesi (bayt) uygulama yeniden açılışında korunur
  (`requeueInterrupted`, `retry`), silinmiş kayıtlara ait yetim `.part`/`.meta` dosyaları
  temizlenir (`PartialDownloadStore.prune`).
- **WebView çıkarıcısı Instagram'ın güncel DOM yapısına uyarlandı** (`MediaExtractorJs`):
  - Medya yalnızca ana gönderi kapsamından (`article` / `[role=dialog]` / `main`) toplanır;
    önerilen gönderi küçük resimleri karışmaz.
  - Lazy-load (`data-src`, `data-srcset`) ve `srcset` desteklenir; `data:`/`blob:` atlanır.
  - JSON script taraması genişletildi: scontent adresleri (carousel/polaris medyaları dahil)
    toplanır; `carousel_media`, `xig_polaris_media`, `shortcode_media` işaretleyicileri taranır.
  - Giriş duvarı algılanır (`loginRequired`): boşuna yeniden denemek yerine kullanıcı yönlendirilir.
  - Video poster'i artık yalnızca video bulunamazsa fotoğraf olarak eklenir (video + kapak
    görseli birlikte inmez).
  - Kullanıcı adı `og:title` yoksa gönderi kapsamındaki profil bağlantısından çıkarılır.
- **Instagram carousel**: gönderi sayfasında "Sonraki" düğmesi tıklanarak diğer slaytlar
  taranır; farklı gönderiye geçilirse durur (`NEXT_CAROUSEL_SCRIPT`, en fazla 12 slayt).
- Yeniden deneme beklemesi artan gecikmeli (4 deneme); JS çıkarıcısı sözdizimi
  `node --check` ile doğrulandı.

### Testler
- `ResumePolicyTest` (Range başlığı, If-Range, Content-Range ayrıştırma, 206/200/416 kararları,
  `.part`/`.meta` deposu + yetim temizleme) ve genişletilmiş `WebExtractorScriptTest` — 118 test.

## [1.0.10] - 2026-12-19

### Düzeltilen
- **İndirme yapılamamasının ana nedeni — yanlış "hesap bağlı" tespiti**: Instagram/Facebook gibi
  platformlar anonim ziyaretçiye de `csrftoken`, `mid`, `ig_did` çerezlerini verir. Uygulama bu
  çerezleri oturum sanıp hesabı **bağlı** gösteriyor, giriş ekranını atlıyor ve giriş duvarına
  düşüyordu (boş sonuç → indirme yok). Yeni `SessionAuthPolicy` yalnızca gerçek kimlik doğrulama
  çerezlerini (`sessionid`, `c_user`, `auth_token`, `sid_tt`, ...) oturum sayar; hem OkHttp çerez
  kavanozu hem WebView çerezleri bu politikayla denetlenir.
- **"Paylaşımdan otomatik indir" hiç çalışmıyordu** (`markOpenedFromShare()` hiç çağrılmıyordu):
  `ACTION_SEND` ile gelen bağlantılar artık analiz sonrası otomatik indirilir; oturum gereken
  akışta bayrak korunur ve giriş/gizli tarayıcı sonrası toplanan medya indirilir.
- **Gizli tarayıcıda "bağlantıyı aç" butonu** platform ana sayfasını açıyordu; artık asıl bağlantıyı açar.
- **Dil seçimi süreç yeniden başlayınca kayboluyordu**: `Lang.init()` uygulama başlangıcında çağrılır.
- **Veri kaybı — atomik olmayan JSON yazımı**: `JsonFileStore` hedef dosyayı önce siliyordu; arada
  çökme tüm kayıtları siliyordu. Artık `tmp` + `fsync` + atomik taşıma; önceki dosya `.bak`
  olarak saklanır, bozuk dosya `.corrupt` olarak kopyalanıp yedekten kurtarılır.
- **Şifreli depo yoksa oturumlar düz metne yazılıyordu**: Keystore açılamazsa `persist()` çerezleri
  diske yazmaz; Ayarlar'da "Kullanılamıyor" uyarısı gösterilir.
- **Kalite tercihi (Orta/Düşük) etkisizdi**: `applyQualitySelection` varyantlar arasından seçili
  kaliteye en yakın URL'yi seçer (fotoğraf/video varyantları).
- **Reddit HLS playlist'i tek video dosyası sanılıyordu**: yalnızca `fallback_url` kullanılır;
  yalnızca `hls_url` varsa `UNSUPPORTED_CONTENT` tanılaması döner.
- **İndirme tekrar politikası motora bağlandı**: 404/410 gibi geçici olmayan 4xx hataları artık
  3 kez denenmez; süresi dolmuş CDN URL'si (401/403/404/410) için kaynak bir kez yeniden çözülüp
  taze URL ile denenir (`DownloadManagerEngine.reResolver`).
- **Güvenlik**: `usesCleartextTraffic` kapatıldı, HTTPS-only `network_security_config` eklendi.
- **OTA**: FileProvider başarısızsa `Uri.fromFile` fallback'i yerine açık hata verilir.
- Bozuk emoji karakterleri (3 ekran) düzeltildi.

### Eklenen
- `SessionAuthPolicyTest` (anonim çerezler oturum değildir), Reddit HLS yalnızca-playlist testi,
  kalite varyantı seçimi testi — toplam 111 birim testi.

## [1.0.9] - 2026-12-18

### Düzeltilen
- **Kopyalanan Instagram bağlantısından logo indirilmesi**: Sorun tek bir yerde değildi; dört katman
  birlikte çalışıyordu:
  - **Junk URL filtresi genişletildi** (`isJunkMediaUrl`): Instagram uygulama asset'lerini (logo, ikon,
    splash) `scontent.cdninstagram.com` üzerinde `t39.` yol segmentinden de servis ettiği için bu
    desen artık eleniyor; ayrıca avatar yolları (`t51.*-19`), SVG, emoji, sprite, placeholder ve
    küçük boyutlu varyantlar (`s50x50`, `64x64`, `110x110`, `240x240`) de filtreye girdi.
    Facebook fotoğrafları da `t39.*` kullandığı için bu kural **yalnızca Instagram CDN'lerine**
    uygulanıyor (`fbcdn.net` korunuyor).
  - **Kabuk sayfadaki `og:image` artık güvenilmez**: Sayfada gerçek gönderi verisi yoksa
    (`shortcode_media` / `image_versions2` / `video_versions` / Polaris işaretleri) meta etiketleri
    medya kabul edilmiyor; böylece "logo" bir gönderi gibi görünüp indirilmiyor.
  - **Gizli tarayıcı JS çıkarıcısı** aynı junk desenleriyle güncellendi (aynı IG/Facebook ayrımıyla).
  - **İndirme doğrulaması eklendi** (`MediaContentValidator`): Kaydetmeden önce yanıtın
    `Content-Type` değeri, boyut alt sınırı (logo/ikon ~< 10 KB) ve akışın ilk baytları
    (magic byte) denetleniyor. Sunucu medya yerine giriş sayfası HTML'i dönerse dosya kaydedilmiyor,
    "web sayfası döndü" hatası veriliyor.

### Eklenen
- Gizli tarayıcıda tüm adaylar elendiyse sessiz boş sonuç yerine
  "Sayfadan medya toplanamadı, giriş sonrası tekrar deneyin" mesajı gösteriliyor.
- `MediaContentValidatorTest` (içerik/başlık/magic byte doğrulaması) ve genişletilmiş
  `InstagramLogoFilterTest` (kabuk `og:image`, `t39.*` asset, Facebook regresyonu).
- Doğrulama hataları deterministiktir: aynı URL 3 kez yeniden denenmez, hata mesajı kullanıcıya gösterilir.

## [1.0.8] - 2026-12-18

### Düzeltilen
- **Instagram logosu inen "medya" sorunu**: Girişsiz Instagram istekleri yalnızca statik kabuk
  (`static.cdninstagram.com/rsrc.php/...` logo/ikon, `t51.2885-19` profil avatarı, `s150x150` küçük
  görseller) döndürüyordu; `InstagramParser` artık bunları `isJunkMediaUrl` ile eler, `extractFromInlineRegex`
  yalnızca gerçek `scontent` içerik URL'lerini alır, `ExtractionDiagnostics` bu kabuğu `LOGIN_REQUIRED` sayar.
- **Kopyalanan bağlantıların resimleri inmiyordu**: hızlı yol medya bulamayınca uygulama otomatik olarak
  (oturum varsa) gizli tarayıcıda sayfayı açıp gerçek gönderi medyasını toplar; oturum yoksa önce giriş
  ekranını açar, giriş sonrası bağlantıyı yeniden çözer. Gizli tarayıcı JS çıkarıcısı da logo/avatar/statik
  asset'leri filtreler, sayfa geç yüklenirse birkaç kez yeniden dener.

## [1.0.7] - 2026-12-18

### Düzeltilen
- **Bağlantı sonundaki `==`**: `LinkUtils.cleanUrl` kopyalama sonrası eklenen `==` / `=` ekini ve takip
  parametrelerini (`igsh`, `utm_*`, `img_index` vb.) temizler; `normalizeForFetch` Instagram linkini sadeleştirir.
- **Carousel fotoğrafları**: `ScraperRepository.dedupeItems` artık yalnızca `?` öncesi path'e değil tam URL'ye
  bakar; farklı sorgu/parçalı 10+ fotoğraf tek medyaya düşmez (12 medya = 12 farklı fotoğraf).
- **Orijinal dosya adı**: İndirilenler artık `makay_xxx` / `instagram_@user_photo_...` olarak değil,
  içerik açıklaması → URL'deki anlamlı ad → `kullanici_shortcode` sırasıyla adlandırılır (`nasa_DhDhSkbDZNc.jpg`,
  `Gün batımı manzarası.jpg`). `saveOriginalName` varsayılanı açık.

### Eklenen
- **Otomatik yapıştır + çöz + indir**: Ana Sayfa pano otomatik algılaması artık bağlantıyı otomatik yapıştırıp
  çözer (uygulama öne her geldiğinde, aynı link için tekrar etmez); paylaş menüsünden açılışta otomatik indirme.
- `LinkCleanTest`: `==` temizliği, `normalizeForFetch` ve dedupe davranışı testleri.

## [1.0.4] - 2026-12-18

### Değişen
- `APK-Hazirla.bat`: yeni sürüm yayınlandıktan sonra **eski GitHub release'leri ve tag'leri silinir**
  (MakayCleaner ile aynı mantık: `gh release delete --cleanup-tag` + `gh api -X DELETE .../git/refs/tags/...`);
  sunucuda yalnızca son sürüm kalır.
- `DownloadsRepository` tekil örnek (`get()`): indirme motoru ve arayüz aynı kuyruğu paylaşır.

## [1.0.3] - 2026-12-18

### Düzeltilen
- Türkçe karakter bozulması (mojibake) tüm `.kt` kaynaklarında giderildi (`Ä±`, `ÅŸ`, `ÄŸ`, `Ã¼`, `Ã¶`, `â€”` vb.).
- İndirme kuyruğu UI ile aynı depoyu paylaşmıyordu; `DownloadsRepository.get()` tekil örneği ile düzeltildi.
- İndirme tamamlandı/başarısız anlık bildirimi eklendi (`completedNotice` / `failedNotice`).

## [1.0.1] - 2026-12-17

### Eklenen
- Tam TR/EN arayüz: `L10n` çeviri tablosu, `loc()`/`tr()` yardımcıları, Ayarlar'da anında dil değişimi
  (`restartForLanguage`), `L10nCoverageTest` kapsam testi.
- WorkManager tabanlı arka plan kuyruğu: `QueuedDownloadWorker` (süreç sonrası/arka plan kuyruk devamı
  ve 15 dk ağ güvenlik ağı).
- ZIP arşivleme ilerleme bildirimi (öğe sayısı bazlı) ve `ZipArchiver` ilerleme geri çağrısı.
- WebView çerezleri her sayfa yüklemesinde (gizli tarayıcı) çerez kavanozuna senkronlanır.
- Cihaz testleri genişletildi (`AppContextInstrumentedTest`: ayrıştırma hattı + bağlantı çözme).
- Filtreli toplu seçim (`setSelectionForVisible`).

### Değişen
- **Pro kapısı tamamen kaldırıldı.** MakaySave tüm özellikleriyle **ücretsizdir**; `PRO_GATING_ENABLED`,
  `PRO_UNLOCK_CODE_SHA256`, `ProManager`, `ProScreen`, `AppScreen.Pro` ve ilgili BuildConfig alanları
  silindi. Pro özellik ilerleyen süreçte ayrı bir planla değerlendirilecektir.
- README: lisans modeli (ücretsiz) ve güncel test/özellik durumu.

## [1.0.0] — 2026-12-17

### Eklenen
- Instagram, TikTok, Facebook, X (Twitter), YouTube, Pinterest, Threads, Reddit, LinkedIn, Snapchat
  ve genel web sayfalarından fotoğraf, video, GIF ve ses indirme.
- Hibrit ayrıştırma: hızlı HTTP + gömülü JSON/meta ayrıştırıcıları ve yedek gizli WebView JS çıkarıcısı.
- Bağlantı çözme: tür filtreleri, toplu seçim, kalite varyantı seçici, tam ekran önizleme
  (fotoğraf + ExoPlayer video).
- Hesaplar: platform başına gizli WebView girişi, oturum çerezlerinin Android Keystore ile
  şifreli saklanması, WebView çerezleri ↔ OkHttp çerez kavanozu köprüsü.
- Profil listeleme ve otomatik kaydırmalı profil taraması (gönderi/Reels bağlantıları).
- İndirme kuyruğu: eşzamanlılık sınırı, iptal, 3 denemeli tekrar, 401/403/407/410'da oturumlu
  yeniden deneme, Wi-Fi zorunluluğu, ağ geri geldiğinde otomatik devam, ön plan bildirimi.
- Uygulama içi medya galerisi (platform/tür filtreleri, MediaStore taraması).
- Toplu ZIP arşivi (tamamlanan indirmelerden), paylaşımdan otomatik indirme seçeneği.
- Ayrıştırma teşhisi: bot doğrulaması, giriş duvarı, gizli hesap, bölgesel engel, bulunamadı,
  istek sınırı ayrımı ve eyleme dönük öneriler; canlı HTML test aracı (`ParserDiagnostics`).
- PIN + biyometrik uygulama kilidi (PBKDF2, 5 denemede bekleme, arka plan sonrası yeniden kilit).
- Pro kapısı altyapısı (`PRO_GATING_ENABLED`, `PRO_UNLOCK_CODE_SHA256`) ve Pro ekranı.
- Kullanım koşulları, gizlilik ve platform bağımsızlığı ekranı.
- Android TV / Leanback D-pad odak modu ve TV banner'ı.
- Uygulama içi dil altyapısı (Türkçe / İngilizce).
- GitHub Releases OTA: URL allowlist, yönlendirme doğrulama, SHA-256, paket adı, versionCode ve
  imza kontrolü; açılışta bildirim + diyalog, Ayarlar'dan manuel kontrol.
- GitHub Actions CI: birim testleri + debug ve release derleme.

### Güvenlik
- Oturum çerezleri Android Keystore (AES-256-GCM) ile şifreli; `allowBackup=false`.
- OTA güncellemeleri yalnızca `makaydestek/Makay-Save` release asset'lerinden, çok katmanlı
  doğrulama sonrası kurulur.
