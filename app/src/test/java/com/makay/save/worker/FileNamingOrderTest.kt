package com.makay.save.worker

import com.makay.save.data.model.DownloadRecord
import com.makay.save.data.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Carousel/toplu indirmede aynı açıklamalı öğelerin dosya adları benzersiz olmalı. */
class FileNamingOrderTest {

    private fun record(orderIndex: Int, caption: String = "Gün batımı manzarası") = DownloadRecord(
        id = "id$orderIndex",
        url = "https://scontent.cdninstagram.com/v/t51.2885-15/photo$orderIndex.jpg",
        platformId = "instagram",
        typeId = MediaType.PHOTO.id,
        caption = caption,
        username = "nasa",
        permalink = "https://www.instagram.com/p/DhDhSKbDZNc/",
        originalName = null,
        orderIndex = orderIndex
    )

    @Test
    fun carouselItemsGetDistinctNamesFromOrderIndex() {
        val names = (1..11).map { FileNaming.fileNameFor(record(it), original = true) }
        assertEquals(11, names.toSet().size)
        assertTrue(names[0].contains("_1.jpg"))
        assertTrue(names[10].contains("_11.jpg"))
    }

    @Test
    fun singleItemKeepsCleanNameWithoutSuffix() {
        val name = FileNaming.fileNameFor(record(0), original = true)
        assertTrue(name.endsWith(".jpg"))
        assertTrue(!name.contains("_0"))
    }

    @Test
    fun orderSuffixAppliedForVideoExtensionToo() {
        val rec = record(2).copy(
            url = "https://scontent.cdninstagram.com/v/t50.2886-16/video2.mp4",
            typeId = MediaType.VIDEO.id
        )
        val name = FileNaming.fileNameFor(rec, original = true)
        assertTrue(name.endsWith("_2.mp4"))
    }
}
