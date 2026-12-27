package com.makay.wallpaper.util

import android.content.Context
import com.makay.wallpaper.data.AlbumRepository
import com.makay.wallpaper.data.WallpaperSettingsRepository
import com.makay.wallpaper.service.DoubleTapAccessibilityService

/**
 * Zamanlayıcı ile ilgili özelliklerin senkronu.
 *
 * - Uygulama içi özellikler (dokunma jestleri) zamanlayıcı ile birlikte otomatik açılıp kapanır.
 * - Sistem ayarları (canlı duvar kağıdı, erişilebilirlik) yalnız kullanıcı tarafından değiştirilebilir.
 *   Eksiklerse ilgili sistem ekranı açılır.
 */
object TimerFeatureSync {

    enum class Missing {
        ACTIVE_ALBUM,
        GESTURES,
        LIVE_WALLPAPER,
        ACCESSIBILITY
    }

    data class State(
        val gesturesEnabled: Boolean,
        val liveWallpaperActive: Boolean,
        val accessibilityEnabled: Boolean,
        val accessibilityConnected: Boolean,
        val hasActiveAlbum: Boolean
    ) {
        val missing: List<Missing>
            get() = buildList {
                if (!hasActiveAlbum) add(Missing.ACTIVE_ALBUM)
                if (!gesturesEnabled) add(Missing.GESTURES)
                if (!liveWallpaperActive) add(Missing.LIVE_WALLPAPER)
                if (!accessibilityEnabled) add(Missing.ACCESSIBILITY)
            }

        val allReady: Boolean get() = missing.isEmpty()
    }

    fun snapshot(context: Context): State {
        val app = context.applicationContext
        val settings = WallpaperSettingsRepository.getInstance(app)
        val albums = AlbumRepository.getInstance(app)
        val activeAlbum = settings.activeAlbumId.value?.let { albums.getById(it) }
        return State(
            gesturesEnabled = settings.gestures.value.enabled,
            liveWallpaperActive = LiveWallpaperHelper.isOurLiveWallpaperActive(app),
            accessibilityEnabled = DoubleTapAccessibilityService.isEnabled(app),
            accessibilityConnected = DoubleTapAccessibilityService.isConnected(),
            hasActiveAlbum = activeAlbum != null && activeAlbum.images.isNotEmpty()
        )
    }

    /** Zamanlayıcı açılınca uygulama içi ilgili özellikleri açar. */
    fun enableAppFeatures(context: Context) {
        val app = context.applicationContext
        val repo = WallpaperSettingsRepository.getInstance(app)
        if (!repo.gestures.value.enabled) {
            repo.setGestures(repo.gestures.value.copy(enabled = true))
        }
    }

    /** Zamanlayıcı kapanınca uygulama içi ilgili özellikleri kapatır. */
    fun disableAppFeatures(context: Context) {
        val app = context.applicationContext
        val repo = WallpaperSettingsRepository.getInstance(app)
        if (repo.gestures.value.enabled) {
            repo.setGestures(repo.gestures.value.copy(enabled = false))
        }
    }

    /** Sistem özelliğini açmak için ilgili ekranı açar. */
    fun openSystemSetup(context: Context, missing: Missing): Boolean = when (missing) {
        Missing.LIVE_WALLPAPER -> LiveWallpaperHelper.openLiveWallpaperSetup(context)
        Missing.ACCESSIBILITY -> {
            DoubleTapAccessibilityService.openAccessibilitySettings(context)
            true
        }
        else -> false
    }
}
