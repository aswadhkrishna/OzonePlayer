/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.lyrics

/**
 * Fast, zero-dependency, syllable-aware natural phonetic romanizer for Indic lyrics
 * (Malayalam Manglish, Tamil Tanglish, Hindi Hinglish, Telugu, and Kannada).
 *
 * Preserves mixed English words, numbers, whitespace, and punctuation verbatim.
 */
object IndicPhoneticRomanizer {
    private const val ZWNJ = '\u200C'
    private const val ZWJ = '\u200D'

    // =========================================================================
    // Malayalam -> Natural Manglish (U+0D00..U+0D7F)
    // =========================================================================

    private val ML_SPLIT_VOWEL_MATRAS =
        listOf(
            "\u0D46\u0D3E" to "o", // െ + ാ -> ൊ
            "\u0D47\u0D3E" to "o", // േ + ാ -> ോ
            "\u0D46\u0D57" to "au", // െ + ൗ -> ൌ
            "\u0D41\u0D4D" to "u", // legacy samvruthokaram ു + ്
        )

    private val ML_MATRAS =
        mapOf(
            '\u0D3E' to "aa", // ാ
            '\u0D3F' to "i", // ി
            '\u0D40' to "ee", // ീ
            '\u0D41' to "u", // ു
            '\u0D42' to "oo", // ൂ
            '\u0D43' to "ru", // ൃ
            '\u0D44' to "roo", // ൄ
            '\u0D46' to "e", // െ
            '\u0D47' to "e", // േ
            '\u0D48' to "ai", // ൈ
            '\u0D4A' to "o", // ൊ
            '\u0D4B' to "o", // ോ
            '\u0D4C' to "au", // ൌ
            '\u0D57' to "au", // ൗ
            '\u0D62' to "lu", // ൢ
            '\u0D63' to "loo", // ൣ
        )

    private val ML_INDEPENDENT_VOWELS =
        mapOf(
            'അ' to "a",
            'ആ' to "aa",
            'ഇ' to "i",
            'ഈ' to "ee",
            'ഉ' to "u",
            'ഊ' to "oo",
            'ഋ' to "ru",
            'ഌ' to "lu",
            'എ' to "e",
            'ഏ' to "e",
            'ഐ' to "ai",
            'ഒ' to "o",
            'ഓ' to "o",
            'ഔ' to "au",
        )

    private val ML_CHILLU =
        mapOf(
            'ൺ' to "n",
            'ൻ' to "n",
            'ർ' to "r",
            'ൽ' to "l",
            'ൾ' to "l",
            'ൿ' to "k",
        )

    private val ML_LEGACY_ZWJ_CHILLU =
        mapOf(
            'ണ' to "n",
            'ന' to "n",
            'ര' to "r",
            'ല' to "l",
            'ള' to "l",
            'ക' to "k",
        )

    private val ML_CONJUNCTS =
        listOf(
            "ങ്ക" to "nk",
            "ങ്ങ" to "ng",
            "ഞ്ച" to "nj",
            "ഞ്ഞ" to "nj",
            "ണ്ട" to "nd",
            "ന്റ" to "nt",
            "ൻ്റ" to "nt",
            "ന്ത" to "nth",
            "ന്ദ" to "nd",
            "ന്ധ" to "ndh",
            "മ്പ" to "mb",
            "റ്റ" to "tt",
            "ത്ത" to "th",
            "ച്ച" to "ch",
            "ക്ക" to "kk",
            "പ്പ" to "pp",
            "ള്ള" to "ll",
            "ണ്ണ" to "nn",
            "ന്ന" to "nn",
            "മ്മ" to "mm",
            "ല്ല" to "ll",
            "യ്യ" to "yy",
            "വ്വ" to "vv",
            "ട്ട" to "tt",
            "ഡ്ഡ" to "dd",
            "ദ്ദ" to "dd",
            "ദ്ധ" to "ddh",
            "ബ്ബ" to "bb",
            "ഗ്ഗ" to "gg",
            "ജ്ജ" to "jj",
            "ശ്ശ" to "sh",
            "സ്സ" to "ss",
            "ക്ഷ" to "ksh",
            "ജ്ഞ" to "gn",
            "സ്വ" to "sw",
        )

    private val ML_CONSONANTS =
        mapOf(
            'ക' to "k",
            'ഖ' to "kh",
            'ഗ' to "g",
            'ഘ' to "gh",
            'ങ' to "ng",
            'ച' to "ch",
            'ഛ' to "chh",
            'ജ' to "j",
            'ഝ' to "jh",
            'ഞ' to "nj",
            'ട' to "t",
            'ഠ' to "th",
            'ഡ' to "d",
            'ഢ' to "dh",
            'ണ' to "n",
            'ത' to "th",
            'ഥ' to "th",
            'ദ' to "d",
            'ധ' to "dh",
            'ന' to "n",
            'ഩ' to "n",
            'പ' to "p",
            'ഫ' to "ph",
            'ബ' to "b",
            'ഭ' to "bh",
            'മ' to "m",
            'യ' to "y",
            'ര' to "r",
            'റ' to "r",
            'ഺ' to "r",
            'ല' to "l",
            'ള' to "l",
            'ഴ' to "zh",
            'വ' to "v",
            'ശ' to "sh",
            'ഷ' to "sh",
            'സ' to "s",
            'ഹ' to "h",
        )

    private val ML_ANUSVARA_N_STOPS =
        setOf(
            'ക', 'ഖ', 'ഗ', 'ഘ', 'ങ',
            'ച', 'ഛ', 'ജ', 'ഝ', 'ഞ',
            'ട', 'ഠ', 'ഡ', 'ഢ', 'ണ',
            'ത', 'ഥ', 'ദ', 'ധ', 'ന',
        )

    private val ML_SILENT_FINAL_CONSONANTS = setOf('യ', 'വ', 'ര', 'ല', 'ന')

    fun romanizeMalayalam(text: String): String =
        romanizeScriptRuns(text, ::isMalayalamWordChar, ::romanizeMalayalamWord)

    private fun isMalayalamWordChar(ch: Char): Boolean =
        ch in '\u0D00'..'\u0D7F' || ch == ZWJ || ch == ZWNJ

    private fun romanizeMalayalamWord(word: String): String {
        val sb = StringBuilder(word.length * 2)
        var i = 0
        val n = word.length
        var prevHadVowel = false

        while (i < n) {
            val ch = word[i]
            if (ch == ZWJ || ch == ZWNJ) {
                i++
                continue
            }

            // Chillu letters carry no trailing vowel
            val chillu = ML_CHILLU[ch]
            if (chillu != null) {
                // Check for ൻ്റ -> nt
                if (ch == 'ൻ' && i + 2 < n && word[i + 1] == '\u0D4D' && word[i + 2] == 'റ') {
                    // handled by conjunct below
                } else {
                    sb.append(chillu)
                    prevHadVowel = false
                    i++
                    continue
                }
            }

            // Anusvara (ം)
            if (ch == '\u0D02') {
                val nextBase = nextNonModifierChar(word, i + 1)
                sb.append(if (nextBase != null && nextBase in ML_ANUSVARA_N_STOPS) "n" else "m")
                prevHadVowel = false
                i++
                continue
            }

            // Visarga (ഃ)
            if (ch == '\u0D03') {
                sb.append("h")
                prevHadVowel = false
                i++
                continue
            }

            // Independent vowels
            val indepVowel = ML_INDEPENDENT_VOWELS[ch]
            if (indepVowel != null) {
                sb.append(indepVowel)
                prevHadVowel = true
                i++
                continue
            }

            // Check multi-consonant conjuncts BEFORE single consonants
            var matchedConsonant: String? = null
            var consumedLen = 0
            var wasSingleSilentCandidate = false

            for ((cluster, roman) in ML_CONJUNCTS) {
                if (word.startsWith(cluster, i)) {
                    matchedConsonant = roman
                    consumedLen = cluster.length
                    break
                }
            }

            if (matchedConsonant == null) {
                val single = ML_CONSONANTS[ch]
                if (single != null) {
                    // Legacy ZWJ chillu: C + ് + ZWJ
                    if (i + 2 < n && word[i + 1] == '\u0D4D' && word[i + 2] == ZWJ) {
                        val zwjChillu = ML_LEGACY_ZWJ_CHILLU[ch] ?: single
                        sb.append(zwjChillu)
                        prevHadVowel = false
                        i += 3
                        continue
                    }
                    matchedConsonant = single
                    consumedLen = 1
                    wasSingleSilentCandidate = ch in ML_SILENT_FINAL_CONSONANTS
                }
            }

            if (matchedConsonant != null) {
                sb.append(matchedConsonant)
                var pos = i + consumedLen
                while (pos < n && (word[pos] == ZWNJ || word[pos] == ZWJ)) {
                    pos++
                }

                // Check split matra combinations first
                val splitMatch = matchPrefix(word, pos, ML_SPLIT_VOWEL_MATRAS)
                if (splitMatch != null) {
                    sb.append(splitMatch.second)
                    prevHadVowel = true
                    i = pos + splitMatch.first.length
                    continue
                }

                if (pos < n && word[pos] == '\u0D4D') {
                    // Virama / Chandrakkala
                    val afterVirama = nextNonModifierIndex(word, pos + 1)
                    if (afterVirama >= n) {
                        // Word-final Samvruthokaram: "u", except single യ്/വ്/ര്/ല്/ന് preceded by a vowel
                        if (!(wasSingleSilentCandidate && prevHadVowel)) {
                            sb.append('u')
                        }
                        prevHadVowel = false
                        i = n
                    } else {
                        // Mid-word virama suppresses implicit 'a'
                        prevHadVowel = false
                        i = pos + 1
                    }
                    continue
                }

                if (pos < n) {
                    val matra = ML_MATRAS[word[pos]]
                    if (matra != null) {
                        sb.append(matra)
                        prevHadVowel = true
                        i = pos + 1
                        continue
                    }
                }

                // Implicit 'a'
                sb.append('a')
                prevHadVowel = true
                i = pos
                continue
            }

            // Stray matra or unmapped symbol inside Malayalam block
            val splitMatch = matchPrefix(word, i, ML_SPLIT_VOWEL_MATRAS)
            if (splitMatch != null) {
                sb.append(splitMatch.second)
                prevHadVowel = true
                i += splitMatch.first.length
            } else {
                val matra = ML_MATRAS[ch]
                if (matra != null) {
                    sb.append(matra)
                    prevHadVowel = true
                } else if (ch != '\u0D4D') {
                    sb.append(ch)
                    prevHadVowel = false
                }
                i++
            }
        }
        return sb.toString()
    }

    // =========================================================================
    // Tamil -> Natural Tanglish (U+0B80..U+0BFF)
    // =========================================================================

    private val TA_SPLIT_VOWEL_MATRAS =
        listOf(
            "\u0BC6\u0BBE" to "o", // ெ + ா -> ொ
            "\u0BC7\u0BBE" to "o", // ே + ா -> ோ
            "\u0BC6\u0BD7" to "au", // ெ + ௗ -> ௌ
            "\u0BC6\u0BB3" to "au", // ெ + ள (visual decomposed ௌ)
        )

    private val TA_MATRAS =
        mapOf(
            '\u0BBE' to "aa", // ா
            '\u0BBF' to "i", // ி
            '\u0BC0' to "ee", // ீ
            '\u0BC1' to "u", // ு
            '\u0BC2' to "oo", // ூ
            '\u0BC6' to "e", // ெ
            '\u0BC7' to "e", // ே
            '\u0BC8' to "ai", // ை
            '\u0BCA' to "o", // ொ
            '\u0BCB' to "o", // ோ
            '\u0BCC' to "au", // ௌ
            '\u0BD7' to "au", // ௗ
        )

    private val TA_INDEPENDENT_VOWELS =
        mapOf(
            'அ' to "a",
            'ஆ' to "aa",
            'இ' to "i",
            'ஈ' to "ee",
            'உ' to "u",
            'ஊ' to "oo",
            'எ' to "e",
            'ஏ' to "e",
            'ஐ' to "ai",
            'ஒ' to "o",
            'ஓ' to "o",
            'ஔ' to "au",
        )

    private val TA_CONJUNCTS =
        listOf(
            "ங்க" to "ng",
            "ஞ்ச" to "nj",
            "ண்ட" to "nd",
            "ந்த" to "ndh",
            "ம்ப" to "mb",
            "ன்ற" to "ndr",
            "ற்ற" to "tr",
            "ச்ச" to "ch",
            "க்க" to "kk",
            "ட்ட" to "tt",
            "த்த" to "tth",
            "ப்ப" to "pp",
            "க்ஷ" to "ksh",
            "ண்ண" to "nn",
            "ன்ன" to "nn",
            "ம்ம" to "mm",
            "ல்ல" to "ll",
            "ள்ள" to "ll",
            "ய்ய" to "yy",
            "வ்வ" to "vv",
            "ஸ்ஸ" to "ss",
            "ஃப" to "f",
        )

    private val TA_FIXED_CONSONANTS =
        mapOf(
            'ங' to "ng",
            'ஞ' to "nj",
            'ண' to "n",
            'ந' to "n",
            'ம' to "m",
            'ய' to "y",
            'ர' to "r",
            'ல' to "l",
            'வ' to "v",
            'ழ' to "zh",
            'ள' to "l",
            'ற' to "r",
            'ன' to "n",
            'ஜ' to "j",
            'ஷ' to "sh",
            'ஸ' to "s",
            'ஹ' to "h",
        )

    private val TA_NASALS = setOf('ங', 'ஞ', 'ண', 'ந', 'ம', 'ன')

    fun romanizeTamil(text: String): String =
        romanizeScriptRuns(text, ::isTamilWordChar, ::romanizeTamilWord)

    private fun isTamilWordChar(ch: Char): Boolean =
        ch in '\u0B80'..'\u0BFF' || ch == ZWJ || ch == ZWNJ

    private fun romanizeTamilWord(word: String): String {
        val sb = StringBuilder(word.length * 2)
        var i = 0
        val n = word.length
        var isWordStart = true
        var prevWasVowel = false
        var prevWasNasal = false
        val isTamizhStem = word.startsWith("தமிழ")

        while (i < n) {
            val ch = word[i]
            if (ch == ZWJ || ch == ZWNJ) {
                i++
                continue
            }

            if (ch == '\u0B82') { // Anusvara
                sb.append('m')
                isWordStart = false
                prevWasVowel = false
                prevWasNasal = true
                i++
                continue
            }

            if (ch == '\u0B83') { // Aytham ஃ
                if (i + 1 < n && word[i + 1] == 'ப') {
                    // Handled by conjunct "ஃப" -> "f"
                } else {
                    sb.append('h')
                    isWordStart = false
                    prevWasVowel = false
                    prevWasNasal = false
                    i++
                    continue
                }
            }

            val indepVowel = TA_INDEPENDENT_VOWELS[ch]
            if (indepVowel != null) {
                sb.append(indepVowel)
                isWordStart = false
                prevWasVowel = true
                prevWasNasal = false
                i++
                continue
            }

            var matchedConsonant: String? = null
            var consumedLen = 0
            var currentIsNasal = false

            for ((cluster, roman) in TA_CONJUNCTS) {
                if (word.startsWith(cluster, i)) {
                    matchedConsonant = roman
                    consumedLen = cluster.length
                    break
                }
            }

            if (matchedConsonant == null) {
                val voicedOrStop =
                    when (ch) {
                        'க' -> if (!isWordStart && (prevWasVowel || prevWasNasal)) "g" else "k"
                        'ச' -> "s"
                        'ட' -> if (!isWordStart && (prevWasVowel || prevWasNasal)) "d" else "t"
                        'த' ->
                            when {
                                isWordStart && isTamizhStem -> "t"
                                !isWordStart && (prevWasVowel || prevWasNasal) -> "dh"
                                else -> "th"
                            }
                        'ப' -> if (!isWordStart && (prevWasVowel || prevWasNasal)) "b" else "p"
                        else -> TA_FIXED_CONSONANTS[ch]
                    }
                if (voicedOrStop != null) {
                    matchedConsonant = voicedOrStop
                    consumedLen = 1
                    currentIsNasal = ch in TA_NASALS
                }
            }

            if (matchedConsonant != null) {
                sb.append(matchedConsonant)
                isWordStart = false
                var pos = i + consumedLen
                while (pos < n && (word[pos] == ZWNJ || word[pos] == ZWJ)) {
                    pos++
                }

                val splitMatch = matchPrefix(word, pos, TA_SPLIT_VOWEL_MATRAS)
                if (splitMatch != null) {
                    sb.append(splitMatch.second)
                    prevWasVowel = true
                    prevWasNasal = false
                    i = pos + splitMatch.first.length
                    continue
                }

                if (pos < n && word[pos] == '\u0BCD') {
                    // Pulli suppresses implicit 'a'
                    prevWasVowel = false
                    prevWasNasal = currentIsNasal
                    i = pos + 1
                    continue
                }

                if (pos < n) {
                    val matra = TA_MATRAS[word[pos]]
                    if (matra != null) {
                        sb.append(matra)
                        prevWasVowel = true
                        prevWasNasal = false
                        i = pos + 1
                        continue
                    }
                }

                sb.append('a')
                prevWasVowel = true
                prevWasNasal = false
                i = pos
                continue
            }

            val splitMatch = matchPrefix(word, i, TA_SPLIT_VOWEL_MATRAS)
            if (splitMatch != null) {
                sb.append(splitMatch.second)
                isWordStart = false
                prevWasVowel = true
                prevWasNasal = false
                i += splitMatch.first.length
            } else {
                val matra = TA_MATRAS[ch]
                if (matra != null) {
                    sb.append(matra)
                    isWordStart = false
                    prevWasVowel = true
                    prevWasNasal = false
                } else if (ch != '\u0BCD') {
                    sb.append(ch)
                    isWordStart = false
                    prevWasVowel = false
                    prevWasNasal = false
                }
                i++
            }
        }
        return sb.toString()
    }

    // =========================================================================
    // Hindi / Devanagari -> Natural Hinglish (U+0900..U+097F)
    // =========================================================================

    private val HI_INDEPENDENT_VOWELS =
        mapOf(
            'अ' to "a",
            'आ' to "aa",
            'इ' to "i",
            'ई' to "ee",
            'उ' to "u",
            'ऊ' to "oo",
            'ऋ' to "ri",
            'ए' to "e",
            'ऐ' to "ai",
            'ओ' to "o",
            'औ' to "au",
            'ऑ' to "o",
            'ॲ' to "e",
            'ऍ' to "e",
        )

    private val HI_MATRAS =
        mapOf(
            '\u093E' to "aa", // ा (word-final overrides to "a")
            '\u093F' to "i", // ि
            '\u0940' to "ee", // ी (word-final overrides to "i")
            '\u0941' to "u", // ु
            '\u0942' to "oo", // ू
            '\u0943' to "ri", // ृ
            '\u0945' to "e", // ॅ
            '\u0947' to "e", // े
            '\u0948' to "ai", // ै
            '\u0949' to "o", // ॉ
            '\u094B' to "o", // ो
            '\u094C' to "au", // ौ
        )

    private val HI_NUKTA_PRECOMPOSED =
        mapOf(
            '\u0958' to "q", // क़
            '\u0959' to "kh", // ख़
            '\u095A' to "gh", // ग़
            '\u095B' to "z", // ज़
            '\u095C' to "d", // ड़
            '\u095D' to "dh", // ढ़
            '\u095E' to "f", // फ़
            '\u095F' to "y", // य़
        )

    private val HI_NUKTA_COMPOSED =
        mapOf(
            'क' to "q",
            'ख' to "kh",
            'ग' to "gh",
            'ज' to "z",
            'ड' to "d",
            'ढ' to "dh",
            'फ' to "f",
            'य' to "y",
        )

    private val HI_CONJUNCTS =
        listOf(
            "क्ष" to "ksh",
            "त्र" to "tr",
            "ज्ञ" to "gy",
            "श्र" to "shr",
        )

    private val HI_CONSONANTS =
        mapOf(
            'क' to "k",
            'ख' to "kh",
            'ग' to "g",
            'घ' to "gh",
            'ङ' to "ng",
            'च' to "ch",
            'छ' to "chh",
            'ज' to "j",
            'झ' to "jh",
            'ञ' to "ny",
            'ट' to "t",
            'ठ' to "th",
            'ड' to "d",
            'ढ' to "dh",
            'ण' to "n",
            'त' to "t",
            'थ' to "th",
            'द' to "d",
            'ध' to "dh",
            'न' to "n",
            'प' to "p",
            'फ' to "ph",
            'ब' to "b",
            'भ' to "bh",
            'म' to "m",
            'य' to "y",
            'र' to "r",
            'ल' to "l",
            'ळ' to "l",
            'व' to "v",
            'श' to "sh",
            'ष' to "sh",
            'स' to "s",
            'ह' to "h",
        )

    private val HI_LABIALS = setOf('प', 'फ', 'ब', 'भ', 'म')
    private val HI_HEAVY_FINAL_CLUSTER_ENDS = setOf('य', 'र', 'ल', 'व', 'ण')

    private data class HindiSyllable(
        val onset: String,
        val lastSourceChar: Char?,
        val isCluster: Boolean,
        val isKshOrGy: Boolean,
        val vowel: String,
        val rawMatra: Char?,
        val hasExplicitVowel: Boolean,
        val anusvaraRoman: String?,
        val hasVisarga: Boolean,
    )

    fun romanizeHindi(text: String): String =
        romanizeScriptRuns(text, ::isHindiWordChar, ::romanizeHindiWord)

    private fun isHindiWordChar(ch: Char): Boolean =
        ch in '\u0900'..'\u097F' || ch == ZWJ || ch == ZWNJ

    private fun readHindiConsonantAtom(
        word: String,
        start: Int,
    ): Triple<String, Char, Int>? {
        val n = word.length
        if (start >= n) return null
        val ch = word[start]

        val precomposed = HI_NUKTA_PRECOMPOSED[ch]
        if (precomposed != null) {
            return Triple(precomposed, ch, 1)
        }

        val base = HI_CONSONANTS[ch] ?: return null
        if (start + 1 < n && word[start + 1] == '\u093C') { // Nukta
            val nuktaRoman = HI_NUKTA_COMPOSED[ch] ?: base
            return Triple(nuktaRoman, ch, 2)
        }
        return Triple(base, ch, 1)
    }

    private fun romanizeHindiWord(word: String): String {
        val syllables = mutableListOf<HindiSyllable>()
        var i = 0
        val n = word.length

        while (i < n) {
            val ch = word[i]
            if (ch == ZWJ || ch == ZWNJ) {
                i++
                continue
            }

            if (ch == 'ॐ') {
                syllables.add(
                    HindiSyllable(
                        onset = "",
                        lastSourceChar = ch,
                        isCluster = false,
                        isKshOrGy = false,
                        vowel = "om",
                        rawMatra = null,
                        hasExplicitVowel = true,
                        anusvaraRoman = null,
                        hasVisarga = false,
                    ),
                )
                i++
                continue
            }

            val indepVowel = HI_INDEPENDENT_VOWELS[ch]
            if (indepVowel != null) {
                i++
                var anusvara: Char? = null
                var visarga = false
                while (i < n && (word[i] == '\u0901' || word[i] == '\u0902' || word[i] == '\u0903')) {
                    if (word[i] == '\u0903') visarga = true else anusvara = word[i]
                    i++
                }
                val nextStartChar = nextHindiBaseChar(word, i)
                val anusvaraStr =
                    if (anusvara != null) {
                        if (nextStartChar != null && nextStartChar in HI_LABIALS) "m" else "n"
                    } else {
                        null
                    }
                syllables.add(
                    HindiSyllable(
                        onset = "",
                        lastSourceChar = ch,
                        isCluster = false,
                        isKshOrGy = false,
                        vowel = indepVowel,
                        rawMatra = null,
                        hasExplicitVowel = true,
                        anusvaraRoman = anusvaraStr,
                        hasVisarga = visarga,
                    ),
                )
                continue
            }

            val firstAtom = readHindiConsonantAtom(word, i)
            if (firstAtom != null) {
                val onsetBuilder = StringBuilder()
                var lastSource: Char? = null
                var isCluster = false
                var isKshOrGy = false
                var pos = i

                // Consume consonant cluster joined by halant (\u094D)
                while (true) {
                    // Check special 2-consonant conjuncts at current position
                    var specialConsumed = false
                    for ((conjunct, roman) in HI_CONJUNCTS) {
                        if (word.startsWith(conjunct, pos)) {
                            onsetBuilder.append(roman)
                            lastSource = conjunct.last()
                            isCluster = true
                            if (conjunct == "क्ष" || conjunct == "ज्ञ") isKshOrGy = true
                            pos += conjunct.length
                            specialConsumed = true
                            break
                        }
                    }

                    if (!specialConsumed) {
                        val atom = readHindiConsonantAtom(word, pos) ?: break
                        if (onsetBuilder.isNotEmpty()) isCluster = true
                        onsetBuilder.append(atom.first)
                        lastSource = atom.second
                        pos += atom.third
                    }

                    while (pos < n && (word[pos] == ZWNJ || word[pos] == ZWJ)) {
                        pos++
                    }

                    if (pos < n && word[pos] == '\u094D') {
                        val afterHalant = nextNonModifierIndex(word, pos + 1)
                        val nextAtomOrConjunct =
                            afterHalant < n && (
                                readHindiConsonantAtom(word, afterHalant) != null ||
                                    HI_CONJUNCTS.any { word.startsWith(it.first, afterHalant) }
                            )
                        if (nextAtomOrConjunct) {
                            pos = afterHalant
                            continue
                        }
                    }
                    break
                }

                // Determine vowel after onset cluster
                var vowel = "a"
                var rawMatra: Char? = null
                var hasExplicitVowel = false

                if (pos < n && word[pos] == '\u094D') {
                    // Word-final or pre-punctuation halant -> silent
                    vowel = ""
                    hasExplicitVowel = true
                    pos++
                } else if (pos < n) {
                    val matra = HI_MATRAS[word[pos]]
                    if (matra != null) {
                        rawMatra = word[pos]
                        vowel = matra
                        hasExplicitVowel = true
                        pos++
                    }
                }

                var anusvara: Char? = null
                var visarga = false
                while (pos < n && (word[pos] == '\u0901' || word[pos] == '\u0902' || word[pos] == '\u0903')) {
                    if (word[pos] == '\u0903') visarga = true else anusvara = word[pos]
                    pos++
                }

                val nextStartChar = nextHindiBaseChar(word, pos)
                val anusvaraStr =
                    if (anusvara != null) {
                        if (nextStartChar != null && nextStartChar in HI_LABIALS) "m" else "n"
                    } else {
                        null
                    }

                syllables.add(
                    HindiSyllable(
                        onset = onsetBuilder.toString(),
                        lastSourceChar = lastSource,
                        isCluster = isCluster,
                        isKshOrGy = isKshOrGy,
                        vowel = vowel,
                        rawMatra = rawMatra,
                        hasExplicitVowel = hasExplicitVowel,
                        anusvaraRoman = anusvaraStr,
                        hasVisarga = visarga,
                    ),
                )
                i = pos
                continue
            }

            // Fallback for stray Devanagari diacritic/symbol
            val matra = HI_MATRAS[ch]
            if (matra != null) {
                syllables.add(
                    HindiSyllable("", ch, false, false, matra, ch, true, null, false),
                )
            } else if (ch == '\u0901' || ch == '\u0902') {
                val nextStartChar = nextHindiBaseChar(word, i + 1)
                val mOrN = if (nextStartChar != null && nextStartChar in HI_LABIALS) "m" else "n"
                syllables.add(
                    HindiSyllable("", ch, false, false, mOrN, null, true, null, false),
                )
            } else if (ch == '\u0903') {
                syllables.add(
                    HindiSyllable("", ch, false, false, "h", null, true, null, false),
                )
            } else if (ch != '\u094D' && ch != '\u093C') {
                syllables.add(
                    HindiSyllable(ch.toString(), ch, false, false, "", null, true, null, false),
                )
            }
            i++
        }

        if (syllables.isEmpty()) return ""

        // Apply Hindi schwa deletion from right to left so medial schwas follow syllable rhythm cleanly
        val count = syllables.size
        val keepVowel = BooleanArray(count)

        val last = syllables[count - 1]
        val lastChar = last.lastSourceChar
        keepVowel[count - 1] =
            last.hasExplicitVowel ||
            count == 1 ||
            last.anusvaraRoman != null ||
            (last.isCluster && (last.isKshOrGy || (lastChar != null && lastChar in HI_HEAVY_FINAL_CLUSTER_ENDS)))

        for (idx in count - 2 downTo 1) {
            val s = syllables[idx]
            val prev = syllables[idx - 1]
            val deleteMedial =
                !s.hasExplicitVowel &&
                    !s.isCluster &&
                    s.anusvaraRoman == null &&
                    !s.hasVisarga &&
                    prev.anusvaraRoman == null &&
                    keepVowel[idx + 1]
            keepVowel[idx] = !deleteMedial
        }
        if (count > 1) {
            keepVowel[0] = true
        }

        val sb = StringBuilder(word.length * 2)
        for (idx in 0 until count) {
            val s = syllables[idx]
            sb.append(s.onset)
            if (keepVowel[idx]) {
                val resolvedVowel =
                    if (idx == count - 1) {
                        when (s.rawMatra) {
                            '\u0940' -> "i" // word-final ी -> i (meri, teri, ladki)
                            '\u093E' -> "a" // word-final ा -> a (sapna, kitna, jeena)
                            else -> s.vowel
                        }
                    } else {
                        s.vowel
                    }
                sb.append(resolvedVowel)
            }
            if (s.anusvaraRoman != null) {
                sb.append(s.anusvaraRoman)
            }
            if (s.hasVisarga) {
                sb.append('h')
            }
        }
        return sb.toString()
    }

    private fun nextHindiBaseChar(
        word: String,
        start: Int,
    ): Char? {
        var idx = start
        while (idx < word.length) {
            val ch = word[idx]
            if (ch != ZWJ && ch != ZWNJ) {
                if (ch == '\u095E' || ch == 'फ') return 'फ'
                return ch
            }
            idx++
        }
        return null
    }

    // =========================================================================
    // Telugu (U+0C00..U+0C7F) & Kannada (U+0C80..U+0CFF)
    // =========================================================================

    private class DravidianSpec(
        val range: CharRange,
        val virama: Char,
        val anusvara: Char,
        val visarga: Char,
        val splitMatras: List<Pair<String, String>>,
        val matras: Map<Char, String>,
        val independentVowels: Map<Char, String>,
        val conjuncts: List<Pair<String, String>>,
        val consonants: Map<Char, String>,
        val anusvaraNStops: Set<Char>,
    )

    private val TELUGU_SPEC =
        DravidianSpec(
            range = '\u0C00'..'\u0C7F',
            virama = '\u0C4D',
            anusvara = '\u0C02',
            visarga = '\u0C03',
            splitMatras =
                listOf(
                    "\u0C46\u0C56" to "ai",
                    "\u0C4A\u0C55" to "o",
                    "\u0C46\u0C3E" to "o",
                    "\u0C47\u0C3E" to "o",
                ),
            matras =
                mapOf(
                    '\u0C3E' to "aa", // ా
                    '\u0C3F' to "i", // ి
                    '\u0C40' to "ee", // ీ
                    '\u0C41' to "u", // ు
                    '\u0C42' to "oo", // ూ
                    '\u0C43' to "ru", // ృ
                    '\u0C44' to "roo", // ౄ
                    '\u0C46' to "e", // ె
                    '\u0C47' to "e", // ే
                    '\u0C48' to "ai", // ై
                    '\u0C4A' to "o", // ొ
                    '\u0C4B' to "o", // ో
                    '\u0C4C' to "au", // ౌ
                    '\u0C62' to "lu", // ౢ
                    '\u0C63' to "loo", // ౣ
                ),
            independentVowels =
                mapOf(
                    'అ' to "a",
                    'ఆ' to "aa",
                    'ఇ' to "i",
                    'ఈ' to "ee",
                    'ఉ' to "u",
                    'ఊ' to "oo",
                    'ఋ' to "ru",
                    'ౠ' to "roo",
                    'ఎ' to "e",
                    'ఏ' to "e",
                    'ఐ' to "ai",
                    'ఒ' to "o",
                    'ఓ' to "o",
                    'ఔ' to "au",
                ),
            conjuncts =
                listOf(
                    "క్ష" to "ksh",
                    "జ్ఞ" to "gn",
                ),
            consonants =
                mapOf(
                    'క' to "k",
                    'ఖ' to "kh",
                    'గ' to "g",
                    'ఘ' to "gh",
                    'ఙ' to "ng",
                    'చ' to "ch",
                    'ఛ' to "chh",
                    'జ' to "j",
                    'ఝ' to "jh",
                    'ఞ' to "nj",
                    'ట' to "t",
                    'ఠ' to "th",
                    'డ' to "d",
                    'ఢ' to "dh",
                    'ణ' to "n",
                    'త' to "th",
                    'థ' to "th",
                    'ద' to "d",
                    'ధ' to "dh",
                    'న' to "n",
                    'ప' to "p",
                    'ఫ' to "ph",
                    'బ' to "b",
                    'భ' to "bh",
                    'మ' to "m",
                    'య' to "y",
                    'ర' to "r",
                    'ఱ' to "r",
                    'ల' to "l",
                    'ళ' to "l",
                    'ఴ' to "zh",
                    'వ' to "v",
                    'శ' to "sh",
                    'ష' to "sh",
                    'స' to "s",
                    'హ' to "h",
                    'ౘ' to "ts",
                    'ౙ' to "dz",
                ),
            anusvaraNStops =
                setOf(
                    'క', 'ఖ', 'గ', 'ఘ', 'ఙ',
                    'చ', 'ఛ', 'జ', 'ఝ', 'ఞ',
                    'ట', 'ఠ', 'డ', 'ఢ', 'ణ',
                    'త', 'థ', 'ద', 'ధ', 'న',
                ),
        )

    private val KANNADA_SPEC =
        DravidianSpec(
            range = '\u0C80'..'\u0CFF',
            virama = '\u0CCD',
            anusvara = '\u0C82',
            visarga = '\u0C83',
            splitMatras =
                listOf(
                    "\u0CC6\u0CC2\u0CD5" to "o", // decomposed ೋ
                    "\u0CC6\u0CC2" to "o", // decomposed ೊ
                    "\u0CCA\u0CD5" to "o", // ೊ + ೕ -> ೋ
                    "\u0CC6\u0CD5" to "e", // decomposed ೇ
                    "\u0CC6\u0CD6" to "ai", // decomposed ೈ
                ),
            matras =
                mapOf(
                    '\u0CBE' to "aa", // ಾ
                    '\u0CBF' to "i", // ಿ
                    '\u0CC0' to "ee", // ೀ
                    '\u0CC1' to "u", // ು
                    '\u0CC2' to "oo", // ೂ
                    '\u0CC3' to "ru", // ೃ
                    '\u0CC4' to "roo", // ೄ
                    '\u0CC6' to "e", // ೆ
                    '\u0CC7' to "e", // ೇ
                    '\u0CC8' to "ai", // ೈ
                    '\u0CCA' to "o", // ೊ
                    '\u0CCB' to "o", // ೋ
                    '\u0CCC' to "au", // ೌ
                    '\u0CE2' to "lu", // ೢ
                    '\u0CE3' to "loo", // ೣ
                ),
            independentVowels =
                mapOf(
                    'ಅ' to "a",
                    'ಆ' to "aa",
                    'ಇ' to "i",
                    'ಈ' to "ee",
                    'ಉ' to "u",
                    'ಊ' to "oo",
                    'ಋ' to "ru",
                    'ೠ' to "roo",
                    'ಎ' to "e",
                    'ಏ' to "e",
                    'ಐ' to "ai",
                    'ಒ' to "o",
                    'ಓ' to "o",
                    'ಔ' to "au",
                ),
            conjuncts =
                listOf(
                    "ಕ್ಷ" to "ksh",
                    "ಜ್ಞ" to "gn",
                ),
            consonants =
                mapOf(
                    'ಕ' to "k",
                    'ಖ' to "kh",
                    'ಗ' to "g",
                    'ಘ' to "gh",
                    'ಙ' to "ng",
                    'ಚ' to "ch",
                    'ಛ' to "chh",
                    'ಜ' to "j",
                    'ಝ' to "jh",
                    'ಞ' to "nj",
                    'ಟ' to "t",
                    'ಠ' to "th",
                    'ಡ' to "d",
                    'ಢ' to "dh",
                    'ಣ' to "n",
                    'ತ' to "th",
                    'ಥ' to "th",
                    'ದ' to "d",
                    'ಧ' to "dh",
                    'ನ' to "n",
                    'ಪ' to "p",
                    'ಫ' to "ph",
                    'ಬ' to "b",
                    'ಭ' to "bh",
                    'ಮ' to "m",
                    'ಯ' to "y",
                    'ರ' to "r",
                    'ಱ' to "r",
                    'ಲ' to "l",
                    'ಳ' to "l",
                    'ೞ' to "zh",
                    'ವ' to "v",
                    'ಶ' to "sh",
                    'ಷ' to "sh",
                    'ಸ' to "s",
                    'ಹ' to "h",
                ),
            anusvaraNStops =
                setOf(
                    'ಕ', 'ಖ', 'ಗ', 'ಘ', 'ಙ',
                    'ಚ', 'ಛ', 'ಜ', 'ಝ', 'ಞ',
                    'ಟ', 'ಠ', 'ಡ', 'ಢ', 'ಣ',
                    'ತ', 'ಥ', 'ದ', 'ಧ', 'ನ',
                ),
        )

    fun romanizeTelugu(text: String): String =
        romanizeScriptRuns(
            text,
            { it in TELUGU_SPEC.range || it == ZWJ || it == ZWNJ },
            { romanizeDravidianWord(it, TELUGU_SPEC) },
        )

    fun romanizeKannada(text: String): String =
        romanizeScriptRuns(
            text,
            { it in KANNADA_SPEC.range || it == ZWJ || it == ZWNJ },
            { romanizeDravidianWord(it, KANNADA_SPEC) },
        )

    private fun romanizeDravidianWord(
        word: String,
        spec: DravidianSpec,
    ): String {
        val sb = StringBuilder(word.length * 2)
        var i = 0
        val n = word.length

        while (i < n) {
            val ch = word[i]
            if (ch == ZWJ || ch == ZWNJ) {
                i++
                continue
            }

            if (ch == spec.anusvara) {
                val nextBase = nextNonModifierChar(word, i + 1)
                sb.append(if (nextBase != null && nextBase in spec.anusvaraNStops) "n" else "m")
                i++
                continue
            }

            if (ch == spec.visarga) {
                sb.append('h')
                i++
                continue
            }

            val indepVowel = spec.independentVowels[ch]
            if (indepVowel != null) {
                sb.append(indepVowel)
                i++
                continue
            }

            var matchedConsonant: String? = null
            var consumedLen = 0
            for ((cluster, roman) in spec.conjuncts) {
                if (word.startsWith(cluster, i)) {
                    matchedConsonant = roman
                    consumedLen = cluster.length
                    break
                }
            }

            if (matchedConsonant == null) {
                val single = spec.consonants[ch]
                if (single != null) {
                    matchedConsonant = single
                    consumedLen = 1
                }
            }

            if (matchedConsonant != null) {
                sb.append(matchedConsonant)
                var pos = i + consumedLen
                while (pos < n && (word[pos] == ZWNJ || word[pos] == ZWJ)) {
                    pos++
                }

                val splitMatch = matchPrefix(word, pos, spec.splitMatras)
                if (splitMatch != null) {
                    sb.append(splitMatch.second)
                    i = pos + splitMatch.first.length
                    continue
                }

                if (pos < n && word[pos] == spec.virama) {
                    i = pos + 1
                    continue
                }

                if (pos < n) {
                    val matra = spec.matras[word[pos]]
                    if (matra != null) {
                        sb.append(matra)
                        i = pos + 1
                        continue
                    }
                }

                sb.append('a')
                i = pos
                continue
            }

            val splitMatch = matchPrefix(word, i, spec.splitMatras)
            if (splitMatch != null) {
                sb.append(splitMatch.second)
                i += splitMatch.first.length
            } else {
                val matra = spec.matras[ch]
                if (matra != null) {
                    sb.append(matra)
                } else if (ch != spec.virama) {
                    sb.append(ch)
                }
                i++
            }
        }
        return sb.toString()
    }

    // =========================================================================
    // Shared Helpers
    // =========================================================================

    private inline fun romanizeScriptRuns(
        text: String,
        isScriptChar: (Char) -> Boolean,
        romanizeWord: (String) -> String,
    ): String {
        if (text.isEmpty()) return ""
        val result = StringBuilder(text.length * 2)
        var i = 0
        val n = text.length

        while (i < n) {
            val ch = text[i]
            if (isScriptChar(ch) && ch != ZWJ && ch != ZWNJ) {
                val start = i
                i++
                while (i < n && isScriptChar(text[i])) {
                    i++
                }
                result.append(romanizeWord(text.substring(start, i)))
            } else {
                result.append(ch)
                i++
            }
        }
        return result.toString()
    }

    private fun matchPrefix(
        text: String,
        offset: Int,
        candidates: List<Pair<String, String>>,
    ): Pair<String, String>? {
        for (pair in candidates) {
            if (text.startsWith(pair.first, offset)) {
                return pair
            }
        }
        return null
    }

    private fun nextNonModifierIndex(
        text: String,
        start: Int,
    ): Int {
        var idx = start
        while (idx < text.length && (text[idx] == ZWJ || text[idx] == ZWNJ)) {
            idx++
        }
        return idx
    }

    private fun nextNonModifierChar(
        text: String,
        start: Int,
    ): Char? {
        val idx = nextNonModifierIndex(text, start)
        return if (idx < text.length) text[idx] else null
    }
}
