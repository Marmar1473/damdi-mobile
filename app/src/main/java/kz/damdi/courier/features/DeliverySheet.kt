@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package kz.damdi.courier

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource as str
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import java.time.*
import kotlin.math.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kz.damdi.courier.core.*

import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.input.nestedscroll.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown

internal enum class Stop { COLLAPSED, EXPANDED }

internal fun sheetStart(savedId:String, currentId:String?, saved:Stop) =
    if(savedId==currentId)saved else Stop.COLLAPSED

internal val danger=Color(0xffc2412d)
internal object DeliveryType {
    val step @Composable get()=MaterialTheme.typography.titleLarge.copy(fontWeight=FontWeight.SemiBold)
    val node @Composable get()=MaterialTheme.typography.titleMedium.copy(fontWeight=FontWeight.SemiBold)
    val body @Composable get()=MaterialTheme.typography.bodyLarge
    val caption @Composable get()=MaterialTheme.typography.labelMedium
    val number @Composable get()=MaterialTheme.typography.titleMedium.copy(fontWeight=FontWeight.Bold,fontFeatureSettings="tnum")
}
internal fun step(status:String)=when(status){
    "READY"->R.string.pickup
    "PICKED_UP"->R.string.deliver
    else->R.string.go_pickup
}

@Composable
internal fun MapWithSheet(
    order:Order?, ui:Ui, vm:Dispatch, road:Road?, navigation:@Composable ()->Unit,
    map:@Composable BoxScope.(() -> Int)->Unit
){
    var savedId by rememberSaveable { mutableStateOf("") }
    var saved by rememberSaveable { mutableStateOf(Stop.COLLAPSED) }
    val density=LocalDensity.current
    var nav by remember { mutableIntStateOf(with(density){80.dp.roundToPx()}) }
    var peek by remember { mutableIntStateOf(with(density){94.dp.roundToPx()}) }
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()){
        val travel=(constraints.maxHeight-nav-peek).coerceAtLeast(1).toFloat()
        val state=remember(order?.id,travel){
            AnchoredDraggableState(
                initialValue=sheetStart(savedId,order?.id,saved),
                anchors=DraggableAnchors{ Stop.COLLAPSED at travel; Stop.EXPANDED at 0f },
                positionalThreshold={it*.3f},
                velocityThreshold={with(density){125.dp.toPx()}},
                snapAnimationSpec=Motion.gentle,
                decayAnimationSpec=exponentialDecay()
            )
        }
        val progress=remember(state){ { (1f-state.requireOffset()/travel).coerceIn(0f,1f) } }
        val visible=remember(state,peek){ { if(order==null)0 else peek+(travel*progress()).roundToInt() } }
        Box(Modifier.fillMaxSize().padding(bottom=with(density){nav.toDp()})
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top+WindowInsetsSides.Horizontal))
            .clipToBounds()){map(visible)}
        if(order!=null)key(order.id){
            val language = LocalConfiguration.current.locales[0].language
            val menu by produceState<DeliveryMenu?>(null, order.restaurantId, language) {
                value = vm.menu(order.restaurantId, language)
            }
            val localized = remember(order, menu) { order.localized(menu) }
            val nearby=remember(ui.online,ui.fix,order.status){
                val fix=ui.fix
                if(!ui.online || fix==null)false else {
                    val distance=FloatArray(1)
                    android.location.Location.distanceBetween(fix.lat,fix.lng,order.pickupLat,order.pickupLng,distance)
                    nearPickup(order.status,distance[0])
                }
            }
            val scope=rememberCoroutineScope()
            fun collapse(){scope.launch{state.animateTo(Stop.COLLAPSED)}}
            LaunchedEffect(state){
                snapshotFlow{state.settledValue}.collect{savedId=order.id;saved=it}
            }
            val open by remember(state){derivedStateOf{progress()>.001f}}
            BackHandler(open && ui.offer==null){collapse()}
            val nested=remember(state){
                object:NestedScrollConnection{
                    override fun onPostScroll(consumed:Offset,available:Offset,source:NestedScrollSource):Offset{
                        if(source!=NestedScrollSource.UserInput || available.y==0f)return Offset.Zero
                        return Offset(0f,state.dispatchRawDelta(available.y))
                    }
                    override suspend fun onPreFling(available:Velocity):Velocity{
                        if(state.requireOffset()<=0f)return Velocity.Zero
                        state.settle(available.y)
                        return Velocity(0f,available.y)
                    }
                }
            }
            var now by remember{mutableStateOf(Instant.now())}
            LaunchedEffect(order.status){while(true){now=Instant.now();delay(10000)}}
            val start=order.history.lastOrNull{it.to=="PICKED_UP"}?.at?:order.createdAt
            val minutes=Duration.between(Instant.parse(start),now).toMinutes().coerceAtLeast(0).toInt()
            val late=order.status=="PICKED_UP" && minutes>=LATE_MINUTES
            val surface=palette.surface
            Box(Modifier.fillMaxSize().offset{IntOffset(0,state.requireOffset().roundToInt())}
                .graphicsLayer{
                    val radius=24.dp*(1-progress())
                    shape=RoundedCornerShape(topStart=radius,topEnd=radius)
                    clip=true
                    shadowElevation=6.dp.toPx()*(1-progress())
                }.background(surface).nestedScroll(nested)
                .anchoredDraggable(state,Orientation.Vertical)){
                // Keep the timeline measured so a drag does not create the screen on its first frame.
                Column(Modifier.fillMaxSize().then(if(open)Modifier else Modifier.clearAndSetSemantics{})
    			.graphicsLayer{alpha=(progress()*2).coerceAtMost(1f)}
			.windowInsetsPadding(
		        WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
   		 )){
                    DeliveryBar(order,minutes,late,::collapse)
                    Notice(ui,vm)
                    Delivery(localized,ui,vm,menu?.restaurant?.phone)
                }
                val showHeader by remember(state){derivedStateOf{progress()<.5f}}
                if(showHeader)Column(Modifier.fillMaxWidth().background(if(late)danger else surface)
                    .onSizeChanged{peek=it.height}.graphicsLayer{alpha=(1-progress()*2).coerceAtLeast(0f)}
                ){
                    Collapsed(localized,road,late,Modifier.fillMaxWidth().clickable{scope.launch{state.animateTo(Stop.EXPANDED)}})
                    if(nearby)Box(Modifier.fillMaxWidth().padding(horizontal=16.dp).padding(bottom=10.dp)){
                        ConfirmSlide(str(R.string.collected),!ui.busy){vm.pickup(order)}
                    }
                }
            }
        }
        val showNav by remember(state){derivedStateOf{progress()<1f}}
        if(showNav)Box(Modifier.align(Alignment.BottomCenter).onSizeChanged{nav=it.height}
            .offset{IntOffset(0,(nav*progress()).roundToInt())}){navigation()}
    }
}

@Composable
private fun Collapsed(o:Order,road:Road?,late:Boolean,modifier:Modifier){
    val ink=if(late)Color.White else palette.onSurface
    Column(modifier.background(if(late)danger else palette.surface)
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
        .padding(horizontal=18.dp).padding(bottom=14.dp)){
        Box(Modifier.align(Alignment.CenterHorizontally).padding(vertical=10.dp).size(42.dp,4.dp)
            .background(ink.copy(alpha=.4f),RoundedCornerShape(2.dp)))
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
            Column(Modifier.weight(1f)){
                Text(str(step(o.status))+" · "+o.restaurantName,style=DeliveryType.node,color=ink,
                    maxLines=2,overflow=TextOverflow.Ellipsis)
                val route=if(road==null)str(R.string.route_wait) else
                    (if(road.approximate)"≈ " else "")+str(R.string.minutes,ceil(road.durationSeconds/60).toInt())+
                    " · "+str(R.string.km,road.distanceMeters/1000)
                Text((if(late)str(R.string.overdue)+" · " else "")+route,style=DeliveryType.caption,
                    color=if(late)ink else palette.onSurfaceVariant)
            }
            o.courierEarningsMinor?.let { earnings ->
                Surface(shape=Tile,color=palette.primaryContainer){
                    Text("+"+money(earnings),Modifier.padding(horizontal=10.dp,vertical=6.dp),style=DeliveryType.number)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DeliveryBar(o:Order,minutes:Int,late:Boolean,collapse:()->Unit){
    val onWay=o.status=="PICKED_UP"
    val pulse=if(late)rememberInfiniteTransition(label="late").animateFloat(.8f,1f,
        infiniteRepeatable(tween(Motion.glide*2),RepeatMode.Reverse),label="time") else null
    Row(Modifier.fillMaxWidth().padding(end=12.dp,top=8.dp,bottom=8.dp),verticalAlignment=Alignment.CenterVertically){
        IconButton(collapse){Icon(Icons.Outlined.KeyboardArrowDown,str(R.string.back))}
        FlowRow(Modifier.weight(1f),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
            Text(str(step(o.status)),Modifier.align(Alignment.CenterVertically),style=DeliveryType.step)
            Surface(shape=Tile,color=if(late)danger else palette.surfaceContainer,
                contentColor=if(late)Color.White else palette.onSurface){
                Row(Modifier.padding(horizontal=10.dp,vertical=6.dp).graphicsLayer{alpha=pulse?.value?:1f},
                    verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    val duration=if(onWay)LATE_MINUTES else o.prepMinutes
                    if(duration>0)CircularProgressIndicator(progress={min(1f,minutes.toFloat()/duration)},
                        modifier=Modifier.size(16.dp),color=LocalContentColor.current,strokeWidth=2.dp)
                    Text(str(if(late)R.string.late else if(onWay)R.string.travel_time else R.string.elapsed,minutes),
                        style=DeliveryType.number)
                }
            }
        }
    }
}
