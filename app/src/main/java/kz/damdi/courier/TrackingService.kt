package kz.damdi.courier

import android.app.*
import android.content.Intent
import android.location.*
import android.media.AudioAttributes
import android.net.Uri
import android.os.*
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.*
import kz.damdi.courier.core.Fix

internal fun usableFix(ageMs: Long, accuracy: Float, previousAgeMs: Long?, previousAccuracy: Float): Boolean {
    if (ageMs !in 0..30_000L || accuracy !in 0f..250f) return false
    if (previousAgeMs == null) return true
    if (ageMs > previousAgeMs) return false
    return previousAgeMs >= 12_000L || accuracy <= maxOf(30f, previousAccuracy * 1.5f)
}

// Android fixes a channel's sound when the channel is created. To change a sound later, use a new id
// here and delete the old channel in onCreate, otherwise installed apps keep the old sound.
internal const val OFFERS = "offers_v2"
internal const val STATUS = "status_v1"
internal const val QUIET = "quiet"

@AndroidEntryPoint
class TrackingService:Service(),LocationListener {
    @Inject lateinit var dispatch:Dispatch
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main)
    private val manager by lazy {getSystemService(NotificationManager::class.java)}
    private val gps by lazy {getSystemService(LocationManager::class.java)}
    private var latest:Location?=null
    override fun onBind(intent:Intent?)=null
    private var subscribedAt = 0L
    private fun Location.age() = SystemClock.elapsedRealtime() - elapsedRealtimeNanos / 1_000_000
    private fun Location.fix() = Fix(latitude, longitude, bearing.takeIf { hasBearing() })
    override fun onLocationChanged(location: Location) {
        if (!location.hasAccuracy() || !usableFix(location.age(), location.accuracy, latest?.age(), latest?.accuracy ?: 0f)) return
        latest = location
        dispatch.deviceFix(location.fix())
    }
    private fun subscribe() {
        subscribedAt = SystemClock.elapsedRealtime()
        runCatching { gps.removeUpdates(this) }
        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER) +
            if (Build.VERSION.SDK_INT >= 31) listOf(LocationManager.FUSED_PROVIDER) else emptyList()
        var listening = false
        for (provider in providers) {
            runCatching {
                gps.requestLocationUpdates(provider, 4000L, 0f, this)
                if (gps.isProviderEnabled(provider)) listening = true
            }
        }
        if (!listening) dispatch.trackingError()
    }
    override fun onProviderDisabled(provider:String) {
        if (!gps.isLocationEnabled) {
            latest = null
            dispatch.deviceFix(null)
            dispatch.trackingError()
        }
    }
    override fun onProviderEnabled(provider:String) {}
    override fun onStatusChanged(provider:String?,status:Int,extras:Bundle?){}
    private fun notice(channel:String,title:String)=Notification.Builder(this,channel)
        .setSmallIcon(R.drawable.mark).setContentTitle(title)
        .setContentIntent(PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE))
    // By name, not by number: the channel keeps this address, and numbers change between builds.
    private fun soundUri(id:Int)=Uri.parse("android.resource://$packageName/raw/${resources.getResourceEntryName(id)}")
    private fun recentFix() = latest?.takeIf {
        it.age() in 0L..30_000L
    }
    override fun onCreate(){
        super.onCreate()
        manager.createNotificationChannel(NotificationChannel("gps",getString(R.string.online),2))
        manager.deleteNotificationChannel("offers") // the channel with the system sound
        for((id,title,sound) in listOf(
            Triple(OFFERS,R.string.incoming,R.raw.courier_offer),
            Triple(STATUS,R.string.active,R.raw.courier_ready),
            Triple(QUIET,R.string.incoming,null),
        )){
            manager.createNotificationChannel(NotificationChannel(id,getString(title),4).apply{
                enableVibration(true)
                vibrationPattern=longArrayOf(0,250,120,400)
                setSound(sound?.let(::soundUri),sound?.let{
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
                })
            })
        }
        startForeground(10,notice("gps",getString(R.string.tracking)).setOngoing(true).build())
        subscribe()
        scope.launch {
            while (isActive) {
                delay(2000)
                if (recentFix() == null) {
                    latest = null
                    dispatch.deviceFix(null)
                    if (SystemClock.elapsedRealtime() - subscribedAt >= 30_000) subscribe()
                }
            }
        }
        scope.launch{
            var previous = dispatch.state.value.active.associate { it.id to it.status }
            var last:String?=null
            dispatch.state.collect{ui->
                if (!ui.online) {
                    stopSelf()
                    return@collect
                }
                if (!manager.areNotificationsEnabled()) return@collect
                val channel = if (ui.data.sound) OFFERS else QUIET
                // Short sound: right after "accept" the order is assigned, the ringtone must not start again.
                val statusChannel = if (ui.data.sound) STATUS else QUIET
                for (order in ui.active) {
                    val title = deliveryNotice(previous[order.id], order.status) ?: continue
                    manager.notify(order.id, 12, notice(statusChannel, getString(title))
                        .setCategory(Notification.CATEGORY_STATUS)
                        .setVisibility(Notification.VISIBILITY_PRIVATE)
                        .setContentText(order.restaurantName)
                        .setAutoCancel(true).build())
                }
                val current = ui.active.associate { it.id to it.status }
                for (id in previous.keys - current.keys) manager.cancel(id, 12)
                previous = current
                val o=ui.offer
                if(o==null) manager.cancel(11)
                else if(o.offerId!=last){
                    manager.notify(11,notice(channel,getString(R.string.incoming))
                        .setCategory(Notification.CATEGORY_EVENT)
                        .setVisibility(Notification.VISIBILITY_PRIVATE)
                        .setContentText(o.restaurantName)
                        .setTimeoutAfter((ui.deadline-SystemClock.elapsedRealtime()).coerceAtLeast(1)).build())
                }
                last=o?.offerId
            }
        }
        scope.launch{
            while (isActive) {
                dispatch.refreshAssignments()
                delay(10000)
            }
        }
        scope.launch{
            var wait=2000L
            while(isActive){
                wait=if(dispatch.poll(tracking = recentFix() != null))2000 else (wait*2).coerceAtMost(60000)
                delay(wait)
            }
        }
        scope.launch{
            var sent:Location?=null
            var time=0L
            var retry = 2000L
            while (isActive) {
                val loc = recentFix()
                val now = SystemClock.elapsedRealtime()
                if (loc != null && (sent == null || shouldSend(now-time, sent.distanceTo(loc)))) {
                    if (dispatch.send(loc.fix())) {
                        sent = loc
                        time = now
                        retry = 2000L
                    } else {
                        delay(retry)
                        retry = (retry * 2).coerceAtMost(8000L)
                        continue
                    }
                }
                delay(1000)
            }
        }
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "refresh" || (recentFix() == null && SystemClock.elapsedRealtime()-subscribedAt > 5000)) subscribe()
        return START_NOT_STICKY
    }
    override fun onDestroy(){
        scope.cancel()
        gps.removeUpdates(this)
        manager.cancel(11)
        manager.activeNotifications.filter { it.id == 12 }.forEach { manager.cancel(it.tag, it.id) }
        super.onDestroy()
    }
}
