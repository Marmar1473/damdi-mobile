@file:OptIn(
    androidx.compose.animation.ExperimentalSharedTransitionApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
)

package kz.damdi.courier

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
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.stringResource as str
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.repeatOnLifecycle
import java.time.*
import java.util.Locale
import kotlinx.coroutines.*
import kz.damdi.courier.core.*

@Composable
fun Auth(ui: Ui, vm: Dispatch, screen: Screen, done: () -> Unit) {
    val reset = screen == Screen.Password
    val login = !reset
    var email by rememberSaveable { mutableStateOf("") }
    var current by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var check by remember { mutableStateOf(false) }
    val old = login || reset && ui.user?.mustChangePassword != true
    val title=if(login) R.string.login else R.string.change
    val badEmail = !android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()
    Stack {
        Title(str(title))
        if (login)
            Field(
                R.string.email,
                email,
                200,
                KeyboardType.Email,
                if (check && badEmail) str(R.string.email) else ui.fields["email"],
            ) {
                email = it
            }
        if (old)
            Field(
                R.string.password,
                current,
                100,
                KeyboardType.Password,
                if (check && current.isBlank()) str(R.string.required)
                else ui.fields[if (login) "password" else "currentPassword"],
                login,
            ) {
                current = it
            }
        if (reset) {
            Field(
                R.string.newpass,
                password,
                100,
                KeyboardType.Password,
                if (check && password.length < 8) str(R.string.newpass)
                else ui.fields[if (reset) "newPassword" else "password"],
            ) {
                password = it
            }
            Field(
                R.string.confirm_pass,
                confirm,
                100,
                KeyboardType.Password,
                if (check && password != confirm) str(R.string.mismatch) else null,
                true,
            ) {
                confirm = it
            }
        }
        Action(
            title,
            !ui.busy && ui.until <= System.currentTimeMillis(),
        ) {
            check = true
            if (
                login && badEmail ||
                    old && current.isBlank() ||
                    reset && (password.length < 8 || password != confirm)
            ) return@Action
            val body = buildMap {
                if (login) {
                    put("email", email.trim())
                    put("password", current)
                }
                if (reset) {
                    put("newPassword", password)
                    if (old) put("currentPassword", current)
                }
            }
            if (reset) vm.account(body, done) else vm.authenticate(body)
        }
        if (ui.user?.mustChangePassword==true)
            Action(R.string.logout, quiet = true) { vm.logout() }
    }
}

@Composable
fun Profile(ui: Ui, vm: Dispatch, open: (Page) -> Unit) {
    val u = ui.user ?: return
    var exit by remember { mutableStateOf(false) }
    val activity = LocalContext.current as? AppCompatActivity
    Stack {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Title(u.fullName)
            Hint(u.email)
            u.phone?.let { Hint(it) }
        }
        Column {
            HorizontalDivider()
            MenuRow(R.string.support) { open(Page(Screen.Support)) }
            MenuRow(R.string.change) { open(Page(Screen.Password)) }
        }
        Caption(str(R.string.language))
        val languages = listOf("ru", "en", "kk").map(Locale::forLanguageTag)
        val current = LocalConfiguration.current.locales[0].language
        Choices(
            languages.map { l -> l.getDisplayLanguage(l).replaceFirstChar { it.uppercase() } },
            languages.indexOfFirst { it.language == current }.coerceAtLeast(0),
        ) { i ->
            val code = languages[i].language
            activity?.getPreferences(0)?.edit()?.putString("locale", code)?.apply()
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(code))
        }
        Caption(str(R.string.theme))
        Choices(
            listOf(str(R.string.system), str(R.string.light), str(R.string.dark)),
            ui.data.theme,
            vm::theme,
        )
        ui.me?.vehicle?.let { vehicle ->
            val vehicles = listOf("BICYCLE", "SCOOTER", "CAR", "FOOT")
            val labels = listOf(str(R.string.vehicle_bicycle), str(R.string.vehicle_scooter),
                str(R.string.vehicle_car), str(R.string.vehicle_foot))
            val selected = vehicles.indexOf(if (vehicle == "BIKE") "BICYCLE" else vehicle)
            var expanded by remember { mutableStateOf(false) }
            Box {
                Panel(click = { if (!ui.busy) expanded = true }) {
                    RowLine {
                        Text(str(R.string.transport), Modifier.weight(1f))
                        Hint(labels.getOrNull(selected) ?: vehicle)
                        Icon(Icons.Outlined.ExpandMore, null, tint = palette.onSurfaceVariant)
                    }
                }
                DropdownMenu(expanded, { expanded = false }, containerColor = palette.surfaceContainerHigh) {
                    vehicles.forEachIndexed { index, type ->
                        DropdownMenuItem(
                            text = { Text(labels[index]) },
                            enabled = index != selected && !ui.busy,
                            onClick = { expanded = false; vm.vehicle(type) },
                        )
                    }
                }
            }
        }
        RowLine { Text(str(R.string.night),Modifier.weight(1f)); Switch(ui.data.night,{vm.settings(ui.data.copy(night=it))},colors=brandSwitch()) }
        RowLine { Text(str(R.string.sound),Modifier.weight(1f)); Switch(ui.data.sound,{vm.settings(ui.data.copy(sound=it))},colors=brandSwitch()) }
        HorizontalDivider()
        MenuRow(R.string.notifications) {
            activity?.startActivity(android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, activity.packageName))
        }
        Hint(str(R.string.battery))
        MenuRow(R.string.settings){
            activity?.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+activity.packageName)))
        }
        Caption(str(R.string.about))
        Hint("Dämdi · " + BuildConfig.VERSION_NAME)
        TextButton({ exit = true }, Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = Tile) {
            Text(str(R.string.logout), color = palette.error)
        }
        if (exit && ui.offer==null) Confirm(R.string.leave, { exit = false }) { vm.logout() }
    }
}

@Composable
fun Support(vm: Dispatch, back: () -> Unit) {
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    var chat by remember { mutableStateOf<Conversation?>(null) }
    var draft by rememberSaveable { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }

    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            while (isActive) {
                if (!sending) {
                    val before = revision
                    val response = vm.conversation()
                    if (response != null && before == revision) chat = response
                }
                delay(5000)
            }
        }
    }
    val messages = chat?.messages.orEmpty().distinctBy { it.id }
    LaunchedEffect(messages.lastOrNull()?.id) {
        if (messages.isNotEmpty()) list.animateScrollToItem(messages.lastIndex)
    }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        RowLine {
            IconButton(back) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, str(R.string.back)) }
            Section(str(R.string.support))
        }
        Hint(str(when (chat?.status) {
            "HUMAN" -> R.string.human
            "NEEDS_HUMAN" -> R.string.waiting
            else -> R.string.support_intro
        }))
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list,
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom)) {
            items(messages, key = { it.id }) { message ->
                val mine = message.author == "CUSTOMER" || message.author == "COURIER"
                Row(Modifier.fillMaxWidth().animateItem(), horizontalArrangement =
                    if (mine) Arrangement.End else Arrangement.Start) {
                    Surface(
                        modifier = Modifier.widthIn(max = 280.dp),
                        shape = Tile,
                        color = if (mine) palette.primaryContainer else palette.surfaceContainer,
                    ) { Text(message.text, Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) }
                }
            }
        }
        OutlinedTextField(
            draft, { draft = it.take(1000) }, Modifier.fillMaxWidth(),
            enabled = !sending, maxLines = 4, label = { Text(str(R.string.message)) },
            shape = Tile,
            colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = line),
            trailingIcon = {
                IconButton(enabled = draft.isNotBlank() && !sending, onClick = {
                    if (!sending) {
                        sending = true
                        revision++
                        scope.launch {
                            try {
                                vm.message(draft)?.let { chat = it; draft = "" }
                            } finally { sending = false }
                        }
                    }
                }) {
                    if (sending) CircularProgressIndicator(Modifier.size(20.dp))
                    else Icon(Icons.AutoMirrored.Outlined.Send, str(R.string.send))
                }
            },
        )
    }
}
