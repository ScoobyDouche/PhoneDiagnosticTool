package com.phonediagnostic.data.cert

/**
 * Just enough of a DER reader to walk an Android key attestation extension.
 * Definite lengths only (DER forbids the other kind); multi-byte tag numbers
 * are supported because the attestation's authorisation lists use tags like
 * [704] and [709].
 */
class DerElement(
    val tagClass: Int,
    val constructed: Boolean,
    val tagNumber: Int,
    private val data: ByteArray,
    private val start: Int,
    val length: Int
) {
    val content: ByteArray get() = data.copyOfRange(start, start + length)

    /** Children of a constructed element (SEQUENCE, SET, or an explicit tag). */
    fun children(): List<DerElement> {
        require(constructed) { "Not a constructed element" }
        return Der.parseAll(data, start, start + length)
    }

    fun asInt(): Long {
        val bytes = content
        require(bytes.isNotEmpty() && bytes.size <= 8) { "Integer of ${bytes.size} bytes" }
        var value = if (bytes[0] < 0) -1L else 0L
        for (b in bytes) value = (value shl 8) or (b.toLong() and 0xFF)
        return value
    }

    fun asBoolean(): Boolean = content.firstOrNull()?.let { it != 0.toByte() } ?: false

    val isUniversal get() = tagClass == CLASS_UNIVERSAL
    val isContext get() = tagClass == CLASS_CONTEXT

    companion object {
        const val CLASS_UNIVERSAL = 0
        const val CLASS_CONTEXT = 2
        const val TAG_BOOLEAN = 1
        const val TAG_INTEGER = 2
        const val TAG_OCTET_STRING = 4
        const val TAG_ENUMERATED = 10
        const val TAG_SEQUENCE = 16
        const val TAG_SET = 17
    }
}

object Der {

    fun parse(bytes: ByteArray): DerElement {
        val all = parseAll(bytes, 0, bytes.size)
        require(all.size == 1) { "Expected one element, found ${all.size}" }
        return all[0]
    }

    fun parseAll(data: ByteArray, from: Int, to: Int): List<DerElement> {
        val out = ArrayList<DerElement>()
        var pos = from
        while (pos < to) {
            val first = data[pos].toInt() and 0xFF
            pos++
            val tagClass = first ushr 6
            val constructed = first and 0x20 != 0
            var tagNumber = first and 0x1F
            if (tagNumber == 0x1F) {
                tagNumber = 0
                var b: Int
                var guard = 0
                do {
                    require(pos < to) { "Truncated tag" }
                    b = data[pos].toInt() and 0xFF
                    pos++
                    tagNumber = (tagNumber shl 7) or (b and 0x7F)
                    require(++guard <= 4) { "Tag number too large" }
                } while (b and 0x80 != 0)
            }
            require(pos < to) { "Truncated length" }
            var length = data[pos].toInt() and 0xFF
            pos++
            if (length and 0x80 != 0) {
                val count = length and 0x7F
                require(count in 1..4) { "Unsupported length form" }
                length = 0
                repeat(count) {
                    require(pos < to) { "Truncated length" }
                    length = (length shl 8) or (data[pos].toInt() and 0xFF)
                    pos++
                }
            }
            require(length >= 0 && pos + length <= to) { "Element overruns its container" }
            out += DerElement(tagClass, constructed, tagNumber, data, pos, length)
            pos += length
        }
        return out
    }
}
