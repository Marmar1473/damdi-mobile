@file:Suppress("DEPRECATION")

package kz.damdi.courier

import android.animation.ValueAnimator
import android.graphics.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import kz.damdi.courier.core.Point
import kz.damdi.courier.core.*
import androidx.compose.material3.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource as str
import androidx.compose.runtime.saveable.rememberSaveable
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory.*
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point as Geo
import org.maplibre.android.annotations.*
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.*
import org.maplibre.android.maps.*

private fun Point.coord() = LatLng(lat, lng)

private fun icon(view: MapView, color: Int, foreground: Int, label: String): Icon {
    val density = view.resources.displayMetrics.density
    val size = (36 * density).toInt()
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val mid = size / 2f
    p.color = foreground
    c.drawCircle(mid, mid, mid, p)
    p.color = color
    c.drawCircle(mid, mid, mid - 2 * density, p)
    p.color = foreground
    p.textSize = 16 * density
    p.textAlign = Paint.Align.CENTER
    p.isFakeBoldText = true
    c.drawText(label, mid, mid - (p.ascent() + p.descent()) / 2, p)
    return IconFactory.getInstance(view.context).fromBitmap(bmp)
}

@Composable
fun RouteLabel(r:Road){
    Hint(str(R.string.km,r.distanceMeters/1000)+" · "+str(R.string.minutes,kotlin.math.ceil(r.durationSeconds/60).toInt())+
        if(r.approximate)" · "+str(R.string.approx) else "")
}

@Composable
fun Home(ui:Ui,vm:Dispatch,dark:Boolean,granted:Boolean,toggle:()->Unit){
    val order=ui.active.firstOrNull()
    val f=ui.fix?:ui.me?.location
    val picked=order?.status=="PICKED_UP"
    val target=if(picked)order?.drop else order?.pickup
    var road by remember(target,picked){mutableStateOf<Road?>(null)}
    var origin by remember(target,picked){mutableStateOf<LatLng?>(null)}
    var requested by remember(target,picked){mutableLongStateOf(-30000)}
    var follow by rememberSaveable{mutableStateOf(true)}
    var center by rememberSaveable{mutableStateOf(doubleArrayOf(51.16,71.43,12.0))}
    LaunchedEffect(f,target,picked){
        if(f!=null && target!=null){
            val p=LatLng(f.lat,f.lng)
            val now=android.os.SystemClock.elapsedRealtime()
            if(reroute(now-requested,origin?.distanceTo(p)?.toFloat()?:Float.MAX_VALUE)){
                requested=now
                vm.route(f,target)?.let{road=it;origin=p}
            }
        }
    }
    Box(Modifier.fillMaxSize()){
        val style=if(dark || ui.data.night)BuildConfig.DARK else BuildConfig.LIGHT
        key(style){
            VectorMap(style,order,f,road,follow,center,{center=it},{follow=false})
        }
        Column(Modifier.padding(16.dp)){
            Surface(shape=Tile){
                Column(Modifier.padding(8.dp)){
                    if(!granted)Hint(str(R.string.need))
                    if(!ui.online)Hint(str(R.string.offline_state))
                    if(ui.online && granted && ui.fix==null)Hint(str(R.string.locating))
                    if(ui.online && granted)RowLine{
                        Text("●",color=androidx.compose.ui.graphics.Color(0xff34c778))
                        Strong(str(R.string.online))
                    }
                    Action(if(!granted)R.string.location else if(ui.online)R.string.stop_work else R.string.start_work,
                        !ui.busy && (!granted || !ui.online || ui.active.isEmpty()),ui.online,toggle)
                }
            }
        }
        Column(Modifier.align(Alignment.BottomCenter).padding(12.dp)){
            if(!follow)Pill(str(R.string.location)){follow=true}
            if(order!=null)Panel(click={vm.open(order.id)}){
                Summary(order)
                road?.let{RouteLabel(it)}
                Action(R.string.view_job){vm.open(order.id)}
            }
            Surface(shape=Tile){Text(BuildConfig.CREDIT,style=MaterialTheme.typography.labelSmall,modifier=Modifier.padding(5.dp))}
        }
    }
}

@Composable
private fun VectorMap(style:String,o:Order?,f:Fix?,road:Road?,follow:Boolean,center:DoubleArray,
    save:(DoubleArray)->Unit,pan:()->Unit){
    val context=LocalContext.current
    val view=remember{MapView(context,MapLibreMapOptions.createFromAttributes(context).textureMode(true)).apply{onCreate(null)}}
    val owner=LocalLifecycleOwner.current
    var map by remember{mutableStateOf<MapLibreMap?>(null)}
    DisposableEffect(view,owner){
        val observer=LifecycleEventObserver{_,event->when(event){
            Lifecycle.Event.ON_START->view.onStart()
            Lifecycle.Event.ON_RESUME->view.onResume()
            Lifecycle.Event.ON_PAUSE->view.onPause()
            Lifecycle.Event.ON_STOP->view.onStop()
            else->Unit
        }}
        owner.lifecycle.addObserver(observer)
        view.getMapAsync{m->
            m.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(center[0],center[1]),center[2]))
            m.addOnCameraMoveStartedListener{if(it==1)pan()}
            m.addOnCameraIdleListener{
                val c=m.cameraPosition
                c.target?.let{save(doubleArrayOf(it.latitude,it.longitude,c.zoom))}
            }
            m.setStyle(Style.Builder().fromUri(style)){map=m}
        }
        onDispose{owner.lifecycle.removeObserver(observer);view.onPause();view.onStop();view.onDestroy()}
    }
    AndroidView({view},Modifier.fillMaxSize())
    val m=map?:return
    val accent=palette.primary.toArgb()
    val paper=palette.surface.toArgb()
    val ink=palette.onSurface.toArgb()
    DisposableEffect(m,o?.id){
        val markers=listOfNotNull(o?.pickup,o?.drop).mapIndexed{i,p->
            m.addMarker(MarkerOptions().position(p.coord()).icon(icon(view,ink,paper,if(i==0)"A" else "B")))
        }
        onDispose{markers.forEach{m.removeMarker(it)}}
    }
    val styleObject=m.style?:return
    val position=remember(m){arrayOfNulls<LatLng>(1)}
    val bearing=remember(m){floatArrayOf(0f)}
    val source=remember(m){GeoJsonSource("rider")}
    val symbol=remember(m){SymbolLayer("heading","rider").withProperties(
        iconImage("arrow"),iconAllowOverlap(true),iconIgnorePlacement(true),iconRotationAlignment("map")
    )}
    DisposableEffect(m){
        styleObject.addImage("arrow",icon(view,accent,paper,"▲").bitmap)
        styleObject.addSource(source)
        styleObject.addLayer(symbol)
        onDispose{
            styleObject.removeLayer("heading")
            styleObject.removeSource("rider")
        }
    }
    DisposableEffect(m,f,follow){
        val anim=ValueAnimator.ofFloat(0f,1f)
        if(f!=null){
            val dest=LatLng(f.lat,f.lng)
            val start=position[0]?:dest
            val angle=bearing[0]
            val delta=((f.heading?:angle)-angle+540f)%360f-180f
            anim.duration=if(position[0]==null)0L else Motion.travel.toLong()
            anim.addUpdateListener{
                val t=it.animatedValue as Float
                val p=LatLng(start.latitude+(f.lat-start.latitude)*t,start.longitude+(f.lng-start.longitude)*t)
                position[0]=p
                bearing[0]=(angle+t*delta+360f)%360f
                source.setGeoJson(Geo.fromLngLat(p.longitude,p.latitude))
                symbol.setProperties(iconRotate(bearing[0]))
            }
            anim.start()
            if(follow)m.easeCamera(CameraUpdateFactory.newLatLngZoom(dest,center[2].coerceAtLeast(15.0)),Motion.glide)
        }
        onDispose{anim.cancel()}
    }
    DisposableEffect(m,road){
        val s=styleObject
        val points=road?.coordinates.orEmpty().map{Geo.fromLngLat(it[0],it[1])}
        val animator=ValueAnimator.ofInt(2,points.size)
        if(points.size>=2){
            val source=GeoJsonSource("leg",LineString.fromLngLats(points.take(2)))
            s.addSource(source)
            for(id in listOf("edge","path")){
                val layer=LineLayer(id,"leg").withProperties(lineWidth(if(id=="edge")9f else 5f),
                    lineColor(if(id=="edge")paper else if(o?.status=="PICKED_UP")ink else accent))
                if(road?.approximate==true)layer.setProperties(lineDasharray(arrayOf(2f,2f)))
                s.addLayerBelow(layer,"heading")
            }
            animator.duration=Motion.glide.toLong()
            animator.addUpdateListener{source.setGeoJson(LineString.fromLngLats(points.take(it.animatedValue as Int)))}
            animator.start()
        }
        onDispose{
            animator.cancel()
            if(points.size>=2){s.removeLayer("path");s.removeLayer("edge");s.removeSource("leg")}
        }
    }
}
