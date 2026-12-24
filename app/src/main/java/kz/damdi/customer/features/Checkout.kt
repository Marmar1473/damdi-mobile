@file:OptIn(
    androidx.compose.animation.ExperimentalSharedTransitionApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
)

package kz.damdi.customer

import android.location.LocationManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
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
import kotlinx.coroutines.*
import kz.damdi.customer.core.*

@Composable
fun Cart(ui: Ui, vm: CustomerModel, open: (Page) -> Unit, home: () -> Unit) {
    val b = ui.basket
    val r = b.restaurant
    if (r == null) {
        Stack {
            Title(str(R.string.empty))
            Action(R.string.home, onClick = home)
        }
        return
    }
    val pending = ui.data.attempt
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
    ) {
        item("restaurant", "restaurant") {
            Title(r.name)
            Availability(r)
        }
        items(b.rows, key = { it.dish.id }, contentType = { "line" }) { row ->
            Panel(Modifier.animateItem()) {
                RowLine {
                    Strong(row.dish.name, Modifier.weight(1f))
                    Strong(money(row.dish.priceMinor * row.count))
                }
                if (!row.dish.available) Hint(str(R.string.sold))
                Box(Modifier.widthIn(max = 180.dp)) { Step(ui, vm, r, row.dish) }
            }
        }
        item("total", "total") {
            Spacer(Modifier.height(16.dp))
            RowLine {
                Section(str(R.string.total))
                Spacer(Modifier.weight(1f))
                Section(money(b.total))
            }
            Spacer(Modifier.height(16.dp))
            if (pending != null) {
                Hint(str(R.string.uncertain))
                Action(R.string.retry, !ui.busy) { vm.place(pending.purchase) }
            } else
                Action(R.string.checkout, r.open && b.rows.all { it.dish.available }) {
                    vm.resetQuote()
                    open(Page(Screen.Checkout))
                }
        }
    }
}

@Composable
fun Totals(food: Long, delivery: Long, total: Long) {
    RowLine {
        Text(str(R.string.subtotal), Modifier.weight(1f))
        Text(money(food))
    }
    RowLine {
        Text(str(R.string.fee), Modifier.weight(1f))
        Text(money(delivery))
    }
    HorizontalDivider()
    RowLine {
        Strong(str(R.string.total), Modifier.weight(1f))
        Strong(money(total))
    }
}

/** Moving the pin less than this is a correction of the same house, not a new address. */
private const val SAME_PLACE_KM = 0.03

/** Empties a field that still holds the previous order's value. What the customer changed stays. */
private fun String.unless(previous: String?) = if (this == previous.orEmpty()) "" else this

@Composable
fun Checkout(ui: Ui, vm: CustomerModel) {
    val r = ui.basket.restaurant ?: return
    val last = ui.data.orders?.firstOrNull { it.address != null }
    val prior = ui.data.attempt?.purchase
    val a = prior?.address ?: last?.address
    var street by rememberSaveable { mutableStateOf(a?.street.orEmpty()) }
    var building by rememberSaveable { mutableStateOf(a?.building.orEmpty()) }
    var apartment by rememberSaveable { mutableStateOf(a?.apartment.orEmpty()) }
    var entrance by rememberSaveable { mutableStateOf(a?.entrance.orEmpty()) }
    var floor by rememberSaveable { mutableStateOf(a?.floor.orEmpty()) }
    var intercom by rememberSaveable { mutableStateOf(a?.intercom.orEmpty()) }
    var phone by rememberSaveable {
        mutableStateOf(prior?.contactPhone ?: ui.data.checkoutPhone ?: ui.user?.phone ?: last?.contactPhone.orEmpty())
    }
    var comment by rememberSaveable { mutableStateOf("") }
    var card by rememberSaveable { mutableStateOf(false) }
    var lat by rememberSaveable { mutableDoubleStateOf(prior?.dropoffLat ?: last?.dropoffLat ?: 51.145) }
    var lng by rememberSaveable { mutableDoubleStateOf(prior?.dropoffLng ?: last?.dropoffLng ?: 71.43) }
    var touched by rememberSaveable { mutableStateOf(a != null) }
    // The form still shows the last order's address with its pin.
    var prefilled by rememberSaveable { mutableStateOf(prior == null && last != null) }
    // Typing in street or building, so a slow location does not overwrite newer text.
    var edits by remember { mutableIntStateOf(0) }
    var denied by remember { mutableStateOf(false) }
    var locating by remember { mutableStateOf(false) }
    var noFix by remember { mutableStateOf(false) }
    val point = Point(lat, lng)
    fun move(p: Point, keepText: Boolean = false) {
        if (!ui.busy) {
            locating = false
            denied = false
            noFix = false
            val old = last?.takeIf { prefilled }
            val sameHouse = old != null && distanceKm(old.drop, p) < SAME_PLACE_KM
            if (!sameHouse && p != point) {
                if (old != null) {
                    street = street.unless(old.address?.street)
                    building = building.unless(old.address?.building)
                    apartment = apartment.unless(old.address?.apartment)
                    entrance = entrance.unless(old.address?.entrance)
                    floor = floor.unless(old.address?.floor)
                    intercom = intercom.unless(old.address?.intercom)
                    prefilled = false
                } else if (!touched) {
                    street = ""
                    building = ""
                }
                if (!keepText) touched = false
            }
            lat = p.lat
            lng = p.lng
            vm.resetQuote()
        }
    }
    val select: (Point) -> Unit = { move(it) }
    val context = LocalContext.current
    val permission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            result ->
            denied = result.values.none { it }
            locating = !denied
        }
    val located: (Point, Boolean) -> Unit = { p, keepText -> move(p, keepText) }
    val currentLocated by rememberUpdatedState(located)
    LaunchedEffect(locating) {
        if (!locating) return@LaunchedEffect
        val manager = context.getSystemService(LocationManager::class.java)
        val before = edits
        val fix = locate(manager) ?: locate(manager)
        if (fix != null) currentLocated(fix, edits != before) else noFix = true
        locating = false
    }
    LaunchedEffect(point) {
        delay(Motion.quick.toLong())
        vm.reverse(point)
        if (!touched)
            vm.state.value.label?.let { label ->
                val match = Regex("""^(.*?)[,\s]+(\S*\d\S*)$""").matchEntire(label.trim())
                street = (match?.groupValues?.get(1) ?: label).take(120)
                building = match?.groupValues?.get(2).orEmpty().take(20)
            }
    }
    LaunchedEffect(last?.id) {
        if (!touched && last != null && prior == null && lat == 51.145 && lng == 71.43) {
            last.address?.let { v ->
                street = v.street
                building = v.building
                apartment = v.apartment.orEmpty()
                entrance = v.entrance.orEmpty()
                floor = v.floor.orEmpty()
                intercom = v.intercom.orEmpty()
                touched = true
                prefilled = true
                select(last.drop)
            }
        }
    }
    val far = remember(point, r.point) { distanceKm(point, r.point) > 15.0 }
    val haptic = LocalHapticFeedback.current
    val online = ui.error !in listOf(R.string.offline, R.string.server)
    val valid =
        street.isNotBlank() && building.isNotBlank() && phonePattern.matches(phone.trim()) && !far
    var check by rememberSaveable { mutableStateOf(false) }
    Stack {
        if (prior != null && !ui.busy) {
            Strong(str(R.string.uncertain))
            Text(money(prior.expectedTotalMinor))
            Action(R.string.retry, !ui.busy) { vm.place(prior) }
            return@Stack
        }
        Section(str(R.string.pin))
        DeliveryMap(r.point, point, select = select)
        ui.label?.let { Hint(it) }
        if (denied) Hint(str(R.string.denied))
        if (noFix) Hint(str(R.string.no_location_fix))
        if (locating) LinearProgressIndicator(Modifier.fillMaxWidth())
        Action(R.string.location, enabled = !locating && !ui.busy, quiet = true) {
            noFix = false
            denied = false
            permission.launch(
                arrayOf(
                    android.Manifest.permission.ACCESS_COARSE_LOCATION,
                    android.Manifest.permission.ACCESS_FINE_LOCATION,
                )
            )
        }
        if (far) Text(str(R.string.far), color = palette.error)
        Field(
            R.string.street,
            street,
            error = if (check && street.isBlank()) str(R.string.required) else ui.fields["street"],
        ) {
            street = it
            touched = true
            edits++
        }
        Field(
            R.string.building,
            building,
            20,
            error =
                if (check && building.isBlank()) str(R.string.required) else ui.fields["building"],
        ) {
            building = it
            touched = true
            edits++
        }
        // The courier drives to the pin, so a new street with the old pin would go to the old house.
        val shown = last?.address?.takeIf { prefilled }
        if (shown != null && (street.trim() != shown.street || building.trim() != shown.building))
            Text(str(R.string.pin_behind), color = palette.error)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.weight(1f)) {
                Field(R.string.apartment, apartment, 10, error = ui.fields["apartment"]) { apartment = it }
            }
            Box(Modifier.weight(1f)) {
                Field(R.string.entrance, entrance, 10, error = ui.fields["entrance"]) { entrance = it }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.weight(1f)) {
                Field(R.string.floor_num, floor, 10, error = ui.fields["floor"]) { floor = it }
            }
            Box(Modifier.weight(1f)) {
                Field(R.string.intercom, intercom, 20, error = ui.fields["intercom"]) { intercom = it }
            }
        }
        Field(
            R.string.phone,
            phone,
            30,
            KeyboardType.Phone,
            if (check && !phonePattern.matches(phone.trim())) str(R.string.phone_hint)
            else ui.fields["contactPhone"],
        ) {
            phone = it
        }
        Field(R.string.comment, comment, 500, error = ui.fields["comment"], last = true) {
            comment = it
        }
        Choices(listOf(str(R.string.cash), str(R.string.card)), if (card) 1 else 0) {
            card = it == 1
        }
        if (!online) Hint(str(R.string.network))
        val q = ui.quote
        if (q == null)
            Action(R.string.quote, online && !ui.busy && !far) {
                check = true
                if (valid) vm.quote(point)
            }
        else
            Panel(rule = false) {
                HorizontalDivider(Modifier.padding(bottom = 10.dp))
                Strong(r.name)
                Text(
                    listOf(street, building, apartment, entrance, floor, intercom, phone, comment)
                        .filter { it.isNotBlank() }
                        .joinToString(" · ")
                )
                Hint(str(R.string.km, q.distanceKm))
                Totals(q.itemsTotalMinor, q.deliveryFeeMinor, q.totalMinor)
                Action(R.string.place, online && valid && !ui.busy) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    vm.place(
                        Purchase(
                            r.id,
                            ui.basket.rows.map { Line(it.dish.id, it.count) },
                            lat,
                            lng,
                            Address(
                                street.trim(),
                                building.trim(),
                                apartment,
                                entrance,
                                floor,
                                intercom,
                            ),
                            phone.trim(),
                            comment,
                            if (card) "CARD" else "CASH",
                            q.totalMinor,
                        )
                    )
                }
            }
    }
}

fun distanceKm(a: Point, b: Point): Double {
    val dLat = Math.toRadians(b.lat - a.lat)
    val dLng = Math.toRadians(b.lng - a.lng)
    val h =
        Math.pow(Math.sin(dLat / 2), 2.0) +
            Math.cos(Math.toRadians(a.lat)) *
                Math.cos(Math.toRadians(b.lat)) *
                Math.pow(Math.sin(dLng / 2), 2.0)
    return 12742 * Math.asin(Math.sqrt(h.coerceIn(0.0, 1.0)))
}
