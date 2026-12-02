package cn.bin.busic.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add as SymbolAdd
import top.yukonga.miuix.kmp.icon.symbol.Album1 as SymbolAlbum1
import top.yukonga.miuix.kmp.icon.symbol.Back as SymbolBack
import top.yukonga.miuix.kmp.icon.symbol.Clear as SymbolClear
import top.yukonga.miuix.kmp.icon.symbol.Close1 as SymbolClose1
import top.yukonga.miuix.kmp.icon.symbol.CloudFill as SymbolCloudFill
import top.yukonga.miuix.kmp.icon.symbol.Delete as SymbolDelete
import top.yukonga.miuix.kmp.icon.symbol.Favorites as SymbolFavorites
import top.yukonga.miuix.kmp.icon.symbol.FavoritesFill as SymbolFavoritesFill
import top.yukonga.miuix.kmp.icon.symbol.FolderFill as SymbolFolderFill
import top.yukonga.miuix.kmp.icon.symbol.HomeScreen as SymbolHomeScreen
import top.yukonga.miuix.kmp.icon.symbol.More as SymbolMore
import top.yukonga.miuix.kmp.icon.symbol.Music1 as SymbolMusic1
import top.yukonga.miuix.kmp.icon.symbol.Pause as SymbolPause
import top.yukonga.miuix.kmp.icon.symbol.Play as SymbolPlay
import top.yukonga.miuix.kmp.icon.symbol.Playlist as SymbolPlaylist
import top.yukonga.miuix.kmp.icon.symbol.Recent as SymbolRecent
import top.yukonga.miuix.kmp.icon.symbol.Refresh as SymbolRefresh
import top.yukonga.miuix.kmp.icon.symbol.Search as SymbolSearch
import top.yukonga.miuix.kmp.icon.symbol.Settings as SymbolSettings
import top.yukonga.miuix.kmp.icon.symbol.Timer as SymbolTimer
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.toImageVector

object BusicIcons {

    private fun VariableSymbol.asVector(): ImageVector =
        toImageVector(weight = SymbolWeights.Regular, defaultSize = 24.dp)

    val Add: ImageVector by lazy { MiuixIcons.Symbol.SymbolAdd.asVector() }
    val Album: ImageVector by lazy { MiuixIcons.Symbol.SymbolAlbum1.asVector() }
    val Back: ImageVector by lazy { MiuixIcons.Symbol.SymbolBack.asVector() }
    val Clear: ImageVector by lazy { MiuixIcons.Symbol.SymbolClear.asVector() }
    val Close: ImageVector by lazy { MiuixIcons.Symbol.SymbolClose1.asVector() }
    val CloudFill: ImageVector by lazy { MiuixIcons.Symbol.SymbolCloudFill.asVector() }
    val Delete: ImageVector by lazy { MiuixIcons.Symbol.SymbolDelete.asVector() }
    val ExpandMore: ImageVector by lazy {
        icon("ExpandMore") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(6f, 9.2f)
                lineTo(12f, 15.2f)
                lineTo(18f, 9.2f)
            }
        }
    }
    val Favorites: ImageVector by lazy { MiuixIcons.Symbol.SymbolFavorites.asVector() }
    val FavoritesFill: ImageVector by lazy { MiuixIcons.Symbol.SymbolFavoritesFill.asVector() }
    val FolderFill: ImageVector by lazy { MiuixIcons.Symbol.SymbolFolderFill.asVector() }
    val Home: ImageVector by lazy { MiuixIcons.Symbol.SymbolHomeScreen.asVector() }
    val More: ImageVector by lazy { MiuixIcons.Symbol.SymbolMore.asVector() }
    val Music: ImageVector by lazy { MiuixIcons.Symbol.SymbolMusic1.asVector() }
    val Pause: ImageVector by lazy { MiuixIcons.Symbol.SymbolPause.asVector() }
    val Play: ImageVector by lazy { MiuixIcons.Symbol.SymbolPlay.asVector() }
    val Playlist: ImageVector by lazy { MiuixIcons.Symbol.SymbolPlaylist.asVector() }
    val Recent: ImageVector by lazy { MiuixIcons.Symbol.SymbolRecent.asVector() }
    val Refresh: ImageVector by lazy { MiuixIcons.Symbol.SymbolRefresh.asVector() }
    val Search: ImageVector by lazy { MiuixIcons.Symbol.SymbolSearch.asVector() }
    val Settings: ImageVector by lazy { MiuixIcons.Symbol.SymbolSettings.asVector() }
    val Timer: ImageVector by lazy { MiuixIcons.Symbol.SymbolTimer.asVector() }

    val Shuffle: ImageVector by lazy {
        icon("Shuffle") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(16f, 4.5f)
                horizontalLineTo(19.5f)
                verticalLineTo(8f)
                moveTo(4.5f, 18.5f)
                lineTo(19f, 5f)
                moveTo(19.5f, 16f)
                verticalLineTo(19.5f)
                horizontalLineTo(16f)
                moveTo(14.5f, 14.5f)
                lineTo(19f, 19f)
                moveTo(4.5f, 5.5f)
                lineTo(9.5f, 10.2f)
            }
        }
    }

    val RepeatAll: ImageVector by lazy {
        icon("RepeatAll") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(17f, 3.5f)
                lineTo(20f, 6.5f)
                lineTo(17f, 9.5f)
                moveTo(4.5f, 11.5f)
                verticalLineTo(9.5f)
                curveTo(4.5f, 7.8f, 5.9f, 6.5f, 7.5f, 6.5f)
                horizontalLineTo(19.5f)
                moveTo(7f, 20.5f)
                lineTo(4f, 17.5f)
                lineTo(7f, 14.5f)
                moveTo(19.5f, 12.5f)
                verticalLineTo(14.5f)
                curveTo(19.5f, 16.2f, 18.1f, 17.5f, 16.5f, 17.5f)
                horizontalLineTo(4.5f)
            }
        }
    }

    val RepeatOne: ImageVector by lazy {
        icon("RepeatOne") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(17f, 3.5f)
                lineTo(20f, 6.5f)
                lineTo(17f, 9.5f)
                moveTo(4.5f, 11.5f)
                verticalLineTo(9.5f)
                curveTo(4.5f, 7.8f, 5.9f, 6.5f, 7.5f, 6.5f)
                horizontalLineTo(19.5f)
                moveTo(7f, 20.5f)
                lineTo(4f, 17.5f)
                lineTo(7f, 14.5f)
                moveTo(19.5f, 12.5f)
                verticalLineTo(14.5f)
                curveTo(19.5f, 16.2f, 18.1f, 17.5f, 16.5f, 17.5f)
                horizontalLineTo(4.5f)
                moveTo(11.2f, 10.6f)
                lineTo(12.5f, 9.5f)
                verticalLineTo(14.5f)
            }
        }
    }

    val SkipNext: ImageVector by lazy {
        icon("SkipNext") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(6.2f, 17.4f)
                lineTo(14.2f, 12f)
                lineTo(6.2f, 6.6f)
                verticalLineTo(17.4f)
                close()
                moveTo(16f, 6.6f)
                verticalLineTo(17.4f)
                horizontalLineTo(18f)
                verticalLineTo(6.6f)
                close()
            }
        }
    }

    val SkipPrevious: ImageVector by lazy {
        icon("SkipPrevious") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(17.8f, 17.4f)
                lineTo(9.8f, 12f)
                lineTo(17.8f, 6.6f)
                verticalLineTo(17.4f)
                close()
                moveTo(6f, 6.6f)
                verticalLineTo(17.4f)
                horizontalLineTo(8f)
                verticalLineTo(6.6f)
                close()
            }
        }
    }

    val QrCode: ImageVector by lazy {
        icon("QrCode") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4f, 4f)
                horizontalLineTo(10f)
                verticalLineTo(10f)
                horizontalLineTo(4f)
                close()
                moveTo(14f, 4f)
                horizontalLineTo(20f)
                verticalLineTo(10f)
                horizontalLineTo(14f)
                close()
                moveTo(4f, 14f)
                horizontalLineTo(10f)
                verticalLineTo(20f)
                horizontalLineTo(4f)
                close()
                moveTo(14f, 14f)
                horizontalLineTo(17f)
                moveTo(20f, 14f)
                verticalLineTo(20f)
                horizontalLineTo(14f)
                moveTo(17f, 17f)
                horizontalLineTo(20f)
            }
        }
    }

    val Person: ImageVector by lazy {
        icon("Person") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 4.2f)
                curveTo(14.1f, 4.2f, 15.8f, 5.9f, 15.8f, 8f)
                curveTo(15.8f, 10.1f, 14.1f, 11.8f, 12f, 11.8f)
                curveTo(9.9f, 11.8f, 8.2f, 10.1f, 8.2f, 8f)
                curveTo(8.2f, 5.9f, 9.9f, 4.2f, 12f, 4.2f)
                close()
                moveTo(5f, 19.6f)
                curveTo(5.6f, 16.4f, 8.4f, 14.5f, 12f, 14.5f)
                curveTo(15.6f, 14.5f, 18.4f, 16.4f, 19f, 19.6f)
            }
        }
    }

    val Lyrics: ImageVector by lazy {
        icon("Lyrics") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4.5f, 6.2f)
                horizontalLineTo(19.5f)
                moveTo(4.5f, 11.2f)
                horizontalLineTo(15.5f)
                moveTo(4.5f, 16.2f)
                horizontalLineTo(11.5f)
                moveTo(16.5f, 18.5f)
                verticalLineTo(12.2f)
                lineTo(20f, 11.2f)
                moveTo(15.1f, 18.5f)
                curveTo(15.1f, 19.3f, 15.7f, 19.9f, 16.5f, 19.9f)
                curveTo(17.3f, 19.9f, 17.9f, 19.3f, 17.9f, 18.5f)
                curveTo(17.9f, 17.7f, 17.3f, 17.1f, 16.5f, 17.1f)
                curveTo(15.7f, 17.1f, 15.1f, 17.7f, 15.1f, 18.5f)
                close()
            }
        }
    }

    val Translate: ImageVector by lazy {
        icon("Translate") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4.5f, 6.5f)
                horizontalLineTo(13.5f)
                moveTo(9f, 4.2f)
                verticalLineTo(6.5f)
                moveTo(11.8f, 6.5f)
                curveTo(11.1f, 10.2f, 8.8f, 13.1f, 5.2f, 15f)
                moveTo(6.8f, 9.5f)
                curveTo(8.1f, 11.5f, 9.9f, 13.3f, 12.2f, 14.5f)
                moveTo(13.5f, 19.5f)
                lineTo(16.8f, 11.2f)
                lineTo(20.1f, 19.5f)
                moveTo(14.7f, 16.8f)
                horizontalLineTo(18.9f)
            }
        }
    }

    val Copy: ImageVector by lazy {
        icon("Copy") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(9.5f, 9.5f)
                horizontalLineTo(18.5f)
                curveTo(19.3f, 9.5f, 20f, 10.2f, 20f, 11f)
                verticalLineTo(18.5f)
                curveTo(20f, 19.3f, 19.3f, 20f, 18.5f, 20f)
                horizontalLineTo(9.5f)
                curveTo(8.7f, 20f, 8f, 19.3f, 8f, 18.5f)
                verticalLineTo(11f)
                curveTo(8f, 10.2f, 8.7f, 9.5f, 9.5f, 9.5f)
                close()
                moveTo(16f, 9.5f)
                verticalLineTo(5.8f)
                curveTo(16f, 5f, 15.3f, 4.3f, 14.5f, 4.3f)
                horizontalLineTo(5.8f)
                curveTo(5f, 4.3f, 4.3f, 5f, 4.3f, 5.8f)
                verticalLineTo(14.5f)
                curveTo(4.3f, 15.3f, 5f, 16f, 5.8f, 16f)
                horizontalLineTo(8f)
            }
        }
    }

    val Tune: ImageVector by lazy {
        icon("Tune") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4.5f, 7f)
                horizontalLineTo(9.5f)
                moveTo(13.5f, 7f)
                horizontalLineTo(19.5f)
                moveTo(11.5f, 5f)
                verticalLineTo(9f)
                moveTo(4.5f, 12f)
                horizontalLineTo(14.5f)
                moveTo(18.5f, 12f)
                horizontalLineTo(19.5f)
                moveTo(16.5f, 10f)
                verticalLineTo(14f)
                moveTo(4.5f, 17f)
                horizontalLineTo(7.5f)
                moveTo(11.5f, 17f)
                horizontalLineTo(19.5f)
                moveTo(9.5f, 15f)
                verticalLineTo(19f)
            }
        }
    }

    val StemMix: ImageVector by lazy {
        icon("StemMix") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                // Split stem wave / vocal-accompaniment fader glyph
                moveTo(6.5f, 4.5f)
                verticalLineTo(19.5f)
                moveTo(12f, 4.5f)
                verticalLineTo(19.5f)
                moveTo(17.5f, 4.5f)
                verticalLineTo(19.5f)
                moveTo(4.5f, 9f)
                horizontalLineTo(8.5f)
                moveTo(10f, 15f)
                horizontalLineTo(14f)
                moveTo(15.5f, 10.5f)
                horizontalLineTo(19.5f)
            }
        }
    }

    val Bluetooth: ImageVector by lazy {
        icon("Bluetooth") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(7.2f, 7.2f)
                lineTo(16.8f, 16.2f)
                lineTo(12f, 20.4f)
                verticalLineTo(3.6f)
                lineTo(16.8f, 7.8f)
                lineTo(7.2f, 16.8f)
            }
        }
    }

    val Check: ImageVector by lazy {
        icon("Check") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.3f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(5.5f, 12.4f)
                lineTo(10.1f, 17f)
                lineTo(18.8f, 7.5f)
            }
        }
    }

    private fun icon(
        name: String,
        block: ImageVector.Builder.() -> Unit
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply(block).build()
}
