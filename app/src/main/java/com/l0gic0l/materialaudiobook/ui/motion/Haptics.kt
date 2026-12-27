package com.l0gic0l.materialaudiobook.ui.motion

import android.view.HapticFeedbackConstants
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import com.l0gic0l.materialaudiobook.data.HapticStrength
import com.l0gic0l.materialaudiobook.ui.theme.LocalPrefs

/** A tick under the finger, as strong as chosen in Settings. */
@Composable
fun rememberTick(): () -> Unit {
    val view = LocalView.current
    val strength = LocalPrefs.current.haptics
    return remember(view, strength) {
        val constant = when (strength) {
            HapticStrength.OFF -> null
            HapticStrength.LIGHT -> HapticFeedbackConstants.CLOCK_TICK
            HapticStrength.MEDIUM -> HapticFeedbackConstants.KEYBOARD_TAP
            HapticStrength.STRONG -> HapticFeedbackConstants.LONG_PRESS
        }
        { if (constant != null) view.performHapticFeedback(constant) }
    }
}
