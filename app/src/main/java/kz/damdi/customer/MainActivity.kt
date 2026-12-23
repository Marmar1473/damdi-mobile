@file:OptIn(
    androidx.compose.animation.ExperimentalSharedTransitionApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
)

package kz.damdi.customer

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
import androidx.compose.ui.input.pointer.*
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
import kz.damdi.customer.core.*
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
    private val vm: CustomerModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (AppCompatDelegate.getApplicationLocales().isEmpty)
            AppCompatDelegate.setApplicationLocales(
                LocaleListCompat.forLanguageTags(getPreferences(0).getString("locale", "ru")!!)
            )
        vm.selectLanguage(resources.configuration.locales[0].language)
        enableEdgeToEdge()
        setContent {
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
            }
            Theme(dark) {
                Surface(Modifier.fillMaxSize(), color = palette.background) {
                    Column(
                        Modifier.windowInsetsPadding(
                                WindowInsets.safeDrawing.only(
                                    WindowInsetsSides.Horizontal + WindowInsetsSides.Top
                                )
                            )
                            .imePadding()
                            .then(
                                if (
                                    ui.login ||
                                        ui.user?.mustChangePassword == true ||
                                        (ui.user != null && ui.user?.role != "CUSTOMER")
                                )
                                    Modifier.navigationBarsPadding()
                                else Modifier
                            )
                    ) {
                        val u = ui.user
                        if (!ui.ready) Loading(true) {}
                        else if (u != null && u.role != "CUSTOMER")
                            Stack {
                                Title(str(R.string.customers))
                                Action(R.string.logout) { vm.logout() }
                            }
                        else if (ui.login || u?.mustChangePassword == true) {
                            Notice(ui, vm)
                            Auth(ui, vm, if (ui.login) Screen.Login else Screen.Password) {}
                        } else key(ui.navigationEpoch) { Tabs(ui, vm) }
                    }
                }
            }
        }
    }

    // The manifest handles locale changes here, so switching the language redraws the text
    // without recreating the activity (that showed the empty window for a moment).
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        vm.selectLanguage(newConfig.locales[0].language)
        // Before Android 13 AppCompat changes the language itself and tells only the activity.
        if (android.os.Build.VERSION.SDK_INT < 33)
            window.peekDecorView()?.dispatchConfigurationChanged(newConfig)
    }
}

@Composable
fun Notice(ui: Ui, vm: CustomerModel) {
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

private val roots = listOf(Screen.Home, Screen.Orders, Screen.Profile)
private val labels = listOf(R.string.home, R.string.orders, R.string.profile)

@Composable
fun Tabs(ui: Ui, vm: CustomerModel) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val holder = rememberSaveableStateHolder()
    BackHandler(tab != 0) { tab = 0 }
    holder.SaveableStateProvider(tab) {
        val nav = rememberNavController()
        val entry by nav.currentBackStackEntryAsState()
        val current = entry?.toRoute<Page>() ?: Page(roots[tab])
        val open: (Page) -> Unit = {
            vm.clear()
            if (current != it && nav.currentBackStackEntry?.toRoute<Page>() != it) nav.navigate(it)
        }
        val back: () -> Unit = {
            vm.clear()
            nav.popBackStack()
        }
        val cart =
            ui.basket.rows.isNotEmpty() &&
                current.screen !in
                    listOf(Screen.Cart, Screen.Checkout, Screen.Login, Screen.Support)
        val haptic = LocalView.current
        LaunchedEffect(ui.placed) {
            ui.placed?.let { id ->
                nav.popBackStack(Page(roots[tab]), false)
                open(Page(Screen.Detail, id))
            }
        }
        val showBar = current.screen !in listOf(Screen.Checkout, Screen.Support)
        Column(
            Modifier.fillMaxSize().then(if (showBar) Modifier else Modifier.navigationBarsPadding())
        ) {
            if (current.screen !in roots) {
                RowLine {
                    IconButton(back) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, str(R.string.back))
                    }
                    Strong(
                        when (current.screen) {
                            Screen.Cart -> str(R.string.cart)
                            Screen.Detail -> str(R.string.detail, current.id.take(8))
                            Screen.Checkout -> str(R.string.checkout)
                            Screen.Support -> str(R.string.support)
                            else -> "Dämdi"
                        }
                    )
                }
            }
            val emptyError =
                ui.error != null &&
                    when (current.screen) {
                        Screen.Home -> ui.data.shops == null
                        Screen.Menu -> ui.data.menus[current.id] == null
                        Screen.Orders -> ui.user != null && ui.data.orders == null
                        Screen.Detail -> ui.data.orders.orEmpty().none { it.id == current.id }
                        else -> false
                    }
            if (!emptyError) Notice(ui, vm)
            if (ui.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            SharedTransitionLayout(Modifier.weight(1f)) {
                NavHost(
                    nav,
                    startDestination = Page(roots[tab]),
                    enterTransition = {
                        fadeIn(tween(Motion.quick)) + slideInHorizontally { it / 10 }
                    },
                    exitTransition = { fadeOut(tween(Motion.quick)) },
                    popEnterTransition = { fadeIn(tween(Motion.quick)) },
                    popExitTransition = {
                        fadeOut(tween(Motion.quick)) + slideOutHorizontally { it / 6 }
                    },
                ) {
                    composable<Page> { e ->
                        val page = e.toRoute<Page>()
                        val screen = page.screen
                        val needsLogin =
                            ui.user == null &&
                                screen in
                                    listOf(
                                        Screen.Profile,
                                        Screen.Orders,
                                        Screen.Checkout,
                                        Screen.Detail,
                                        Screen.Edit,
                                        Screen.Password,
                                        Screen.Support,
                                        Screen.Login,
                                    )
                        if (needsLogin) {
                            Auth(ui, vm, Screen.Login) {}
                            return@composable
                        }
                        val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current
                        var refreshing by remember { mutableStateOf(false) }
                        LaunchedEffect(lifecycle, ui.revision, ui.user?.id) {
                            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                                var wait = 4000L
                                while (isActive) {
                                    val ok = vm.refresh(page)
                                    refreshing = false
                                    if (
                                        screen !in
                                            listOf(
                                                Screen.Menu,
                                                Screen.Orders,
                                                Screen.Detail,
                                                Screen.Support,
                                                Screen.Home,
                                            )
                                    )
                                        break
                                    if (
                                        screen == Screen.Detail &&
                                            vm.state.value.data.orders
                                                ?.find { it.id == page.id }
                                                ?.done == true &&
                                            ok
                                    )
                                        break
                                    wait =
                                        if (!ok) (wait * 2).coerceAtMost(if (screen == Screen.Detail) 12000L else 60000L)
                                        else
                                            when (screen) {
                                                Screen.Home -> 60000
                                                Screen.Menu -> 15000
                                                Screen.Orders -> 10000
                                                else -> 4000
                                            }
                                    delay(wait)
                                }
                            }
                        }
                        val shared: @Composable (String) -> Modifier = { id ->
                            Modifier.sharedElement(
                                rememberSharedContentState(id),
                                this@composable,
                                boundsTransform = { _, _ -> spring(.9f, 380f) },
                            )
                        }
                        PullToRefreshBox(
                            refreshing,
                            {
                                haptic.performHapticFeedback(
                                    android.view.HapticFeedbackConstants.CLOCK_TICK
                                )
                                refreshing = true
                                vm.retry()
                            },
                            Modifier.fillMaxSize().then(
                                if (entry?.id == e.id) Modifier
                                else Modifier.pointerInput(e.id) {
                                    awaitPointerEventScope {
                                        while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                                    }
                                }
                            ),
                        ) {
                            if (emptyError && current == page) {
                                Column(
                                    Modifier.fillMaxSize().padding(32.dp),
                                    verticalArrangement = Arrangement.Center,
                                ) {
                                    Title(
                                        str(
                                            R.string.home.takeIf {
                                                screen == Screen.Home || screen == Screen.Menu
                                            } ?: R.string.orders
                                        )
                                    )
                                    Spacer(Modifier.height(12.dp))
                                    Notice(ui, vm)
                                }
                            } else
                                when (screen) {
                                    Screen.Home -> Home(ui, vm, open, shared)
                                    Screen.Menu -> MenuScreen(ui, vm, page, shared)
                                    Screen.Cart ->
                                        Cart(ui, vm, open) {
                                            tab = 0
                                            nav.popBackStack(Page(roots[tab]), false)
                                        }
                                    Screen.Checkout -> Checkout(ui, vm)
                                    Screen.Orders -> Orders(ui, open) { tab = 0 }
                                    Screen.Detail -> Details(ui, vm, page.id, open, page.rate)
                                    Screen.Profile -> Profile(ui, vm, open)
                                    Screen.Support -> Support(ui, vm)
                                    else -> Auth(ui, vm, screen, back)
                                }
                        }
                    }
                }
            }
            AnimatedVisibility(
                cart,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
            ) {
                val total by
                    animateFloatAsState(ui.basket.total.toFloat(), Motion.pop, label = "total")
                Button(
                    { open(Page(Screen.Cart)) },
                    Modifier.fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .heightIn(min = 56.dp),
                    shape = Tile,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Strong(str(R.string.cart))
                        val count = ui.basket.rows.sumOf { it.count }
                        Text(
                            androidx.compose.ui.res.pluralStringResource(
                                R.plurals.dish_count,
                                count,
                                count,
                            ),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                    Strong(
                        money(
                            if (total == ui.basket.total.toFloat()) ui.basket.total
                            else total.toLong()
                        )
                    )
                }
            }
            if (showBar) {
                HorizontalDivider()
                NavigationBar(
                    containerColor = palette.surface,
                    tonalElevation = 0.dp,
                    windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom),
                ) {
                    roots.forEachIndexed { i, _ ->
                        NavigationBarItem(
                            tab == i,
                            {
                                if (tab != i) {
                                    vm.clear()
                                    tab = i
                                }
                            },
                            icon = {
                                Icon(
                                    listOf(
                                        Icons.Outlined.Restaurant,
                                        Icons.AutoMirrored.Outlined.ReceiptLong,
                                        Icons.Outlined.Person,
                                    )[i],
                                    null,
                                )
                            },
                            label = { Text(str(labels[i]), style = MaterialTheme.typography.labelSmall) },
                            colors =
                                NavigationBarItemDefaults.colors(
                                    indicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                                    selectedIconColor = palette.onSurface,
                                    selectedTextColor = palette.onSurface,
                                    unselectedIconColor = palette.onSurfaceVariant,
                                    unselectedTextColor = palette.onSurfaceVariant,
                                ),
                        )
                    }
                }
            }
        }
    }
}
