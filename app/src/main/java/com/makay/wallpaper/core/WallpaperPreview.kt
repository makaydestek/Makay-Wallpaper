package com.makay.wallpaper.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.RectF
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.makay.wallpaper.data.WallpaperSettingsRepository
import com.makay.wallpaper.domain.model.Album
import com.makay.wallpaper.domain.model.ImageEffects
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * «Telefon ekranı» — uygulama içi canlı önizleme, araç işlemleri ve fotoğraf bilgileri.
 *
 * Felsefe (Wallpaper Changer Pro): duvar kağıdı seçimi uygulama içinde yapılır; kullanıcı
 * cihaz ekranını birebir taklit eden bir önizlemede seçtiği fotoğrafı görür. Önizleme
 * [WallpaperApplier] ile AYNI hattı kullanır (kırp → döndür → oran → efektler), ancak
 * yalnızca bellekte çalışır: seçici URI'leri geri yazmaz, geçici dosya bırakmaz.
 */
object WallpaperPreview {

    /** Önizleme çözünürlüğü: yüksek yoğunluklu ekranlarda net, bellekte hafif. */
    const val PREVIEW_MAX_LONG_SIDE = 1440

    /** Döndür / aydınlık / bulanıklık araç önbelleği — boyut korunur (LRU). */
    private const val OP_CACHE_CAPACITY = 4
    private val opCache = object : LinkedHashMap<String, Bitmap>(OP_CACHE_CAPACITY, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?): Boolean {
            if (size <= OP_CACHE_CAPACITY) return false
            eldest?.value?.takeIf { !it.isRecycled }?.recycle()
            return true
        }
    }
    private val opLock = Any()

    // ---------------------------------------------------------------------
    // Çizim hattı
    // ---------------------------------------------------------------------

    /**
     * Cihaz ekranında görünecek bitmap. Döndürme/kırpma albüm kaydından gelir;
     * araç önbelleği daha yeni bir hâl ürettiyse (döndür, aydınlık, bulanıklık) o gösterilir.
     */
    fun phoneBitmap(
        context: Context,
        uri: String,
        rotationDegrees: Int,
        crop: RectF,
        targetSize: Pair<Int, Int> = devicePreviewSize(context)
    ): Bitmap? {
        opCached(uri, rotationDegrees, targetSize)?.let { return it }

        val fit = WallpaperSettingsRepository.getInstance(context).displayFit.value
            .copy(autoRotateDimsForLandscape = false)
        val effects = WallpaperSettingsRepository.getInstance(context).effects.value
        return WallpaperApplier.prepareForDisplay(
            context = context,
            uri = Uri.parse(uri),
            crop = normalize(crop),
            fit = fit,
            rotationDegrees = normalizeRotation(rotationDegrees),
            targetSize = targetSize,
            effectsOverride = effects
        )
    }

    /**
     * Bilgi sayfası önizlemesi: tüm görsel (kırpma dâhil) — döndürülmüş, ≤2048 px,
     * kırpma alanı dışı hafif karartılır; telefonda hangi bölümün görüneceği belirgin olur.
     */
    fun renderDisplay(
        context: Context,
        uri: String,
        rotationDegrees: Int,
        crop: RectF,
        maxSide: Int = 2048
    ): Bitmap? = runCatching {
        val source = decodeForOp(context, uri, maxSide) ?: return null
        val rotation = normalizeRotation(rotationDegrees)
        val rotated = if (rotation != 0) {
            Bitmap.createBitmap(
                source, 0, 0, source.width, source.height,
                Matrix().apply { postRotate(rotation.toFloat()) }, true
            )
        } else {
            source
        }
        val cropNormalized = normalize(crop)
        val output = Bitmap.createBitmap(rotated.width, rotated.height, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(output)
        canvas.drawBitmap(rotated, 0f, 0f, null)
        if (cropNormalized != RectF(0f, 0f, 1f, 1f)) {
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            paint.color = android.graphics.Color.argb(150, 0, 0, 0)
            val l = cropNormalized.left * output.width
            val t = cropNormalized.top * output.height
            val r = cropNormalized.right * output.width
            val b = cropNormalized.bottom * output.height
            canvas.drawRect(0f, 0f, output.width.toFloat(), t, paint)
            canvas.drawRect(0f, b, output.width.toFloat(), output.height.toFloat(), paint)
            canvas.drawRect(0f, t, l, b, paint)
            canvas.drawRect(r, t, output.width.toFloat(), b, paint)
            paint.color = android.graphics.Color.WHITE
            paint.style = android.graphics.Paint.Style.STROKE
            paint.strokeWidth = (output.width / 400f).coerceAtLeast(2f)
            canvas.drawRect(l, t, r, b, paint)
        }
        recycleUnlessSource(rotated, source, output)
        output
    }.getOrNull()

    /** Araç önizlemesi (mimari simetrik): döndür / aydınlık / bulanıklık → ekran boyutu. */
    fun applyPhoneOp(
        context: Context,
        uri: String,
        rotationDegrees: Int,
        brightness: Float,
        blurRadius: Float,
        targetSize: Pair<Int, Int> = devicePreviewSize(context)
    ): Boolean = runCatching {
        if (brightness == 0f && blurRadius <= 0.01f) return false
        val source = decodeForOp(context, uri) ?: return false
        val normalizedRotation = normalizeRotation(rotationDegrees)
        val rotated = if (normalizedRotation != 0) {
            Bitmap.createBitmap(
                source, 0, 0, source.width, source.height,
                Matrix().apply { postRotate(normalizedRotation.toFloat()) }, true
            )
        } else {
            source
        }
        val fit = WallpaperSettingsRepository.getInstance(context).displayFit.value
        val scaled = WallpaperApplier.scaleToExact(
            rotated, targetSize.first, targetSize.second, mode = fit.fitMode,
            letterboxColor = fit.letterboxColor
        )
        val output = ImageEffectsProcessor.apply(
            scaled,
            ImageEffects(
                brightness = brightness.coerceIn(-0.5f, 0.5f),
                blurRadius = blurRadius.coerceIn(0f, 25f)
            )
        )
        val key = opKey(uri, normalizedRotation, targetSize)
        var stale: List<Bitmap> = emptyList()
        synchronized(opLock) {
            stale = opCache.keys
                .filter { it.startsWith(staleOpPrefix(uri)) && it != key }
                .mapNotNull { opCache.remove(it) }
            opCache.remove(key)?.let { stale = stale + it }
            opCache[key] = output
        }
        stale.filter { !it.isRecycled }.forEach { it.recycle() }
        recycleUnlessSource(rotated, source, output)
        recycleUnlessSource(scaled, source, output)
        recycleUnlessSource(output, source, rotated)
        true
    }.getOrDefault(false)

    private fun staleOpPrefix(uri: String): String = "op:${uri.hashCode()}|$uri|"

    private fun opCached(
        uri: String,
        rotationDegrees: Int,
        targetSize: Pair<Int, Int>
    ): Bitmap? {
        val key = opKey(uri, normalizeRotation(rotationDegrees), targetSize)
        return synchronized(opLock) { opCache[key]?.takeIf { !it.isRecycled } }
    }

    private fun recycleUnlessSource(bitmap: Bitmap?, vararg kindred: Bitmap?) {
        if (bitmap == null) return
        if (kindred.any { it === bitmap }) return
        if (!bitmap.isRecycled) bitmap.recycle()
    }

    private fun opKey(uri: String, rotation: Int, size: Pair<Int, Int>): String =
        "${staleOpPrefix(uri)}${normalizeRotation(rotation)}|${size.first}x${size.second}"

    private fun normalizeRotation(degrees: Int): Int {
        val m = degrees % 360
        return if (m < 0) m + 360 else m
    }

    private fun normalize(crop: RectF): RectF {
        val l = crop.left.coerceIn(0f, 1f)
        val t = crop.top.coerceIn(0f, 1f)
        val r = crop.right.coerceIn(0f, 1f).coerceAtLeast(l + 0.01f)
        val b = crop.bottom.coerceIn(0f, 1f).coerceAtLeast(t + 0.01f)
        return RectF(l, t, r, b)
    }

    /**
     * Önizleme hedefi: gerçek ekran oranı; bellek için uzun kenar sınırlı.
     * ([WallpaperApplier] statik uygulamada tam ekran boyutunu kullanır.)
     */
    fun devicePreviewSize(context: Context): Pair<Int, Int> {
        val fit = WallpaperSettingsRepository.getInstance(context).displayFit.value
        val (w, h) = WallpaperApplier.resolveTargetSize(context, fit)
        val longest = max(w, h).coerceAtLeast(1)
        if (longest <= PREVIEW_MAX_LONG_SIDE) return w to h
        val factor = PREVIEW_MAX_LONG_SIDE.toFloat() / longest
        return (w * factor).roundToInt().coerceAtLeast(1) to
            (h * factor).roundToInt().coerceAtLeast(1)
    }

    /** Telefon mockup çerçevesi için ekran en-boy oranı (genişlik / yükseklik). */
    fun screenAspect(context: Context): Float {
        val (w, h) = WallpaperApplier.deviceScreenSize(context)
        if (w <= 0 || h <= 0) return 9f / 20f
        return w.toFloat() / h.toFloat()
    }

    /** Araç işlemleri için çözünürlük (varsayılan ≤ 2880 px örnekleme). */
    private fun decodeForOp(
        context: Context,
        uriString: String,
        maxSide: Int = 2880
    ): Bitmap? = runCatching {
        val uri = Uri.parse(uriString)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        openStream(context, uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        val longest = max(bounds.outWidth, bounds.outHeight)
        while (longest / sample > maxSide) sample *= 2
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        openStream(context, uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    }.getOrNull()

    private fun openStream(context: Context, uri: Uri): java.io.InputStream? {
        runCatching { context.contentResolver.openInputStream(uri) }.getOrNull()?.let { return it }
        val path = when {
            uri.scheme.equals("file", ignoreCase = true) -> uri.path
            uri.scheme.isNullOrBlank() -> uri.toString()
            else -> null
        }
        if (!path.isNullOrBlank()) {
            return runCatching { java.io.FileInputStream(File(path)) }.getOrNull()
        }
        return null
    }

    // ---------------------------------------------------------------------
    // Fotoğraf bilgileri (Wallpaper Changer «resim hakkında bilgiler»)
    // ---------------------------------------------------------------------

    data class ImageMetadata(
        val width: Int,
        val height: Int,
        val byteSize: Long? = null,
        val lastModified: Long? = null,
        val displayName: String? = null,
        val mimeType: String? = null,
        val captureDate: Long? = null,
        val make: String? = null,
        val model: String? = null,
        val focalLength: String? = null,
        val exposure: String? = null,
        val iso: String? = null,
        val aperture: String? = null,
        val location: String? = null
    ) {
        val isLandscape: Boolean get() = width > height

        /** Kamera satırı (üretici + model) — bilinmiyorsa null. */
        val cameraLabel: String?
            get() {
                val maker = make?.trim()?.takeIf { it.isNotEmpty() }
                val modelName = model?.trim()?.takeIf { it.isNotEmpty() }
                return when {
                    maker != null && modelName != null && !modelName.startsWith(maker) ->
                        "$maker $modelName"
                    !modelName.isNullOrEmpty() -> modelName
                    else -> maker
                }
            }
    }

    private val metadataCache = HashMap<String, ImageMetadata>()
    private val metadataLock = Any()

    suspend fun loadMetadata(context: Context, uriString: String): ImageMetadata {
        synchronized(metadataLock) { metadataCache[uriString] }?.let { return it }
        val meta = withContext(Dispatchers.IO) { readMetadata(context, uriString) }
        synchronized(metadataLock) {
            if (metadataCache.size > 256) metadataCache.clear()
            metadataCache[uriString] = meta
        }
        return meta
    }

    suspend fun loadAlbumMetadata(context: Context, album: Album): List<ImageMetadata> =
        withContext(Dispatchers.IO) { album.images.map { loadMetadata(context, it.uri) } }

    private fun readMetadata(context: Context, uriString: String): ImageMetadata {
        val uri = runCatching { Uri.parse(uriString) }.getOrNull()
            ?: return ImageMetadata(width = 0, height = 0)

        var displayName: String? = null
        var lastModified: Long? = null
        var byteSize: Long? = null
        var mimeType: String? = null

        runCatching {
            if (uri.scheme?.equals("content", ignoreCase = true) == true) {
                val projection = arrayOf(
                    android.provider.OpenableColumns.DISPLAY_NAME,
                    android.provider.MediaStore.MediaColumns.DATE_MODIFIED,
                    android.provider.OpenableColumns.SIZE,
                    "mime_type"
                )
                context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        displayName = cursor.getString(0)
                        runCatching { cursor.getLong(1) }.getOrNull()
                            ?.takeIf { it > 0L }?.let { lastModified = it }
                        val modified = runCatching { cursor.getLong(2) }.getOrNull()
                        if (lastModified == null && modified != null && modified > 0L) {
                            lastModified = if (modified < 1_000_000_000L) modified * 1000L else modified
                        }
                        byteSize = runCatching { cursor.getLong(3) }.getOrNull()?.takeIf { it > 0L }
                        mimeType = cursor.getString(4)
                    }
                }
            }
        }

        var width = 0
        var height = 0
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeStream(input, null, bounds)
                width = bounds.outWidth
                height = bounds.outHeight
                mimeType = mimeType ?: bounds.outMimeType
            }
        }

        var captureDate: Long? = null
        var make: String? = null
        var model: String? = null
        var focalLength: String? = null
        var exposure: String? = null
        var iso: String? = null
        var aperture: String? = null
        var location: String? = null

        runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val exif = ExifInterface(input)
                make = exif.getAttribute(ExifInterface.TAG_MAKE)
                model = exif.getAttribute(ExifInterface.TAG_MODEL)
                focalLength = formatFocalLength(exif.getAttribute(ExifInterface.TAG_FOCAL_LENGTH))
                exposure = formatExposure(exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME))
                // Eski cihazlar TAG_ISO_SPEED_RATINGS, yeniler TAG_PHOTOGRAPHIC_SENSITIVITY yazar
                iso = exif.getAttribute("ISOSpeedRatings")
                    ?: exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)
                aperture = formatAperture(exif.getAttribute(ExifInterface.TAG_F_NUMBER))
                if (width <= 0 || height <= 0) {
                    width = exif.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, 0)
                    height = exif.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, 0)
                }
                captureDate = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                    ?.let { SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).parse(it)?.time }
                    ?.takeIf { it > 0L }
                location = runCatching {
                    exif.latLong?.let {
                        "${DecimalFormat("0.000000").format(it[0])}, " +
                            "${DecimalFormat("0.000000").format(it[1])}"
                    }
                }.getOrNull()
            }
        }

        if (uri.scheme?.equals("file", ignoreCase = true) == true) {
            val file = uri.path?.let { File(it) }
            if (file != null && file.isFile) {
                if (byteSize == null) byteSize = file.length()
                if (lastModified == null) lastModified = file.lastModified()
            }
        }

        return ImageMetadata(
            width = width,
            height = height,
            byteSize = byteSize,
            lastModified = lastModified,
            displayName = displayName ?: uri.lastPathSegment,
            mimeType = mimeType,
            captureDate = captureDate,
            make = make,
            model = model,
            focalLength = focalLength,
            exposure = exposure,
            iso = iso,
            aperture = aperture,
            location = location
        )
    }

    // ---------------------------------------------------------------------
    // Biçimlendirme
    // ---------------------------------------------------------------------

    fun formatBytes(bytes: Long?): String? = bytes?.takeIf { it > 0 }?.let { value ->
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var scaled = value.toDouble()
        var unit = 0
        while (scaled >= 1024.0 && unit < units.lastIndex) {
            scaled /= 1024.0
            unit++
        }
        if (unit == 0) "$value B" else String.format(Locale.US, "%.1f %s", scaled, units[unit])
    }

    fun formatTimestamp(millis: Long?): String? = millis?.takeIf { it > 0 }?.let { value ->
        SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(value))
    }

    private fun formatExposure(raw: String?): String? {
        val text = raw?.trim()?.takeIf { Regex("""^\d+(\.\d+)?/\d+(\.\d+)?$""").matches(it) }
        val parts = text?.split('/')
        if (parts == null || parts.size < 2) return raw?.trim()?.takeIf { it.isNotEmpty() }
        val num = parts[0].toDoubleOrNull() ?: return raw
        val den = parts[1].toDoubleOrNull()?.takeIf { it != 0.0 } ?: return raw
        val seconds = num / den
        if (seconds <= 0.0) return raw
        return if (seconds >= 1.0) {
            String.format(Locale.US, "%.0f s", seconds)
        } else {
            "1/${String.format(Locale.US, "%.0f", (1.0 / seconds)).trimEnd('0').trimEnd('.')} s"
        }
    }

    private fun formatAperture(raw: String?): String? =
        raw?.trim()?.toDoubleOrNull()?.takeIf { it > 0.0 }
            ?.let { String.format(Locale.US, "ƒ/%.1f", it) }
            ?: raw?.trim()?.takeIf { it.isNotEmpty() }

    private fun formatFocalLength(raw: String?): String? {
        val parts = raw?.split('/') ?: return raw?.trim()?.takeIf { it.isNotEmpty() }
        if (parts.size != 2) return raw?.trim()
        val numerator = parts[0].toDoubleOrNull() ?: return raw?.trim()
        val denominator = parts[1].toDoubleOrNull()?.takeIf { it != 0.0 } ?: return raw?.trim()
        val mm = numerator / denominator
        if (mm <= 0.0) return raw?.trim()
        return "${String.format(Locale.US, "%.1f", mm).trimEnd('0').trimEnd('.')} mm"
    }
}
