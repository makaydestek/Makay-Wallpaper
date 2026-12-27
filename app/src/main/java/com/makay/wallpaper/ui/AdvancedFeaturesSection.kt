package com.makay.wallpaper.ui

import android.app.TimePickerDialog
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.makay.wallpaper.core.WallpaperController
import com.makay.wallpaper.data.AlbumRepository
import com.makay.wallpaper.data.WallpaperSettingsRepository
import com.makay.wallpaper.domain.model.Album
import com.makay.wallpaper.domain.model.ImageEffects
import com.makay.wallpaper.domain.model.TransitionStyle
import com.makay.wallpaper.domain.model.QuietHoursSettings
import com.makay.wallpaper.util.BackupRestore
import com.makay.wallpaper.util.LanguageManager

@Composable
fun AdvancedFeaturesSection() {
    val context = LocalContext.current
    val settings = remember { WallpaperSettingsRepository.getInstance(context) }
    val albumsRepo = remember { AlbumRepository.getInstance(context) }
    val effects by settings.effects.collectAsState()
    val behavior by settings.behavior.collectAsState()
    val dayPart by settings.dayPart.collectAsState()
    val quietHours by settings.quietHours.collectAsState()
    val albumList by albumsRepo.albums.collectAsState()
    var backupMsg by remember { mutableStateOf<String?>(null) }

    fun updateQuietHours(value: QuietHoursSettings) {
        settings.setQuietHours(value)
        if (settings.timer.value.enabled) {
            com.makay.wallpaper.core.WallpaperScheduler.scheduleTimer(context)
        }
    }

    var controlNotifOn by remember {
        mutableStateOf(
            com.makay.wallpaper.util.WallpaperControlNotification.isEnabled(context) &&
                com.makay.wallpaper.util.PermissionHelper.hasNotificationPermission(context)
        )
    }
    val notifPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        controlNotifOn = granted
        com.makay.wallpaper.util.WallpaperControlNotification.setEnabled(context, granted)
        if (!granted) {
            android.widget.Toast.makeText(
                context,
                LanguageManager.t("Bildirim izni gerekli", "Notification permission required", context),
                android.widget.Toast.LENGTH_SHORT
            ).show()
        }
    }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(BackupRestore.ZIP_MIME)
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        backupMsg = if (BackupRestore.exportToUri(context, uri)) {
            LanguageManager.t(
                "Yedek kaydedildi (görseller dahil)",
                "Backup saved (includes images)",
                context
            )
        } else {
            LanguageManager.t("Yedek başarısız", "Backup failed", context)
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        backupMsg = if (BackupRestore.importFromUri(context, uri)) {
            LanguageManager.t("Geri yükleme tamam", "Restore complete", context)
        } else {
            LanguageManager.t("Geri yükleme başarısız", "Restore failed", context)
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            LanguageManager.t("Görsel efektler", "Image effects", context),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                EffectSlider(
                    LanguageManager.t("Bulanıklık", "Blur", context),
                    effects.blurRadius,
                    0f..25f
                ) { settings.setEffects(effects.copy(blurRadius = it)) }
                EffectSlider(
                    LanguageManager.t("Parlaklık (− karart / + aydınlat)", "Brightness", context),
                    effects.brightness,
                    -0.5f..0.5f
                ) { settings.setEffects(effects.copy(brightness = it)) }
                EffectSlider(
                    LanguageManager.t("Vinyet", "Vignette", context),
                    effects.vignette,
                    0f..1f
                ) { settings.setEffects(effects.copy(vignette = it)) }
                EffectSlider(
                    LanguageManager.t("Kontrast", "Contrast", context),
                    effects.contrast,
                    -0.5f..0.5f
                ) { settings.setEffects(effects.copy(contrast = it)) }
                EffectSlider(
                    LanguageManager.t("Doygunluk", "Saturation", context),
                    effects.saturation,
                    0f..2f
                ) { settings.setEffects(effects.copy(saturation = it)) }
                AdvTriggerRow(
                    LanguageManager.t("Gri ton", "Grayscale", context),
                    effects.grayscale
                ) { settings.setEffects(effects.copy(grayscale = it)) }
                TvActionButton(
                    onClick = {
                        settings.setEffects(ImageEffects())
                        WallpaperController.applyCurrent(context)
                    },
                    modifier = Modifier.fillMaxWidth().height(44.dp),
                    idle = MaterialTheme.colorScheme.secondary
                ) {
                    Text(LanguageManager.t("Efektleri sıfırla + uygula", "Reset effects + apply", context))
                }
                TvActionButton(
                    onClick = { WallpaperController.applyCurrent(context) },
                    modifier = Modifier.fillMaxWidth().height(44.dp),
                    idle = MaterialTheme.colorScheme.primary
                ) {
                    Text(LanguageManager.t("Efektlerle yeniden uygula", "Re-apply with effects", context))
                }
            }
        }

        Text(
            LanguageManager.t("Günün saatine göre albüm", "Time-of-day albums", context),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AdvTriggerRow(
                    LanguageManager.t("Saat dilimi albümleri açık", "Time-of-day albums on", context),
                    dayPart.enabled
                ) { settings.setDayPart(dayPart.copy(enabled = it)) }
                if (dayPart.enabled) {
                    DayPartPicker(
                        LanguageManager.t("Sabah (06–12)", "Morning (06–12)", context),
                        dayPart.morningAlbumId,
                        albumList
                    ) { settings.setDayPart(dayPart.copy(morningAlbumId = it)) }
                    DayPartPicker(
                        LanguageManager.t("Öğle (12–18)", "Afternoon (12–18)", context),
                        dayPart.afternoonAlbumId,
                        albumList
                    ) { settings.setDayPart(dayPart.copy(afternoonAlbumId = it)) }
                    DayPartPicker(
                        LanguageManager.t("Akşam (18–22)", "Evening (18–22)", context),
                        dayPart.eveningAlbumId,
                        albumList
                    ) { settings.setDayPart(dayPart.copy(eveningAlbumId = it)) }
                    DayPartPicker(
                        LanguageManager.t("Gece (22–06)", "Night (22–06)", context),
                        dayPart.nightAlbumId,
                        albumList
                    ) { settings.setDayPart(dayPart.copy(nightAlbumId = it)) }
                }
            }
        }

        Text(
            LanguageManager.t("Sessiz saatler", "Quiet hours", context),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AdvTriggerRow(
                    LanguageManager.t("Otomatik değişimi durdur", "Pause automatic changes", context),
                    quietHours.enabled
                ) { updateQuietHours(quietHours.copy(enabled = it)) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TvActionButton(
                        onClick = {
                            TimePickerDialog(context, { _, hour, minute ->
                                updateQuietHours(quietHours.copy(startMinute = hour * 60 + minute))
                            }, quietHours.startMinute / 60, quietHours.startMinute % 60, true).show()
                        },
                        modifier = Modifier.weight(1f).height(44.dp),
                        idle = MaterialTheme.colorScheme.secondary
                    ) {
                        Text("${LanguageManager.t("Başlangıç", "Starts", context)} %02d:%02d".format(quietHours.startMinute / 60, quietHours.startMinute % 60))
                    }
                    TvActionButton(
                        onClick = {
                            TimePickerDialog(context, { _, hour, minute ->
                                updateQuietHours(quietHours.copy(endMinute = hour * 60 + minute))
                            }, quietHours.endMinute / 60, quietHours.endMinute % 60, true).show()
                        },
                        modifier = Modifier.weight(1f).height(44.dp),
                        idle = MaterialTheme.colorScheme.secondary
                    ) {
                        Text("${LanguageManager.t("Bitiş", "Ends", context)} %02d:%02d".format(quietHours.endMinute / 60, quietHours.endMinute % 60))
                    }
                }
                Text(
                    LanguageManager.t("Bu aralıkta otomatik değişim yapılmaz; elle değiştirme çalışmaya devam eder.", "Automatic changes pause during this window; manual changes still work.", context),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Text(
            LanguageManager.t("Davranış", "Behavior", context),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AdvTriggerRow(
                    LanguageManager.t(
                        "Yatay modda değiştirmeyi durdur",
                        "Pause changes in landscape",
                        context
                    ),
                    behavior.pauseInLandscape
                ) { settings.setBehavior(behavior.copy(pauseInLandscape = it)) }
                Text(
                    LanguageManager.t("Geçiş (canlı WP)", "Transition (live WP)", context),
                    fontWeight = FontWeight.SemiBold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = behavior.transition == TransitionStyle.NONE,
                        onClick = {
                            settings.setBehavior(behavior.copy(transition = TransitionStyle.NONE))
                        },
                        label = { Text(LanguageManager.t("Yok", "None", context)) }
                    )
                    FilterChip(
                        selected = behavior.transition == TransitionStyle.FADE,
                        onClick = {
                            settings.setBehavior(behavior.copy(transition = TransitionStyle.FADE))
                        },
                        label = { Text(LanguageManager.t("Fade", "Fade", context)) }
                    )
                }
            }
        }

        Text(
            LanguageManager.t("Hızlı kontroller", "Quick controls", context),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    LanguageManager.t(
                        "Bildirim çubuğundan sonraki / önceki / albüm değiştir. Hızlı Ayarlar'a " +
                            "Sonraki duvar kâğıdı kutucuğunu da ekleyebilirsiniz.",
                        "Change next / previous / album from the notification shade. Add the " +
                            "Next wallpaper tile from Quick Settings for one-tap access.",
                        context
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                AdvTriggerRow(
                    LanguageManager.t(
                        "Kontrol bildirimi",
                        "Control notification",
                        context
                    ),
                    controlNotifOn
                ) {
                    if (it &&
                        android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
                        !com.makay.wallpaper.util.PermissionHelper.hasNotificationPermission(context)
                    ) {
                        notifPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        controlNotifOn = it
                        com.makay.wallpaper.util.WallpaperControlNotification.setEnabled(context, it)
                    }
                }
            }
        }

        Text(
            LanguageManager.t("Yedekleme", "Backup", context),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    LanguageManager.t(
                        "Albümler, ayarlar ve görseller zip olarak dışa/içe aktarılır. " +
                            "Eski JSON yedekler de açılır.",
                        "Albums, settings and images export/import as zip. " +
                            "Legacy JSON backups still open.",
                        context
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TvActionButton(
                    onClick = { exportLauncher.launch(BackupRestore.ZIP_SUGGESTED_NAME) },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    idle = MaterialTheme.colorScheme.primary
                ) {
                    Text(LanguageManager.t("Yedek al", "Export backup", context))
                }
                TvActionButton(
                    onClick = {
                        importLauncher.launch(
                            arrayOf(
                                "application/zip",
                                "application/json",
                                "*/*"
                            )
                        )
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    idle = MaterialTheme.colorScheme.secondary
                ) {
                    Text(LanguageManager.t("Yedekten geri yükle", "Restore backup", context))
                }
                backupMsg?.let { msg ->
                    Text(msg, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        HorizontalDivider()
    }
}

@Composable
private fun EffectSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Text(label, style = MaterialTheme.typography.bodyMedium)
    Slider(value = value, onValueChange = onChange, valueRange = range)
}

@Composable
private fun AdvTriggerRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    TvFocusRow(onClick = { onChange(!checked) }) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            modifier = Modifier.tvSkipChildFocus()
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DayPartPicker(
    label: String,
    selectedId: String?,
    albums: List<Album>,
    onSelect: (String?) -> Unit
) {
    val context = LocalContext.current
    Text(label, fontWeight = FontWeight.SemiBold)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        FilterChip(
            selected = selectedId == null,
            onClick = { onSelect(null) },
            label = { Text(LanguageManager.t("Yok", "None", context)) }
        )
        albums.forEach { a ->
            FilterChip(
                selected = selectedId == a.id,
                onClick = { onSelect(a.id) },
                label = { Text(a.name) }
            )
        }
    }
}
