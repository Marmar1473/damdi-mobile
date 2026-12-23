package kz.damdi.courier

import android.content.Intent
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.animation.core.*
import androidx.compose.ui.graphics.graphicsLayer
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.stringResource as str
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import java.io.File
import java.time.*
import kotlinx.coroutines.delay
import kz.damdi.courier.core.*

@Composable
fun Summary(o:Order){
    val picked=o.status=="PICKED_UP"
    Text(str(step(o.status)),style=DeliveryType.caption,color=palette.primary)
    Strong(o.restaurantName)
    if(o.status=="ACCEPTED" || o.status=="PREPARING")Hint(str(if(o.status=="ACCEPTED")R.string.accepted else R.string.preparing))
    Text(if(picked)o.dropoffAddress else o.restaurantAddress)
    if(o.paymentStatus=="PAY_ON_DELIVERY")Strong(str(R.string.collect_cash,money(o.totalMinor)))
    else Hint(str(R.string.prepaid))
}

@Composable
fun ColumnScope.Delivery(o:Order,ui:Ui,vm:Dispatch,restaurantPhone:String?){
    var give by remember{mutableStateOf(false)}
    var reason by remember{mutableStateOf("")}
    var expanded by rememberSaveable{mutableStateOf(false)}
    val picked=o.status=="PICKED_UP"
    val context=LocalContext.current
    val file=remember(o.id){File(File(context.cacheDir,"proof").apply{mkdirs()},"${o.id}.jpg")}
    var preview by rememberSaveable{mutableStateOf(false)}
    var failed by remember{mutableStateOf(false)}
    val camera=rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()){
        preview=it && file.length()>0
    }
    val photo=ui.photos[o.id]
    val checking=photo?.status in listOf("PENDING","VERIFIED")
    DisposableEffect(file){
        onDispose{
            if((context as? android.app.Activity)?.isChangingConfigurations!=true && !vm.state.value.busy)file.delete()
        }
    }
    fun capture(){
        preview=false
        failed=runCatching{camera.launch(FileProvider.getUriForFile(context,context.packageName+".proof",file))}.isFailure
    }
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement=Arrangement.spacedBy(16.dp)){
        Column{
            Node(o,true,restaurantPhone)
            Node(o,false)
        }
        Surface(shape=Tile,color=palette.surfaceContainer,modifier=Modifier.fillMaxWidth()){
            Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                Text(if(o.paymentStatus=="PAY_ON_DELIVERY")str(R.string.collect_cash,money(o.totalMinor)) else str(R.string.paid),
                    style=DeliveryType.number)
                o.courierEarningsMinor?.let {
                    Text(str(R.string.order_earnings,money(it)),style=DeliveryType.body,color=palette.onSurfaceVariant)
                }
            }
        }
        Column(Modifier.fillMaxWidth()){
            HorizontalDivider()
            Row(Modifier.fillMaxWidth().clickable{expanded=!expanded}.padding(vertical=16.dp),
                verticalAlignment=Alignment.CenterVertically){
                Text(str(R.string.contents,o.items.sumOf{it.quantity}),Modifier.weight(1f),style=DeliveryType.node)
                Icon(if(expanded)Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,null,
                    tint=palette.onSurfaceVariant)
            }
            if(expanded)o.items.forEach{
                Text("${it.quantity} × ${it.name}",Modifier.padding(bottom=12.dp),style=DeliveryType.body)
            }
            HorizontalDivider()
        }
        if(canReturn(o.status))TextButton({give=true},enabled=!ui.busy){
            Text(str(R.string.give),style=DeliveryType.caption,color=palette.onSurfaceVariant)
        }
        if(picked){
            if(photo?.status=="REJECTED")Text(str(R.string.rejected)+" · "+rejectionReason(photo.reason),style=DeliveryType.body)
            if(failed)Text(str(R.string.camera_error),style=DeliveryType.body)
            if(preview && file.exists() && !checking){
                coil.compose.AsyncImage(coil.request.ImageRequest.Builder(context).data(file)
                    .memoryCachePolicy(coil.request.CachePolicy.DISABLED)
                    .diskCachePolicy(coil.request.CachePolicy.DISABLED).build(),str(R.string.camera),
                    Modifier.fillMaxWidth().height(200.dp).clip(Tile))
                TextButton(::capture,enabled=!ui.busy){Text(str(R.string.retake),style=DeliveryType.caption)}
            }
        }
    }
    Column(Modifier.background(palette.surface)){
        HorizontalDivider()
        Box(Modifier.fillMaxWidth()
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
        .padding(horizontal=16.dp,vertical=10.dp)){
            when{
                o.status=="READY"->ConfirmSlide(str(R.string.collected),!ui.busy){vm.pickup(o)}
                !picked->DisabledAction(str(R.string.wait_kitchen))
                checking->DisabledAction(str(if(photo?.status=="VERIFIED")R.string.proof else R.string.pending))
                preview && file.exists()->ConfirmSlide(str(R.string.send_proof),!ui.busy){vm.upload(o.id,file)}
                else->Action(R.string.camera,!ui.busy){capture()}
            }
        }
    }
    if(give && ui.offer==null)AlertDialog(onDismissRequest={give=false},title={Text(str(R.string.pass))},
        text={Field(R.string.reason,reason,300){reason=it}},
        confirmButton={TextButton({give=false;vm.release(o,reason)}){Text(str(R.string.give))}},
        dismissButton={TextButton({give=false}){Text(str(R.string.back))}})
}

@Composable
private fun Node(o:Order,restaurant:Boolean,restaurantPhone:String?=null){
    val picked=o.status=="PICKED_UP"
    val current=restaurant!=picked
    val done=restaurant && picked
    val address=if(restaurant)o.restaurantAddress else o.dropoffAddress
    val point=if(restaurant)o.pickup else o.drop
    val phone=if(restaurant)restaurantPhone else o.contactPhone
    val context=LocalContext.current
    val clipboard=LocalClipboardManager.current
    val details=if(restaurant)null else o.address
    val extra=details?.let{a->listOf(R.string.entrance to a.entrance,R.string.floor_num to a.floor,
        R.string.apartment to a.apartment,R.string.intercom to a.intercom).filterNot{it.second.isNullOrBlank()}}.orEmpty()
    val rail=palette.outlineVariant
    Row(Modifier.fillMaxWidth().drawBehind{
        if(restaurant){
            val x=19.dp.toPx()
            drawLine(rail,androidx.compose.ui.geometry.Offset(x,x),
                androidx.compose.ui.geometry.Offset(x,size.height),2.dp.toPx())
        }
    },horizontalArrangement=Arrangement.spacedBy(12.dp)){
        Column(horizontalAlignment=Alignment.CenterHorizontally){
            Surface(shape=CircleShape,color=if(current)palette.onSurface else palette.surfaceContainer,
                contentColor=if(current)palette.surface else palette.onSurfaceVariant){
                Icon(when{done->Icons.Outlined.Check;restaurant->Icons.Outlined.Restaurant;else->Icons.Outlined.Person},
                    null,Modifier.padding(9.dp).size(20.dp))
            }
        }
        Column(Modifier.weight(1f).padding(bottom=8.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
            val title=if(restaurant)o.restaurantName else str(R.string.recipient)
            if(restaurant)Text(str(R.string.restaurant_node),style=DeliveryType.caption,color=palette.onSurfaceVariant)
            Text(title,style=DeliveryType.node,color=if(current)palette.onSurface else palette.onSurfaceVariant)
            if(restaurant)Text(str(when(o.status){
                "READY"->R.string.ready
                "PICKED_UP"->R.string.collected
                "ACCEPTED"->R.string.accepted
                else->R.string.preparing
            }),style=DeliveryType.caption,color=if(o.status=="READY")palette.primary else palette.onSurfaceVariant)
            Text(address,style=DeliveryType.body,color=if(current)palette.onSurface else palette.onSurfaceVariant)
            if(extra.isNotEmpty())Text(extra.map{(label,value)->str(label)+" "+value}.joinToString(" · "),
                style=DeliveryType.body,color=palette.onSurfaceVariant)
            if(!restaurant)o.comment?.takeIf{it.isNotBlank()}?.let{Text(it,style=DeliveryType.body)}
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                if(!phone.isNullOrBlank())SquareButton({
                    runCatching{context.startActivity(Intent(Intent.ACTION_DIAL,Uri.fromParts("tel",phone,null)))}
                }){Icon(Icons.Outlined.Call,str(R.string.phone)+" "+phone)}
                SquareButton({
                    val coord="${point.lat},${point.lng}"
                    runCatching{context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("geo:$coord?q=$coord")))}
                }){Icon(Icons.Outlined.NearMe,str(R.string.navigate))}
                SquareButton({
                    val text=(listOf(address)+extra.map{(id,v)->context.getString(id)+" "+v}).joinToString(", ")
                    clipboard.setText(androidx.compose.ui.text.AnnotatedString(text))
                }){Icon(Icons.Outlined.ContentCopy,str(R.string.copy_address))}
            }
        }
    }
}

@Composable
private fun SquareButton(click:()->Unit,icon:@Composable ()->Unit)=FilledTonalIconButton(click,shape=Tile,
    colors=IconButtonDefaults.filledTonalIconButtonColors(palette.surfaceContainer,palette.onSurface),content=icon)

@Composable
private fun DisabledAction(label:String){
    Surface(shape=Tile,color=palette.surfaceContainer,modifier=Modifier.fillMaxWidth().semantics{disabled()}){
        Text(label,Modifier.padding(16.dp),style=DeliveryType.body,color=palette.onSurfaceVariant)
    }
}

internal fun confirmed(progress:Float,enabled:Boolean)=enabled && progress>=.9f

@Composable
internal fun ConfirmSlide(label:String,enabled:Boolean,confirm:()->Unit){
    if(!enabled){
        Surface(shape=Tile,color=palette.surfaceContainer){
            Row(Modifier.fillMaxWidth().heightIn(min=60.dp).padding(horizontal=16.dp),
                horizontalArrangement=Arrangement.spacedBy(12.dp,Alignment.CenterHorizontally),
                verticalAlignment=Alignment.CenterVertically){
                CircularProgressIndicator(Modifier.size(22.dp),strokeWidth=2.dp)
                Text(str(R.string.processing_action),style=DeliveryType.node)
            }
        }
        return
    }
    val haptic=LocalHapticFeedback.current
    var fraction by remember(label){mutableFloatStateOf(0f)}
    val available by rememberUpdatedState(enabled)
    val submit by rememberUpdatedState(confirm)
    fun finish(){
        if(available){
            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
            submit()
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().clip(Tile).background(palette.primary)
        .semantics(mergeDescendants=true){
            if(!enabled)disabled()
            else customActions=listOf(CustomAccessibilityAction(label){finish();true})
        }){
        val distance=with(LocalDensity.current){(maxWidth-60.dp).toPx().coerceAtLeast(1f)}
        Text(label,Modifier.align(Alignment.Center).padding(start=60.dp,end=12.dp,top=16.dp,bottom=16.dp)
            .graphicsLayer{alpha=1-fraction},style=DeliveryType.node,color=palette.onPrimary)
        Surface(shape=RoundedCornerShape(9.dp),color=palette.onPrimary,contentColor=palette.primary,modifier=Modifier.align(Alignment.CenterStart)
            .offset{IntOffset((distance*fraction).roundToInt(),0)}.padding(4.dp).size(52.dp)
            .draggable(rememberDraggableState{fraction=(fraction+it/distance).coerceIn(0f,1f)},
                Orientation.Horizontal,enabled=enabled,onDragStopped={
                    if(confirmed(fraction,available))finish()
                    animate(fraction,0f,animationSpec=Motion.gentle){v,_->fraction=v}
                })){
            Icon(Icons.Outlined.KeyboardDoubleArrowRight,null,Modifier.padding(12.dp))
        }
    }
}

@Composable
private fun rejectionReason(reason: String?) = when (reason) {
    "File is not a JPEG, PNG or WebP image" -> str(R.string.photo_format)
    "Only JPEG and PNG photos can be checked" -> str(R.string.photo_format_cloud)
    "Image is too small to show the delivery" -> str(R.string.photo_small)
    "Image is too large" -> str(R.string.photo_large)
    "Upload or verification timed out. Please retry." -> str(R.string.photo_timeout)
    "The photo could not be read", null, "" -> str(R.string.photo_unreadable)
    else -> if (reason.startsWith("No order visible in the photo")) str(R.string.photo_missing) else reason
}
