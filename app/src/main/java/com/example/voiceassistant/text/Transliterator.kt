package com.example.voiceassistant.text

/**
 * Rule-based, bidirectional Devanagari <-> Latin (Hinglish) phonetic transliteration.
 * A curated dictionary of common voice-command words takes priority over the generic rules so
 * that e.g. "कॉल" <-> "call", "मम्मी" <-> "mummy", "भेजो" <-> "bhejo".
 */
object Transliterator {

    // (Devanagari, canonical Latin spelling)
    private val dictionary: List<Pair<String, String>> = listOf(
        "कॉल" to "call", "मम्मी" to "mummy", "भेजो" to "bhejo",
        "व्हाट्सएप" to "whatsapp", "व्हाट्सऐप" to "whatsapp", "यूट्यूब" to "youtube",
        "खोलो" to "kholo", "खोल" to "khol", "करो" to "karo", "को" to "ko", "का" to "ka",
        "की" to "ki", "में" to "me", "पे" to "pe", "पर" to "par", "से" to "se", "और" to "aur",
        "मैसेज" to "message", "ओपन" to "open", "सर्च" to "search", "प्ले" to "play",
        "पॉज" to "pause", "बंद" to "band", "चालू" to "chalu", "रोको" to "roko",
        "दिखाओ" to "dikhao", "पढ़ो" to "padho", "बजाओ" to "bajao", "फोन" to "phone",
        "नंबर" to "number", "स्क्रीन" to "screen", "स्क्रीनशॉट" to "screenshot",
        "होम" to "home", "बैक" to "back", "नेक्स्ट" to "next", "वीडियो" to "video",
        "फोटो" to "photo", "कैमरा" to "camera", "क्रोम" to "chrome",
        "टेलीग्राम" to "telegram", "इंस्टाग्राम" to "instagram", "जीमेल" to "gmail",
        "सेटिंग्स" to "settings", "भैया" to "bhaiya", "भाई" to "bhai", "पापा" to "papa",
        "ऑफिस" to "office", "कैब" to "cab", "बुक" to "book", "टैब" to "tab",
        "सब्सक्राइब" to "subscribe", "लाइक" to "like", "वॉल्यूम" to "volume",
        "टॉर्च" to "torch", "अलार्म" to "alarm"
    )

    private val hiToEn: Map<String, String> = dictionary.toMap()
    private val enToHi: Map<String, String> = buildMap {
        for ((hi, en) in dictionary) if (!containsKey(en)) put(en, hi)
    }

    // ---- Devanagari -> Latin tables -------------------------------------------------------

    private val consonants: Map<Char, String> = mapOf(
        'क' to "k", 'ख' to "kh", 'ग' to "g", 'घ' to "gh", 'ङ' to "ng",
        'च' to "ch", 'छ' to "chh", 'ज' to "j", 'झ' to "jh", 'ञ' to "ny",
        'ट' to "t", 'ठ' to "th", 'ड' to "d", 'ढ' to "dh", 'ण' to "n",
        'त' to "t", 'थ' to "th", 'द' to "d", 'ध' to "dh", 'न' to "n",
        'प' to "p", 'फ' to "ph", 'ब' to "b", 'भ' to "bh", 'म' to "m",
        'य' to "y", 'र' to "r", 'ल' to "l", 'व' to "v", 'श' to "sh",
        'ष' to "sh", 'स' to "s", 'ह' to "h", 'ळ' to "l"
    )

    private val nuktaForms: Map<Char, String> = mapOf(
        'ड' to "r", 'ढ' to "rh", 'फ' to "f", 'ज' to "z", 'क' to "q", 'ख' to "kh", 'ग' to "g"
    )

    private val precomposed: Map<Char, String> = mapOf(
        '\u0958' to "q", '\u0959' to "kh", '\u095A' to "g", '\u095B' to "z",
        '\u095C' to "r", '\u095D' to "rh", '\u095E' to "f"
    )

    private val independentVowels: Map<Char, String> = mapOf(
        'अ' to "a", 'आ' to "aa", 'इ' to "i", 'ई' to "ee", 'उ' to "u", 'ऊ' to "oo",
        'ऋ' to "ri", 'ए' to "e", 'ऐ' to "ai", 'ओ' to "o", 'औ' to "au", 'ऑ' to "o"
    )

    private val matras: Map<Char, String> = mapOf(
        'ा' to "aa", 'ि' to "i", 'ी' to "ee", 'ु' to "u", 'ू' to "oo", 'ृ' to "ri",
        'े' to "e", 'ै' to "ai", 'ो' to "o", 'ौ' to "au", 'ॉ' to "o", 'ॅ' to "e"
    )

    private const val VIRAMA = '\u094D'
    private const val NUKTA = '\u093C'

    // ---- Latin -> Devanagari tables (longest match first) ----------------------------------

    private val latinConsonants: List<Pair<String, String>> = listOf(
        "chh" to "छ", "kh" to "ख", "gh" to "घ", "ch" to "च", "jh" to "झ", "th" to "थ",
        "dh" to "ध", "ph" to "फ", "bh" to "भ", "sh" to "श",
        "k" to "क", "g" to "ग", "j" to "ज", "t" to "त", "d" to "द", "n" to "न",
        "p" to "प", "b" to "ब", "m" to "म", "y" to "य", "r" to "र", "l" to "ल",
        "v" to "व", "w" to "व", "s" to "स", "h" to "ह", "f" to "फ", "z" to "ज",
        "c" to "क", "q" to "क"
    )

    // (latin, independent form, matra form)
    private val latinVowels: List<Triple<String, String, String>> = listOf(
        Triple("aa", "आ", "ा"), Triple("ee", "ई", "ी"), Triple("ii", "ई", "ी"),
        Triple("oo", "ऊ", "ू"), Triple("ai", "ऐ", "ै"), Triple("au", "औ", "ौ"),
        Triple("a", "अ", ""), Triple("i", "इ", "ि"), Triple("u", "उ", "ु"),
        Triple("e", "ए", "े"), Triple("o", "ओ", "ो")
    )

    // ---- Public API -------------------------------------------------------------------------

    fun containsDevanagari(s: String): Boolean = s.any { it in '\u0900'..'\u097F' }

    /** Converts every Devanagari token to Latin; Latin tokens are left untouched. */
    fun toLatin(text: String): String =
        text.split(' ').joinToString(" ") { token ->
            if (containsDevanagari(token)) hiToEn[token] ?: ruleToLatin(token) else token
        }.trim()

    /** Converts every plain Latin token to Devanagari; other tokens are left untouched. */
    fun toDevanagari(text: String): String =
        text.split(' ').joinToString(" ") { token ->
            if (token.isNotEmpty() && token.all { it in 'a'..'z' }) {
                enToHi[token] ?: ruleToDevanagari(token)
            } else {
                token
            }
        }.trim()

    /** The other-script rendering of [text] (Latin if it contains Devanagari, else Devanagari). */
    fun alternate(text: String): String =
        if (containsDevanagari(text)) toLatin(text) else toDevanagari(text)

    // ---- Rule engines -----------------------------------------------------------------------

    private fun ruleToLatin(word: String): String {
        val sb = StringBuilder()
        var pendingInherent = false
        var i = 0
        while (i < word.length) {
            val ch = word[i]
            val cons = consonants[ch]
            when {
                cons != null -> {
                    var base = cons
                    var j = i + 1
                    if (j < word.length && word[j] == NUKTA) {
                        base = nuktaForms[ch] ?: base
                        j++
                    }
                    sb.append(base)
                    when {
                        j < word.length && word[j] == VIRAMA -> {
                            j++
                            pendingInherent = false
                        }
                        j < word.length && matras.containsKey(word[j]) -> {
                            sb.append(matras[word[j]])
                            j++
                            pendingInherent = false
                        }
                        else -> {
                            sb.append('a')
                            pendingInherent = true
                        }
                    }
                    i = j
                }
                precomposed.containsKey(ch) -> {
                    sb.append(precomposed[ch])
                    val next = word.getOrNull(i + 1)
                    if (next != null && matras.containsKey(next)) {
                        sb.append(matras[next])
                        i += 2
                        pendingInherent = false
                    } else {
                        sb.append('a')
                        pendingInherent = true
                        i++
                    }
                }
                independentVowels.containsKey(ch) -> {
                    sb.append(independentVowels[ch])
                    pendingInherent = false
                    i++
                }
                ch == 'ं' || ch == 'ँ' -> {
                    sb.append('n')
                    pendingInherent = false
                    i++
                }
                ch == 'ः' -> {
                    sb.append('h')
                    pendingInherent = false
                    i++
                }
                else -> {
                    sb.append(ch)
                    pendingInherent = false
                    i++
                }
            }
        }
        // Schwa deletion at the end of a word: "kara" -> "kar".
        if (pendingInherent && sb.isNotEmpty() && sb.last() == 'a') sb.setLength(sb.length - 1)
        return sb.toString()
    }

    private fun ruleToDevanagari(word: String): String {
        val sb = StringBuilder()
        var lastWasConsonant = false
        var i = 0
        while (i < word.length) {
            val c = latinConsonants.firstOrNull { word.startsWith(it.first, i) }
            if (c != null) {
                if (lastWasConsonant) sb.append(VIRAMA)
                sb.append(c.second)
                i += c.first.length
                lastWasConsonant = true
                continue
            }
            val v = latinVowels.firstOrNull { word.startsWith(it.first, i) }
            if (v != null) {
                sb.append(if (lastWasConsonant) v.third else v.second)
                i += v.first.length
                lastWasConsonant = false
                continue
            }
            sb.append(word[i])
            lastWasConsonant = false
            i++
        }
        return sb.toString()
    }
}
