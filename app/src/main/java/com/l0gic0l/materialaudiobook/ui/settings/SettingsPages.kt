package com.l0gic0l.materialaudiobook.ui.settings

import com.l0gic0l.materialaudiobook.work.Writing
import com.l0gic0l.materialaudiobook.work.Fetching
import com.l0gic0l.materialaudiobook.data.Noise
import android.os.Build
import android.text.format.DateUtils
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.automirrored.rounded.LibraryBooks
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import com.l0gic0l.materialaudiobook.BuildConfig
import com.l0gic0l.materialaudiobook.data.AccentColor
import com.l0gic0l.materialaudiobook.data.Backdrop
import com.l0gic0l.materialaudiobook.data.Contrast
import com.l0gic0l.materialaudiobook.data.Corners
import com.l0gic0l.materialaudiobook.data.CoverSize
import com.l0gic0l.materialaudiobook.data.Ear
import com.l0gic0l.materialaudiobook.data.HapticStrength
import com.l0gic0l.materialaudiobook.data.IconShape
import com.l0gic0l.materialaudiobook.data.MotionSpeed
import com.l0gic0l.materialaudiobook.data.MotionStyle
import com.l0gic0l.materialaudiobook.data.PaletteStyle
import com.l0gic0l.materialaudiobook.data.PhoneFolder
import com.l0gic0l.materialaudiobook.data.Rewind
import com.l0gic0l.materialaudiobook.data.ScreenTransition
import com.l0gic0l.materialaudiobook.data.ShakeForce
import com.l0gic0l.materialaudiobook.data.Shelf
import com.l0gic0l.materialaudiobook.data.ShelfSort
import com.l0gic0l.materialaudiobook.data.SkipKind
import com.l0gic0l.materialaudiobook.data.SoundShape
import com.l0gic0l.materialaudiobook.data.StartPage
import com.l0gic0l.materialaudiobook.data.TextSize
import com.l0gic0l.materialaudiobook.data.ThemeMode
import com.l0gic0l.materialaudiobook.data.UiPrefs
import com.l0gic0l.materialaudiobook.said.Getting
import com.l0gic0l.materialaudiobook.source.Place
import com.l0gic0l.materialaudiobook.ui.AppModel
import com.l0gic0l.materialaudiobook.ui.megabytes
import com.l0gic0l.materialaudiobook.ui.times
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** One setting. The search looks through [title] and [words]. */
internal class SettingRow(val title: String, val words: String, val content: @Composable () -> Unit)

internal class SettingGroup(val title: String?, val rows: List<SettingRow>)

/** One page of Settings. [turn] is how far round the color wheel its colors are from the theme's own. */
internal class SettingPage(val id: String, val title: String, val summary: String, val icon: ImageVector, val turn: Float, val groups: List<SettingGroup>)

/** What rows ask of the screen they are on. */
internal class SettingsActions(
    val save: () -> Unit = {}, val load: () -> Unit = {}, val backups: () -> Unit = {}, val log: () -> Unit = {}, val folder: () -> Unit = {}, val server: () -> Unit = {}, val reset: () -> Unit = {},
    val browse: (String) -> Unit = {},
)

/** The speech models on the phone, and the one on its way. */
internal class Ears(val there: Set<Ear> = emptySet(), val getting: Getting? = null, /** How writing down the downloads goes. */ val writing: Fetching? = null, /** How many books are downloaded, and how many of them are written down. */ val books: Int = 0, val written: Int = 0)

private class Rows(private val change: (UiPrefs.() -> UiPrefs) -> Unit) {
    val list = mutableListOf<SettingRow>()

    fun row(title: String, words: String = "", content: @Composable () -> Unit) { list += SettingRow(title, words, content) }
    fun switch(title: String, about: String?, icon: ImageVector, on: Boolean, enabled: Boolean = true, set: UiPrefs.(Boolean) -> UiPrefs) = row(title, about.orEmpty()) { SwitchRow(title, about, icon, on, enabled) { v -> change { set(v) } } }
    fun <T> pick(title: String, about: String?, icon: ImageVector, options: List<T>, now: T, label: (T) -> String, set: UiPrefs.(T) -> UiPrefs) = choose(title, about, icon, options, now, label) { v -> change { set(v) } }
    fun <T> choose(title: String, about: String?, icon: ImageVector, options: List<T>, now: T, label: (T) -> String, onPick: (T) -> Unit) = row(title, about.orEmpty() + " " + options.joinToString(" ", transform = label)) { ChoiceRow(title, about, icon, options.map(label), options.indexOf(now)) { onPick(options[it]) } }
    fun action(title: String, about: String?, icon: ImageVector, onClick: () -> Unit) = row(title, about.orEmpty()) { ActionRow(title, about, icon, onClick) }
}

/** Everything that can be set, by page. */
internal fun settingsPages(shelf: Shelf, model: AppModel, act: SettingsActions, ears: Ears = Ears()): List<SettingPage> {
    val p = shelf.prefs
    fun group(title: String?, rows: Rows.() -> Unit) = SettingGroup(title, Rows(model::prefs).apply(rows).list)
    return listOf(
        SettingPage("playing", "Playing", "Skips, speed, pauses, headsets", Icons.Rounded.PlayCircle, 0f, listOf(
            group("Skips and speed") {
                pick("Skip back", "Seconds for one press", Icons.Rounded.FastRewind, listOf(5, 10, 15, 30, 60), p.back, { "$it" }) { copy(back = it) }
                pick("Skip forward", "Seconds for one press", Icons.Rounded.FastForward, listOf(10, 15, 30, 60, 90), p.forward, { "$it" }) { copy(forward = it) }
                pick("Speed of new books", "Each book can have its own", Icons.Rounded.Speed, listOf(1f, 1.2f, 1.5f, 1.8f, 2f), p.speed, ::times) { copy(speed = it) }
            },
            group("Pauses") {
                switch("Rewind after a pause", "The longer the pause, the further back", Icons.Rounded.Replay, p.smartRewind) { copy(smartRewind = it) }
                if (p.smartRewind) pick("How far back", null, Icons.Rounded.History, Rewind.entries, p.rewind, { it.label }) { copy(rewind = it) }
                switch("Pause when headphones come off", null, Icons.Rounded.HeadsetOff, p.unplugPause) { copy(unplugPause = it) }
                switch("Play over other apps", "Off, a book pauses for calls and videos", Icons.Rounded.Layers, p.playOver) { copy(playOver = it) }
            },
            group("Next") {
                switch("Go on with the series", "When a book ends, the next one starts", Icons.AutoMirrored.Rounded.LibraryBooks, p.nextInSeries) { copy(nextInSeries = it) }
                switch("Headset buttons skip seconds", "Off, next and previous change the chapter", Icons.Rounded.Headset, p.headsetSkips) { copy(headsetSkips = it) }
                pick("Goal for each day", "In minutes", Icons.Rounded.Flag, listOf(15, 30, 45, 60, 90), p.goalMinutes, { "$it" }) { copy(goalMinutes = it) }
            },
        )),
        SettingPage("player", "Player", "What the big player shows", Icons.Rounded.SmartDisplay, 25f, listOf(group(null) {
            pick("The bar shows", null, Icons.Rounded.LinearScale, listOf(false, true), p.wholeBar, { if (it) "Whole book" else "Chapter" }) { copy(wholeBar = it) }
            switch("Time left at your speed", "Off, it is the length of the recording", Icons.Rounded.Timelapse, p.realTime) { copy(realTime = it) }
            switch("Keep the screen on", "While the player is open", Icons.Rounded.LightMode, p.awake) { copy(awake = it) }
            switch("Turning shapes", "Behind the cover, while there is sound", Icons.Rounded.Interests, p.spin) { copy(spin = it) }
            switch("Colors from the cover", "Every book has its own", Icons.Rounded.Image, p.coverColor) { copy(coverColor = it) }
        })),
        SettingPage("words", "Read along", "Words on the screen, speech model", Icons.Rounded.Lyrics, 40f, listOf(
            group("Words") {
                switch("Words instead of the cover", "The player shows what is said, word by word", Icons.Rounded.Lyrics, p.readAlong) { copy(readAlong = it) }
                pick("Size of the words", null, Icons.Rounded.FormatSize, TextSize.entries, p.textSize, { it.label }) { copy(textSize = it) }
                switch("Use the captions of videos", "Where YouTube has them. Off, the phone always listens for itself.", Icons.Rounded.ClosedCaption, p.captions) { copy(captions = it) }
            },
            group("Ahead of time") {
                val w = ears.writing
                action(
                    "Write down my downloads",
                    when {
                        w?.trouble != null -> w.trouble
                        w != null && w.waiting -> if (p.writeCharging) "Waits for the charger. Touch to stop." else "About to begin. Touch to stop."
                        w != null -> "${(w.part * 100).toInt()}% is done. Touch to stop."
                        ears.books == 0 -> "Nothing is downloaded yet"
                        ears.written == ears.books -> "All ${ears.books} are written down, so reading along needs no more power"
                        else -> "${ears.written} of ${ears.books} books are done. Reading along needs hardly any power once they are."
                    }, if (ears.books > 0 && ears.written == ears.books) Icons.Rounded.CheckCircle else Icons.Rounded.AutoStories,
                ) { if (w != null && w.trouble == null) model.app.writing.stop(Writing.ALL) else if (ears.books > 0) model.writeDownloads() }
                row("Only while charging", "Writing down whole books") { SwitchRow("Only while charging", "Off, it begins at once", Icons.Rounded.BatteryChargingFull, p.writeCharging) { v -> model.prefs { copy(writeCharging = v) }; if (w?.waiting == true && w.trouble == null) model.app.writing.startAll() } }
                switch("New downloads as well", "They are written down without asking", Icons.Rounded.AutoMode, p.writeNew) { copy(writeNew = it) }
                switch("Keep the words with the backups", if (p.backupTo.isEmpty()) "Needs a folder, under Backup and log. They are in the app in any case." else "In ${PhoneFolder.nameOf(p.backupTo)}, as one file", Icons.Rounded.FolderZip, p.backupWords) { copy(backupWords = it) }
            },
            group("Who listens") {
                val getting = ears.getting
                for (e in Ear.entries) {
                    val have = e in ears.there
                    val fetching = getting?.takeIf { it.ear == e }
                    action(
                        "Speech model: ${e.label}",
                        when {
                            fetching?.trouble != null -> fetching.trouble
                            fetching != null -> if (fetching.unpacking) "Unpacking" else "Fetching, ${(fetching.part * 100).toInt()}%. Touch to stop."
                            have && e == p.ear -> "In use. ${e.about}."
                            have -> "On the phone. Touch to use it."
                            !model.app.voices.fits(e) -> "Needs a phone with more memory"
                            else -> "${e.about.trimEnd('.')}. Touch to fetch ${megabytes(e.bytes)}."
                        }, if (have && e == p.ear) Icons.Rounded.CheckCircle else Icons.Rounded.Hearing,
                    ) { if (fetching != null && fetching.trouble == null) model.app.voices.stop() else if (model.app.voices.fits(e)) model.getEar(e) }
                }
                for (e in ears.there.sorted()) action("Delete the model for ${e.label}", "What it wrote down stays", Icons.Rounded.Delete) { model.app.voices.delete(e) }
            },
        )),
        SettingPage("sound", "Sound", "Rain and noise, volume, equalizer", Icons.Rounded.GraphicEq, 55f, listOf(group(null) {
            pick("Equalizer", "Which pitches come out stronger", Icons.Rounded.Equalizer, SoundShape.entries, p.sound, { it.label }) { copy(sound = it) }
            pick("Louder", "For quiet recordings, in decibels", Icons.AutoMirrored.Rounded.VolumeUp, listOf(0, 1, 2, 3, 4), p.boost, { if (it == 0) "Off" else "+${it * 3}" }) { copy(boost = it) }
            switch("Even volume", "Quiet and loud recordings come out alike", Icons.Rounded.Balance, p.evenVolume) { copy(evenVolume = it) }
            pick("Background sound", "Behind the book, made by the app itself", Icons.Rounded.Grain, Noise.entries, p.noise, { it.label }) { copy(noise = it) }
            if (p.noise != Noise.NONE) row("How loud the background is", "") { PercentRow("How loud the background is", null, Icons.AutoMirrored.Rounded.VolumeUp, p.noiseLevel, 5..100) { v -> model.prefs { copy(noiseLevel = v) } } }
            switch("Skip silence", "Shortens long pauses of the reader", Icons.Rounded.Compress, p.skipSilence) { copy(skipSilence = it) }
        })),
        SettingPage("sleep", "Falling asleep", "Timer, bedtime, shake to go on", Icons.Rounded.Bedtime, 85f, listOf(
            group("When the timer runs out") {
                switch("Get quieter at the end", null, Icons.AutoMirrored.Rounded.VolumeUp, p.sleepFade) { copy(sleepFade = it) }
                if (p.sleepFade) pick("Quieter over", "In seconds", Icons.Rounded.HourglassBottom, listOf(10, 20, 60, 120), p.fadeSeconds, { "$it" }) { copy(fadeSeconds = it) }
                pick("Then go back", "In minutes, as you may have slept already", Icons.Rounded.Replay, listOf(0, 1, 3, 5, 10), p.sleepBack, { if (it == 0) "Off" else "$it" }) { copy(sleepBack = it) }
            },
            group("Still awake") {
                switch("Shake to start again", "When the timer is running", Icons.Rounded.Vibration, p.sleepShake) { copy(sleepShake = it) }
                if (p.sleepShake) pick("How hard", null, Icons.Rounded.EdgesensorHigh, ShakeForce.entries, p.shake, { it.label }) { copy(shake = it) }
            },
            group("Every night") {
                switch("Bedtime", "The timer starts by itself at night", Icons.Rounded.Bedtime, p.bedtime) { copy(bedtime = it) }
                if (p.bedtime) {
                    pick("Minutes", null, Icons.Rounded.Timer, listOf(15, 30, 45, 60), p.sleepMinutes, { "$it" }) { copy(sleepMinutes = it) }
                    pick("From", null, Icons.Rounded.Nightlight, listOf(20, 21, 22, 23), p.bedFrom, ::hour) { copy(bedFrom = it) }
                    pick("Until", null, Icons.Rounded.WbSunny, listOf(5, 6, 7, 8), p.bedTo, ::hour) { copy(bedTo = it) }
                }
            },
        )),
        SettingPage("library", "Library", "Grid, order, series, finished books", Icons.AutoMirrored.Rounded.LibraryBooks, 130f, listOf(group(null) {
            pick("Show books as", null, Icons.Rounded.GridView, listOf(true, false), p.grid, { if (it) "Grid" else "List" }) { copy(grid = it) }
            if (p.grid) pick("Covers", null, Icons.Rounded.PhotoSizeSelectLarge, CoverSize.entries, p.coverSize, { it.label }) { copy(coverSize = it) }
            pick("Order", null, Icons.AutoMirrored.Rounded.Sort, ShelfSort.entries, p.sort, { it.label.removePrefix("Recently ").replaceFirstChar(Char::uppercase) }) { copy(sort = it) }
            switch("Series as one", "The books of a series share one place", Icons.Rounded.AutoAwesomeMotion, p.stacks) { copy(stacks = it) }
            switch("Hide finished books", "The Finished filter and a search still show them", Icons.Rounded.VisibilityOff, p.hideFinished) { copy(hideFinished = it) }
            pick("Open the app at", "From the next start on", Icons.Rounded.Home, StartPage.entries, p.start, { it.label }) { copy(start = it) }
        })),
        SettingPage("sources", "Where to find books", "Places on Discover, servers, catalogs", Icons.Rounded.Explore, 165f, listOf(
            group("Your servers and catalogs") {
                for (k in shelf.sources) action(k.name, "${k.kind.label}. Touch to remove.", Icons.Rounded.Dns) { model.library.removeSource(k.id); model.tell("Removed ${k.name}", "Undo") { model.library.addSource(k) } }
                action("Add a server or catalog", "Audiobookshelf, Jellyfin, a web folder, or any catalog that speaks OPDS", Icons.Rounded.Add, act.server)
            },
            group("Podcasts") { switch("Tell me about new episodes", "Looks twice a day", Icons.Rounded.Notifications, p.newEpisodes) { copy(newEpisodes = it) } },
            group("On Discover") {
                for (k in Place.entries) row(k.label, k.about) { SwitchRow(k.label, k.about, Icons.Rounded.Explore, k.name !in p.hidden) { v -> if (v || p.hidden.size < Place.entries.size - 1) model.prefs { copy(hidden = if (v) hidden - k.name else hidden + k.name) } else model.tell("One of them has to stay") } }
            },
        )),
        SettingPage("youtube", "YouTube", "What to skip in videos, yt-dlp", Icons.Rounded.OndemandVideo, 200f, listOf(
            group("Skip in videos") {
                for (k in SkipKind.entries) switch(k.label, k.about, Icons.Rounded.SkipNext, k in p.skips) { copy(skips = if (it) skips + k else skips - k) }
                action("Marked by the people of SponsorBlock", "sponsor.ajay.app, CC BY-NC-SA 4.0. It learns only the start of a code that many videos share.", Icons.Rounded.Groups) { act.browse("https://sponsor.ajay.app") }
            },
            group("When videos do not play") { action("Update yt-dlp", "The part that fetches audio from YouTube. It checks every week by itself.", Icons.Rounded.Update, model::updateYouTube) },
        )),
        SettingPage("downloads", "Downloads and storage", "Folder, Wi-Fi, streamed audio", Icons.Rounded.Download, 235f, listOf(
            group("Where") {
                action(if (p.folder.isEmpty()) "Choose a folder" else PhoneFolder.nameOf(p.folder), if (p.folder.isEmpty()) "New downloads are inside the app now, and go when it is removed" else "New downloads go here. Touch to choose another folder.", Icons.Rounded.Folder, act.folder)
                if (p.folder.isNotEmpty()) action("Keep downloads inside the app", "What is in the folder stays there", Icons.Rounded.FolderOff) { model.downloadTo(null) }
            },
            group("When") {
                switch("On Wi-Fi only", null, Icons.Rounded.Wifi, p.wifiOnly) { copy(wifiOnly = it) }
                pick("Keep the next parts here", "Fetched while you listen, and cleared once heard", Icons.Rounded.AutoMode, listOf(0, 1, 3, 5, 10), p.ahead, { if (it == 0) "Off" else "$it" }) { copy(ahead = it) }
                switch("Download what I add", null, Icons.Rounded.DownloadForOffline, p.downloadOnAdd) { copy(downloadOnAdd = it) }
                switch("Delete finished books", "The download only. The book stays in the library.", Icons.Rounded.AutoDelete, p.deleteFinished) { copy(deleteFinished = it) }
            },
            group("Size") {
                switch("Smaller files", "From LibriVox, 64 instead of 128 kbit/s", Icons.Rounded.SdStorage, p.smallFiles) { copy(smallFiles = it) }
                pick("Keep of what I stream", "In MB, so it need not load twice. From the next start on.", Icons.Rounded.Cached, listOf(100, 400, 1000, 4000), p.cacheSize, { "$it" }) { copy(cacheSize = it) }
                action("Clear streamed audio", "Your downloads stay", Icons.Rounded.DeleteSweep, model::forgetStreams)
            },
        )),
        SettingPage("look", "Look", "Theme, colors, shapes", Icons.Rounded.Palette, 270f, listOf(
            group("Colors") {
                pick("Theme", null, Icons.Rounded.Brightness4, ThemeMode.entries, p.theme, { it.name.lowercase().replaceFirstChar(Char::uppercase) }) { copy(theme = it) }
                switch("Colors from the wallpaper", if (Build.VERSION.SDK_INT < 31) "From Android 12 on" else null, Icons.Rounded.Wallpaper, p.dynamicColor, Build.VERSION.SDK_INT >= 31) { copy(dynamicColor = it) }
                row("Accent color", AccentColor.entries.joinToString(" ") { it.label }) { AccentRow(p.accent, p.customHue, !p.dynamicColor || Build.VERSION.SDK_INT < 31, { v -> model.prefs { copy(accent = v, customHue = if (v == AccentColor.CUSTOM && accent != AccentColor.CUSTOM) accentHue else customHue) } }) { v -> model.prefs { copy(customHue = v) } } }
                pick("Palette", null, Icons.Rounded.ColorLens, PaletteStyle.entries, p.palette, { it.label }) { copy(palette = it) }
                switch("Pure black", "In the dark theme", Icons.Rounded.InvertColors, p.pureBlack) { copy(pureBlack = it) }
                pick("Contrast", null, Icons.Rounded.Contrast, Contrast.entries, p.contrast, { it.label }) { copy(contrast = it) }
            },
            group("Shapes") {
                pick("Corners", null, Icons.Rounded.RoundedCorner, Corners.entries, p.corners, { it.label }) { copy(corners = it) }
                pick("Icon shapes", null, Icons.Rounded.Category, IconShape.entries, p.iconShape, { it.label }) { copy(iconShape = it) }
                pick("Background", "What drifts behind the Listen page", Icons.Rounded.BlurOn, Backdrop.entries, p.backdrop, { it.label }) { copy(backdrop = it) }
            },
        )),
        SettingPage("motion", "Motion and touch", "Springs, pace, vibration", Icons.Rounded.Animation, 305f, listOf(group(null) {
            pick("Springs", null, Icons.Rounded.Animation, MotionStyle.entries, p.motion, { it.label }) { copy(motion = it) }
            pick("Pace", null, Icons.Rounded.Speed, MotionSpeed.entries, p.motionSpeed, { it.label }) { copy(motionSpeed = it) }
            pick("Pages open", null, Icons.Rounded.Slideshow, ScreenTransition.entries, p.transition, { it.label }) { copy(transition = it) }
            switch("Reduce motion", "Nothing moves by itself", Icons.Rounded.MotionPhotosOff, p.reduceMotion) { copy(reduceMotion = it) }
            pick("Vibration", null, Icons.Rounded.Vibration, HapticStrength.entries, p.haptics, { it.label }) { copy(haptics = it) }
        })),
        SettingPage("data", "Backup and log", "Save, restore, start over", Icons.Rounded.Backup, 335f, listOf(
            group("By hand") {
                action("Save a backup", "Books, places, bookmarks and settings. Not the audio, nor the keys of servers.", Icons.Rounded.Backup, act.save)
                action("Restore a backup", "Adds to what is here. It also takes the file with the words of your books.", Icons.Rounded.Restore, act.load)
                action("Save the log", "What the app did and what went wrong. Titles and addresses are in it, but no passwords.", Icons.AutoMirrored.Rounded.Article, act.log)
                action("Reset settings", "Books and places stay", Icons.Rounded.RestartAlt, act.reset)
            },
            group("By itself") {
                action(
                    if (p.backupTo.isEmpty()) "Back up by itself" else "Backups go to ${PhoneFolder.nameOf(p.backupTo)}",
                    when {
                        p.backupTo.isEmpty() -> "Choose a folder, and a new backup is there every week"
                        p.backupTrouble.isNotEmpty() -> p.backupTrouble
                        p.backedUp == 0L -> "The first one is on its way"
                        else -> "Last one ${DateUtils.getRelativeTimeSpanString(p.backedUp, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)}. The newest 5 stay."
                    }, Icons.Rounded.EventRepeat, act.backups,
                )
                if (p.backupTo.isNotEmpty()) {
                    choose("How often", null, Icons.Rounded.Schedule, listOf(1, 7, 30), p.backupDays, { if (it == 1) "Daily" else if (it == 7) "Weekly" else "Monthly" }, model::backupEvery)
                    switch("The log as well", "Beside each backup", Icons.AutoMirrored.Rounded.Article, p.backupLog) { copy(backupLog = it) }
                    action("Stop backing up by itself", "What is in the folder stays there", Icons.Rounded.EventBusy) { model.backupTo(null) }
                }
            },
        )),
        SettingPage("about", "About", "Version ${BuildConfig.VERSION_NAME}, licenses", Icons.Rounded.Info, 15f, listOf(group(null) {
            action("Material Audiobook ${BuildConfig.VERSION_NAME}", "Free software under the GPL 3", Icons.Rounded.Code) { act.browse("https://github.com/L0GIC0L/material-audiobook") }
            action("Speech models by NVIDIA", "Parakeet, CC BY 4.0, run by sherpa-onnx, Apache 2.0", Icons.Rounded.Hearing) { act.browse("https://github.com/k2-fsa/sherpa-onnx") }
            action("Read by LibriVox", "Books in the public domain, read by volunteers", Icons.Rounded.RecordVoiceOver) { act.browse("https://librivox.org") }
            action("Kept by the Internet Archive", "Keeps the recordings of LibriVox, Project Gutenberg and old radio", Icons.Rounded.AccountBalance) { act.browse("https://archive.org") }
        })),
    )
}

private fun hour(h: Int) = LocalTime.of(h, 0).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
