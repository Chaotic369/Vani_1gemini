package com.example.voiceassistant.config

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

class ConfigMergerTest {

    @Test
    fun deepMergesNestedObjectsWithOverlayPrecedence() {
        val base = Json.parseToJsonElement("""{"stt":{"engine":"vosk","vad_threshold":0.5},"x":1}""").jsonObject
        val overlay = Json.parseToJsonElement("""{"stt":{"vad_threshold":0.7}}""").jsonObject
        val merged = ConfigMerger.merge(base, overlay)

        assertEquals("vosk", merged["stt"]!!.jsonObject["engine"]!!.jsonPrimitive.content)
        assertEquals(0.7, merged["stt"]!!.jsonObject["vad_threshold"]!!.jsonPrimitive.double, 0.0001)
        assertEquals(1, merged["x"]!!.jsonPrimitive.int)
    }
}
