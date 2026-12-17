package com.makay.save.util

import com.makay.save.data.model.DownloadRecord
import com.makay.save.data.model.MediaItem
import com.makay.save.data.model.MediaType
import com.makay.save.data.model.SocialPlatform
import com.makay.save.worker.FileNaming
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FormatUtilsTest {

    @Test
    fun bytesFormatting() {
        assertEquals("500 B", FormatUtils.bytes(500))
        assertEquals("1 KB", FormatUtils.bytes(1024))
        assertEquals("1 MB", FormatUtils.bytes(1024 * 1024))
        assertTrue(FormatUtils.bytes(1024 * 1024 + 512 * 1024).matches(Regex("1[.,]5 MB")))
    }

    @Test
    fun sanitizeFileNameStripsIllegalChars() {
        assertEquals("abc_def", FormatUtils.sanitizeFileName("abc/def"))
        assertEquals("a_b_c", FormatUtils.sanitizeFileName("a:b*c"))
        assertEquals("makay_media", FormatUtils.sanitizeFileName("   "))
        assertEquals("Uzun_isim", FormatUtils.sanitizeFileName("Uzun_isim", 9))
    }

    @Test
    fun parseCountHandlesTurkish() {
        assertEquals(1200000L, FormatUtils.parseCount("1,2M beğeni"))
        assertEquals(842000L, FormatUtils.parseCount("842K takipçi"))
        assertEquals(1500L, FormatUtils.parseCount("1.5K"))
        assertEquals(42L, FormatUtils.parseCount("42"))
    }

    @Test
    fun buildFileNameUsesPlatformAndType() {
        val record = DownloadRecord(
            id = "x",
            url = "https://cdn.example.com/video.mp4?token=abc",
            platformId = SocialPlatform.INSTAGRAM.id,
            typeId = MediaType.VIDEO.id,
            username = "user",
            createdAt = 1_700_000_000_000L
        )
        val name = FileNaming.fileNameFor(record, original = false)
        assertTrue(name.startsWith("instagram_@user_video_"))
        assertTrue(name.endsWith(".mp4"))
        assertTrue(name.all { it.isLetterOrDigit() || it in "@._-" })
    }

    @Test
    fun buildFileNameOriginalUsesCaption() {
        val record = DownloadRecord(
            id = "x",
            url = "https://cdn.example.com/photo.jpg",
            platformId = SocialPlatform.TIKTOK.id,
            typeId = MediaType.PHOTO.id,
            caption = "Harika bir manzara: gün batımı!",
            createdAt = 1_700_000_000_000L
        )
        val name = FileNaming.fileNameFor(record, original = true)
        assertTrue(name.startsWith("Harika bir manzara"))
        assertTrue(name.endsWith(".jpg"))
    }

    @Test
    fun mediaItemVariantsOrder() {
        val item = MediaItem(
            id = "1",
            platform = SocialPlatform.INSTAGRAM,
            type = MediaType.VIDEO,
            url = "https://cdn/video_hd.mp4",
            variants = listOf(
                com.makay.save.data.model.MediaVariant("https://cdn/video_sd.mp4", type = MediaType.VIDEO, quality = "480p"),
                com.makay.save.data.model.MediaVariant("https://cdn/video_hd.mp4", type = MediaType.VIDEO, quality = "720p")
            )
        )
        val all = item.allVariants
        assertEquals("https://cdn/video_hd.mp4", all.first().url)
        assertEquals(2, all.size)
    }
}
