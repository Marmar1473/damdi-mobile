@file:OptIn(
    androidx.compose.animation.ExperimentalSharedTransitionApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
)

package kz.damdi.customer

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.*
import androidx.compose.ui.*
import androidx.compose.ui.autofill.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.stringResource as str
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import coil.compose.AsyncImage
import coil.request.ImageRequest
import java.text.NumberFormat
import java.time.*
import java.time.format.*
import java.util.Locale
import kotlinx.coroutines.*
import kz.damdi.customer.core.*
import okhttp3.HttpUrl.Companion.toHttpUrl

object Motion {
    const val quick = 180
    const val glide = 420
    const val travel = 3600
    val press = spring<Float>(.84f, 850f)
    val gentle = spring<Float>(1f, 270f)
    val pop = spring<Float>(.72f, 430f)
}

private val Spark = Color(0xFFEE8546)
val Tile = RoundedCornerShape(24.dp)
private val Ink = Color(0xFF14201D)
private val day =
    lightColorScheme(
        primary = Color(0xff0c8370),
        onPrimary = Color.White,
        primaryContainer = Color(0xffddefea),
        onPrimaryContainer = Color(0xff0a6e5e),
        secondary = Ink,
        onSecondary = Color.White,
        secondaryContainer = Color(0xffddefea),
        onSecondaryContainer = Color(0xff095f52),
        tertiary = Spark,
        surfaceContainerHigh = Color(0xffebece6),
        background = Color(0xfff4f3ee),
        surface = Color.White,
        surfaceContainer = Color(0xfffaf9f6),
        surfaceVariant = Color(0xfffaf9f6),
        onBackground = Ink,
        onSurface = Ink,
        onSurfaceVariant = Color(0xff5e6a66),
        outlineVariant = Color(0xffe6e4dc),
        outline = Color(0xff5e6a66),
        error = Color(0xffc2412d),
        errorContainer = Color(0xfffbeae6),
        onErrorContainer = Color(0xff912f20),
    )
private val night =
    darkColorScheme(
        primary = Color(0xff76d7c1),
        onPrimary = Ink,
        primaryContainer = Color(0xff18433a),
        onPrimaryContainer = Color(0xff99e5d2),
        secondary = Color(0xffedf4ee),
        onSecondary = Ink,
        secondaryContainer = Color(0xff214a41),
        onSecondaryContainer = Color(0xffaff1df),
        tertiary = Spark,
        surfaceContainerHigh = Color(0xff2a3834),
        background = Color(0xff101614),
        surface = Color(0xff19221f),
        surfaceContainer = Color(0xff202c28),
        surfaceVariant = Color(0xff202c28),
        onBackground = Color(0xfff4f3ee),
        onSurface = Color(0xfff4f3ee),
        onSurfaceVariant = Color(0xffb6c4bd),
        outlineVariant = Color(0xff34433e),
        error = Color(0xffffab98),
        errorContainer = Color(0xff55221c),
        onErrorContainer = Color(0xffffded6),
    )
val palette
    @Composable get() = MaterialTheme.colorScheme

@Composable
fun Theme(dark: Boolean, content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = if (dark) night else day, content = content)

private val currencyFormat = ThreadLocal<Pair<Locale, NumberFormat>>()

fun money(amount: Long, locale: Locale = Locale.getDefault()): String {
    val cached = currencyFormat.get()
    val formatter =
        if (cached?.first == locale) cached.second
        else
            NumberFormat.getCurrencyInstance(locale).also {
                it.currency = java.util.Currency.getInstance("KZT")
                currencyFormat.set(locale to it)
            }
    return formatter
        .apply {
            minimumFractionDigits = if (amount % 100 == 0L) 0 else 2
            maximumFractionDigits = 2
        }
        .format(amount.toBigDecimal().movePointLeft(2))
        .replace("KZT", "₸")
}

fun localTime(iso: String) =
    runCatching {
            Instant.parse(iso)
                .atZone(ZoneId.systemDefault())
                .format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT))
        }
        .getOrDefault(iso)

@Composable
fun Title(t: String) =
    Text(t, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)

@Composable
fun Strong(t: String, modifier: Modifier = Modifier) =
    Text(
        t,
        modifier,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
    )

@Composable
fun Hint(t: String) =
    Text(t, color = palette.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)

@Composable
fun Stack(content: @Composable ColumnScope.() -> Unit) =
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        content = content,
    )

@Composable
fun RowLine(content: @Composable RowScope.() -> Unit) =
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )

@Composable
fun Modifier.press(source: MutableInteractionSource): Modifier {
    val down by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (down) .965f else 1f, Motion.press, label = "press")
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

@Composable
fun Action(id: Int, enabled: Boolean = true, quiet: Boolean = false, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Button(
        onClick,
        Modifier.fillMaxWidth().heightIn(min = 52.dp).press(source),
        enabled = enabled,
        interactionSource = source,
        colors =
            if (quiet)
                ButtonDefaults.buttonColors(palette.primaryContainer, palette.onPrimaryContainer)
            else ButtonDefaults.buttonColors(),
    ) {
        Text(str(id), fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun Pill(label: String, selected: Boolean = false, click: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val fill by
        animateColorAsState(
            if (selected) palette.secondaryContainer else palette.surface,
            tween(Motion.quick),
            label = "pill",
        )
    FilterChip(
        selected,
        click,
        { Text(label) },
        Modifier.heightIn(min = 48.dp).press(source),
        shape = CircleShape,
        border = BorderStroke(1.dp, if (selected) palette.primary else palette.outlineVariant),
        colors =
            FilterChipDefaults.filterChipColors(
                containerColor = fill,
                selectedContainerColor = fill,
                selectedLabelColor = palette.onSecondaryContainer,
                selectedLeadingIconColor = palette.onSecondaryContainer,
            ),
        interactionSource = source,
    )
}

@Composable
fun Panel(
    modifier: Modifier = Modifier,
    click: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    Column(
        modifier
            .fillMaxWidth()
            .press(source)
            .clip(Tile)
            .border(1.dp, palette.outlineVariant, Tile)
            .background(palette.surface)
            .then(
                if (click == null) Modifier
                else
                    Modifier.clickable(
                        source,
                        LocalIndication.current,
                        role = androidx.compose.ui.semantics.Role.Button,
                        onClick = click,
                    )
            )
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

@Composable
fun Confirm(id: Int, close: () -> Unit, yes: () -> Unit) =
    AlertDialog(
        onDismissRequest = close,
        text = { Text(str(id)) },
        confirmButton = {
            TextButton({
                close()
                yes()
            }) {
                Text(str(R.string.yes))
            }
        },
        dismissButton = { TextButton(close) { Text(str(R.string.no)) } },
    )

@Composable
fun Field(
    id: Int,
    value: String,
    max: Int = 120,
    type: KeyboardType = KeyboardType.Text,
    error: String? = null,
    last: Boolean = false,
    change: (String) -> Unit,
) {
    var show by remember { mutableStateOf(false) }
    val password = type == KeyboardType.Password
    val hint =
        when (id) {
            R.string.name -> AutofillType.PersonFullName
            R.string.email -> AutofillType.EmailAddress
            R.string.phone -> AutofillType.PhoneNumber
            R.string.password -> AutofillType.Password
            R.string.newpass -> AutofillType.NewPassword
            R.string.street -> AutofillType.PostalAddress
            else -> null
        }
    val service = LocalAutofill.current
    val callback by rememberUpdatedState(change)
    val node =
        remember(hint) { AutofillNode(listOfNotNull(hint), onFill = { callback(it.take(max)) }) }
    val tree = LocalAutofillTree.current
    DisposableEffect(node) {
        tree += node
        onDispose { tree.children.remove(node.id) }
    }
    OutlinedTextField(
        value,
        { if (it.length <= max) change(it) },
        Modifier.fillMaxWidth().autofillBounds(node, service, hint != null),
        singleLine = true,
        label = { Text(str(id)) },
        shape = RoundedCornerShape(16.dp),
        keyboardOptions =
            KeyboardOptions(
                keyboardType = type,
                imeAction = if (last) ImeAction.Done else ImeAction.Next,
            ),
        visualTransformation =
            if (password && !show) PasswordVisualTransformation() else VisualTransformation.None,
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        trailingIcon =
            if (password) {
                {
                    IconButton({ show = !show }) {
                        Icon(
                            if (show) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                            str(R.string.eye),
                        )
                    }
                }
            } else null,
    )
}

private fun Modifier.autofillBounds(node: AutofillNode, service: Autofill?, enabled: Boolean) =
    if (!enabled) this
    else
        onGloballyPositioned { node.boundingBox = it.boundsInWindow() }
            .onFocusChanged {
                if (it.isFocused && node.boundingBox != null) service?.requestAutofillForNode(node)
                else service?.cancelAutofillForNode(node)
            }

@Composable
fun Picture(id: String, url: String?, letter: String, modifier: Modifier = Modifier, scale: ContentScale = ContentScale.Crop) {
    val context = LocalContext.current
    val request =
        remember(id, url, context) {
            val link =
                url?.let { BuildConfig.API.toHttpUrl().resolve(it) }
                    ?.takeIf { it.isHttps || BuildConfig.DEBUG }
            // S3 signatures rotate while the actual object path stays stable.
            val cacheKey = link?.newBuilder()?.query(null)?.build()?.toString() ?: "missing:$id"
            ImageRequest.Builder(context)
                .data(link?.toString() ?: id)
                .memoryCacheKey(cacheKey)
                .diskCacheKey(cacheKey)
                .crossfade(Motion.quick)
                .build()
        }
    Box(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(if (letter.isBlank()) palette.surfaceVariant else palette.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        if (letter.isBlank()) Icon(Icons.Outlined.Restaurant, null, tint = palette.onSurfaceVariant)
        else Title(letter.take(1))
        AsyncImage(request, null, Modifier.matchParentSize(), contentScale = scale)
    }
}

@Composable
fun Loading(show: Boolean, content: @Composable () -> Unit) {
    Crossfade(show, animationSpec = tween(Motion.quick), label = "load") { waiting ->
        if (waiting)
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                val pulse = rememberInfiniteTransition(label = "loading")
                val alpha by
                    pulse.animateFloat(
                        .38f,
                        .85f,
                        infiniteRepeatable(tween(Motion.glide * 2), RepeatMode.Reverse),
                        label = "pulse",
                    )
                repeat(3) {
                    Panel(Modifier.graphicsLayer { this.alpha = alpha }) {
                        Box(
                            Modifier.fillMaxWidth()
                                .height(132.dp)
                                .background(palette.outlineVariant, Tile)
                        )
                        Box(
                            Modifier.fillMaxWidth(.6f)
                                .height(20.dp)
                                .background(palette.outlineVariant, Tile)
                        )
                    }
                }
            }
        else content()
    }
}

@Composable
fun Section(text: String) =
    Text(text, style = MaterialTheme.typography.titleSmall, color = palette.onSurfaceVariant)

@Composable
fun flatFieldColors(fill: Color) =
    TextFieldDefaults.colors(
        focusedContainerColor = fill,
        unfocusedContainerColor = fill,
        focusedIndicatorColor = Color.Transparent,
        unfocusedIndicatorColor = Color.Transparent,
    )

@Composable
fun Choices(labels: List<String>, active: Int, choose: (Int) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        labels.forEachIndexed { i, label ->
            val source = remember { MutableInteractionSource() }
            val fill by
                animateColorAsState(
                    if (active == i) palette.secondaryContainer else palette.surface,
                    tween(Motion.quick),
                    label = "pill",
                )
            SegmentedButton(
                active == i,
                { choose(i) },
                SegmentedButtonDefaults.itemShape(i, labels.size),
                modifier = Modifier.press(source),
                interactionSource = source,
                icon = {},
                colors =
                    SegmentedButtonDefaults.colors(
                        activeContainerColor = fill,
                        inactiveContainerColor = fill,
                        activeContentColor = palette.onSecondaryContainer,
                        inactiveContentColor = palette.onSurfaceVariant,
                        activeBorderColor = palette.primary,
                        inactiveBorderColor = palette.outlineVariant,
                    ),
            ) {
                Text(label, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
    }
}

@Composable
fun Suggestion(label: String, active: Boolean = false, enabled: Boolean = true, click: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val fill by
        animateColorAsState(
            if (active) palette.secondaryContainer else palette.surface,
            tween(Motion.quick),
            label = "pill",
        )
    AssistChip(
        click,
        { Text(label) },
        Modifier.press(source),
        enabled = enabled,
        interactionSource = source,
        colors =
            AssistChipDefaults.assistChipColors(
                containerColor = fill,
                labelColor = if (active) palette.onSecondaryContainer else palette.onSurface,
            ),
        border = BorderStroke(1.dp, if (active) palette.primary else palette.outlineVariant),
    )
}
