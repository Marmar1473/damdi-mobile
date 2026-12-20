package kz.damdi.courier

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource as str
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.*
import kz.damdi.courier.core.*

private val periods = listOf(7, 30, 90)

@Composable
fun Statistics(vm: Dispatch) {
    var count by rememberSaveable { mutableStateOf(false) }
    var days by rememberSaveable { mutableIntStateOf(7) }
    var retry by remember { mutableIntStateOf(0) }
    var data by remember(days) { mutableStateOf<CourierStats?>(null) }
    var failed by remember(days) { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current
    LaunchedEffect(days, retry, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                val result = vm.earnings(days)
                failed = result == null
                if (result != null) data = result
                delay(30_000)
            }
        }
    }
    Stack {
        Title(str(R.string.stats_title))
        Choices(periods.map { str(R.string.stats_days, it) }, periods.indexOf(days)) {
            days = periods[it]
        }
        if (failed) {
            Hint(str(R.string.stats_failed))
            Action(R.string.retry, quiet = true) { failed = false; retry++ }
        }
        val stats = data
        if (stats == null) {
            if (!failed) LinearProgressIndicator(Modifier.fillMaxWidth())
        } else {
            StatsContent(stats, count) { count = it }
        }
    }
}

@Composable
internal fun StatsContent(stats: CourierStats, count: Boolean, changeMetric: (Boolean) -> Unit) {
    val today = stats.daily.lastOrNull() ?: return
    val locale = LocalConfiguration.current.locales[0]
    val date = remember(locale) { DateTimeFormatter.ofPattern("dd.MM", locale) }
    fun short(day: String) = LocalDate.parse(day).format(date)
    Column(
        Modifier.fillMaxWidth().clip(Tile).background(
            Brush.linearGradient(listOf(palette.primaryContainer, palette.secondaryContainer, palette.surface))
        ).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Strong(str(R.string.stats_today))
        AnimatedContent(today.earningsMinor, label = "today") {
            Text(money(it, locale), style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Black, color = palette.onPrimaryContainer)
        }
        Hint(str(R.string.stats_completed, today.delivered))
        HorizontalDivider(Modifier.padding(vertical = 6.dp), color = palette.onPrimaryContainer.copy(alpha = .16f))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Hint(short(stats.from) + " – " + short(stats.to))
                Strong(money(stats.earningsMinor, locale))
                Hint(str(R.string.stats_completed, stats.delivered))
            }
            Column(Modifier.weight(1f)) {
                Hint(str(R.string.stats_average))
                Strong(money(stats.averageMinor, locale))
            }
        }
    }
    Panel {
        var selected by rememberSaveable(stats.from, stats.to) { mutableStateOf(today.day) }
        val day = stats.daily.firstOrNull { it.day == selected } ?: today
        Choices(listOf(str(R.string.stats_money), str(R.string.jobs)), if (count) 1 else 0) {
            changeMetric(it == 1)
        }
        AnimatedContent(day to count, label = "selected day") { (d, deliveries) ->
            Column {
                Hint(LocalDate.parse(d.day).format(DateTimeFormatter.ofPattern("EEEE, dd.MM", locale)))
                val amount = money(d.earningsMinor, locale)
                val completed = str(R.string.stats_completed, d.delivered)
                Strong(if (deliveries) "$completed  ·  $amount" else "$amount  ·  $completed")
            }
        }
        key(stats.from, stats.to) {
            DayBars(stats.daily, count, day.day) { selected = it }
        }
        Hint(str(if (stats.daily.size > 7) R.string.stats_swipe else R.string.stats_tap))
    }
    Hint(str(R.string.stats_note))
}

@Composable
private fun DayBars(days: List<StatsDay>, count: Boolean, selected: String, select: (String) -> Unit) {
    fun metric(day: StatsDay) = if (count) day.delivered else day.earningsMinor
    val max = days.maxOf(::metric).coerceAtLeast(1)
    val state = rememberLazyListState((days.size - 7).coerceAtLeast(0))
    val entrance = remember { Animatable(0f) }
    LaunchedEffect(count) {
        if (entrance.value > 0f) entrance.animateTo(.35f, tween(Motion.quick))
        entrance.animateTo(1f, tween(Motion.glide + Motion.quick))
    }
    val locale = LocalConfiguration.current.locales[0]
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = maxWidth / 7
        LazyRow(Modifier.fillMaxWidth(), state = state) {
            itemsIndexed(days, key = { _, d -> d.day }) { index, day ->
                val active = day.day == selected
                val accent = if (count) palette.tertiary else palette.primary
                val shade by androidx.compose.animation.animateColorAsState(
                    if (active) accent else accent.copy(alpha = .45f),
                    tween(Motion.quick), label = "day highlight",
                )
                val ratio by animateFloatAsState(metric(day).toFloat() / max, Motion.gentle, label = "bar")
                val info = day.day + ", " + money(day.earningsMinor, locale) + ", " +
                    str(R.string.stats_completed, day.delivered)
                Column(
                    Modifier.width(width).clip(Tile).clickable { select(day.day) }
                        .semantics { contentDescription = info; this.selected = active }.padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(Modifier.height(148.dp).fillMaxWidth(.55f).clip(CircleShape)
                        .background(palette.surfaceContainerHigh), contentAlignment = Alignment.BottomCenter) {
                        val wave = (entrance.value * 1.4f - (index % 7) * .06f).coerceIn(0f, 1f)
                        Box(Modifier.fillMaxWidth().fillMaxHeight((ratio * wave).coerceIn(0f,1f))
                            .clip(CircleShape).background(shade))
                    }
                    Surface(
                        color = if (active) palette.primaryContainer else androidx.compose.ui.graphics.Color.Transparent,
                        shape = CircleShape,
                    ) {
                        Text(day.day.takeLast(2), Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                            color = if (active) palette.onPrimaryContainer else palette.onSurfaceVariant,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }
        }
    }
}
