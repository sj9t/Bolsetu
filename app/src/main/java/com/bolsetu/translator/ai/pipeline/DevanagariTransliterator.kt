package com.bolsetu.translator.ai.pipeline

/**
 * Deterministic Devanagari -> Romanized Hindi phonetic converter.
 * Used strictly as a fallback when a user enters Devanagari Hindi before
 * downloading the NLLB-200 Devanagari ONNX pack, allowing QuietChip Hinglish MT
 * to translate it seamlessly offline.
 */
object DevanagariTransliterator {

    private val CONSONANTS = hashMapOf(
        'क' to "k", 'ख' to "kh", 'ग' to "g", 'घ' to "gh", 'ङ' to "ng",
        'च' to "ch", 'छ' to "chh", 'ज' to "j", 'झ' to "jh", 'ञ' to "ny",
        'ट' to "t", 'ठ' to "th", 'ड' to "d", 'ढ' to "dh", 'ण' to "n",
        'त' to "t", 'थ' to "th", 'द' to "d", 'ध' to "dh", 'न' to "n",
        'प' to "p", 'फ' to "ph", 'ब' to "b", 'भ' to "bh", 'म' to "m",
        'य' to "y", 'र' to "r", 'ल' to "l", 'व' to "v", 'श' to "sh",
        'ष' to "sh", 'स' to "s", 'ह' to "h",
        'क़' to "q", 'ख़' to "kh", 'ग़' to "gh", 'ज़' to "z", 'ड़' to "r",
        'ढ़' to "rh", 'फ़' to "f", 'य़' to "y"
    )

    private val VOWELS = hashMapOf(
        'अ' to "a", 'आ' to "aa", 'इ' to "i", 'ई' to "ee", 'उ' to "u", 'ऊ' to "oo",
        'ऋ' to "ri", 'ए' to "e", 'ऐ' to "ai", 'ओ' to "o", 'औ' to "au",
        'ॲ' to "ae", 'ऑ' to "o"
    )

    private val MATRAS = hashMapOf(
        'ा' to "aa", 'ि' to "i", 'ी' to "ee", 'ु' to "u", 'ू' to "oo",
        'ृ' to "ri", 'े' to "e", 'ै' to "ai", 'ो' to "o", 'ौ' to "au",
        'ॅ' to "e", 'ॉ' to "o"
    )

    private val DIGITS = hashMapOf(
        '०' to '0', '१' to '1', '२' to '2', '३' to '3', '४' to '4',
        '५' to '5', '६' to '6', '७' to '7', '८' to '8', '९' to '9'
    )

    private const val VIRAMA = '्'
    private const val NUKTA = '़'

    fun toRoman(input: String): String {
        val sb = StringBuilder(input.length * 2)
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            when {
                ch in VOWELS -> {
                    sb.append(VOWELS[ch])
                    i++
                }
                ch in CONSONANTS -> {
                    var base = CONSONANTS[ch]!!
                    var nextIdx = i + 1
                    if (nextIdx < input.length && input[nextIdx] == NUKTA) {
                        base = applyNukta(ch, base)
                        nextIdx++
                    }
                    val next = if (nextIdx < input.length) input[nextIdx] else '\u0000'
                    when {
                        next == VIRAMA -> {
                            sb.append(base)
                            i = nextIdx + 1
                        }
                        next in MATRAS -> {
                            sb.append(base).append(MATRAS[next])
                            i = nextIdx + 1
                        }
                        else -> {
                            sb.append(base)
                            // Schwa deletion at word-final position in Hindi
                            val isWordEnd = next == '\u0000' || next.isWhitespace() ||
                                next in "।,.!?;:\"'()-/"
                            if (!isWordEnd) {
                                sb.append('a')
                            }
                            i = nextIdx
                        }
                    }
                }
                ch == 'ं' -> {
                    sb.append('n')
                    i++
                }
                ch == 'ँ' -> {
                    sb.append('n')
                    i++
                }
                ch == 'ः' -> {
                    sb.append('h')
                    i++
                }
                ch == '।' -> {
                    sb.append('.')
                    i++
                }
                ch in DIGITS -> {
                    sb.append(DIGITS[ch])
                    i++
                }
                else -> {
                    sb.append(ch)
                    i++
                }
            }
        }
        return sb.toString()
    }

    private fun applyNukta(ch: Char, fallback: String): String = when (ch) {
        'ज' -> "z"
        'फ' -> "f"
        'क' -> "q"
        'ख' -> "kh"
        'ग' -> "gh"
        'ड' -> "r"
        'ढ' -> "rh"
        else -> fallback
    }
}
