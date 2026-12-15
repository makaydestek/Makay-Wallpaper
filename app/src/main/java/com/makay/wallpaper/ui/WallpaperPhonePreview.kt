package com.makay.wallpaper.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.makay.wallpaper.data.AlbumRepository
import com.makay.wallpaper.data.WallpaperSettingsRepository
import com.makay.wallpaper.util.LanguageManager

@Composable
fun WallpaperPhoneSection(
    modifier: Modifier = Modifier,
    onOpenDetails: (albumId: String, uri: String) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onPickAlbum: () -> Unit
) {
    val context = LocalContext.current
    val settings = remember { WallpaperSettingsRepository.getInstance(context) }
    val albums by remember { AlbumRepository.getInstance(context) }.albums.collectAsState()
    val activeId by settings.activeAlbumId.collectAsState()
    val activeIndex by settings.activeIndex.collectAsState()
    val album = albums.find { it.id == activeId && it.images.isNotEmpty() }
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val maxHeight = LocalConfiguration.current.screenHeightDp.dp * 0.56f

    Card(modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
        if (album != null) {
            val index = activeIndex.coerceIn(0, album.images.lastIndex)
            val image = album.images[index]
            val details = { onOpenDetails(album.id, image.uri) }
            val count = album.images.size
            key(image.uri) {
                AsyncImage(
                    model = image.uri,
                    contentDescription = DetailsStrings.title(context),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth()
                        .heightIn(min = minOf(96.dp, maxHeight), max = maxHeight)
                        .clickable(onClick = details)
                )
            }
            Surface(color = colors.primaryContainer, modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(
                        Modifier.weight(1f).clickable { onOpenAlbum(album.id) }
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Text(album.name, style = type.titleMedium, fontWeight = FontWeight.Bold,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(LanguageManager.t("$count görsel", "$count images", context),
                            style = type.bodySmall)
                    }
                    Text(LanguageManager.t("✓ Aktif", "✓ Active", context), style = type.labelLarge)
                    Box {
                        var expanded by remember(album.id) { mutableStateOf(false) }
                        IconButton(onClick = { expanded = true }) {
                            Icon(Icons.Default.MoreVert, LanguageManager.t("Albüm işlemleri", "Album actions", context))
                        }
                        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                            DropdownMenuItem(
                                text = { Text(LanguageManager.t("Albümü aç", "Open album", context)) },
                                onClick = { expanded = false; onOpenAlbum(album.id) }
                            )
                            DropdownMenuItem(
                                text = { Text(DetailsStrings.changeAlbum(context)) },
                                onClick = { expanded = false; onPickAlbum() }
                            )
                        }
                    }
                }
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
                Text(LanguageManager.t("Görsel ${index + 1} / $count", "Image ${index + 1} / $count", context),
                    style = type.titleSmall)
                Text(LanguageManager.t("Gösterim: ${image.shownCount}", "Shown: ${image.shownCount}", context),
                    style = type.bodyMedium, color = colors.onSurfaceVariant)
                Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = details),
                    contentAlignment = Alignment.CenterStart) {
                    Text(DetailsStrings.title(context), color = colors.primary,
                        style = type.labelLarge, fontWeight = FontWeight.SemiBold)
                }
            }
        } else {
            Text(LanguageManager.t("Aktif fotoğraf yok", "No active photo", context),
                modifier = Modifier.padding(14.dp), style = type.titleMedium)
        }
        FilledTonalButton(onClick = onPickAlbum,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 12.dp)
                .heightIn(min = 48.dp)) {
            Text(if (album == null) LanguageManager.t("Albüm seç", "Pick album", context)
                else DetailsStrings.changeAlbum(context))
        }
    }
}

