package com.makay.save.worker

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import com.makay.save.util.SoftErrorLogger
import java.io.File
import java.nio.ByteBuffer

/**
 * Video-only + audio-only akışlarını (ör. YouTube adaptiveFormats, Reddit DASH) tek MP4'te
 * birleştirir (MediaMuxer). Yeniden kodlama yapılmaz; örnekler olduğu gibi kopyalanır.
 * Başarısız olursa `false` döner ve çağıran taraf video-only dosyayı korur.
 */
object MediaMuxerHelper {

    fun mux(videoFile: File, audioFile: File, outFile: File): Boolean {
        var videoExtractor: MediaExtractor? = null
        var audioExtractor: MediaExtractor? = null
        var muxer: MediaMuxer? = null
        return try {
            if (!videoFile.isFile || !audioFile.isFile) return false
            videoExtractor = MediaExtractor().apply { setDataSource(videoFile.absolutePath) }
            audioExtractor = MediaExtractor().apply { setDataSource(audioFile.absolutePath) }
            val vIdx = findTrack(videoExtractor, "video/")
            val aIdx = findTrack(audioExtractor, "audio/")
            if (vIdx < 0 || aIdx < 0) return false

            videoExtractor.selectTrack(vIdx)
            audioExtractor.selectTrack(aIdx)
            val vFormat = videoExtractor.getTrackFormat(vIdx)
            val aFormat = audioExtractor.getTrackFormat(aIdx)

            if (outFile.exists()) outFile.delete()
            muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val vOut = muxer.addTrack(vFormat)
            val aOut = muxer.addTrack(aFormat)
            muxer.start()

            val buffer = ByteBuffer.allocate(1024 * 1024)
            val info = MediaCodec.BufferInfo()
            copySamples(videoExtractor, muxer, vOut, buffer, info)
            copySamples(audioExtractor, muxer, aOut, buffer, info)

            muxer.stop()
            true
        } catch (e: Exception) {
            SoftErrorLogger.warn("MediaMuxer", "Video+ses birleştirme hatası", e)
            false
        } finally {
            runCatching { muxer?.release() }
            runCatching { videoExtractor?.release() }
            runCatching { audioExtractor?.release() }
            if (outFile.exists() && outFile.length() < 1024) runCatching { outFile.delete() }
        }
    }

    private fun findTrack(extractor: MediaExtractor, mimePrefix: String): Int {
        for (i in 0 until extractor.trackCount) {
            val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: continue
            if (mime.startsWith(mimePrefix)) return i
        }
        return -1
    }

    private fun copySamples(
        extractor: MediaExtractor,
        muxer: MediaMuxer,
        trackIndex: Int,
        buffer: ByteBuffer,
        info: MediaCodec.BufferInfo
    ) {
        while (true) {
            val size = extractor.readSampleData(buffer, 0)
            if (size < 0) break
            info.offset = 0
            info.size = size
            info.presentationTimeUs = extractor.sampleTime
            // MediaExtractor örnek bayrağını MediaCodec bayrağına çevir (senkron kare = key frame)
            info.flags = if (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) {
                MediaCodec.BUFFER_FLAG_KEY_FRAME
            } else 0
            muxer.writeSampleData(trackIndex, buffer, info)
            extractor.advance()
        }
    }
}
