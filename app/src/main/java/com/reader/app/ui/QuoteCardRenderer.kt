package com.reader.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.util.LruCache
import androidx.annotation.DrawableRes
import com.reader.app.R
import com.reader.app.data.QuoteCard
import com.reader.app.data.QuoteCardFont
import java.util.Random
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Фоны для фотоцитат: сначала 20 фотографий CC0, затем 20 процедурных фонов.
 * Пользовательский фон хранится отдельным файлом и задаётся id вида `user:<файл>`.
 */
enum class QuoteCardBackground(
    val id: String,
    @DrawableRes val drawableRes: Int? = null,
) {
    PhotoForestLake("photo_01_forest_lake", R.drawable.quote_bg_01_forest_lake),
    PhotoMountainPeaks("photo_02_mountain_peaks", R.drawable.quote_bg_02_mountain_peaks),
    PhotoMountainReflection("photo_03_mountain_reflection", R.drawable.quote_bg_03_mountain_reflection),
    PhotoMountainSky("photo_04_mountain_sky", R.drawable.quote_bg_04_mountain_sky),
    PhotoSeaSunset("photo_05_sea_sunset", R.drawable.quote_bg_05_sea_sunset),
    PhotoLakeReflection("photo_06_lake_reflection", R.drawable.quote_bg_06_lake_reflection),
    PhotoSoftLeaves("photo_07_soft_leaves", R.drawable.quote_bg_07_soft_leaves),
    PhotoWinterForest("photo_08_winter_forest", R.drawable.quote_bg_08_winter_forest),
    PhotoGreenHillFog("photo_09_green_hill_fog", R.drawable.quote_bg_09_green_hill_fog),
    PhotoDesertDunes("photo_10_desert_dunes", R.drawable.quote_bg_10_desert_dunes),
    PhotoSkyClouds("photo_11_sky_clouds", R.drawable.quote_bg_11_sky_clouds),
    PhotoCalmSea("photo_12_calm_sea", R.drawable.quote_bg_12_calm_sea),
    PhotoPinkSea("photo_13_pink_sea", R.drawable.quote_bg_13_pink_sea),
    PhotoOpenBook("photo_14_open_book", R.drawable.quote_bg_14_open_book),
    PhotoBlankBooks("photo_15_blank_books", R.drawable.quote_bg_15_blank_books),
    PhotoBookStack("photo_16_book_stack", R.drawable.quote_bg_16_book_stack),
    PhotoLibraryHall("photo_17_library_hall", R.drawable.quote_bg_17_library_hall),
    PhotoCoffeeTable("photo_18_coffee_table", R.drawable.quote_bg_18_coffee_table),
    PhotoRainWindow("photo_19_rain_window", R.drawable.quote_bg_19_rain_window),
    PhotoConcreteGrey("photo_20_concrete_grey", R.drawable.quote_bg_20_concrete_grey),
    SunsetSea("sunset_sea"),
    SunnyMeadow("sunny_meadow"),
    Mountains("mountains"),
    Forest("forest"),
    StarryNight("starry_night"),
    Bookshelf("bookshelf"),
    OpenBook("open_book"),
    CoffeeBook("coffee_book"),
    AutumnPark("autumn_park"),
    WinterMorning("winter_morning"),
    SeaBreeze("sea_breeze"),
    LavenderField("lavender_field"),
    Dunes("dunes"),
    Sakura("sakura"),
    RainGlass("rain_glass"),
    PaperInk("paper_ink"),
    CozyPlaid("cozy_plaid"),
    GoldenField("golden_field"),
    MistyHills("misty_hills"),
    NightCity("night_city"),
    ;

    val isPhoto: Boolean get() = drawableRes != null

    companion object {
        val photoBackgrounds: List<QuoteCardBackground> get() = entries.filter { it.isPhoto }
        val proceduralBackgrounds: List<QuoteCardBackground> get() = entries.filter { !it.isPhoto }

        fun byId(id: String): QuoteCardBackground =
            entries.firstOrNull { it.id == id } ?: SunsetSea
    }
}

/**
 * Рисует фон и текст фотоцитаты в логическом квадрате 1080×1080.
 * Один и тот же код используется для предпросмотра в редакторе и для экспорта PNG,
 * поэтому картинка в списке всегда совпадает с тем, что видел пользователь.
 */
object QuoteCardRenderer {

    const val LOGICAL_SIZE = 1080f
    const val EXPORT_SIZE = 1080
    private const val BLUR_RENDER_SIZE = 512

    /** Кэш исходных фотографий фонов и размытых версий, чтобы перетаскивание текста не тормозило. */
    private val rawCache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private val blurCache = object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun renderBitmap(card: QuoteCard, context: Context, sizePx: Int = EXPORT_SIZE): Bitmap {
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawCard(canvas, sizePx.toFloat(), card, context)
        return bitmap
    }

    fun drawCard(canvas: Canvas, sizePx: Float, card: QuoteCard, context: Context) {
        if (sizePx <= 0f) return
        val save = canvas.save()
        canvas.scale(sizePx / LOGICAL_SIZE, sizePx / LOGICAL_SIZE)
        drawBackgroundInternal(canvas, card, context)
        drawCardText(canvas, card)
        canvas.restoreToCount(save)
    }

    fun drawBackgroundPreview(canvas: Canvas, sizePx: Float, backgroundId: String, context: Context) {
        if (sizePx <= 0f) return
        val save = canvas.save()
        canvas.scale(sizePx / LOGICAL_SIZE, sizePx / LOGICAL_SIZE)
        val previewCard = QuoteCard(
            id = "preview",
            text = "",
            backgroundId = backgroundId,
        )
        drawBackgroundInternal(canvas, previewCard, context)
        canvas.restoreToCount(save)
    }

    private fun drawBackgroundInternal(canvas: Canvas, card: QuoteCard, context: Context) {
        val s = LOGICAL_SIZE
        val blur = card.backgroundBlur.coerceIn(0f, 1f)
        if (blur <= 0.01f) {
            drawRawBackground(
                canvas,
                card.backgroundId,
                context,
                card.backgroundCropX,
                card.backgroundCropY,
                card.backgroundZoom,
            )
        } else {
            val blurStep = (blur * 20f).roundToInt().coerceIn(1, 20)
            val file = com.reader.app.data.QuoteCardsStore(context).backgroundFile(card.backgroundId)
            val key = "${card.backgroundId}|$blurStep|${card.backgroundCropX}|" +
                "${card.backgroundCropY}|${card.backgroundZoom}|${file?.lastModified() ?: 0L}"
            val blurred = blurCache.get(key) ?: run {
                val small = Bitmap.createBitmap(BLUR_RENDER_SIZE, BLUR_RENDER_SIZE, Bitmap.Config.ARGB_8888)
                val smallCanvas = Canvas(small)
                val save = smallCanvas.save()
                smallCanvas.scale(
                    BLUR_RENDER_SIZE / LOGICAL_SIZE,
                    BLUR_RENDER_SIZE / LOGICAL_SIZE,
                )
                drawRawBackground(
                    smallCanvas,
                    card.backgroundId,
                    context,
                    card.backgroundCropX,
                    card.backgroundCropY,
                    card.backgroundZoom,
                )
                smallCanvas.restoreToCount(save)
                val radius = (blurStep / 20f * 26f).roundToInt().coerceAtLeast(1)
                val result = blurBitmap(small, radius)
                if (result !== small) small.recycle()
                blurCache.put(key, result)
                result
            }
            canvas.drawBitmap(
                blurred,
                null,
                RectF(0f, 0f, s, s),
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG),
            )
        }
        // Затемнение и виньетка: текст с тенью читается на любом фоне.
        canvas.drawRect(0f, 0f, s, s, fill(0x26000000))
        val vignette = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                s / 2f,
                s / 2f,
                s * 0.75f,
                intArrayOf(0x00000000, 0x00000000, 0x64000000),
                floatArrayOf(0f, 0.58f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, s, s, vignette)
    }

    private fun drawRawBackground(
        canvas: Canvas,
        backgroundId: String,
        context: Context,
        cropX: Float,
        cropY: Float,
        zoom: Float,
    ) {
        if (backgroundId.startsWith(QuoteCard.USER_BACKGROUND_PREFIX)) {
            val file = com.reader.app.data.QuoteCardsStore(context).backgroundFile(backgroundId)
            val bitmap = file?.let { loadFileBitmap(it) }
            if (bitmap != null) {
                drawBitmapCropped(canvas, bitmap, cropX, cropY, zoom)
            } else {
                drawSunsetSea(canvas)
            }
            return
        }
        val background = QuoteCardBackground.byId(backgroundId)
        val res = background.drawableRes
        if (res != null) {
            val bitmap = loadResourceBitmap(context, res)
            if (bitmap != null) {
                drawBitmapCropped(canvas, bitmap, 0.5f, 0.5f, 1f)
            } else {
                drawSunsetSea(canvas)
            }
            return
        }
        when (background) {
            QuoteCardBackground.SunsetSea -> drawSunsetSea(canvas)
            QuoteCardBackground.SunnyMeadow -> drawSunnyMeadow(canvas)
            QuoteCardBackground.Mountains -> drawMountains(canvas)
            QuoteCardBackground.Forest -> drawForest(canvas)
            QuoteCardBackground.StarryNight -> drawStarryNight(canvas)
            QuoteCardBackground.Bookshelf -> drawBookshelf(canvas)
            QuoteCardBackground.OpenBook -> drawOpenBook(canvas)
            QuoteCardBackground.CoffeeBook -> drawCoffeeBook(canvas)
            QuoteCardBackground.AutumnPark -> drawAutumnPark(canvas)
            QuoteCardBackground.WinterMorning -> drawWinterMorning(canvas)
            QuoteCardBackground.SeaBreeze -> drawSeaBreeze(canvas)
            QuoteCardBackground.LavenderField -> drawLavenderField(canvas)
            QuoteCardBackground.Dunes -> drawDunes(canvas)
            QuoteCardBackground.Sakura -> drawSakura(canvas)
            QuoteCardBackground.RainGlass -> drawRainGlass(canvas)
            QuoteCardBackground.PaperInk -> drawPaperInk(canvas)
            QuoteCardBackground.CozyPlaid -> drawCozyPlaid(canvas)
            QuoteCardBackground.GoldenField -> drawGoldenField(canvas)
            QuoteCardBackground.MistyHills -> drawMistyHills(canvas)
            QuoteCardBackground.NightCity -> drawNightCity(canvas)
            else -> drawSunsetSea(canvas)
        }
    }

    private fun loadResourceBitmap(context: Context, @DrawableRes res: Int): Bitmap? {
        val appContext = context.applicationContext
        val key = "res:$res"
        rawCache.get(key)?.let { return it }
        val bitmap = runCatching {
            BitmapFactory.decodeResource(appContext.resources, res)
        }.getOrNull() ?: return null
        rawCache.put(key, bitmap)
        return bitmap
    }

    private fun loadFileBitmap(file: java.io.File): Bitmap? {
        if (!file.exists()) return null
        val key = "file:${file.absolutePath}:${file.lastModified()}:${file.length()}"
        rawCache.get(key)?.let { return it }
        val bitmap = runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull() ?: return null
        rawCache.put(key, bitmap)
        return bitmap
    }

    /** Рисует квадратную обрезку выбранного фона: центр в долях и масштаб. */
    private fun drawBitmapCropped(
        canvas: Canvas,
        bitmap: Bitmap,
        cropX: Float,
        cropY: Float,
        zoom: Float,
    ) {
        val s = LOGICAL_SIZE
        val w = bitmap.width.toFloat()
        val h = bitmap.height.toFloat()
        if (w <= 0f || h <= 0f) return
        val base = minOf(w, h)
        val cropSize = (base / zoom.coerceIn(1f, 8f)).coerceAtLeast(1f)
        val half = cropSize / 2f
        val cx = (cropX.coerceIn(0f, 1f) * w).coerceIn(half, w - half)
        val cy = (cropY.coerceIn(0f, 1f) * h).coerceIn(half, h - half)
        val src = Rect(
            (cx - half).toInt(),
            (cy - half).toInt(),
            (cx + half).toInt(),
            (cy + half).toInt(),
        )
        canvas.drawBitmap(
            bitmap,
            src,
            RectF(0f, 0f, s, s),
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG),
        )
    }

    private fun blurBitmap(source: Bitmap, radius: Int): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)
        val temp = IntArray(w * h)
        repeat(3) {
            boxBlurHorizontal(pixels, temp, w, h, radius)
            boxBlurVertical(temp, pixels, w, h, radius)
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    private fun boxBlurHorizontal(src: IntArray, dst: IntArray, w: Int, h: Int, radius: Int) {
        val div = radius * 2 + 1
        for (y in 0 until h) {
            val row = y * w
            var sumA = 0
            var sumR = 0
            var sumG = 0
            var sumB = 0
            for (i in -radius..radius) {
                val p = src[row + i.coerceIn(0, w - 1)]
                sumA += p ushr 24
                sumR += (p shr 16) and 0xFF
                sumG += (p shr 8) and 0xFF
                sumB += p and 0xFF
            }
            for (x in 0 until w) {
                dst[row + x] = ((sumA / div) shl 24) or
                    (((sumR / div) and 0xFF) shl 16) or
                    (((sumG / div) and 0xFF) shl 8) or
                    ((sumB / div) and 0xFF)
                val outP = src[row + (x - radius).coerceIn(0, w - 1)]
                val inP = src[row + (x + radius + 1).coerceIn(0, w - 1)]
                sumA += (inP ushr 24) - (outP ushr 24)
                sumR += ((inP shr 16) and 0xFF) - ((outP shr 16) and 0xFF)
                sumG += ((inP shr 8) and 0xFF) - ((outP shr 8) and 0xFF)
                sumB += (inP and 0xFF) - (outP and 0xFF)
            }
        }
    }

    private fun boxBlurVertical(src: IntArray, dst: IntArray, w: Int, h: Int, radius: Int) {
        val div = radius * 2 + 1
        for (x in 0 until w) {
            var sumA = 0
            var sumR = 0
            var sumG = 0
            var sumB = 0
            for (i in -radius..radius) {
                val p = src[i.coerceIn(0, h - 1) * w + x]
                sumA += p ushr 24
                sumR += (p shr 16) and 0xFF
                sumG += (p shr 8) and 0xFF
                sumB += p and 0xFF
            }
            for (y in 0 until h) {
                dst[y * w + x] = ((sumA / div) shl 24) or
                    (((sumR / div) and 0xFF) shl 16) or
                    (((sumG / div) and 0xFF) shl 8) or
                    ((sumB / div) and 0xFF)
                val outP = src[(y - radius).coerceIn(0, h - 1) * w + x]
                val inP = src[(y + radius + 1).coerceIn(0, h - 1) * w + x]
                sumA += (inP ushr 24) - (outP ushr 24)
                sumR += ((inP shr 16) and 0xFF) - ((outP shr 16) and 0xFF)
                sumG += ((inP shr 8) and 0xFF) - ((outP shr 8) and 0xFF)
                sumB += (inP and 0xFF) - (outP and 0xFF)
            }
        }
    }

    // ---------- Текст ----------

    /** Вид перетаскиваемого текстового блока на карточке. */
    enum class TextKind { Quote, Author }

    /** Прямоугольник текстового блока в логических координатах 1080×1080. */
    data class TextBox(
        val kind: TextKind,
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
    ) {
        val centerX: Float get() = (left + right) / 2f
        val centerY: Float get() = (top + bottom) / 2f
        fun contains(x: Float, y: Float): Boolean = x in left..right && y in top..bottom
    }

    private data class PlacedText(
        val kind: TextKind,
        val layout: StaticLayout,
        val x: Float,
        val y: Float,
        val truncated: Boolean = false,
    )

    private val whitespace = Regex("\\s+")
    private const val MAX_QUOTE_CHARS = 1500

    private fun normalizeDisplayText(raw: String): String =
        raw.trim().replace(whitespace, " ")

    /** Обрезается ли длинная цитата на карточке (показываем предупреждение в редакторе). */
    fun isQuoteTruncated(card: QuoteCard): Boolean = placeQuote(card)?.truncated == true

    private fun drawCardText(canvas: Canvas, card: QuoteCard) {
        listOfNotNull(placeQuote(card), placeAuthor(card)).forEach { placed ->
            val save = canvas.save()
            canvas.translate(placed.x, placed.y)
            placed.layout.draw(canvas)
            canvas.restoreToCount(save)
        }
    }

    /** Прямоугольники текстовых блоков: нужны для перетаскивания пальцем в редакторе. */
    fun textBoxes(card: QuoteCard): List<TextBox> =
        listOfNotNull(placeQuote(card), placeAuthor(card)).map { placed ->
            TextBox(
                kind = placed.kind,
                left = placed.x,
                top = placed.y,
                right = placed.x + placed.layout.width,
                bottom = placed.y + placed.layout.height,
            )
        }

    /** Какой блок находится под точкой (логические координаты 1080×1080). */
    fun hitTest(card: QuoteCard, logicalX: Float, logicalY: Float): TextKind? {
        val hits = textBoxes(card).filter { it.contains(logicalX, logicalY) }
        if (hits.isEmpty()) return null
        if (hits.size == 1) return hits.first().kind
        val quote = hits.firstOrNull { it.kind == TextKind.Quote }
        val author = hits.firstOrNull { it.kind == TextKind.Author }
        if (quote == null) return TextKind.Author
        if (author == null) return TextKind.Quote
        val dQuote = squaredDistance(logicalX, logicalY, quote.centerX, quote.centerY)
        val dAuthor = squaredDistance(logicalX, logicalY, author.centerX, author.centerY)
        return if (dQuote <= dAuthor) TextKind.Quote else TextKind.Author
    }

    private fun squaredDistance(x1: Float, y1: Float, x2: Float, y2: Float): Float {
        val dx = x1 - x2
        val dy = y1 - y2
        return dx * dx + dy * dy
    }

    private fun placeQuote(card: QuoteCard): PlacedText? {
        val quoteNormalized = normalizeDisplayText(card.text)
        if (quoteNormalized.isEmpty()) return null
        val s = LOGICAL_SIZE
        val maxWidth = s * 0.82f
        val wrapped = if (quoteNormalized.startsWith("«") && quoteNormalized.endsWith("»")) {
            quoteNormalized
        } else {
            "«$quoteNormalized»"
        }
        val tooLong = wrapped.length > MAX_QUOTE_CHARS
        val display = if (tooLong) wrapped.take(MAX_QUOTE_CHARS - 1).trimEnd() + "…" else wrapped
        var fontPx = 84f * card.quoteSize.coerceIn(0.6f, 1.6f)
        val minPx = 30f
        val align = alignmentFor(card.quoteX)
        var layout = buildTightLayout(
            text = display,
            paint = textPaint(card.quoteFont, fontPx, card.quoteColor, bold = false),
            maxWidth = maxWidth.toInt(),
            align = align,
        )
        val maxHeight = s * 0.68f
        while (layout.height > maxHeight && fontPx > minPx) {
            fontPx *= 0.93f
            layout = buildTightLayout(
                text = display,
                paint = textPaint(card.quoteFont, fontPx, card.quoteColor, bold = false),
                maxWidth = maxWidth.toInt(),
                align = align,
            )
        }
        var truncated = tooLong
        if (layout.height > maxHeight) {
            val lines = layout.lineCount.coerceAtLeast(1)
            var maxLines = ((maxHeight / (layout.height.toFloat() / lines)).toInt()).coerceAtLeast(1)
            var fitted = buildTightLayout(
                text = display,
                paint = textPaint(card.quoteFont, fontPx, card.quoteColor, bold = false),
                maxWidth = maxWidth.toInt(),
                align = align,
                maxLines = maxLines,
                ellipsize = true,
            )
            while (fitted.height > maxHeight && maxLines > 1) {
                maxLines -= 1
                fitted = buildTightLayout(
                    text = display,
                    paint = textPaint(card.quoteFont, fontPx, card.quoteColor, bold = false),
                    maxWidth = maxWidth.toInt(),
                    align = align,
                    maxLines = maxLines,
                    ellipsize = true,
                )
            }
            layout = fitted
            truncated = true
        }
        return place(layout, TextKind.Quote, card.quoteX, card.quoteY, truncated)
    }

    /** Подпись карточки: автор и/или книга, например «— Лев Толстой, «Война и мир»». */
    internal fun signatureText(authorRaw: String, bookRaw: String): String {
        val author = normalizeDisplayText(authorRaw).removePrefix("—").trim()
        val book = normalizeDisplayText(bookRaw).removePrefix("—").trim().trim('«', '»').trim()
        return when {
            author.isNotEmpty() && book.isNotEmpty() -> "— $author, «$book»"
            author.isNotEmpty() -> "— $author"
            book.isNotEmpty() -> "— «$book»"
            else -> ""
        }
    }

    private fun placeAuthor(card: QuoteCard): PlacedText? {
        val s = LOGICAL_SIZE
        val maxWidth = s * 0.82f
        val display = signatureText(card.author, card.book)
        if (display.isEmpty()) return null
        var fontPx = 42f * card.authorSize.coerceIn(0.6f, 1.6f)
        val minPx = 22f
        val align = alignmentFor(card.authorX)
        var layout = buildTightLayout(
            text = display,
            paint = textPaint(card.authorFont, fontPx, card.authorColor, bold = false, italic = true),
            maxWidth = maxWidth.toInt(),
            align = align,
        )
        val maxHeight = s * 0.26f
        while (layout.height > maxHeight && fontPx > minPx) {
            fontPx *= 0.92f
            layout = buildTightLayout(
                text = display,
                paint = textPaint(card.authorFont, fontPx, card.authorColor, bold = false, italic = true),
                maxWidth = maxWidth.toInt(),
                align = align,
            )
        }
        var truncated = false
        if (layout.height > maxHeight) {
            val lines = layout.lineCount.coerceAtLeast(1)
            var maxLines = ((maxHeight / (layout.height.toFloat() / lines)).toInt()).coerceAtLeast(1)
            var fitted = buildTightLayout(
                text = display,
                paint = textPaint(card.authorFont, fontPx, card.authorColor, bold = false, italic = true),
                maxWidth = maxWidth.toInt(),
                align = align,
                maxLines = maxLines,
                ellipsize = true,
            )
            while (fitted.height > maxHeight && maxLines > 1) {
                maxLines -= 1
                fitted = buildTightLayout(
                    text = display,
                    paint = textPaint(card.authorFont, fontPx, card.authorColor, bold = false, italic = true),
                    maxWidth = maxWidth.toInt(),
                    align = align,
                    maxLines = maxLines,
                    ellipsize = true,
                )
            }
            layout = fitted
            truncated = true
        }
        return place(layout, TextKind.Author, card.authorX, card.authorY, truncated)
    }

    private fun place(
        layout: StaticLayout,
        kind: TextKind,
        centerXNorm: Float,
        centerYNorm: Float,
        truncated: Boolean = false,
    ): PlacedText {
        val s = LOGICAL_SIZE
        val margin = s * 0.045f
        val cx = centerXNorm.coerceIn(0f, 1f) * s
        val cy = centerYNorm.coerceIn(0f, 1f) * s
        val maxX = (s - margin - layout.width).coerceAtLeast(margin)
        val maxY = (s - margin - layout.height).coerceAtLeast(margin)
        val x = (cx - layout.width / 2f).coerceIn(margin, maxX)
        val y = (cy - layout.height / 2f).coerceIn(margin, maxY)
        return PlacedText(kind, layout, x, y, truncated)
    }

    /** Ближе к левому краю строки выравниваются влево, к правому — вправо, в центре — по центру. */
    private fun alignmentFor(xNorm: Float): Layout.Alignment = when {
        xNorm < 0.36f -> Layout.Alignment.ALIGN_NORMAL
        xNorm > 0.64f -> Layout.Alignment.ALIGN_OPPOSITE
        else -> Layout.Alignment.ALIGN_CENTER
    }

    private fun textPaint(
        font: QuoteCardFont,
        sizePx: Float,
        color: Int,
        bold: Boolean,
        italic: Boolean = false,
    ): TextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        textSize = sizePx
        typeface = typefaceFor(font, bold, italic)
        val luma = 0.299f * ((color shr 16) and 0xFF) +
            0.587f * ((color shr 8) and 0xFF) +
            0.114f * (color and 0xFF)
        val shadowColor = if (luma < 118f) 0x99FFFFFF.toInt() else 0xCC000000.toInt()
        setShadowLayer((sizePx * 0.14f).coerceAtLeast(8f), 0f, sizePx * 0.06f, shadowColor)
    }

    private fun typefaceFor(font: QuoteCardFont, bold: Boolean, italic: Boolean): Typeface {
        val family: String = when (font) {
            QuoteCardFont.Serif -> "serif"
            QuoteCardFont.Sans -> "sans-serif"
            QuoteCardFont.Handwritten -> "cursive"
            QuoteCardFont.Mono -> "monospace"
        }
        val style = when {
            bold && italic -> Typeface.BOLD_ITALIC
            bold -> Typeface.BOLD
            italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        return Typeface.create(family, style)
    }

    /** Раскладывает текст по ширине maxWidth, затем сжимает блок до самой длинной строки. */
    private fun buildTightLayout(
        text: String,
        paint: TextPaint,
        maxWidth: Int,
        align: Layout.Alignment,
        maxLines: Int = Int.MAX_VALUE,
        ellipsize: Boolean = false,
    ): StaticLayout {
        val wide = buildTextLayout(text, paint, maxWidth, align, maxLines, ellipsize)
        var tightWidth = 0f
        for (line in 0 until wide.lineCount) {
            tightWidth = maxOf(tightWidth, wide.getLineWidth(line))
        }
        val width = (tightWidth + paint.textSize * 0.12f).toInt()
            .coerceIn(paint.textSize.toInt().coerceAtMost(maxWidth), maxWidth)
        return buildTextLayout(text, paint, width, align, maxLines, ellipsize)
    }

    private fun buildTextLayout(
        text: String,
        paint: TextPaint,
        width: Int,
        align: Layout.Alignment,
        maxLines: Int = Int.MAX_VALUE,
        ellipsize: Boolean = false,
    ): StaticLayout {
        val builder = StaticLayout.Builder.obtain(text, 0, text.length, paint, width.coerceAtLeast(1))
            .setAlignment(align)
            .setIncludePad(false)
            .setLineSpacing(0f, 1.16f)
            .setBreakStrategy(Layout.BREAK_STRATEGY_HIGH_QUALITY)
            .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
            .setMaxLines(maxLines)
        if (ellipsize) builder.setEllipsize(TextUtils.TruncateAt.END)
        return builder.build()
    }

    // ---------- Примитивы рисования ----------

    private fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = Paint.Style.FILL
    }

    private fun stroke(color: Int, width: Float, cap: Paint.Cap = Paint.Cap.ROUND) =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeWidth = width
            strokeCap = cap
            strokeJoin = Paint.Join.ROUND
        }

    private fun Canvas.rect(l: Float, t: Float, r: Float, b: Float, color: Int) {
        drawRect(l, t, r, b, fill(color))
    }

    private fun Canvas.circle(cx: Float, cy: Float, radius: Float, color: Int) {
        drawCircle(cx, cy, radius, fill(color))
    }

    private fun Canvas.oval(l: Float, t: Float, r: Float, b: Float, color: Int) {
        drawOval(RectF(l, t, r, b), fill(color))
    }

    private fun Canvas.line(x1: Float, y1: Float, x2: Float, y2: Float, color: Int, width: Float) {
        drawLine(x1, y1, x2, y2, stroke(color, width))
    }

    private fun Canvas.gradientRect(
        l: Float,
        t: Float,
        r: Float,
        b: Float,
        colors: IntArray,
        positions: FloatArray? = null,
        horizontal: Boolean = false,
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = if (horizontal) {
                LinearGradient(l, t, r, t, colors, positions, Shader.TileMode.CLAMP)
            } else {
                LinearGradient(l, t, l, b, colors, positions, Shader.TileMode.CLAMP)
            }
        }
        drawRect(l, t, r, b, paint)
    }

    private fun Canvas.glow(cx: Float, cy: Float, radius: Float, color: Int) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx,
                cy,
                radius,
                intArrayOf(color, color and 0x00FFFFFF),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        drawCircle(cx, cy, radius, paint)
    }

    private fun Canvas.polygon(points: List<Pair<Float, Float>>, color: Int) {
        val path = Path().apply {
            moveTo(points.first().first, points.first().second)
            points.drop(1).forEach { lineTo(it.first, it.second) }
            close()
        }
        drawPath(path, fill(color))
    }

    private fun Canvas.star(cx: Float, cy: Float, radius: Float, color: Int, paint: Paint) {
        val path = Path()
        for (i in 0 until 8) {
            val angle = Math.PI * i / 4.0
            val r = if (i % 2 == 0) radius else radius * 0.3f
            val x = cx + (cos(angle) * r).toFloat()
            val y = cy + (sin(angle) * r).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        paint.color = color
        drawPath(path, paint)
    }

    // ---------- Фоны ----------

    private fun drawSunsetSea(canvas: Canvas) {
        canvas.gradientRect(
            0f, 0f, 1080f, 660f,
            intArrayOf(0xFF241744.toInt(), 0xFF6B3566.toInt(), 0xFFC96058.toInt(), 0xFFF6B96B.toInt()),
            floatArrayOf(0f, 0.38f, 0.75f, 1f),
        )
        canvas.glow(540f, 620f, 420f, 0x99FFD38A.toInt())
        canvas.circle(540f, 615f, 86f, 0xFFFFE7AC.toInt())
        canvas.gradientRect(
            0f, 650f, 1080f, 1080f,
            intArrayOf(0xFF6D4266.toInt(), 0xFF33294E.toInt(), 0xFF131C35.toInt()),
        )
        val rnd = Random(11)
        for (i in 0..14) {
            val y = 665f + i * 28f
            val half = 40f + i * 12f + rnd.nextFloat() * 30f
            canvas.oval(540f - half, y, 540f + half, y + 10f, 0x55FFD08A)
        }
        for (i in 0..12) {
            val y = 680f + i * 34f
            canvas.line(0f, y, 1080f, y + 8f, 0x22FFFFFF, 3f)
        }
        // Дальний берег слева.
        canvas.polygon(
            listOf(0f to 650f, 180f to 590f, 330f to 635f, 420f to 650f, 0f to 660f),
            0xCC2A1F3D.toInt(),
        )
        // Лодка.
        canvas.oval(710f, 640f, 800f, 655f, 0xAA1B1730.toInt())
        canvas.line(755f, 640f, 755f, 575f, 0xAA1B1730.toInt(), 5f)
    }

    private fun drawSunnyMeadow(canvas: Canvas) {
        canvas.gradientRect(
            0f, 0f, 1080f, 720f,
            intArrayOf(0xFF3D8FD4.toInt(), 0xFF9AD5F2.toInt(), 0xFFE7F7FF.toInt()),
        )
        canvas.glow(830f, 180f, 260f, 0xCCFFF2B0.toInt())
        canvas.circle(830f, 180f, 78f, 0xFFFFF7D6.toInt())
        val cloud = fill(0xCCFFFFFF.toInt())
        listOf(
            Triple(180f, 190f, 1.0f),
            Triple(430f, 130f, 0.8f),
            Triple(650f, 260f, 0.7f),
        ).forEach { (x, y, scale) ->
            canvas.drawOval(RectF(x - 120f * scale, y - 32f * scale, x + 120f * scale, y + 32f * scale), cloud)
            canvas.drawOval(RectF(x - 70f * scale, y - 60f * scale, x + 55f * scale, y + 20f * scale), cloud)
        }
        val path = Path()
        path.moveTo(0f, 740f)
        path.cubicTo(240f, 650f, 520f, 780f, 1080f, 680f)
        path.lineTo(1080f, 1080f)
        path.lineTo(0f, 1080f)
        path.close()
        canvas.drawPath(
            path,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 650f, 0f, 1080f,
                    intArrayOf(0xFF7FB35B.toInt(), 0xFF3F7A3C.toInt(), 0xFF204A28.toInt()),
                    null,
                    Shader.TileMode.CLAMP,
                )
            },
        )
        val rnd = Random(22)
        repeat(90) {
            val x = rnd.nextFloat() * 1080f
            val y = 760f + rnd.nextFloat() * 320f
            canvas.line(x, y, x + rnd.nextFloat() * 18f - 9f, y - 18f - rnd.nextFloat() * 22f, 0x55407030, 3f)
        }
        repeat(24) {
            val x = 60f + rnd.nextFloat() * 960f
            val y = 800f + rnd.nextFloat() * 250f
            val color = when (it % 4) {
                0 -> 0xFFFFE36B.toInt()
                1 -> 0xFFFFFFFF.toInt()
                2 -> 0xFFFFB7CF.toInt()
                else -> 0xFFD8B7FF.toInt()
            }
            canvas.circle(x, y, 5f, color)
        }
    }

    private fun drawMountains(canvas: Canvas) {
        canvas.gradientRect(
            0f, 0f, 1080f, 760f,
            intArrayOf(0xFF6D9BC9.toInt(), 0xFFB7D1E8.toInt(), 0xFFF8D9C2.toInt()),
            floatArrayOf(0f, 0.55f, 1f),
        )
        canvas.glow(790f, 220f, 220f, 0xAAFFE5BC.toInt())
        canvas.circle(790f, 220f, 62f, 0xFFFFF1D4.toInt())
        canvas.polygon(
            listOf(0f to 700f, 170f to 440f, 310f to 590f, 470f to 330f, 640f to 570f, 800f to 390f, 1080f to 690f, 1080f to 820f, 0f to 820f),
            0xCC7C87AD.toInt(),
        )
        canvas.polygon(
            listOf(0f to 800f, 220f to 560f, 400f to 730f, 600f to 500f, 820f to 720f, 1080f to 540f, 1080f to 900f, 0f to 900f),
            0xCC4F5F88.toInt(),
        )
        canvas.polygon(
            listOf(0f to 900f, 300f to 690f, 560f to 830f, 820f to 640f, 1080f to 800f, 1080f to 1080f, 0f to 1080f),
            0xD9303E5D.toInt(),
        )
        // Снежные шапки.
        canvas.polygon(listOf(470f to 330f, 520f to 390f, 490f to 405f, 460f to 380f, 430f to 400f), 0xDDF4F8FF.toInt())
        canvas.polygon(listOf(600f to 500f, 650f to 555f, 615f to 570f, 585f to 545f, 560f to 560f), 0xDDF4F8FF.toInt())
        canvas.polygon(listOf(800f to 390f, 845f to 445f, 810f to 460f, 780f to 435f, 760f to 450f), 0xDDF4F8FF.toInt())
        // Туман.
        canvas.gradientRect(
            0f, 740f, 1080f, 920f,
            intArrayOf(0x00FFFFFF, 0x55E8EEF5.toInt(), 0x00FFFFFF),
        )
    }

    private fun drawForest(canvas: Canvas) {
        canvas.gradientRect(
            0f, 0f, 1080f, 1080f,
            intArrayOf(0xFF13261C.toInt(), 0xFF2F5238.toInt(), 0xFF6E8F58.toInt(), 0xFF3A4A2C.toInt()),
            floatArrayOf(0f, 0.35f, 0.68f, 1f),
        )
        // Солнечные лучи.
        canvas.polygon(listOf(410f to -40f, 560f to -40f, 900f to 1080f, 500f to 1080f), 0x16FFE8A8.toInt())
        canvas.polygon(listOf(300f to -40f, 380f to -40f, 650f to 1080f, 320f to 1080f), 0x12FFE8A8.toInt())
        canvas.polygon(listOf(600f to -40f, 700f to -40f, 1080f to 960f, 900f to 1080f), 0x12FFE8A8.toInt())
        canvas.glow(520f, 120f, 420f, 0x44FFE7A0.toInt())
        val rnd = Random(33)
        // Стволы.
        val trunks = listOf(
            Triple(90f, 54f, 0xFF1A2A1F),
            Triple(260f, 40f, 0xFF223328),
            Triple(800f, 46f, 0xFF1A2A1F),
            Triple(970f, 58f, 0xFF16261B),
            Triple(480f, 26f, 0xFF2A3C2C),
            Triple(650f, 30f, 0xFF253828),
        )
        trunks.forEach { (x, width, color) ->
            canvas.rect(x, 120f, x + width, 1080f, color.toInt())
            canvas.line(x + width * 0.35f, 140f, x + width * 0.35f, 1040f, 0x22FFFFFF, 3f)
        }
        // Крона.
        repeat(34) {
            val x = 40f + rnd.nextFloat() * 1000f
            val y = 90f + rnd.nextFloat() * 420f
            val r = 70f + rnd.nextFloat() * 110f
            val green = if (it % 3 == 0) 0x66315B34 else if (it % 3 == 1) 0x551D4227 else 0x44789B4E
            canvas.circle(x, y, r, green)
        }
        // Тропинка.
        val path = Path().apply {
            moveTo(430f, 1080f)
            cubicTo(520f, 880f, 550f, 760f, 520f, 640f)
            lineTo(560f, 640f)
            cubicTo(610f, 780f, 620f, 900f, 700f, 1080f)
            close()
        }
        canvas.drawPath(path, fill(0x44D8C28C))
        // Трава у подножия.
        repeat(80) {
            val x = rnd.nextFloat() * 1080f
            val y = 920f + rnd.nextFloat() * 160f
            canvas.line(x, y, x + rnd.nextFloat() * 16f - 8f, y - 28f, 0x553C5B2C, 3f)
        }
    }

    private fun drawStarryNight(canvas: Canvas) {
        canvas.gradientRect(
            0f, 0f, 1080f, 1080f,
            intArrayOf(0xFF050A1F.toInt(), 0xFF14224D.toInt(), 0xFF3A356C.toInt(), 0xFF5C437C.toInt()),
            floatArrayOf(0f, 0.42f, 0.78f, 1f),
        )
        // Млечный путь.
        val band = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 250f, 1080f, 780f,
                intArrayOf(0x00000000, 0x335D7BE0, 0x44C9B6FF, 0x336B8BE8, 0x00000000),
                floatArrayOf(0f, 0.3f, 0.5f, 0.7f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, 1080f, 1080f, band)
        val rnd = Random(44)
        val star = Paint(Paint.ANTI_ALIAS_FLAG)
        repeat(170) {
            val x = rnd.nextFloat() * 1080f
            val y = rnd.nextFloat() * 760f
            val r = 1.5f + rnd.nextFloat() * 4.5f
            val alpha = 0x88 + rnd.nextInt(0x77)
            canvas.circle(x, y, r, (alpha shl 24) or 0xFFFFFF)
        }
        repeat(14) {
            val x = rnd.nextFloat() * 1080f
            val y = 40f + rnd.nextFloat() * 540f
            canvas.star(x, y, 12f + rnd.nextFloat() * 12f, 0xEEFFFFFF.toInt(), star)
        }
        // Месяц.
        canvas.circle(820f, 190f, 70f, 0xFFF4EBC6.toInt())
        canvas.circle(850f, 172f, 64f, 0xFF0E1638.toInt())
        // Холмы.
        val hill = Path().apply {
            moveTo(0f, 830f)
            cubicTo(220f, 760f, 380f, 880f, 600f, 810f)
            cubicTo(780f, 755f, 920f, 820f, 1080f, 790f)
            lineTo(1080f, 1080f)
            lineTo(0f, 1080f)
            close()
        }
        canvas.drawPath(hill, fill(0xFF0B1226.toInt()))
        // Одинокая сосна.
        canvas.polygon(listOf(170f to 760f, 110f to 880f, 230f to 880f), 0xFF080E1F.toInt())
        canvas.polygon(listOf(170f to 700f, 120f to 810f, 220f to 810f), 0xFF080E1F.toInt())
        canvas.rect(164f, 870f, 176f, 930f, 0xFF080E1F.toInt())
    }

    private fun drawBookshelf(canvas: Canvas) {
        canvas.gradientRect(
            0f, 0f, 1080f, 1080f,
            intArrayOf(0xFF3B2417.toInt(), 0xFF2A1A11.toInt(), 0xFF1C110B.toInt()),
        )
        canvas.glow(540f, 40f, 560f, 0x44FFD18A.toInt())
        val rnd = Random(55)
        val palette = intArrayOf(
            0xFF8C3B32.toInt(), 0xFF3F5A6B.toInt(), 0xFF5B6B4A.toInt(), 0xFF7A5A3A.toInt(),
            0xFF6B4A5A.toInt(), 0xFFB08D57.toInt(), 0xFF4A4E69.toInt(), 0xFF8E5A3C.toInt(),
            0xFF31534F.toInt(), 0xFF9B5E56.toInt(),
        )
        val shelfTops = listOf(40f, 315f, 590f, 865f)
        shelfTops.forEachIndexed { row, top ->
            val bottom = top + 250f
            var x = 28f + rnd.nextFloat() * 18f
            while (x < 1030f) {
                val width = 34f + rnd.nextFloat() * 46f
                if (x + width > 1052f) break
                val height = 165f + rnd.nextFloat() * 70f
                val y = bottom - height
                val color = palette[rnd.nextInt(palette.size)]
                canvas.rect(x, y, x + width, bottom, color)
                canvas.rect(x, y, x + 7f, bottom, 0x33000000)
                canvas.line(x + width * 0.5f, y + height * 0.22f, x + width * 0.5f, y + height * 0.3f, 0x88D9B36C.toInt(), 4f)
                canvas.line(x + width * 0.5f, y + height * 0.78f, x + width * 0.5f, y + height * 0.86f, 0x88D9B36C.toInt(), 4f)
                if (row % 2 == 0 && rnd.nextInt(3) == 0) {
                    canvas.rect(x + width - 12f, y + 16f, x + width - 5f, bottom - 26f, 0x66FFFFFF)
                }
                x += width + 4f + rnd.nextFloat() * 8f
            }
            canvas.rect(0f, bottom, 1080f, bottom + 26f, 0xFF4A2E1D.toInt())
            canvas.rect(0f, bottom, 1080f, bottom + 7f, 0xFF6B442B.toInt())
            canvas.rect(0f, bottom + 7f, 1080f, bottom + 26f, 0x55000000)
        }
    }

    private fun drawOpenBook(canvas: Canvas) {
        canvas.gradientRect(
            0f, 0f, 1080f, 1080f,
            intArrayOf(0xFF3A2A20.toInt(), 0xFF241913.toInt(), 0xFF140E0B.toInt()),
        )
        canvas.glow(540f, 520f, 620f, 0x55FFD699.toInt())
        // Стол: прожилки дерева.
        val rnd = Random(66)
        repeat(18) {
            val y = 80f + rnd.nextFloat() * 1000f
            canvas.line(0f, y, 1080f, y + rnd.nextFloat() * 18f - 9f, 0x14FFFFFF, 2f)
        }
        val leftPath = Path().apply {
            moveTo(540f, 360f)
            cubicTo(430f, 310f, 280f, 300f, 150f, 350f)
            lineTo(170f, 790f)
            cubicTo(300f, 745f, 440f, 770f, 540f, 820f)
            close()
        }
        val rightPath = Path().apply {
            moveTo(540f, 360f)
            cubicTo(650f, 310f, 800f, 300f, 930f, 350f)
            lineTo(910f, 790f)
            cubicTo(780f, 745f, 640f, 770f, 540f, 820f)
            close()
        }
        // Тень книги.
        canvas.oval(110f, 760f, 970f, 880f, 0x66000000)
        val pagePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                150f, 320f, 930f, 820f,
                intArrayOf(0xFFFFF8E8.toInt(), 0xFFE9DCC3.toInt(), 0xFFFFF6E2.toInt()),
                null,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawPath(leftPath, pagePaint)
        canvas.drawPath(rightPath, pagePaint)
        // Строки на страницах.
        for (line in 0 until 9) {
            val dy = 405f + line * 38f
            val leftEnd = 205f + line * 4f
            canvas.line(225f, dy, leftEnd + 250f, dy - 6f, 0x334A3A2A, 6f)
            canvas.line(585f, dy - 6f, 855f - line * 4f, dy, 0x334A3A2A, 6f)
        }
        // Сгиб и закладка.
        canvas.line(540f, 360f, 540f, 820f, 0x551C120B, 12f)
        canvas.rect(520f, 690f, 548f, 900f, 0xFFB5453D.toInt())
    }

    private fun drawCoffeeBook(canvas: Canvas) {
        canvas.gradientRect(
            0f, 0f, 1080f, 1080f,
            intArrayOf(0xFF5A3A28.toInt(), 0xFF3A2519.toInt(), 0xFF24160F.toInt()),
        )
        canvas.glow(720f, 310f, 500f, 0x44FFE1B0.toInt())
        val rnd = Random(77)
        repeat(22) {
            val y = rnd.nextFloat() * 1080f
            canvas.line(0f, y, 1080f, y + rnd.nextFloat() * 20f - 10f, 0x18FFFFFF, 2.5f)
        }
        // Книга в левом нижнем углу.
        val page = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 620f, 520f, 1080f, intArrayOf(0xFFF6EAD2.toInt(), 0xFFD9C6A5.toInt()), null, Shader.TileMode.CLAMP)
        }
        canvas.save()
        canvas.rotate(-12f, 240f, 860f)
        canvas.drawRoundRect(RectF(20f, 690f, 500f, 1080f), 18f, 18f, page)
        canvas.line(250f, 700f, 250f, 1080f, 0x661E140C, 8f)
        for (i in 0 until 8) {
            val y = 760f + i * 34f
            canvas.line(60f, y, 220f, y, 0x334A3A2A, 5f)
            canvas.line(280f, y, 460f, y, 0x334A3A2A, 5f)
        }
        canvas.restore()
        // Кружка кофе сверху.
        canvas.circle(730f, 360f, 250f, 0x66000000)
        canvas.circle(715f, 340f, 238f, 0xFFE9DFCE.toInt())
        canvas.circle(715f, 340f, 210f, 0xFFFFFFFF.toInt())
        canvas.circle(715f, 340f, 172f, 0xFFB8B0A4.toInt())
        canvas.circle(715f, 340f, 156f, 0xFF5A3320.toInt())
        canvas.oval(610f, 280f, 790f, 400f, 0xFF7A4A2D.toInt())
        canvas.oval(650f, 302f, 760f, 368f, 0xFFC99A6A.toInt())
        // Ручка.
        val handle = stroke(0xFFFFFFFF.toInt(), 42f)
        canvas.drawArc(RectF(860f, 260f, 1080f, 460f), -70f, 140f, false, handle)
        // Пар.
        repeat(3) { index ->
            val offset = index * 46f - 46f
            val path = Path().apply {
                moveTo(690f + offset, 160f)
                cubicTo(650f + offset, 100f, 730f + offset, 60f, 690f + offset, 0f)
            }
            canvas.drawPath(path, stroke(0x55FFFFFF, 12f))
        }
        // Ложка.
        canvas.save()
        canvas.rotate(24f, 250f, 360f)
        canvas.oval(200f, 300f, 300f, 440f, 0xFFD9D4CA.toInt())
        canvas.rect(244f, 430f, 258f, 640f, 0xFFD9D4CA.toInt())
        canvas.restore()
    }

    private fun drawAutumnPark(canvas: Canvas) {
        canvas.gradientRect(
            0f, 0f, 1080f, 760f,
            intArrayOf(0xFFEBA25E.toInt(), 0xFFF6CF8E.toInt(), 0xFFC26B4A.toInt()),
            floatArrayOf(0f, 0.55f, 1f),
        )
        canvas.glow(220f, 230f, 330f, 0x99FFE0A0.toInt())
        canvas.circle(220f, 230f, 78f, 0xFFFFF1C8.toInt())
        // Земля и дорожка.
        canvas.gradientRect(
            0f, 690f, 1080f, 1080f,
            intArrayOf(0xFF7B4A2A.toInt(), 0xFF3F2A1B.toInt()),
        )
        canvas.polygon(
            listOf(470f to 690f, 610f to 690f, 820f to 1080f, 260f to 1080f),
            0x44E3B77A.toInt(),
        )
        // Деревья.
        val rnd = Random(88)
        val trunks = listOf(170f to 560f, 840f to 590f, 430f to 580f, 650f to 570f)
        trunks.forEachIndexed { index, (x, top) ->
            val width = if (index < 2) 46f else 30f
            canvas.rect(x - width / 2f, top, x + width / 2f, 1080f, 0xFF2E1C12.toInt())
            if (index == 0) {
                canvas.line(x, top + 140f, x - 120f, top + 20f, 0xFF2E1C12.toInt(), 22f)
                canvas.line(x, top + 170f, x + 130f, top + 40f, 0xFF2E1C12.toInt(), 18f)
            }
            if (index == 1) {
                canvas.line(x, top + 120f, x - 110f, top + 10f, 0xFF2E1C12.toInt(), 20f)
                canvas.line(x, top + 150f, x + 90f, top + 50f, 0xFF2E1C12.toInt(), 16f)
            }
        }
        repeat(120) {
            val x = if (it < 70) 60f + rnd.nextFloat() * 380f else 660f + rnd.nextFloat() * 370f
            val y = 100f + rnd.nextFloat() * 470f
            val r = 28f + rnd.nextFloat() * 58f
            val color = when (it % 5) {
                0 -> 0xCCD9542F.toInt()
                1 -> 0xCCEA7A34.toInt()
                2 -> 0xCCF2A83B.toInt()
                3 -> 0xCCB53D29.toInt()
                else -> 0xCCF6C15A.toInt()
            }
            canvas.circle(x, y, r, color)
        }
        // Листопад.
        repeat(36) {
            val x = rnd.nextFloat() * 1080f
            val y = 300f + rnd.nextFloat() * 700f
            canvas.oval(x, y, x + 22f, y + 10f, 0xCCE68A3A.toInt())
        }
    }

    private fun drawWinterMorning(canvas: Canvas) {
        canvas.gradientRect(
            0f, 0f, 1080f, 760f,
            intArrayOf(0xFF8FB6D9.toInt(), 0xFFC7E0F2.toInt(), 0xFFF2F8FC.toInt()),
        )
        canvas.glow(760f, 250f, 300f, 0x99FFF7DC.toInt())
        canvas.circle(760f, 250f, 70f, 0xFFFFFBF0.toInt())
        // Снежные холмы.
        val back = Path().apply {
            moveTo(0f, 720f)
            cubicTo(260f, 640f, 470f, 760f, 700f, 700f)
            cubicTo(840f, 665f, 950f, 700f, 1080f, 670f)
            lineTo(1080f, 1080f)
            lineTo(0f, 1080f)
            close()
        }
        canvas.drawPath(back, fill(0xFFE8F1F8.toInt()))
        val front = Path().apply {
            moveTo(0f, 820f)
            cubicTo(250f, 760f, 520f, 890f, 780f, 810f)
            cubicTo(920f, 770f, 1010f, 800f, 1080f, 790f)
            lineTo(1080f, 1080f)
            lineTo(0f, 1080f)
            close()
        }
        canvas.drawPath(front, fill(0xFFFBFDFF.toInt()))
        // Ёлки.
        fun pine(x: Float, baseY: Float, height: Float, color: Int) {
            val half = height * 0.26f
            canvas.rect(x - height * 0.03f, baseY - height * 0.16f, x + height * 0.03f, baseY, 0xFF4A3628.toInt())
            canvas.polygon(listOf(x to baseY - height, x - half * 0.6f to baseY - height * 0.55f, x + half * 0.6f to baseY - height * 0.55f), color)
            canvas.polygon(listOf(x to baseY - height * 0.75f, x - half * 0.85f to baseY - height * 0.28f, x + half * 0.85f to baseY - height * 0.28f), color)
            canvas.polygon(listOf(x to baseY - height * 0.5f, x - half to baseY - height * 0.08f, x + half to baseY - height * 0.08f), color)
            canvas.polygon(listOf(x to baseY - height, x - half * 0.22f to baseY - height * 0.82f, x + half * 0.2f to baseY - height * 0.82f), 0xFFF4FAFF.toInt())
        }
        pine(180f, 890f, 360f, 0xFF2F5142.toInt())
        pine(850f, 900f, 310f, 0xFF2A4739.toInt())
        pine(990f, 880f, 240f, 0xFF35594A.toInt())
        val rnd = Random(99)
        repeat(80) {
            val x = rnd.nextFloat() * 1080f
            val y = rnd.nextFloat() * 760f
            canvas.circle(x, y, 2f + rnd.nextFloat() * 5f, 0xCCFFFFFF.toInt())
        }
    }

    private fun drawSeaBreeze(canvas: Canvas) {
        canvas.gradientRect(
            0f, 0f, 1080f, 540f,
            intArrayOf(0xFF2F8FD0.toInt(), 0xFF7BCBF0.toInt(), 0xFFD4F2FF.toInt()),
        )
        canvas.glow(810f, 170f, 220f, 0xAAFFF8D0.toInt())
        canvas.circle(810f, 170f, 62f, 0xFFFFFBE6.toInt())
        canvas.gradientRect(
            0f, 530f, 1080f, 1080f,
            intArrayOf(0xFF2AA3C7.toInt(), 0xFF147A9E.toInt(), 0xFF0A4D70.toInt()),
            floatArrayOf(0f, 0.5f, 1f),
        )
        canvas.line(0f, 532f, 1080f, 532f, 0x66FFFFFF, 4f)
        val rnd = Random(111)
        repeat(44) {
            val y = 570f + it * 11f + rnd.nextFloat() * 24f
            val x = rnd.nextFloat() * 1080f
            val len = 40f + rnd.nextFloat() * 150f
            canvas.line(x, y, x + len, y + rnd.nextFloat() * 10f - 5f, 0x44FFFFFF, 4f)
        }
        // Блики солнца на воде.
        for (i in 0..8) {
            val y = 575f + i * 44f
            val half = 30f + i * 14f
            canvas.oval(810f - half, y, 810f + half, y + 10f, 0x55FFF6CE)
        }
        // Пена у берега.
        val foam = Path().apply {
            moveTo(0f, 990f)
            cubicTo(240f, 930f, 450f, 1040f, 720f, 970f)
            cubicTo(850f, 940f, 970f, 990f, 1080f, 960f)
            lineTo(1080f, 1080f)
            lineTo(0f, 1080f)
            close()
        }
        canvas.drawPath(foam, fill(0x55FFFFFF))
        // Парусник.
        canvas.polygon(listOf(300f to 510f, 300f to 430f, 360f to 510f), 0xFFF6F1E4.toInt())
        canvas.polygon(listOf(260f to 530f, 400f to 530f, 380f to 550f, 280f to 550f), 0xFF2A2E3D.toInt())
    }

    private fun drawLavenderField(canvas: Canvas) {
        canvas.gradientRect(
            0f, 0f, 1080f, 560f,
            intArrayOf(0xFF2E235C.toInt(), 0xFF8D4C86.toInt(), 0xFFE38677.toInt(), 0xFFF6C17B.toInt()),
            floatArrayOf(0f, 0.4f, 0.78f, 1f),
        )
        canvas.glow(540f, 540f, 280f, 0xBBFFD998.toInt())
        canvas.circle(540f, 545f, 70f, 0xFFFFEBC0.toInt())
        canvas.polygon(
            listOf(0f to 560f, 250f to 520f, 460f to 550f, 700f to 510f, 1080f to 560f, 1080f to 600f, 0f to 600f),
            0xAA3B2E58.toInt(),
        )
        canvas.gradientRect(
            0f, 570f, 1080f, 1080f,
            intArrayOf(0xFF4C3C76.toInt(), 0xFF2A2348.toInt()),
        )
        // Ряды лаванды с перспективой.
        val rnd = Random(123)
        for (row in -8..8) {
            val baseX = 540f + row * 110f
            val farColor = 0x995E4A94.toInt()
            val nearColor = 0xCC7C63C4.toInt()
            val path = Path().apply {
                moveTo(540f + row * 8f, 575f)
                lineTo(baseX - 40f, 1080f)
                lineTo(baseX + 40f, 1080f)
                close()
            }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(baseX, 575f, baseX, 1080f, farColor, nearColor, Shader.TileMode.CLAMP)
            }
            canvas.drawPath(path, paint)
            // Цветочные головки ближе к зрителю.
            for (i in 0 until 26) {
                val t = i / 25f
                val y = 600f + t * 480f
                val spread = 10f + t * 46f
                val x = baseX + (rnd.nextFloat() - 0.5f) * spread * 2f
                val r = 3f + t * 9f
                canvas.circle(x, y, r, if (i % 3 == 0) 0xDDBE9BEA.toInt() else 0xDD9276D6.toInt())
            }
        }
    }

    private fun drawDunes(canvas: Canvas) {
        canvas.gradientRect(
            0f, 0f, 1080f, 700f,
            intArrayOf(0xFFF0A56F.toInt(), 0xFFF8CE9A.toInt(), 0xFFFCE7C2.toInt()),
            floatArrayOf(0f, 0.55f, 1f),
        )
        canvas.glow(740f, 280f, 260f, 0xBBFFF0C0.toInt())
        canvas.circle(740f, 280f, 86f, 0xFFFFF4D8.toInt())
        fun dune(points: List<Pair<Float, Float>>, color: Int) {
            val path = Path().apply {
                moveTo(points.first().first, points.first().second)
                for (i in 1 until points.size) {
                    val prev = points[i - 1]
                    val curr = points[i]
                    val midX = (prev.first + curr.first) / 2f
                    val midY = (prev.second + curr.second) / 2f
                    quadTo(prev.first, prev.second, midX, midY)
                }
                lineTo(1080f, 1080f)
                lineTo(0f, 1080f)
                close()
            }
            canvas.drawPath(path, fill(color))
        }
        dune(listOf(0f to 690f, 220f to 610f, 470f to 680f, 720f to 590f, 1080f to 660f), 0xFFD9955C.toInt())
        dune(listOf(0f to 800f, 260f to 710f, 560f to 810f, 820f to 720f, 1080f to 790f), 0xFFC57F4A.toInt())
        dune(listOf(0f to 930f, 300f to 840f, 620f to 940f, 900f to 850f, 1080f to 910f), 0xFFA9663A.toInt())
        val rnd = Random(141)
        repeat(28) {
            val x = rnd.nextFloat() * 1080f
            val y = 680f + rnd.nextFloat() * 360f
            canvas.line(x, y, x + 60f + rnd.nextFloat() * 90f, y - 10f, 0x22FFFFFF, 4f)
        }
    }

    private fun drawSakura(canvas: Canvas) {
        canvas.gradientRect(
            0f, 0f, 1080f, 1080f,
            intArrayOf(0xFF9CD0F0.toInt(), 0xFFDCEBF7.toInt(), 0xFFF8DDE7.toInt()),
            floatArrayOf(0f, 0.55f, 1f),
        )
        canvas.glow(240f, 220f, 280f, 0x88FFFFFF.toInt())
        // Ветви.
        val branch = stroke(0xFF3A2420.toInt(), 22f)
        val p1 = Path().apply {
            moveTo(1080f, 120f)
            cubicTo(820f, 180f, 650f, 250f, 420f, 300f)
        }
        val p2 = Path().apply {
            moveTo(800f, 200f)
            cubicTo(700f, 320f, 620f, 400f, 540f, 500f)
        }
        val p3 = Path().apply {
            moveTo(520f, 280f)
            cubicTo(460f, 220f, 380f, 180f, 290f, 160f)
        }
        canvas.drawPath(p1, branch)
        canvas.drawPath(p2, stroke(0xFF3A2420.toInt(), 14f))
        canvas.drawPath(p3, stroke(0xFF3A2420.toInt(), 12f))
        val rnd = Random(151)
        repeat(110) {
            val baseX = when (it % 3) {
                0 -> 420f + rnd.nextFloat() * 650f
                1 -> 540f + rnd.nextFloat() * 260f
                else -> 290f + rnd.nextFloat() * 260f
            }
            val baseY = when (it % 3) {
                0 -> 120f + rnd.nextFloat() * 220f
                1 -> 260f + rnd.nextFloat() * 250f
                else -> 140f + rnd.nextFloat() * 160f
            }
            val r = 18f + rnd.nextFloat() * 42f
            val colors = intArrayOf(0xDDEC8FB5.toInt(), 0xCCF6B4CE.toInt(), 0xEEFCE3ED.toInt(), 0xCCC95D8B.toInt())
            canvas.circle(baseX, baseY, r, colors[it % colors.size])
        }
        repeat(40) {
            val x = rnd.nextFloat() * 1080f
            val y = 300f + rnd.nextFloat() * 760f
            canvas.save()
            canvas.rotate(rnd.nextFloat() * 180f, x, y)
            canvas.oval(x - 14f, y - 6f, x + 14f, y + 6f, 0xCCF7C4D7.toInt())
            canvas.restore()
        }
    }

    private fun drawRainGlass(canvas: Canvas) {
        canvas.gradientRect(
            0f, 0f, 1080f, 1080f,
            intArrayOf(0xFF101E2F.toInt(), 0xFF223A52.toInt(), 0xFF3B5368.toInt()),
        )
        // Размытые огни за стеклом.
        val rnd = Random(161)
        val bokehColors = intArrayOf(0x66FFC46B, 0x66FF7E7E, 0x666BC8FF, 0x66B68AFF, 0x66FFE29A)
        repeat(34) {
            val x = rnd.nextFloat() * 1080f
            val y = rnd.nextFloat() * 1080f
            val r = 70f + rnd.nextFloat() * 160f
            canvas.glow(x, y, r, bokehColors[rnd.nextInt(bokehColors.size)])
        }
        // Капли и потёки.
        repeat(55) {
            val x = rnd.nextFloat() * 1080f
            val y = rnd.nextFloat() * 1080f
            val len = 50f + rnd.nextFloat() * 180f
            val path = Path().apply {
                moveTo(x, y)
                cubicTo(x - 12f, y + len * 0.4f, x + 12f, y + len * 0.7f, x, y + len)
            }
            canvas.drawPath(path, stroke(0x33D9F1FF, 5f))
        }
        repeat(46) {
            val x = rnd.nextFloat() * 1080f
            val y = rnd.nextFloat() * 1080f
            val r = 10f + rnd.nextFloat() * 22f
            canvas.circle(x, y, r, 0x44BFE3FF)
            canvas.circle(x - r * 0.3f, y - r * 0.3f, r * 0.25f, 0xAAFFFFFF.toInt())
        }
    }

    private fun drawPaperInk(canvas: Canvas) {
        canvas.gradientRect(
            0f, 0f, 1080f, 1080f,
            intArrayOf(0xFFC9B391.toInt(), 0xFFA88E6B.toInt(), 0xFF7E674A.toInt()),
            floatArrayOf(0f, 0.6f, 1f),
        )
        val rnd = Random(171)
        repeat(160) {
            val x = rnd.nextFloat() * 1080f
            val y = rnd.nextFloat() * 1080f
            val len = 20f + rnd.nextFloat() * 80f
            canvas.line(x, y, x + len, y + rnd.nextFloat() * 8f - 4f, 0x22FFFFFF, 1.5f)
        }
        // Тушь: размытые пятна и мазок.
        canvas.circle(250f, 300f, 190f, 0x33131A24)
        canvas.circle(790f, 700f, 240f, 0x2E131A24)
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 46f
            strokeCap = Paint.Cap.ROUND
            color = 0x66151C27
        }
        val brush = Path().apply {
            moveTo(180f, 820f)
            cubicTo(420f, 700f, 620f, 620f, 900f, 470f)
        }
        canvas.drawPath(brush, strokePaint)
        canvas.circle(790f, 220f, 96f, 0x551A222E)
        canvas.circle(822f, 200f, 84f, 0x774F3D29.toInt())
        // Красная печать.
        canvas.drawRoundRect(RectF(820f, 820f, 920f, 920f), 12f, 12f, stroke(0x88B33A34.toInt(), 10f))
    }

    private fun drawCozyPlaid(canvas: Canvas) {
        canvas.gradientRect(
            0f, 0f, 1080f, 1080f,
            intArrayOf(0xFF5A3B2B.toInt(), 0xFF3C261B.toInt()),
        )
        val cell = 180f
        // Клетка пледа.
        for (i in 0..6) {
            val x = i * cell
            canvas.rect(x, 0f, x + cell * 0.42f, 1080f, 0x44E8C79A)
            canvas.rect(x + cell * 0.58f, 0f, x + cell * 0.72f, 1080f, 0x337A3B2A)
        }
        for (i in 0..6) {
            val y = i * cell
            canvas.rect(0f, y, 1080f, y + cell * 0.42f, 0x44E8C79A)
            canvas.rect(0f, y + cell * 0.58f, 1080f, y + cell * 0.72f, 0x337A3B2A)
        }
        // Шерстяная фактура.
        val rnd = Random(181)
        repeat(240) {
            val x = rnd.nextFloat() * 1080f
            val y = rnd.nextFloat() * 1080f
            val len = 10f + rnd.nextFloat() * 24f
            canvas.line(x, y, x + len, y + rnd.nextFloat() * 8f - 4f, 0x1AFFFFFF, 2f)
        }
        // Кружка какао.
        canvas.circle(810f, 790f, 170f, 0x44000000)
        canvas.circle(800f, 780f, 150f, 0xFFEADBC4.toInt())
        canvas.circle(800f, 780f, 120f, 0xFF4B2A1A.toInt())
        canvas.drawArc(RectF(930f, 700f, 1080f, 860f), -80f, 160f, false, stroke(0xFFEADBC4.toInt(), 28f))
        repeat(3) { index ->
            val offset = index * 36f - 36f
            val path = Path().apply {
                moveTo(770f + offset, 620f)
                cubicTo(740f + offset, 560f, 800f + offset, 520f, 770f + offset, 460f)
            }
            canvas.drawPath(path, stroke(0x55FFFFFF, 9f))
        }
    }

    private fun drawGoldenField(canvas: Canvas) {
        canvas.gradientRect(
            0f, 0f, 1080f, 650f,
            intArrayOf(0xFFE8814A.toInt(), 0xFFF3B45F.toInt(), 0xFFFCE2A6.toInt()),
            floatArrayOf(0f, 0.55f, 1f),
        )
        canvas.glow(540f, 520f, 360f, 0xCCFFE7A6.toInt())
        canvas.circle(540f, 530f, 96f, 0xFFFFF4CC.toInt())
        canvas.gradientRect(
            0f, 610f, 1080f, 1080f,
            intArrayOf(0xFFD6923D.toInt(), 0xFF9C5E25.toInt(), 0xFF5E3718.toInt()),
        )
        // Дальние деревья.
        canvas.oval(80f, 590f, 260f, 660f, 0xAA5A3A1C.toInt())
        canvas.oval(820f, 590f, 1040f, 665f, 0xAA5A3A1C.toInt())
        val rnd = Random(191)
        repeat(150) {
            val x = rnd.nextFloat() * 1080f
            val baseY = 680f + rnd.nextFloat() * 400f
            val height = 60f + (baseY - 650f) * 0.36f
            val sway = rnd.nextFloat() * 28f - 14f
            canvas.line(x, baseY, x + sway, baseY - height, 0x88F3C56B.toInt(), 4f)
            canvas.oval(x + sway - 7f, baseY - height - 12f, x + sway + 7f, baseY - height + 22f, 0xFFE7B14F.toInt())
        }
    }

    private fun drawMistyHills(canvas: Canvas) {
        canvas.gradientRect(
            0f, 0f, 1080f, 1080f,
            intArrayOf(0xFFE7EFEA.toInt(), 0xFFC5D8D0.toInt(), 0xFF8FA9A2.toInt()),
        )
        canvas.glow(260f, 190f, 260f, 0xAAFFFFFF.toInt())
        fun hill(points: List<Pair<Float, Float>>, color: Int) {
            val path = Path().apply {
                moveTo(0f, points.first().second)
                for (i in 1 until points.size) {
                    val prev = points[i - 1]
                    val curr = points[i]
                    val midX = (prev.first + curr.first) / 2f
                    val midY = (prev.second + curr.second) / 2f
                    quadTo(prev.first, prev.second, midX, midY)
                }
                lineTo(1080f, 1080f)
                lineTo(0f, 1080f)
                close()
            }
            canvas.drawPath(path, fill(color))
        }
        hill(listOf(0f to 620f, 260f to 520f, 520f to 590f, 800f to 480f, 1080f to 560f), 0x995E7F78.toInt())
        canvas.gradientRect(0f, 560f, 1080f, 680f, intArrayOf(0x00FFFFFF, 0x77FFFFFF.toInt(), 0x00FFFFFF))
        hill(listOf(0f to 720f, 300f to 640f, 580f to 730f, 860f to 620f, 1080f to 690f), 0xBB3F635C.toInt())
        canvas.gradientRect(0f, 680f, 1080f, 800f, intArrayOf(0x00FFFFFF, 0x66FFFFFF, 0x00FFFFFF))
        hill(listOf(0f to 840f, 280f to 760f, 600f to 850f, 900f to 760f, 1080f to 820f), 0xDD24463F.toInt())
        // Птицы.
        repeat(5) { index ->
            val x = 640f + index * 52f
            val y = 200f + (index % 2) * 34f
            val p = Path().apply {
                moveTo(x - 22f, y)
                quadTo(x - 8f, y - 14f, x, y)
                quadTo(x + 8f, y - 14f, x + 22f, y)
            }
            canvas.drawPath(p, stroke(0xAA314A46.toInt(), 5f))
        }
    }

    private fun drawNightCity(canvas: Canvas) {
        canvas.gradientRect(
            0f, 0f, 1080f, 1080f,
            intArrayOf(0xFF090E24.toInt(), 0xFF1F254E.toInt(), 0xFF55356A.toInt()),
            floatArrayOf(0f, 0.58f, 1f),
        )
        val rnd = Random(201)
        repeat(90) {
            val x = rnd.nextFloat() * 1080f
            val y = rnd.nextFloat() * 540f
            canvas.circle(x, y, 1.5f + rnd.nextFloat() * 3.5f, 0xCCFFFFFF.toInt())
        }
        canvas.circle(820f, 180f, 64f, 0xFFF5EDC8.toInt())
        canvas.circle(846f, 164f, 58f, 0xFF131A3A.toInt())
        // Дома дальнего плана.
        var x = 0f
        while (x < 1080f) {
            val width = 60f + rnd.nextFloat() * 80f
            val height = 160f + rnd.nextFloat() * 220f
            canvas.rect(x, 1080f - height, x + width, 1080f, 0xFF1A2044.toInt())
            x += width + 4f
        }
        // Дома ближе с окнами.
        x = -20f
        while (x < 1080f) {
            val width = 80f + rnd.nextFloat() * 100f
            val height = 200f + rnd.nextFloat() * 260f
            val top = 1080f - height
            canvas.rect(x, top, x + width, 1080f, 0xFF0B1028.toInt())
            var wy = top + 26f
            while (wy < 940f) {
                var wx = x + 16f
                while (wx < x + width - 20f) {
                    val lit = rnd.nextInt(4) == 0
                    val color = when {
                        !lit -> 0xFF121A36.toInt()
                        rnd.nextBoolean() -> 0xCCFFD37A.toInt()
                        else -> 0xCCFF9C6B.toInt()
                    }
                    canvas.rect(wx, wy, wx + 14f, wy + 20f, color)
                    wx += 26f
                }
                wy += 36f
            }
            x += width + 8f
        }
        // Огни набережной.
        repeat(18) {
            val gx = rnd.nextFloat() * 1080f
            canvas.glow(gx, 1030f + rnd.nextFloat() * 40f, 50f + rnd.nextFloat() * 70f, 0x66FFD37A)
        }
    }
}
