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
        Title(u.fullName)
        Hint(u.email)
        u.phone?.let { Hint(it) }
        Action(R.string.change,quiet=true){open(Page(Screen.Password))}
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
        ui.me?.vehicle?.let { vehicle ->
            Hint(when (vehicle.uppercase()) {
                "BICYCLE", "BIKE" -> str(R.string.vehicle_bicycle)
                "SCOOTER" -> str(R.string.vehicle_scooter)
                "CAR" -> str(R.string.vehicle_car)
                "FOOT" -> str(R.string.vehicle_foot)
                else -> vehicle
            })
        }
        RowLine { Text(str(R.string.night),Modifier.weight(1f)); Switch(ui.data.night,{vm.settings(ui.data.copy(night=it))}) }
        RowLine { Text(str(R.string.sound),Modifier.weight(1f)); Switch(ui.data.sound,{vm.settings(ui.data.copy(sound=it))}) }
        Hint(str(R.string.battery))
        Action(R.string.settings,quiet=true){
            activity?.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+activity.packageName)))
        }
        Section(str(R.string.about))
        Hint("Dämdi · " + BuildConfig.VERSION_NAME)
        OutlinedButton(
            { exit = true },
            Modifier.fillMaxWidth().heightIn(min = 52.dp),
            border = BorderStroke(1.dp, palette.outlineVariant),
        ) {
            Text(str(R.string.logout), color = palette.error)
        }
        if (exit && ui.offer==null) Confirm(R.string.leave, { exit = false }) { vm.logout() }
    }
}
