package com.l0gic0l.materialaudiobook

import android.app.SearchManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.createLifecycleAwareWindowRecomposer
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.lifecycle.lifecycleScope
import com.google.common.util.concurrent.ListenableFuture
import com.l0gic0l.materialaudiobook.play.PlayService
import com.l0gic0l.materialaudiobook.ui.AppModel
import com.l0gic0l.materialaudiobook.ui.Opening
import com.l0gic0l.materialaudiobook.ui.Shell
import com.l0gic0l.materialaudiobook.ui.motion.AnimationSpeed
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val model by viewModels<AppModel>()
    private val opening = mutableStateOf<Opening?>(null)
    private var link: ListenableFuture<MediaController>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        AnimationSpeed.refresh(this)
        if (savedInstanceState == null) opening.value = openingOf(intent)
        // The same recomposer setContent would make, except that animations run at the app's own speed.
        setContent(parent = window.decorView.createLifecycleAwareWindowRecomposer(AnimationSpeed, lifecycle)) { Shell(model, opening) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openingOf(intent)?.let { opening.value = it }
    }

    override fun onStart() {
        super.onStart()
        AnimationSpeed.refresh(this)
        lifecycleScope.launch { model.app.voices.look() }
        // The service is there as long as someone is connected to it; once there is sound it stays by itself.
        link = MediaController.Builder(this, SessionToken(this, ComponentName(this, PlayService::class.java))).buildAsync()
    }

    override fun onStop() {
        link?.let(MediaController::releaseFuture)
        link = null
        model.library.flush()
        super.onStop()
    }

    companion object {
        const val PLAYER = "com.l0gic0l.materialaudiobook.PLAYER"
        /** Opens the page of the book whose id comes along. */
        const val BOOK = "com.l0gic0l.materialaudiobook.BOOK"
        /** Opens the story so far of that book. */
        const val STORY = "com.l0gic0l.materialaudiobook.STORY"
        const val RESUME = "com.l0gic0l.materialaudiobook.RESUME"

        internal fun openingOf(intent: Intent?): Opening? = when (intent?.action) {
            PLAYER -> Opening(player = true)
            BOOK -> Opening(book = intent.getStringExtra(BOOK))
            STORY -> Opening(book = intent.getStringExtra(BOOK), story = true)
            RESUME -> Opening(player = true, play = true)
            MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH -> Opening(said = intent.getStringExtra(SearchManager.QUERY).orEmpty())
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)?.let { Opening(link = it) }
            else -> null
        }
    }
}
