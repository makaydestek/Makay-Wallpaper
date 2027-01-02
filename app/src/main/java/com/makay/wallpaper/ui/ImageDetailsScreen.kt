package com.makay.wallpaper.ui

import android.widget.Toast
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.Image
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.makay.wallpaper.core.WallpaperController
import com.makay.wallpaper.core.WallpaperPreview
import com.makay.wallpaper.data.AlbumRepository
import com.makay.wallpaper.data.WallpaperSettingsRepository
import com.makay.wallpaper.domain.model.Album
import com.makay.wallpaper.domain.model.DisplayFitSettings
import com.makay.wallpaper.domain.model.ImageEffects
import com.makay.wallpaper.domain.model.WallpaperImage
import com.makay.wallpaper.util.LanguageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * «Fotoğraf bilgileri» — telefon ekranındaki fotoğrafa tıklanınca açılır.
 *
 * Wallpaper Changer Pro bilgi sayfası mantığı: büyük önizleme + cihaz ekranında
 * göründüğü şekliyle küçük «Telefon ekranı» + dosya/albüm bilgileri ve araçlar
 * (döndür, favori, aydınlık, bulanıklık). Düzenlemeler yalnızca cihaz yerelini
 * etkiler; seçici (pick) URI'leri asla geri yazılmaz.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImageDetailsScreen(
    albumId: String,
    imageUri: String,
    onNavigateBack: () -> Unit,
    onOpenCrop: (albumId: String, uri: String) -> Unit,
    onOpenAlbum: (albumId: String) -> Unit
) {
    val context = LocalContext.current
    val albumsRepo = remember { AlbumRepository.getInstance(context) }
    val settings = remember { WallpaperSettingsRepository.getInstance(context) }
    val albumList by albumsRepo.albums.collectAsState()
    val displayFit by settings.displayFit.collectAsState()
    val globalEffects by settings.effects.collectAsState()
    val activeAlbumId by settings.activeAlbumId.collectAsState()
    val activeIndex by settings.activeIndex.collectAsState()

    var editing by remember(imageUri) { mutableStateOf(false) }
    val album: Album? = albumList.find { it.id == albumId }
    val image: WallpaperImage? = album?.images?.find { it.uri == imageUri }
    // Canlı bilgiler: albümdeki sıra / gösterim değişince yeniden hesapla
    val live = remember(album, image, activeAlbumId, activeIndex) {
        if (album != null && image != null) buildWallpaperDetailsLive(context, album, image) else null
    }
    val metadata = rememberImageMetadata(imageUri, image?.rotationDegrees)
    // Araç işlemleri (döndür / aydınlık / bulanıklık) sonrası önizlemeleri yenilet
    var displayVersion by remember { mutableIntStateOf(0) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(DetailsStrings.title(context), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    TvIconButton(onClick = onNavigateBack) {
                        Text("←", style = MaterialTheme.typography.titleLarge)
                    }
                }
            )
        }
    ) { padding ->
        if (album == null || image == null || live == null) {
            Text(
                LanguageManager.t(
                    "Fotoğraf bulunamadı (albümden kaldırılmış olabilir).",
                    "Photo not found (it may have been removed from the album).",
                    context
                ),
                modifier = Modifier.padding(padding).padding(16.dp)
            )
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "hero") {
                ImageHero(
                    image = image,
                    album = album,
                    metadata = metadata,
                    displayVersion = displayVersion,
                    onOpenCrop = { onOpenCrop(album.id, image.uri) },
                    onOpenAlbum = { onOpenAlbum(album.id) }
                )
            }
            item(key = "apply") {
                TvActionButton(
                    onClick = {
                        val pos = album.images.indexOfFirst { it.uri == image.uri }.coerceAtLeast(0)
                        val ok = WallpaperController.setPhoto(context, album.id, pos)
                        Toast.makeText(
                            context,
                            if (ok) LanguageManager.t(
                                "Telefon ekranına uygulandı",
                                "Applied to phone screen",
                                context
                            ) else LanguageManager.t(
                                "Uygulanamadı (boş albüm veya yatay modda duraklatıldı)",
                                "Could not apply (empty album or paused in landscape)",
                                context
                            ),
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    idle = MaterialTheme.colorScheme.secondary
                ) {
                    TvButtonLabel(
                        LanguageManager.t(
                            "Bu fotoğrafı telefon ekranına uygula",
                            "Set this photo as phone wallpaper",
                            context
                        ),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            item(key = "actions") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    TextButton(onClick = { sharePhoto(context, image.uri, metadata?.mimeType) }) {
                        Text(LanguageManager.t("Paylaş", "Share", context))
                    }
                    TextButton(onClick = { editing = !editing }) {
                        Text(if (editing) LanguageManager.t("Bitti", "Done", context)
                            else LanguageManager.t("Düzenle", "Edit", context))
                    }
                }
            }
            if (editing) {
                item(key = "toolbar") {
                    ImageToolbar(
                        albumId = album.id,
                        image = image,
                        isEditable = live.isEditable,
                        onPreviewInvalidated = { displayVersion++ }
                    )
                }
                item(key = "phone") {
                    MiniPhoneScreen(
                        image = image,
                        displayFit = displayFit,
                        effects = globalEffects,
                        displayVersion = displayVersion
                    )
                }
            }
            item(key = "info") {
                PhotoInfoCard(live = live, metadata = metadata)
            }
        }
    }
}

private const val MAX_ZOOM = 5f
private const val ZOOM_STEP = 1.25f

// -------------------------------------------------------------------------
// Üst görsel
// -------------------------------------------------------------------------

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ImageHero(
    image: WallpaperImage,
    album: Album,
    metadata: WallpaperPreview.ImageMetadata?,
    displayVersion: Int,
    onOpenCrop: () -> Unit,
    onOpenAlbum: () -> Unit
) {
    val context = LocalContext.current
    val preview = rememberWallpaperPreview(
        image,
        render = {
            WallpaperPreview.renderDisplay(
                context = context,
                uri = image.uri,
                rotationDegrees = image.rotationDegrees,
                crop = image.cropRectNormalized()
            )
        },
        displayVersion
    )
    val ratio = metadata
        ?.takeIf { it.width > 0 && it.height > 0 }
        ?.let { (it.width.toFloat() / it.height).coerceIn(0.4f, 3f) }
        ?: (16f / 10f)
    val index = album.images.indexOfFirst { it.uri == image.uri }.coerceAtLeast(0)

    Card(shape = RoundedCornerShape(18.dp)) {
        Column {
            var zoom by remember(image.uri) { mutableFloatStateOf(1f) }
            var pan by remember(image.uri) { mutableStateOf(Offset.Zero) }
            var boxSize by remember { mutableStateOf(IntSize.Zero) }
            // Görüntü kutudan taşmayacak şekilde kaydırma sınırı
            fun clampPan(p: Offset, z: Float): Offset {
                val maxX = boxSize.width * (z - 1f) / 2f
                val maxY = boxSize.height * (z - 1f) / 2f
                return Offset(p.x.coerceIn(-maxX, maxX), p.y.coerceIn(-maxY, maxY))
            }
            fun setZoom(target: Float) {
                zoom = target.coerceIn(1f, MAX_ZOOM)
                pan = if (zoom <= 1f) Offset.Zero else clampPan(pan, zoom)
            }

            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.46f).dp)
                    .aspectRatio(ratio)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    // clipToBounds() kaldırıldı: graphicsLayer(clip=true) içeride kırpar,
                    // böylece onSizeChanged zoom sırasında gereksiz tetiklenmez.
                    .onSizeChanged { boxSize = it }
                    .pointerInput(image.uri) {
                        // Initial geçiş: iki parmak hareketi, dikey liste kaydırmasından önce yakalanır.
                        // Tek parmak + zoom==1 ise hiçbir şey tüketilmez; alt bileşenler (butonlar) çalışır.
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            do {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val pressed = event.changes.count { it.pressed }
                                val isMultiTouch = pressed > 1
                                val isPanning = zoom > 1f && pressed == 1
                                if (isMultiTouch || isPanning) {
                                    val oldZoom = zoom
                                    val newZoom = (oldZoom * event.calculateZoom()).coerceIn(1f, MAX_ZOOM)
                                    // Parmak merkezinden yakınlaştır
                                    val c = event.calculateCentroid(useCurrent = true) -
                                        Offset(boxSize.width / 2f, boxSize.height / 2f)
                                    val zoomRatio = newZoom / oldZoom
                                    val moved = c - (c - pan) * zoomRatio + event.calculatePan()
                                    zoom = newZoom
                                    pan = if (newZoom <= 1f) Offset.Zero else clampPan(moved, newZoom)
                                    // Yalnızca gerçekten hareket eden parmakları tüket
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                }
                            } while (event.changes.any { it.pressed })
                        }
                    }
            ) {
                val frame = preview
                if (frame != null) {
                    Image(
                        bitmap = frame,
                        contentDescription = metadata?.displayName,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = zoom
                                scaleY = zoom
                                translationX = pan.x
                                translationY = pan.y
                                // graphicsLayer seviyesinde kırp — clipToBounds() yerine geçer
                                // ve layout ölçümünü etkilemez (boxSize kararlı kalır).
                                clip = true
                            },
                        contentScale = ContentScale.Fit,
                        filterQuality = FilterQuality.High
                    )
                } else {
                    SkeletonLoading(modifier = Modifier.fillMaxSize(), height = 0.dp)
                }
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TvIconButton(
                            onClick = { setZoom(zoom / ZOOM_STEP) },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Text("−", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        }
                        Text(
                            "${(zoom * 100).toInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier
                                .width(52.dp)
                                .clickable { setZoom(1f) },
                            textAlign = TextAlign.Center
                        )
                        TvIconButton(
                            onClick = { setZoom(zoom * ZOOM_STEP) },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Text("+", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    metadata?.displayName ?: image.uri.substringAfterLast('/'),
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                metadata?.let { data ->
                    Text(listOfNotNull(
                        if (data.width > 0 && data.height > 0) "${data.width} × ${data.height}" else null,
                        WallpaperPreview.formatBytes(data.byteSize),
                        WallpaperPreview.formatTimestamp(data.lastModified)
                    ).joinToString("  ·  "), style = MaterialTheme.typography.bodySmall)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${album.name}  ·  " + LanguageManager.t("Görsel", "Image", context) +
                            " ${index + 1} / ${album.images.size}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        LanguageManager.t("Albüme git →", "Go to album →", context),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable(onClick = onOpenAlbum)
                    )
                }
                TvActionButton(
                    onClick = onOpenCrop,
                    modifier = Modifier.fillMaxWidth().height(42.dp).padding(top = 4.dp),
                    idle = MaterialTheme.colorScheme.tertiaryContainer,
                    idleContent = MaterialTheme.colorScheme.onTertiaryContainer
                ) {
                    Text(
                        LanguageManager.t("Kırpmayı düzenle", "Edit crop", context),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

// -------------------------------------------------------------------------
// Araçlar
// -------------------------------------------------------------------------

@Composable
private fun ImageToolbar(
    albumId: String,
    image: WallpaperImage,
    isEditable: Boolean,
    onPreviewInvalidated: () -> Unit
) {
    val context = LocalContext.current
    val repo = remember { AlbumRepository.getInstance(context) }
    val settings = remember { WallpaperSettingsRepository.getInstance(context) }
    val scope = rememberCoroutineScope()
    val key = image.detailsKey
    var brightness by remember(key) { mutableFloatStateOf(settings.imageBrightness(key)) }
    var blur by remember(key) { mutableFloatStateOf(settings.imageBlur(key)) }

    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    // Önizleme önbelleğini tazele: ekrandaki «telefon» yeni hâli göstersin
    fun refreshPreview(rotation: Int) {
        scope.launch {
            withContext(Dispatchers.Default) {
                WallpaperPreview.applyPhoneOp(
                    context = context,
                    uri = image.uri,
                    rotationDegrees = rotation,
                    brightness = brightness,
                    blurRadius = blur
                )
            }
            onPreviewInvalidated()
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HorizontalDivider()
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TvActionButton(
                onClick = {
                    val newRotation = (image.rotationDegrees + 90) % 360
                    if (repo.updateImageDetails(albumId, image.uri, rotationDegrees = newRotation)) {
                        refreshPreview(newRotation)
                        toast(LanguageManager.t("90° döndürüldü", "Rotated 90°", context))
                    } else {
                        toast(
                            LanguageManager.t(
                                "Seçici ile eklenen görsel döndürülemez",
                                "Picker images cannot be rotated",
                                context
                            )
                        )
                    }
                },
                modifier = Modifier.weight(1f).height(48.dp),
                enabled = isEditable,
                idle = MaterialTheme.colorScheme.secondaryContainer,
                idleContent = MaterialTheme.colorScheme.onSecondaryContainer
            ) {
                TvButtonLabel("↻ " + LanguageManager.t("Döndür", "Rotate", context))
            }
            TvActionButton(
                onClick = {
                    repo.toggleFavorite(albumId, image.uri)
                    toast(
                        if (image.favorite) {
                            LanguageManager.t("Favoriden çıkarıldı", "Removed from favorites", context)
                        } else {
                            LanguageManager.t("Favorilere eklendi", "Added to favorites", context)
                        }
                    )
                },
                modifier = Modifier.weight(1f).height(48.dp),
                idle = MaterialTheme.colorScheme.secondaryContainer,
                idleContent = MaterialTheme.colorScheme.onSecondaryContainer
            ) {
                TvButtonLabel(
                    (if (image.favorite) "★ " else "☆ ") + DetailsStrings.favorite(context)
                )
            }
            TvActionButton(
                onClick = {
                    repo.removeImage(albumId, image.uri)
                    settings.setImageBrightness(key, 0f)
                    settings.setImageBlur(key, 0f)
                    toast(LanguageManager.t("Albümden kaldırıldı", "Removed from album", context))
                },
                modifier = Modifier.weight(1f).height(48.dp),
                idle = MaterialTheme.colorScheme.errorContainer,
                idleContent = MaterialTheme.colorScheme.onErrorContainer
            ) {
                TvButtonLabel(LanguageManager.t("Kaldır", "Remove", context))
            }
        }

        if (!isEditable) {
            Text(
                DetailsStrings.notWritable(context),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.tertiary
            )
        }

        SliderRow(
            label = LanguageManager.t("Aydınlık", "Brightness", context),
            value = brightness,
            range = -0.5f..0.5f,
            valueLabel = String.format(Locale.US, "%+d%%", (brightness * 100).toInt()),
            onValueChange = { value ->
                brightness = value
                settings.setImageBrightness(key, value)
                refreshPreview(image.rotationDegrees)
            }
        )
        SliderRow(
            label = LanguageManager.t("Bulanıklık", "Blur", context),
            value = blur,
            range = 0f..25f,
            valueLabel = String.format(Locale.US, "%d", blur.toInt()),
            onValueChange = { value ->
                blur = value
                settings.setImageBlur(key, value)
                refreshPreview(image.rotationDegrees)
            }
        )
    }
}

@Composable
private fun SliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueLabel: String,
    onValueChange: (Float) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(84.dp))
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            modifier = Modifier.weight(1f)
        )
        Text(
            valueLabel,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.width(52.dp)
        )
    }
}

// -------------------------------------------------------------------------
// Bilgi
// -------------------------------------------------------------------------

@Composable
private fun MiniPhoneScreen(
    image: WallpaperImage,
    displayFit: DisplayFitSettings,
    effects: ImageEffects,
    displayVersion: Int
) {
    val context = LocalContext.current
    // displayFit / effects anahtar olarak kullanılır: cihaz ayarları değişince yeniden çizilir
    val bitmap = rememberWallpaperPreview(
        image,
        render = {
            WallpaperPreview.phoneBitmap(
                context = context,
                uri = image.uri,
                rotationDegrees = image.rotationDegrees,
                crop = image.cropRectNormalized()
            )
        },
        displayFit,
        effects,
        displayVersion
    )
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .width(72.dp)
                .aspectRatio(9f / 19.5f)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF0B0B0D))
                .padding(2.dp)
                .clip(RoundedCornerShape(10.dp))
        ) {
            val frame = bitmap
            if (frame != null) {
                Image(
                    bitmap = frame,
                    contentDescription = DetailsStrings.onPhone(context),
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else {
                SkeletonLoading(modifier = Modifier.fillMaxSize(), height = 0.dp)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(DetailsStrings.onPhone(context), fontWeight = FontWeight.SemiBold)
            Text(
                LanguageManager.t(
                    "Cihazınızda göründüğü hâli: kırpma, ${image.rotationDegrees}° döndürme " +
                        "ve kayıtlı efektler dahil.",
                    "How it looks on your device: including crop, ${image.rotationDegrees}° " +
                        "rotation and saved effects.",
                    context
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PhotoInfoCard(
    live: WallpaperDetailsLive,
    metadata: WallpaperPreview.ImageMetadata?
) {
    val context = LocalContext.current
    Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(DetailsStrings.title(context), fontWeight = FontWeight.Bold)
            HorizontalDivider()
            InfoRow(
                DetailsStrings.resolution(context),
                metadata?.takeIf { it.width > 0 && it.height > 0 }?.let { "${it.width} × ${it.height}" }
            )
            InfoRow(DetailsStrings.format(context), metadata?.mimeType?.uppercase(Locale.US))
            InfoRow(DetailsStrings.size(context), WallpaperPreview.formatBytes(metadata?.byteSize))
            InfoRow(DetailsStrings.date(context), WallpaperPreview.formatTimestamp(metadata?.lastModified))
            InfoRow(DetailsStrings.album(context), live.album.name)
            InfoRow(
                DetailsStrings.count(context),
                "${live.albumIndex + 1} / ${live.albumImageCount}"
            )
            live.addedLabel?.let { InfoRow(LanguageManager.t("Eklenme", "Added", context), it) }
            InfoRow(DetailsStrings.camera(context), metadata?.cameraLabel)
            InfoRow(DetailsStrings.location(context), metadata?.location)
            val exif = listOfNotNull(
                metadata?.aperture,
                metadata?.exposure,
                metadata?.iso?.let { "ISO $it" },
                metadata?.focalLength
            ).joinToString("  ·  ")
            InfoRow(DetailsStrings.exif(context), exif)
            InfoRow(DetailsStrings.rotation(context), "${live.rotationDegrees}°")
            InfoRow(
                DetailsStrings.crop(context),
                live.cropLabel ?: LanguageManager.t("Tam görsel", "Full image", context)
            )
            InfoRow(DetailsStrings.colors(context), colorLabel(context, live))
            InfoRow(
                DetailsStrings.shown(context),
                buildString {
                    append(live.image.shownCount)
                    live.image.lastShownAt.takeIf { it > 0L }?.let {
                        append("  ·  ")
                        append(LanguageManager.t("son", "last", context))
                        append(' ')
                        append(WallpaperPreview.formatTimestamp(it))
                    }
                }
            )
            InfoRow(
                DetailsStrings.favorite(context),
                if (live.image.favorite) LanguageManager.t("Evet", "Yes", context)
                else LanguageManager.t("Hayır", "No", context)
            )
            InfoRow(
                DetailsStrings.onPhone(context),
                if (live.isShownOnDevice) {
                    LanguageManager.t("Aktif fotoğraf", "Active photo", context)
                } else {
                    LanguageManager.t("Albümde bekliyor", "Waiting in album", context)
                }
            )
        }
    }
}

private fun colorLabel(context: android.content.Context, live: WallpaperDetailsLive): String {
    val parts = mutableListOf<String>()
    if (live.brightness != 0f) {
        parts += LanguageManager.t("Parlaklık", "Brightness", context) +
            String.format(Locale.US, " %+d%%", (live.brightness * 100).toInt())
    }
    if (live.blurRadius > 0.01f) {
        parts += LanguageManager.t("Bulanıklık", "Blur", context) +
            String.format(Locale.US, " %d", live.blurRadius.toInt())
    }
    if (parts.isEmpty()) return LanguageManager.t("Varsayılan", "Default", context)
    return parts.joinToString("  ·  ")
}

@Composable
private fun InfoRow(label: String, value: String?) {
    val context = LocalContext.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(120.dp)
        )
        Text(
            value?.takeIf { it.isNotBlank() }
                ?: LanguageManager.t("Bilinmiyor", "Unknown", context),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
    }
}

private fun sharePhoto(context: android.content.Context, source: String, mime: String?) {
    runCatching {
        val uri = Uri.parse(source)
        val stream = if (uri.scheme == "content") uri else {
            androidx.core.content.FileProvider.getUriForFile(
                context, "${context.packageName}.fileprovider", java.io.File(requireNotNull(uri.path))
            )
        }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mime ?: "image/*"
            putExtra(Intent.EXTRA_STREAM, stream)
            clipData = android.content.ClipData.newRawUri(null, stream)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, null))
    }.onFailure {
        Toast.makeText(context, LanguageManager.t("Fotoğraf paylaşılamadı", "Could not share photo", context),
            Toast.LENGTH_SHORT).show()
    }
}
