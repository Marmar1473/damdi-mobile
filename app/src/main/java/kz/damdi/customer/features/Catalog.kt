@file:OptIn(
    androidx.compose.animation.ExperimentalSharedTransitionApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
)

package kz.damdi.customer

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.stringResource as str
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.*
import java.time.*
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.*
import kz.damdi.customer.core.*

fun restaurantKey(r: Restaurant) = r.id

typealias Shared = @Composable (String) -> Modifier

@Composable
fun Availability(r: Restaurant) {
    val label =
        when {
            !r.acceptingOrders -> str(R.string.paused)
            r.open -> str(R.string.open)
            r.opensAt != null -> str(R.string.opens, localTime(r.opensAt))
            else -> str(R.string.closed)
        }
    Text(
        label,
        color = if (r.open) palette.onSurfaceVariant else palette.error,
        style = MaterialTheme.typography.labelLarge,
    )
}

@Composable
fun Home(ui: Ui, vm: CustomerModel, open: (Page) -> Unit, shared: Shared) {
    val state = rememberLazyListState()
    var search by rememberSaveable { mutableStateOf("") }
    var selectedCuisine by rememberSaveable { mutableStateOf<String?>(null) }
    val language = ui.data.catalogueLanguage
    val q = selectedCuisine?.let { cuisineLabel(it, language) } ?: search
    val list = remember(ui.data.shops, language) {
        ui.data.shops?.map { it.copy(cuisine = cuisineLabel(it.cuisine, language)) }
    }
    val visible =
        remember(q, list, selectedCuisine) {
            list.orEmpty().filter {
                if (selectedCuisine != null) it.cuisine == q
                else it.name.contains(q.trim(), true) || it.cuisine.contains(q.trim(), true)
            }
        }
    val pending = ui.pending.firstOrNull { it.orderId !in ui.data.dismissed }
    val scope = rememberCoroutineScope()
    if (list == null && ui.error != null) return
    Loading(list == null) {
        LazyColumn(
            Modifier.fillMaxSize(),
            state,
            contentPadding = PaddingValues(vertical = 16.dp),
        ) {
            item("search", "filters") {
                Text(
                    buildAnnotatedString {
                        append("Dämdi")
                        withStyle(SpanStyle(color = palette.tertiary)) { append("·") }
                    },
                    Modifier.padding(horizontal = 16.dp),
                    style = MaterialTheme.typography.headlineMedium,
                )
                TextField(
                    q,
                    { selectedCuisine = null; search = it.take(120) },
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 12.dp),
                    placeholder = { Text(str(R.string.search)) },
                    leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    singleLine = true,
                    shape = Tile,
                    keyboardOptions =
                        androidx.compose.foundation.text.KeyboardOptions(
                            imeAction = ImeAction.Search
                        ),
                    colors = flatFieldColors(palette.surfaceContainer),
                )
                Row(
                    Modifier.horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    (listOf("") + list.orEmpty().map { it.cuisine }.distinct()).forEach { c ->
                        Pill(c.ifBlank { str(R.string.all) }, q == c) {
                            search = ""
                            selectedCuisine = c.ifBlank { null }
                            scope.launch { state.scrollToItem(0) }
                        }
                    }
                }
            }
            if (pending != null)
                item("rating", "reminder") {
                    Panel(inset = 16.dp) {
                        Strong(pending.restaurantName)
                        RowLine {
                            val source = remember {
                                androidx.compose.foundation.interaction.MutableInteractionSource()
                            }
                            FilledTonalButton(
                                { open(Page(Screen.Detail, pending.orderId, rate = true)) },
                                Modifier.press(source),
                                shape = Tile,
                                interactionSource = source,
                            ) {
                                Text(str(R.string.rate))
                            }
                            Spacer(Modifier.weight(1f))
                            TextButton({ vm.dismiss(pending.orderId) }) {
                                Text(str(R.string.later))
                            }
                        }
                    }
                }
            if (visible.isEmpty())
                item("empty", "empty") {
                    Column(
                        Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Hint(str(R.string.nothing))
                        Action(R.string.all, quiet = true) { selectedCuisine = null; search = "" }
                    }
                }
            items(visible, key = ::restaurantKey, contentType = { "restaurant" }) { r ->
                Panel(
                    Modifier.animateItem(),
                    { open(Page(Screen.Menu, r.id)) },
                    inset = 16.dp,
                    rule = false,
                ) {
                    Picture(r.id, r.imageUrl, r.name, shared(r.id).fillMaxWidth().height(164.dp))
                    RowLine {
                        Strong(r.name, Modifier.weight(1f))
                        Hint(str(R.string.minutes, r.avgPrepMinutes))
                    }
                    Hint(r.cuisine)
                    Availability(r)
                }
            }
        }
    }
}

@Composable
fun Step(ui: Ui, vm: CustomerModel, r: Restaurant, d: Dish, main: Boolean = false) {
    val n = ui.basket.rows.find { it.dish.id == d.id }?.count ?: 0
    var replace by remember { mutableStateOf(false) }
    val feedback = LocalHapticFeedback.current
    val add = {
        feedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        if (ui.basket.restaurant?.id?.let { it != r.id } == true) replace = true
        else vm.change(r, d, 1)
    }
    val enabled = r.open && d.available && n < 50 && !ui.busy && ui.data.attempt == null
    AnimatedContent(
        n > 0,
        transitionSpec = { fadeIn(tween(Motion.quick)) togetherWith fadeOut(tween(Motion.quick)) },
        label = "step",
    ) { has ->
        if (!has)
            Action(
                if (d.available) R.string.add else R.string.sold,
                enabled,
                quiet = !main,
                onClick = add,
            )
        else
            Row(
                Modifier.fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .background(palette.surfaceContainer, Tile),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton({ vm.change(r, d, -1) }, enabled = !ui.busy && ui.data.attempt == null) {
                    Icon(
                        Icons.Outlined.Remove,
                        str(R.string.less),
                    )
                }
                Strong(n.toString())
                IconButton(add, enabled = enabled) { Icon(Icons.Outlined.Add, str(R.string.more)) }
            }
    }
    if (replace) Confirm(R.string.replace, { replace = false }) { vm.change(r, d, 1) }
}

@Composable
fun DishInfo(d: Dish) {
    d.description?.let { Hint(it) }
    val rating = d.rating
    Text(
        if (rating?.average == null) str(R.string.fresh)
        else str(R.string.stars, rating.average, rating.count),
        style = MaterialTheme.typography.bodyMedium,
    )
    d.nutrition?.let { n ->
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf(
                    n.weightGrams to R.string.weight,
                    n.kcal to R.string.calories,
                    n.proteinG to R.string.protein,
                    n.fatG to R.string.fat,
                    n.carbsG to R.string.carbs,
                )
                .forEach { (v, id) -> if (v != null) Caption(str(id, v)) }
        }
    }
}

@Composable
fun MenuScreen(
    ui: Ui,
    vm: CustomerModel,
    page: Page,
    shared: Shared,
) {
    val m = ui.data.menus[page.id]
    val r = m?.restaurant ?: ui.data.shops?.find { it.id == page.id }
    if (r == null) {
        if (ui.error == null) Loading(true) {}
        return
    }
    val state = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var selected by rememberSaveable(page.id) { mutableStateOf<String?>(null) }
    val selectedDish = m?.dishes?.find { it.id == selected }
    if (selectedDish != null) {
        ModalBottomSheet(
            onDismissRequest = { selected = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = palette.surfaceContainerHigh,
        ) {
            Stack {
                Picture(selectedDish.id, selectedDish.imageUrl, "", Modifier.fillMaxWidth().height(240.dp))
                Title(selectedDish.name)
                DishInfo(selectedDish)
                Strong(money(selectedDish.priceMinor))
                Step(ui, vm, r, selectedDish, main = true)
                Spacer(Modifier.height(12.dp))
            }
        }
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        state,
        contentPadding = PaddingValues(bottom = 16.dp),
    ) {
        item(r.id, "header") {
            Panel(inset = 16.dp, rule = false) {
                Picture(r.id, r.imageUrl, r.name, shared(r.id).fillMaxWidth().height(192.dp))
                Title(r.name)
                Availability(r)
                r.description?.let { Hint(it) }
                Hint(r.address)
                r.phone?.let { Text(it) }
                var expanded by rememberSaveable { mutableStateOf(false) }
                Suggestion(str(R.string.hours), expanded) { expanded = !expanded }
                AnimatedVisibility(expanded) {
                    Column {
                        if (r.openingHours.isEmpty()) Hint(str(R.string.always))
                        r.openingHours.forEach { h ->
                            RowLine {
                                Text(
                                    DayOfWeek.of(h.day)
                                        .getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                                    Modifier.widthIn(min = 40.dp),
                                )
                                Hint(h.opens + " – " + h.closes)
                            }
                        }
                    }
                }
            }
        }
        if (m == null) item("loading", "loading") { if (ui.error == null) Loading(true) {} }
        else {
            item("categories", "chips") {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    m.categories.forEachIndexed { i, c ->
                        Suggestion(c.name) {
                            scope.launch {
                                state.animateScrollToItem(
                                    2 + m.categories.take(i).sumOf { 1 + it.items.size }
                                )
                            }
                        }
                    }
                }
            }
            m.categories.forEach { c ->
                item(c.id, "category") {
                    Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp)) {
                        Section(c.name)
                    }
                }
                items(c.items, key = { it.id }, contentType = { "dish" }) { d ->
                    Panel(Modifier.animateItem(), { selected = d.id }, inset = 16.dp) {
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Column(
                                Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Strong(d.name)
                                DishInfo(d)
                            }
                            Picture(d.id, d.imageUrl, "", shared(d.id).size(104.dp))
                        }
                        RowLine {
                            Strong(money(d.priceMinor), Modifier.weight(1f))
                            Box(Modifier.widthIn(max = 180.dp)) { Step(ui, vm, r, d) }
                        }
                    }
                }
            }
        }
    }
}
