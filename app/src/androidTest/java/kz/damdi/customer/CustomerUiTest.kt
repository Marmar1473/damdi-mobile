package kz.damdi.customer

import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import java.lang.reflect.Proxy
import kz.damdi.customer.core.*
import org.junit.*
import org.junit.Assert.*

class CustomerUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val shop =
        Restaurant(
            "r",
            "Test kitchen",
            "Cuisine",
            address = "Street",
            lat = 51.1,
            lng = 71.4,
            avgPrepMinutes = 15,
            active = true,
            acceptingOrders = true,
            openNow = true,
        )
    private val dish = Dish("d", "Rice", priceMinor = 12300, available = true)
    private val menu = Menu(shop, listOf(Category("c", "Lunch", listOf(dish))))
    private val shops = (1..24).map { shop.copy(id = "r$it", name = "Kitchen $it") }
    private val api =
        Proxy.newProxyInstance(Api::class.java.classLoader, arrayOf(Api::class.java)) {
            _,
            method,
            args ->
            when (method.name) {
                "restaurants" -> shops
                "menu" -> menu.copy(restaurant = shops.firstOrNull { it.id == args[0] } ?: shop)
                "pending",
                "orders" -> emptyList<Order>()
                "login" -> Session("test", User("u", "test@example.invalid", "CUSTOMER", "Test"))
                "quote" -> Quote(12300, 500, 12800, 1.0)
                else -> error(method.name)
            }
        } as Api

    private fun model(data: Snapshot = Snapshot()) =
        CustomerModel(
            object : CustomerStore {
                override fun api(token: () -> String?) = this@CustomerUiTest.api

                override suspend fun load() = data

                override suspend fun save(data: Snapshot) {}

                override fun offline() = false
            }
        )

    private fun label(id: Int) =
        InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

    @Test
    fun login() {
        val vm = model()
        compose.setContent {
            Theme(false) { Auth(vm.state.collectAsState().value, vm, Screen.Login) {} }
        }
        compose.onAllNodes(hasSetTextAction())[0].performTextInput("test@example.invalid")
        compose.onAllNodes(hasSetTextAction())[1].performTextInput("temporary")
        compose
            .onNode(hasText(label(R.string.login)) and hasClickAction())
            .performScrollTo()
            .performClick()
        compose.runOnIdle { assertEquals("u", vm.state.value.user?.id) }
    }

    @Test
    fun addAndReviewBasket() {
        val vm = model()
        var page: Page? = null
        compose.setContent {
            Theme(false) {
                val ui by vm.state.collectAsState()
                if (ui.basket.rows.isEmpty()) Step(ui, vm, shop, dish)
                else Cart(ui, vm, { page = it }) {}
            }
        }
        compose.onNodeWithText(label(R.string.add)).performClick()
        compose.onNodeWithText(label(R.string.checkout)).performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(Screen.Checkout, page?.screen)
            assertEquals(12300L, vm.state.value.basket.total)
        }
    }

    @Test
    fun restoredListKeepsVisibleRestaurant() {
        val vm = model(Snapshot(shops = shops))
        val restore = androidx.compose.ui.test.junit4.StateRestorationTester(compose)
        restore.setContent {
            Theme(false) {
                Home(vm.state.collectAsState().value, vm, {}) { androidx.compose.ui.Modifier }
            }
        }
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(15)
        compose.onNodeWithText("Kitchen 15").assertIsDisplayed()
        restore.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("Kitchen 15").assertIsDisplayed()
    }

    @Test fun lightCustomerScreens() = customerScreens(false)

    @Test fun darkCustomerScreens() = customerScreens(true)

    private fun customerScreens(dark: Boolean) {
        val now = "2026-12-19T10:00:00Z"
        val user = User("user", "test@example.invalid", "CUSTOMER", "Alex")
        val order =
            Order(
                "order",
                "r",
                "Test kitchen",
                51.1,
                71.4,
                51.1,
                71.4,
                "Street",
                status = "DELIVERED",
                itemsTotalMinor = 12300,
                deliveryFeeMinor = 500,
                totalMinor = 12800,
                paymentMethod = "CASH",
                paymentStatus = "PAID",
                prepMinutes = 15,
                createdAt = now,
                items = emptyList(),
            )
        val data =
            Snapshot(
                session = Session("test", user),
                shops = shops,
                orders = listOf(order, order.copy(id = "cancel", status = "CANCELLED")),
            )
        val ui =
            Ui(
                data = data,
                ready = true,
                pending = listOf(Ratings("order", "Test kitchen", true, now, emptyList())),
                chat =
                    Chat(
                        messages =
                            listOf(
                                Message("1", "CUSTOMER", "Hello", now),
                                Message("2", "BOT", "How can I help?", now),
                            )
                    ),
            )
        val vm = model()
        compose.setContent { Theme(dark) { Surface(color = palette.background) { Tabs(ui, vm) } } }
        fun snapshot(name: String) {
            val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
            val dir = compose.activity.cacheDir
            java.io.File(dir, "customer-$dark-$name.png").outputStream().use {
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        compose.onNodeWithText(label(R.string.later)).assertIsDisplayed()
        snapshot("home")
        compose.onNodeWithText(label(R.string.orders)).performClick()
        compose.onNodeWithText(label(R.string.rate)).assertHasClickAction()
        compose.onNodeWithText(label(R.string.cancelled)).assertIsDisplayed()
        snapshot("orders")
        compose.onNodeWithText(label(R.string.profile)).performClick()
        compose.onNodeWithText(label(R.string.light)).assertExists()
        snapshot("profile")
        compose.onNodeWithText(label(R.string.support)).performClick()
        compose.onNodeWithText(label(R.string.bot)).assertDoesNotExist()
        compose.onNodeWithText(label(R.string.me)).assertDoesNotExist()
        compose.onNodeWithText("Hello").assertIsDisplayed()
        compose.onNodeWithContentDescription(label(R.string.send)).assertIsNotEnabled()
        snapshot("chat")
        compose.onNodeWithText(label(R.string.ask)).performTouchInput { swipeLeft() }
        compose.onNode(hasSetTextAction()).performTextInput("Hi")
        compose.onNodeWithContentDescription(label(R.string.send)).assertIsEnabled()
        snapshot("compose")
    }
}
