@file:Suppress("DEPRECATION")

package kz.damdi.courier

import android.animation.ValueAnimator
import android.graphics.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.ui.graphics.Color as UiColor
import androidx.compose.ui.platform.LocalDensity
import org.maplibre.android.camera.CameraPosition
import kotlin.math.roundToInt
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
fun Home(ui:Ui,vm:Dispatch,dark:Boolean,granted:Boolean,selected:String?,navigation:@Composable ()->Unit,muted:Boolean,toggle:()->Unit){
    val order=ui.active.find{it.id==selected}?:ui.active.firstOrNull()
    var local by remember(ui.online, granted) { mutableStateOf<Fix?>(null) }
    var locating by remember(ui.online, granted) { mutableStateOf(false) }
    var missed by remember(ui.online, granted) { mutableStateOf(false) }
    val f=if (ui.online) ui.fix else local
    val context = androidx.compose.ui.platform.LocalContext.current
    val picked=order?.status=="PICKED_UP"
    val target=if(picked)order?.drop else order?.pickup
    var road by remember(target,picked,f==null){mutableStateOf<Road?>(null)}
    var follow by rememberSaveable{mutableStateOf(true)}
    val center=rememberSaveable{doubleArrayOf(51.16,71.43,12.0)}
    LaunchedEffect(locating, ui.online, granted) {
        if (!locating || ui.online || !granted) return@LaunchedEffect
        val point = locate(context.getSystemService(android.location.LocationManager::class.java))
        local = point?.let { Fix(it.lat, it.lng) }
        missed = point == null
        locating = false
    }
    LaunchedEffect(local) {
        if (local != null) {
            kotlinx.coroutines.delay(30_000)
            local = null
        }
    }
    // Moving the marker must not cancel an in-flight directions request.
    val latestFix by rememberUpdatedState(f)
    LaunchedEffect(target,picked,f==null,ui.online){
        if (target == null || f == null || !ui.online) return@LaunchedEffect
        var origin: LatLng? = null
        var requested = -30000L
        while (true) {
            val fix = latestFix ?: break
            val p = LatLng(fix.lat,fix.lng)
            val now = android.os.SystemClock.elapsedRealtime()
            if(origin == null || reroute(now-requested,origin.distanceTo(p).toFloat())){
                val result = vm.route(fix,target)
                if (result != null) {
                    requested=now
                    road=result
                    origin=p
                }
            }
            kotlinx.coroutines.delay(5000)
        }
    }
    var expanded by remember{mutableStateOf(false)}
    var top by remember{mutableIntStateOf(0)}
    var credit by remember{mutableIntStateOf(0)}
    MapWithSheet(order,ui,vm,road,navigation){sheet->
        val style=if(dark || ui.data.night)BuildConfig.DARK else BuildConfig.LIGHT
        key(style){
            VectorMap(style,order,f,road,follow,center,sheet,top,credit,{it.copyInto(center)},{follow=false})
        }
        Column(Modifier.align(Alignment.TopCenter).onSizeChanged{top=it.height}.padding(top=8.dp),
            horizontalAlignment=Alignment.CenterHorizontally){
            Notice(ui,vm)
            Surface(shape=Tile,shadowElevation=2.dp){
            Column(Modifier.padding(horizontal=12.dp)){
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                    Row(Modifier.clickable{expanded=!expanded}.heightIn(min=48.dp),
                        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        Box(Modifier.size(10.dp).background(if(ui.online)UiColor(0xff34c778) else palette.outline,CircleShape))
                        Strong(str(if(ui.online)R.string.online else R.string.offline_state))
                    }
                    Switch(ui.online,onCheckedChange={toggle()},
                        enabled=!ui.busy && (!granted || !ui.online || ui.active.isEmpty()),colors=brandSwitch())
                }
                if (muted && ui.online) {
                    val context = androidx.compose.ui.platform.LocalContext.current
                    TextButton(onClick = {
                        context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName))
                    }) { Text(str(R.string.notifications_off), color = palette.error) }
                }
                if(expanded || (ui.online && f==null) || missed || locating){
                    Hint(str(when{
                        !granted->R.string.need
                        locating || missed || (ui.online && ui.fix==null)->R.string.locating
                        ui.online->R.string.tracking
                        else->R.string.rationale
                    }))
                    Spacer(Modifier.height(10.dp))
                }
            }
        }
        }
        Column(Modifier.align(Alignment.BottomCenter).offset{IntOffset(0,-sheet())}){
            FloatingActionButton(onClick={
                follow=true
                if (ui.online && granted) {
                    runCatching {
                        context.startForegroundService(android.content.Intent(context, TrackingService::class.java).setAction("refresh"))
                    }.onFailure { vm.trackingError() }
                } else if (granted) {
                    missed = false
                    local = null
                    locating = true
                } else expanded=true
            },modifier=Modifier.align(Alignment.End).padding(8.dp),
                shape=Tile,containerColor=palette.surface,
                elevation=FloatingActionButtonDefaults.elevation(2.dp,2.dp,2.dp,2.dp)){
                Icon(Icons.Outlined.MyLocation,str(R.string.location),tint=if(follow)palette.primary else palette.onSurface)
            }
            Surface(Modifier.fillMaxWidth().onSizeChanged{credit=it.height}){
                Text(BuildConfig.CREDIT,style=MaterialTheme.typography.labelSmall,modifier=Modifier.padding(5.dp))
            }
        }
    }
}

private fun rider(view:MapView,fill:Int,ink:Int):Bitmap {
    val size=(52*view.resources.displayMetrics.density).roundToInt()
    val bitmap=Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888)
    val canvas=Canvas(bitmap)
    canvas.scale(size/52f,size/52f)
    val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=ink;strokeCap=Paint.Cap.ROUND}
    canvas.drawCircle(26f,28f,23f,paint)
    paint.color=fill
    canvas.drawCircle(26f,28f,21f,paint)
    paint.color=ink
    canvas.drawPath(Path().apply{moveTo(19f,11f);lineTo(26f,0f);lineTo(33f,11f);close()},paint)
    canvas.drawCircle(28f,17f,4f,paint)
    canvas.drawRoundRect(10f,21f,20f,30f,2f,2f,paint)
    paint.style=Paint.Style.STROKE
    paint.strokeWidth=3f
    for(x in listOf(16f,36f))canvas.drawCircle(x,36f,4f,paint)
    canvas.drawPath(Path().apply{
        moveTo(16f,34f);lineTo(26f,34f);lineTo(31f,30f);lineTo(33f,24f);lineTo(36f,35f)
        moveTo(26f,33f);lineTo(22f,28f);lineTo(25f,22f);lineTo(30f,25f);lineTo(35f,24f)
    },paint)
    return bitmap
}

@Composable
private fun VectorMap(style:String,o:Order?,f:Fix?,road:Road?,follow:Boolean,center:DoubleArray,
    sheet:()->Int,top:Int,credit:Int,save:(DoubleArray)->Unit,pan:()->Unit){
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
            m.uiSettings.apply {
                logoGravity=android.view.Gravity.BOTTOM or android.view.Gravity.START
                attributionGravity=android.view.Gravity.BOTTOM or android.view.Gravity.START
            }
            m.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(center[0],center[1]),center[2]))
            m.addOnCameraMoveStartedListener{if(it==MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE)pan()}
            m.addOnCameraIdleListener{
                val c=m.cameraPosition
                c.target?.let{save(doubleArrayOf(it.latitude,it.longitude,c.zoom))}
            }
            m.setStyle(Style.Builder().fromUri(style)){map=m}
        }
        onDispose{owner.lifecycle.removeObserver(observer);view.onPause();view.onStop();view.onDestroy()}
    }
    var size by remember{mutableStateOf(androidx.compose.ui.unit.IntSize.Zero)}
    AndroidView({view},Modifier.fillMaxSize().onSizeChanged{size=it})
    val m=map?:return
    val density=LocalDensity.current.density
    val bounds=remember(o?.id,o?.status,f,road){
        val points=buildList {
            f?.let{add(LatLng(it.lat,it.lng))}
            o?.let{add(it.pickup.coord());add(it.drop.coord())}
            road?.coordinates?.forEach{if(it.size>=2)add(LatLng(it[1],it[0]))}
        }
        if(points.size>=2 && points.any{it!=points.first()})LatLngBounds.Builder().includes(points).build() else null
    }
    LaunchedEffect(m,bounds,f,follow,sheet,top,credit,size){
        fun px(dp:Int)=(density*dp).roundToInt()
        var first=true
        snapshotFlow{sheet()}.collect{visible->
            val edge=visible+credit
            m.uiSettings.setLogoMargins(px(6),0,0,edge+px(8))
            m.uiSettings.setAttributionMargins(px(104),0,0,edge+px(8))
            // Once the visible map is smaller than a marker, stop refitting.
            if(view.height-top-edge < px(144))return@collect
            val bottom=edge+px(76)
            if(view.height<=top+bottom || view.width==0)return@collect
            if(!follow){
                if(!m.padding.contentEquals(intArrayOf(0,top,0,bottom)))m.setPadding(0,top,0,bottom)
                return@collect
            }
            val margin=minOf(px(32),(view.height-top-bottom)/3,view.width/4)
            val pad=intArrayOf(margin,top+margin,margin,bottom+margin)
            // Let the sheet spring drive camera frames during a drag or snap.
            val camera=if(bounds!=null)m.getCameraForLatLngBounds(bounds,pad)
                else f?.let{CameraPosition.Builder().target(LatLng(it.lat,it.lng)).zoom(15.0)
                    .padding(0.0,top.toDouble(),0.0,bottom.toDouble()).build()}
            if(camera!=null){
                val update=CameraUpdateFactory.newCameraPosition(camera)
                if(first && ValueAnimator.areAnimatorsEnabled())m.easeCamera(update,Motion.glide)
                else m.moveCamera(update)
            }else m.setPadding(0,top,0,bottom)
            first=false
        }
    }
    val accent=palette.primary.toArgb()
    val fill=brand.toArgb()
    val onFill=onBrand.toArgb()
    val paper=palette.surface.toArgb()
    val ink=palette.onSurface.toArgb()
    val styleObject=m.style?:return
    // Keep pins in the style stack above the route, including during redraws.
    DisposableEffect(m,o?.id,ink,paper){
        val ids=mutableListOf<String>()
        listOfNotNull(o?.pickup,o?.drop).forEachIndexed{i,p->
            val id="damdi-stop-$i"
            ids.add(id)
            styleObject.addImage(id,icon(view,ink,paper,if(i==0)"A" else "B").bitmap)
            styleObject.addSource(GeoJsonSource(id,Geo.fromLngLat(p.lng,p.lat)))
            val pin=SymbolLayer(id,id).withProperties(iconImage(id),iconAllowOverlap(true),iconIgnorePlacement(true))
            if(styleObject.getLayer("heading")!=null)styleObject.addLayerBelow(pin,"heading")
            else styleObject.addLayer(pin)
        }
        onDispose{ids.forEach{id->
            styleObject.removeLayer(id)
            styleObject.removeSource(id)
            styleObject.removeImage(id)
        }}
    }
    val position=remember(m){arrayOfNulls<LatLng>(1)}
    val bearing=remember(m){floatArrayOf(0f)}
    val source=remember(m){GeoJsonSource("rider")}
    val symbol=remember(m){SymbolLayer("heading","rider").withProperties(
        iconImage("damdi-courier-scooter-v1"),iconAllowOverlap(true),iconIgnorePlacement(true),iconRotationAlignment("map")
    )}
    DisposableEffect(m){
        styleObject.addImage("damdi-courier-scooter-v1",rider(view,fill,onFill))
        styleObject.addSource(source)
        styleObject.addLayer(symbol)
        onDispose{
            styleObject.removeLayer("heading")
            styleObject.removeSource("rider")
        }
    }
    DisposableEffect(m,f){
        val anim=ValueAnimator.ofFloat(0f,1f)
        if(f!=null){
            val dest=LatLng(f.lat,f.lng)
            val start=position[0]?.takeIf { it.distanceTo(dest)<500 }?:dest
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
        } else {
            position[0]=null
            source.setGeoJson("""{"type":"FeatureCollection","features":[]}""")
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
                s.addLayerBelow(layer,if(o!=null)"damdi-stop-0" else "heading")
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
