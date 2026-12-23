package com.reader.app.desktop.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.reader.app.data.QuoteCard
import com.reader.app.data.QuoteCardFont
import com.reader.app.desktop.AppDirs
import com.reader.app.desktop.AppState
import com.reader.app.desktop.DesktopQuoteBackground
import com.reader.app.desktop.DesktopQuoteBackgrounds
import com.reader.app.desktop.DesktopQuoteCardRenderer
import com.reader.app.desktop.DesktopQuoteCardsStore
import java.io.File
import java.util.UUID
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter

private val quoteCardPalette = listOf(
    0xFFFFFFFF.toInt() to "Белый",
    0xFF1B1B1B.toInt() to "Чёрный",
    0xFFFFF3D6.toInt() to "Кремовый",
    0xFFFFD166.toInt() to "Золотой",
    0xFFFFC2D1.toInt() to "Розовый",
    0xFFBDE0FE.toInt() to "Голубой",
    0xFFB7E4C7.toInt() to "Зелёный",
    0xFFE2B6FF.toInt() to "Лиловый",
)

private fun QuoteCardFont.label(): String = when (this) {
    QuoteCardFont.Serif -> "С засечками"
    QuoteCardFont.Sans -> "Без засечек"
    QuoteCardFont.Handwritten -> "Рукописный"
    QuoteCardFont.Mono -> "Моноширинный"
}

/** Превью карточки из сохранённого PNG. */
@Composable
fun SavedQuoteCardImage(state: AppState, card: QuoteCard, modifier: Modifier = Modifier) {
    val file = remember(card.id) { state.quoteCardsStore.imageFile(card) }
    val bitmap = remember(file.path, file.lastModified(), card.updatedAt) {
        if (file.isFile) decodeImage(file.readBytes()) else null
    }
    Box(
        modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(bitmap, card.text.take(40), Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Text("Нет файла", style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
fun QuoteCardEditorDialog(
    state: AppState,
    initial: QuoteCard,
    onDismiss: () -> Unit,
    onSaved: (QuoteCard) -> Unit = {},
) {
    var card by remember(initial.id) {
        mutableStateOf(
            if (initial.createdAt == 0L) initial.copy(createdAt = System.currentTimeMillis()) else initial,
        )
    }
    var previewPx by remember { mutableStateOf(IntSize(1, 1)) }
    val scope = rememberCoroutineScopeCompat()
    val backgroundFile: (String) -> File? = { id -> state.quoteCardsStore.backgroundFile(id) }
    val previewBitmap: ImageBitmap? = remember(
        card.text, card.author, card.book, card.backgroundId, card.quoteFont,
        card.quoteX, card.quoteY, card.quoteSize, card.quoteColor,
        card.authorFont, card.authorX, card.authorY, card.authorSize, card.authorColor,
        card.backgroundBlur, card.backgroundCropX, card.backgroundCropY, card.backgroundZoom,
    ) {
        runCatching {
            DesktopQuoteCardRenderer.renderImage(card, backgroundFile = backgroundFile, sizePx = 480)
                .toComposeImageBitmap()
        }.getOrNull()
    }

    val latestCard by rememberUpdatedState(card)
    val latestChange by rememberUpdatedState { next: QuoteCard -> card = next }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            modifier = Modifier.padding(24.dp).width(1080.dp).height(760.dp),
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Фотоцитата", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Перетаскивайте цитату и подпись прямо на превью",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = onDismiss) { Text("Отмена") }
                    Spacer(Modifier.width(6.dp))
                    OutlinedButtonCompat(onClick = {
                        val chooser = JFileChooser().apply {
                            dialogTitle = "Сохранить фотоцитату"
                            selectedFile = File("quote_${System.currentTimeMillis()}.png")
                            fileFilter = FileNameExtensionFilter("PNG", "png")
                        }
                        if (chooser.showSaveDialog(null) == JFileChooser.APPROVE_OPTION) {
                            val target = chooser.selectedFile.let { if (it.name.endsWith(".png", true)) it else File(it.parentFile, it.name + ".png") }
                            runCatching {
                                val bytes = DesktopQuoteCardRenderer.renderPng(
                                    card,
                                    backgroundFile = { id -> state.quoteCardsStore.backgroundFile(id) },
                                )
                                target.writeBytes(bytes)
                            }.onSuccess { state.showMessage("Сохранено: ${target.name}") }
                                .onFailure { state.showMessage("Не удалось сохранить: ${it.message}") }
                        }
                    }) { Text("Сохранить PNG…") }
                    Spacer(Modifier.width(6.dp))
                    Button(onClick = {
                        val saved = state.saveQuoteCard(card)
                        state.showMessage("Фотоцитата сохранена")
                        onSaved(saved)
                        onDismiss()
                    }, enabled = card.text.isNotBlank()) { Text("Сохранить") }
                }
                Row(
                    Modifier.weight(1f).fillMaxWidth().padding(horizontal = 22.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(22.dp),
                ) {
                    // Превью с перетаскиванием блоков.
                    Column(Modifier.width(480.dp)) {
                        Box(
                            Modifier
                                .size(480.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .onSizeChanged { previewPx = it }
                                .pointerInput(Unit) {
                                    var target: Boolean? = null
                                    detectDragGestures(
                                        onDragStart = { offset ->
                                            val size = previewPx.width.coerceAtLeast(1).toFloat()
                                            val lx = offset.x / size * DesktopQuoteCardRenderer.LOGICAL_SIZE
                                            val ly = offset.y / size * DesktopQuoteCardRenderer.LOGICAL_SIZE
                                            target = DesktopQuoteCardRenderer.hitTest(latestCard, lx, ly)
                                        },
                                        onDragEnd = { target = null },
                                        onDragCancel = { target = null },
                                        onDrag = { change, amount ->
                                            change.consume()
                                            val current = latestCard
                                            val size = previewPx.width.coerceAtLeast(1).toFloat()
                                            val dx = amount.x / size
                                            val dy = amount.y / size
                                            val dragged = target
                                            if (dragged == true) {
                                                latestChange(
                                                    current.copy(
                                                        quoteX = (current.quoteX + dx).coerceIn(0f, 1f),
                                                        quoteY = (current.quoteY + dy).coerceIn(0f, 1f),
                                                    ),
                                                )
                                            } else if (dragged == false) {
                                                latestChange(
                                                    current.copy(
                                                        authorX = (current.authorX + dx).coerceIn(0f, 1f),
                                                        authorY = (current.authorY + dy).coerceIn(0f, 1f),
                                                    ),
                                                )
                                            }
                                        },
                                    )
                                },
                        ) {
                            if (previewBitmap != null) {
                                Image(
                                    previewBitmap,
                                    contentDescription = "Предпросмотр фотоцитаты",
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop,
                                )
                            } else {
                                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant))
                            }
                        }
                        if (card.text.length > 420) {
                            Text(
                                "Цитата длинная: на карточке она автоматически уменьшится и обрежется с многоточием.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                        Text(
                            "Автор и книга: «${DesktopQuoteCardRenderer.signatureText(card.author, card.book).ifBlank { "не указаны" }}»",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }

                    // Настройки справа.
                    Column(
                        Modifier.weight(1f).fillMaxSize().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedTextField(
                            value = card.text,
                            onValueChange = { card = card.copy(text = it) },
                            label = { Text("Текст цитаты") },
                            minLines = 3,
                            maxLines = 5,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = card.author,
                                onValueChange = { card = card.copy(author = it) },
                                label = { Text("Автор") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = card.book,
                                onValueChange = { card = card.copy(book = it) },
                                label = { Text("Книга") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }

                        EditorSection("Фон") {
                            BackgroundPicker(state, card.backgroundId) { id ->
                                card = card.copy(backgroundId = id)
                            }
                        }

                        EditorSection("Оформление цитаты") {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Шрифт", Modifier.width(78.dp), style = MaterialTheme.typography.bodySmall)
                                DropdownPicker(card.quoteFont, QuoteCardFont.entries, { it.label() }) {
                                    card = card.copy(quoteFont = it)
                                }
                            }
                            LabeledSlider("Размер", card.quoteSize, 0.6f, 1.6f) { card = card.copy(quoteSize = it) }
                            ColorSwatches(card.quoteColor) { card = card.copy(quoteColor = it) }
                        }

                        EditorSection("Подпись (автор и книга)") {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Шрифт", Modifier.width(78.dp), style = MaterialTheme.typography.bodySmall)
                                DropdownPicker(card.authorFont, QuoteCardFont.entries, { it.label() }) {
                                    card = card.copy(authorFont = it)
                                }
                            }
                            LabeledSlider("Размер", card.authorSize, 0.6f, 1.6f) { card = card.copy(authorSize = it) }
                            ColorSwatches(card.authorColor) { card = card.copy(authorColor = it) }
                        }

                        EditorSection("Фон: размытие и кадрирование") {
                            LabeledSlider("Размытие", card.backgroundBlur, 0f, 1f) { card = card.copy(backgroundBlur = it) }
                            if (card.backgroundId.startsWith(QuoteCard.USER_BACKGROUND_PREFIX)) {
                                LabeledSlider("Приближение", card.backgroundZoom, 1f, 4f) { card = card.copy(backgroundZoom = it) }
                                LabeledSlider("Сдвиг по X", card.backgroundCropX, 0f, 1f) { card = card.copy(backgroundCropX = it) }
                                LabeledSlider("Сдвиг по Y", card.backgroundCropY, 0f, 1f) { card = card.copy(backgroundCropY = it) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberCoroutineScopeCompat() = androidx.compose.runtime.rememberCoroutineScope()

@Composable
private fun OutlinedButtonCompat(onClick: () -> Unit, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    androidx.compose.material3.OutlinedButton(onClick = onClick, content = content)
}

@Composable
private fun EditorSection(title: String, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        content()
    }
}

@Composable
private fun LabeledSlider(label: String, value: Float, min: Float, max: Float, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.width(78.dp), style = MaterialTheme.typography.bodySmall)
        Slider(
            value = value.coerceIn(min, max),
            onValueChange = onChange,
            valueRange = min..max,
            modifier = Modifier.weight(1f),
        )
        Text("%.2f".format(value), Modifier.width(42.dp), style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun ColorSwatches(selected: Int, onSelect: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Цвет", Modifier.width(78.dp), style = MaterialTheme.typography.bodySmall)
        quoteCardPalette.forEach { (color, name) ->
            Box(
                Modifier
                    .size(24.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(color))
                    .border(
                        width = if (selected == color) 2.dp else 1.dp,
                        color = if (selected == color) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        shape = RoundedCornerShape(12.dp),
                    )
                    .clickable { onSelect(color) },
            )
        }
    }
}

@Composable
private fun BackgroundPicker(
    state: AppState,
    selectedId: String,
    onSelect: (String) -> Unit,
) {
    val backgroundsDir = File(AppDirs.quoteCards, DesktopQuoteCardsStore.BACKGROUNDS_DIR)
    var userFiles by remember { mutableStateOf(backgroundsDir.listFiles()?.filter { it.isFile }.orEmpty().toList()) }
    val all: List<DesktopQuoteBackground> = DesktopQuoteBackgrounds.all
    LazyVerticalGrid(
        columns = GridCells.Fixed(8),
        modifier = Modifier.fillMaxWidth().height(152.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items(all, key = { it.id }) { background ->
            val selected = background.id == selectedId
            Box(
                Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .border(
                        if (selected) 2.dp else 1.dp,
                        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        RoundedCornerShape(9.dp),
                    )
                    .clickable { onSelect(background.id) },
            ) {
                if (background.resource != null) {
                    ResourceImage(
                        background.resource,
                        background.title,
                        Modifier.fillMaxSize(),
                    )
                } else {
                    val colors = background.colors ?: listOf(0xFF3B2A5A.toInt(), 0xFFE9875B.toInt())
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.verticalGradient(listOf(Color(colors[0]), Color(colors[1]))),
                        ),
                    )
                }
            }
        }
        items(userFiles, key = { it.name }) { file ->
            val id = QuoteCard.USER_BACKGROUND_PREFIX + file.name
            val selected = id == selectedId
            val bitmap = remember(file.path, file.lastModified()) { decodeImage(file.readBytes()) }
            Box(
                Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .border(
                        if (selected) 2.dp else 1.dp,
                        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        RoundedCornerShape(9.dp),
                    )
                    .clickable { onSelect(id) },
                contentAlignment = Alignment.Center,
            ) {
                if (bitmap != null) {
                    Image(bitmap, file.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
                IconButton(
                    onClick = {
                        if (state.quoteCardsStore.deleteUserBackground(id)) {
                            userFiles = backgroundsDir.listFiles()?.filter { it.isFile }.orEmpty().toList()
                            if (selectedId == id) {
                                onSelect(DesktopQuoteBackgrounds.all.firstOrNull()?.id.orEmpty())
                            }
                        } else {
                            state.showMessage("Фон используется в сохранённых фотоцитатах")
                        }
                    },
                    modifier = Modifier.align(Alignment.TopEnd).size(22.dp),
                ) {
                    Icon(
                        Icons.Outlined.Delete,
                        contentDescription = "Удалить фон",
                        tint = Color.White,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
        item(key = "add_user_bg") {
            Box(
                Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(MaterialTheme.colorScheme.secondaryContainer)
                    .clickable {
                        val chooser = JFileChooser().apply {
                            dialogTitle = "Выбрать своё фото для фона"
                            fileFilter = FileNameExtensionFilter("Изображения (PNG, JPG, WEBP)", "png", "jpg", "jpeg", "webp", "bmp")
                        }
                        if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                            val file = chooser.selectedFile
                            runCatching {
                                val bytes = file.readBytes()
                                val ext = file.extension.ifBlank { "jpg" }
                                val id = state.quoteCardsStore.saveUserBackground(bytes, ext)
                                userFiles = backgroundsDir.listFiles()?.filter { it.isFile }.orEmpty().toList()
                                onSelect(id)
                            }.onFailure { state.showMessage("Не удалось добавить фото: ${it.message}") }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.Add, contentDescription = "Своё фото", tint = MaterialTheme.colorScheme.onSecondaryContainer)
            }
        }
    }
}
