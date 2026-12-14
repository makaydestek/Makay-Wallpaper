package com.makay.wallpaper.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.makay.wallpaper.core.WallpaperPreview
import com.makay.wallpaper.data.AlbumRepository
import com.makay.wallpaper.data.WallpaperSettingsRepository
import com.makay.wallpaper.domain.model.Album
import com.makay.wallpaper.domain.model.WallpaperImage
import com.makay.wallpaper.util.LanguageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * «Telefon ekranı» — ana ekran seçimine göre aktif fotoğraf.
 *
 * Felsefe (Wallpaper Changer Pro): kullanıcı cihazı terk etmez; ana ekranda cihaz
 * ekranını taklit eden bir mockup görür. Mockup, CİHAZIN ekranıyla aynı hattan
 * ([WallpaperPreview] → [com.makay.wallpaper.core.WallpaperApplier]) çizilir; döndür /
 * kırp / aydınlık / bulanıklık araçları anında burada görünür.
 *
 * Ekrandaki fotoğrafa dokununca bilgi kartı açılır: albüm, adet, tarih, konum
 * (Fotoğraf bilgileri ekranı).
 */
@Composable
fun WallpaperPhoneSection(
    modifier: Modifier = Modifier,
    maxHeight: Dp = 400.dp,
    onOpenDetails: (albumId: String, uri: String) -> Unit,
    onPickAlbum: () -> Unit
) {
    val context = LocalContext.current
    val settings = remember { WallpaperSettingsRepository.getInstance(context) }
    val albumsRepo = remember { AlbumRepository.getInstance(context) }
    val albumList by albumsRepo.albums.collectAsState()
    val activeAlbumId by settings.activeAlbumId.collectAsState()
    val activeIndex by settings.activeIndex.collectAsState()

    val album: Album? = albumList.find { it.id == activeAlbumId }
    val image: WallpaperImage? = album?.images?.let { images ->
        images.getOrNull(activeIndex.coerceIn(0, (images.size - 1).coerceAtLeast(0)))
    }

    BoxWithConstraints(modifier.fillMaxWidth()) {
        val aspect = WallpaperPreview.screenAspect(context).coerceIn(0.4f, 0.62f)
        val compact = maxWidth < 600.dp
        // Dar telefonlarda dikey önizleme ana ekranın tamamını kaplamasın.
        val phoneWidth = if (compact) {
            minOf(300.dp * aspect, maxWidth * 0.44f).coerceAtLeast(112.dp)
        } else {
            minOf(maxHeight * aspect, maxWidth * 0.6f).coerceAtLeast(112.dp)
        }

        val phone: @Composable () -> Unit = {
            PhoneMockup(
                width = phoneWidth,
                onTapWallpaper = {
                    if (album != null && image != null) onOpenDetails(album.id, image.uri)
                }
            ) {
                if (album != null && image != null) {
                    PhoneWallpaperImage(image = image)
                    PhoneStatusBarOverlay()
                } else {
                    EmptyPhoneScreen(onCreate = onPickAlbum)
                }
            }
        }

        val details: @Composable (Modifier) -> Unit = { detailsModifier ->
            Column(
                modifier = detailsModifier,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    LanguageManager.t("Telefon ekranı", "Phone screen", context),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                if (album != null && image != null) {
                    PhoneDetailsSummary(
                        album = album,
                        image = image,
                        index = activeIndex.coerceIn(0, album.images.lastIndex),
                        onOpenDetails = { onOpenDetails(album.id, image.uri) }
                    )
                } else {
                    Text(
                        LanguageManager.t(
                            "Albüm seçin — ana ekranda aktif olan fotoğraf burada görünür.",
                            "Choose an album — the photo active on your phone shows here.",
                            context
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TvActionButton(
                    onClick = onPickAlbum,
                    modifier = Modifier.fillMaxWidth().height(44.dp),
                    idle = MaterialTheme.colorScheme.primaryContainer,
                    idleContent = MaterialTheme.colorScheme.onPrimaryContainer
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("☰")
                        Text(
                            if (album != null) DetailsStrings.changeAlbum(context)
                            else LanguageManager.t("Albüm seç", "Pick album", context),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        if (compact) {
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                phone()
                details(Modifier.fillMaxWidth())
            }
        } else {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                phone()
                details(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun PhoneMockup(
    width: Dp,
    onTapWallpaper: () -> Unit,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .width(width)
            .aspectRatio(9f / 19.5f)
            .clip(RoundedCornerShape(26.dp))
            .background(Color(0xFF0B0B0D))
            .padding(3.dp)
            .clip(RoundedCornerShape(23.dp))
            .clipToBounds()
            .clickable(onClick = onTapWallpaper)
    ) {
        content()
        // Işıklı kenar: mockup derinliği
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.White.copy(alpha = 0.06f),
                        0.35f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.16f)
                    )
                )
        )
        // Çentik
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .padding(top = 8.dp)
                .size(width = 58.dp, height = 7.dp)
                .clip(RoundedCornerShape(50))
                .background(Color.Black.copy(alpha = 0.55f))
        )
    }
}

@Composable
private fun PhoneWallpaperImage(image: WallpaperImage) {
    val context = LocalContext.current
    val settings = remember { WallpaperSettingsRepository.getInstance(context) }
    val key = image.detailsKey
    val effectsVersion = settings.imageBrightness(key) to settings.imageBlur(key)
    val bitmap by produceState<ImageBitmap?>(
        initialValue = null,
        image.detailsKey,
        effectsVersion,
        settings.displayFit.collectAsState().value,
        settings.effects.collectAsState().value
    ) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                WallpaperPreview.phoneBitmap(
                    context = context,
                    uri = image.uri,
                    rotationDegrees = image.rotationDegrees,
                    crop = image.cropRectNormalized()
                )?.asImageBitmap()
            }.getOrNull()
        }
    }
    Box(Modifier.fillMaxSize().background(Color(0xFF14161A))) {
        Crossfade(targetState = bitmap, animationSpec = tween(260), label = "phone_wallpaper") { frame ->
            if (frame != null) {
                Image(
                    bitmap = frame,
                    contentDescription = LanguageManager.t(
                        "Telefon ekranındaki duvar kağıdı",
                        "Wallpaper on phone screen",
                        context
                    ),
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.Medium
                )
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(strokeWidth = 2.dp)
                }
            }
        }
    }
}

@Composable
private fun EmptyPhoneScreen(onCreate: () -> Unit) {
    val context = LocalContext.current
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF153059), Color(0xFF0A1626))))
            .clickable(onClick = onCreate),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                LanguageManager.t("Telefon ekranı", "Phone screen", context),
                color = Color.White.copy(alpha = 0.55f),
                style = MaterialTheme.typography.labelSmall
            )
            Text(
                LanguageManager.t(
                    "Albüm seçin — aktif fotoğraf burada görünür",
                    "Choose an album — the active photo appears here",
                    context
                ),
                color = Color.White,
                textAlign = TextAlign.Center,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp
            )
            Text(
                LanguageManager.t("Dokunun", "Tap here", context),
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun PhoneStatusBarOverlay() {
    val now by produceState(initialValue = System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(15_000)
        }
    }
    val time = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(now))
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .padding(top = 24.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(time, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            repeat(3) { step ->
                Box(
                    Modifier
                        .size(if (step == 0) 5.dp else 4.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.85f))
                )
            }
        }
    }
}

/** Ekranın yanındaki özet: albüm, adet, gösterim, eklenme ve bilgiler bağlantısı. */
@Composable
private fun PhoneDetailsSummary(
    album: Album,
    image: WallpaperImage,
    index: Int,
    onOpenDetails: () -> Unit
) {
    val context = LocalContext.current
    Card(
        onClick = onOpenDetails,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                album.name,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                LanguageManager.t(
                    "Görsel ${index + 1} / ${album.images.size}",
                    "Image ${index + 1} / ${album.images.size}",
                    context
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                LanguageManager.t(
                    "Gösterim: ${image.shownCount}",
                    "Shown: ${image.shownCount}",
                    context
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(2.dp))
            Text(
                LanguageManager.t("Fotoğraf bilgileri →", "Photo details →", context),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}
