package com.makay.save.parser

import com.makay.save.data.model.MediaItem
import com.makay.save.data.model.MediaType

/** Ayrıştırıcıların kısa adlarla eriştiği yardımcı köprüler. */
internal object ParserHelpers {
    fun applyQuality(url: String, quality: String): String = ScraperRepository().applyQuality(url, quality)
    fun guessType(url: String): MediaType? = ScraperRepository().guessType(url)
    fun dedupeItems(items: List<MediaItem>): List<MediaItem> = ScraperRepository().dedupeItems(items)
}