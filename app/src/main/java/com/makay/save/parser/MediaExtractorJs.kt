package com.makay.save.parser

/**
 * Gizli WebView içinde çalıştırılan JS çıkarıcı.
 * - Gönderi/Reels/Hikâye: medya URL'leri (meta, kapsamlı DOM, performance, gömülü JSON)
 * - Profil: gönderi/Reels bağlantıları (DOM + sonsuz kaydırma sonrası)
 * - Genel: og:video / og:image / img kaynakları
 * Sonuç: pageUrl, username, title, caption, media[], posts[], hasMore, loginRequired
 * içeren JSON string.
 *
 * Instagram uyarlaması:
 * - Medya yalnızca ana gönderi kapsamından (article/main/dialog) toplanır; önerilen
 *   gönderiler / keşfet küçük resimleri karışmaz.
 * - Lazy-load img (data-src / data-srcset) ve srcset desteklenir; data:/blob: atlanır.
 * - JSON script taraması genişletildi: scontent URL'leri (carousel dahil) toplanır.
 * - Video poster'i yalnızca video bulunamazsa fotoğraf olarak eklenir.
 * - Performans kaynaklarından önce yalnızca videolar alınır; görseller yalnızca
 *   başka hiçbir kaynaktan medya gelmezse yedek olarak kullanılır.
 * - Giriş duvarı görülürse loginRequired=true döner.
 *
 * Not: Bu dosya Kotlin derleyicisine JS metni olarak gider; tüm ters bölü ifadeleri
 * gerçek JS kaçışlarıdır. Yorumlarda kesme işareti ve süslü parantez KULLANMAYIN
 * (parantez dengesi testi yorumları da tarar).
 */
object MediaExtractorJs {

    /** Instagram gönderi sayfasında carousel sonraki slayta geçer ('1' = tıklandı). */
    val NEXT_CAROUSEL_SCRIPT: String = """
    (function () {
      try {
        function visible(el) {
          if (!el) return false;
          var r = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
          return !r || (r.width > 0 && r.height > 0);
        }
        function clickBtn(btn) {
          if (!btn || btn.disabled) return false;
          if ((btn.getAttribute('aria-disabled') || '') === 'true') return false;
          if (!visible(btn)) return false;
          btn.click();
          return true;
        }
        var labels = ['next', 'sonraki', 'ileri', 'next slide', 'ileri git'];
        var scope = document.querySelector('article') || document.querySelector('[role="dialog"]') || document.querySelector('main') || document.body;
        var buttons = scope.querySelectorAll('button, div[role="button"]');
        for (var i = 0; i < buttons.length; i++) {
          var b = buttons[i];
          var a = (b.getAttribute('aria-label') || b.getAttribute('title') || '').toLowerCase();
          for (var l = 0; l < labels.length; l++) {
            if (a.indexOf(labels[l]) >= 0) {
              if (clickBtn(b)) return '1';
            }
          }
        }
        var svgs = scope.querySelectorAll('svg[aria-label]');
        for (var j = 0; j < svgs.length; j++) {
          var al = (svgs[j].getAttribute('aria-label') || '').toLowerCase();
          for (var k = 0; k < labels.length; k++) {
            if (al.indexOf(labels[k]) >= 0) {
              var parent = svgs[j].closest ? svgs[j].closest('button, div[role="button"]') : null;
              if (clickBtn(parent)) return '1';
            }
          }
        }
        return '';
      } catch (e) {
        return '';
      }
    })()
    """.trimIndent()

    val SCRIPT: String = """
    (function () {
      try {
        var out = {
          pageUrl: location.href,
          title: document.title || '',
          caption: '',
          username: '',
          media: [],
          posts: [],
          hasMore: false,
          loginRequired: false
        };
        var seenMedia = {};
        var seenPosts = {};
        var path = location.pathname || '/';

        function clean(u) {
          if (!u || typeof u !== 'string') return '';
          u = u.trim();
          var first = u.charAt(0);
          if (first === '"' || first === "'") u = u.substring(1);
          var last = u.charAt(u.length - 1);
          if (last === '"' || last === "'") u = u.substring(0, u.length - 1);
          u = u.trim();
          u = u.split('\\u0026').join('&').split('\\u003d').join('=').split('\\/').join('/');
          if (u.indexOf('//') === 0) u = 'https:' + u;
          return u;
        }

        function isUsableUrl(u) {
          if (!u || typeof u !== 'string') return false;
          if (u.indexOf('http') !== 0) return false;
          if (/avatar|emoji|rsrc\.php|static\.cdninstagram|\/static\/|\/logo|logo\.|logo_|icon\.|icon_|favicon|apple-touch|splash|splash-screen|\.svg|\.css|sprite|placeholder|interstitial|blank\.gif|2885-19|\/t\d+\.\d+(?:\.\d+)?-19\/|s150x150|150x150|s320x320|320x320|s50x50|50x50|64x64|110x110|240x240/i.test(u)) return false;
          if (/cdninstagram\.com/i.test(u) && /\/t39\./i.test(u)) return false;
          return true;
        }

        function addMedia(url, type) {
          try {
            url = clean(url);
            if (!isUsableUrl(url)) return;
            if (seenMedia[url]) return;
            seenMedia[url] = type || 'photo';
            out.media.push({ url: url, type: type || 'photo' });
          } catch (e) {}
        }

        function addPost(url) {
          try {
            if (!url || typeof url !== 'string') return;
            if (url.indexOf('http') !== 0) return;
            url = url.split('?')[0];
            url = url.replace(/\/+$/g, '');
            if (seenPosts[url]) return;
            seenPosts[url] = true;
            out.posts.push({ url: url });
          } catch (e) {}
        }

        function isVideoUrl(u) {
          return /\.mp4|\.webm|\.mov|mime_type=video|video\.twimg|googlevideo|videoplayback/i.test(u || '');
        }
        function isImageUrl(u) {
          if (/2885-19|rsrc\.php|static\.cdninstagram|\/static\/|s150x150|150x150|s320x320|320x320|\.svg|sprite|placeholder|interstitial/i.test(u || '')) return false;
          if (/cdninstagram\.com/i.test(u || '') && /\/t39\./i.test(u || '')) return false;
          return /\.(jpg|jpeg|png|webp|heic)|scontent|cdninstagram|fbcdn|twimg|pinimg|redd|tiktokcdn/i.test(u || '');
        }

        function meta(name) {
          var m = document.querySelector('meta[property="' + name + '"], meta[name="' + name + '"]');
          return m ? (m.getAttribute('content') || '') : '';
        }
        var ogVideo = meta('og:video') || meta('og:video:url') || meta('og:video:secure_url') || meta('twitter:player:stream');
        var ogImage = meta('og:image') || meta('og:image:url') || meta('twitter:image');
        if (ogVideo) addMedia(ogVideo, 'video');
        if (ogImage) addMedia(ogImage, 'photo');
        out.caption = meta('og:description') || meta('twitter:description') || meta('description') || '';
        var uMatch = (meta('og:title') || '').match(/\(@([A-Za-z0-9._]+)\)/);
        if (uMatch) out.username = uMatch[1];

        // Ana medya kapsami: gonderi sayfasinda article / dialog / main onceliklidir.
        // Onun disindaki onerilen gonderi kucuk resimleri toplanmaz.
        function mainScope(excludeProfileGrid) {
          try {
            var el = document.querySelector('article') ||
              document.querySelector('main article') ||
              document.querySelector('[role="dialog"] article');
            if (el) return el;
            if (!excludeProfileGrid) {
              var dlg = document.querySelector('[role="dialog"]');
              if (dlg) return dlg;
            }
            var main = document.querySelector('main');
            if (main) return main;
          } catch (e) {}
          return document.body;
        }

        function isProfilePath() {
          return /^\/[A-Za-z0-9._]+\/?$/.test(path) ||
            /^\/@[A-Za-z0-9._]+\/?$/.test(path) ||
            /^\/[A-Za-z0-9._]+\/(reels|videos|media)\/?$/.test(path) ||
            /^\/user\//.test(path) || /^\/u\//.test(path) || /^\/profile\//.test(path) ||
            /^\/channel\//.test(path);
        }

        function bestFromSrcset(srcset) {
          if (!srcset) return '';
          var parts = srcset.split(',');
          var best = '', bestW = -1;
          for (var k = 0; k < parts.length; k++) {
            var seg = parts[k].trim().split(/\s+/);
            if (!seg[0]) continue;
            var w = parseInt((seg[1] || '0').replace(/[^0-9]/g, ''), 10) || 0;
            if (w > bestW) { bestW = w; best = seg[0]; }
          }
          return best;
        }

        var posters = [];

        function collectDom(root, requireLarge) {
          if (!root) return;
          try {
            var vids = root.querySelectorAll('video, video source');
            for (var i = 0; i < vids.length; i++) {
              var v = vids[i];
              var src = v.currentSrc || v.src || v.getAttribute('src') || '';
              if (src && src.indexOf('blob:') !== 0 && src.indexOf('data:') !== 0) addMedia(src, 'video');
              var poster = v.getAttribute ? (v.getAttribute('poster') || '') : '';
              if (poster && poster.indexOf('http') === 0) posters.push(poster);
            }
            var imgs = root.querySelectorAll('img');
            for (var j = 0; j < imgs.length; j++) {
              var img = imgs[j];
              // Kucuk render edilen gorseller avatar/ikon olabilir; gonderi medyasi genelde >= 200px
              if (requireLarge) {
                var nw = img.naturalWidth || 0;
                if (nw > 0 && nw < 200) continue;
                var cw = img.clientWidth || 0;
                if (nw === 0 && cw > 0 && cw < 120) continue;
              }
              var cands = [];
              cands.push(img.currentSrc || '');
              cands.push(img.src || '');
              cands.push(img.getAttribute('src') || '');
              cands.push(img.getAttribute('data-src') || '');
              cands.push(bestFromSrcset(img.srcset || ''));
              cands.push(bestFromSrcset(img.getAttribute('data-srcset') || ''));
              for (var c = 0; c < cands.length; c++) {
                var s = clean(cands[c]);
                if (!s || s.indexOf('http') !== 0) continue;
                if (s.indexOf('data:') === 0 || s.indexOf('blob:') === 0) continue;
                addMedia(s, 'photo');
              }
            }
          } catch (e) {}
        }

        var profilePage = isProfilePath();
        var scope = mainScope(profilePage);
        collectDom(scope, true);

        // Lazy-load / gizli kalan resimler icin tum belge yalnizca kapsam bos kaldiysa taranir
        var domCount = out.media.length;
        try {
          var perfVideos = [], perfImages = [];
          var resources = performance.getEntriesByType('resource');
          for (var r = 0; r < resources.length; r++) {
            var name = resources[r].name || '';
            if (!name) continue;
            if (isVideoUrl(name)) perfVideos.push(name);
            else if (isImageUrl(name)) perfImages.push(name);
          }
          for (var pv = 0; pv < perfVideos.length; pv++) addMedia(perfVideos[pv], 'video');
          if (out.media.length === 0 && domCount === 0) {
            for (var pi = 0; pi < perfImages.length && pi < 20; pi++) addMedia(perfImages[pi], 'photo');
          }
        } catch (e) {}

        function scanRegex(text, re, type, limit) {
          var rx = new RegExp(re + 'g');
          var mm;
          var count = 0;
          while ((mm = rx.exec(text)) !== null && count < limit) {
            count++;
            addMedia(mm[1], type);
            if (rx.lastIndex <= 0) break;
          }
        }

        function scanScontent(text) {
          try {
            var rx = /"https:[^"]*scontent[^"]*"/g;
            var mm;
            var count = 0;
            while ((mm = rx.exec(text)) !== null && count < 40) {
              count++;
              var raw = mm[0];
              var u = clean(raw.substring(1, raw.length - 1));
              if (!u) continue;
              if (isVideoUrl(u)) addMedia(u, 'video');
              else if (isImageUrl(u)) addMedia(u, 'photo');
            }
          } catch (e) {}
        }

        function scanJsonText(text) {
          if (!text || text.length < 20) return;
          var q = '([^' + '"' + ']+)';
          scanRegex(text, '"video_url"\\s*:\\s*"' + q + '"', 'video', 8);
          scanRegex(text, '"playable_url(?:_quality_hd)?"\\s*:\\s*"' + q + '"', 'video', 8);
          scanRegex(text, '"video_versions"\\s*:\\s*\\[[^\\]]*?"url"\\s*:\\s*"' + q + '"', 'video', 8);
          scanRegex(text, '"url"\\s*:\\s*"(https:[^"]*(?:tiktokcdn|byteoversea|muscdn)[^"]*)"', 'video', 8);
          scanRegex(text, '"hd_src"\\s*:\\s*"' + q + '"', 'video', 4);
          scanRegex(text, '"browser_native_hd_url"\\s*:\\s*"' + q + '"', 'video', 4);
          scanRegex(text, '"(?:contentUrl|url)"\\s*:\\s*"(https:[^"]*\\.mp4[^"]*)"', 'video', 8);
          scanRegex(text, '"display_url"\\s*:\\s*"' + q + '"', 'photo', 8);
          scanRegex(text, '"image_versions2"\\s*:\\s*\\{[^}]*?"candidates"\\s*:\\s*\\[[^\\]]*?"url"\\s*:\\s*"' + q + '"', 'photo', 8);
          scanRegex(text, '"originCover"\\s*:\\s*"' + q + '"', 'photo', 4);
          // Carousel / polaris medya: tum scontent adresleri (video ve foto)
          if (text.indexOf('scontent') >= 0) scanScontent(text);
        }

        try {
          var scripts = document.querySelectorAll('script');
          for (var si = 0; si < scripts.length; si++) {
            var body = scripts[si].textContent || '';
            if (body.length < 50) continue;
            if (body.indexOf('video_url') < 0 && body.indexOf('playable_url') < 0 &&
                body.indexOf('image_versions2') < 0 && body.indexOf('playAddr') < 0 &&
                body.indexOf('hd_src') < 0 && body.indexOf('adaptiveFormats') < 0 &&
                body.indexOf('video_versions') < 0 && body.indexOf('browser_native') < 0 &&
                body.indexOf('carousel_media') < 0 && body.indexOf('xig_polaris_media') < 0 &&
                body.indexOf('shortcode_media') < 0 && body.indexOf('display_url') < 0) continue;
            scanJsonText(body);
          }
        } catch (e) {}

        // Kapsam DOM bos kaldiysa tum belgeyi (kucuk resim filtresiyle) dene
        if (out.media.length === 0 && !profilePage) {
          collectDom(document.body, true);
        }

        // Video posterleri yalnizca hic video yoksa fotograf olarak eklenir
        var hasVideo = false;
        for (var hv = 0; hv < out.media.length; hv++) {
          if (out.media[hv].type === 'video') { hasVideo = true; break; }
        }
        if (!hasVideo && posters.length > 0) {
          for (var po = 0; po < posters.length && po < 4; po++) addMedia(posters[po], 'photo');
        }

        // Kullanici adi: og:title yoksa gonderi kapsamindaki profil baglantisindan
        if (!out.username) {
          try {
            var ulinks = scope.querySelectorAll('a[href]');
            for (var ui = 0; ui < ulinks.length && ui < 16; ui++) {
              var uh = ulinks[ui].getAttribute('href') || '';
              var um = uh.match(/^\/([A-Za-z0-9._]{2,30})\/?$/);
              if (um && !/^(p|reel|reels|tv|explore|accounts|stories|direct|about|legal|developer)$/i.test(um[1])) {
                out.username = um[1];
                break;
              }
            }
          } catch (e) {}
        }

        // Profil sayfasi: gonderi baglantilari
        try {
          if (profilePage) {
            var anchors = document.querySelectorAll('a[href]');
            for (var a = 0; a < anchors.length; a++) {
              var h = anchors[a].href || '';
              if (/instagram\.com\/(p|reel|reels|tv)\//.test(h)) addPost(h);
              else if (/tiktok\.com\/@[^\/]+\/(video|photo)\//.test(h)) addPost(h);
              else if (/facebook\.com\/[^\/]+\/(videos|posts|reel|photos)\//.test(h)) addPost(h);
              else if (/pinterest\.com\/pin\//.test(h)) addPost(h);
              else if (/youtube\.com\/shorts\//.test(h)) addPost(h);
            }
            var pm = path.match(/^\/(@?[A-Za-z0-9._]+)/);
            if (pm) out.username = out.username || pm[1].replace(/^@/, '');
            if (document.querySelector('[role="progressbar"], [data-testid="loader"]')) out.hasMore = true;
          }
        } catch (e) {}

        // Giris duvari: medya yok ve sayfada giris formu/duvari var
        try {
          if (out.media.length === 0 && out.posts.length === 0) {
            var hasPass = document.querySelector('input[type="password"]');
            var hasUser = document.querySelector('input[name="username"], input[name="email"]');
            var hasLoginLink = document.querySelector('a[href*="/accounts/login"], a[href*="/login"]');
            var bodyText = (document.body && document.body.innerText) ? document.body.innerText.toLowerCase() : '';
            if ((hasPass && hasUser) ||
                (hasLoginLink && (bodyText.indexOf('log in') >= 0 || bodyText.indexOf('giris yap') >= 0 || bodyText.indexOf('giriş yap') >= 0))) {
              out.loginRequired = true;
            }
          }
        } catch (e) {}

        return JSON.stringify(out);
      } catch (e) {
        return JSON.stringify({ pageUrl: location.href, title: '', caption: '', username: '', media: [], posts: [], hasMore: false, loginRequired: false, error: String(e) });
      }
    })()
    """.trimIndent()
}
