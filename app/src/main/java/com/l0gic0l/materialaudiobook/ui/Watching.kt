package com.l0gic0l.materialaudiobook.ui

import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.lifecycleScope
import com.l0gic0l.materialaudiobook.said.Voices
import kotlinx.coroutines.launch

/** Keeps an eye on the models in Tritomite while a page that needs one is open. One may arrive at any time. */
@Composable
internal fun Watching(voices: Voices) = LifecycleStartEffect(voices) { val job = lifecycleScope.launch { voices.watch() }; onStopOrDispose { job.cancel() } }
