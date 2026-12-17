package com.makay.save.worker

import android.content.Context
import com.makay.save.data.DownloadsRepository
import com.makay.save.data.model.DownloadRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** İndirilen (done) kayıtları tek bir ZIP dosyasına toplayan yardımcı. */
object ZipAssistant {

    data class Result(val success: Boolean, val message: String, val archivePath: String? = null, val entryCount: Int = 0)

    suspend fun archiveDone(context: Context, repo: DownloadsRepository, onProgress: ((Int, Long) -> Unit)? = null): Result = withContext(Dispatchers.IO) {
        val done = repo.records.value.filter { it.status == DownloadRecord.STATUS_DONE && !it.localPath.isNullOrBlank() }
        if (done.isEmpty()) return@withContext Result(false, "Arşivlenecek tamamlanmış indirme yok")
        val zipName = "MakaySave_${System.currentTimeMillis() / 1000}.zip"
        try {
            val result = ZipArchiver.archive(
                context = context,
                localPaths = done.map { it.localPath!! },
                zipName = zipName,
                onProgress = onProgress,
                readEntry = { path ->
                    val record = done.firstOrNull { it.localPath == path }
                    ZipArchiver.openByDisplayPath(context, path, record?.type ?: com.makay.save.data.model.MediaType.PHOTO)
                }
            )
            Result(true, "${result.entryCount} dosya arşivlendi: ${result.displayPath}", result.displayPath, result.entryCount)
        } catch (e: Exception) {
            Result(false, "Arşiv oluşturulamadı: ${e.message}")
        }
    }
}
