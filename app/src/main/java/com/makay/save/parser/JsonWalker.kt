package com.makay.save.parser

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * Gömülü JSON/JS nesnelerinden derinlemesine alan çıkarmak için yardımcı yürüyücü.
 * Ayrıştırma motoru aynı json'u farklı alan adlarıyla (Facebook/TikTok/Instagram) okuyabildiğinden
 * bu yardımcıları paylaşırlar.
 */
object JsonWalker {

    fun parse(text: String): JsonElement? =
        runCatching { JsonParser.parseString(text) }.getOrNull()

    /** Sayfanın <script> bloklarındaki büyük JSON nesne/dizilerini ayrıştırır. */
    fun allJsonObjects(html: String): List<JsonObject> {
        val out = mutableListOf<JsonObject>()
        Regex("<script[^>]*>([\\s\\S]*?)</script>").findAll(html).forEach { m ->
            val body = m.groupValues[1]
            if (body.length < 8) return@forEach
            val candidates = findJsonCandidates(body)
            candidates.forEach { candidate ->
                parse(candidate)?.let { el ->
                    when {
                        el.isJsonObject -> out.add(el.asJsonObject)
                        el.isJsonArray -> el.asJsonArray.forEach { if (it.isJsonObject) out.add(it.asJsonObject) }
                    }
                }
            }
        }
        return out
    }

    /**
     * Script içindeki `key = {...}` / `window.X = [...]` biçimindeki JSON adaylarını bulur.
     * Dengeli parantez araması kullanır; string literal'lerini ve kaçışları atlar.
     */
    fun findJsonCandidates(scriptBody: String): List<String> {
        val out = mutableListOf<String>()
        var index = 0
        while (index < scriptBody.length) {
            val ch = scriptBody[index]
            if (ch == '{' || ch == '[') {
                val prev = previousNonWhitespace(scriptBody, index)
                if (looksLikeJsonStart(scriptBody, index, ch, prev)) {
                    val end = findMatchingBracket(scriptBody, index)
                    if (end > index + 1) {
                        val candidate = scriptBody.substring(index, end + 1)
                        if (candidate.length in 8..3_000_000) out.add(candidate)
                        // İç içe nesneler için ilerlemeyi kısa tut: yalnızca dış blok eklendi
                        index = end
                    }
                }
            }
            index++
        }
        return out
    }

    private fun looksLikeJsonStart(s: String, index: Int, ch: Char, prev: Char?): Boolean {
        if (prev == null) return true
        if (prev in "=,:([;>!&|?" || prev == '\n' || prev == '\r') return true
        val tail = s.substring((index - 10).coerceAtLeast(0), index).trimEnd().lowercase()
        if (tail.endsWith("return") || tail.endsWith("parse") || tail.endsWith("assign") ||
            tail.endsWith("push") || tail.endsWith("concat")) return true
        // "JSON.parse(\"{\\u0022...") gibi string içindeki kaçışlı JSON'lar zaten string literal'dir, atla
        return false
    }

    private fun previousNonWhitespace(s: String, index: Int): Char? {
        var i = index - 1
        while (i >= 0 && s[i].isWhitespace()) i--
        return if (i >= 0) s[i] else null
    }

    /** Dengeli parantez eşleşmesi bulur; string literal'lerini ve kaçışları atlar. */
    fun findMatchingBracket(s: String, start: Int): Int {
        val open = s[start]
        val close = when (open) {
            '{' -> '}'
            '[' -> ']'
            '(' -> ')'
            else -> return -1
        }
        var depth = 0
        var inString = false
        var quote = ' '
        var escaped = false
        var i = start
        while (i < s.length) {
            val c = s[i]
            if (inString) {
                if (escaped) escaped = false
                else if (c == '\\') escaped = true
                else if (c == quote) inString = false
            } else {
                when (c) {
                    '"', '\'' -> { inString = true; quote = c }
                    '`' -> { inString = true; quote = c }
                    open -> depth++
                    close -> {
                        depth--
                        if (depth == 0) return i
                    }
                }
            }
            i++
        }
        return -1
    }

    /** İç içe JsonObject'larda ilk bulunan metin alanını döner. */
    fun firstString(el: JsonElement?, keys: List<String>): String? {
        if (el == null || !el.isJsonObject) return null
        val obj = el.asJsonObject
        keys.forEach { key ->
            val v = obj.get(key)
            if (v != null && v.isJsonPrimitive) {
                val p = v.asJsonPrimitive
                if (p.isString) {
                    val str = p.asString
                    if (str.isNotBlank()) return str
                }
            }
        }
        return null
    }

    fun firstLong(el: JsonElement?, keys: List<String>): Long? {
        if (el == null || !el.isJsonObject) return null
        val obj = el.asJsonObject
        keys.forEach { key ->
            val v = obj.get(key)
            if (v != null && v.isJsonPrimitive) {
                val p = v.asJsonPrimitive
                if (p.isNumber) return runCatching { p.asLong }.getOrNull()
                if (p.isString) p.asString.toLongOrNull()?.let { return it }
            }
        }
        return null
    }

    fun firstInt(el: JsonElement?, keys: List<String>): Int? = firstLong(el, keys)?.toInt()

    fun firstBool(el: JsonElement?, keys: List<String>): Boolean? {
        if (el == null || !el.isJsonObject) return null
        val obj = el.asJsonObject
        keys.forEach { key ->
            val v = obj.get(key)
            if (v != null && v.isJsonPrimitive) {
                val p = v.asJsonPrimitive
                if (p.isBoolean) return p.asBoolean
                if (p.isString) {
                    val s = p.asString
                    if (s.equals("true", true)) return true
                    if (s.equals("false", true)) return false
                }
            }
        }
        return null
    }

    /** Verilen koşulu sağlayan ilk JsonObject'i genişlik-öncelikli arar (null-safe). */
    fun findFirstObject(root: JsonElement?, predicate: (JsonObject) -> Boolean): JsonObject? {
        if (root == null) return null
        val queue = ArrayDeque<JsonElement>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < 200_000) {
            val el = queue.removeFirst()
            visited++
            when {
                el.isJsonObject -> {
                    val o = el.asJsonObject
                    if (predicate(o)) return o
                    o.entrySet().forEach { queue.add(it.value) }
                }
                el.isJsonArray -> el.asJsonArray.forEach { queue.add(it) }
            }
        }
        return null
    }

    /** Tüm eşleşen JsonObject'leri derinlemesine bulur (en fazla [limit]). */
    fun findAllObjects(root: JsonElement?, limit: Int = 400, predicate: (JsonObject) -> Boolean): List<JsonObject> {
        val out = mutableListOf<JsonObject>()
        if (root == null) return out
        val stack = ArrayDeque<JsonElement>()
        stack.add(root)
        var visited = 0
        while (stack.isNotEmpty() && visited < 300_000 && out.size < limit) {
            val el = stack.removeLast()
            visited++
            when {
                el.isJsonObject -> {
                    val o = el.asJsonObject
                    if (predicate(o)) out.add(o)
                    o.entrySet().forEach { stack.add(it.value) }
                }
                el.isJsonArray -> el.asJsonArray.forEach { stack.add(it) }
            }
        }
        return out
    }

    fun arrayOf(obj: JsonObject?, key: String): JsonArray? =
        obj?.get(key)?.takeIf { it.isJsonArray }?.asJsonArray

    /** Birden fazla anahtar sırayla denenir; ilk bulunan JsonObject döner. */
    fun firstObject(obj: JsonObject, keys: List<String>): JsonObject? {
        keys.forEach { key ->
            val v = obj.get(key)
            if (v != null && v.isJsonObject) return v.asJsonObject
        }
        return null
    }

    /** JsonArray'i List<JsonElement> olarak güvenle döner. */
    fun listOf(arr: JsonArray?): List<JsonElement> {
        if (arr == null) return emptyList()
        val out = ArrayList<JsonElement>(arr.size())
        arr.forEach { out.add(it) }
        return out
    }
}

