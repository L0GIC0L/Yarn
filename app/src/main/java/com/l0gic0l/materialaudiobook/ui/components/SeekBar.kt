package com.l0gic0l.materialaudiobook.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.l0gic0l.materialaudiobook.ui.motion.decorativeMotion
import com.l0gic0l.materialaudiobook.ui.motion.rememberSeconds
import kotlin.math.PI
import kotlin.math.sin

/**
 * Where the person is, from 0 to 1. The part that was heard is a wave that rolls while the book plays and lies down when
 * it stops. [onSeek] comes once, when the finger lets go; [onDrag] on the way there, and with null at the end.
 */
@Composable
fun WavySeekBar(value: Float, moving: Boolean, says: String, onSeek: (Float) -> Unit, modifier: Modifier = Modifier, marks: List<Float> = emptyList(), onDrag: (Float?) -> Unit = {}) {
    val scheme = MaterialTheme.colorScheme
    var held by remember { mutableStateOf<Float?>(null) }
    val seek by rememberUpdatedState(onSeek)
    val drag by rememberUpdatedState(onDrag)
    val alive = decorativeMotion()
    val height by animateFloatAsState(if (moving && held == null) 1f else 0f, MaterialTheme.motionScheme.slowSpatialSpec(), label = "wave")
    val thumb by animateFloatAsState(if (held != null) 1f else 0f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "thumb")
    val seconds = rememberSeconds(moving && alive)
    val path = remember { Path() }
    Canvas(
        modifier.fillMaxWidth().height(48.dp)
            .semantics {
                contentDescription = "Position"
                stateDescription = says
                progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..1f)
                setProgress { seek(it.coerceIn(0f, 1f)); true }
            }
            .pointerInput(Unit) { detectTapGestures { seek((it.x / size.width).coerceIn(0f, 1f)) } }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { held = (it.x / size.width).coerceIn(0f, 1f); drag(held) },
                    onDragEnd = { held?.let { seek(it) }; held = null; drag(null) },
                    onDragCancel = { held = null; drag(null) },
                ) { change, by ->
                    change.consume()
                    held = ((held ?: 0f) + by / size.width).coerceIn(0f, 1f)
                    drag(held)
                }
            },
    ) {
        val thick = 5.dp.toPx()
        val mid = size.height / 2
        val x = (held ?: value).coerceIn(0f, 1f) * size.width
        val gap = 7.dp.toPx()
        if (x + gap < size.width) drawLine(scheme.secondaryContainer, Offset(x + gap, mid), Offset(size.width - thick / 2, mid), thick, StrokeCap.Round)
        for (m in marks) if (m * size.width > x + gap) drawCircle(scheme.onSecondaryContainer.copy(alpha = 0.55f), thick * 0.32f, Offset(m * size.width, mid))
        val end = x - gap
        if (end > thick) {
            val wave = 34.dp.toPx()
            val high = 4.5.dp.toPx() * height
            path.rewind()
            var at = thick / 2
            fun y(at: Float) = mid + high * sin(2 * PI.toFloat() * (at / wave) - seconds.floatValue * 3f) * minOf(1f, at / wave, (end - at) / (wave / 2)).coerceAtLeast(0f)
            path.moveTo(at, y(at))
            while (at < end) { at = minOf(at + 3f, end); path.lineTo(at, y(at)) }
            drawPath(path, scheme.primary, style = Stroke(thick, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        val w = 5.dp.toPx() - 1.5.dp.toPx() * thumb
        val h = 30.dp.toPx() + 12.dp.toPx() * thumb
        drawRoundRect(scheme.primary, Offset((x - w / 2).coerceIn(0f, size.width - w), mid - h / 2), Size(w, h), CornerRadius(w / 2))
    }
}
