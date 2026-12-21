package com.reader.app.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Paint as AndroidPaint
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.reader.app.R
import com.reader.app.data.QuoteCard
import com.reader.app.data.QuoteCardFont
import com.reader.app.data.QuoteCardsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import kotlin.math.roundToInt

/** Глобальный запрос на открытие редактора: экран показывает [QuoteCardEditorHost]. */
internal object QuoteCardEditorController {
    data class Request(
        val text: String,
        val author: String,
        val book: String = "",
        val card: QuoteCard? = null,
        val stamp: Long = System.nanoTime(),
    )

    private val _request = MutableStateFlow<Request?>(null)
    val request: StateFlow<Request?> = _request.asStateFlow()

    fun open(text: String, author: String, book: String = "", card: QuoteCard? = null) {
        _request.value = Request(text, author, book, card)
    }

    fun close() {
        _request.value = null
    }
}

/** Отрисовывает редактор поверх всего приложения внутри окна Activity, где insets работают точно. */
@Composable
internal fun QuoteCardEditorHost() {
    val request by QuoteCardEditorController.request.collectAsStateWithLifecycle()
    request?.let { active ->
        BackHandler { QuoteCardEditorController.close() }
        QuoteCardEditorOverlay(
            request = active,
            onDismiss = QuoteCardEditorController::close,
        )
    }
}

/** Открывает системное меню «Поделиться» для готовой PNG-фотоцитаты. */
internal fun shareQuoteCard(context: Context, file: File) {
    if (!file.exists()) return
    runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newUri(context.contentResolver, file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, null)
        if (context.findActivity() == null) {
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }
}

/** Квадратная PNG-картинка из файла: грузится в фоне и уменьшается для сетки. */
@Composable
internal fun QuoteCardImage(
    file: File?,
    modifier: Modifier = Modifier,
    sampleSize: Int = 2,
    contentDescription: String? = null,
) {
    val bitmap by produceState<ImageBitmap?>(
        initialValue = null,
        file?.absolutePath,
        file?.lastModified(),
        sampleSize,
    ) {
        value = if (file != null && file.exists()) {
            withContext(Dispatchers.IO) {
                val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                BitmapFactory.decodeFile(file.absolutePath, options)?.asImageBitmap()
            }
        } else {
            null
        }
    }
    val image = bitmap
    if (image != null) {
        Image(
            bitmap = image,
            contentDescription = contentDescription,
            modifier = modifier,
            contentScale = ContentScale.Crop,
        )
    } else {
        Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh))
    }
}

private data class CropSession(
    val bitmap: Bitmap,
    val existingBackgroundId: String?,
    val cropX: Float,
    val cropY: Float,
    val zoom: Float,
)

private data class CropTransform(
    val cx: Float,
    val cy: Float,
    val zoom: Float,
)

/** Загружает выбранное фото и уменьшает его до разумного размера для хранения/обрезки. */
private fun loadPickedBitmap(context: Context, uri: Uri): Bitmap? {
    val resolver = context.contentResolver
    return runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
                val width = info.size.width
                val height = info.size.height
                val maxSide = maxOf(width, height).coerceAtLeast(1)
                val scale = (MAX_USER_BACKGROUND_SIDE / maxSide.toFloat()).coerceAtMost(1f)
                decoder.setTargetSize(
                    (width * scale).toInt().coerceAtLeast(1),
                    (height * scale).toInt().coerceAtLeast(1),
                )
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
            while (maxSide / sample > MAX_USER_BACKGROUND_SIDE) sample *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        }
    }.getOrNull()
}

private const val MAX_USER_BACKGROUND_SIDE = 1600

/** Полноэкранный редактор фотоцитаты: фон, размытие, обрезка, текст, шрифты и цвета. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuoteCardEditorOverlay(
    request: QuoteCardEditorController.Request,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val store = remember(context) { QuoteCardsStore(context) }
    val scope = rememberCoroutineScope()
    val interactionSource = remember { MutableInteractionSource() }
    val key = request.stamp
    val sourceCard = request.card

    var text by remember(key) { mutableStateOf(sourceCard?.text ?: request.text) }
    var author by remember(key) { mutableStateOf(sourceCard?.author ?: request.author) }
    var book by remember(key) { mutableStateOf(sourceCard?.book ?: request.book) }
    var backgroundId by remember(key) {
        mutableStateOf(sourceCard?.backgroundId ?: QuoteCard.DEFAULT_BACKGROUND_ID)
    }
    var backgroundBlur by remember(key) { mutableFloatStateOf(sourceCard?.backgroundBlur ?: 0f) }
    var backgroundCropX by remember(key) { mutableFloatStateOf(sourceCard?.backgroundCropX ?: 0.5f) }
    var backgroundCropY by remember(key) { mutableFloatStateOf(sourceCard?.backgroundCropY ?: 0.5f) }
    var backgroundZoom by remember(key) { mutableFloatStateOf(sourceCard?.backgroundZoom ?: 1f) }
    var cropSession by remember(key) { mutableStateOf<CropSession?>(null) }
    var quoteFont by remember(key) { mutableStateOf(sourceCard?.quoteFont ?: QuoteCardFont.Serif) }
    var quoteX by remember(key) { mutableFloatStateOf(sourceCard?.quoteX ?: 0.5f) }
    var quoteY by remember(key) { mutableFloatStateOf(sourceCard?.quoteY ?: 0.5f) }
    var quoteSize by remember(key) { mutableFloatStateOf(sourceCard?.quoteSize ?: 1f) }
    var quoteColor by remember(key) { mutableIntStateOf(sourceCard?.quoteColor ?: QuoteCard.WHITE_COLOR) }
    var authorFont by remember(key) { mutableStateOf(sourceCard?.authorFont ?: QuoteCardFont.Sans) }
    var authorX by remember(key) { mutableFloatStateOf(sourceCard?.authorX ?: 0.5f) }
    var authorY by remember(key) { mutableFloatStateOf(sourceCard?.authorY ?: 0.88f) }
    var authorSize by remember(key) { mutableFloatStateOf(sourceCard?.authorSize ?: 1f) }
    var authorColor by remember(key) { mutableIntStateOf(sourceCard?.authorColor ?: QuoteCard.WHITE_COLOR) }
    var tab by remember(key) { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var draggingTarget by remember { mutableStateOf<QuoteCardRenderer.TextKind?>(null) }

    val previewCard = QuoteCard(
        id = sourceCard?.id ?: "preview",
        text = text,
        author = author,
        book = book,
        backgroundId = backgroundId,
        quoteFont = quoteFont,
        quoteX = quoteX,
        quoteY = quoteY,
        quoteSize = quoteSize,
        quoteColor = quoteColor,
        authorFont = authorFont,
        authorX = authorX,
        authorY = authorY,
        authorSize = authorSize,
        authorColor = authorColor,
        backgroundBlur = backgroundBlur,
        backgroundCropX = backgroundCropX,
        backgroundCropY = backgroundCropY,
        backgroundZoom = backgroundZoom,
        createdAt = sourceCard?.createdAt ?: 0L,
    )

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val bitmap = withContext(Dispatchers.IO) { loadPickedBitmap(context, uri) }
                if (bitmap != null) {
                    cropSession = CropSession(
                        bitmap = bitmap,
                        existingBackgroundId = null,
                        cropX = 0.5f,
                        cropY = 0.5f,
                        zoom = 1f,
                    )
                } else {
                    Toast.makeText(
                        context,
                        R.string.quote_card_background_load_failed,
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        }
    }

    fun startCropExisting() {
        val file = store.backgroundFile(backgroundId) ?: return
        scope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
            }
            if (bitmap != null) {
                cropSession = CropSession(
                    bitmap = bitmap,
                    existingBackgroundId = backgroundId,
                    cropX = backgroundCropX,
                    cropY = backgroundCropY,
                    zoom = backgroundZoom,
                )
            } else {
                Toast.makeText(
                    context,
                    R.string.quote_card_background_load_failed,
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    fun applyCrop(cropX: Float, cropY: Float, zoom: Float) {
        val session = cropSession ?: return
        val existing = session.existingBackgroundId
        if (existing != null) {
            backgroundId = existing
            backgroundCropX = cropX
            backgroundCropY = cropY
            backgroundZoom = zoom
            cropSession = null
            return
        }
        scope.launch {
            val id = runCatching {
                val bytes = withContext(Dispatchers.Default) {
                    ByteArrayOutputStream().use { out ->
                        session.bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
                        out.toByteArray()
                    }
                }
                store.saveUserBackground(bytes)
            }.getOrNull()
            if (id != null) {
                backgroundId = id
                backgroundCropX = cropX
                backgroundCropY = cropY
                backgroundZoom = zoom
            } else {
                Toast.makeText(
                    context,
                    R.string.quote_card_background_load_failed,
                    Toast.LENGTH_SHORT,
                ).show()
            }
            cropSession = null
        }
    }

    val currentCard = rememberUpdatedState(previewCard)
    val moveBlock: (QuoteCardRenderer.TextKind, Float, Float) -> Unit = { kind, dx, dy ->
        when (kind) {
            QuoteCardRenderer.TextKind.Quote -> {
                quoteX = (quoteX + dx).coerceIn(0.06f, 0.94f)
                quoteY = (quoteY + dy).coerceIn(0.06f, 0.94f)
            }

            QuoteCardRenderer.TextKind.Author -> {
                authorX = (authorX + dx).coerceIn(0.06f, 0.94f)
                authorY = (authorY + dy).coerceIn(0.06f, 0.94f)
            }
        }
    }
    val currentMoveBlock = rememberUpdatedState(moveBlock)

    fun saveAndClose(share: Boolean) {
        val trimmedText = text.trim()
        if (trimmedText.isEmpty() || busy) return
        busy = true
        scope.launch {
            val card = previewCard.copy(
                id = sourceCard?.id ?: UUID.randomUUID().toString(),
                text = trimmedText,
                author = author.trim(),
                book = book.trim(),
                createdAt = sourceCard?.createdAt ?: System.currentTimeMillis(),
            )
            val ok = runCatching {
                val bytes = withContext(Dispatchers.Default) {
                    val bitmap = QuoteCardRenderer.renderBitmap(card, context)
                    ByteArrayOutputStream().use { out ->
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                        bitmap.recycle()
                        out.toByteArray()
                    }
                }
                store.save(card, bytes)
            }.isSuccess
            busy = false
            if (ok) {
                com.reader.app.data.ReadingStatsRepository.get(context)
                    .recordFeature(com.reader.app.data.ProgressFeature.PhotoQuote)
                if (share) shareQuoteCard(context, store.imageFile(card))
                Toast.makeText(
                    context,
                    if (share) R.string.quote_card_published else R.string.quote_card_saved,
                    Toast.LENGTH_SHORT,
                ).show()
                onDismiss()
            } else {
                Toast.makeText(context, R.string.quote_card_save_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }

    BackHandler(enabled = cropSession != null) {
        cropSession = null
    }

    val activeCrop = cropSession
    if (activeCrop != null) {
        CropBackgroundScreen(
            bitmap = activeCrop.bitmap,
            initialCropX = activeCrop.cropX,
            initialCropY = activeCrop.cropY,
            initialZoom = activeCrop.zoom,
            onCancel = { cropSession = null },
            onDone = { cropX, cropY, zoom -> applyCrop(cropX, cropY, zoom) },
        )
        return
    }

    val quoteTruncated = if (tab == 1) QuoteCardRenderer.isQuoteTruncated(previewCard) else false
    val guideColor = MaterialTheme.colorScheme.primary
    Surface(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {},
            ),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            TopAppBar(
                title = { Text(stringResource(R.string.quote_card_editor)) },
                navigationIcon = {
                    IconButton(onClick = { if (!busy) onDismiss() }) {
                        AppIcon(MurIcons.ClosePlain, contentDescription = stringResource(R.string.close))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Canvas(
                        modifier = Modifier
                            .widthIn(max = 380.dp)
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(20.dp))
                            .pointerInput(Unit) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    val side = size.width.coerceAtMost(size.height).toFloat()
                                    if (side <= 0f) return@awaitEachGesture
                                    val target = QuoteCardRenderer.hitTest(
                                        currentCard.value,
                                        down.position.x / side * QuoteCardRenderer.LOGICAL_SIZE,
                                        down.position.y / side * QuoteCardRenderer.LOGICAL_SIZE,
                                    )
                                    if (target == null) {
                                        // Касание мимо текста не перехватываем: пусть работает прокрутка.
                                        return@awaitEachGesture
                                    }
                                    down.consume()
                                    draggingTarget = target
                                    try {
                                        val width = size.width.coerceAtLeast(1).toFloat()
                                        val height = size.height.coerceAtLeast(1).toFloat()
                                        while (true) {
                                            val event = awaitPointerEvent()
                                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                            if (!change.pressed) break
                                            val delta = change.position - change.previousPosition
                                            change.consume()
                                            currentMoveBlock.value(
                                                target,
                                                delta.x / width,
                                                delta.y / height,
                                            )
                                        }
                                    } finally {
                                        draggingTarget = null
                                    }
                                }
                            },
                    ) {
                        drawIntoCanvas { canvas ->
                            QuoteCardRenderer.drawCard(
                                canvas.nativeCanvas,
                                size.width.coerceAtMost(size.height),
                                previewCard,
                                context,
                            )
                        }
                        val target = draggingTarget
                        if (target != null) {
                            val box = QuoteCardRenderer.textBoxes(previewCard)
                                .firstOrNull { it.kind == target }
                            if (box != null) {
                                val scale = size.width.coerceAtMost(size.height) /
                                    QuoteCardRenderer.LOGICAL_SIZE
                                drawRoundRect(
                                    color = guideColor,
                                    topLeft = Offset(box.left * scale, box.top * scale),
                                    size = Size(
                                        (box.right - box.left) * scale,
                                        (box.bottom - box.top) * scale,
                                    ),
                                    cornerRadius = CornerRadius(12.dp.toPx()),
                                    style = Stroke(width = 2.dp.toPx()),
                                )
                            }
                        }
                    }
                }
                Text(
                    stringResource(R.string.quote_card_drag_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                TabRow(
                    selectedTabIndex = tab,
                    containerColor = Color.Transparent,
                ) {
                    Tab(
                        selected = tab == 0,
                        onClick = { tab = 0 },
                        text = { Text(stringResource(R.string.quote_card_tab_background)) },
                    )
                    Tab(
                        selected = tab == 1,
                        onClick = { tab = 1 },
                        text = { Text(stringResource(R.string.quote_card_tab_quote)) },
                    )
                    Tab(
                        selected = tab == 2,
                        onClick = { tab = 2 },
                        text = { Text(stringResource(R.string.quote_card_tab_signature)) },
                    )
                }
                when (tab) {
                    0 -> BackgroundPicker(
                        selectedId = backgroundId,
                        onSelect = { backgroundId = it },
                        blur = backgroundBlur,
                        onBlurChange = { backgroundBlur = it },
                        context = context,
                        onPickCustom = { imagePicker.launch("image/*") },
                        onCropCustom = ::startCropExisting,
                    )

                    1 -> QuoteControls(
                        text = text,
                        onTextChange = { text = it },
                        font = quoteFont,
                        onFontChange = { quoteFont = it },
                        color = quoteColor,
                        onColorChange = { quoteColor = it },
                        size = quoteSize,
                        onSizeChange = { quoteSize = it },
                        truncated = quoteTruncated,
                        onResetPosition = {
                            quoteX = 0.5f
                            quoteY = 0.5f
                        },
                    )

                    else -> SignatureControls(
                        author = author,
                        onAuthorChange = { author = it },
                        book = book,
                        onBookChange = { book = it },
                        font = authorFont,
                        onFontChange = { authorFont = it },
                        color = authorColor,
                        onColorChange = { authorColor = it },
                        size = authorSize,
                        onSizeChange = { authorSize = it },
                        onResetPosition = {
                            authorX = 0.5f
                            authorY = 0.88f
                        },
                    )
                }
                Spacer(Modifier.height(8.dp))
            }
            HorizontalDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = { saveAndClose(share = false) },
                    enabled = !busy && text.isNotBlank(),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.quote_card_save_favorite))
                }
                Button(
                    onClick = { saveAndClose(share = true) },
                    enabled = !busy && text.isNotBlank(),
                    modifier = Modifier.weight(1f),
                ) {
                    if (busy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        AppIcon(MurIcons.Share, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.quote_card_publish))
                    }
                }
            }
        }
    }
}

/** Экран обрезки пользовательского фона: перетаскивание и щипок/ползунок масштаба. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CropBackgroundScreen(
    bitmap: Bitmap,
    initialCropX: Float,
    initialCropY: Float,
    initialZoom: Float,
    onCancel: () -> Unit,
    onDone: (Float, Float, Float) -> Unit,
) {
    val w = bitmap.width
    val h = bitmap.height
    val base = minOf(w, h).toFloat()
    val crop = remember(bitmap) {
        val zoom = initialZoom.coerceIn(1f, 8f)
        val half = base / (2f * zoom)
        mutableStateOf(
            CropTransform(
                cx = (initialCropX * w).coerceIn(half, w - half),
                cy = (initialCropY * h).coerceIn(half, h - half),
                zoom = zoom,
            ),
        )
    }
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {},
            ),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            TopAppBar(
                title = { Text(stringResource(R.string.quote_card_crop_title)) },
                navigationIcon = {
                    IconButton(onClick = onCancel) {
                        AppIcon(MurIcons.ClosePlain, contentDescription = stringResource(R.string.close))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    val side = if (maxWidth < maxHeight) maxWidth else maxHeight
                    Canvas(
                        modifier = Modifier
                            .size(side)
                            .clip(RoundedCornerShape(20.dp))
                            .pointerInput(bitmap) {
                                detectTransformGestures { _, pan, gestureZoom, _ ->
                                    val sidePx = size.width.coerceAtLeast(1).toFloat()
                                    val current = crop.value
                                    val oldCropSize = base / current.zoom
                                    val scaleToImage = oldCropSize / sidePx
                                    val newZoom = (current.zoom * gestureZoom).coerceIn(1f, 8f)
                                    val half = base / (2f * newZoom)
                                    crop.value = CropTransform(
                                        cx = (current.cx + pan.x * scaleToImage).coerceIn(half, w - half),
                                        cy = (current.cy + pan.y * scaleToImage).coerceIn(half, h - half),
                                        zoom = newZoom,
                                    )
                                }
                            },
                    ) {
                        val transform = crop.value
                        val sidePx = size.width.coerceAtMost(size.height)
                        val cropSize = base / transform.zoom
                        val scale = sidePx / cropSize
                        drawIntoCanvas { canvas ->
                            val native = canvas.nativeCanvas
                            val save = native.save()
                            native.translate(
                                sidePx / 2f - transform.cx * scale,
                                sidePx / 2f - transform.cy * scale,
                            )
                            native.scale(scale, scale)
                            native.drawBitmap(
                                bitmap,
                                0f,
                                0f,
                                AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG or AndroidPaint.FILTER_BITMAP_FLAG),
                            )
                            native.restoreToCount(save)
                        }
                        val grid = Color.White.copy(alpha = 0.45f)
                        for (i in 1..2) {
                            val p = sidePx * i / 3f
                            drawLine(grid, Offset(p, 0f), Offset(p, sidePx), 1.5.dp.toPx())
                            drawLine(grid, Offset(0f, p), Offset(sidePx, p), 1.5.dp.toPx())
                        }
                    }
                }
                Text(
                    stringResource(R.string.quote_card_crop_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Column(Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            stringResource(R.string.quote_card_crop_scale),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            "${(crop.value.zoom * 100).toInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Slider(
                        value = crop.value.zoom,
                        onValueChange = { value ->
                            val current = crop.value
                            val newZoom = value.coerceIn(1f, 8f)
                            val half = base / (2f * newZoom)
                            crop.value = CropTransform(
                                cx = current.cx.coerceIn(half, w - half),
                                cy = current.cy.coerceIn(half, h - half),
                                zoom = newZoom,
                            )
                        },
                        valueRange = 1f..8f,
                    )
                }
            }
            HorizontalDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.cancel))
                }
                Button(
                    onClick = {
                        val transform = crop.value
                        onDone(
                            (transform.cx / w).coerceIn(0f, 1f),
                            (transform.cy / h).coerceIn(0f, 1f),
                            transform.zoom,
                        )
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.quote_card_crop_done))
                }
            }
        }
    }
}

@Composable
private fun BackgroundPicker(
    selectedId: String,
    onSelect: (String) -> Unit,
    blur: Float,
    onBlurChange: (Float) -> Unit,
    context: Context,
    onPickCustom: () -> Unit,
    onCropCustom: () -> Unit,
) {
    val customSelected = selectedId.startsWith(QuoteCard.USER_BACKGROUND_PREFIX)
    val customFile = remember(selectedId, context) {
        if (customSelected) QuoteCardsStore(context).backgroundFile(selectedId) else null
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BlurSlider(
            title = stringResource(R.string.quote_card_blur),
            value = blur,
            onChange = onBlurChange,
        )
        val tiles = listOf<QuoteCardBackground?>(null) + QuoteCardBackground.entries
        tiles.chunked(4).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                row.forEach { background ->
                    val shape = RoundedCornerShape(12.dp)
                    if (background == null) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .clip(shape)
                                .border(
                                    width = if (customSelected) 2.dp else 1.dp,
                                    color = if (customSelected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant,
                                    shape = shape,
                                )
                                .padding(if (customSelected) 2.dp else 1.dp)
                                .clip(shape)
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .clickable(onClick = onPickCustom),
                        ) {
                            if (customSelected && customFile != null) {
                                QuoteCardImage(
                                    file = customFile,
                                    modifier = Modifier.fillMaxSize(),
                                    sampleSize = 4,
                                )
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(4.dp)
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.55f))
                                        .clickable(onClick = onCropCustom),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    AppIcon(
                                        MurIcons.Crop,
                                        contentDescription = stringResource(R.string.quote_card_crop),
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            } else {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    AppIcon(
                                        MurIcons.Add,
                                        contentDescription = stringResource(R.string.quote_card_custom_background),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    } else {
                        val isSelected = background.id == selectedId
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .clip(shape)
                                .then(
                                    if (isSelected) {
                                        Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape)
                                    } else {
                                        Modifier
                                    },
                                )
                                .padding(if (isSelected) 2.dp else 0.dp)
                                .clip(shape)
                                .clickable { onSelect(background.id) },
                        ) {
                            val res = background.drawableRes
                            if (res != null) {
                                Image(
                                    painter = painterResource(res),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Canvas(Modifier.fillMaxSize()) {
                                    drawIntoCanvas { canvas ->
                                        QuoteCardRenderer.drawBackgroundPreview(
                                            canvas.nativeCanvas,
                                            size.width.coerceAtMost(size.height),
                                            background.id,
                                            context,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                repeat(4 - row.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun BlurSlider(
    title: String,
    value: Float,
    onChange: (Float) -> Unit,
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "${(value * 100).toInt()}%",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Slider(
            value = value,
            onValueChange = { onChange((it * 20f).roundToInt() / 20f) },
            valueRange = 0f..1f,
        )
    }
}

@Composable
private fun QuoteControls(
    text: String,
    onTextChange: (String) -> Unit,
    font: QuoteCardFont,
    onFontChange: (QuoteCardFont) -> Unit,
    color: Int,
    onColorChange: (Int) -> Unit,
    size: Float,
    onSizeChange: (Float) -> Unit,
    truncated: Boolean,
    onResetPosition: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = onTextChange,
            label = { Text(stringResource(R.string.quote_text)) },
            modifier = Modifier.fillMaxWidth(),
            minLines = 2,
            maxLines = 5,
        )
        if (truncated) {
            Text(
                stringResource(R.string.quote_card_too_long),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        FontPicker(title = stringResource(R.string.quote_card_font), selected = font, onSelect = onFontChange)
        ColorPicker(title = stringResource(R.string.quote_card_color), selected = color, onSelect = onColorChange)
        SizeSlider(
            title = stringResource(R.string.quote_card_size),
            value = size,
            onChange = onSizeChange,
        )
        ResetPositionButton(onResetPosition)
    }
}

@Composable
private fun SignatureControls(
    author: String,
    onAuthorChange: (String) -> Unit,
    book: String,
    onBookChange: (String) -> Unit,
    font: QuoteCardFont,
    onFontChange: (QuoteCardFont) -> Unit,
    color: Int,
    onColorChange: (Int) -> Unit,
    size: Float,
    onSizeChange: (Float) -> Unit,
    onResetPosition: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = author,
            onValueChange = onAuthorChange,
            label = { Text(stringResource(R.string.quote_card_author)) },
            placeholder = { Text(stringResource(R.string.quote_card_author_hint)) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        OutlinedTextField(
            value = book,
            onValueChange = onBookChange,
            label = { Text(stringResource(R.string.quote_card_book)) },
            placeholder = { Text(stringResource(R.string.quote_card_book_hint)) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        FontPicker(title = stringResource(R.string.quote_card_font), selected = font, onSelect = onFontChange)
        ColorPicker(title = stringResource(R.string.quote_card_color), selected = color, onSelect = onColorChange)
        SizeSlider(
            title = stringResource(R.string.quote_card_size),
            value = size,
            onChange = onSizeChange,
        )
        ResetPositionButton(onResetPosition)
    }
}

@Composable
private fun ResetPositionButton(onReset: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
    ) {
        TextButton(onClick = onReset) {
            Text(stringResource(R.string.quote_card_reset_position))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FontPicker(
    title: String,
    selected: QuoteCardFont,
    onSelect: (QuoteCardFont) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            QuoteCardFont.entries.forEach { font ->
                FilterChip(
                    selected = font == selected,
                    onClick = { onSelect(font) },
                    label = { Text(stringResource(font.labelRes())) },
                )
            }
        }
    }
}

private fun QuoteCardFont.labelRes(): Int = when (this) {
    QuoteCardFont.Serif -> R.string.quote_card_font_serif
    QuoteCardFont.Sans -> R.string.quote_card_font_sans
    QuoteCardFont.Handwritten -> R.string.quote_card_font_handwritten
    QuoteCardFont.Mono -> R.string.quote_card_font_mono
}

private val QuoteCardPalette = intArrayOf(
    0xFFFFFFFF.toInt(),
    0xFFFFF1D6.toInt(),
    0xFFFFD66B.toInt(),
    0xFFFFA45B.toInt(),
    0xFFFF7F8E.toInt(),
    0xFFC9A7FF.toInt(),
    0xFF8ED1FF.toInt(),
    0xFF9BE7C4.toInt(),
    0xFFE8E8E8.toInt(),
    0xFF8B7D6B.toInt(),
    0xFF2B2118.toInt(),
    0xFF000000.toInt(),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorPicker(
    title: String,
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            QuoteCardPalette.forEach { color ->
                val isSelected = color == selected
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .border(
                            width = if (isSelected) 2.dp else 1.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outlineVariant,
                            shape = CircleShape,
                        )
                        .padding(4.dp)
                        .clip(CircleShape)
                        .background(Color(color))
                        .clickable { onSelect(color) },
                )
            }
        }
    }
}

@Composable
private fun SizeSlider(
    title: String,
    value: Float,
    onChange: (Float) -> Unit,
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "${(value * 100).toInt()}%",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = 0.7f..1.4f,
        )
    }
}

private enum class QuoteCardsSort(@StringRes val labelRes: Int) {
    Date(R.string.sort_by_date),
    Author(R.string.sort_by_author),
}

/** Подраздел «Фотоцитаты»: сетка сохранённых карточек, поиск и сортировка по автору. */
@Composable
internal fun FavoriteQuoteCards(
    cards: List<QuoteCard>,
    imageFile: (QuoteCard) -> File,
    onDelete: (QuoteCard) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var selectedCard by remember { mutableStateOf<QuoteCard?>(null) }
    var deletingCard by remember { mutableStateOf<QuoteCard?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var sort by rememberSaveable { mutableStateOf(QuoteCardsSort.Date) }
    var sortMenu by remember { mutableStateOf(false) }
    val searchFocus = remember { FocusRequester() }

    LaunchedEffect(searchOpen) {
        if (searchOpen) searchFocus.requestFocus()
    }

    if (cards.isEmpty()) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(horizontal = 32.dp),
            ) {
                EmptyNotes(stringResource(R.string.quote_card_no_favorites))
                Text(
                    stringResource(R.string.quote_card_no_favorites_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
        return
    }

    val filtered = remember(cards, query, sort) {
        val needle = query.trim()
        val matched = cards.filter { card ->
            needle.isEmpty() ||
                card.text.contains(needle, ignoreCase = true) ||
                card.author.contains(needle, ignoreCase = true) ||
                card.book.contains(needle, ignoreCase = true)
        }
        when (sort) {
            QuoteCardsSort.Date -> matched.sortedByDescending { it.createdAt }
            QuoteCardsSort.Author -> matched.sortedWith(
                compareBy<QuoteCard> {
                    it.author.trim().lowercase().ifBlank {
                        it.book.trim().lowercase().ifBlank { "\uFFFF" }
                    }
                }.thenByDescending { it.createdAt },
            )
        }
    }

    Column(modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = if (searchOpen) 16.dp else 20.dp, top = 4.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (searchOpen) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(searchFocus),
                    placeholder = { Text(stringResource(R.string.photoquote_search_hint)) },
                    leadingIcon = { AppIcon(MurIcons.Search, contentDescription = null) },
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                query = ""
                                searchOpen = false
                            },
                        ) {
                            AppIcon(
                                MurIcons.Close,
                                contentDescription = stringResource(R.string.search_clear),
                            )
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                )
            } else {
                Text(
                    pluralStringResource(R.plurals.photoquote_count, filtered.size, filtered.size),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { searchOpen = true }) {
                    AppIcon(
                        MurIcons.Search,
                        contentDescription = stringResource(R.string.search),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Box {
                IconButton(onClick = { sortMenu = true }) {
                    AppIcon(
                        MurIcons.Sort,
                        contentDescription = stringResource(R.string.sort),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                    QuoteCardsSort.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(stringResource(option.labelRes)) },
                            leadingIcon = {
                                if (sort == option) {
                                    AppIcon(MurIcons.Check, contentDescription = null)
                                }
                            },
                            onClick = {
                                sort = option
                                sortMenu = false
                            },
                        )
                    }
                }
            }
        }
        if (filtered.isEmpty()) {
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                EmptyNotes(stringResource(R.string.search_nothing_found))
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 145.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(start = 12.dp, top = 8.dp, end = 12.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(filtered, key = { it.id }) { card ->
                    val file = imageFile(card)
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .clickable { selectedCard = card }
                            .padding(6.dp),
                    ) {
                        QuoteCardImage(
                            file = file,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(12.dp)),
                            sampleSize = 4,
                            contentDescription = stringResource(R.string.quote_card_preview),
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            card.text,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                        val caption = QuoteCardRenderer.signatureText(card.author, card.book)
                        if (caption.isNotEmpty()) {
                            Text(
                                caption,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                    }
                }
            }
        }
    }

    selectedCard?.let { card ->
        QuoteCardDetailDialog(
            card = card,
            file = imageFile(card),
            onDismiss = { selectedCard = null },
            onShare = { shareQuoteCard(context, imageFile(card)) },
            onEdit = {
                selectedCard = null
                QuoteCardEditorController.open(card.text, card.author, card.book, card)
            },
            onDelete = {
                selectedCard = null
                deletingCard = card
            },
        )
    }

    deletingCard?.let { card ->
        AlertDialog(
            onDismissRequest = { deletingCard = null },
            title = { Text(stringResource(R.string.quote_card_delete_confirm)) },
            text = { Text(card.text, maxLines = 3, overflow = TextOverflow.Ellipsis) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDelete(card)
                        deletingCard = null
                    },
                ) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { deletingCard = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun QuoteCardDetailDialog(
    card: QuoteCard,
    file: File,
    onDismiss: () -> Unit,
    onShare: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 480.dp),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                QuoteCardImage(
                    file = file,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(16.dp)),
                    sampleSize = 2,
                    contentDescription = stringResource(R.string.quote_card_preview),
                )
                Text(
                    "«${card.text}»",
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
                val caption = QuoteCardRenderer.signatureText(card.author, card.book)
                if (caption.isNotEmpty()) {
                    Text(
                        caption,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    DetailAction(
                        icon = MurIcons.Share,
                        label = stringResource(R.string.share),
                        onClick = onShare,
                    )
                    DetailAction(
                        icon = MurIcons.Edit,
                        label = stringResource(R.string.edit),
                        onClick = onEdit,
                    )
                    DetailAction(
                        icon = MurIcons.Delete,
                        label = stringResource(R.string.delete),
                        onClick = onDelete,
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailAction(
    icon: AppIconSpec,
    label: String,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        AppIcon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(2.dp))
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}
