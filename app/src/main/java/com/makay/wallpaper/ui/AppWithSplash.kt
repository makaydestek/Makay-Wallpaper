package com.makay.wallpaper.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.makay.wallpaper.util.LanguageManager
import com.makay.wallpaper.util.PlatformManager

sealed class AppScreen {
    data object Home : AppScreen()
    data object Albums : AppScreen()
    data class AlbumDetail(val id: String) : AppScreen()
    data class Crop(val photo: ImageDetails) : AppScreen()
    /** Telefon ekranındaki fotoğrafa tıklanınca: «Fotoğraf bilgileri» */
    data class ImageDetails(
        val albumId: String,
        val uri: String,
        /** Bilgi ekranından dönünce nereye? (ana ekrandaki telefon ekranı) */
        val fromHome: Boolean = false
    ) : AppScreen()
    data object Timer : AppScreen()
    data object Schedules : AppScreen()
    data object Settings : AppScreen()
    data object Permissions : AppScreen()
}

@Composable
fun AppWithSplash() {
    var showSplash by remember { mutableStateOf(true) }
    val context = LocalContext.current
    LanguageManager.init(context)
    PlatformManager.init(context)
    val prefs = remember {
        context.getSharedPreferences("platform_prefs", android.content.Context.MODE_PRIVATE)
    }
    var showPlatformSelect by remember {
        mutableStateOf(prefs.getString("platform_mode", null) == null)
    }
    var showGuide by remember { mutableStateOf(!isFirstLaunchDone(context)) }

    when {
        showSplash -> SplashScreen(onSplashFinished = { showSplash = false })
        showPlatformSelect -> PlatformSelectScreen(
            context = context,
            onSelected = { showPlatformSelect = false }
        )
        showGuide -> FirstLaunchGuideScreen(
            context = context,
            onDone = {
                markFirstLaunchDone(context)
                showGuide = false
            }
        )
        else -> MainAppContent()
    }
}

@Composable
fun MainAppContent() {
    var currentScreen by remember { mutableStateOf<AppScreen>(AppScreen.Home) }
    var permissionsReturn by remember { mutableStateOf<AppScreen>(AppScreen.Home) }

    BackHandler(enabled = currentScreen !is AppScreen.Home) {
        currentScreen = when (val s = currentScreen) {
            is AppScreen.AlbumDetail -> AppScreen.Albums
            is AppScreen.Crop -> s.photo
            // Fotoğraf bilgileri: nereden açıldıysa oraya dön
            is AppScreen.ImageDetails -> if (s.fromHome) AppScreen.Home else AppScreen.AlbumDetail(s.albumId)
            AppScreen.Permissions -> permissionsReturn
            AppScreen.Albums, AppScreen.Timer, AppScreen.Schedules, AppScreen.Settings -> AppScreen.Home
            else -> AppScreen.Home
        }
    }

    val header: @Composable () -> Unit = {
        MainTabs(currentScreen) { currentScreen = it }
    }
    val pages = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    when (val screen = currentScreen) {
        AppScreen.Home -> HomeScreen(
            onNavigateTimer = { currentScreen = AppScreen.Timer },
            onNavigateSchedules = { currentScreen = AppScreen.Schedules },
            header = header,
            onNavigatePermissions = {
                permissionsReturn = AppScreen.Home
                currentScreen = AppScreen.Permissions
            },
            // Telefon ekranı: seçim yapılınca aktif albüm uygulanır → ekrandaki fotoğraf gelir
            onPickAlbum = { currentScreen = AppScreen.Albums },
            onOpenImageDetails = { albumId, uri ->
                currentScreen = AppScreen.ImageDetails(albumId, uri, fromHome = true)
            }
        )
        AppScreen.Albums -> pages.SaveableStateProvider("albums") {
            AlbumsScreen(
                onSelected = { currentScreen = AppScreen.Home },
                header = header,
                onOpenAlbum = { id -> currentScreen = AppScreen.AlbumDetail(id) },
                onNeedPermission = {
                    permissionsReturn = AppScreen.Albums
                    currentScreen = AppScreen.Permissions
                }
            )
        }
        is AppScreen.AlbumDetail -> pages.SaveableStateProvider("grid:${screen.id}") {
            AlbumDetailScreen(
                albumId = screen.id,
                onNavigateBack = { currentScreen = AppScreen.Albums },
                onOpenImageDetails = { uri -> currentScreen = AppScreen.ImageDetails(screen.id, uri) }
            )
        }
        is AppScreen.Crop -> CropScreen(
            albumId = screen.photo.albumId,
            imageUri = screen.photo.uri,
            onDone = { currentScreen = screen.photo }
        )
        is AppScreen.ImageDetails -> ImageDetailsScreen(
            albumId = screen.albumId,
            imageUri = screen.uri,
            onNavigateBack = {
                currentScreen = if (screen.fromHome) {
                    AppScreen.Home
                } else {
                    AppScreen.AlbumDetail(screen.albumId)
                }
            },
            onOpenCrop = { _, _ -> currentScreen = AppScreen.Crop(screen) },
            onOpenAlbum = { albumId -> currentScreen = AppScreen.AlbumDetail(albumId) }
        )
        AppScreen.Timer -> TimerScreen(onNavigateBack = { currentScreen = AppScreen.Home })
        AppScreen.Schedules -> SchedulesScreen(onNavigateBack = { currentScreen = AppScreen.Home })
        AppScreen.Settings -> SettingsScreen(header)
        AppScreen.Permissions -> PermissionScreen(
            onDone = { currentScreen = permissionsReturn }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainTabs(screen: AppScreen, navigate: (AppScreen) -> Unit) {
    val context = LocalContext.current
    val pages = listOf(
        AppScreen.Home to LanguageManager.t("Değişim", "Change", context),
        AppScreen.Albums to LanguageManager.t("Albümler", "Albums", context),
        AppScreen.Settings to LanguageManager.t("Ayarlar", "Settings", context)
    )
    val colors = MaterialTheme.colorScheme
    Column {
        TopAppBar(
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppBrandLogo(size = 32.dp, corner = 8.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("Makay Wallpaper", maxLines = 1)
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = colors.primaryContainer,
                titleContentColor = colors.onPrimaryContainer
            )
        )
        TabRow(
            selectedTabIndex = pages.indexOfFirst { it.first == screen }.coerceAtLeast(0),
            containerColor = colors.primaryContainer,
            contentColor = colors.onPrimaryContainer
        ) {
            pages.forEach { (page, label) ->
                Tab(selected = page == screen, onClick = { navigate(page) }) {
                    Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                        Text(label, style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }
    }
}
