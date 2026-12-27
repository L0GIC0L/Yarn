package com.l0gic0l.materialaudiobook.play

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.l0gic0l.materialaudiobook.AudiobookApp
import com.l0gic0l.materialaudiobook.data.Book
import com.l0gic0l.materialaudiobook.ui.components.hueOf
import java.io.File
import java.io.FileNotFoundException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Gives the covers to the car, the notification and the lock screen. They can't sign in to a server of the person's
 * own, nor read the files of the app, and a book without a cover gets the one the app draws for it.
 */
class Covers : ContentProvider() {
    override fun onCreate() = true
    override fun getType(uri: Uri) = "image/jpeg"

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val context = context ?: throw FileNotFoundException()
        val book = uri.pathSegments.getOrNull(0)?.let(AudiobookApp.of(context).library.now::book)
        if (mode != "r" || book == null) throw FileNotFoundException("$uri")
        val folder = File(context.cacheDir, "covers").apply { mkdirs() }
        val name = Integer.toHexString(book.id.hashCode())
        val kept = File(folder, "$name-${versionOf(book)}.jpg")
        if (!kept.exists()) {
            val real = book.cover?.let { load(context, it) }
            // A cover that did not come this time may come the next.
            val file = if (real != null || book.cover == null) kept else File(folder, "$name-drawn.jpg")
            val draft = File.createTempFile(name, null, folder)
            draft.outputStream().use { (real ?: drawn(book)).compress(Bitmap.CompressFormat.JPEG, 88, it) }
            folder.listFiles()?.filter { it.name.startsWith("$name-") }?.forEach { it.delete() }
            draft.renameTo(file)
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        }
        return ParcelFileDescriptor.open(kept, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    private fun load(context: Context, address: String): Bitmap? = runBlocking {
        withTimeoutOrNull(12_000) { (SingletonImageLoader.get(context).execute(ImageRequest.Builder(context).data(address).size(SIZE).allowHardware(false).build()) as? SuccessResult)?.image?.toBitmap() }
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, order: String?) = null
    override fun insert(uri: Uri, values: ContentValues?) = null
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0

    companion object {
        private const val SIZE = 512
        private fun versionOf(book: Book) = Integer.toHexString("${book.cover} ${book.title} ${book.author}".hashCode())

        /** The address of the cover of [book]. It changes with the cover, as others remember pictures by it. */
        fun of(context: Context, book: Book): Uri = Uri.Builder().scheme("content").authority("${context.packageName}.covers").appendPath(book.id).appendPath(versionOf(book)).build()

        /** Like the cover the app draws, in plainer shapes. */
        internal fun drawn(book: Book): Bitmap {
            val picture = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
            val s = SIZE.toFloat()
            val hue = hueOf(book.title)
            fun color(turn: Float, strong: Float, bright: Float, alpha: Int = 255) = Color.HSVToColor(alpha, floatArrayOf((hue + turn) % 360, strong, bright))
            Canvas(picture).run {
                drawRect(0f, 0f, s, s, Paint().apply { shader = LinearGradient(0f, 0f, s, s, color(28f, 0.55f, 0.82f), color(0f, 0.72f, 0.42f), Shader.TileMode.CLAMP) })
                drawCircle(s * 0.85f, s * 0.2f, s * 0.42f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = color(60f, 0.45f, 0.98f, 90) })
                drawCircle(s * 0.08f, s * 0.92f, s * 0.3f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = color(330f, 0.5f, 1f, 70) })
                fun words(text: String, size: Float, bold: Boolean, lines: Int): StaticLayout {
                    val ink = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = size; typeface = if (bold) Typeface.create(Typeface.SERIF, Typeface.BOLD) else Typeface.DEFAULT }
                    return StaticLayout.Builder.obtain(text, 0, text.length, ink, (s * 0.84f).toInt()).setAlignment(Layout.Alignment.ALIGN_NORMAL).setMaxLines(lines).setEllipsize(TextUtils.TruncateAt.END).build()
                }
                val title = words(book.title, if (book.title.length > 28) s * 0.092f else s * 0.125f, true, 4)
                val author = words(book.author, s * 0.062f, false, 1)
                translate(s * 0.08f, s * 0.92f - author.height)
                author.draw(this)
                translate(0f, -title.height - s * 0.02f)
                title.draw(this)
            }
            return picture
        }
    }
}
