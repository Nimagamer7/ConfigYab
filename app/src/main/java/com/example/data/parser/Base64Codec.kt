package com.example.data.parser

/**
 * Pure Kotlin RFC 4648 Base64 codec supporting standard & URL-safe alphabets and missing padding.
 * Works identically on Android API 24+ and local JVM unit tests.
 */
object Base64Codec {
    private const val STD_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    private val DECODE_TABLE = IntArray(128) { -1 }.apply {
        for (i in STD_ALPHABET.indices) {
            this[STD_ALPHABET[i].code] = i
        }
        this['-'.code] = 62
        this['_'.code] = 63
    }

    fun decodeToString(input: String): String? {
        val bytes = decode(input) ?: return null
        return String(bytes, Charsets.UTF_8)
    }

    fun decode(input: String): ByteArray? {
        val clean = buildString(input.length) {
            for (ch in input) {
                if (!ch.isWhitespace() && ch != '=') append(ch)
            }
        }
        if (clean.isEmpty()) return ByteArray(0)
        val out = ByteArray((clean.length * 3) / 4)
        var outIndex = 0
        var buffer = 0
        var bitsLeft = 0
        for (ch in clean) {
            val code = ch.code
            if (code >= 128) return null
            val value = DECODE_TABLE[code]
            if (value < 0) return null
            buffer = (buffer shl 6) or value
            bitsLeft += 6
            if (bitsLeft >= 8) {
                bitsLeft -= 8
                if (outIndex < out.size) {
                    out[outIndex++] = ((buffer shr bitsLeft) and 0xFF).toByte()
                }
            }
        }
        return if (outIndex == out.size) out else out.copyOf(outIndex)
    }

    fun encodeToString(text: String): String {
        val data = text.toByteArray(Charsets.UTF_8)
        if (data.isEmpty()) return ""
        val sb = StringBuilder(((data.size + 2) / 3) * 4)
        var i = 0
        while (i < data.size) {
            val b0 = data[i].toInt() and 0xFF
            val hasB1 = i + 1 < data.size
            val hasB2 = i + 2 < data.size
            val b1 = if (hasB1) data[i + 1].toInt() and 0xFF else 0
            val b2 = if (hasB2) data[i + 2].toInt() and 0xFF else 0

            val triple = (b0 shl 16) or (b1 shl 8) or b2
            sb.append(STD_ALPHABET[(triple shr 18) and 0x3F])
            sb.append(STD_ALPHABET[(triple shr 12) and 0x3F])
            sb.append(if (hasB1) STD_ALPHABET[(triple shr 6) and 0x3F] else '=')
            sb.append(if (hasB2) STD_ALPHABET[triple and 0x3F] else '=')
            i += 3
        }
        return sb.toString()
    }
}
