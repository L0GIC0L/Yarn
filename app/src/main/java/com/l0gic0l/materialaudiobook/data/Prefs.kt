package com.l0gic0l.materialaudiobook.data

import kotlinx.serialization.Serializable

enum class ShelfSort(val label: String) { RECENT("Recently played"), ADDED("Recently added"), TITLE("Title"), AUTHOR("Author"), LENGTH("Length") }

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

    val wifiOnly: Boolean = true,
    val downloadOnAdd: Boolean = false,
    val deleteFinished: Boolean = false,
    val smallFiles: Boolean = false,

    val sort: ShelfSort = ShelfSort.RECENT,
    val grid: Boolean = true,
) {
    val accentHue: Float get() = if (accent == AccentColor.CUSTOM) customHue else accent.hueShift
}
