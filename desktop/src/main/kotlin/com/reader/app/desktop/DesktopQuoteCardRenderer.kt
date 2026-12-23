package com.reader.app.desktop

import com.reader.app.data.QuoteCard
import com.reader.app.data.QuoteCardFont
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.Font
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.FontStyle
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageFilter
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Shader
import org.jetbrains.skia.Surface
import org.jetbrains.skia.Typeface
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/** Фон фотоцитаты на десктопе: фото из ресурсов или процедурный градиент. */
data class DesktopQuoteBackground(
    val id: String,
    val title: String,
    val resource: String? = null,
    /** [верхний, нижний, акцент] цвета процедурного фона. */
    val colors: List<Int>? = null,
    val kind: ProceduralKind = ProceduralKind.Hills,
) {
    enum class ProceduralKind { Sea, Meadow, Mountains, Forest, Night, Shelf, Book, Coffee, Autumn, Winter, Lavender, Sakura, Rain, Paper, Plaid, Field, Mist, City, Hills }
}

/** Список фонов в том же порядке, что и на Android: 20 фото CC0, затем 20 процедурных. */
object DesktopQuoteBackgrounds {
    val photos: List<DesktopQuoteBackground> = listOf(
        DesktopQuoteBackground("photo_01_forest_lake", "Лесное озеро", "quote_bg/quote_bg_01_forest_lake.webp"),
        DesktopQuoteBackground("photo_02_mountain_peaks", "Горные вершины", "quote_bg/quote_bg_02_mountain_peaks.webp"),
        DesktopQuoteBackground("photo_03_mountain_reflection", "Отражение гор", "quote_bg/quote_bg_03_mountain_reflection.webp"),
        DesktopQuoteBackground("photo_04_mountain_sky", "Горы и небо", "quote_bg/quote_bg_04_mountain_sky.webp"),
        DesktopQuoteBackground("photo_05_sea_sunset", "Закат на море", "quote_bg/quote_bg_05_sea_sunset.webp"),
        DesktopQuoteBackground("photo_06_lake_reflection", "Озеро и отражение", "quote_bg/quote_bg_06_lake_reflection.webp"),
        DesktopQuoteBackground("photo_07_soft_leaves", "Мягкие листья", "quote_bg/quote_bg_07_soft_leaves.webp"),
        DesktopQuoteBackground("photo_08_winter_forest", "Зимний лес", "quote_bg/quote_bg_08_winter_forest.webp"),
        DesktopQuoteBackground("photo_09_green_hill_fog", "Зелёный холм в тумане", "quote_bg/quote_bg_09_green_hill_fog.webp"),
        DesktopQuoteBackground("photo_10_desert_dunes", "Пустынные дюны", "quote_bg/quote_bg_10_desert_dunes.webp"),
        DesktopQuoteBackground("photo_11_sky_clouds", "Небо и облака", "quote_bg/quote_bg_11_sky_clouds.webp"),
        DesktopQuoteBackground("photo_12_calm_sea", "Тихое море", "quote_bg/quote_bg_12_calm_sea.webp"),
        DesktopQuoteBackground("photo_13_pink_sea", "Розовое море", "quote_bg/quote_bg_13_pink_sea.webp"),
        DesktopQuoteBackground("photo_14_open_book", "Открытая книга", "quote_bg/quote_bg_14_open_book.webp"),
        DesktopQuoteBackground("photo_15_blank_books", "Светлые книги", "quote_bg/quote_bg_15_blank_books.webp"),
        DesktopQuoteBackground("photo_16_book_stack", "Стопка книг", "quote_bg/quote_bg_16_book_stack.webp"),
        DesktopQuoteBackground("photo_17_library_hall", "Библиотечный зал", "quote_bg/quote_bg_17_library_hall.webp"),
        DesktopQuoteBackground("photo_18_coffee_table", "Кофе на столе", "quote_bg/quote_bg_18_coffee_table.webp"),
        DesktopQuoteBackground("photo_19_rain_window", "Дождь за окном", "quote_bg/quote_bg_19_rain_window.webp"),
        DesktopQuoteBackground("photo_20_concrete_grey", "Серый бетон", "quote_bg/quote_bg_20_concrete_grey.webp"),
    )

    val procedural: List<DesktopQuoteBackground> = listOf(
        DesktopQuoteBackground("sunset_sea", "Море на закате", colors = listOf(0xFF3B2A5A.toInt(), 0xFFE9875B.toInt(), 0xFFFFD38A.toInt()), kind = DesktopQuoteBackground.ProceduralKind.Sea),
        DesktopQuoteBackground("sunny_meadow", "Солнечный луг", colors = listOf(0xFF7EC8E3.toInt(), 0xFF9BCB6B.toInt(), 0xFFFFE066.toInt()), kind = DesktopQuoteBackground.ProceduralKind.Meadow),
        DesktopQuoteBackground("mountains", "Горы", colors = listOf(0xFF6E8FB5.toInt(), 0xFF2E4A63.toInt(), 0xFFF4E4C1.toInt()), kind = DesktopQuoteBackground.ProceduralKind.Mountains),
        DesktopQuoteBackground("forest", "Лес", colors = listOf(0xFF2D4C3A.toInt(), 0xFF16291F.toInt(), 0xFF9CC5A1.toInt()), kind = DesktopQuoteBackground.ProceduralKind.Forest),
        DesktopQuoteBackground("starry_night", "Звёздная ночь", colors = listOf(0xFF10143A.toInt(), 0xFF2A1E4A.toInt(), 0xFFFFF6C8.toInt()), kind = DesktopQuoteBackground.ProceduralKind.Night),
        DesktopQuoteBackground("bookshelf", "Книжная полка", colors = listOf(0xFF5B3A29.toInt(), 0xFF2E1B12.toInt(), 0xFFD4A373.toInt()), kind = DesktopQuoteBackground.ProceduralKind.Shelf),
        DesktopQuoteBackground("open_book", "Открытая книга", colors = listOf(0xFFEADBC8.toInt(), 0xFFC8A97E.toInt(), 0xFF6B4F3A.toInt()), kind = DesktopQuoteBackground.ProceduralKind.Book),
        DesktopQuoteBackground("coffee_book", "Кофе и книга", colors = listOf(0xFF6F4E37.toInt(), 0xFF3B2A20.toInt(), 0xFFE8C39E.toInt()), kind = DesktopQuoteBackground.ProceduralKind.Coffee),
        DesktopQuoteBackground("autumn_park", "Осенний парк", colors = listOf(0xFFE0A458.toInt(), 0xFF8C3B1E.toInt(), 0xFFFFE0A3.toInt()), kind = DesktopQuoteBackground.ProceduralKind.Autumn),
        DesktopQuoteBackground("winter_morning", "Зимнее утро", colors = listOf(0xFFD9E8F5.toInt(), 0xFFB3CDE0.toInt(), 0xFFFFFFFF.toInt()), kind = DesktopQuoteBackground.ProceduralKind.Winter),
        DesktopQuoteBackground("sea_breeze", "Морской бриз", colors = listOf(0xFF8ECFE6.toInt(), 0xFF2C7DA0.toInt(), 0xFFE8F7FC.toInt()), kind = DesktopQuoteBackground.ProceduralKind.Sea),
        DesktopQuoteBackground("lavender_field", "Лавандовое поле", colors = listOf(0xFF9B7EDE.toInt(), 0xFF5E4B9B.toInt(), 0xFFE9DFFF.toInt()), kind = DesktopQuoteBackground.ProceduralKind.Lavender),
        DesktopQuoteBackground("dunes", "Дюны", colors = listOf(0xFFF2C57C.toInt(), 0xFFC77D3A.toInt(), 0xFFFFE9C4.toInt()), kind = DesktopQuoteBackground.ProceduralKind.Hills),
        DesktopQuoteBackground("sakura", "Сакура", colors = listOf(0xFFF7C6D9.toInt(), 0xFFE08AAE.toInt(), 0xFFFFF0F5.toInt()), kind = DesktopQuoteBackground.ProceduralKind.Sakura),
        DesktopQuoteBackground("rain_glass", "Дождь на стекле", colors = listOf(0xFF37474F.toInt(), 0xFF1C262B.toInt(), 0xFFB0BEC5.toInt()), kind = DesktopQuoteBackground.ProceduralKind.Rain),
        DesktopQuoteBackground("paper_ink", "Бумага и чернила", colors = listOf(0xFFF3E9D2.toInt(), 0xFFDCC8A3.toInt(), 0xFF2B2B2B.toInt()), kind = DesktopQuoteBackground.ProceduralKind.Paper),
        DesktopQuoteBackground("cozy_plaid", "Уютный плед", colors = listOf(0xFF7B3F3F.toInt(), 0xFF3E2424.toInt(), 0xFFD9A066.toInt()), kind = DesktopQuoteBackground.ProceduralKind.Plaid),
        DesktopQuoteBackground("golden_field", "Золотое поле", colors = listOf(0xFFE8C547.toInt(), 0xFFB07D2B.toInt(), 0xFFFFF1B8.toInt()), kind = DesktopQuoteBackground.ProceduralKind.Field),
        DesktopQuoteBackground("misty_hills", "Туманные холмы", colors = listOf(0xFFA8B8C8.toInt(), 0xFF586B7A.toInt(), 0xFFE8EEF2.toInt()), kind = DesktopQuoteBackground.ProceduralKind.Mist),
        DesktopQuoteBackground("night_city", "Ночной город", colors = listOf(0xFF141B3C.toInt(), 0xFF3B2E5A.toInt(), 0xFFFFD166.toInt()), kind = DesktopQuoteBackground.ProceduralKind.City),
    )

    val all: List<DesktopQuoteBackground> = photos + procedural

    fun byId(id: String): DesktopQuoteBackground? = all.firstOrNull { it.id == id }
}

/** Раскладка текста фотоцитаты (для отрисовки и проверки попадания пальцем/мышью). */
data class QuoteCardTextBox(
    val quote: Boolean,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val lines: List<String>,
    val fontPx: Float,
    val align: Int,
    val color: Int,
    val font: QuoteCardFont,
    val italic: Boolean,
) {
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
    fun contains(x: Float, y: Float): Boolean = x in left..right && y in top..bottom
}

/** Рисует фотоцитату в квадрат 1080×1080 через Skia. */
object DesktopQuoteCardRenderer {
    const val LOGICAL_SIZE = 1080f
    const val EXPORT_SIZE = 1080
    private const val MAX_QUOTE_CHARS = 420
    private const val BLUR_RENDER_SIZE = 512

    private val resourceCache = ConcurrentHashMap<String, Image?>()
    private val fileCache = ConcurrentHashMap<String, Pair<Long, Image?>>()
    private val typefaceCache = ConcurrentHashMap<String, Typeface>()

    fun renderPng(
        card: QuoteCard,
        backgroundFile: (String) -> File? = { null },
        sizePx: Int = EXPORT_SIZE,
    ): ByteArray {
        val image = renderImage(card, backgroundFile, sizePx)
        return image.encodeToData(EncodedImageFormat.PNG, 100)?.bytes
            ?: error("Не удалось закодировать PNG")
    }

    fun renderImage(
        card: QuoteCard,
        backgroundFile: (String) -> File? = { null },
        sizePx: Int = EXPORT_SIZE,
    ): Image {
        val size = sizePx.coerceIn(64, 2160)
        val surface = Surface.makeRasterN32Premul(size, size)
        try {
            val canvas = surface.canvas
            canvas.save()
            canvas.scale(size / LOGICAL_SIZE, size / LOGICAL_SIZE)
            drawBackground(canvas, card, backgroundFile)
            drawCardText(canvas, card)
            canvas.restore()
            return surface.makeImageSnapshot()
        } finally {
            surface.close()
        }
    }

    /** Подписи «— Автор, «Книга»» в том же виде, что на Android. */
    fun signatureText(authorRaw: String, bookRaw: String): String {
        val author = normalize(authorRaw).removePrefix("—").trim()
        val book = normalize(bookRaw).removePrefix("—").trim().trim('«', '»').trim()
        return when {
            author.isNotEmpty() && book.isNotEmpty() -> "— $author, «$book»"
            author.isNotEmpty() -> "— $author"
            book.isNotEmpty() -> "— «$book»"
            else -> ""
        }
    }

    private fun normalize(text: String): String =
        text.replace(Regex("\\s+"), " ").trim()

    fun textBoxes(card: QuoteCard): List<QuoteCardTextBox> {
        val boxes = ArrayList<QuoteCardTextBox>(2)
        val quoteText = normalize(card.text)
        if (quoteText.isNotEmpty()) {
            val wrapped = if (quoteText.startsWith("«") && quoteText.endsWith("»")) quoteText else "«$quoteText»"
            val tooLong = wrapped.length > MAX_QUOTE_CHARS
            val display = if (tooLong) wrapped.take(MAX_QUOTE_CHARS - 1).trimEnd() + "…" else wrapped
            boxes += placeText(
                raw = display,
                font = card.quoteFont,
                size = 84f * card.quoteSize.coerceIn(0.6f, 1.6f),
                minSize = 30f,
                color = card.quoteColor,
                italic = false,
                bold = false,
                xNorm = card.quoteX,
                yNorm = card.quoteY,
                maxHeight = LOGICAL_SIZE * 0.68f,
                quote = true,
            )
        }
        val signature = signatureText(card.author, card.book)
        if (signature.isNotEmpty()) {
            boxes += placeText(
                raw = signature,
                font = card.authorFont,
                size = 42f * card.authorSize.coerceIn(0.6f, 1.6f),
                minSize = 22f,
                color = card.authorColor,
                italic = true,
                bold = false,
                xNorm = card.authorX,
                yNorm = card.authorY,
                maxHeight = LOGICAL_SIZE * 0.26f,
                quote = false,
            )
        }
        return boxes
    }

    /** Какой блок под логической точкой 0..1080: true — цитата, false — подпись, null — мимо. */
    fun hitTest(card: QuoteCard, logicalX: Float, logicalY: Float): Boolean? {
        val hits = textBoxes(card).filter { it.contains(logicalX, logicalY) }
        if (hits.isEmpty()) return null
        if (hits.size == 1) return hits.first().quote
        val quote = hits.firstOrNull { it.quote }
        val author = hits.firstOrNull { !it.quote }
        if (quote == null) return false
        if (author == null) return true
        fun d(box: QuoteCardTextBox): Float {
            val dx = logicalX - box.centerX
            val dy = logicalY - box.centerY
            return dx * dx + dy * dy
        }
        return d(quote) <= d(author)
    }

    private fun placeText(
        raw: String,
        font: QuoteCardFont,
        size: Float,
        minSize: Float,
        color: Int,
        italic: Boolean,
        bold: Boolean,
        xNorm: Float,
        yNorm: Float,
        maxHeight: Float,
        quote: Boolean,
    ): QuoteCardTextBox {
        val maxWidth = LOGICAL_SIZE * 0.82f
        var fontPx = size
        var lines = wrapText(raw, font, fontPx, italic, bold, maxWidth, Int.MAX_VALUE)
        while (lines.size * fontPx * 1.16f > maxHeight && fontPx > minSize) {
            fontPx *= 0.93f
            lines = wrapText(raw, font, fontPx, italic, bold, maxWidth, Int.MAX_VALUE)
        }
        var maxLines = ((maxHeight / (fontPx * 1.16f)).toInt()).coerceAtLeast(1)
        if (lines.size > maxLines) {
            lines = wrapText(raw, font, fontPx, italic, bold, maxWidth, maxLines)
        }
        val widest = lines.maxOfOrNull { measure(it, font, fontPx, italic, bold) } ?: 0f
        val width = (widest + fontPx * 0.12f).coerceIn(fontPx.coerceAtMost(maxWidth), maxWidth)
        val height = lines.size * fontPx * 1.16f
        val margin = LOGICAL_SIZE * 0.045f
        val cx = xNorm.coerceIn(0f, 1f) * LOGICAL_SIZE
        val cy = yNorm.coerceIn(0f, 1f) * LOGICAL_SIZE
        val maxX = (LOGICAL_SIZE - margin - width).coerceAtLeast(margin)
        val maxY = (LOGICAL_SIZE - margin - height).coerceAtLeast(margin)
        val left = (cx - width / 2f).coerceIn(margin, maxX)
        val top = (cy - height / 2f).coerceIn(margin, maxY)
        val align = when {
            xNorm < 0.36f -> 0
            xNorm > 0.64f -> 2
            else -> 1
        }
        return QuoteCardTextBox(
            quote = quote,
            left = left,
            top = top,
            right = left + width,
            bottom = top + height,
            lines = lines,
            fontPx = fontPx,
            align = align,
            color = color,
            font = font,
            italic = italic,
        )
    }

    private fun drawCardText(canvas: Canvas, card: QuoteCard) {
        textBoxes(card).forEach { box ->
            val font = createFont(box.font, box.fontPx, box.italic, false)
            try {
                val lineHeight = box.fontPx * 1.16f
                val luma = 0.299f * ((box.color shr 16) and 0xFF) + 0.587f * ((box.color shr 8) and 0xFF) + 0.114f * (box.color and 0xFF)
                val shadowColor = if (luma < 118f) 0x99FFFFFF.toInt() else 0xCC000000.toInt()
                val shadow = Paint().apply {
                    isAntiAlias = true
                    color = shadowColor
                }
                val paint = Paint().apply {
                    isAntiAlias = true
                    color = box.color
                }
                box.lines.forEachIndexed { index, line ->
                    val lineWidth = measure(line, box.font, box.fontPx, box.italic, false)
                    val x = when (box.align) {
                        0 -> box.left + box.fontPx * 0.04f
                        2 -> box.right - lineWidth - box.fontPx * 0.04f
                        else -> box.left + (box.right - box.left - lineWidth) / 2f
                    }
                    val baseline = box.top + index * lineHeight + box.fontPx * 0.95f
                    canvas.drawString(line, x, baseline + box.fontPx * 0.06f, font, shadow)
                    canvas.drawString(line, x, baseline, font, paint)
                }
            } finally {
                font.close()
            }
        }
    }

    private fun wrapText(
        text: String,
        fontKind: QuoteCardFont,
        fontPx: Float,
        italic: Boolean,
        bold: Boolean,
        maxWidth: Float,
        maxLines: Int,
    ): List<String> {
        val paragraphs = text.split('\n')
        val lines = ArrayList<String>()
        for (paragraph in paragraphs) {
            val words = paragraph.trim().split(' ').filter { it.isNotEmpty() }
            if (words.isEmpty()) {
                if (lines.isEmpty()) lines += ""
                continue
            }
            var current = ""
            for (word in words) {
                val candidate = if (current.isEmpty()) word else "$current $word"
                if (measure(candidate, fontKind, fontPx, italic, bold) <= maxWidth) {
                    current = candidate
                } else {
                    if (current.isNotEmpty()) {
                        lines += current
                        current = ""
                    }
                    var rest = word
                    while (rest.isNotEmpty() && measure(rest, fontKind, fontPx, italic, bold) > maxWidth) {
                        var cut = rest.length - 1
                        while (cut > 1 && measure(rest.substring(0, cut), fontKind, fontPx, italic, bold) > maxWidth) cut--
                        lines += rest.substring(0, cut.coerceAtLeast(1))
                        rest = rest.substring(cut.coerceAtLeast(1))
                    }
                    current = rest
                }
            }
            if (current.isNotEmpty()) lines += current
        }
        if (lines.size <= maxLines) return lines
        val clipped = lines.take(maxLines.coerceAtLeast(1)).toMutableList()
        val last = clipped.last()
        var trimmed = last.trimEnd()
        while (trimmed.length > 1 && measure("$trimmed…", fontKind, fontPx, italic, bold) > maxWidth) {
            trimmed = trimmed.dropLast(1).trimEnd()
        }
        clipped[clipped.lastIndex] = "$trimmed…"
        return clipped
    }

    private fun measure(text: String, fontKind: QuoteCardFont, fontPx: Float, italic: Boolean, bold: Boolean): Float {
        val font = createFont(fontKind, fontPx, italic, bold)
        return try {
            font.measureTextWidth(text)
        } finally {
            font.close()
        }
    }

    private fun createFont(kind: QuoteCardFont, size: Float, italic: Boolean, bold: Boolean): Font {
        val weight = if (bold) 700 else 400
        val italicFlag = if (italic) 1 else 0
        val families = when (kind) {
            QuoteCardFont.Serif -> listOf("Georgia", "DejaVu Serif", "Liberation Serif", "Times New Roman", "serif")
            QuoteCardFont.Sans -> listOf("DejaVu Sans", "Liberation Sans", "Arial", "Segoe UI", "sans-serif")
            QuoteCardFont.Handwritten -> listOf("Comic Sans MS", "URW Chancery L", "Z003", "cursive", "DejaVu Sans")
            QuoteCardFont.Mono -> listOf("DejaVu Sans Mono", "Liberation Mono", "Consolas", "monospace")
        }
        val key = "${kind.name}|$weight|$italicFlag"
        val typeface = typefaceCache.getOrPut(key) {
            val style = FontStyle(weight, 5, if (italic) org.jetbrains.skia.FontSlant.ITALIC else org.jetbrains.skia.FontSlant.UPRIGHT)
            var tf: Typeface? = null
            for (family in families) {
                tf = runCatching { FontMgr.default.matchFamilyStyle(family, style) }.getOrNull()
                if (tf != null) break
            }
            tf ?: runCatching { FontMgr.default.matchFamilyStyle("DejaVu Sans", FontStyle.NORMAL) }.getOrNull()
                ?: Typeface.makeEmpty()
        }
        return Font(typeface, size)
    }

    private fun drawBackground(canvas: Canvas, card: QuoteCard, backgroundFile: (String) -> File?) {
        val s = LOGICAL_SIZE
        val blur = card.backgroundBlur.coerceIn(0f, 1f)
        val source = backgroundImage(card.backgroundId, backgroundFile)
        if (blur <= 0.01f) {
            drawRawBackground(canvas, source, card)
        } else {
            // Рисуем фон в уменьшенный растр, размываем и растягиваем на карточку.
            val smallSize = BLUR_RENDER_SIZE
            val small = Surface.makeRasterN32Premul(smallSize, smallSize)
            try {
                val sc = small.canvas
                sc.save()
                sc.scale(smallSize / s, smallSize / s)
                drawRawBackground(sc, source, card)
                sc.restore()
                val snapshot = small.makeImageSnapshot()
                val sigma = blur * 26f * (smallSize / s)
                val paint = Paint().apply {
                    isAntiAlias = true
                    imageFilter = ImageFilter.makeBlur(sigma, sigma, FilterTileMode.CLAMP)
                }
                canvas.drawImageRect(
                    snapshot,
                    Rect.makeWH(smallSize.toFloat(), smallSize.toFloat()),
                    Rect.makeWH(s, s),
                    SamplingMode.LINEAR,
                    paint,
                    true,
                )
            } finally {
                small.close()
            }
        }
        // Лёгкое затемнение и виньетка — как на Android.
        canvas.drawRect(Rect.makeWH(s, s), Paint().apply { color = 0x26000000 })
        val vignette = Paint().apply {
            isAntiAlias = true
            shader = Shader.makeRadialGradient(
                s / 2f, s / 2f, s * 0.75f,
                intArrayOf(0x00000000, 0x00000000, 0x64000000),
                floatArrayOf(0f, 0.58f, 1f),
            )
        }
        canvas.drawRect(Rect.makeWH(s, s), vignette)
    }

    private fun drawRawBackground(canvas: Canvas, source: Image?, card: QuoteCard) {
        val s = LOGICAL_SIZE
        if (source != null) {
            val w = source.width.toFloat()
            val h = source.height.toFloat()
            val user = card.backgroundId.startsWith(QuoteCard.USER_BACKGROUND_PREFIX)
            val cropX = if (user) card.backgroundCropX else 0.5f
            val cropY = if (user) card.backgroundCropY else 0.5f
            val zoom = if (user) card.backgroundZoom else 1f
            val base = minOf(w, h)
            val cropSize = (base / zoom.coerceIn(1f, 8f)).coerceAtLeast(1f)
            val half = cropSize / 2f
            val cx = (cropX.coerceIn(0f, 1f) * w).coerceIn(half, w - half)
            val cy = (cropY.coerceIn(0f, 1f) * h).coerceIn(half, h - half)
            val src = Rect.makeLTRB(cx - half, cy - half, cx + half, cy + half)
            canvas.drawImageRect(source, src, Rect.makeWH(s, s), SamplingMode.LINEAR, Paint(), true)
            return
        }
        val background = DesktopQuoteBackgrounds.byId(card.backgroundId)
        drawProcedural(canvas, background ?: DesktopQuoteBackgrounds.procedural.first())
    }

    private fun backgroundImage(id: String, backgroundFile: (String) -> File?): Image? {
        if (id.startsWith(QuoteCard.USER_BACKGROUND_PREFIX)) {
            val file = backgroundFile(id) ?: return null
            if (!file.isFile) return null
            val stamp = file.lastModified() * 31 + file.length()
            val cached = fileCache[file.absolutePath]
            if (cached != null && cached.first == stamp) return cached.second
            val image = runCatching { Image.makeFromEncoded(file.readBytes()) }.getOrNull()
            fileCache[file.absolutePath] = stamp to image
            return image
        }
        val background = DesktopQuoteBackgrounds.byId(id) ?: return null
        val resource = background.resource ?: return null
        return resourceCache.getOrPut(resource) {
            val stream = DesktopQuoteCardRenderer::class.java.classLoader
                ?.getResourceAsStream("com/reader/app/desktop/$resource")
            runCatching { stream?.use { Image.makeFromEncoded(it.readBytes()) } }.getOrNull()
        }
    }

    private fun drawProcedural(canvas: Canvas, bg: DesktopQuoteBackground) {
        val s = LOGICAL_SIZE
        val colors = bg.colors ?: listOf(0xFF3B2A5A.toInt(), 0xFFE9875B.toInt(), 0xFFFFD38A.toInt())
        val top = colors[0]
        val bottom = colors[1]
        val accent = colors[2]
        val gradient = Paint().apply {
            shader = Shader.makeLinearGradient(
                0f, 0f, 0f, s,
                intArrayOf(top, bottom),
            )
        }
        canvas.drawRect(Rect.makeWH(s, s), gradient)
        fun fill(color: Int) = Paint().apply { isAntiAlias = true; this.color = color }
        fun circle(cx: Float, cy: Float, r: Float, color: Int) = canvas.drawCircle(cx, cy, r, fill(color))
        fun oval(l: Float, t: Float, r: Float, b: Float, color: Int) =
            canvas.drawOval(Rect.makeLTRB(l, t, r, b), fill(color))
        fun rect(l: Float, t: Float, r: Float, b: Float, color: Int) =
            canvas.drawRect(Rect.makeLTRB(l, t, r, b), fill(color))
        fun hill(baseY: Float, amp: Float, color: Int) {
            val path = org.jetbrains.skia.Path().apply {
                moveTo(0f, s)
                lineTo(0f, baseY)
                var x = 0f
                while (x <= s) {
                    val y = baseY - amp * kotlin.math.sin((x / s) * Math.PI * 2 + baseY / 200f).toFloat()
                    lineTo(x, y)
                    x += s / 12f
                }
                lineTo(s, s)
                closePath()
            }
            canvas.drawPath(path, fill(color))
        }
        when (bg.kind) {
            DesktopQuoteBackground.ProceduralKind.Sea -> {
                circle(s * 0.62f, s * 0.42f, s * 0.13f, accent)
                rect(0f, s * 0.56f, s, s, (bottom and 0x00FFFFFF) or 0xB0000000.toInt())
                for (i in 0..5) rect(s * 0.08f, s * (0.62f + i * 0.055f), s * (0.42f + i * 0.08f), s * (0.628f + i * 0.055f), (accent and 0x00FFFFFF) or 0x70000000.toInt())
            }
            DesktopQuoteBackground.ProceduralKind.Meadow, DesktopQuoteBackground.ProceduralKind.Field -> {
                circle(s * 0.75f, s * 0.25f, s * 0.1f, accent)
                hill(s * 0.66f, s * 0.06f, (bottom and 0x00FFFFFF) or 0xE0000000.toInt())
                hill(s * 0.8f, s * 0.04f, (bottom and 0x00FFFFFF) or 0xC0000000.toInt())
            }
            DesktopQuoteBackground.ProceduralKind.Mountains -> {
                hill(s * 0.62f, s * 0.18f, (bottom and 0x00FFFFFF) or 0xC0000000.toInt())
                hill(s * 0.78f, s * 0.12f, (bottom and 0x00FFFFFF) or 0xE0000000.toInt())
                circle(s * 0.25f, s * 0.22f, s * 0.08f, accent)
            }
            DesktopQuoteBackground.ProceduralKind.Forest, DesktopQuoteBackground.ProceduralKind.Autumn, DesktopQuoteBackground.ProceduralKind.Sakura -> {
                val trunk = (bottom and 0x00FFFFFF) or 0xD0000000.toInt()
                for (i in 0..4) {
                    val x = s * (0.12f + i * 0.2f)
                    rect(x, s * 0.45f, x + s * 0.045f, s, trunk)
                    circle(x + s * 0.02f, s * 0.42f, s * (0.12f + (i % 2) * 0.03f), if (i % 2 == 0) accent else (bottom and 0x00FFFFFF) or 0xE0000000.toInt())
                }
            }
            DesktopQuoteBackground.ProceduralKind.Night -> {
                val rnd = java.util.Random(7)
                repeat(70) {
                    circle(rnd.nextFloat() * s, rnd.nextFloat() * s * 0.7f, 2f + rnd.nextFloat() * 4f, accent)
                }
                circle(s * 0.78f, s * 0.22f, s * 0.08f, accent)
                hill(s * 0.82f, s * 0.05f, 0xFF080B22.toInt())
            }
            DesktopQuoteBackground.ProceduralKind.Shelf -> {
                rect(0f, s * 0.24f, s, s * 0.3f, accent)
                rect(0f, s * 0.58f, s, s * 0.64f, accent)
                val palette = listOf(0xFF8D5A3B.toInt(), 0xFF4E6E5D.toInt(), 0xFF7B3F4A.toInt(), 0xFF3F5B7B.toInt(), 0xFFB58B5A.toInt(), 0xFF5C4B3A.toInt())
                for (row in 0..1) {
                    var x = s * 0.04f
                    var i = row * 7
                    while (x < s * 0.94f) {
                        val w = s * (0.045f + ((i * 7) % 5) * 0.012f)
                        val h = s * (0.22f + ((i * 3) % 4) * 0.03f)
                        rect(x, s * (0.28f + row * 0.34f) - h + s * 0.28f, x + w, s * (0.3f + row * 0.34f), palette[i % palette.size])
                        x += w + s * 0.012f
                        i++
                    }
                }
            }
            DesktopQuoteBackground.ProceduralKind.Book, DesktopQuoteBackground.ProceduralKind.Paper -> {
                val page = (bottom and 0x00FFFFFF) or 0xA0000000.toInt()
                oval(s * 0.1f, s * 0.3f, s * 0.5f, s * 0.75f, page)
                oval(s * 0.5f, s * 0.3f, s * 0.9f, s * 0.75f, page)
                rect(s * 0.495f, s * 0.3f, s * 0.505f, s * 0.75f, accent)
                for (i in 0..3) {
                    rect(s * 0.16f, s * (0.4f + i * 0.07f), s * 0.44f, s * (0.41f + i * 0.07f), (accent and 0x00FFFFFF) or 0x80000000.toInt())
                    rect(s * 0.56f, s * (0.4f + i * 0.07f), s * 0.84f, s * (0.41f + i * 0.07f), (accent and 0x00FFFFFF) or 0x80000000.toInt())
                }
            }
            DesktopQuoteBackground.ProceduralKind.Coffee -> {
                rect(0f, s * 0.72f, s, s, (bottom and 0x00FFFFFF) or 0xC0000000.toInt())
                oval(s * 0.28f, s * 0.45f, s * 0.62f, s * 0.78f, accent)
                oval(s * 0.33f, s * 0.42f, s * 0.57f, s * 0.64f, 0xFF3B2316.toInt())
                circle(s * 0.62f, s * 0.55f, s * 0.07f, accent)
            }
            DesktopQuoteBackground.ProceduralKind.Winter, DesktopQuoteBackground.ProceduralKind.Mist -> {
                hill(s * 0.65f, s * 0.08f, (bottom and 0x00FFFFFF) or 0x80000000.toInt())
                hill(s * 0.82f, s * 0.05f, (accent and 0x00FFFFFF) or 0xC0000000.toInt())
                circle(s * 0.3f, s * 0.25f, s * 0.09f, (accent and 0x00FFFFFF) or 0xD0000000.toInt())
            }
            DesktopQuoteBackground.ProceduralKind.Lavender -> {
                hill(s * 0.62f, s * 0.05f, (bottom and 0x00FFFFFF) or 0xD0000000.toInt())
                val rnd = java.util.Random(3)
                repeat(80) {
                    val x = rnd.nextFloat() * s
                    val y = s * (0.56f + rnd.nextFloat() * 0.44f)
                    circle(x, y, 3f + rnd.nextFloat() * 5f, (accent and 0x00FFFFFF) or 0xB0000000.toInt())
                }
            }
            DesktopQuoteBackground.ProceduralKind.Rain -> {
                for (i in 0 until 26) {
                    val x = s * (i / 26f) + 12f
                    val paint = Paint().apply {
                        isAntiAlias = true
                        color = (accent and 0x00FFFFFF) or 0x50000000.toInt()
                        strokeWidth = 3f
                    }
                    canvas.drawLine(x, 0f, x - 120f, s, paint)
                }
                oval(s * 0.15f, s * 0.2f, s * 0.85f, s * 0.8f, 0x22FFFFFF.toInt())
            }
            DesktopQuoteBackground.ProceduralKind.Plaid -> {
                for (i in 0..9) {
                    val x = s * i / 10f
                    rect(x, 0f, x + s * 0.018f, s, (bottom and 0x00FFFFFF) or 0x60000000.toInt())
                    rect(0f, x, s, x + s * 0.018f, (bottom and 0x00FFFFFF) or 0x60000000.toInt())
                }
            }
            DesktopQuoteBackground.ProceduralKind.Hills, DesktopQuoteBackground.ProceduralKind.City -> {
                hill(s * 0.68f, s * 0.08f, (bottom and 0x00FFFFFF) or 0xC0000000.toInt())
                hill(s * 0.85f, s * 0.05f, (bottom and 0x00FFFFFF) or 0xE0000000.toInt())
                circle(s * 0.7f, s * 0.26f, s * 0.09f, accent)
            }
        }
    }
}
