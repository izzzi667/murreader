package com.reader.app.ui

import androidx.annotation.DrawableRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.Toc
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.ViewWeek
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.painterResource
import com.reader.app.R

/** Пара «обычная иконка / кошачья иконка» для одного действия интерфейса. */
data class AppIconSpec(
    val vector: ImageVector,
    /** Кошачья PNG-маска; null — иконка всегда остаётся обычной (Material). */
    @DrawableRes val catRes: Int? = null,
)

/** Включена ли кошачья тема иконок (см. настройку «Тема иконок»). */
val LocalCatIcons = staticCompositionLocalOf { false }

/**
 * Все значки приложения. В кошачьей теме вместо стандартной векторной иконки
 * рисуется полноцветный мультяшный кот в собственной тёплой палитре; tint для
 * кошачьих PNG не применяется (сохраняется только его прозрачность).
 */
object MurIcons {
    val Search = AppIconSpec(Icons.Filled.Search, R.drawable.ic_cat_search)
    val Close = AppIconSpec(Icons.Filled.Close, R.drawable.ic_cat_close)
    val Check = AppIconSpec(Icons.Filled.Check, R.drawable.ic_cat_check)
    val Delete = AppIconSpec(Icons.Filled.Delete, R.drawable.ic_cat_delete)
    val MenuBook = AppIconSpec(Icons.AutoMirrored.Filled.MenuBook, R.drawable.ic_cat_book)
    val Bookmark = AppIconSpec(Icons.Filled.Bookmark, R.drawable.ic_cat_bookmark)
    val BookmarkBorder = AppIconSpec(Icons.Filled.BookmarkBorder, R.drawable.ic_cat_bookmark_border)
    val Share = AppIconSpec(Icons.Filled.Share, R.drawable.ic_cat_share)
    val MoreVert = AppIconSpec(Icons.Filled.MoreVert, R.drawable.ic_cat_more_vert)
    val Edit = AppIconSpec(Icons.Filled.Edit, R.drawable.ic_cat_edit)
    val ContentCopy = AppIconSpec(Icons.Filled.ContentCopy, R.drawable.ic_cat_copy)
    val Add = AppIconSpec(Icons.Filled.Add, R.drawable.ic_cat_add)
    val Cloud = AppIconSpec(Icons.Filled.Cloud, R.drawable.ic_cat_cloud)
    val Sort = AppIconSpec(Icons.AutoMirrored.Filled.Sort, R.drawable.ic_cat_sort)
    val VisibilityOff = AppIconSpec(Icons.Filled.VisibilityOff, R.drawable.ic_cat_visibility_off)
    val Visibility = AppIconSpec(Icons.Filled.Visibility, R.drawable.ic_cat_visibility)
    val Settings = AppIconSpec(Icons.Filled.Settings, R.drawable.ic_cat_settings)
    /** Обычный крестик для заголовка настроек: кошачий там выглядит неуместно. */
    val ClosePlain = AppIconSpec(Icons.Filled.Close)
    val RecordVoiceOver = AppIconSpec(Icons.Filled.RecordVoiceOver, R.drawable.ic_cat_record_voice_over)
    val FormatQuote = AppIconSpec(Icons.Filled.FormatQuote, R.drawable.ic_cat_format_quote)
    val ChevronRight = AppIconSpec(Icons.Filled.ChevronRight, R.drawable.ic_cat_chevron_right)
    val ViewWeek = AppIconSpec(Icons.Filled.ViewWeek, R.drawable.ic_cat_view_week)
    val Stop = AppIconSpec(Icons.Filled.Stop, R.drawable.ic_cat_stop)
    val SkipPrevious = AppIconSpec(Icons.Filled.SkipPrevious, R.drawable.ic_cat_skip_previous)
    val SkipNext = AppIconSpec(Icons.Filled.SkipNext, R.drawable.ic_cat_skip_next)
    val Refresh = AppIconSpec(Icons.Filled.Refresh, R.drawable.ic_cat_refresh)
    val PlayArrow = AppIconSpec(Icons.Filled.PlayArrow, R.drawable.ic_cat_play_arrow)
    val Pause = AppIconSpec(Icons.Filled.Pause, R.drawable.ic_cat_pause)
    val Home = AppIconSpec(Icons.Filled.Home, R.drawable.ic_cat_home)
    val GridView = AppIconSpec(Icons.Filled.GridView, R.drawable.ic_cat_grid_view)
    val FolderOpen = AppIconSpec(Icons.Filled.FolderOpen, R.drawable.ic_cat_folder_open)
    val EditNote = AppIconSpec(Icons.Filled.EditNote, R.drawable.ic_cat_edit_note)
    val Description = AppIconSpec(Icons.Filled.Description, R.drawable.ic_cat_description)
    val Download = AppIconSpec(Icons.Filled.FileDownload)
    val CloudSync = AppIconSpec(Icons.Filled.CloudSync, R.drawable.ic_cat_cloud_sync)
    val Brightness6 = AppIconSpec(Icons.Filled.Brightness6, R.drawable.ic_cat_brightness)
    val ViewList = AppIconSpec(Icons.AutoMirrored.Filled.ViewList, R.drawable.ic_cat_view_list)
    val Toc = AppIconSpec(Icons.AutoMirrored.Filled.Toc, R.drawable.ic_cat_toc)
    val ArrowBack = AppIconSpec(Icons.AutoMirrored.Filled.ArrowBack, R.drawable.ic_cat_arrow_back)
    val Translate = AppIconSpec(Icons.Filled.Translate, R.drawable.ic_cat_translate)
    val Favorite = AppIconSpec(Icons.Filled.Favorite)
    val FavoriteBorder = AppIconSpec(Icons.Filled.FavoriteBorder)
    val Person = AppIconSpec(Icons.Filled.Person, R.drawable.ic_cat_author)
    val Photo = AppIconSpec(Icons.Filled.Image)
    val Crop = AppIconSpec(Icons.Filled.Crop)
    val Timer = AppIconSpec(Icons.Filled.Timer, R.drawable.ic_cat_timer)
    val Progress = AppIconSpec(Icons.Filled.Star, R.drawable.ic_cat_progress)
}

@Composable
fun AppIcon(
    icon: AppIconSpec,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    val catRes = icon.catRes
    if (LocalCatIcons.current && catRes != null) {
        // Полноцветные PNG лежат в drawable-nodpi и имеют собственный размер 256 px:
        // без ограничения Icon берёт его как dp и на планшете коты раздуваются.
        // Для деталей рисунка оставляем 28 dp; явный
        // Modifier.size(...) у вызывающего кода имеет приоритет. Цвет не
        // перекрашиваем, иначе теряется вся палитра кота; alpha из tint сохраняем.
        Icon(
            painter = painterResource(catRes),
            contentDescription = contentDescription,
            modifier = modifier
                .size(28.dp)
                .alpha(tint.alpha),
            tint = Color.Unspecified,
        )
    } else {
        Icon(
            imageVector = icon.vector,
            contentDescription = contentDescription,
            modifier = modifier,
            tint = tint,
        )
    }
}
