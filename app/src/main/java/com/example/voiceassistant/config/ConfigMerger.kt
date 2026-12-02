package com.example.voiceassistant.config

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject

object ConfigMerger {
    /** Deep-merges [overlay] onto [base]. Nested JsonObjects merge recursively; primitives and arrays overwrite. */
    fun merge(base: JsonObject, overlay: JsonObject?): JsonObject {
        if (overlay == null || overlay.isEmpty()) return base
        return buildJsonObject {
            for ((k, v) in base) {
                val ov = overlay[k]
                if (ov == null) {
                    put(k, v)
                } else if (v is JsonObject && ov is JsonObject) {
                    put(k, merge(v, ov))
                } else {
                    put(k, ov)
                }
            }
            for ((k, ov) in overlay) {
                if (k !in base) put(k, ov)
            }
        }
    }
}
