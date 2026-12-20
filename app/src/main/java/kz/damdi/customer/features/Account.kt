@file:OptIn(
    androidx.compose.animation.ExperimentalSharedTransitionApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
)

package kz.damdi.customer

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
import java.time.*
import java.util.Locale
import kotlinx.coroutines.*
import kz.damdi.customer.core.*

val phonePattern = Regex("\\+?[0-9 ()-]{5,29}")

@Composable
fun Auth(ui: Ui, vm: CustomerModel, screen: Screen, done: () -> Unit) {
    var register by rememberSaveable { mutableStateOf(false) }
    val edit = screen == Screen.Edit
    val reset = screen == Screen.Password
    val login = !reset && !edit && !register
    var name by rememberSaveable { mutableStateOf(ui.user?.fullName.orEmpty()) }
    var phone by rememberSaveable { mutableStateOf(ui.user?.phone.orEmpty()) }
    var email by rememberSaveable { mutableStateOf("") }
    var current by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var check by remember { mutableStateOf(false) }
    val old = login || reset && ui.user?.mustChangePassword != true
    val title =
        when {
            login -> R.string.login
            register -> R.string.register
            edit -> R.string.account
            else -> R.string.change
        }
    val badEmail = !android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()
    val badPhone = phone.isNotBlank() && !phonePattern.matches(phone.trim())
    Stack {
        Title(str(title))
        if (register || edit) {
            Field(
                R.string.name,
                name,
                error =
                    if (check && name.isBlank()) str(R.string.required) else ui.fields["fullName"],
            ) {
                name = it
            }
            Field(
                R.string.phone,
                phone,
                30,
                KeyboardType.Phone,
                if (check && badPhone) str(R.string.phone_hint) else ui.fields["phone"],
                edit,
            ) {
                phone = it
            }
        }
        if (register || login)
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
        if (register || reset) {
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
            if (edit) R.string.save else title,
            !ui.busy && ui.until <= System.currentTimeMillis(),
        ) {
            check = true
            if (
                (register || edit) && (name.isBlank() || badPhone) ||
                    (login || register) && badEmail ||
                    old && current.isBlank() ||
                    (reset || register) && (password.length < 8 || password != confirm)
            )
                return@Action
            val body = buildMap {
                if (edit || register) {
                    put("fullName", name.trim())
                    if (edit || phone.isNotBlank()) put("phone", phone.trim())
                }
                if (login || register) {
                    put("email", email.trim())
                    put("password", if (login) current else password)
                }
                if (reset) {
                    put("newPassword", password)
                    if (old) put("currentPassword", current)
                }
            }
            if (reset || edit) vm.account(body, done) else vm.authenticate(body)
        }
        if (login || register)
            Action(if (login) R.string.register else R.string.login, quiet = true) {
                vm.clear()
                check = false
                register = !register
            }
        if (ui.user?.mustChangePassword == true)
            Action(R.string.logout, quiet = true) { vm.logout() }
    }
}

@Composable
fun Profile(ui: Ui, vm: CustomerModel, open: (Page) -> Unit) {
    val u = ui.user ?: return
    var exit by remember { mutableStateOf(false) }
    val activity = LocalContext.current as? AppCompatActivity
    Stack {
        Title(u.fullName)
        Hint(u.email)
        u.phone?.let { Hint(it) }
        Panel {
            listOf(
                    Screen.Edit to R.string.account,
                    Screen.Password to R.string.change,
                    Screen.Support to R.string.support,
                )
                .forEach { (screen, label) ->
                    ListItem(
                        { Text(str(label)) },
                        leadingContent = {
                            Icon(
                                when (screen) {
                                    Screen.Edit -> Icons.Outlined.Person
                                    Screen.Password -> Icons.Outlined.Lock
                                    else -> Icons.Outlined.SupportAgent
                                },
                                null,
                            )
                        },
                        modifier = Modifier.clickable { open(Page(screen)) },
                        supportingContent =
                            if (screen == Screen.Support && ui.unread) {
                                { Hint(str(R.string.unread)) }
                            } else null,
                        trailingContent = {
                            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null)
                        },
                    )
                }
        }
        Section(str(R.string.language))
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
        Section(str(R.string.theme))
        Choices(
            listOf(str(R.string.system), str(R.string.light), str(R.string.dark)),
            ui.data.theme,
            vm::theme,
        )
        Section(str(R.string.about))
        Hint("Dämdi · " + BuildConfig.VERSION_NAME)
        OutlinedButton(
            { exit = true },
            Modifier.fillMaxWidth().heightIn(min = 52.dp),
            border = BorderStroke(1.dp, palette.outlineVariant),
        ) {
            Text(str(R.string.logout), color = palette.error)
        }
        if (exit) Confirm(R.string.leave, { exit = false }) { vm.logout() }
    }
}

@Composable
fun Support(ui: Ui, vm: CustomerModel) {
    var text by rememberSaveable { mutableStateOf("") }
    val state = rememberLazyListState()
    val bot = ui.chat.status == "BOT"
    Column(Modifier.fillMaxSize()) {
        if (!bot)
            Box(Modifier.padding(horizontal = 16.dp)) {
                Section(str(if (ui.chat.status == "HUMAN") R.string.human else R.string.waiting))
            }
        LazyColumn(
            Modifier.weight(1f),
            state,
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(ui.chat.messages, key = { it.id }, contentType = { "message" }) { m ->
                Bubble(
                    m.text,
                    localTime(m.createdAt),
                    m.author == "CUSTOMER",
                    Modifier.animateItem(),
                )
            }
            ui.sending?.let { pending ->
                item("sending", "pending") {
                    Bubble(pending, str(R.string.sending), true)
                    if (bot) Hint(str(R.string.typing))
                }
            }
        }
        LaunchedEffect(ui.chat.messages.size, ui.sending) {
            state.scrollToItem(
                (ui.chat.messages.size - 1 + if (ui.sending != null) 1 else 0).coerceAtLeast(0)
            )
        }
        val suggestions = rememberLazyListState()
        val background = palette.background
        if (bot)
            LazyRow(
                state = suggestions,
                modifier =
                    Modifier.fillMaxWidth().drawWithContent {
                        drawContent()
                        if (suggestions.canScrollForward) {
                            drawRect(
                                androidx.compose.ui.graphics.Brush.horizontalGradient(
                                    listOf(background.copy(alpha = 0f), background),
                                    startX = size.width - 28.dp.toPx(),
                                    endX = size.width,
                                )
                            )
                        }
                    },
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(
                    listOf(R.string.ask, R.string.where, R.string.when_order, R.string.payment),
                    key = { it },
                ) { id ->
                    val prompt = str(id)
                    Suggestion(prompt, enabled = !ui.busy) { vm.send(prompt) {} }
                }
            }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextField(
                text,
                { if (it.length <= 1000) text = it },
                Modifier.weight(1f),
                placeholder = { Text(str(R.string.message)) },
                shape = RoundedCornerShape(28.dp),
                maxLines = 4,
                colors = flatFieldColors(palette.surfaceContainerHigh),
                isError = ui.fields["text"] != null,
                supportingText = ui.fields["text"]?.let { { Text(it) } },
            )
            val source = remember {
                androidx.compose.foundation.interaction.MutableInteractionSource()
            }
            FilledIconButton(
                {
                    val sent = text
                    vm.send(sent.trim()) { if (text == sent) text = "" }
                },
                Modifier.size(48.dp).press(source),
                enabled = text.isNotBlank() && !ui.busy,
                interactionSource = source,
            ) {
                Icon(Icons.AutoMirrored.Outlined.Send, str(R.string.send))
            }
        }
    }
}

@Composable
private fun Bubble(body: String, stamp: String, mine: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier.fillMaxWidth(),
        contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Surface(
            Modifier.widthIn(max = 360.dp)
                .padding(start = if (mine) 40.dp else 0.dp, end = if (mine) 0.dp else 40.dp),
            color = if (mine) palette.primaryContainer else palette.surfaceContainerHigh,
            contentColor = if (mine) palette.onPrimaryContainer else palette.onSurface,
            shape = RoundedCornerShape(20.dp),
        ) {
            Column(
                Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(body, style = MaterialTheme.typography.bodyLarge)
                Text(
                    stamp,
                    style = MaterialTheme.typography.labelSmall,
                    color = LocalContentColor.current.copy(alpha = .85f),
                )
            }
        }
    }
}
