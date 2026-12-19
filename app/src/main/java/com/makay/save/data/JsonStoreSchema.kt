package com.makay.save.data

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * JSON depo dosyaları için şema sürümleme ve migration çekirdeği (saf — Android'den bağımsız).
 *
 * Dosya biçimi (v1+): `{"version": 1, "data": <asıl veri>}`
 * Eski (v0) biçim: doğrudan ham veri (ör. JSON dizisi) — okunurken v0 kabul edilip
 * [migrate] çağrılır ve başarılı okumadan sonra dosya zarf biçiminde yeniden yazılır.
 *
 * Gelecek sürüm (version > currentVersion): veri kaybını önlemek için dosya olduğu gibi
 * bırakılır, okuma "gelecek sürüm" işaretiyle reddedilir (üzerine yazılmaz).
 */
object JsonStoreSchema {

    /** Tüm JSON depoları için güncel şema sürümü. */
    const val CURRENT_VERSION = 1

    /**
     * @param data Çözülmüş veri (null ise okunamadı / gelecek sürüm)
     * @param fromVersion Kaynak sürüm (v0 = eski ham biçim)
     * @param upgraded true ise dosya zarf biçimine yükseltilmeli
     * @param futureVersion true ise dosya bu uygulamadan daha yeni bir sürüm tarafından yazılmış
     */
    data class Decoded(
        val data: JsonElement?,
        val fromVersion: Int,
        val upgraded: Boolean,
        val futureVersion: Boolean = false
    )

    fun decode(
        text: String,
        currentVersion: Int = CURRENT_VERSION,
        migrate: (fromVersion: Int, data: JsonElement) -> JsonElement? = { _, d -> d }
    ): Decoded? {
        val root = runCatching { JsonParser.parseString(text) }.getOrNull() ?: return null
        if (root.isJsonNull) return null
        val obj = root.takeIf { it.isJsonObject }?.asJsonObject
        val hasEnvelope = obj != null && obj.has("version") && obj.has("data") &&
            obj.get("version").isJsonPrimitive && obj.get("version").asJsonPrimitive.isNumber
        if (!hasEnvelope) {
            // Eski ham biçim = v0
            val migrated = if (currentVersion > 0) {
                runCatching { migrate(0, root) }.getOrNull() ?: return null
            } else root
            return Decoded(migrated, fromVersion = 0, upgraded = currentVersion > 0)
        }
        val version = obj!!.get("version").asInt
        val data = obj.get("data")
        if (version > currentVersion) {
            return Decoded(null, fromVersion = version, upgraded = false, futureVersion = true)
        }
        if (version == currentVersion) {
            return Decoded(data, fromVersion = version, upgraded = false)
        }
        val migrated = runCatching { migrate(version, data) }.getOrNull() ?: return null
        return Decoded(migrated, fromVersion = version, upgraded = true)
    }

    /** Veriyi sürüm zarfıyla serileştirir. */
    fun encode(data: JsonElement, version: Int = CURRENT_VERSION): String {
        val obj = JsonObject()
        obj.addProperty("version", version)
        obj.add("data", data)
        return obj.toString()
    }
}
