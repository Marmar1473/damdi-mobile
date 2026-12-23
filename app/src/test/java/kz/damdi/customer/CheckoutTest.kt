package kz.damdi.customer

import java.io.IOException
import java.lang.reflect.Proxy
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import kotlinx.serialization.encodeToString
import kz.damdi.customer.core.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.*
import org.junit.Assert.*
import retrofit2.*
import retrofit2.converter.kotlinx.serialization.asConverterFactory

@OptIn(ExperimentalCoroutinesApi::class)
class CheckoutTest {
    @org.junit.Test fun rejectOldOrImpreciseLocations() {
        check(acceptableFix(1000, 15f))
        check(!acceptableFix(16000, 5f))
        check(!acceptableFix(500, 500f))
    }
    @Test
    fun retrofitAcceptsAllRequestTypes() {
        Retrofit.Builder()
            .baseUrl(kz.damdi.customer.BuildConfig.API)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .validateEagerly(true)
            .build()
            .create(Api::class.java)
    }

    val shop =
        Restaurant(
            "r",
            "R",
            "C",
            address = "A",
            lat = 51.0,
            lng = 71.0,
            avgPrepMinutes = 5,
            active = true,
            acceptingOrders = true,
            openNow = true,
            imageUrl = "temporary",
        )
    val dish = Dish("d", "D", priceMinor = 12345, available = true, imageUrl = "temporary")
    val basket = Basket().change(shop, dish, 1)
    val menu = Menu(shop, listOf(Category("c", "C", listOf(dish))))
    val p =
        Purchase(
            "r",
            listOf(Line("d", 1)),
            51.0,
            71.0,
            Address("S", "1"),
            "12345",
            "",
            "CASH",
            12445,
        )
    var stored = Snapshot(shops = listOf(shop), menus = mapOf("r" to menu), basket = basket)
    val keys = mutableListOf<String>()
    val user = User("user", "a@example.org", "CUSTOMER", "A")
    var unauthorizedOrders = false
    var unauthorizedProfile = false
    var conflict = false
    val languages = mutableListOf<String>()
    val api =
        Proxy.newProxyInstance(Api::class.java.classLoader, arrayOf(Api::class.java)) {
            _,
            method,
            args ->
            when (method.name) {
                "me" -> if (unauthorizedProfile)
                    throw HttpException(Response.error<Any>(401, "{}".toResponseBody()))
                else user
                "orders" -> if (unauthorizedOrders)
                    throw HttpException(Response.error<Any>(401, "{}".toResponseBody()))
                else emptyList<Order>()
                "restaurants" -> {
                    languages.add(args[0] as String)
                    listOf(shop)
                }
                "menu" -> {
                    languages.add(args[1] as String)
                    menu
                }
                "quote" ->
                    Quote(12345, if (conflict) 200 else 100, if (conflict) 12545 else 12445, 1.0)
                "buy" -> {
                    keys.add(args[0] as String)
                    assertEquals(stored.attempt?.key, args[0])
                    if (conflict)
                        throw HttpException(Response.error<Any>(409, "{}".toResponseBody()))
                    throw IOException()
                }
                else -> error(method.name)
            }
        } as Api

    private fun vm() =
        CustomerModel(
            object : CustomerStore {
                override fun api(token: () -> String?) = this@CheckoutTest.api

                override suspend fun load() = stored

                override suspend fun save(data: Snapshot) {
                    stored = data.sanitized()
                }

                override fun offline() = false
            }
        )

    @Before
    fun start() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun stop() {
        Dispatchers.resetMain()
    }

    @Test
    fun localeChangeRefreshesCatalogueAndKeepsBasket() = runTest {
        val model = vm()
        model.selectLanguage("kk")
        assertNull(model.state.value.data.shops)
        assertTrue(model.state.value.data.menus.isEmpty())
        assertEquals(basket.total, model.state.value.basket.total)
        model.refresh(Page(Screen.Home))
        model.refresh(Page(Screen.Cart))
        model.selectLanguage("en")
        model.refresh(Page(Screen.Menu, shop.id))
        assertEquals(listOf("kk", "kk", "en"), languages)
        assertEquals("en", model.state.value.data.catalogueLanguage)
    }

    @Test
    fun aliasesShareLocalizedCuisineAndCustomNamesSurvive() {
        assertEquals("Жапон асханасы", cuisineLabel("Japanese", "kk"))
        assertEquals("Japanese", cuisineLabel("Японская кухня", "en"))
        assertEquals("Японская кухня", cuisineLabel("Japanese", "ru"))
        assertEquals("Fusion", cuisineLabel("Fusion", "kk"))
    }

    @Test
    fun retrySurvivesRecreation() {
        vm().place(p)
        vm().place(p)
        assertEquals(2, keys.size)
        assertEquals(keys.first(), keys.last())
        assertEquals(p, stored.attempt?.purchase)
    }

    @Test
    fun changedTotalRequiresAnotherConfirmation() {
        val model = vm()
        model.quote(shop.point)
        assertEquals(12445L, model.state.value.quote?.totalMinor)
        conflict = true
        model.place(p)
        assertEquals(12545L, model.state.value.quote?.totalMinor)
        assertNull(stored.attempt)
        assertEquals(1, keys.size)
        conflict = false
        model.place(p.copy(expectedTotalMinor = 12545))
        assertNotEquals(keys.first(), keys.last())
    }

    @Test
    fun cacheStripsLinksButPreservesItems() {
        val encoded = json.encodeToString(stored.sanitized())
        assertFalse(encoded.contains("temporary"))
        assertEquals(basket.total, json.decodeFromString<Snapshot>(encoded).basket.total)
    }

    @Test
    fun limitsAndFreshMenu() {
        assertEquals(50, basket.change(shop, dish, 99).rows.single().count)
        assertFalse(
            basket.reconcile(menu.copy(categories = emptyList())).rows.single().dish.available
        )
        assertEquals(basket, basket.change(shop.copy(openNow = false), dish, 1))
        assertTrue(basket.change(shop, dish, -1).rows.isEmpty())
    }

    @Test
    fun onlyConfirmedSessionExpirySignsOut() = runTest {
        stored = stored.copy(session = Session("test", user), owner = user.id)
        val model = vm()
        unauthorizedOrders = true
        model.refresh(Page(Screen.Orders))
        assertEquals("test", model.state.value.data.session?.token)
        unauthorizedProfile = true
        model.refresh(Page(Screen.Orders))
        assertNull(model.state.value.data.session)
        assertTrue(model.state.value.login)
    }

    @Test
    fun checkoutPhonePersistsUntilExplicitLogout() {
        vm().place(p)
        val restored = vm()
        assertEquals("12345", restored.state.value.data.checkoutPhone)
        restored.logout()
        assertNull(stored.checkoutPhone)
    }

    @Test
    fun stableScrollKeySurvivesRefresh() {
        val updated = shop.copy(imageUrl = "rotated")
        assertEquals(restaurantKey(shop), restaurantKey(updated))
        assertEquals(listOf("r"), stored.sanitized().shops!!.map(::restaurantKey))
    }
}
