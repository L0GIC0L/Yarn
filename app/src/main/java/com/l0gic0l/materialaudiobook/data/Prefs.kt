package com.l0gic0l.materialaudiobook.data

import com.l0gic0l.tritomite.client.Jobs
import kotlinx.serialization.Serializable

enum class ShelfSort(val label: String) { RECENT("Recently played"), ADDED("Recently added"), TITLE("Title"), AUTHOR("Author"), LENGTH("Length") }

/** How far playing goes back after a pause. */
enum class Rewind(val label: String, val factor: Float) { LESS("A little", 0.4f), USUAL("Usual", 1f), MORE("A lot", 2.4f) }

/** How wide a cover is in the grid of the library, in dp. */
enum class CoverSize(val label: String, val wide: Int) { SMALL("Small", 116), MEDIUM("Medium", 156), LARGE("Large", 220) }

/** How strongly the phone has to be shaken, in g. */
enum class ShakeForce(val label: String, val g: Float) { LIGHT("Light", 1.7f), MEDIUM("Medium", 2.4f), STRONG("Strong", 3.2f) }

/** The models that turn speech into words. */
enum class Ear(val label: String, val about: String, val bytes: Long, /** What Tritomite calls it. */ val id: String, val files: List<String>) {
    SMALL("English", "Quick, and right for most books", 104_337_827, Jobs.PART_SPEECH, listOf("model.int8.onnx", "tokens.txt")),
    LARGE("25 languages", "The most exact, for English and European languages. Takes about three times as long, and 700 MB on the phone.", 488_140_948, Jobs.PART_SPEECH_LARGE, listOf("encoder.int8.onnx", "decoder.int8.onnx", "joiner.int8.onnx", "tokens.txt")),
}

/**
 * Sounds to play behind a book: recordings of [seconds], and three noises that are made and have none. Each [piece] is
 * heard for that many seconds at most, and up to [sway] faster or slower.
 */
enum class Noise(val label: String, val seconds: Int = 0, val piece: Int = 0, val sway: Float = 0f) {
    NONE("Off"), RAIN("Rain", 150, 50, 0.06f), ROOF("Roof", 164, 50, 0.05f), STORM("Storm", 270, 80, 0.05f), WAVES("Waves", 154, 50, 0.06f), STREAM("Stream", 124, 50, 0.05f), WIND("Wind", 154, 50, 0.08f),
    FIRE("Fire", 25, 12, 0.07f), NIGHT("Crickets", 104, 40, 0.03f), WHITE("White"), PINK("Pink"), BROWN("Brown");

    /** Where it lies among the assets. */
    val file: String get() = "sounds/${name.lowercase()}.mp3"
}

/** A piece of music to play beside a book. */
@Serializable
data class Song(val title: String, val artist: String, /** An address on the web, or a content:// one of a file on the phone. */ val url: String)

/** How large the words are while reading along, in sp. */
enum class TextSize(val label: String, val sp: Int) { SMALL("Small", 20), MEDIUM("Medium", 26), LARGE("Large", 34) }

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
    /** How many words a minute the person wants to hear of every book, or 0 to leave each at its speed. */
    val pace: Int = 0,
    /** After a pause, playing starts a little earlier; the longer the pause, the earlier. */
    val smartRewind: Boolean = true,
    val rewind: Rewind = Rewind.USUAL,
    val skipSilence: Boolean = false,
    /** Brings loud and quiet recordings to the same volume. */
    val evenVolume: Boolean = false,
    /** Plays on while another app makes a sound. */
    val playOver: Boolean = false,
    /** Stops when the headphones come off. */
    val unplugPause: Boolean = true,
    /** The bar of the player is the whole book instead of the chapter. */
    val wholeBar: Boolean = false,
    /** Times that are left count the speed. */
    val realTime: Boolean = true,
    /** The player shows the words as they are said. */
    val readAlong: Boolean = false,
    val ear: Ear = Ear.SMALL,
    val textSize: TextSize = TextSize.MEDIUM,
    /** Takes the captions of a video where it has any, instead of listening to it. */
    val captions: Boolean = true,
    /** Writes down whole books only while the phone charges. */
    val writeCharging: Boolean = true,
    /** Writes down what was downloaded, without being asked. */
    val writeNew: Boolean = false,
    /** Has the story so far ready for whoever comes back, once a day while the phone charges. */
    val storyReady: Boolean = false,
    /** Puts what was written down beside the backups. */
    val backupWords: Boolean = true,
    /** What is heard softly behind a book, and how loud, in percent. */
    val noise: Noise = Noise.NONE,
    val noiseLevel: Int = 35,
    /** The music beside a book, whether it is heard, in which order, and how loud, in percent. */
    val music: List<Song> = emptyList(),
    val musicOn: Boolean = false,
    val shuffle: Boolean = false,
    val musicLevel: Int = 30,
    /** The screen stays on while the player is open. */
    val awake: Boolean = false,
    /** Shapes turn behind the cover in the player. */
    val spin: Boolean = true,
    /** Louder quiet voices, in steps of 3 dB. */
    val boost: Int = 0,
    /** The next and previous buttons of headsets and cars skip seconds instead of files. */
    val headsetSkips: Boolean = true,
    val sleepFade: Boolean = true,
    val sleepShake: Boolean = true,
    val shake: ShakeForce = ShakeForce.MEDIUM,
    /** The seconds over which it gets quieter. */
    val fadeSeconds: Int = 20,
    /** How many minutes to go back when the timer has stopped the book, as the last of them were not heard. */
    val sleepBack: Int = 0,
    val sleepMinutes: Int = 30,
    val goalMinutes: Int = 30,

    /** The content:// address of the folder downloads go to; empty while they stay inside the app. */
    val folder: String = "",
    val wifiOnly: Boolean = true,
    val downloadOnAdd: Boolean = false,
    /** Downloads this many parts ahead of where the person listens; 0 for none. */
    val ahead: Int = 0,
    /** Looks for new episodes of podcasts twice a day. */
    val newEpisodes: Boolean = true,
    val deleteFinished: Boolean = false,
    val smallFiles: Boolean = false,
    /** How much of what was streamed is kept, in MB. */
    val cacheSize: Int = 400,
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
    val coverSize: CoverSize = CoverSize.MEDIUM,
    /** Leaves finished books out of the library unless they are asked for. */
    val hideFinished: Boolean = false,
    /** Shows the books of a series as one in the library. */
    val stacks: Boolean = true,
    /** When a book ends, the next one of its series begins. */
    val nextInSeries: Boolean = true,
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
