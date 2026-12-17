# Değişiklik Günlüğü

Tüm önemli değişiklikler bu dosyada sürüm bazında listelenir.
Biçim: [Keep a Changelog](https://keepachangelog.com/tr/1.1.0/) · Sürümleme: SemVer (`VERSION.txt`).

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
