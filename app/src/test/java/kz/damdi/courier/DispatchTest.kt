package kz.damdi.courier

import java.lang.reflect.Proxy
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import kz.damdi.courier.core.*
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import retrofit2.*

@OptIn(ExperimentalCoroutinesApi::class)
class DispatchTest {
    private val offer=Offer("a","o","Kitchen","A","B",1.0,1000,5,"ignored",1.0,2.0,3.0,4.0)
    private var failure=0
    private var background=false
    private var replies=0
    private var online=true
    private val fake=Proxy.newProxyInstance(Api::class.java.classLoader,arrayOf(Api::class.java)){_,method,args->
        when(method.name){
            "stats" -> {
                val days = args[0] as Int
                val rows = (0 until days).map {
                    StatsDay(java.time.LocalDate.of(2026,12,21).minusDays(it.toLong()).toString(),1,50000)
                }.reversed()
                CourierStats(rows.first().day, rows.last().day, days.toLong(), days * 50000L, 50000, rows)
            }
            "profile"->Courier(online,"BIKE",true)
            "available","orders"->emptyList<Order>()
            "offers"->{background=args[0] as Boolean;listOf(offer)}
            "answer"->{
                replies++
                if(failure<0)throw java.io.IOException()
                if(failure>0)throw HttpException(Response.error<Unit>(failure,"{}".toResponseBody()))
                Unit
            }
            else->error(method.name)
        }
    } as Api
    private suspend fun TestScope.open():Dispatch{
        val store=object:CourierStore{
            override fun api(token:()->String?)=fake
            override fun offline()=false
            override suspend fun save(data:Snapshot){}
            override suspend fun load()=Snapshot(Session("token",User("id","email","COURIER","A")))
        }
        val vm=CourierModel(Dispatch(store,backgroundScope){currentTime}).dispatch
        runCurrent()
        assertTrue(vm.refresh())
        assertTrue(vm.poll())
        return vm
    }
    @Test fun statsDoNotChangeOffersOrAvailability() = runTest {
        val vm = open()
        val before = vm.state.value
        for (days in listOf(7,30,90)) {
            val result = requireNotNull(vm.earnings(days))
            assertEquals(days, result.daily.size)
            assertEquals(days * 50000L, result.earningsMinor)
        }
        assertNull(vm.earnings(0))
        assertEquals(before, vm.state.value)
        vm.logout()
        assertNull(vm.earnings(7))
    }

    @Test fun translatedLabelsKeepOrderSnapshotAndMissingItems() {
        val order = Order("o", "r", "Old", "A", 1.0, 2.0, 3.0, 4.0, "B",
            status="READY", itemsTotalMinor=300, deliveryFeeMinor=50, totalMinor=350,
            paymentMethod="CASH", paymentStatus="PAY_ON_DELIVERY", prepMinutes=5, createdAt="now",
            items=listOf(Item("one","Rice",100,2), Item("two","Water",100,1)))
        val menu = DeliveryMenu(RestaurantContact(name="Асхана",id="r"),
            listOf(MenuSection(listOf(MenuName("one","Күріш")))))
        val shown = order.localized(menu)
        assertEquals("Асхана", shown.restaurantName)
        assertEquals(listOf("Күріш","Water"), shown.items.map { it.name })
        assertEquals(order.totalMinor, shown.totalMinor)
        assertEquals("Rice", order.items.first().name)
        assertEquals(order, order.localized(null))
        assertEquals(order, order.localized(menu.copy(restaurant=RestaurantContact(id="other"))))
        val past = order.copy(status="DELIVERED")
        assertEquals(past, past.localized(menu))
    }

    @Test fun freshTrackingKeepsShiftActive() = runTest {
        val vm = open()
        assertTrue(background)
        vm.poll(tracking = true)
        assertFalse(background)
        vm.poll(tracking = false)
        assertTrue(background)
    }

    @Test fun notifyOnlyOnNewAssignmentOrPickupReadiness() {
        assertEquals(R.string.assigned_delivery, deliveryNotice(null,"PREPARING"))
        assertEquals(R.string.ready_pickup, deliveryNotice("PREPARING","READY"))
        assertNull(deliveryNotice("READY","READY"))
        assertNull(deliveryNotice("READY","PICKED_UP"))
    }

    @Test fun timerAndBackground()=runTest{
        val vm=open()
        assertTrue(background)
        assertEquals(5L,remaining(vm.state.value.deadline,0))
        advanceTimeBy(2100)
        vm.visible=true
        vm.poll()
        assertFalse(background)
        assertEquals(5000L,vm.state.value.deadline)
        advanceTimeBy(3100)
        assertNull(vm.state.value.offer)
        vm.answer(offer,true)
        runCurrent()
        assertEquals(0,replies)
    }
    @Test fun conflictDismisses()=runTest{
        val vm=open()
        failure=409
        vm.answer(offer,true)
        runCurrent()
        assertNull(vm.state.value.offer)
        assertEquals(R.string.conflict,vm.state.value.error)
    }
    @Test fun retryIsExplicit()=runTest{
        val vm=open()
        failure=-1
        vm.answer(offer,true)
        runCurrent()
        assertEquals(offer,vm.state.value.offer)
        assertEquals(1,replies)
        failure=0
        vm.answer(offer,true)
        runCurrent()
        assertNull(vm.state.value.offer)
        assertEquals(2,replies)
    }
    @Test fun logoutClearsOffer()=runTest{
        val vm=open()
        vm.logout()
        assertNull(vm.state.value.offer)
        assertFalse(vm.state.value.online)
    }
    @Test fun declineClearsOffer()=runTest{
        val vm=open()
        vm.answer(offer,false)
        runCurrent()
        assertNull(vm.state.value.offer)
        assertEquals(1,replies)
    }
    @Test fun sessionExpired()=runTest{
        val vm=open()
        failure=401
        vm.answer(offer,true)
        runCurrent()
        assertNull(vm.state.value.user)
        assertFalse(vm.state.value.online)
    }
    @Test fun roleGate(){
        for(role in listOf("ADMIN","CUSTOMER","OWNER","RESTAURANT_STAFF")){
            assertFalse(Ui(data=Snapshot(Session("token",User("id","mail",role,"Name")))).allowed)
        }
    }
    @Test fun restoresOnlySameAssignment(){
        assertEquals(Stop.EXPANDED,sheetStart("1","1",Stop.EXPANDED))
        assertEquals(Stop.COLLAPSED,sheetStart("1","2",Stop.EXPANDED))
        assertEquals(Stop.COLLAPSED,sheetStart("1",null,Stop.EXPANDED))
    }
    @Test fun slideMustReachThreshold(){
        assertFalse(confirmed(.89f,true))
        assertFalse(confirmed(1f,false))
        assertTrue(confirmed(.91f,true))
    }
    @Test fun proximityNeverBypassesKitchenOrProof(){
        assertTrue(nearPickup("READY",150f))
        assertFalse(nearPickup("READY",151f))
        assertFalse(nearPickup("PREPARING",1f))
        assertFalse(nearPickup("PICKED_UP",1f))
    }
    @Test fun locationQualityAndHeartbeat(){
        assertFalse(usableFix(30001,10f,null,0f))
        assertFalse(usableFix(100,300f,null,0f))
        assertFalse(usableFix(100,100f,1000,5f))
        assertFalse(usableFix(2000,5f,500,20f))
        assertTrue(usableFix(100,100f,13000,5f))
        assertTrue(shouldSend(20000,0f))
    }
    @Test fun policy(){
        assertFalse(shouldSend(3999,15f))
        assertFalse(shouldSend(5000,0f))
        assertTrue(shouldSend(60000,0f))
        assertTrue(shouldSend(4000,8f))
        assertFalse(reroute(29000,300f))
        assertFalse(reroute(35000,10f))
        assertTrue(reroute(35000,300f))
        assertTrue(canReturn("READY"))
        assertFalse(canReturn("PICKED_UP"))
        assertTrue(terminal(404))
        assertFalse(terminal(429))
    }
}
