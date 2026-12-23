package kz.damdi.courier

import android.app.*
import android.content.Intent
import android.location.*
import android.os.*
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.*
import kz.damdi.courier.core.Fix

@AndroidEntryPoint
class TrackingService:Service(),LocationListener {
    @Inject lateinit var dispatch:Dispatch
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main)
    private val manager by lazy {getSystemService(NotificationManager::class.java)}
    private val gps by lazy {getSystemService(LocationManager::class.java)}
    private var latest:Location?=null
    override fun onBind(intent:Intent?)=null
    override fun onLocationChanged(location:Location){latest=location}
    override fun onProviderDisabled(provider:String){latest=null;dispatch.trackingError()}
    override fun onProviderEnabled(provider:String){}
    override fun onStatusChanged(provider:String?,status:Int,extras:Bundle?){}
    private fun notice(channel:String,title:String)=Notification.Builder(this,channel)
        .setSmallIcon(R.drawable.mark).setContentTitle(title)
        .setContentIntent(PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE))
    private fun recentFix() = latest?.takeIf {
        (SystemClock.elapsedRealtime() - it.elapsedRealtimeNanos / 1000000) in 0L..60000L
    }
    override fun onCreate(){
        super.onCreate()
        manager.createNotificationChannel(NotificationChannel("gps",getString(R.string.online),2))
        for(id in listOf("offers","quiet")){
            manager.createNotificationChannel(NotificationChannel(id,getString(R.string.incoming),4).apply{
                enableVibration(true)
                vibrationPattern=longArrayOf(0,250,120,400)
                if(id=="quiet")setSound(null,null)
            })
        }
        startForeground(10,notice("gps",getString(R.string.tracking)).setOngoing(true).build())
        runCatching{
            gps.requestLocationUpdates(LocationManager.GPS_PROVIDER,4000L,0f,this)
        }.onFailure{dispatch.trackingError();stopSelf()}
        scope.launch{
            var previous = dispatch.state.value.active.associate { it.id to it.status }
            var last:String?=null
            dispatch.state.collect{ui->
                if (!ui.online) {
                    stopSelf()
                    return@collect
                }
                if (!manager.areNotificationsEnabled()) return@collect
                val channel = if (ui.data.sound) "offers" else "quiet"
                for (order in ui.active) {
                    val title = deliveryNotice(previous[order.id], order.status) ?: continue
                    manager.notify(order.id, 12, notice(channel, getString(title))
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
            var wait=4000L
            while(isActive){
                val loc=latest
                val now=SystemClock.elapsedRealtime()
                if(loc!=null && now-loc.elapsedRealtimeNanos/1000000<60000 && shouldSend(now-time,sent?.distanceTo(loc)?:Float.MAX_VALUE)){
                    if(dispatch.send(Fix(loc.latitude,loc.longitude,loc.bearing.takeIf{loc.hasBearing()}))){
                        sent=loc;time=now;wait=4000
                    }else wait=(wait*2).coerceAtMost(60000)
                }
                delay(wait)
            }
        }
    }
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int)=START_NOT_STICKY
    override fun onDestroy(){
        scope.cancel()
        gps.removeUpdates(this)
        manager.cancel(11)
        manager.activeNotifications.filter { it.id == 12 }.forEach { manager.cancel(it.tag, it.id) }
        super.onDestroy()
    }
}
