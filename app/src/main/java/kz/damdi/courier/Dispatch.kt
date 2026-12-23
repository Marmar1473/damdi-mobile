package kz.damdi.courier

import android.os.SystemClock.elapsedRealtime
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kz.damdi.courier.core.*
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.MediaType.Companion.toMediaType
import java.time.Instant

enum class Screen { Login, Password, Support }
data class Page(val screen:Screen)
const val LATE_MINUTES=30
const val ARRIVAL_METERS=150f
internal fun nearPickup(status:String,meters:Float)=status=="READY" && meters in 0f..ARRIVAL_METERS
fun remaining(deadline:Long,now:Long)=((deadline-now+999)/1000).coerceAtLeast(0)
fun canReturn(status:String)=status in listOf("ACCEPTED","PREPARING","READY")
fun shouldSend(age:Long,meters:Float)=age>=4000 && (meters>=6 || age>=20000)
fun reroute(age:Long,meters:Float)=age>=30000 && meters>=200
internal fun deliveryNotice(previous: String?, current: String): Int? = when {
    previous == current -> null
    current == "READY" -> R.string.ready_pickup
    previous == null && current in listOf("ACCEPTED", "PREPARING") -> R.string.assigned_delivery
    else -> null
}
fun terminal(code:Int)=code==404 || code==409

data class Ui(val data:Snapshot=Snapshot(),val ready:Boolean=false,val busy:Boolean=false,
    val error:Int?=null,val until:Long=0,val fields:Map<String,String> = emptyMap(),
    val me:Courier?=null,val fix:Fix?=null,val active:List<Order> = emptyList(),
    val available:List<Order> = emptyList(),val offer:Offer?=null,val deadline:Long=0,
    val photos:Map<String,Photo?> = emptyMap(),val detail:String?=null) {
    val user get()=data.session?.user
    val allowed get()=user?.role=="COURIER" && user?.mustChangePassword==false
    val online get()=me?.available==true && me.active
}

@HiltViewModel
class CourierModel @Inject constructor(val dispatch:Dispatch):ViewModel()

@Singleton
class Dispatch internal constructor(private val store:CourierStore, private val scope:CoroutineScope,
    private val clock:()->Long) {
    @Inject constructor(store:CourierStore):this(store,CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate),::elapsedRealtime)
    private var mutation:Job?=null
    val state=MutableStateFlow(Ui())
    private var ui:Ui
        get()=state.value
        set(value){state.value=value}
    private val api=store.api { state.value.data.session?.token }
    private val storage=OkHttpClient.Builder().followRedirects(false).build()
    private var generation=0
    private var errorTime=0L
    private var pauseUntil=0L
    var visible=false
    init {
        scope.launch {
            ui=Ui(data=runCatching{store.load()}.getOrDefault(Snapshot()),ready=true)
            state.map{it.data}.distinctUntilChanged().collect {
                try { store.save(it) } catch(e:Exception){ ui=ui.copy(error=R.string.storage) }
            }
        }
        scope.launch {
            while(isActive){
                if(ui.until in 1..System.currentTimeMillis()) clear()
                if(ui.error in listOf(R.string.conflict,R.string.missing) && clock()-errorTime>=5000) clear()
                if(ui.offer!=null && clock()>=ui.deadline) ui=ui.copy(offer=null)
                delay(250)
            }
        }
    }
    fun settings(data:Snapshot){ui=ui.copy(data=data)}
    fun theme(n:Int)=settings(ui.data.copy(theme=n))
    fun trackingError(){ui=ui.copy(error=R.string.need)}
    fun clear(){ui=ui.copy(error=null,fields=emptyMap(),until=0)}
    fun logout(){
        val session=ui.data.session
        if(ui.online && ui.active.isEmpty() && session!=null){
            scope.launch{
                runCatching{store.api{session.token}.online(mapOf("available" to false))}
            }
        }
        forget()
    }
    private fun forget(){
        generation++
        mutation?.cancel()
        ui=Ui(ready=true,data=ui.data.copy(session=null,history=null))
    }
    private suspend fun <T> request(block:suspend ()->T):T? {
        val epoch=generation
        if(clock()<pauseUntil) return null
        try {
            if(store.offline()) throw java.io.IOException()
            val result=block()
            if(epoch!=generation) return null
            if(ui.error in listOf(R.string.offline,R.string.back_online)) clear()
            return result
        } catch(e:CancellationException){throw e}
        catch(e:Exception){
            if(epoch!=generation) return null
            val http=e as? retrofit2.HttpException
            val problem=runCatching{json.decodeFromString<Problem>(http!!.response()!!.errorBody()!!.string())}.getOrNull()
            val code=http?.code()
            if(code==401 && ui.user!=null){forget();ui=ui.copy(error=R.string.expired);return null}
            val wait=(http?.response()?.headers()?.get("Retry-After")?.toLongOrNull()?:30).coerceIn(1,3600)*1000
            if(code==429) pauseUntil=clock()+wait
            val until=runCatching{Instant.parse(problem?.lockedUntil).toEpochMilli()}.getOrNull()
                ?: if(code==429) System.currentTimeMillis()+wait else 0L
            errorTime=clock()
            ui=ui.copy(error=when {
                until>0->R.string.wait_hint
                code==401->R.string.wrong
                code==403->R.string.blocked
                code==404->R.string.missing
                code==409->R.string.conflict
                code==400->R.string.invalid
                ui.busy && store.offline()->R.string.back_online
                store.offline()->R.string.offline
                else->R.string.server
            },until=until,fields=problem?.errors.orEmpty().associate{it.field to it.message})
            return null
        }
    }
    private fun action(block:suspend ()->Unit){
        if(ui.busy || clock()<pauseUntil)return
        generation++
        clear()
        ui=ui.copy(busy=true)
        mutation=scope.launch {
            try { request(block) } finally {ui=ui.copy(busy=false);scope.launch{refresh()}}
        }
    }
    fun authenticate(body:Map<String,String>)=action {
        val session=api.login(body)
        settings(ui.data.copy(session=session))
    }
    fun account(body:Map<String,String>,done:()->Unit)=action {
        val session=api.password(body)
        settings(ui.data.copy(session=session));done()
    }
    fun vehicle(type: String) = action {
        val me = api.vehicle(mapOf("vehicle" to type))
        ui = ui.copy(me = me)
    }
    suspend fun conversation(): Conversation? = if (ui.allowed) request { api.chat() } else null
    suspend fun message(text: String): Conversation? =
        if (ui.allowed && text.isNotBlank()) request { api.message(mapOf("text" to text.trim())) } else null

    fun availability(value:Boolean)=action {
        if(!value && ui.active.isNotEmpty())return@action
        val me=api.online(mapOf("available" to value))
        ui=ui.copy(me=me,offer=null,fix=null,available=emptyList())
    }
    fun open(id:String?){ui=ui.copy(detail=id)}
    fun answer(o:Offer,accept:Boolean)=action {
        if(ui.offer?.offerId!=o.offerId || clock()>=ui.deadline)return@action
        try {api.answer(o.offerId,if(accept)"accept" else "decline")}
        catch(e:retrofit2.HttpException){
            if(terminal(e.code()))ui=ui.copy(offer=null)
            throw e
        }
        ui=ui.copy(offer=null,detail=if(accept)o.orderId else ui.detail)
    }
    fun claim(id:String)=action {api.claim(id);open(id)}
    fun pickup(o:Order)=action {
        if(o.status=="READY" && ui.active.any { it.id==o.id && it.status=="READY" }){
            api.pickup(o.id,mapOf("to" to "PICKED_UP"))
            ui=ui.copy(active=ui.active.map { if(it.id==o.id) it.copy(status="PICKED_UP") else it })
        }
    }
    fun release(o:Order,reason:String)=action {
        if(canReturn(o.status)){
            api.release(o.id,mapOf("reason" to reason.trim().take(300)))
            ui=ui.copy(active=ui.active-o,detail=null)
        }
    }
    fun upload(id:String,file:java.io.File)=action {
        if(ui.photos[id]?.status in listOf("PENDING","VERIFIED")) return@action
        val type="image/jpeg"
        val target=api.upload(id,mapOf("contentType" to type))
        val url=requireNotNull(BuildConfig.API.toHttpUrl().resolve(target.url))
        require(target.method=="PUT")
        withContext(Dispatchers.IO){
            val req=Request.Builder().url(url).put(file.asRequestBody(type.toMediaType()))
            target.headers.forEach{(k,v)->req.header(k,v)}
            storage.newCall(req.build()).execute().use{check(it.isSuccessful)}
            file.delete()
        }
        ui=ui.copy(photos=ui.photos+(id to Photo("PENDING")))
    }
    fun retry(){
        if(ui.until<=System.currentTimeMillis())clear()
        scope.launch{refresh()}
    }
    suspend fun refresh():Boolean {
        if(!ui.allowed || ui.busy)return true
        val oldError=ui.error
        val me=request{api.profile()}?:return false
        ui=ui.copy(me=me,offer=ui.offer?.takeIf{me.available})
        val orders=request{api.orders(true)}?.filterNot{it.done}?:return false
        ui=ui.copy(active=orders,detail=ui.detail?.takeIf{id->orders.any{it.id==id}},photos=ui.photos.filterKeys{id->orders.any{it.id==id}})
        for(o in orders.filter{it.status=="PICKED_UP"}){
            val list=request{api.photos(o.id)}?:return false
            val latest=list.firstOrNull()
            ui=ui.copy(photos=ui.photos+(o.id to latest))
            if(latest?.status=="VERIFIED"){
                ui=ui.copy(active=ui.active.filterNot{it.id==o.id},detail=ui.detail?.takeUnless{it==o.id})
            }
        }
        val history=request{api.orders(false)}?:return false
        settings(ui.data.copy(history=history.filter{it.done}.map{it.copy(address=null,contactPhone=null,comment=null)}))
        if(ui.online){
            val available=request{api.available()}?:return false
            ui=ui.copy(available=available)
        }else ui=ui.copy(offer=null,available=emptyList())
        if(oldError==R.string.server && ui.error==oldError && clock()-errorTime>5000)clear()
        return true
    }
    private var lastProfile=0L
    suspend fun poll(tracking: Boolean = false):Boolean {
        if(!ui.online || ui.busy && ui.offer!=null)return true
        if(!visible && clock()-lastProfile>=60000){
            lastProfile=clock()
            val me=request{api.profile()}?:return false
            ui=ui.copy(me=me)
            if(!ui.online){ui=ui.copy(offer=null);return true}
        }
        val start=clock()
        val offers=request{api.offers(!visible && !tracking)}?:return false
        if(!ui.online)return true
        val offer=offers.firstOrNull()
        val end=start+(offer?.secondsLeft?:0)*1000
        val deadline=if(offer!=null && offer.offerId==ui.offer?.offerId)minOf(end,ui.deadline) else end
        ui=ui.copy(offer=offer?.takeIf{deadline>clock()},deadline=deadline)
        return true
    }
    // While the Activity is stopped, watch assignments as well as short-lived offers.
    suspend fun refreshAssignments() {
        if (visible || !ui.online || ui.busy) return
        val orders = request { api.orders(true) } ?: return
        if (!visible && ui.online) ui = ui.copy(active = orders.filterNot { it.done })
    }

    fun deviceFix(f: Fix?) {
        if (ui.online) ui = ui.copy(fix = f, error = if (f != null && ui.error == R.string.need) null else ui.error)
    }

    suspend fun send(f:Fix):Boolean {
        if (!ui.online) return false
        return request{api.locate(f)}!=null
    }
    suspend fun earnings(days: Int): CourierStats? {
        if (!ui.allowed || days !in listOf(7, 30, 90)) return null
        val user = ui.user?.id
        return request { api.stats(days) }?.takeIf { ui.user?.id == user }
    }

    // Catalogue failures must never interrupt claiming, pickup or proof upload.
    suspend fun menu(id: String, language: String): DeliveryMenu? =
        optional { api.menu(id, language) } ?: optional {
            DeliveryMenu(api.restaurant(id, language), emptyList())
        }

    suspend fun restaurants(language: String) =
        optional { api.restaurants(language) }.orEmpty().associateBy { it.id }

    private suspend fun <T> optional(load: suspend () -> T): T? =
        try { load() }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { null }

    suspend fun route(f:Fix,p:Point)=request{api.route(f.lat,f.lng,p.lat,p.lng)}
}
