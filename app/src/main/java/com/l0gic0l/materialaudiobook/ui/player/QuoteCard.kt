package com.l0gic0l.materialaudiobook.ui.player

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.Morph
import com.l0gic0l.materialaudiobook.ui.expressive.morphPath

/** Paints a quote as a picture to share, in the color of the book's cover. */
class QuoteCard(context: Context) {
    private val density = Density(1f)
    private val letters = TextMeasurer(createFontFamilyResolver(context), density, LayoutDirection.Ltr)

    /** The [cover] stands beside the title when there is one; [hue] is its color, in degrees. */
    fun paint(quote: String, title: String, author: String, hue: Float, cover: Bitmap?): Bitmap {
        val picture = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(picture.asImageBitmap()), Size(W.toFloat(), H.toFloat())) { card("\u201C$quote\u201D", title, author, hue, cover) }
        return picture
    }

    /** The largest letters in which all of [text] fits; words that never fit end in dots. */
    internal fun fit(text: String, wide: Int, high: Int): TextLayoutResult {
        fun laid(size: Int) = letters.measure(text, TextStyle(Color.White, size.sp, FontWeight.Bold, fontFamily = FontFamily.Serif, lineHeight = (size * 1.28f).sp), TextOverflow.Ellipsis, constraints = Constraints(maxWidth = wide, maxHeight = high))
        return generateSequence(92) { it - 4 }.takeWhile { it >= 28 }.map(::laid).firstOrNull { !it.hasVisualOverflow } ?: laid(28)
    }

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    private fun DrawScope.card(quote: String, title: String, author: String, hue: Float, cover: Bitmap?) {
        drawRect(Brush.linearGradient(listOf(Color.hsv((hue + 28) % 360, 0.62f, 0.56f), Color.hsv(hue, 0.75f, 0.26f))))
        val sun = MaterialShapes.Cookie9Sided.let { Morph(it, it) }
        val leaf = MaterialShapes.Flower.let { Morph(it, it) }
        drawPath(morphPath(sun, 0f, Size(900f, 900f), 12f, 480f, -330f), Color.hsv((hue + 60) % 360, 0.45f, 0.98f), alpha = 0.16f)
        drawPath(morphPath(leaf, 0f, Size(620f, 620f), 20f, -240f, 900f), Color.hsv((hue + 330) % 360, 0.5f, 1f), alpha = 0.12f)

        val foot = H - EDGE - COVER
        val words = fit(quote, W - 2 * EDGE, foot - 2 * EDGE)
        drawText(words, topLeft = Offset(EDGE.toFloat(), EDGE + (foot - 2 * EDGE - words.size.height) / 2f))

        var x = EDGE
        if (cover != null) {
            // The middle of it, as a square like everywhere in the app.
            val side = minOf(cover.width, cover.height)
            clipPath(Path().apply { addRoundRect(RoundRect(Rect(Offset(EDGE.toFloat(), foot.toFloat()), Size(COVER.toFloat(), COVER.toFloat())), CornerRadius(44f))) }) {
                drawImage(cover.asImageBitmap(), IntOffset((cover.width - side) / 2, (cover.height - side) / 2), IntSize(side, side), IntOffset(EDGE, foot), IntSize(COVER, COVER), filterQuality = FilterQuality.High)
            }
            x += COVER + 36
        }
        val room = Constraints(maxWidth = W - EDGE - x)
        val name = letters.measure(title, TextStyle(Color.White, 44.sp, FontWeight.ExtraBold, lineHeight = 52.sp), TextOverflow.Ellipsis, maxLines = 2, constraints = room)
        val by = if (author.isEmpty()) null else letters.measure(author, TextStyle(Color.White.copy(alpha = 0.85f), 34.sp), TextOverflow.Ellipsis, maxLines = 1, constraints = room)
        val top = foot + (COVER - name.size.height - (by?.size?.height?.plus(8) ?: 0)) / 2f
        drawText(name, topLeft = Offset(x.toFloat(), top))
        by?.let { drawText(it, topLeft = Offset(x.toFloat(), top + name.size.height + 8)) }
    }

    private companion object { const val W = 1080; const val H = 1350; const val EDGE = 90; const val COVER = 210 }
}
