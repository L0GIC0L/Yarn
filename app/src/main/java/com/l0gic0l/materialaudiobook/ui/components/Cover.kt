package com.l0gic0l.materialaudiobook.ui.components

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.Morph
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.l0gic0l.materialaudiobook.ui.expressive.morphPath
import com.l0gic0l.materialaudiobook.ui.theme.corner

/** The cover of a book. One is drawn from its title when it has none, or until it has come. */
@Composable
fun Cover(url: String?, title: String, author: String, modifier: Modifier = Modifier, shape: Shape = corner(20.dp)) {
    var there by remember(url) { mutableStateOf(false) }
    Box(modifier.aspectRatio(1f).clip(shape).clearAndSetSemantics {}) {
        if (!there) DrawnCover(title, author)
        if (url != null) AsyncImage(url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, onSuccess = { there = true })
    }
}

/** The color of a title, always the same one. */
internal fun hueOf(title: String): Float = ((title.lowercase().hashCode() * 137L % 360 + 360) % 360).toFloat()

@Composable
private fun DrawnCover(title: String, author: String) {
    val hue = hueOf(title)
    val look = title.hashCode() and 0x7FFFFFFF
    val morph = remember(title) {
        val shapes = listOf(MaterialShapes.Cookie9Sided, MaterialShapes.Sunny, MaterialShapes.Flower, MaterialShapes.Clover4Leaf, MaterialShapes.SoftBurst, MaterialShapes.Cookie6Sided, MaterialShapes.Clover8Leaf, MaterialShapes.Pentagon)
        shapes[look % shapes.size].let { Morph(it, it) }
    }
    val deep = Color.hsv(hue, 0.72f, 0.42f)
    val light = Color.hsv((hue + 28) % 360, 0.55f, 0.82f)
    BoxWithConstraints(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(light, deep)))) {
        Canvas(Modifier.fillMaxSize()) {
            val s = size.width
            drawPath(morphPath(morph, 0f, Size(s * 0.95f, s * 0.95f), look % 60f, s * 0.38f, -s * 0.28f), Color.hsv((hue + 60) % 360, 0.45f, 0.98f), alpha = 0.38f)
            drawPath(morphPath(morph, 0f, Size(s * 0.6f, s * 0.6f), -(look % 45f), -s * 0.22f, s * 0.62f), Color.hsv((hue + 330) % 360, 0.5f, 1f), alpha = 0.28f)
        }
        val wide = maxWidth
        // On a small cover words would only be crumbs.
        if (wide >= 88.dp) Column(Modifier.align(Alignment.BottomStart).padding(wide * 0.08f)) {
            // A long word gets smaller letters rather than a break in the middle.
            val longest = title.split(' ').maxOf { it.length }
            val big = wide.value * minOf(if (title.length > 28) 0.092f else 0.125f, 0.84f / (longest * 0.66f))
            Text(title, color = Color.White, fontSize = big.sp, lineHeight = (big * 1.12f).sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Serif, maxLines = 4, overflow = TextOverflow.Ellipsis)
            if (author.isNotEmpty()) Text(author, color = Color.White.copy(alpha = 0.88f), fontSize = (wide.value * 0.062f).sp, lineHeight = (wide.value * 0.08f).sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

private val hues = mutableStateMapOf<String, Float>()

/** The color that a cover is mostly in, as degrees on the color wheel; that of the drawn one until it is known. */
@Composable
fun rememberCoverHue(url: String?, title: String): Float {
    val context = LocalContext.current
    if (url != null) LaunchedEffect(url) { if (url !in hues) loadHue(context, url)?.let { hues[url] = it } }
    return url?.let { hues[it] } ?: hueOf(title)
}

private suspend fun loadHue(context: Context, url: String): Float? =
    coverOf(context, url, 48)?.let(::mainHue)

/** The cover itself, about [size] pixels wide; null when it can't be had. */
internal suspend fun coverOf(context: Context, url: String, size: Int): Bitmap? =
    (SingletonImageLoader.get(context).execute(ImageRequest.Builder(context).data(url).size(size).allowHardware(false).build()) as? SuccessResult)?.image?.toBitmap()

/** The most common hue of a picture, where strong colors count for more; null when it is gray. */
internal fun mainHue(picture: Bitmap): Float? {
    val votes = FloatArray(36)
    val hsv = FloatArray(3)
    for (y in 0 until picture.height) for (x in 0 until picture.width) {
        android.graphics.Color.colorToHSV(picture.getPixel(x, y), hsv)
        votes[(hsv[0] / 10).toInt() % 36] += hsv[1] * hsv[1] * hsv[2]
    }
    // Neighbors count too, or a color on the border between two would lose to a weaker one.
    val best = votes.indices.maxBy { votes[it] + 0.6f * (votes[(it + 1) % 36] + votes[(it + 35) % 36]) }
    return if (votes.sum() < picture.width * picture.height * 0.015f) null else best * 10f + 5f
}
