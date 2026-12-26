package com.l0gic0l.materialaudiobook.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.l0gic0l.materialaudiobook.AudiobookApp
import com.l0gic0l.materialaudiobook.MainActivity
import com.l0gic0l.materialaudiobook.R
import com.l0gic0l.materialaudiobook.data.Book
import com.l0gic0l.materialaudiobook.data.part
import com.l0gic0l.materialaudiobook.play.PlayService
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.withTimeoutOrNull

/** The current book on the home screen. */
class PlayerWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, WIDE, LARGE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = AudiobookApp.of(context)
        val now = app.player.now.value
        val shelf = app.library.now
        val book = shelf.book(now.book) ?: shelf.current.firstOrNull()
        val cover = book?.cover?.let { coverOf(context, it) }
        val chapter = book?.let { it.chapters.getOrNull(it.chapterAt(shelf.of(it).spot))?.title }.orEmpty()
        provideContent { GlanceTheme { Face(book, chapter, cover, now.playing, book?.let { shelf.of(it).part(it) } ?: 0f, Intent(context, MainActivity::class.java).setAction(MainActivity.PLAYER)) } }
    }

    private suspend fun coverOf(context: Context, cover: String): Bitmap? = withTimeoutOrNull(4_000) {
        (SingletonImageLoader.get(context).execute(ImageRequest.Builder(context).data(cover).size(320).allowHardware(false).build()) as? SuccessResult)?.image?.toBitmap()
    }

    companion object {
        private val SMALL = DpSize(110.dp, 56.dp)
        private val WIDE = DpSize(250.dp, 56.dp)
        private val LARGE = DpSize(250.dp, 150.dp)
        suspend fun refresh(context: Context) { runCatching { PlayerWidget().updateAll(context) } }

        @Composable
        private fun Face(book: Book?, chapter: String, cover: Bitmap?, playing: Boolean, part: Float, open: Intent) {
            val size = LocalSize.current
            val wide = size.width >= WIDE.width
            val large = size.height >= LARGE.height
            val colors = GlanceTheme.colors
            Column(GlanceModifier.fillMaxSize().appWidgetBackground().background(colors.primaryContainer).cornerRadius(28.dp).padding(12.dp).clickable(actionStartActivity(open)), verticalAlignment = Alignment.CenterVertically) {
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(GlanceModifier.size(if (large) 72.dp else 48.dp).cornerRadius(16.dp).background(colors.primary), contentAlignment = Alignment.Center) {
                        if (cover != null) Image(ImageProvider(cover), null, GlanceModifier.fillMaxSize().cornerRadius(16.dp), ContentScale.Crop)
                        else Image(ImageProvider(R.drawable.ic_book), null, GlanceModifier.size(28.dp), colorFilter = ColorFilter.tint(colors.onPrimary))
                    }
                    if (wide) Column(GlanceModifier.defaultWeight().padding(horizontal = 12.dp)) {
                        Text(book?.title ?: "Nothing playing", style = TextStyle(colors.onPrimaryContainer, 16.sp, FontWeight.Bold), maxLines = 1)
                        Text(if (book == null) "Tap to find a book" else chapter, style = TextStyle(colors.onPrimaryContainer, 13.sp), maxLines = if (large) 2 else 1)
                    } else Spacer(GlanceModifier.defaultWeight())
                    if (!large && book != null) Key(playing, "play", 48)
                }
                if (large && book != null) {
                    Spacer(GlanceModifier.height(12.dp))
                    LinearProgressIndicator(part, GlanceModifier.fillMaxWidth().height(6.dp), colors.primary, colors.surface)
                    Spacer(GlanceModifier.height(10.dp))
                    Row(GlanceModifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically) {
                        Key(playing, "back", 48)
                        Spacer(GlanceModifier.width(16.dp))
                        Key(playing, "play", 56)
                        Spacer(GlanceModifier.width(16.dp))
                        Key(playing, "forward", 48)
                    }
                }
            }
        }

        @Composable
        private fun Key(playing: Boolean, what: String, size: Int) {
            val colors = GlanceTheme.colors
            val main = what == "play"
            val picture = when (what) { "back" -> R.drawable.ic_replay; "forward" -> R.drawable.ic_forward; else -> if (playing) R.drawable.ic_pause else R.drawable.ic_play }
            val name = when (what) { "back" -> "Skip back"; "forward" -> "Skip forward"; else -> if (playing) "Pause" else "Play" }
            Box(
                GlanceModifier.size(size.dp).cornerRadius((size / 2).dp).background(if (main) colors.primary else colors.surface).semantics { contentDescription = name }.clickable(actionRunCallback<Press>(actionParametersOf(WHAT to what))),
                contentAlignment = Alignment.Center,
            ) { Image(ImageProvider(picture), null, GlanceModifier.size(26.dp), colorFilter = ColorFilter.tint(if (main) colors.onPrimary else colors.onSurface)) }
        }
    }
}

private val WHAT = ActionParameters.Key<String>("what")

class Press : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val app = AudiobookApp.of(context)
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
            // The service has to be there before there is sound, or Android would not let it stay.
            val controller = runCatching { MediaController.Builder(context, SessionToken(context, android.content.ComponentName(context, PlayService::class.java))).buildAsync().await() }.getOrNull()
            val prefs = app.library.now.prefs
            when (parameters[WHAT]) {
                "back" -> app.player.skip(-prefs.back)
                "forward" -> app.player.skip(prefs.forward)
                else -> app.player.toggle()
            }
            kotlinx.coroutines.delay(1_500)
            controller?.release()
        }
    }
}

class PlayerWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = PlayerWidget()
}
