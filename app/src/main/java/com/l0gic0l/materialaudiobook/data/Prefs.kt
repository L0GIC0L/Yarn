package com.l0gic0l.materialaudiobook.data

import kotlinx.serialization.Serializable

enum class ShelfSort(val label: String) { RECENT("Recently played"), ADDED("Recently added"), TITLE("Title"), AUTHOR("Author"), LENGTH("Length") }

enum class StartPage(val label: String) { LISTEN("Listen"), LIBRARY("Library"), DISCOVER("Discover") }

/** Shapes of the sound. [gain] is in dB, by the pitch in Hz. */
enum class SoundShape(val label: String, val gain: (Int) -> Int) {
    PLAIN("Off", { 0 }),
    VOICE("Voice", { if (it < 150) -5 else if (it in 900..5000) 4 else 0 }),
    WARM("Warm", { if (it < 500) 4 else if (it > 4000) -4 else 0 }),
    BRIGHT("Bright", { if (it > 2500) 5 else if (it < 200) -2 else 0 }),
}

/** Everything that is set in Settings. */
@Serializable
data class UiPrefs(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    /** Pages of a book take their colors from its cover. */
    val coverColor: Boolean = true,
    val pureBlack: Boolean = false,
    val accent: AccentColor = AccentColor.ORANGE,
    val customHue: Float = 168f,
    val palette: PaletteStyle = PaletteStyle.VIBRANT,
    val contrast: Contrast = Contrast.NORMAL,
    val corners: Corners = Corners.ROUND,
    val iconShape: IconShape = IconShape.MIXED,
    val backdrop: Backdrop = Backdrop.SHAPES,
    val motion: MotionStyle = MotionStyle.BOUNCY,
    val motionSpeed: MotionSpeed = MotionSpeed.NORMAL,
    val transition: ScreenTransition = ScreenTransition.GROW,
    val reduceMotion: Boolean = false,
    val haptics: HapticStrength = HapticStrength.LIGHT,

    val back: Int = 15,
    val forward: Int = 30,
    val speed: Float = 1f,
    /** After a pause, playing starts a little earlier; the longer the pause, the earlier. */
    val smartRewind: Boolean = true,
    val skipSilence: Boolean = false,
    /** Louder quiet voices, in steps of 3 dB. */
    val boost: Int = 0,
    /** The next and previous buttons of headsets and cars skip seconds instead of files. */
    val headsetSkips: Boolean = true,
    val sleepFade: Boolean = true,
    val sleepShake: Boolean = true,
    val sleepMinutes: Int = 30,
    val goalMinutes: Int = 30,

    /** The content:// address of the folder downloads go to; empty while they stay inside the app. */
    val folder: String = "",
    val wifiOnly: Boolean = true,
    val downloadOnAdd: Boolean = false,
    val deleteFinished: Boolean = false,
    val smallFiles: Boolean = false,
    /** What SponsorBlock may skip in videos. */
    val skips: Set<SkipKind> = setOf(SkipKind.SPONSOR, SkipKind.SELF, SkipKind.ASK),

    /** The places on Discover that are hidden, by name. */
    val hidden: Set<String> = emptySet(),
    val start: StartPage = StartPage.LISTEN,
    val sound: SoundShape = SoundShape.PLAIN,
    /** Starts the sleep timer by itself when playing begins between these hours. */
    val bedtime: Boolean = false,
    val bedFrom: Int = 22,
    val bedTo: Int = 6,

    /** The content:// address of the folder backups go to by themselves; empty for none. */
    val backupTo: String = "",
    val backupDays: Int = 7,
    val backupLog: Boolean = true,
    /** When the last one was written, and what went wrong since. */
    val backedUp: Long = 0,
    val backupTrouble: String = "",

    val sort: ShelfSort = ShelfSort.RECENT,
    val grid: Boolean = true,
) {
    val accentHue: Float get() = if (accent == AccentColor.CUSTOM) customHue else accent.hueShift
}

/** The kinds of pieces SponsorBlock knows, by its own [id]. [done] is what the app says when it has skipped one. */
enum class SkipKind(val id: String, val label: String, val about: String, val done: String) {
    SPONSOR("sponsor", "Sponsors", "Paid advertisements", "Skipped a sponsor"),
    SELF("selfpromo", "Self-promotion", "Merchandise, donations, other channels", "Skipped self-promotion"),
    ASK("interaction", "Reminders", "To like, subscribe or comment", "Skipped a reminder"),
    INTRO("intro", "Intros", "Openings without content", "Skipped an intro"),
    OUTRO("outro", "Credits", "End cards and closing words", "Skipped the credits"),
    RECAP("preview", "Previews and recaps", "What comes, or has been, elsewhere in the series", "Skipped a recap"),
    FILLER("filler", "Off-topic talk", "Jokes and asides. Can cut into a story.", "Skipped off-topic talk"),
}
