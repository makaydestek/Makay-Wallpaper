package com.makay.wallpaper.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.makay.wallpaper.core.WallpaperController
import com.makay.wallpaper.core.WallpaperPreview
import com.makay.wallpaper.data.AlbumRepository
import com.makay.wallpaper.data.WallpaperSettingsRepository
import com.makay.wallpaper.domain.model.Album
import com.makay.wallpaper.domain.model.WallpaperImage
import com.makay.wallpaper.util.LanguageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Telefon ekranında görünen fotoğrafın «bilgileri» modeli:
 * albüm, adet, eklendiği tarih, gösterim, kırpma ve cihaz renkleri.
 * Görsel metadatası (çözünürlük, boyut, EXIF, konum) arka planda
 * [com.makay.wallpaper.core.WallpaperPreview.ImageMetadata] ile gelir.
 */
data class WallpaperDetailsLive(
    val image: WallpaperImage,
    val album: Album,
    val albumIndex: Int,
    val albumImageCount: Int,
    val addedLabel: String?,
    val rotationDegrees: Int,
    val hasCrop: Boolean,
    val cropLabel: String?,
    val brightness: Float,
    val blurRadius: Float,
    val isShownOnDevice: Boolean,
    /** Seçici (pick) URI'leri geri yazılamaz; araç işlemleri devre dışı kalır. */
    val isEditable: Boolean
) {
    val detailsKey: String get() = image.detailsKey
}

fun buildWallpaperDetailsLive(
    context: Context,
    album: Album,
    image: WallpaperImage
): WallpaperDetailsLive {
    val settings = WallpaperSettingsRepository.getInstance(context)
    val repo = AlbumRepository.getInstance(context)
    val index = album.images.indexOfFirst { it.uri == image.uri }.coerceAtLeast(0)
    val crop = image.cropRectNormalized()
    val isFullCrop = crop.left <= 0.001f && crop.top <= 0.001f &&
        crop.right >= 0.999f && crop.bottom >= 0.999f
    val currentUri = WallpaperController.currentImage(context)?.uri
    return WallpaperDetailsLive(
        image = image,
        album = album,
        albumIndex = index,
        albumImageCount = album.images.size,
        addedLabel = image.addedAt.takeIf { it > 0L }?.let {
            SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(it))
        },
        rotationDegrees = image.rotationDegrees,
        hasCrop = !isFullCrop,
        cropLabel = if (isFullCrop) null else {
            listOf(crop.left, crop.top, crop.right, crop.bottom)
                .joinToString(", ") { "${(it * 100f).toInt()}%" }
        },
        brightness = settings.imageBrightness(image.detailsKey),
        blurRadius = settings.imageBlur(image.detailsKey),
        isShownOnDevice = currentUri == image.uri,
        isEditable = repo.isWritableImagePath(image.uri)
    )
}

/**
 * Görsel bitmap'ini arka planda üretir. [keys] değişince yeniden çizilir;
 * [WallpaperPreview.applyPhoneOp] araç önbelleği değişince (döndür / aydınlık /
 * bulanıklık) bir sayaç anahtar olarak verilerek yenileme istenebilir.
 */
@Composable
fun rememberWallpaperPreview(
    image: WallpaperImage,
    render: () -> Bitmap?,
    vararg keys: Any?
): ImageBitmap? {
    var result by remember(image.detailsKey, *keys) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(image.detailsKey, *keys) {
        result = withContext(Dispatchers.Default) {
            runCatching { render()?.asImageBitmap() }.getOrNull()
        }
    }
    return result
}

/** Görsel metadatası (boyut, EXIF, konum) — IO'da yüklenir. */
@Composable
fun rememberImageMetadata(uri: String?, vararg keys: Any?): WallpaperPreview.ImageMetadata? {
    val context = LocalContext.current
    var result by remember(uri, *keys) { mutableStateOf<WallpaperPreview.ImageMetadata?>(null) }
    LaunchedEffect(uri, *keys) {
        result = uri?.let { WallpaperPreview.loadMetadata(context, it) }
    }
    return result
}

/** «Telefon ekranı» mockup'ı için ekran en-boy oranı — döndürmede kendini yeniler. */
@Composable
fun rememberPhoneScreenAspect(): Float {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(configuration.orientation, configuration.screenWidthDp) {
        WallpaperPreview.screenAspect(context)
    }
}

/** Bilgi satırlarının etiketleri (TR/EN) — hem kart hem tam ekran kullanır. */
internal object DetailsStrings {
    fun title(context: Context) = LanguageManager.t("Fotoğraf bilgileri", "Photo details", context)
    fun resolution(context: Context) = LanguageManager.t("Çözünürlük", "Resolution", context)
    fun size(context: Context) = LanguageManager.t("Dosya boyutu", "File size", context)
    fun date(context: Context) = LanguageManager.t("Tarih", "Date", context)
    fun album(context: Context) = LanguageManager.t("Albüm", "Album", context)
    fun count(context: Context) = LanguageManager.t("Adet", "Count", context)
    fun location(context: Context) = LanguageManager.t("Konum", "Location", context)
    fun camera(context: Context) = LanguageManager.t("Kamera", "Camera", context)
    fun exif(context: Context) = LanguageManager.t("EXIF", "EXIF", context)
    fun colors(context: Context) = LanguageManager.t("Cihaz renkleri", "Device colors", context)
    fun rotation(context: Context) = LanguageManager.t("Döndürme", "Rotation", context)
    fun crop(context: Context) = LanguageManager.t("Kırpma", "Crop", context)
    fun shown(context: Context) = LanguageManager.t("Gösterim", "Shown", context)
    fun favorite(context: Context) = LanguageManager.t("Favori", "Favorite", context)
    fun format(context: Context) = LanguageManager.t("Format", "Format", context)
    fun onPhone(context: Context) = LanguageManager.t("Telefon ekranında", "On phone screen", context)
    fun notWritable(context: Context) = LanguageManager.t(
        "Bu fotoğraf seçici ile eklendi; döndürme/kırpma doğrudan kaydedilemez.",
        "Added via the picker; rotation/crop cannot be saved directly.",
        context
    )
    fun tapForDetails(context: Context) = LanguageManager.t(
        "Bilgiler için dokun",
        "Tap for details",
        context
    )
    fun changeAlbum(context: Context) =
        LanguageManager.t("Albüm değiştir", "Change album", context)
}
