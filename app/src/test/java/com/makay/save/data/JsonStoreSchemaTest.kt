package com.makay.save.data

import com.google.gson.JsonArray
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** JSON depo şema sürümleme: v0 ham format, v1 zarf, gelecek sürüm koruması, migration. */
class JsonStoreSchemaTest {

    @Test
    fun encodesVersionedEnvelope() {
        val data = JsonArray().apply { add(JsonPrimitive("a")) }
        val text = JsonStoreSchema.encode(data, 1)
        val obj = JsonParser.parseString(text).asJsonObject
        assertEquals(1, obj.get("version").asInt)
        assertEquals(1, obj.getAsJsonArray("data").size())
    }

    @Test
    fun decodesCurrentVersionEnvelope() {
        val text = JsonStoreSchema.encode(JsonParser.parseString("[1,2,3]"), JsonStoreSchema.CURRENT_VERSION)
        val d = JsonStoreSchema.decode(text, JsonStoreSchema.CURRENT_VERSION)
        assertNotNull(d)
        assertFalse(d!!.upgraded)
        assertFalse(d.futureVersion)
        assertEquals(3, d.data!!.asJsonArray.size())
    }

    @Test
    fun legacyRawJsonIsTreatedAsVersionZeroAndMigrated() {
        val legacy = """[{"id":"1","url":"https://cdn/a.jpg"}]"""
        var migrationCalledWith = -1
        val d = JsonStoreSchema.decode(legacy, 1) { fromVersion, data ->
            migrationCalledWith = fromVersion
            data
        }
        assertNotNull(d)
        assertEquals(0, d!!.fromVersion)
        assertTrue(d.upgraded)
        assertEquals(0, migrationCalledWith)
        assertEquals(1, d.data!!.asJsonArray.size())
    }

    @Test
    fun migrationFromOlderVersionIsApplied() {
        val old = """{"version":1,"data":[{"old":"x"}]}"""
        val d = JsonStoreSchema.decode(old, 2) { fromVersion, _ ->
            JsonArray().apply { add(JsonPrimitive("migrated-from-$fromVersion")) }
        }
        assertNotNull(d)
        assertEquals(1, d!!.fromVersion)
        assertTrue(d.upgraded)
        assertEquals("migrated-from-1", d.data!!.asJsonArray[0].asString)
    }

    @Test
    fun futureVersionIsNotTouched() {
        val future = """{"version":99,"data":[]}"""
        val d = JsonStoreSchema.decode(future, 1)
        assertNotNull(d)
        assertTrue(d!!.futureVersion)
        assertNull(d.data)
        assertFalse(d.upgraded)
    }

    @Test
    fun invalidJsonReturnsNull() {
        assertNull(JsonStoreSchema.decode("{bozuk", 1))
        assertNull(JsonStoreSchema.decode("", 1))
    }

    @Test
    fun failedMigrationReturnsNull() {
        val legacy = """[1,2]"""
        val d = JsonStoreSchema.decode(legacy, 1) { _, _ -> null }
        assertNull(d)
    }
}
