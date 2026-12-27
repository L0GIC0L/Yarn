package com.l0gic0l.materialaudiobook.ui.settings

import android.content.Intent
import android.os.Build
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.AutoDelete
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Brightness4
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.EventBusy
import androidx.compose.material.icons.rounded.EventRepeat
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Headset
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InvertColors
import androidx.compose.material.icons.rounded.MotionPhotosOff
import androidx.compose.material.icons.rounded.Nightlight
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.RoundedCorner
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.l0gic0l.materialaudiobook.BuildConfig
import com.l0gic0l.materialaudiobook.data.AccentColor
import com.l0gic0l.materialaudiobook.data.Backdrop
import com.l0gic0l.materialaudiobook.data.Contrast
import com.l0gic0l.materialaudiobook.data.Corners
import com.l0gic0l.materialaudiobook.data.HapticStrength
import com.l0gic0l.materialaudiobook.data.IconShape
import com.l0gic0l.materialaudiobook.data.MotionSpeed
import com.l0gic0l.materialaudiobook.data.MotionStyle
import com.l0gic0l.materialaudiobook.data.PaletteStyle
import com.l0gic0l.materialaudiobook.data.PhoneFolder
import com.l0gic0l.materialaudiobook.data.PickFolder
import com.l0gic0l.materialaudiobook.data.ScreenTransition
import com.l0gic0l.materialaudiobook.data.SkipKind
import com.l0gic0l.materialaudiobook.data.SoundShape
import com.l0gic0l.materialaudiobook.data.StartPage
import com.l0gic0l.materialaudiobook.data.ThemeMode
import com.l0gic0l.materialaudiobook.source.Place
import com.l0gic0l.materialaudiobook.ui.AppModel
import com.l0gic0l.materialaudiobook.ui.components.PageColumns
import com.l0gic0l.materialaudiobook.ui.components.PageScaffold
import com.l0gic0l.materialaudiobook.ui.expressive.SectionTitle
import com.l0gic0l.materialaudiobook.ui.expressive.Stack
import com.l0gic0l.materialaudiobook.ui.times
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun SettingsScreen(model: AppModel, onServer: () -> Unit = {}) {
    val shelf by model.shelf.collectAsStateWithLifecycle()
    val p = shelf.prefs
    val sources = shelf.sources
    val change = model::prefs
    val context = LocalContext.current
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { if (it != null) model.export(it) }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) model.import(it) }

    val backups = rememberLauncherForActivityResult(PickFolder()) { if (it != null) model.backupTo(it) }
    val log = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { if (it != null) model.exportLog(it) }
    val folder = rememberLauncherForActivityResult(PickFolder()) { if (it != null) model.downloadTo(it) }

    PageScaffold("Settings", null) { inside ->
        PageColumns(inside, {
            Section(
                "Listening",
                { Pick("Skip back", "Seconds for one press", Icons.Rounded.FastRewind, BACK, p.back, { "$it s" }) { v -> change { copy(back = v) } } },
                { Pick("Skip forward", "Seconds for one press", Icons.Rounded.FastForward, FORWARD, p.forward, { "$it s" }) { v -> change { copy(forward = v) } } },
                { Pick("Speed of new books", "Each book can have its own", Icons.Rounded.Speed, SPEEDS, p.speed, ::times) { v -> change { copy(speed = v) } } },
                { SwitchRow("Rewind after a pause", "The longer the pause, the further back", Icons.Rounded.Replay, p.smartRewind) { v -> change { copy(smartRewind = v) } } },
                { SwitchRow("Headset buttons skip seconds", "Off, next and previous change the chapter", Icons.Rounded.Headset, p.headsetSkips) { v -> change { copy(headsetSkips = v) } } },
                { Pick("Goal for each day", "In minutes", Icons.Rounded.Flag, GOALS, p.goalMinutes, { "$it" }) { v -> change { copy(goalMinutes = v) } } },
            )
            Section(
                "Falling asleep",
                { SwitchRow("Get quieter at the end", "Over the last 20 seconds", Icons.AutoMirrored.Rounded.VolumeUp, p.sleepFade) { v -> change { copy(sleepFade = v) } } },
                { SwitchRow("Shake to start again", "When the timer is running", Icons.Rounded.Vibration, p.sleepShake) { v -> change { copy(sleepShake = v) } } },
                { SwitchRow("Bedtime", "The timer starts by itself at night, for ${p.sleepMinutes} minutes", Icons.Rounded.Bedtime, p.bedtime) { v -> change { copy(bedtime = v) } } },
                *(if (!p.bedtime) emptyArray() else arrayOf<@Composable () -> Unit>(
                    { Pick("From", null, Icons.Rounded.Nightlight, EVENING, p.bedFrom, ::hour) { v -> change { copy(bedFrom = v) } } },
                    { Pick("Until", null, Icons.Rounded.WbSunny, MORNING, p.bedTo, ::hour) { v -> change { copy(bedTo = v) } } },
                )),
            )
            Section(
                "Where to find books",
                *Place.entries.map { k -> (@Composable { SwitchRow(k.label, k.about, Icons.Rounded.Explore, k.name !in p.hidden) { v -> if (v || p.hidden.size < Place.entries.size - 1) change { copy(hidden = if (v) hidden - k.name else hidden + k.name) } else model.tell("One of them has to stay") } }) }.toTypedArray(),
                *sources.map { k -> (@Composable { ActionRow(k.name, "${k.kind.label}. Touch to remove.", Icons.Rounded.Dns) { model.library.removeSource(k.id); model.tell("Removed ${k.name}", "Undo") { model.library.addSource(k) } } }) }.toTypedArray(),
                { ActionRow("Add a server or catalog", "Audiobookshelf, Jellyfin, a web folder, or any catalog that speaks OPDS", Icons.Rounded.Add, onServer) },
            )
            Section(
                "Downloads",
                { ActionRow(if (p.folder.isEmpty()) "Choose a folder" else PhoneFolder.nameOf(p.folder), if (p.folder.isEmpty()) "New downloads are inside the app now, and go when it is removed" else "New downloads go here. Touch to choose another folder.", Icons.Rounded.Folder) { folder.launch(null) } },
                *(if (p.folder.isEmpty()) emptyArray() else arrayOf<@Composable () -> Unit>({ ActionRow("Keep downloads inside the app", "What is in the folder stays there", Icons.Rounded.FolderOff) { model.downloadTo(null) } })),
                { SwitchRow("On Wi-Fi only", null, Icons.Rounded.Wifi, p.wifiOnly) { v -> change { copy(wifiOnly = v) } } },
                { SwitchRow("Download what I add", null, Icons.Rounded.DownloadForOffline, p.downloadOnAdd) { v -> change { copy(downloadOnAdd = v) } } },
                { SwitchRow("Delete finished books", "The download only. The book stays in the library.", Icons.Rounded.AutoDelete, p.deleteFinished) { v -> change { copy(deleteFinished = v) } } },
                { SwitchRow("Smaller files", "From LibriVox, 64 instead of 128 kbit/s", Icons.Rounded.SdStorage, p.smallFiles) { v -> change { copy(smallFiles = v) } } },
                { ActionRow("Update yt-dlp", "The part that fetches audio from YouTube. It checks every week by itself.", Icons.Rounded.Update, model::updateYouTube) },
            )
            Section(
                "Backup",
                { ActionRow("Save a backup", "Books, places, bookmarks and settings. Not the audio, nor the keys of servers.", Icons.Rounded.Backup) { save.launch("material-audiobook.json") } },
                { ActionRow("Restore a backup", "Adds to what is here", Icons.Rounded.Restore) { load.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) } },
                {
                    ActionRow(
                        if (p.backupTo.isEmpty()) "Back up by itself" else "Backups go to ${PhoneFolder.nameOf(p.backupTo)}",
                        when {
                            p.backupTo.isEmpty() -> "Choose a folder, and a new backup is there every week"
                            p.backupTrouble.isNotEmpty() -> p.backupTrouble
                            p.backedUp == 0L -> "The first one is on its way"
                            else -> "Last one ${DateUtils.getRelativeTimeSpanString(p.backedUp, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)}. The newest 5 stay."
                        }, Icons.Rounded.EventRepeat,
                    ) { backups.launch(null) }
                },
                *(if (p.backupTo.isEmpty()) emptyArray() else arrayOf<@Composable () -> Unit>(
                    { Pick("How often", null, Icons.Rounded.Schedule, DAYS, p.backupDays, { if (it == 1) "Daily" else if (it == 7) "Weekly" else "Monthly" }, model::backupEvery) },
                    { SwitchRow("The log as well", "Beside each backup", Icons.AutoMirrored.Rounded.Article, p.backupLog) { v -> change { copy(backupLog = v) } } },
                    { ActionRow("Stop backing up by itself", "What is in the folder stays there", Icons.Rounded.EventBusy) { model.backupTo(null) } },
                )),
                { ActionRow("Save the log", "What the app did and what went wrong. Titles and addresses are in it, but no passwords.", Icons.AutoMirrored.Rounded.Article) { log.launch("material-audiobook-log.txt") } },
            )
        }, {
            Section(
                "Skip in YouTube videos",
                *SkipKind.entries.map { k -> (@Composable { SwitchRow(k.label, k.about, Icons.Rounded.SkipNext, k in p.skips) { v -> change { copy(skips = if (v) skips + k else skips - k) } } }) }.toTypedArray(),
                { ActionRow("Marked by the people of SponsorBlock", "sponsor.ajay.app, CC BY-NC-SA 4.0. It learns only the start of a code that many videos share.", Icons.Rounded.Groups) { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, "https://sponsor.ajay.app".toUri())) } } },
            )
            Section(
                "Look",
                { Pick("Theme", null, Icons.Rounded.Brightness4, ThemeMode.entries, p.theme, { it.name.lowercase().replaceFirstChar(Char::uppercase) }) { v -> change { copy(theme = v) } } },
                { SwitchRow("Colors from the cover", "Every book has its own", Icons.Rounded.Image, p.coverColor) { v -> change { copy(coverColor = v) } } },
                { SwitchRow("Colors from the wallpaper", if (Build.VERSION.SDK_INT < 31) "From Android 12 on" else null, Icons.Rounded.Wallpaper, p.dynamicColor, enabled = Build.VERSION.SDK_INT >= 31) { v -> change { copy(dynamicColor = v) } } },
                { AccentRow(p.accent, p.customHue, !p.dynamicColor || Build.VERSION.SDK_INT < 31, { v -> change { copy(accent = v, customHue = if (v == AccentColor.CUSTOM && accent != AccentColor.CUSTOM) accentHue else customHue) } }) { v -> change { copy(customHue = v) } } },
                { Pick("Palette", null, Icons.Rounded.ColorLens, PaletteStyle.entries, p.palette, { it.label }) { v -> change { copy(palette = v) } } },
                { SwitchRow("Pure black", "In the dark theme", Icons.Rounded.InvertColors, p.pureBlack) { v -> change { copy(pureBlack = v) } } },
                { Pick("Contrast", null, Icons.Rounded.Contrast, Contrast.entries, p.contrast, { it.label }) { v -> change { copy(contrast = v) } } },
                { Pick("Corners", null, Icons.Rounded.RoundedCorner, Corners.entries, p.corners, { it.label }) { v -> change { copy(corners = v) } } },
                { Pick("Icon shapes", null, Icons.Rounded.Category, IconShape.entries, p.iconShape, { it.label }) { v -> change { copy(iconShape = v) } } },
                { Pick("Background", "What drifts behind the Listen page", Icons.Rounded.BlurOn, Backdrop.entries, p.backdrop, { it.label }) { v -> change { copy(backdrop = v) } } },
            )
            Section(
                "Motion",
                { Pick("Springs", null, Icons.Rounded.Animation, MotionStyle.entries, p.motion, { it.label }) { v -> change { copy(motion = v) } } },
                { Pick("Pace", null, Icons.Rounded.Speed, MotionSpeed.entries, p.motionSpeed, { it.label }) { v -> change { copy(motionSpeed = v) } } },
                { Pick("Pages open", null, Icons.Rounded.Slideshow, ScreenTransition.entries, p.transition, { it.label }) { v -> change { copy(transition = v) } } },
                { SwitchRow("Reduce motion", "Nothing moves by itself", Icons.Rounded.MotionPhotosOff, p.reduceMotion) { v -> change { copy(reduceMotion = v) } } },
                { Pick("Vibration", null, Icons.Rounded.Vibration, HapticStrength.entries, p.haptics, { it.label }) { v -> change { copy(haptics = v) } } },
            )
            Section(
                "App",
                { Pick("Open at", "From the next start on", Icons.Rounded.Home, StartPage.entries, p.start, { it.label }) { v -> change { copy(start = v) } } },
                { Pick("Sound", "Which pitches come out stronger", Icons.Rounded.GraphicEq, SoundShape.entries, p.sound, { it.label }) { v -> change { copy(sound = v) } } },
            )
            Section(
                "About",
                { ActionRow("Material Audiobook ${BuildConfig.VERSION_NAME}", "Free software under the GPL 3. Books by LibriVox, kept by the Internet Archive.", Icons.Rounded.Code) { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, "https://github.com/L0GIC0L/material-audiobook".toUri())) } } },
            )
        })
    }
}

private val BACK = listOf(5, 10, 15, 30)
private val FORWARD = listOf(10, 15, 30, 60)
private val SPEEDS = listOf(1f, 1.2f, 1.5f, 2f)
private val EVENING = listOf(20, 21, 22, 23)
private val MORNING = listOf(5, 6, 7, 8)
private val DAYS = listOf(1, 7, 30)
private fun hour(h: Int) = LocalTime.of(h, 0).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
private val GOALS = listOf(15, 30, 45, 60)

@Composable
private fun <T> Pick(title: String, about: String?, icon: ImageVector, options: List<T>, value: T, label: (T) -> String, onPick: (T) -> Unit) =
    ChoiceRow(title, about, icon, options.map(label), options.indexOf(value)) { onPick(options[it]) }

@Composable
private fun Section(title: String, vararg rows: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle(title)
        Stack(rows.toList()) { row, shape -> Surface(shape = shape, color = MaterialTheme.colorScheme.surfaceContainer) { row() } }
    }
}
