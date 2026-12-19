package com.makay.save

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.makay.save.ui.SaveApp
import com.makay.save.ui.SaveViewModel
import com.makay.save.ui.theme.MakaySaveTheme
import com.makay.save.util.LinkUtils

/**
 * Tek aktivite: Compose iskeleti (SaveApp) + gelen paylaşım/bağlantı işleme.
 * - ACTION_SEND (metin paylaşımı): paylaşılan metindeki URL'yi açar
 * - ACTION_VIEW: tıklanan sosyal medya bağlantısını açar
 */
class MainActivity : FragmentActivity() {

    private var pendingLink by mutableStateOf<String?>(null)
    /** Bağlantı paylaş menüsünden (ACTION_SEND) mi geldi? Otomatik indirme akışı için. */
    private var pendingFromShare by mutableStateOf(false)

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* sonuç yoksa bildirim sessiz kalır */ }

    private val storagePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* eski Android yazma izni; reddedilirse MediaStore yine kaydeder */ }

    private val _updatePromptToken = mutableLongStateOf(0L)
    private val _updateFromNotification = mutableStateOf(false)
    private val _updateAutoDownload = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        consumeIntent(intent)
        consumeUpdateIntent(intent)

        setContent {
            val vm = ViewModelProvider(
                this@MainActivity,
                SaveViewModel.Factory(application)
            )[SaveViewModel::class.java]
            val settings by vm.settings.collectAsStateWithLifecycle()
            val darkTheme = when (settings.themeMode) {
                com.makay.save.data.model.SaveSettings.THEME_LIGHT -> false
                com.makay.save.data.model.SaveSettings.THEME_DARK -> true
                else -> androidx.compose.foundation.isSystemInDarkTheme()
            }
            MakaySaveTheme(darkTheme = darkTheme) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    Box(Modifier.fillMaxSize()) {
                        SaveApp(
                            vm = vm,
                            initialLink = pendingLink,
                            initialLinkFromShare = pendingFromShare,
                            onInitialLinkConsumed = {
                                pendingLink = null
                                pendingFromShare = false
                            }
                        )
                        com.makay.save.update.AppUpdateHost(
                            openFromNotification = _updateFromNotification.value,
                            autoDownload = _updateAutoDownload.value,
                            promptToken = _updatePromptToken.longValue,
                            blocked = false
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeIntent(intent)
        consumeUpdateIntent(intent)
    }

    private fun consumeUpdateIntent(intent: Intent?) {
        if (intent == null) return
        val show = intent.getBooleanExtra(com.makay.save.update.AppUpdateRepository.EXTRA_SHOW_UPDATE, false)
        if (!show) return
        val auto = intent.getBooleanExtra(com.makay.save.update.AppUpdateRepository.EXTRA_AUTO_DOWNLOAD, false)
        intent.removeExtra(com.makay.save.update.AppUpdateRepository.EXTRA_SHOW_UPDATE)
        intent.removeExtra(com.makay.save.update.AppUpdateRepository.EXTRA_AUTO_DOWNLOAD)
        intent.removeExtra(com.makay.save.update.AppUpdateRepository.EXTRA_UPDATE_TAG)
        _updateFromNotification.value = true
        _updateAutoDownload.value = auto
        _updatePromptToken.longValue = System.currentTimeMillis()
    }

    private fun consumeIntent(intent: Intent?) {
        if (intent == null) return
        val fromShare = intent.action == Intent.ACTION_SEND || intent.action == Intent.ACTION_SEND_MULTIPLE
        val link = when (intent.action) {
            Intent.ACTION_SEND -> {
                val text = intent.getStringExtra(Intent.EXTRA_TEXT)
                LinkUtils.extractFirstUrl(text)
                    ?: LinkUtils.extractFirstUrl(intent.getStringExtra(Intent.EXTRA_SUBJECT))
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                // Çoklu paylaşım: metin listesindeki ilk bağlantı alınır
                val texts = intent.getStringArrayListExtra(Intent.EXTRA_TEXT)
                texts?.firstNotNullOfOrNull { LinkUtils.extractFirstUrl(it) }
                    ?: LinkUtils.extractFirstUrl(intent.getStringExtra(Intent.EXTRA_SUBJECT))
            }
            Intent.ACTION_VIEW -> intent.dataString ?: intent.data?.toString()
            else -> null
        }
        if (!link.isNullOrBlank()) {
            pendingLink = link
            pendingFromShare = fromShare
        }
    }

    override fun onStop() {
        super.onStop()
        // Arka plana geçerken hâlâ bekleyen kuyruk varsa WorkManager'a devret (süreç ölse de sürsün)
        runCatching {
            val app = application as? MakaySaveApplication ?: return@runCatching
            if (app.downloadsRepo.getActive().isNotEmpty()) {
                com.makay.save.worker.QueuedDownloadWorker.schedulePump(this, "background")
            }
        }
    }

    /** Android 13+ bildirim izni; izin yoksa istenir. */
    fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        runCatching { notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
    }

    /** Android 9 ve altı: Pictures klasörüne yazma izni (opsiyonel). */
    fun requestLegacyStorageIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return
        if (checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED) return
        runCatching { storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE) }
    }
}
