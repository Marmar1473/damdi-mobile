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
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import java.time.*
import kotlin.math.ceil
import kotlinx.coroutines.*
import kz.damdi.customer.core.*

fun status(s: String) =
    when (s) {
        "CREATED" -> R.string.created
        "ACCEPTED" -> R.string.accepted
        "PREPARING" -> R.string.preparing
        "READY" -> R.string.ready
        "PICKED_UP" -> R.string.picked
        "DELIVERED" -> R.string.delivered
        "CANCELLED" -> R.string.cancelled
        "PAY_ON_DELIVERY" -> R.string.pay
        "PAID" -> R.string.paid
        "REFUNDED" -> R.string.refund
        "NOT_PAID" -> R.string.unpaid
        else -> R.string.missing
    }

@Composable
fun Orders(ui: Ui, open: (Page) -> Unit, home: () -> Unit) {
    val list = ui.data.orders
    val state = rememberLazyListState()
    if (list == null && ui.error != null) return
    Loading(list == null) {
        LazyColumn(
            Modifier.fillMaxSize(),
            state,
            contentPadding = PaddingValues(vertical = 16.dp),
        ) {
            item("title", "title") {
                Box(Modifier.padding(horizontal = 16.dp)) { Title(str(R.string.orders)) }
            }
            if (list.isNullOrEmpty())
                item("empty", "empty") {
                    Column(
                        Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Hint(str(R.string.no_orders))
                        Action(R.string.home, onClick = home)
                    }
                }
            listOf(false, true).forEach { done ->
                val rows = list.orEmpty().filter { it.done == done }
                if (rows.isNotEmpty())
                    item("header$done", "header") {
                        Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp)) {
                            Section(str(if (done) R.string.history else R.string.active))
                        }
                    }
                items(rows, key = { it.id }, contentType = { "order" }) { o ->
                    Panel(Modifier.animateItem(), { open(Page(Screen.Detail, o.id)) }, inset = 16.dp) {
                        Strong(if (o.done) o.restaurantName else ui.data.menus[o.restaurantId]?.restaurant?.name ?: o.restaurantName)
                        Hint(localTime(o.createdAt))
                        RowLine {
                            OrderState(o.status)
                            Spacer(Modifier.weight(1f))
                            Strong(money(o.totalMinor))
                        }
                        if (ui.pending.any { it.orderId == o.id })
                            TextButton(
                                { open(Page(Screen.Detail, o.id, rate = true)) },
                                contentPadding = PaddingValues(vertical = 8.dp),
                            ) {
                                Text(str(R.string.rate))
                            }
                    }
                }
            }
        }
    }
}

@Composable
fun Details(
    ui: Ui,
    vm: CustomerModel,
    id: String,
    open: (Page) -> Unit,
    startRating: Boolean = false,
) {
    val o = ui.data.orders?.find { it.id == id }
    if (o == null) {
        if (ui.error == null) Loading(true) {}
        return
    }
    val activeMenu by produceState<Menu?>(null, o.restaurantId, o.done, ui.data.catalogueLanguage) {
        value = if (o.done) null else ui.data.menus[o.restaurantId] ?: vm.activeMenu(o.restaurantId)
    }
    val names = remember(activeMenu) { activeMenu?.dishes?.associate { it.id to it.name }.orEmpty() }
    val live = ui.live?.takeIf { it.id == id }
    var confirm by remember { mutableIntStateOf(0) }
    var rating by rememberSaveable { mutableStateOf(startRating) }
    val review = ui.review?.takeIf { it.orderId == id }
    Stack {
        Title(if (o.done) o.restaurantName else activeMenu?.restaurant?.name ?: o.restaurantName)
        AnimatedContent(o.status, label = "progress") { OrderState(it) }
        if (!o.done) {
            live?.roads?.lastOrNull()?.let { last ->
                val prep =
                    if (o.status in listOf("READY", "PICKED_UP")) 0.0
                    else
                        (Instant.parse(o.createdAt).epochSecond + o.prepMinutes * 60 -
                                Instant.now().epochSecond)
                            .coerceAtLeast(0)
                            .toDouble()
                val eta =
                    maxOf(
                        prep,
                        if (live.roads.size > 1) live.roads.first().durationSeconds else 0.0,
                    ) + last.durationSeconds
                Section(str(R.string.eta, ceil(eta / 60).toInt()))
                Hint(str(R.string.km, last.distanceMeters / 1000))
                if (live.roads.any { it.approximate }) Hint(str(R.string.approx))
            }
            DeliveryMap(o.pickup, o.drop, live)
            if (o.courierId != null) Hint(live?.tracking?.courierName ?: str(R.string.courier))
        }
        live?.proof?.let {
            Strong(str(R.string.proof))
            var fullscreen by rememberSaveable(it.id) { mutableStateOf(false) }
            Picture(it.id, it.downloadUrl, "", Modifier.fillMaxWidth().height(224.dp)
                .clickable { fullscreen = true })
            if (fullscreen) androidx.compose.ui.window.Dialog(
                onDismissRequest = { fullscreen = false },
                properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
            ) {
                Box(Modifier.fillMaxSize().background(palette.scrim)) {
                    Picture(it.id, it.downloadUrl, "", Modifier.fillMaxSize(), androidx.compose.ui.layout.ContentScale.Fit)
                    FilledIconButton(
                        { fullscreen = false },
                        Modifier.align(Alignment.TopEnd).padding(12.dp),
                        shape = Tile,
                        colors = IconButtonDefaults.filledIconButtonColors(brand, onBrand),
                    ) {
                        Icon(Icons.Outlined.Close, str(R.string.back))
                    }
                }
            }
        }
        if (review != null) Action(R.string.rate) { rating = true }
        Panel(Modifier.animateContentSize()) {
            o.history.forEach { change ->
                RowLine {
                    Text(str(status(change.to)), Modifier.weight(1f))
                    Hint(localTime(change.at))
                }
                change.reason?.let { Hint(it) }
            }
        }
        Panel {
            Strong(o.dropoffAddress)
            o.address?.let { a ->
                listOf(
                        R.string.apartment to a.apartment,
                        R.string.entrance to a.entrance,
                        R.string.floor_num to a.floor,
                        R.string.intercom to a.intercom,
                    )
                    .forEach { (label, v) ->
                        if (!v.isNullOrBlank())
                            RowLine {
                                Hint(str(label))
                                Text(v)
                            }
                    }
            }
            o.comment?.let { Hint(it) }
            Text(str(if (o.paymentMethod == "CARD") R.string.card else R.string.cash))
            Hint(str(status(o.paymentStatus)))
            o.items.forEach { line ->
                RowLine {
                    Text(if (o.done) line.name else names[line.menuItemId] ?: line.name, Modifier.weight(1f))
                    Text("×" + line.quantity)
                    Text(money(line.unitPriceMinor * line.quantity))
                }
            }
            Totals(o.itemsTotalMinor, o.deliveryFeeMinor, o.totalMinor)
        }
        if (o.status == "CREATED")
            Action(R.string.cancel, !ui.busy, true) { confirm = R.string.cancel }
        if (o.done) Action(R.string.repeat_order, !ui.busy) { confirm = R.string.repeat_notice }
    }
    if (confirm != 0) {
        val action = confirm
        Confirm(action, { confirm = 0 }) {
            if (action == R.string.cancel) vm.cancel(id)
            else vm.repeatOrder(o) { open(Page(Screen.Cart)) }
        }
    }
    if (rating && review != null)
        ModalBottomSheet(onDismissRequest = { rating = false }, containerColor = palette.surfaceContainerHigh) {
            var votes by remember { mutableStateOf(mapOf<String, Int>()) }
            val haptic = LocalHapticFeedback.current
            Stack {
                Title(str(R.string.rate))
                Hint(str(R.string.final_rating, localTime(review.rateUntil)))
                review.dishes.forEach { d ->
                    Strong(d.name)
                    FlowRow {
                        (1..5).forEach { n ->
                            val selected = n <= (d.stars ?: votes[d.menuItemId] ?: 0)
                            IconButton(
                                {
                                    votes = votes + (d.menuItemId to n)
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                },
                                enabled = review.canRate && d.stars == null && !ui.busy,
                            ) {
                                Icon(
                                    if (selected) Icons.Outlined.Star
                                    else Icons.Outlined.StarBorder,
                                    str(R.string.star, n),
                                    tint =
                                        if (selected) palette.tertiary else palette.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                Notice(ui, vm)
                if (review.canRate)
                    Action(R.string.send, votes.isNotEmpty() && !ui.busy) {
                        vm.rate(id, votes) { rating = false }
                    }
            }
        }
}

@Composable
private fun OrderState(value: String) =
    Text(
        str(status(value)),
        color =
            when (value) {
                "CANCELLED" -> palette.error
                "DELIVERED" -> palette.onSurfaceVariant
                else -> palette.primary
            },
        style = MaterialTheme.typography.labelLarge,
    )
