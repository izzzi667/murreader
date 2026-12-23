package com.reader.app.parser

/**
 * Размеры растрового изображения по его заголовку, без декодирования целиком.
 * Чистый JVM-код: работает и в юнит-тестах, и на устройстве.
 */
object ImageInfo {

    /** Ширина и высота или null, если формат не распознан. */
    fun dimensions(bytes: ByteArray): Pair<Int, Int>? {
        png(bytes)?.let { return it }
        gif(bytes)?.let { return it }
        jpeg(bytes)?.let { return it }
        webp(bytes)?.let { return it }
        bmp(bytes)?.let { return it }
        return null
    }

    fun mediaType(bytes: ByteArray): String = when {
        bytes.startsWith(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)) -> "image/png"
        bytes.startsWith(byteArrayOf(0x47, 0x49, 0x46, 0x38)) -> "image/gif"
        bytes.startsWith(byteArrayOf(0xFF.toByte(), 0xD8.toByte())) -> "image/jpeg"
        bytes.startsWith("RIFF".toByteArray()) && bytes.size > 12 &&
            String(bytes, 8, 4, Charsets.US_ASCII) == "WEBP" -> "image/webp"
        bytes.startsWith(byteArrayOf(0x42, 0x4D)) -> "image/bmp"
        else -> "application/octet-stream"
    }

    /**
     * Чёрная тушь на прозрачном фоне: PNG в градациях серого (color type 0/4).
     * Такие иллюстрации в тёмной теме нужно перекрашивать в цвет текста.
     */
    fun isMonochromeInk(bytes: ByteArray): Boolean {
        if (bytes.size < 26) return false
        if (!bytes.startsWith(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))) {
            return false
        }
        val colorType = bytes[25].toInt() and 0xFF
        return colorType == 0 || colorType == 4
    }

    fun mediaTypeByExtension(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "bmp" -> "image/bmp"
        "svg" -> "image/svg+xml"
        else -> "application/octet-stream"
    }

    // PNG: сигнатура, затем IHDR с шириной и высотой (big-endian).
    private fun png(b: ByteArray): Pair<Int, Int>? {
        if (b.size < 24) return null
        if (!b.startsWith(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))) return null
        if (String(b, 12, 4, Charsets.US_ASCII) != "IHDR") return null
        return u32be(b, 16) to u32be(b, 20)
    }

    // GIF: сигнатура, затем логический экран — ширина и высота (little-endian).
    private fun gif(b: ByteArray): Pair<Int, Int>? {
        if (b.size < 10) return null
        if (!b.startsWith(byteArrayOf(0x47, 0x49, 0x46, 0x38))) return null
        return u16le(b, 6) to u16le(b, 8)
    }

    // JPEG: идём по сегментам до SOF, где лежат высота и ширина.
    private fun jpeg(b: ByteArray): Pair<Int, Int>? {
        if (b.size < 4 || b[0] != 0xFF.toByte() || b[1] != 0xD8.toByte()) return null
        var i = 2
        while (i + 9 < b.size) {
            if (b[i] != 0xFF.toByte()) {
                i++
                continue
            }
            val marker = b[i + 1].toInt() and 0xFF
            if (marker == 0xD8 || marker == 0xD9 || marker in 0xD0..0xD7) {
                i += 2
                continue
            }
            val length = ((b[i + 2].toInt() and 0xFF) shl 8) or (b[i + 3].toInt() and 0xFF)
            val isSof = marker in 0xC0..0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC
            if (isSof) {
                val height = ((b[i + 5].toInt() and 0xFF) shl 8) or (b[i + 6].toInt() and 0xFF)
                val width = ((b[i + 7].toInt() and 0xFF) shl 8) or (b[i + 8].toInt() and 0xFF)
                return width to height
            }
            if (length < 2) return null
            i += 2 + length
        }
        return null
    }

    // WebP: RIFF-контейнер; размеры в VP8X (24 бита) или в заголовке VP8.
    private fun webp(b: ByteArray): Pair<Int, Int>? {
        if (b.size < 30) return null
        if (!b.startsWith("RIFF".toByteArray())) return null
        if (String(b, 8, 4, Charsets.US_ASCII) != "WEBP") return null
        return when (String(b, 12, 4, Charsets.US_ASCII)) {
            "VP8X" -> (1 + u24le(b, 24)) to (1 + u24le(b, 27))
            "VP8 " -> (u16le(b, 26) and 0x3FFF) to (u16le(b, 28) and 0x3FFF)
            "VP8L" -> {
                val bits = u32le(b, 21)
                ((bits and 0x3FFF) + 1) to (((bits shr 14) and 0x3FFF) + 1)
            }
            else -> null
        }
    }

    private fun bmp(b: ByteArray): Pair<Int, Int>? {
        if (b.size < 26) return null
        if (b[0] != 0x42.toByte() || b[1] != 0x4D.toByte()) return null
        val width = i32le(b, 18)
        val height = i32le(b, 22)
        return width to kotlin.math.abs(height)
    }

    private fun ByteArray.startsWith(prefix: ByteArray): Boolean {
        if (size < prefix.size) return false
        for (i in prefix.indices) if (this[i] != prefix[i]) return false
        return true
    }

    private fun u32be(b: ByteArray, o: Int): Int =
        ((b[o].toInt() and 0xFF) shl 24) or ((b[o + 1].toInt() and 0xFF) shl 16) or
            ((b[o + 2].toInt() and 0xFF) shl 8) or (b[o + 3].toInt() and 0xFF)

    private fun u16le(b: ByteArray, o: Int): Int =
        (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)

    private fun u24le(b: ByteArray, o: Int): Int =
        (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8) or ((b[o + 2].toInt() and 0xFF) shl 16)

    private fun u32le(b: ByteArray, o: Int): Int =
        (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8) or
            ((b[o + 2].toInt() and 0xFF) shl 16) or ((b[o + 3].toInt() and 0xFF) shl 24)

    private fun i32le(b: ByteArray, o: Int): Int = u32le(b, o)
}
