package com.makay.wallpaper.ui

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import android.widget.Toast
import com.makay.wallpaper.core.WallpaperController
import com.makay.wallpaper.data.AlbumRepository
import com.makay.wallpaper.data.WallpaperSettingsRepository
import com.makay.wallpaper.util.LanguageManager

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlbumsScreen(
    header: @Composable () -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenPhoto: (String, String) -> Unit,
    onNeedPermission: () -> Unit,
    onSelected: () -> Unit
) {
    val context = LocalContext.current
    val maxCoverHeight = LocalConfiguration.current.screenHeightDp.dp * 0.60f
    val repo = remember { AlbumRepository.getInstance(context) }
    val settings = remember { WallpaperSettingsRepository.getInstance(context) }
    val albums by repo.albums.collectAsState()
    val activeId by settings.activeAlbumId.collectAsState()
    var showCreate by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var renameAlbumId by remember { mutableStateOf<String?>(null) }
    var renameValue by remember { mutableStateOf("") }
    /** Oluşturulan albüme hemen kaynak seçtir */
    var pickSourceForId by remember { mutableStateOf<String?>(null) }
    var busyMessage by remember { mutableStateOf<String?>(null) }

    val (launchImages, launchFolder) = rememberAlbumPickLaunchers(
        onNeedPermission = onNeedPermission,
        onBusy = { busyMessage = it }
    )
    var askSource by remember { mutableStateOf(false) }
    val activeIndex by settings.activeIndex.collectAsState()
    val scope = rememberCoroutineScope()
    var applying by remember { mutableStateOf(false) }

    Scaffold(
        topBar = header,
        floatingActionButton = {
            FloatingActionButton(onClick = { askSource = true }) {
                Icon(androidx.compose.material.icons.Icons.Default.Add,
                    LanguageManager.t("Albüm ekle", "Add album", context))
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp)
        ) {
            if (albums.isEmpty()) {
                item {
                    QuickWallpaperSourceButtons(onNeedPermission = onNeedPermission, prominent = true,
                        onCompleted = { onSelected() })
                }
            }
            items(albums, key = { it.id }) { album ->
                val active = activeId == album.id
                val cover = album.images.takeIf { it.isNotEmpty() }?.let {
                    it[if (active) activeIndex.coerceIn(0, it.lastIndex) else 0]
                }
                var menu by remember { mutableStateOf(false) }
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = if (active) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceContainerHigh
                    )
                ) {
                    if (cover != null) {
                        coil.compose.AsyncImage(
                            model = cover.uri,
                            contentDescription = album.name,
                            contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth()
                                .heightIn(max = maxCoverHeight)
                                .clickable {
                                    if (active) onOpenPhoto(album.id, cover.uri) else onOpenAlbum(album.id)
                                }
                        )
                    }
                    Row(Modifier.fillMaxWidth().padding(start = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).clickable { onOpenAlbum(album.id) }.padding(vertical = 10.dp)) {
                            Text(album.name, fontWeight = FontWeight.Bold, maxLines = 2,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            Text(LanguageManager.t("${album.images.size} görsel", "${album.images.size} images", context),
                                style = MaterialTheme.typography.bodySmall)
                        }
                        if (cover != null) {
                            TextButton(enabled = !applying, onClick = {
                                if (active) onSelected()
                                else {
                                    applying = true
                                    scope.launch {
                                        try {
                                            val ok = withContext(Dispatchers.IO) {
                                                WallpaperController.setAlbum(context, album.id)
                                            }
                                            if (ok) onSelected()
                                            else Toast.makeText(context, LanguageManager.t(
                                                "Duvar kağıdı uygulanamadı", "Could not apply wallpaper", context),
                                                Toast.LENGTH_SHORT).show()
                                        } finally { applying = false }
                                    }
                                }
                            }) {
                                Text(if (active) LanguageManager.t("✓ Aktif", "✓ Active", context)
                                    else LanguageManager.t("Kullan", "Use", context))
                            }
                        } else {
                            TextButton(onClick = { launchImages(album.id) }) {
                                Text(LanguageManager.t("Görsel ekle", "Add images", context))
                            }
                        }
                        androidx.compose.foundation.layout.Box {
                            IconButton(onClick = { menu = true }) {
                                Icon(androidx.compose.material.icons.Icons.Default.MoreVert,
                                    LanguageManager.t("Albüm işlemleri", "Album actions", context))
                            }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(text = { Text(LanguageManager.t("Görsel ekle", "Add images", context)) },
                                    onClick = { menu = false; launchImages(album.id) })
                                DropdownMenuItem(text = { Text(LanguageManager.t("Klasör seç", "Pick folder", context)) },
                                    onClick = { menu = false; launchFolder(album.id) })
                                DropdownMenuItem(text = { Text(LanguageManager.t("Ad değiştir", "Rename", context)) },
                                    onClick = { menu = false; renameAlbumId = album.id; renameValue = album.name })
                            }
                        }
                    }
                }
            }
        }
    }

    if (busyMessage != null) {
        val progressMatch = Regex("""(\d+)\s*/\s*(\d+)""").find(busyMessage.orEmpty())
        val found = progressMatch?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        val total = progressMatch?.groupValues?.getOrNull(2)?.toIntOrNull() ?: 0
        Dialog(
            onDismissRequest = {},
            properties = DialogProperties(
                dismissOnBackPress = false,
                dismissOnClickOutside = false
            )
        ) {
            Card(shape = RoundedCornerShape(16.dp)) {
                Column(
                    Modifier.padding(24.dp).fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator()
                    Text(busyMessage.orEmpty(), fontWeight = FontWeight.SemiBold)
                    if (total > 0) {
                        Text(
                            "$found / $total",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                        LinearProgressIndicator(
                            progress = {
                                (found.toFloat() / total.toFloat().coerceAtLeast(1f))
                                    .coerceIn(0f, 1f)
                            },
                            modifier = Modifier.fillMaxWidth().height(8.dp)
                        )
                    }
                }
            }
        }
    }

    if (askSource) {
        AlertDialog(
            onDismissRequest = { askSource = false },
            title = { Text(LanguageManager.t("Albüm ekle", "Add album", context)) },
            text = {
                Column {
                    QuickWallpaperSourceButtons(onNeedPermission = { askSource = false; onNeedPermission() },
                        prominent = true, onCompleted = { askSource = false; onSelected() })
                    TextButton(onClick = { askSource = false; showCreate = true }) {
                        Text(LanguageManager.t("Boş albüm oluştur", "Create empty album", context))
                    }
                }
            },
            confirmButton = { TextButton(onClick = { askSource = false }) {
                Text(LanguageManager.t("Kapat", "Close", context))
            } }
        )
    }

    pickSourceForId?.let { albumId ->
        AlertDialog(
            onDismissRequest = { pickSourceForId = null },
            title = {
                Text(LanguageManager.t("Kaynak seçin", "Choose source", context))
            },
            text = {
                Text(
                    LanguageManager.t(
                        "Albüm oluşturuldu. Görsel veya klasör ekleyin — hemen uygulanır.",
                        "Album created. Add images or a folder — applied instantly.",
                        context
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pickSourceForId = null
                    launchImages(albumId)
                }) {
                    Text(LanguageManager.t("Görsel seç", "Pick images", context))
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        pickSourceForId = null
                        launchFolder(albumId)
                    }) {
                        Text(LanguageManager.t("Klasör seç", "Pick folder", context))
                    }
                    TextButton(onClick = {
                        pickSourceForId = null
                        onOpenAlbum(albumId)
                    }) {
                        Text(LanguageManager.t("Sonra", "Later", context))
                    }
                }
            }
        )
    }

    if (showCreate) {
        AlertDialog(
            onDismissRequest = { showCreate = false },
            title = { Text(LanguageManager.t("Yeni albüm", "New album", context)) },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                    label = { Text(LanguageManager.t("Ad", "Name", context)) }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val album = repo.create(
                        newName.ifBlank {
                            LanguageManager.t("Albüm", "Album", context)
                        }
                    )
                    newName = ""
                    showCreate = false
                    pickSourceForId = album.id
                }) { Text(LanguageManager.t("Oluştur", "Create", context)) }
            },
            dismissButton = {
                TextButton(onClick = { showCreate = false }) {
                    Text(LanguageManager.t("İptal", "Cancel", context))
                }
            }
        )
    }

    renameAlbumId?.let { albumId ->
        AlertDialog(
            onDismissRequest = { renameAlbumId = null },
            title = {
                Text(LanguageManager.t("Albümü yeniden adlandır", "Rename album", context))
            },
            text = {
                OutlinedTextField(
                    value = renameValue,
                    onValueChange = { renameValue = it },
                    singleLine = true,
                    label = { Text(LanguageManager.t("Ad", "Name", context)) }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    repo.rename(albumId, renameValue)
                    renameAlbumId = null
                }) {
                    Text(LanguageManager.t("Kaydet", "Save", context))
                }
            },
            dismissButton = {
                TextButton(onClick = { renameAlbumId = null }) {
                    Text(LanguageManager.t("İptal", "Cancel", context))
                }
            }
        )
    }
}
