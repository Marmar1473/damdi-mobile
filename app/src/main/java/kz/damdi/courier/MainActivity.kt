@file:OptIn(
    androidx.compose.animation.ExperimentalSharedTransitionApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
)

package kz.damdi.courier

import android.app.Application
import android.os.Bundle
import androidx.activity.*
import androidx.activity.compose.*
import androidx.appcompat.app.*
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.stringResource as str
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.*
import androidx.lifecycle.compose.*
import androidx.navigation.*
import androidx.navigation.compose.*
import dagger.hilt.android.*
import java.time.*
import kotlinx.coroutines.*
import kz.damdi.courier.core.*
import org.maplibre.android.MapLibre

fun interface CrashReporter {
    fun report(type: String)
}

@HiltAndroidApp
class Damdi : Application() {
    var reporter = CrashReporter {}

    override fun onCreate() {
        super.onCreate()
        val original = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                reporter.report(error.javaClass.name)
            } finally {
                original?.uncaughtException(thread, error)
            }
        }
        MapLibre.getInstance(this)
    }
}

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    private val model: CourierModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (AppCompatDelegate.getApplicationLocales().isEmpty)
            AppCompatDelegate.setApplicationLocales(
                LocaleListCompat.forLanguageTags(getPreferences(0).getString("locale", "ru")!!)
            )
        enableEdgeToEdge()
        setContent {
            val vm=model.dispatch
            val ui by vm.state.collectAsStateWithLifecycle()
            val dark =
                when (ui.data.theme) {
                    1 -> false
                    2 -> true
                    else -> isSystemInDarkTheme()
                }
            LaunchedEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0)
                enableEdgeToEdge(style, style)
                if(android.os.Build.VERSION.SDK_INT>=29)window.isNavigationBarContrastEnforced=false
            }
            Theme(dark) {
                Surface(Modifier.fillMaxSize()){
                    Box(Modifier.fillMaxSize()){
                        if(ui.ready) Shell(ui,vm,dark)
                    }
                }
            }
        }
    }
    // The manifest handles locale changes here, so switching the language redraws the text
    // without recreating the activity (that showed the empty window for a moment).
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        // Before Android 13 AppCompat changes the language itself and tells only the activity.
        if (android.os.Build.VERSION.SDK_INT < 33)
            window.peekDecorView()?.dispatchConfigurationChanged(newConfig)
    }
    override fun onStart(){super.onStart();model.dispatch.visible=true}
    override fun onStop(){model.dispatch.visible=false;super.onStop()}
}
@Composable
fun Notice(ui: Ui, vm: Dispatch) {
    val error = ui.error ?: return
    Surface(
        color = palette.errorContainer,
        shape = Tile,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        RowLine {
            Text(
                if (error == R.string.wait_hint)
                    str(error, localTime(Instant.ofEpochMilli(ui.until).toString()))
                else str(error),
                Modifier.weight(1f).padding(12.dp),
            )
            TextButton(vm::retry, enabled = error != R.string.wait_hint) {
                Text(str(R.string.retry))
            }
        }
    }
}

@Composable
fun Shell(ui:Ui,vm:Dispatch,dark:Boolean){
    val activity=LocalContext.current as MainActivity
    val gps=android.Manifest.permission.ACCESS_FINE_LOCATION
    var granted by remember { mutableStateOf(activity.checkSelfPermission(gps)==0) }
    val permissions=rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()){
        granted=activity.checkSelfPermission(gps)==0
        if(granted && !ui.online)vm.availability(true)
    }
    val notifications = remember { activity.getSystemService(android.app.NotificationManager::class.java) }
    var muted by remember { mutableStateOf(false) }
    LifecycleResumeEffect(ui.allowed, ui.data.sound, ui.online){
        val channel = notifications.getNotificationChannel(if (ui.data.sound) "offers" else "quiet")
        muted = !notifications.areNotificationsEnabled() || channel?.importance == android.app.NotificationManager.IMPORTANCE_NONE
        granted=activity.checkSelfPermission(gps)==0
        onPauseOrDispose{}
    }
    LaunchedEffect(ui.allowed){
        if(ui.allowed)activity.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED){
            var interval=6000L
            while(isActive){
                interval=if(vm.refresh())6000 else (interval*2).coerceAtMost(60000)
                delay(interval)
            }
        }
    }
    LaunchedEffect(ui.online,granted){
        val intent=android.content.Intent(activity,TrackingService::class.java)
        if(ui.online && granted){
            activity.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED){
                runCatching {activity.startForegroundService(intent)}.onFailure{vm.trackingError()}
                awaitCancellation()
            }
        }
        else activity.stopService(intent)
    }
    Column(Modifier.fillMaxSize().then(if(ui.allowed)Modifier else Modifier.safeDrawingPadding()).then(if(ui.offer!=null)Modifier.clearAndSetSemantics{} else Modifier)){
        if(!ui.allowed && ui.offer==null)Notice(ui,vm)
        when {
            ui.user==null->Auth(ui,vm,Screen.Login){}
            ui.user?.role!="COURIER"->Stack{Title(str(R.string.only));Action(R.string.logout){vm.logout()}}
            !ui.allowed->Auth(ui,vm,Screen.Password){}
            else->key(ui.user?.id){
                var tab by rememberSaveable{mutableIntStateOf(0)}
                var page by rememberSaveable{mutableStateOf<Screen?>(null)}
                var rationale by remember{mutableStateOf(false)}
                val holder=rememberSaveableStateHolder()
                var selected by rememberSaveable{mutableStateOf<String?>(null)}
                LaunchedEffect(ui.detail){
                    ui.detail?.let{
                        selected=it
                        page=null
                        tab=0
                        vm.open(null)
                    }
                }
                BackHandler(page != null || tab!=0){
                    if (page != null) page = null else tab = 0
                }
                val navigation: @Composable ()->Unit = {
                    Column{
                    HorizontalDivider()
                    NavigationBar(containerColor=palette.surface,tonalElevation=0.dp){
                        listOf(R.string.map,R.string.jobs,R.string.stats,R.string.profile).forEachIndexed{i,id->
                            NavigationBarItem(tab==i,{tab=i},icon={
                                Icon(listOf(Icons.Outlined.Map,Icons.Outlined.LocalShipping,Icons.Outlined.BarChart,Icons.Outlined.Person)[i],null)
                            },label={Text(str(id),style=MaterialTheme.typography.labelSmall)},
                            colors=NavigationBarItemDefaults.colors(
                                selectedIconColor=palette.onSurface,
                                selectedTextColor=palette.onSurface,
                                indicatorColor=androidx.compose.ui.graphics.Color.Transparent,
                                unselectedIconColor=palette.onSurfaceVariant,
                                unselectedTextColor=palette.onSurfaceVariant,
                            ))
                        }
                    }
                    }
                }
                holder.SaveableStateProvider(tab){
                    if(tab==0) Home(ui,vm,dark,granted,selected,navigation,muted){
                        if(!granted || !ui.online)rationale=true
                        else if(ui.active.isEmpty())vm.availability(false)
                    } else Column(Modifier.fillMaxSize()){
                        Column(Modifier.weight(1f).windowInsetsPadding(WindowInsets.safeDrawing.only(
                            WindowInsetsSides.Horizontal+WindowInsetsSides.Top)).imePadding()){
                            Notice(ui,vm)
                            when {
                                page == Screen.Support -> PageEntrance { Support(vm) { page = null } }
                                page == Screen.Password ->PageEntrance{Auth(ui,vm,Screen.Password){page=null}}
                                tab==1->Deliveries(ui,vm)
                                tab==2->PageEntrance { Statistics(vm) }
                                else->Profile(ui,vm){page=it.screen}
                            }
                        }
                        if(page == null)navigation()
                    }
                }
                if(rationale && ui.offer==null)Confirm(R.string.rationale,{rationale=false}){
                    rationale=false
                    permissions.launch((listOf(gps,android.Manifest.permission.ACCESS_COARSE_LOCATION)+
                        if(android.os.Build.VERSION.SDK_INT>=33)listOf(android.Manifest.permission.POST_NOTIFICATIONS) else emptyList()).toTypedArray())
                }
            }
        }
    }
    val offer=ui.offer
    if(offer!=null) key(offer.offerId){
        val feedback=LocalHapticFeedback.current
        BackHandler{}
        DisposableEffect(Unit){
            activity.setTurnScreenOn(true)
            activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            onDispose{activity.setTurnScreenOn(false);activity.window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)}
        }
        val initial=remember{offer.secondsLeft.coerceAtLeast(1)}
        var shown by remember{mutableStateOf(false)}
        var now by remember{mutableLongStateOf(android.os.SystemClock.elapsedRealtime())}
        var armed by remember{mutableStateOf(false)}
        var estimate by remember{mutableStateOf<Road?>(null)}
        LaunchedEffect(Unit){
            shown=true
            feedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
            launch { estimate=vm.route(Fix(offer.pickupLat,offer.pickupLng),Point(offer.dropoffLat,offer.dropoffLng)) }
            launch{delay(Motion.glide.toLong());armed=true}
            while(true){
                now=android.os.SystemClock.elapsedRealtime()
                if(now>=ui.deadline-Motion.quick)shown=false
                delay(100)
            }
        }
        Surface(Modifier.fillMaxSize(),color=palette.surface){
            AnimatedVisibility(shown,modifier=Modifier.safeDrawingPadding(),enter=fadeIn(tween(Motion.quick)),exit=fadeOut(tween(Motion.quick))){
                Column(Modifier.fillMaxSize()){
                    Notice(ui,vm)
                    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                        verticalArrangement=Arrangement.spacedBy(16.dp)){
                        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(16.dp)){
                            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)){
                                Title(str(R.string.incoming))
                                Hint(str(R.string.km,offer.distanceKm))
                            }
                            Box(Modifier.size(64.dp),contentAlignment=Alignment.Center){
                                CircularProgressIndicator(progress={((ui.deadline-now)/1000f/initial).coerceIn(0f,1f)},modifier=Modifier.fillMaxSize(),strokeWidth=4.dp,trackColor=palette.outlineVariant)
                                Section(remaining(ui.deadline,now).toString())
                            }
                        }
                        HorizontalDivider()
                        Column(verticalArrangement=Arrangement.spacedBy(4.dp)){
                            Caption(str(R.string.restaurant_node))
                            Strong(offer.restaurantName)
                            Text(offer.restaurantAddress)
                        }
                        Column(verticalArrangement=Arrangement.spacedBy(4.dp)){
                            Caption(str(R.string.recipient))
                            Strong(offer.dropoffAddress)
                            estimate?.let{RouteLabel(it)}
                        }
                        HorizontalDivider()
                        Strong(if(offer.cashToCollectMinor>0)str(R.string.collect_cash,money(offer.cashToCollectMinor)) else str(R.string.prepaid))
                    }
                    HorizontalDivider()
                    Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                        OfferActions(armed && now<ui.deadline,ui.busy){vm.answer(offer,it)}
                    }
                }
            }
        }
    }
}

@Composable
private fun PageEntrance(content:@Composable ()->Unit){
    val visible=remember{MutableTransitionState(false).apply{targetState=true}}
    AnimatedVisibility(visible,enter=fadeIn(tween(Motion.quick))+slideInHorizontally{it/10}){
        content()
    }
}

@Composable
fun Deliveries(ui:Ui,vm:Dispatch){
    val language = LocalConfiguration.current.locales[0].language
    val hasOrders = ui.active.isNotEmpty() || ui.available.isNotEmpty()
    val names by produceState<Map<String,RestaurantContact>>(emptyMap(), language, hasOrders) {
        value = if (hasOrders) vm.restaurants(language) else emptyMap()
    }
    fun summaryOrder(order: Order): Order {
        val name = names[order.restaurantId]?.name?.takeIf { it.isNotBlank() } ?: return order
        return order.copy(restaurantName = name)
    }
    var refreshing by remember{mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    PullToRefreshBox(refreshing,{scope.launch{refreshing=true;vm.refresh();refreshing=false}}){
        Loading(ui.data.history==null && ui.active.isEmpty() && ui.error==null){
            // Rows run edge to edge so that the touch highlight does too; text keeps the 16 dp margin.
            val edge=Modifier.padding(horizontal=16.dp)
            LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(vertical=16.dp)){
                item{Box(edge){Title(str(R.string.active))}}
                if(ui.active.isEmpty())item{Box(edge.padding(vertical=12.dp)){Hint(str(R.string.none))}}
                items(ui.active,key={it.id}){o->Panel(inset=16.dp,click={vm.open(o.id)}){Summary(summaryOrder(o))}}
                if(ui.online){
                    item{Box(edge.padding(top=28.dp)){Section(str(R.string.available))}}
                    items(ui.available,key={"open"+it.id}){o->Panel(inset=16.dp){
                        Summary(summaryOrder(o))
                        Caption(str(R.string.recipient))
                        Text(o.dropoffAddress)
                        Spacer(Modifier.height(4.dp))
                        Action(R.string.take,!ui.busy){vm.claim(o.id)}
                    }}
                }
                item{Box(edge.padding(top=28.dp)){Section(str(R.string.history))}}
                if(ui.data.history.isNullOrEmpty())item{Box(edge.padding(vertical=12.dp)){Hint(str(R.string.none))}}
                items(ui.data.history.orEmpty(),key={"past"+it.id}){o->Panel(inset=16.dp){
                    Strong(o.restaurantName)
                    Text(o.dropoffAddress)
                    Hint(localTime(o.createdAt)+" · "+str(if(o.status=="DELIVERED")R.string.delivered else R.string.cancelled))
                }}
            }
        }
    }
}

@Composable
fun OfferActions(armed:Boolean,busy:Boolean,decide:(Boolean)->Unit){
    Action(R.string.take,armed && !busy){decide(true)}
    Action(R.string.decline,armed && !busy,true){decide(false)}
}
