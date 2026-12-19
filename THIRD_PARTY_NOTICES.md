# Üçüncü Taraf Bileşenler / Third-Party Notices

MakaySave aşağıdaki açık kaynak kütüphaneleri kullanır. Her kütüphane kendi lisansına tabidir;
lisans metinleri ilgili projelerin depolarında bulunur.

| Bileşen | Lisans |
|---|---|
| AndroidX (Core, Lifecycle, Activity, Fragment, WorkManager, DataStore, Security Crypto, Biometric, Media3 ExoPlayer) | Apache 2.0 |
| Jetpack Compose (UI, Material3, Animation) | Apache 2.0 |
| Kotlin & Coroutines | Apache 2.0 |
| OkHttp | Apache 2.0 |
| Gson | Apache 2.0 |
| Jsoup | MIT |
| Coil (coil-compose, coil-video) | Apache 2.0 |
| Media3 ExoPlayer | Apache 2.0 |
| Core Splashscreen | Apache 2.0 |

Uygulama kaynak kodunda bu kütüphanelere ait lisans metinleri paketleme aşamasında
`META-INF/LICENSE*` dosyalarından çıkarılır (`app/build.gradle.kts`, `packaging.resources.excludes`).
Dağıtım öncesi, gerekli görülen lisans metinleri için `THIRD_PARTY_LICENSES` dosyası
oluşturulmalıdır (bkz. `docs/PLAY-STORE.md`).
