package com.example.voiceassistant.text

/** Normalised utterance: [primary] is the cleaned text, [variants] adds both script forms. */
data class NormalizedText(
    val original: String,
    val primary: String,
    val variants: List<String>
)

object TextNormalizer {

    private val dropChars = Regex("[\"'\u2018\u2019\u201C\u201D`]")
    private val spaceChars = Regex("[!?,.\\-:;()\\[\\]{}\u0964\u0965_/\\\\]")
    private val whitespace = Regex("\\s+")

    /** Lowercase Latin, strip punctuation/symbols, collapse whitespace. Devanagari is preserved. */
    fun clean(raw: String): String =
        raw.lowercase()
            .replace(dropChars, "")
            .replace(spaceChars, " ")
            .replace(whitespace, " ")
            .trim()

    /**
     * Cleans [raw] and produces the Latin and Devanagari renderings of the same utterance so that
     * deterministic matching works regardless of which script the recogniser emitted.
     */
    fun normalize(raw: String): NormalizedText {
        val primary = clean(raw)
        val variants = listOf(
            primary,
            Transliterator.toLatin(primary),
            Transliterator.toDevanagari(primary)
        ).filter { it.isNotBlank() }.distinct()
        return NormalizedText(raw, primary, variants)
    }

}
