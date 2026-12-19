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
                        { Strong(str(label)) },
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
        Strong(str(R.string.language))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("ru", "en", "kk").forEach { code ->
                val l = Locale.forLanguageTag(code)
                Pill(
                    l.getDisplayLanguage(l).replaceFirstChar { it.uppercase() },
                    Locale.getDefault().language == code,
                ) {
                    activity?.getPreferences(0)?.edit()?.putString("locale", code)?.apply()
                    AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(code))
                }
            }
        }
        Strong(str(R.string.theme))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(R.string.system, R.string.light, R.string.dark).forEachIndexed { i, id ->
                Pill(str(id), ui.data.theme == i) { vm.theme(i) }
            }
        }
        Strong(str(R.string.about))
        Hint("Dämdi · " + BuildConfig.VERSION_NAME)
        OutlinedButton({ exit = true }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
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
    Column(Modifier.padding(horizontal = 16.dp)) {
        Strong(
            str(
                when (ui.chat.status) {
                    "HUMAN" -> R.string.human
                    "NEEDS_HUMAN" -> R.string.waiting
                    else -> R.string.bot
                }
            )
        )
        LazyColumn(Modifier.weight(1f), state, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(ui.chat.messages, key = { it.id }, contentType = { "message" }) { m ->
                Panel(
                    Modifier.animateItem()
                        .padding(start = if (m.author == "CUSTOMER") 32.dp else 0.dp)
                ) {
                    Strong(
                        str(
                            when (m.author) {
                                "ADMIN" -> R.string.operator_name
                                "BOT" -> R.string.bot
                                else -> R.string.me
                            }
                        )
                    )
                    Text(m.text)
                    Hint(localTime(m.createdAt))
                }
            }
            ui.sending?.let { pending ->
                item("sending", "pending") {
                    Panel {
                        Text(pending)
                        Hint(str(R.string.sending))
                        if (bot) Hint(str(R.string.typing))
                    }
                }
            }
        }
        LaunchedEffect(ui.chat.messages.size, ui.sending) {
            state.scrollToItem(
                (ui.chat.messages.size - 1 + if (ui.sending != null) 1 else 0).coerceAtLeast(0)
            )
        }
        if (bot)
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(R.string.ask, R.string.where, R.string.when_order, R.string.payment)
                    .forEach { id ->
                        val prompt = str(id)
                        Pill(prompt) { vm.send(prompt) {} }
                    }
            }
        Field(R.string.message, text, 1000, error = ui.fields["text"], last = true) { text = it }
        Action(R.string.send, text.isNotBlank() && !ui.busy) {
            val sent = text
            vm.send(sent.trim()) { if (text == sent) text = "" }
        }
    }
}
