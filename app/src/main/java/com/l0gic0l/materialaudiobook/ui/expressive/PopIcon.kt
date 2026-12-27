package com.l0gic0l.materialaudiobook.ui.expressive

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.l0gic0l.materialaudiobook.ui.motion.decorativeMotion

/** An icon that stands for a state. When the state changes, the old one shrinks away and the new one pops up in its place. */
@Composable
fun PopIcon(icon: ImageVector, contentDescription: String?, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) {
    if (!decorativeMotion()) return Icon(icon, contentDescription, modifier, tint)
    val pop = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    AnimatedContent(
        icon to contentDescription,
        transitionSpec = { (scaleIn(pop, 0.4f) + fadeIn()) togetherWith (scaleOut(pop, 0.4f) + fadeOut()) },
        contentKey = { it.first }, label = "icon",
    ) { (shown, words) -> Icon(shown, words, modifier, tint) }
}
