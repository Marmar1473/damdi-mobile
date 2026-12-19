package kz.damdi.customer

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.*
import androidx.test.platform.app.InstrumentationRegistry
import java.lang.reflect.Proxy
import kz.damdi.customer.core.*
import org.junit.*
import org.junit.Assert.*

class CustomerUiTest {
    @get:Rule val compose = createComposeRule()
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
}
