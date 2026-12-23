package kz.damdi.customer

import androidx.lifecycle.*
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import javax.inject.Inject
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.*
import kotlinx.serialization.Serializable
import kz.damdi.customer.core.*
import retrofit2.HttpException

enum class Screen {
    Home,
    Menu,
    Cart,
    Checkout,
    Orders,
    Detail,
    Profile,
    Edit,
    Password,
    Support,
    Login,
}

@Serializable
data class Page(
    val screen: Screen,
    val id: String = "",
    val rate: Boolean = false,
)

data class Live(
    val id: String,
    val tracking: Tracking?,
    val roads: List<Road>,
    val proof: Photo? = null,
)

data class Ui(
    val data: Snapshot = Snapshot(),
    val ready: Boolean = false,
    val login: Boolean = false,
    val busy: Boolean = false,
    val error: Int? = null,
    val fields: Map<String, String> = emptyMap(),
    val until: Long = 0,
    val revision: Int = 0,
    val pending: List<Ratings> = emptyList(),
    val review: Ratings? = null,
    val live: Live? = null,
    val chat: Chat = Chat(),
    val sending: String? = null,
    val quote: Quote? = null,
    val label: String? = null,
    val placed: String? = null,
    val navigationEpoch: Int = 0,
) {
    val unread
        get() =
            chat.messages.lastOrNull()?.let { it.author != "CUSTOMER" && it.id != data.seen } ==
                true

    val user
        get() = data.session?.user

    val basket
        get() = data.basket
}

@HiltViewModel
class CustomerModel @Inject constructor(private val store: CustomerStore) : ViewModel() {
    private val mutable = MutableStateFlow(Ui())
    val state = mutable.asStateFlow()
    private var ui: Ui
        get() = mutable.value
        set(value) {
            mutable.value = value
        }

    private val api = store.api { state.value.data.session?.token }
    private val mutex = Mutex()
    private var language = "ru"

    private fun Snapshot.forLanguage() =
        if (catalogueLanguage == language) this
        else copy(shops = null, menus = emptyMap(), catalogueLanguage = language)

    fun selectLanguage(code: String) {
        language = code.takeIf { it in setOf("ru", "kk", "en") } ?: "ru"
        if (ui.ready) update(ui.data.forLanguage())
    }

    private suspend fun persist() = mutex.withLock { store.save(ui.data) }

    private fun update(data: Snapshot) {
        if (data == ui.data) return
        ui = ui.copy(data = data)
        viewModelScope.launch {
            try {
                persist()
            } catch (e: Exception) {
                ui = ui.copy(error = R.string.storage)
            }
        }
    }

    init {
        viewModelScope.launch {
            runCatching { store.load() }
                .onSuccess { ui = Ui(it.forLanguage(), ready = true) }
                .onFailure { ui = Ui(ready = true, error = R.string.storage) }
            ui.data.session?.let { current ->
                request {
                    val profile = api.me()
                    if (ui.data.session == current) session(current.copy(user = profile))
                }
            }
        }
    }

    private fun session(s: Session) {
        val same = ui.data.owner == null || ui.data.owner == s.user.id
        val data = if (same) ui.data else Snapshot(theme = ui.data.theme, catalogueLanguage = language)
        if (!same) ui = Ui(ready = true, navigationEpoch = ui.navigationEpoch + 1)
        val profileChanged = data.session?.user?.phone != s.user.phone && data.session != null
        update(data.copy(session = s, owner = s.user.id,
            checkoutPhone = if (profileChanged) null else data.checkoutPhone))
        ui = ui.copy(login = false)
    }

    fun logout(expired: Boolean = false) {
        val data = ui.data
        ui = Ui(ready = true, login = expired, navigationEpoch = ui.navigationEpoch + 1)
        val cleared =
            if (expired) data.copy(session = null, orders = null)
            else Snapshot(theme = data.theme, shops = data.shops, menus = data.menus, catalogueLanguage = language)
        ui = ui.copy(data = cleared)
        viewModelScope.launch {
            runCatching { persist() }.onFailure { ui = ui.copy(error = R.string.storage) }
        }
    }

    fun retry() {
        ui = ui.copy(revision = ui.revision + 1, error = null, fields = emptyMap())
    }

    fun clear() {
        ui =
            ui.copy(
                error = if (ui.until > System.currentTimeMillis()) R.string.wait_hint else null,
                fields = emptyMap(),
                placed = null,
            )
    }

    fun theme(n: Int) = update(ui.data.copy(theme = n))

    fun dismiss(id: String) = update(ui.data.copy(dismissed = ui.data.dismissed + id))

    private suspend fun request(login: Boolean = false, block: suspend () -> Unit): Boolean {
        if (ui.until > System.currentTimeMillis()) return false
        val originalToken = ui.data.session?.token
        try {
            block()
            return true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val http = e as? HttpException
            val p =
                http?.let {
                    runCatching {
                            json.decodeFromString<Problem>(it.response()!!.errorBody()!!.string())
                        }
                        .getOrNull()
                }
            val msg =
                when (http?.code()) {
                    401 ->
                        if (login) R.string.wrong
                        else {
                            if (originalToken == null || ui.data.session?.token != originalToken) return false
                            // A failed downstream request need not mean the identity has expired.
                            val rejected = try {
                                api.me()
                                false
                            } catch (cancel: CancellationException) {
                                throw cancel
                            } catch (failure: Exception) {
                                (failure as? HttpException)?.code() == 401
                            }
                            if (ui.data.session?.token != originalToken) return false
                            if (rejected) {
                                logout(true)
                                R.string.expired
                            } else R.string.server
                        }
                    403 -> R.string.blocked
                    404 -> R.string.missing
                    409 -> R.string.conflict
                    429 -> {
                        val seconds =
                            http.response()?.headers()?.get("Retry-After")?.let { value ->
                                value.toLongOrNull()
                                    ?: runCatching {
                                            java.time.ZonedDateTime.parse(
                                                    value,
                                                    java.time.format.DateTimeFormatter
                                                        .RFC_1123_DATE_TIME,
                                                )
                                                .toEpochSecond() - Instant.now().epochSecond
                                        }
                                        .getOrNull()
                            }
                                ?: Regex("(\\d+) minute")
                                    .find(p?.detail.orEmpty())
                                    ?.groupValues
                                    ?.get(1)
                                    ?.toLong()
                                    ?.times(60)
                                ?: 60L
                        val end =
                            p?.lockedUntil?.let {
                                runCatching { Instant.parse(it).toEpochMilli() }.getOrNull()
                            } ?: (System.currentTimeMillis() + seconds * 1000)
                        ui = ui.copy(until = end)
                        viewModelScope.launch {
                            delay((end - System.currentTimeMillis()).coerceAtLeast(1))
                            retry()
                        }
                        R.string.wait_hint
                    }
                    400 -> R.string.invalid
                    else -> if (store.offline()) R.string.offline else R.string.server
                }
            ui =
                ui.copy(
                    error = msg,
                    fields =
                        p?.errors.orEmpty().associate {
                            it.field.substringAfterLast('.') to it.message
                        },
                )
            return false
        }
    }

    private fun act(login: Boolean = false, block: suspend () -> Unit) {
        if (ui.busy || ui.until > System.currentTimeMillis()) return
        ui = ui.copy(busy = true, error = null, fields = emptyMap())
        viewModelScope.launch {
            try {
                request(login, block)
            } finally {
                ui = ui.copy(busy = false, sending = null)
            }
        }
    }

    fun authenticate(body: Map<String, String>) =
        act(true) {
            val s = if ("fullName" in body) api.register(body) else api.login(body)
            session(s)
        }

    fun account(body: Map<String, String>, done: () -> Unit) = act {
        session(
            if ("newPassword" in body) api.password(body)
            else ui.data.session!!.copy(user = api.edit(body))
        )
        done()
    }

    fun change(r: Restaurant, d: Dish, n: Int) {
        if (ui.data.attempt != null) {
            ui = ui.copy(error = R.string.uncertain)
            return
        }
        update(ui.data.copy(basket = ui.basket.change(r, d, n)))
        ui = ui.copy(quote = null)
    }

    private suspend fun menu(id: String): Menu {
        val lang = language
        val m = api.menu(id, lang)
        if (lang != language) throw CancellationException("Catalogue language changed")
        val b = if (ui.data.attempt == null) ui.basket.reconcile(m) else ui.basket
        if (b.total != ui.basket.total) ui = ui.copy(quote = null, error = R.string.changed)
        update(ui.data.copy(menus = ui.data.menus + (id to m), basket = b))
        return m
    }

    suspend fun refresh(page: Page): Boolean {
        if (ui.busy) return true
        val previous = ui.error
        val success = request {
            when (page.screen) {
                Screen.Home -> {
                    val lang = language
                    val shops = api.restaurants(lang).sortedByDescending { it.open }
                    if (lang == language) update(ui.data.copy(shops = shops))
                }
                Screen.Menu -> menu(page.id)
                Screen.Cart -> ui.basket.restaurant?.let { menu(it.id) }
                Screen.Orders,
                Screen.Checkout -> {
                    val orders = api.orders()
                    update(ui.data.copy(orders = orders))
                }
                Screen.Detail -> detail(page.id)
                Screen.Profile -> {
                    val s = ui.data.session ?: return@request
                    val me = api.me()
                    if (ui.data.session == s) {
                        session(s.copy(user = me))
                        if (me.role == "CUSTOMER" && !me.mustChangePassword) {
                            val chat = api.chat()
                            if (ui.user?.id == me.id) ui = ui.copy(chat = chat)
                        }
                    }
                }
                Screen.Support -> {
                    val c = api.chat()
                    if (!ui.busy) {
                        ui = ui.copy(chat = c)
                        update(ui.data.copy(seen = c.messages.lastOrNull()?.id))
                    }
                }
                else -> return@request
            }
            if (ui.user?.role == "CUSTOMER" && page.screen in listOf(Screen.Home, Screen.Orders)) {
                val list = api.pending()
                ui = ui.copy(pending = list.filter { it.canRate })
            }
        }
        if (
            success && previous == ui.error && previous in listOf(R.string.offline, R.string.server)
        )
            clear()
        return success
    }

    suspend fun activeMenu(id: String): Menu? =
        try {
            api.menu(id, language)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }

    private suspend fun detail(id: String) {
        val order = api.order(id)
        if (ui.busy) return
        update(ui.data.withOrder(order))
        if (order.done) {
            if (order.status == "DELIVERED") {
                val ratings = api.ratings(id)
                ui = ui.copy(review = ratings)
                val photo =
                    if (order.courierId != null) api.photos(id).find { it.status == "VERIFIED" }
                    else null
                ui = ui.copy(live = Live(id, null, emptyList(), photo))
            }
            return
        }
        val t = order.courierId?.let { api.track(id) }
        val courier = t?.courierLocation
        val pickup = t?.pickup ?: order.pickup
        val drop = t?.dropoff ?: order.drop
        val points =
            if (courier == null) listOf(pickup, drop)
            else if (order.status == "PICKED_UP") listOf(courier, drop)
            else listOf(courier, pickup, drop)
        if (ui.live?.id != id || ui.live?.tracking != t)
            ui = ui.copy(live = Live(id, t, ui.live?.takeIf { it.id == id }?.roads.orEmpty()))
        // Keep position polling independent of slow or unavailable routing.
        val roads = try {
            withTimeoutOrNull(3000) {
                points.zipWithNext { a, b -> api.route(a.lat, a.lng, b.lat, b.lng) }
            }.orEmpty()
        } catch (e: java.io.IOException) {
            emptyList()
        } catch (e: HttpException) {
            if (e.code() < 500) throw e
            emptyList()
        }
        ui = ui.copy(live = Live(id, t, roads))
    }

    fun cancel(id: String) = act {
        val o = api.cancel(id, mapOf("to" to "CANCELLED"))
        update(ui.data.withOrder(o))
    }

    fun repeatOrder(o: Order, done: () -> Unit) = act {
        if (ui.data.attempt != null) {
            ui = ui.copy(error = R.string.uncertain)
            return@act
        }
        val m = menu(o.restaurantId)
        val rows =
            o.items.mapNotNull { line ->
                m.dishes
                    .find { it.id == line.menuItemId && it.available }
                    ?.let { Entry(it, line.quantity) }
            }
        if (rows.isEmpty() || !m.restaurant.open) ui = ui.copy(error = R.string.unavailable)
        else {
            update(ui.data.copy(basket = Basket(m.restaurant, rows)))
            done()
        }
    }

    fun rate(id: String, stars: Map<String, Int>, done: () -> Unit) = act {
        val r = api.rate(id, RatingRequest(stars.map { Stars(it.key, it.value) }))
        ui = ui.copy(review = r, pending = ui.pending.filterNot { it.orderId == id })
        done()
    }

    fun send(text: String, done: () -> Unit) = act {
        ui = ui.copy(sending = text)
        val c = api.send(mapOf("text" to text))
        ui = ui.copy(chat = c)
        update(ui.data.copy(seen = c.messages.lastOrNull()?.id))
        done()
    }

    suspend fun reverse(p: Point) {
        ui = ui.copy(label = null)
        request {
            val l = api.reverse(p.lat, p.lng)
            ui = ui.copy(label = l.label)
        }
    }

    fun resetQuote() {
        ui = ui.copy(quote = null)
    }

    private suspend fun price(point: Point) {
        val r = ui.basket.restaurant ?: return
        val m = menu(r.id)
        if (!m.restaurant.open || ui.basket.rows.any { !it.dish.available }) {
            ui = ui.copy(error = R.string.unavailable)
            return
        }
        val q =
            api.quote(
                Pricing(
                    r.id,
                    ui.basket.rows.map { Line(it.dish.id, it.count) },
                    point.lat,
                    point.lng,
                )
            )
        ui = ui.copy(quote = q)
    }

    fun quote(point: Point) = act {
        resetQuote()
        price(point)
    }

    fun place(p: Purchase) = act {
        val attempt = ui.data.attempt ?: Attempt(p)
        ui = ui.copy(data = ui.data.copy(attempt = attempt, checkoutPhone = attempt.purchase.contactPhone.trim()))
        persist()
        try {
            val o = api.buy(attempt.key, attempt.purchase)
            update(ui.data.withOrder(o).copy(basket = Basket(), attempt = null))
            ui = ui.copy(quote = null, placed = o.id)
        } catch (e: HttpException) {
            if (e.code() in listOf(400, 403, 404, 409, 429)) {
                update(ui.data.copy(attempt = null))
                resetQuote()
            }
            if (e.code() != 409) throw e
            if (e.response()?.errorBody()?.string()?.contains("already submitted") == true) {
                ui = ui.copy(error = R.string.check_orders)
            } else {
                price(Point(p.dropoffLat, p.dropoffLng))
                ui = ui.copy(error = R.string.changed)
            }
        }
    }
}
