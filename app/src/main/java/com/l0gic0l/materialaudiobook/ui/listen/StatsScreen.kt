package com.l0gic0l.materialaudiobook.ui.listen

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.l0gic0l.materialaudiobook.data.Stats
import com.l0gic0l.materialaudiobook.ui.AppModel
import com.l0gic0l.materialaudiobook.ui.components.Cover
import com.l0gic0l.materialaudiobook.ui.components.PageColumns
import com.l0gic0l.materialaudiobook.ui.components.PageScaffold
import com.l0gic0l.materialaudiobook.ui.expressive.SectionTitle
import com.l0gic0l.materialaudiobook.ui.expressive.Stack
import com.l0gic0l.materialaudiobook.ui.span
import com.l0gic0l.materialaudiobook.ui.theme.corner
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit

/** How much was listened to, when and to whom. */
@Composable
fun StatsScreen(model: AppModel, onBook: (String) -> Unit, onBack: () -> Unit) {
    val shelf by model.shelf.collectAsStateWithLifecycle()
    val today = LocalDate.now()
    val stats = remember(shelf, today) { Stats(shelf, today) }
    PageScaffold("Statistics", onBack) { inside ->
        PageColumns(inside, {
            Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Number(span(stats.seconds * 1000), "in all", Modifier.weight(1f).fillMaxHeight())
                Number("${stats.finished}", if (stats.finished == 1) "book finished" else "books finished", Modifier.weight(1f).fillMaxHeight())
            }
            Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Number(span(stats.pace * 1000), "a day lately", Modifier.weight(1f).fillMaxHeight())
                Number(stats.longest?.let { span(it.second * 1000) } ?: "0 min", stats.longest?.let { "on your longest day, ${DAY.format(it.first)}" } ?: "on your longest day", Modifier.weight(1f).fillMaxHeight())
            }
            Months(stats.months)
        }, {
            val current = shelf.current.filter { it.length > 0 }.take(6)
            if (current.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle("When you will finish")
                Stack(current) { b, shape ->
                    Surface({ onBook(b.id) }, Modifier.fillMaxWidth(), shape = shape, color = MaterialTheme.colorScheme.surfaceContainer) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Cover(b.cover, b.title, b.author, Modifier.size(52.dp), corner(14.dp))
                            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                                Text(b.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val end = stats.ends(b)
                                Text(if (end == null) "Listen for a few days to find out" else "${near(end, today)}, at ${span(stats.pace * 1000)} a day", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            Ranking("Authors", stats.authors)
            Ranking("Books", stats.books)
            if (stats.books.isEmpty()) Text("Hours by author and book are counted from this version on.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 12.dp))
        })
    }
}

private val DAY = DateTimeFormatter.ofPattern("MMM d")

private fun near(end: LocalDate, today: LocalDate) = when (ChronoUnit.DAYS.between(today, end)) { 0L -> "Today"; 1L -> "Tomorrow"; in 2..300 -> "Around ${DAY.format(end)}"; else -> "Around ${DateTimeFormatter.ofPattern("MMMM yyyy").format(end)}" }

@Composable
private fun Number(number: String, words: String, modifier: Modifier) = Surface(modifier, shape = corner(26.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
    Column(Modifier.padding(18.dp)) {
        Text(number, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold)
        Text(words, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The last twelve months. A touch on one tells its hours. */
@Composable
private fun Months(months: List<Pair<YearMonth, Long>>) = Surface(Modifier.fillMaxWidth(), shape = corner(32.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
    val scheme = MaterialTheme.colorScheme
    val locale = LocalConfiguration.current.locales[0]
    var chosen by rememberSaveable { mutableIntStateOf(months.lastIndex) }
    val most = months.maxOf { it.second }.coerceAtLeast(3600)
    Column(Modifier.padding(20.dp)) {
        val (month, seconds) = months[chosen]
        Text(span(seconds * 1000), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
        Text("in ${month.month.getDisplayName(TextStyle.FULL, locale)} ${month.year}", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth().padding(top = 16.dp).height(168.dp)) {
            months.forEachIndexed { i, (m, s) ->
                val part by animateFloatAsState(s.toFloat() / most, MaterialTheme.motionScheme.slowSpatialSpec(), label = "month")
                Column(Modifier.weight(1f).fillMaxHeight().clickable(null, null) { chosen = i }.semantics { contentDescription = "${m.month.getDisplayName(TextStyle.FULL, locale)}: ${span(s * 1000)}" }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.BottomCenter) {
                        if (s > 0) Box(Modifier.width(16.dp).fillMaxHeight(part.coerceIn(0.02f, 1f)).background(scheme.primary.copy(alpha = if (i == chosen) 1f else 0.45f), RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp)))
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(scheme.outlineVariant))
                    Text(m.month.getDisplayName(TextStyle.NARROW, locale), style = MaterialTheme.typography.labelMedium, fontWeight = if (i == chosen) FontWeight.ExtraBold else null, color = if (i == chosen) scheme.onSurface else scheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
    }
}

/** Bars from the most to the least, with their hours beside them. */
@Composable
private fun Ranking(title: String, all: List<Pair<String, Long>>) {
    if (all.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle(title)
        Surface(Modifier.fillMaxWidth(), shape = corner(28.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                for ((name, seconds) in all.take(8)) Column {
                    Row {
                        Text(name, Modifier.weight(1f).padding(end = 12.dp), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(span(seconds * 1000), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
                    }
                    Box(Modifier.padding(top = 5.dp).fillMaxWidth((seconds.toFloat() / all[0].second).coerceAtLeast(0.01f)).height(8.dp).background(MaterialTheme.colorScheme.primary, RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp)))
                }
            }
        }
    }
}
