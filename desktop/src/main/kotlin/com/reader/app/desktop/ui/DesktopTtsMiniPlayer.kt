package com.reader.app.desktop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.reader.app.data.ReaderSettings

/** Компактный плеер озвучки на главном экране, пока читалка закрыта. */
@Composable
internal fun DesktopTtsMiniPlayer(
    player: DesktopTtsPlayer,
    settings: ReaderSettings,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.widthIn(max = 680.dp).fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        tonalElevation = 6.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            IconButton(onClick = { player.previousChapter(settings) }) {
                Icon(Icons.Filled.SkipPrevious, contentDescription = "Предыдущая глава")
            }
            IconButton(onClick = { if (player.playing) player.pause() else player.resume() }) {
                Icon(
                    if (player.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = if (player.playing) "Пауза" else "Продолжить",
                )
            }
            IconButton(onClick = { player.stop() }) {
                Icon(Icons.Filled.Stop, contentDescription = "Остановить озвучку")
            }
            IconButton(onClick = { player.nextChapter(settings) }) {
                Icon(Icons.Filled.SkipNext, contentDescription = "Следующая глава")
            }
            Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                Text(
                    "Озвучка",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                Text(
                    player.segment?.text ?: "…",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }
    }
}
