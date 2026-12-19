package kz.damdi.courier

import android.content.Intent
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
    Strong(str(when(o.status){
        "PICKED_UP"->R.string.deliver
        "READY"->R.string.pickup
        else->R.string.go_pickup
    })+" · "+o.restaurantName)
    if(o.status=="ACCEPTED" || o.status=="PREPARING")Hint(str(if(o.status=="ACCEPTED")R.string.accepted else R.string.preparing))
    Text(if(picked)o.dropoffAddress else o.restaurantAddress)
    if(o.paymentStatus=="PAY_ON_DELIVERY")Strong(str(R.string.collect_cash,money(o.totalMinor)))
    else Hint(str(R.string.prepaid))
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Delivery(o:Order,ui:Ui,vm:Dispatch){
    val context=LocalContext.current
    val clipboard=LocalClipboardManager.current
    var confirm by remember{mutableStateOf(false)}
    var give by remember{mutableStateOf(false)}
    var reason by remember{mutableStateOf("")}
    var now by remember{mutableStateOf(Instant.now())}
    LaunchedEffect(Unit){while(true){delay(10000);now=Instant.now()}}
    val start=o.history.lastOrNull{it.to=="PICKED_UP"}?.at?:o.createdAt
    val minutes=Duration.between(Instant.parse(start),now).toMinutes().coerceAtLeast(0)
    val late=o.status=="PICKED_UP" && minutes>=LATE_MINUTES
    val haptic=LocalHapticFeedback.current
    val emphasis=if(late)rememberInfiniteTransition(label="late").animateFloat(.78f,1f,
        infiniteRepeatable(tween(Motion.glide*2),RepeatMode.Reverse),label="elapsed") else null
    Stack{
        Pill(str(R.string.back)){vm.open(null)}
        Summary(o)
        Text(str(if(late)R.string.late else R.string.elapsed,minutes.toInt()),
            modifier=Modifier.graphicsLayer{alpha=emphasis?.value?:1f},
            color=if(late)androidx.compose.ui.graphics.Color(0xffc2412d) else palette.onSurface,
            style=MaterialTheme.typography.headlineSmall)
        Panel{
            Strong(o.restaurantName)
            Text(o.restaurantAddress)
            Strong(o.dropoffAddress)
            o.address?.let{a->
                listOf(R.string.entrance to a.entrance,R.string.floor_num to a.floor,
                    R.string.apartment to a.apartment,R.string.intercom to a.intercom).forEach{(id,v)->
                    if(!v.isNullOrBlank())Text(str(id)+" "+v)
                }
            }
            o.contactPhone?.let{phone->
                Text(phone,Modifier.combinedClickable(onClick={
                    runCatching{context.startActivity(Intent(Intent.ACTION_DIAL,Uri.fromParts("tel",phone,null)))}
                },onLongClick={clipboard.setText(androidx.compose.ui.text.AnnotatedString(phone))}).padding(16.dp),color=palette.primary)
            }
            o.comment?.let{Text(it)}
            Action(R.string.navigate,quiet=true){
                val p=if(o.status=="PICKED_UP")o.drop else o.pickup
                val coord="${p.lat},${p.lng}"
                runCatching{context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("geo:$coord?q=$coord")))}
            }
        }
        Panel{o.items.forEach{Text("${it.quantity} × ${it.name}")}}
        if(o.status=="READY")Action(R.string.pickup,!ui.busy){confirm=true}
        if(confirm && ui.offer==null)Confirm(R.string.confirm_pickup,{confirm=false}){confirm=false;haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress);vm.pickup(o)}
        if(o.status=="PICKED_UP")Proof(o.id,ui,vm)
        if(canReturn(o.status))Action(R.string.give,!ui.busy,true){give=true}
        if(give && ui.offer==null)AlertDialog(onDismissRequest={give=false},title={Text(str(R.string.pass))},
            text={Field(R.string.reason,reason,300){reason=it}},
            confirmButton={TextButton({give=false;vm.release(o,reason)}){Text(str(R.string.give))}},
            dismissButton={TextButton({give=false}){Text(str(R.string.back))}})
    }
}

@Composable
fun Proof(id:String,ui:Ui,vm:Dispatch){
    val context=LocalContext.current
    val file=remember{File(File(context.cacheDir,"proof").apply{mkdirs()},"$id.jpg")}
    var preview by rememberSaveable{mutableStateOf(false)}
    var failed by remember{mutableStateOf(false)}
    val camera=rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()){
        preview=it && file.length()>0
    }
    val photo=ui.photos[id]
    DisposableEffect(file){
        onDispose{if(!context.let{(it as? android.app.Activity)?.isChangingConfigurations==true} && !vm.state.value.busy)file.delete()}
    }
    when(photo?.status){
        "PENDING"->Hint(str(R.string.pending))
        "VERIFIED"->Strong(str(R.string.proof))
        else->{
            if(photo?.status=="REJECTED")Text(str(R.string.rejected)+" "+photo.reason.orEmpty())
            if(preview && file.exists()){
                coil.compose.AsyncImage(coil.request.ImageRequest.Builder(context).data(file)
                    .memoryCachePolicy(coil.request.CachePolicy.DISABLED)
                    .diskCachePolicy(coil.request.CachePolicy.DISABLED).build(),str(R.string.camera),Modifier.fillMaxWidth().height(240.dp))
                Action(R.string.send,!ui.busy){vm.upload(id,file)}
            }
            if(failed)Hint(str(R.string.camera_error))
            Action(R.string.camera,!ui.busy){
                preview=false
                failed=runCatching{camera.launch(FileProvider.getUriForFile(context,context.packageName+".proof",file))}.isFailure
            }
        }
    }
}
