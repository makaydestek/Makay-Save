package com.makay.save.parser

/**
 * Gizli WebView içinde çalıştırılan JS çıkarıcı.
 * - Gönderi/Reels/Hikâye: medya URL'leri (meta, DOM, performance kaynakları, gömülü JSON)
 * - Profil: gönderi/Reels bağlantıları (DOM + sonsuz kaydırma sonrası)
 * - Genel: og:video / og:image / img kaynakları
 * Sonuç: pageUrl, username, title, caption, media[], posts[], hasMore içeren JSON string.
 *
 * Not: Bu dosya Kotlin derleyicisine JS metni olarak gider; tüm ters bölü ifadeleri
 * gerçek JS kaçışlarıdır.
 */
object MediaExtractorJs {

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
          hasMore: false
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

        function addMedia(url, type) {
          try {
            url = clean(url);
            if (url.indexOf('http') !== 0) return;
            if (/avatar|emoji|rsrc\.php|static\.cdninstagram|\/static\/|\/logo|logo\.|logo_|icon\.|icon_|favicon|apple-touch|splash|splash-screen|\.svg|\.css|sprite|placeholder|interstitial|blank\.gif|2885-19|\/t\d+\.\d+(?:\.\d+)?-19\/|s150x150|150x150|s320x320|320x320|s50x50|50x50|64x64|110x110|240x240/i.test(url)) return;
            // Instagram uygulama assetleri (logo vb.) scontent.cdninstagram.com/v/t39. yolundadir.
            // Facebook fotograflari da t39. kullanir ama fbcdn.net hostundadir; yalnizca IG CDN elenir.
            if (/cdninstagram\.com/i.test(url) && /\/t39\./i.test(url)) return;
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
          return /\.mp4|\.webm|\.mov|playable_url|video_url|mime_type=video|video\.twimg|googlevideo|videoplayback/i.test(u || '');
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
        out.caption = meta('og:description') || meta('twitter:description') || '';
        var uMatch = (meta('og:title') || '').match(/\(@([A-Za-z0-9._]+)\)/);
        if (uMatch) out.username = uMatch[1];

        try {
          var vids = document.querySelectorAll('video, source');
          for (var i = 0; i < vids.length; i++) {
            var v = vids[i];
            var src = v.currentSrc || v.src || v.getAttribute('src') || '';
            if (src) addMedia(src, 'video');
            var poster = v.getAttribute ? v.getAttribute('poster') : '';
            if (poster) addMedia(poster, 'photo');
          }
          var imgs = document.querySelectorAll('img');
          for (var j = 0; j < imgs.length; j++) {
            var img = imgs[j];
            var s = img.currentSrc || img.src || '';
            if (!s) continue;
            // Küçük render edilen görseller avatar/ikon olabilir; gönderi medyası genelde >= 200px
            var nw = img.naturalWidth || 0;
            if (nw > 0 && nw < 200) continue;
            addMedia(s, 'photo');
            var srcset = img.srcset || '';
            if (srcset) {
              var parts = srcset.split(',');
              var best = '', bestW = -1;
              for (var k = 0; k < parts.length; k++) {
                var seg = parts[k].trim().split(/\s+/);
                if (!seg[0]) continue;
                var w = parseInt((seg[1] || '0').replace(/[^0-9]/g, ''), 10) || 0;
                if (w > bestW) { bestW = w; best = seg[0]; }
              }
              if (best) addMedia(best, 'photo');
            }
          }
        } catch (e) {}

        try {
          var resources = performance.getEntriesByType('resource');
          for (var r = 0; r < resources.length; r++) {
            var name = resources[r].name || '';
            if (!name) continue;
            if (isVideoUrl(name)) addMedia(name, 'video');
            else if (isImageUrl(name)) addMedia(name, 'photo');
          }
        } catch (e) {}

        try {
          var scripts = document.querySelectorAll('script');
          for (var si = 0; si < scripts.length; si++) {
            var body = scripts[si].textContent || '';
            if (body.length < 50) continue;
            if (body.indexOf('video_url') < 0 && body.indexOf('playable_url') < 0 &&
                body.indexOf('image_versions2') < 0 && body.indexOf('playAddr') < 0 &&
                body.indexOf('hd_src') < 0 && body.indexOf('adaptiveFormats') < 0 &&
                body.indexOf('video_versions') < 0 && body.indexOf('browser_native') < 0) continue;
            scanJsonText(body);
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
        }

        try {
          var isProfile = /^\/[A-Za-z0-9._]+\/?$/.test(path) ||
            /^\/@[A-Za-z0-9._]+\/?$/.test(path) ||
            /^\/[A-Za-z0-9._]+\/(reels|videos|media)\/?$/.test(path) ||
            /^\/user\//.test(path) || /^\/u\//.test(path) || /^\/profile\//.test(path) ||
            /^\/channel\//.test(path);
          if (isProfile) {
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

        return JSON.stringify(out);
      } catch (e) {
        return JSON.stringify({ pageUrl: location.href, title: '', caption: '', username: '', media: [], posts: [], hasMore: false, error: String(e) });
      }
    })()
    """.trimIndent()
}
